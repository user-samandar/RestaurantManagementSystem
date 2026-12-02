package com.restaurant.service;

import com.restaurant.dao.BillDAO;
import com.restaurant.dao.MenuDAO;
import com.restaurant.dao.OrderDAO;
import com.restaurant.dao.PaymentDAO;
import com.restaurant.dao.TableDAO;
import com.restaurant.exception.InvalidOrderException;
import com.restaurant.exception.PaymentException;
import com.restaurant.exception.TableNotAvailableException;
import com.restaurant.model.Bill;
import com.restaurant.model.CashPayment;
import com.restaurant.model.Meal;
import com.restaurant.model.MealItem;
import com.restaurant.model.MenuItem;
import com.restaurant.model.Order;
import com.restaurant.model.Payment;
import com.restaurant.model.RestaurantTable;
import com.restaurant.model.TableSeat;
import com.restaurant.model.enums.OrderStatus;
import com.restaurant.model.enums.TableStatus;
import com.restaurant.util.DatabaseUtil;

import java.sql.SQLException;
import java.util.function.DoubleFunction;

/**
 * Business rules for the order → kitchen → bill → payment flow.
 *
 * <p>The dashboards call this service instead of chaining DAO calls
 * themselves, so every rule lives in one place and every multi-step change
 * runs in a single database transaction.</p>
 *
 * <h3>Flow</h3>
 * <ol>
 *   <li>Waiter starts (or resumes) the open order for a table → table OCCUPIED.</li>
 *   <li>Waiter adds items per seat. The kitchen sees RECEIVED orders.</li>
 *   <li>Chef: RECEIVED → PREPARING → COMPLETE (ready to serve).
 *       Adding food to a COMPLETE order sends it back to the kitchen.</li>
 *   <li>Waiter serves the food and sends the bill to the cashier (bill
 *       created, unpaid). If the guests order more after that, the bill is
 *       taken back until the waiter sends it again.</li>
 *   <li>Cashier takes the payment → bill paid → table FREE.</li>
 * </ol>
 *
 * <p>Rule violations are reported with the project's custom unchecked
 * exceptions ({@link InvalidOrderException}, {@link PaymentException},
 * {@link TableNotAvailableException}) whose messages can be shown as-is.</p>
 */
public class OrderService {

    /** Sales tax applied to every bill. */
    public static final double TAX_RATE = 0.10;
    /** Highest quantity allowed on one order line. */
    public static final int MAX_QTY = 50;

    private final OrderDAO   orderDAO   = new OrderDAO();
    private final TableDAO   tableDAO   = new TableDAO();
    private final BillDAO    billDAO    = new BillDAO();
    private final MenuDAO    menuDAO    = new MenuDAO();
    private final PaymentDAO paymentDAO = new PaymentDAO();

    // ── Money helpers ───────────────────────────────────────

    public static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    public static double taxFor(double subtotal) {
        return round2(subtotal * TAX_RATE);
    }

    // ── Waiter ──────────────────────────────────────────────

    /**
     * Returns the open order for the table, or starts a new one and marks
     * the table OCCUPIED. A table held for a reservation cannot be used
     * until the receptionist checks the guests in.
     */
    public Order startOrResume(int tableId, int waiterId) throws SQLException {
        return DatabaseUtil.inTransaction(() -> {
            tableDAO.lock(tableId);
            Order open = orderDAO.findOpenOrderForTable(tableId);
            if (open != null) return open;

            RestaurantTable table = tableDAO.findById(tableId);
            if (table == null) throw new InvalidOrderException("This table no longer exists.");
            if (table.getStatus() == TableStatus.RESERVED) {
                throw new TableNotAvailableException("Table " + table.getTableNumber()
                        + " is held for a reservation. Ask the receptionist to check the guests in first.");
            }
            if (table.getStatus() == TableStatus.OTHER) {
                throw new TableNotAvailableException("Table " + table.getTableNumber() + " is out of service.");
            }
            Order order = new Order(0, tableId, waiterId);
            orderDAO.insert(order);
            tableDAO.updateStatus(tableId, TableStatus.OCCUPIED);
            return orderDAO.findById(order.getOrderId());
        });
    }

    /** Opens (or creates) the meal for a seat number on the order's table. */
    public synchronized Meal openSeat(int orderId, int seatNumber) throws SQLException {
        Order order = requireOpen(orderId);
        TableSeat seat = tableDAO.findSeatsByTable(order.getTableId()).stream()
                .filter(s -> s.getSeatNumber() == seatNumber)
                .findFirst()
                .orElseThrow(() -> new InvalidOrderException(
                        "Table " + order.getTableNumber() + " has no seat " + seatNumber + "."));
        Meal meal = orderDAO.getOrCreateMeal(orderId, seat.getId());
        meal.setSeatNumber(seatNumber);
        return meal;
    }

