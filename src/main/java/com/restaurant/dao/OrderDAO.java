package com.restaurant.dao;

import com.restaurant.model.Meal;
import com.restaurant.model.MealItem;
import com.restaurant.model.Order;
import com.restaurant.model.enums.OrderStatus;
import com.restaurant.util.DatabaseUtil;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * DAO covering the three-level order hierarchy:
 * {@link Order} → {@link Meal} → {@link MealItem}.
 *
 * <p>Meals and meal items are eagerly loaded when an order is fetched,
 * using the {@link java.util.ArrayList} collections on each model.</p>
 *
 * <p><b>Order life-cycle.</b> {@code status} tracks the kitchen
 * (RECEIVED → PREPARING → COMPLETE) or a cancellation. Whether the guests
 * have paid is tracked by the order's {@code bill}. An order is
 * <em>open</em> while it is not cancelled and has no paid bill — that is
 * the order a waiter resumes for a table.</p>
 */
public class OrderDAO {

    /** Order columns plus the table number for display. */
    private static final String ORDER_SELECT = """
            SELECT o.*, t.table_number
            FROM `order` o
            JOIN restaurant_table t ON o.table_id = t.table_id
            """;

    // ══════════════════════ ORDER ════════════════════════════

    public Order findById(int orderId) throws SQLException {
        String sql = ORDER_SELECT + " WHERE o.order_id = ?";
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Order order = mapOrder(rs);
                    loadMeals(order);
                    return order;
                }
            }
        }
        return null;
    }

    /**
     * Finds the open order for a table: not cancelled and not yet paid.
     * This stays the same order after the kitchen marks it COMPLETE,
     * so the waiter can still serve, add dessert and send the bill.
     */
    public Order findOpenOrderForTable(int tableId) throws SQLException {
        String sql = ORDER_SELECT + """
                LEFT JOIN bill b ON b.order_id = o.order_id
                WHERE o.table_id = ? AND o.status <> 'CANCELED'
                  AND (b.bill_id IS NULL OR b.is_paid = FALSE)
                ORDER BY o.created_at DESC, o.order_id DESC
                LIMIT 1
                """;
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, tableId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Order order = mapOrder(rs);
                    loadMeals(order);
                    return order;
                }
            }
        }
        return null;
    }

    /** Returns all orders for a given branch (via table → branch join). */
    public List<Order> findByBranch(int branchId) throws SQLException {
        String sql = ORDER_SELECT + " WHERE t.branch_id = ? ORDER BY o.created_at DESC";
        return queryOrders(sql, branchId);
    }

    /** Kitchen queue: RECEIVED/PREPARING orders for a branch, oldest first. */
    public List<Order> findActiveByBranch(int branchId) throws SQLException {
        String sql = ORDER_SELECT + """
                WHERE t.branch_id = ? AND o.status IN ('RECEIVED','PREPARING')
                ORDER BY o.created_at ASC, o.order_id ASC
                """;
        return queryOrders(sql, branchId);
    }

    /**
     * Orders the kitchen has finished (COMPLETE) whose bill has not been sent
     * yet — shown to waiters as "ready to serve". Sending the bill means the
     * food was served, so the order leaves the list.
     */
    public List<Order> findReadyByBranch(int branchId) throws SQLException {
        String sql = ORDER_SELECT + """
                LEFT JOIN bill b ON b.order_id = o.order_id
                WHERE t.branch_id = ? AND o.status = 'COMPLETE'
                  AND b.bill_id IS NULL
                ORDER BY o.created_at ASC, o.order_id ASC
                """;
        return queryOrders(sql, branchId);
    }

    public int insert(Order order) throws SQLException {
        String sql = "INSERT INTO `order` (table_id, waiter_id, status) VALUES (?, ?, ?)";
        try (PreparedStatement ps = DatabaseUtil.getConnection()
                .prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, order.getTableId());
            if (order.getWaiterId() != null) {
                ps.setInt(2, order.getWaiterId());
            } else {
                ps.setNull(2, Types.INTEGER);
            }
            ps.setString(3, order.getStatus().name());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    int id = keys.getInt(1);
                    order.setOrderId(id);
                    return id;
                }
            }
        }
        return -1;
    }

    public void updateStatus(int orderId, OrderStatus status) throws SQLException {
        String sql = "UPDATE `order` SET status = ? WHERE order_id = ?";
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setString(1, status.name());
            ps.setInt(2, orderId);
            ps.executeUpdate();
        }
    }

    /** Number of orders ever placed on a table (used to protect history on delete). */
    public int countByTable(int tableId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM `order` WHERE table_id = ?";
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, tableId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    /** True if another open (unpaid, not cancelled) order is still running on the table. */
    public boolean hasOtherOpenOrder(int tableId, int excludeOrderId) throws SQLException {
        String sql = """
                SELECT COUNT(*) FROM `order` o
                LEFT JOIN bill b ON b.order_id = o.order_id
                WHERE o.table_id = ? AND o.order_id <> ? AND o.status <> 'CANCELED'
                  AND (b.bill_id IS NULL OR b.is_paid = FALSE)
                """;
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, tableId);
            ps.setInt(2, excludeOrderId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    // ══════════════════════ MEAL ═════════════════════════════

    public int insertMeal(Meal meal) throws SQLException {
        String sql = "INSERT INTO meal (order_id, seat_id) VALUES (?, ?)";
        try (PreparedStatement ps = DatabaseUtil.getConnection()
                .prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, meal.getOrderId());
            ps.setInt(2, meal.getSeatId());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    int id = keys.getInt(1);
                    meal.setMealId(id);
                    return id;
                }
            }
        }
        return -1;
    }

    /** Finds or creates a meal for a specific seat within an order. */
    public Meal getOrCreateMeal(int orderId, int seatId) throws SQLException {
        String sql = """
                SELECT m.*, s.seat_number FROM meal m
                JOIN table_seat s ON s.seat_id = m.seat_id
                WHERE m.order_id = ? AND m.seat_id = ?
                """;
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, orderId);
            ps.setInt(2, seatId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Meal meal = mapMeal(rs);
                    loadMealItems(meal);
                    return meal;
                }
            }
        }
        // Create new meal
        Meal meal = new Meal(0, orderId, seatId);
        insertMeal(meal);
        return meal;
    }

    // ══════════════════════ MEAL ITEM ════════════════════════

    /**
     * Inserts a line item. The unit price is copied from the menu at this
     * moment, so later price changes never alter an existing bill.
     */
    public int insertMealItem(MealItem item) throws SQLException {
        String sql = """
                INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price)
                SELECT ?, item_id, ?, price FROM menu_item WHERE item_id = ?
                """;
        try (PreparedStatement ps = DatabaseUtil.getConnection()
                .prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, item.getMealId());
            ps.setInt(2, item.getQuantity());
            ps.setInt(3, item.getMenuItemId());
            if (ps.executeUpdate() == 0) {
                throw new SQLException("Menu item #" + item.getMenuItemId() + " no longer exists.");
            }
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    int id = keys.getInt(1);
                    item.setMealItemId(id);
                    return id;
                }
            }
        }
        return -1;
    }

    /** Finds the line for a menu item already on a seat's meal (to merge quantities). */
    public MealItem findMealItem(int mealId, int menuItemId) throws SQLException {
        String sql = "SELECT * FROM meal_item WHERE meal_id = ? AND menu_item_id = ? LIMIT 1";
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, mealId);
            ps.setInt(2, menuItemId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapMealItem(rs) : null;
            }
        }
    }

    /** Loads one line item (without menu details), or {@code null}. */
    public MealItem findMealItemById(int mealItemId) throws SQLException {
        String sql = "SELECT * FROM meal_item WHERE meal_item_id = ?";
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, mealItemId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapMealItem(rs) : null;
            }
        }
    }

    /** Returns the order that a meal belongs to, or -1. */
    public int findOrderIdOfMeal(int mealId) throws SQLException {
        String sql = "SELECT order_id FROM meal WHERE meal_id = ?";
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, mealId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : -1;
            }
        }
    }

    /** Number of line items left on a meal. */
    public int countMealItems(int mealId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM meal_item WHERE meal_id = ?";
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, mealId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    /** Returns the order that a meal item belongs to, or -1. */
    public int findOrderIdOfMealItem(int mealItemId) throws SQLException {
        String sql = """
                SELECT m.order_id FROM meal_item mi JOIN meal m ON mi.meal_id = m.meal_id
                WHERE mi.meal_item_id = ?
                """;
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, mealItemId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : -1;
            }
        }
    }

    public void deleteMealItem(int mealItemId) throws SQLException {
        String sql = "DELETE FROM meal_item WHERE meal_item_id = ?";
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, mealItemId);
            ps.executeUpdate();
        }
    }

    public void deleteMeal(int mealId) throws SQLException {
        String delItems = "DELETE FROM meal_item WHERE meal_id = ?";
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(delItems)) {
            ps.setInt(1, mealId);
            ps.executeUpdate();
        }
        String delMeal = "DELETE FROM meal WHERE meal_id = ?";
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(delMeal)) {
            ps.setInt(1, mealId);
            ps.executeUpdate();
        }
    }

    public void updateMealItemQuantity(int mealItemId, int quantity) throws SQLException {
        String sql = "UPDATE meal_item SET quantity = ? WHERE meal_item_id = ?";
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, quantity);
            ps.setInt(2, mealItemId);
            ps.executeUpdate();
        }
    }

    // ══════════════════════ EAGER LOADERS ════════════════════

    private List<Order> queryOrders(String sql, int branchId) throws SQLException {
        List<Order> list = new ArrayList<>();
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapOrder(rs));
            }
        }
        for (Order order : list) loadMeals(order);
        return list;
    }

    private void loadMeals(Order order) throws SQLException {
        String sql = """
                SELECT m.*, s.seat_number FROM meal m
                JOIN table_seat s ON s.seat_id = m.seat_id
                WHERE m.order_id = ?
                ORDER BY s.seat_number
                """;
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, order.getOrderId());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Meal meal = mapMeal(rs);
                    loadMealItems(meal);
                    order.addMeal(meal);
                }
            }
        }
    }

    private void loadMealItems(Meal meal) throws SQLException {
        String sql = """
                SELECT mi.*, m.title AS menu_title,
                       COALESCE(mi.unit_price, m.price) AS menu_price
                FROM meal_item mi
                JOIN menu_item m ON mi.menu_item_id = m.item_id
                WHERE mi.meal_id = ?
                ORDER BY mi.meal_item_id
                """;
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, meal.getMealId());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    MealItem item = mapMealItem(rs);
                    item.setMenuItemTitle(rs.getString("menu_title"));
                    item.setMenuItemPrice(rs.getDouble("menu_price"));
                    meal.addItem(item);
                }
            }
        }
    }

    // ══════════════════════ MAPPERS ══════════════════════════

    private Order mapOrder(ResultSet rs) throws SQLException {
        Order o = new Order();
        o.setOrderId(rs.getInt("order_id"));
        o.setTableId(rs.getInt("table_id"));
        int wid = rs.getInt("waiter_id");
        o.setWaiterId(rs.wasNull() ? null : wid);
        o.setStatus(OrderStatus.valueOf(rs.getString("status")));
        Timestamp ts = rs.getTimestamp("created_at");
        if (ts != null) o.setCreatedAt(ts.toLocalDateTime());
        o.setTableNumber(rs.getString("table_number"));
        return o;
    }

    private Meal mapMeal(ResultSet rs) throws SQLException {
        Meal meal = new Meal(
                rs.getInt("meal_id"),
                rs.getInt("order_id"),
                rs.getInt("seat_id")
        );
        meal.setSeatNumber(rs.getInt("seat_number"));
        return meal;
    }

    private MealItem mapMealItem(ResultSet rs) throws SQLException {
        return new MealItem(
                rs.getInt("meal_item_id"),
                rs.getInt("meal_id"),
                rs.getInt("menu_item_id"),
                rs.getInt("quantity")
        );
    }
}