    /**
     * Adds a dish to a seat. Ordering the same dish again on the same seat
     * increases the quantity instead of adding a second line.
     *
     * @return true if a bill had already been sent and was taken back from
     *         the cashier (more food means the guests are not finished yet)
     */
    public boolean addItem(int orderId, int mealId, int menuItemId, int quantity) throws SQLException {
        checkQuantity(quantity);
        return DatabaseUtil.inTransaction(() -> {
            Order order = requireOpen(orderId);
            if (orderDAO.findOrderIdOfMeal(mealId) != orderId) {
                throw new InvalidOrderException("That seat does not belong to this order.");
            }
            MenuItem dish = menuDAO.findItemById(menuItemId);
            if (dish == null || !dish.isAvailable()) {
                throw new InvalidOrderException("That dish is not available.");
            }
            MealItem existing = orderDAO.findMealItem(mealId, menuItemId);
            if (existing != null) {
                int merged = existing.getQuantity() + quantity;
                checkQuantity(merged);
                orderDAO.updateMealItemQuantity(existing.getMealItemId(), merged);
            } else {
                orderDAO.insertMealItem(new MealItem(0, mealId, menuItemId, quantity));
            }
            sendBackToKitchenIfServed(order);
            return withdrawUnpaidBill(orderId);
        });
    }

    /**
     * Changes the quantity of one line. More food on a finished order goes
     * back to the kitchen and takes back a bill that was already sent; less
     * food just re-prices it.
     *
     * @return true if a sent bill was taken back from the cashier
     */
    public boolean updateQuantity(int orderId, int mealItemId, int quantity) throws SQLException {
        checkQuantity(quantity);
        return DatabaseUtil.inTransaction(() -> {
            Order order = requireOpen(orderId);
            MealItem line = requireLine(orderId, mealItemId);
            orderDAO.updateMealItemQuantity(mealItemId, quantity);
            if (quantity > line.getQuantity()) {
                sendBackToKitchenIfServed(order);
                return withdrawUnpaidBill(orderId);
            }
            refreshUnpaidBill(orderId);
            return false;
        });
    }

    /** Removes one line; an empty seat is removed from the order too. */
    public void removeItem(int orderId, int mealItemId) throws SQLException {
        DatabaseUtil.inTransaction(() -> {
            requireOpen(orderId);
            MealItem line = requireLine(orderId, mealItemId);
            orderDAO.deleteMealItem(mealItemId);
            if (orderDAO.countMealItems(line.getMealId()) == 0) orderDAO.deleteMeal(line.getMealId());
            refreshUnpaidBill(orderId);
            return null;
        });
    }

    /**
     * Creates the bill for the cashier (or re-prices it if the order changed
     * since it was sent).
     */
    public Bill requestBill(int orderId) throws SQLException {
        return DatabaseUtil.inTransaction(() -> {
            Order order = requireOpen(orderId);
            if (order.countItems() == 0) {
                throw new InvalidOrderException("Add at least one item before sending the bill.");
            }
            double subtotal = round2(order.calculateTotal());
            double tax      = taxFor(subtotal);
            Bill bill = billDAO.findByOrderId(orderId);
            if (bill == null) {
                bill = new Bill(0, orderId, subtotal, tax, 0);
                billDAO.insert(bill);
            } else {
                billDAO.updateAmounts(bill.getBillId(), subtotal, tax);
                bill.setAmount(subtotal);
                bill.setTax(tax);
            }
            bill.setTableNumber(order.getTableNumber());
            return bill;
        });
    }

    /** Cancels an order that has no items (guests left) and frees the table. */
    public void cancelOrder(int orderId) throws SQLException {
        DatabaseUtil.inTransaction(() -> {
            Order order = requireOpen(orderId);
            if (order.countItems() > 0) {
                throw new InvalidOrderException("Only empty orders can be cancelled. Remove the items first.");
            }
            Bill bill = billDAO.findByOrderId(orderId);
            if (bill != null) billDAO.deleteUnpaid(bill.getBillId());
            orderDAO.updateStatus(orderId, OrderStatus.CANCELED);
            freeTableIfIdle(order.getTableId(), orderId);
            return null;
        });
    }

    // ── Kitchen ─────────────────────────────────────────────

    public void markPreparing(int orderId) throws SQLException {
        DatabaseUtil.inTransaction(() -> {
            Order order = requireExisting(orderId);
            if (order.getStatus() != OrderStatus.RECEIVED) {
                throw new InvalidOrderException("Order #" + orderId + " is " + order.getStatus()
                        + "; only RECEIVED orders can be started.");
            }
            orderDAO.updateStatus(orderId, OrderStatus.PREPARING);
            return null;
        });
    }

    /** Marks the food as ready to serve (from RECEIVED or PREPARING). */
    public void markComplete(int orderId) throws SQLException {
        DatabaseUtil.inTransaction(() -> {
            Order order = requireExisting(orderId);
            if (order.getStatus() != OrderStatus.RECEIVED && order.getStatus() != OrderStatus.PREPARING) {
                throw new InvalidOrderException("Order #" + orderId + " is " + order.getStatus() + ".");
            }
            if (order.countItems() == 0) {
                throw new InvalidOrderException("Order #" + orderId + " has no items yet.");
            }
            orderDAO.updateStatus(orderId, OrderStatus.COMPLETE);
            return null;
        });
    }

    // ── Cashier ─────────────────────────────────────────────

    /**
     * Takes the payment for a bill in one transaction: re-prices the bill
     * from the order, applies the tip, records the payment (built by
     * {@code paymentFactory} from the final total), marks the bill paid and
     * frees the table.
     *
     * @param paymentFactory builds the concrete {@link Payment} subclass for the given total
     * @return the saved payment
     */
    public Payment pay(int billId, double tip, DoubleFunction<Payment> paymentFactory) throws SQLException {
        if (tip < 0) throw new PaymentException("Tip cannot be negative.");
        return DatabaseUtil.inTransaction(() -> {
            Bill bill = billDAO.findById(billId, true);   // row lock: one payment per bill
            if (bill == null) throw new PaymentException("Bill #" + billId + " no longer exists.");
            if (bill.isPaid())  throw new PaymentException("Bill #" + billId + " is already paid.");

            Order order = orderDAO.findById(bill.getOrderId());
            if (order == null || order.getStatus() == OrderStatus.CANCELED) {
                throw new PaymentException("The order for bill #" + billId + " was cancelled.");
            }
            double subtotal = round2(order.calculateTotal());
            double tax      = taxFor(subtotal);
            double tipValue = round2(tip);
            double total    = round2(subtotal + tax + tipValue);

            Payment payment = paymentFactory.apply(total);
            if (payment instanceof CashPayment cash && cash.getCashTendered() + 0.005 < total) {
                throw new PaymentException(String.format(
                        "Cash tendered ($%.2f) is less than the total ($%.2f).", cash.getCashTendered(), total));
            }

            billDAO.updateAmounts(billId, subtotal, tax);
            billDAO.updateTip(billId, tipValue);
            paymentDAO.insert(payment);
            billDAO.markPaid(billId);
            freeTableIfIdle(order.getTableId(), order.getOrderId());
            return payment;
        });
    }

    // ── Internal rules ──────────────────────────────────────

    private void checkQuantity(int quantity) {
        if (quantity < 1 || quantity > MAX_QTY) {
            throw new InvalidOrderException("Quantity must be between 1 and " + MAX_QTY + ".");
        }
    }

    private Order requireExisting(int orderId) throws SQLException {
        Order order = orderDAO.findById(orderId);
        if (order == null) throw new InvalidOrderException("Order #" + orderId + " no longer exists.");
        return order;
    }

    /** The order must exist, not be cancelled and not be paid. */
    private Order requireOpen(int orderId) throws SQLException {
        Order order = requireExisting(orderId);
        if (order.getStatus() == OrderStatus.CANCELED) {
            throw new InvalidOrderException("Order #" + orderId + " was cancelled.");
        }
        Bill bill = billDAO.findByOrderId(orderId);
        if (bill != null && bill.isPaid()) {
            throw new InvalidOrderException("Order #" + orderId + " is already paid.");
        }
        return order;
    }

    private MealItem requireLine(int orderId, int mealItemId) throws SQLException {
        MealItem line = orderDAO.findMealItemById(mealItemId);
        if (line == null || orderDAO.findOrderIdOfMealItem(mealItemId) != orderId) {
            throw new InvalidOrderException("That item is not on order #" + orderId + ".");
        }
        return line;
    }

    /** New food on an order the kitchen already finished → back to the kitchen queue. */
    private void sendBackToKitchenIfServed(Order order) throws SQLException {
        if (order.getStatus() == OrderStatus.COMPLETE) {
            orderDAO.updateStatus(order.getOrderId(), OrderStatus.RECEIVED);
        }
    }

    /**
     * The guests ordered more after the bill was sent: the unpaid bill goes
     * back to the waiter (deleted), so the cashier cannot charge an
     * unfinished meal. The waiter sends it again once the food is served,
     * which also brings the order back to "Ready to serve" when the kitchen
     * finishes it.
     */
    private boolean withdrawUnpaidBill(int orderId) throws SQLException {
        Bill bill = billDAO.findByOrderId(orderId);
        if (bill == null || bill.isPaid()) return false;
        billDAO.deleteUnpaid(bill.getBillId());
        return true;
    }

    /** Keeps an already-sent (unpaid) bill in line with the order. */
    private void refreshUnpaidBill(int orderId) throws SQLException {
        Bill bill = billDAO.findByOrderId(orderId);
        if (bill == null || bill.isPaid()) return;
        Order order = orderDAO.findById(orderId);
        double subtotal = round2(order.calculateTotal());
        billDAO.updateAmounts(bill.getBillId(), subtotal, taxFor(subtotal));
    }

    /** Frees the table unless another open order is still running on it. */
    private void freeTableIfIdle(int tableId, int finishedOrderId) throws SQLException {
        if (!orderDAO.hasOtherOpenOrder(tableId, finishedOrderId)) {
            tableDAO.updateStatus(tableId, TableStatus.FREE);
        }
    }
}
