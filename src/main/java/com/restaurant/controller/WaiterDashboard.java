package com.restaurant.controller;

import com.restaurant.dao.MenuDAO;
import com.restaurant.dao.OrderDAO;
import com.restaurant.dao.TableDAO;
import com.restaurant.model.Bill;
import com.restaurant.model.Meal;
import com.restaurant.model.MealItem;
import com.restaurant.model.MenuItem;
import com.restaurant.model.Order;
import com.restaurant.model.RestaurantTable;
import com.restaurant.model.User;
import com.restaurant.service.OrderService;
import javafx.animation.Timeline;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.Separator;
import javafx.scene.control.Spinner;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.util.ArrayList;
import java.util.List;

/**
 * Waiter Dashboard — table layout, per-seat ordering and sending the bill.
 *
 * <p>Flow: pick a table → <b>Start / Resume Order</b> → choose a seat and add
 * menu items → adjust quantities if needed → <b>Send Bill to Cashier</b>.
 * Payments are taken by the cashier (see {@link CashierDashboard}); the
 * kitchen's progress shows up in the "Ready to serve" list, which refreshes
 * every 15 seconds.</p>
 *
 * <p>All rules (table holds, quantity limits, re-queuing extra food to the
 * kitchen, keeping the bill in line) live in {@link OrderService}.</p>
 */
public class WaiterDashboard {

    /** One row of the "Update Order" table: a line item and the seat it belongs to. */
    private record OrderLine(int seatNumber, MealItem item) {}

    private final User         user;
    private final int          branchId;
    private final OrderService orderService = new OrderService();
    private final TableDAO     tableDAO     = new TableDAO();
    private final OrderDAO     orderDAO     = new OrderDAO();
    private final MenuDAO      menuDAO      = new MenuDAO();

    private final ObservableList<RestaurantTable> tables     = FXCollections.observableArrayList();
    private final ObservableList<MenuItem>        menuItems  = FXCollections.observableArrayList();
    private final ObservableList<OrderLine>       orderLines = FXCollections.observableArrayList();
    private final ObservableList<String>          orderLog   = FXCollections.observableArrayList();
    private final ObservableList<Order>           readyOrders = FXCollections.observableArrayList();
    private final ObservableList<Integer>         seatNumbers = FXCollections.observableArrayList();

    // Always read/written on the FX thread
    private Order activeOrder;
    private Meal  activeMeal;

    private final Stage    stage = new Stage();
    private final TabPane  tabs  = new TabPane();
    private final Label    activeLbl = Ui.label("No active order", 13, Ui.MUTED, false);
    private final Label    previewLbl = Ui.label("Start an order to see the bill preview.", 14, Ui.TEXT, false);
    private Timeline refresher;

    private WaiterDashboard(User user) {
        this.user = user;
        this.branchId = user.getBranchId() != null ? user.getBranchId() : 1;
    }

    public static void open(User user) { new WaiterDashboard(user).show(); }

    private void show() {
        stage.setTitle("Waiter Dashboard — " + user.getUsername());
        stage.setMinWidth(1060);
        stage.setMinHeight(700);

        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.setStyle(Ui.DARK_BG);
        Tab tablesTab = buildTableTab();
        Tab itemsTab  = buildOrderTab();
        Tab updateTab = buildUpdateTab();
        Tab billTab   = buildBillTab();
        tabs.getTabs().addAll(tablesTab, itemsTab, updateTab, billTab);
        tabs.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> {
            if (n == updateTab || n == billTab) refreshActiveOrder();
        });

        BorderPane root = new BorderPane();
        root.setStyle(Ui.DARK_BG);
        root.setTop(buildTopBar());
        root.setCenter(tabs);

        stage.setScene(new Scene(root, 1100, 760));
        stage.setOnHidden(e -> { if (refresher != null) refresher.stop(); });
        stage.show();

        loadTables();
        loadMenuItems();
        loadReadyOrders();
        refresher = Ui.every(15, () -> {
            loadTables();
            loadReadyOrders();
            if (activeOrder != null) refreshActiveOrder();
        });
    }

    // ── Top bar ──────────────────────────────────────────────────────────

    private HBox buildTopBar() {
        HBox bar = new HBox(16);
        bar.setPadding(new Insets(10, 18, 10, 18));
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setStyle(Ui.CARD_BG);
        Label userLbl = Ui.label("Waiter: " + user.getDisplayName(), 13, Ui.MUTED, false);
        HBox spacer = new HBox(); HBox.setHgrow(spacer, Priority.ALWAYS);
        Button logoutBtn = Ui.button("Logout");
        logoutBtn.setOnAction(e -> { stage.close(); com.restaurant.Main.showLogin(); });
        bar.getChildren().addAll(userLbl, activeLbl, spacer, logoutBtn);
        return bar;
    }

    // ── Tab 1: Tables ────────────────────────────────────────────────────

    private Tab buildTableTab() {
        Tab tab = new Tab("Tables");
        VBox left = new VBox(14);
        left.setPadding(new Insets(18));

        Label heading = Ui.label("Table Layout", 18, Ui.ACCENT, true);

        TableView<RestaurantTable> tv = new TableView<>(tables);
        tv.getColumns().add(Ui.col("Table #",  "tableNumber",        110));
        tv.getColumns().add(Ui.col("Capacity", "maxCapacity",         90));
        tv.getColumns().add(Ui.col("Location", "locationIdentifier", 200));
        tv.getColumns().add(Ui.col("Status",   "status",             120));
        tv.setPlaceholder(new Label("No tables in this branch yet."));
        VBox.setVgrow(tv, Priority.ALWAYS);

        Label status = new Label(); status.setWrapText(true);
        Button startBtn   = Ui.button("Start / Resume Order");
        Button cancelBtn  = Ui.dangerButton("Cancel Empty Order");
        Button refreshBtn = Ui.secondaryButton("Refresh");

        startBtn.setOnAction(e -> {
            RestaurantTable sel = tv.getSelectionModel().getSelectedItem();
            if (sel == null) { Ui.err(status, "Select a table first."); return; }
            Ui.info(status, "Working…");
            Ui.async(() -> orderService.startOrResume(sel.getTableId(), user.getUserId()), order -> {
                setActiveOrder(order);
                Ui.ok(status, "Order #" + order.getOrderId() + " is open for table " + order.getTableNumber()
                        + ". Choose a seat in “Add Items”.");
                loadTables();
                tabs.getSelectionModel().select(1);
            }, status);
        });

        cancelBtn.setOnAction(e -> {
            if (activeOrder == null) { Ui.err(status, "Start or resume the order you want to cancel."); return; }
            int orderId = activeOrder.getOrderId();
            Ui.async(() -> { orderService.cancelOrder(orderId); return null; }, v -> {
                Ui.ok(status, "Order #" + orderId + " cancelled. The table is free again.");
                setActiveOrder(null);
                loadTables();
            }, status);
        });

        refreshBtn.setOnAction(e -> { loadTables(); loadReadyOrders(); });

        HBox bar = new HBox(10, startBtn, cancelBtn, refreshBtn);
        bar.setAlignment(Pos.CENTER_LEFT);
        left.getChildren().addAll(heading, tv, bar, status);
        HBox.setHgrow(left, Priority.ALWAYS);

        // Right: kitchen has finished these
        VBox right = new VBox(10);
        right.setPadding(new Insets(18));
        right.setPrefWidth(330);
        right.setStyle(Ui.CARD_BG);
        ListView<Order> readyList = new ListView<>(readyOrders);
        readyList.setPlaceholder(new Label("Nothing waiting."));
        VBox.setVgrow(readyList, Priority.ALWAYS);
        right.getChildren().addAll(
                Ui.label("Ready to serve", 16, Ui.OK, true),
                Ui.label("The kitchen marked these orders complete.\nServe them, then send the bill.", 12, Ui.MUTED, false),
                readyList);

        HBox root = new HBox(0, left, right);
        root.setStyle(Ui.DARK_BG);
        tab.setContent(root);
        return tab;
    }

    // ── Tab 2: Add Items ─────────────────────────────────────────────────

    private Tab buildOrderTab() {
        Tab tab = new Tab("Add Items");
        VBox root = new VBox(14);
        root.setPadding(new Insets(18));
        root.setStyle(Ui.DARK_BG);

        Label heading = Ui.label("Add Meal Items to a Seat", 18, Ui.ACCENT, true);

        ComboBox<Integer> seatBox = new ComboBox<>(seatNumbers);
        seatBox.setPromptText("Seat");
        seatBox.setPrefWidth(110);
        Label seatStatus = Ui.label("Start an order on the Tables tab first.", 13, Ui.MUTED, false);
        HBox seatRow = new HBox(10, Ui.label("Seat #:", 13, Ui.TEXT, false), seatBox, seatStatus);
        seatRow.setAlignment(Pos.CENTER_LEFT);

        seatBox.valueProperty().addListener((obs, o, seatNum) -> {
            if (seatNum == null || activeOrder == null) return;
            int orderId = activeOrder.getOrderId();
            Ui.info(seatStatus, "Opening seat " + seatNum + "…");
            Ui.async(() -> orderService.openSeat(orderId, seatNum), meal -> {
                activeMeal = meal;
                Ui.ok(seatStatus, "Adding to seat " + seatNum + ".");
            }, seatStatus);
        });

        TableView<MenuItem> menuView = new TableView<>(menuItems);
        menuView.getColumns().add(Ui.col("Dish", "title", 260));
        menuView.getColumns().add(Ui.col("Description", "description", 300));
        menuView.getColumns().add(Ui.moneyCol("Price", 90, MenuItem::getPrice));
        menuView.setPlaceholder(new Label("The menu for this branch is empty."));
        menuView.setPrefHeight(240);

        Spinner<Integer> qtySpinner = new Spinner<>(1, OrderService.MAX_QTY, 1);
        qtySpinner.setPrefWidth(80);
        Button addItemBtn = Ui.button("Add to Seat");
        Label addStatus = new Label();
        HBox addRow = new HBox(10, Ui.label("Qty:", 13, Ui.TEXT, false), qtySpinner, addItemBtn, addStatus);
        addRow.setAlignment(Pos.CENTER_LEFT);

        ListView<String> logView = new ListView<>(orderLog);
        logView.setPrefHeight(170);
        VBox.setVgrow(logView, Priority.ALWAYS);

        addItemBtn.setOnAction(e -> {
            if (activeOrder == null) { Ui.err(addStatus, "Start an order first."); return; }
            if (activeMeal == null)  { Ui.err(addStatus, "Choose a seat first."); return; }
            MenuItem sel = menuView.getSelectionModel().getSelectedItem();
            if (sel == null) { Ui.err(addStatus, "Select a dish."); return; }
            int orderId = activeOrder.getOrderId();
            int mealId  = activeMeal.getMealId();
            int qty     = qtySpinner.getValue();
            Ui.async(() -> orderService.addItem(orderId, mealId, sel.getItemId(), qty), (Boolean billTakenBack) -> {
                Ui.ok(addStatus, "Added " + qty + "× " + sel.getTitle() + " to seat " + activeMeal.getSeatNumber() + "."
                        + (billTakenBack ? " The bill was taken back from the cashier — send it again when the guests are done." : ""));
                qtySpinner.getValueFactory().setValue(1);
                refreshActiveOrder();
            }, addStatus);
        });

        root.getChildren().addAll(heading, seatRow, Ui.label("Menu", 14, Ui.TEXT, true), menuView,
                addRow, Ui.label("Current Order", 14, Ui.TEXT, true), logView);
        tab.setContent(root);
        return tab;
    }

    // ── Tab 3: Update Order ──────────────────────────────────────────────

    private Tab buildUpdateTab() {
        Tab tab = new Tab("Update Order");
        VBox root = new VBox(14);
        root.setPadding(new Insets(18));
        root.setStyle(Ui.DARK_BG);

        Label heading = Ui.label("Modify or Remove Items", 18, Ui.ACCENT, true);

        TableView<OrderLine> itemsView = new TableView<>(orderLines);
        itemsView.getColumns().add(Ui.computed("Seat", 60, (OrderLine l) -> l.seatNumber()));
        itemsView.getColumns().add(Ui.computed("Dish", 240, (OrderLine l) -> l.item().getMenuItemTitle()));
        itemsView.getColumns().add(Ui.moneyCol("Price", 90, (OrderLine l) -> l.item().getMenuItemPrice()));
        itemsView.getColumns().add(Ui.computed("Qty", 60, (OrderLine l) -> l.item().getQuantity()));
        itemsView.getColumns().add(Ui.moneyCol("Line Total", 110, (OrderLine l) -> l.item().getLineTotal()));
        itemsView.setPlaceholder(new Label("No items on the active order."));
        itemsView.setPrefHeight(300);
        VBox.setVgrow(itemsView, Priority.ALWAYS);

        Label editStatus = new Label();
        Spinner<Integer> qtySpinner = new Spinner<>(1, OrderService.MAX_QTY, 1);
        qtySpinner.setPrefWidth(80);
        itemsView.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> {
            if (n != null) qtySpinner.getValueFactory().setValue(n.item().getQuantity());
        });

        Button updateQtyBtn = Ui.button("Update Qty");
        Button removeBtn    = Ui.dangerButton("Remove Item");
        Button refreshBtn   = Ui.secondaryButton("Refresh");
        HBox editRow = new HBox(10, Ui.label("New Qty:", 13, Ui.TEXT, false), qtySpinner,
                updateQtyBtn, removeBtn, refreshBtn, editStatus);
        editRow.setAlignment(Pos.CENTER_LEFT);

        updateQtyBtn.setOnAction(e -> {
            OrderLine sel = itemsView.getSelectionModel().getSelectedItem();
            if (activeOrder == null || sel == null) { Ui.err(editStatus, "Select an item."); return; }
            int orderId = activeOrder.getOrderId();
            int newQty  = qtySpinner.getValue();
            Ui.async(() -> orderService.updateQuantity(orderId, sel.item().getMealItemId(), newQty),
                    (Boolean billTakenBack) -> {
                        Ui.ok(editStatus, "Quantity updated to " + newQty + "."
                                + (billTakenBack ? " The bill was taken back — send it again when the guests are done." : ""));
                        refreshActiveOrder();
                    },
                    editStatus);
        });

        removeBtn.setOnAction(e -> {
            OrderLine sel = itemsView.getSelectionModel().getSelectedItem();
            if (activeOrder == null || sel == null) { Ui.err(editStatus, "Select an item."); return; }
            int orderId = activeOrder.getOrderId();
            Ui.async(() -> { orderService.removeItem(orderId, sel.item().getMealItemId()); return null; },
                    v -> { Ui.ok(editStatus, "Removed " + sel.item().getMenuItemTitle() + "."); refreshActiveOrder(); },
                    editStatus);
        });

        refreshBtn.setOnAction(e -> refreshActiveOrder());

        root.getChildren().addAll(heading, itemsView, editRow);
        tab.setContent(root);
        return tab;
    }

    // ── Tab 4: Bill ──────────────────────────────────────────────────────

    private Tab buildBillTab() {
        Tab tab = new Tab("Bill");
        VBox root = new VBox(14);
        root.setPadding(new Insets(18));
        root.setStyle(Ui.DARK_BG);

        Label heading = Ui.label("Send the Bill to the Cashier", 18, Ui.ACCENT, true);
        Label note = Ui.label("Send the bill once the food is served. The cashier takes the payment (cash, card or check) "
                + "and adds any tip. If the guests order more afterwards, the bill comes back to you until you send it again.",
                12, Ui.MUTED, false);
        note.setWrapText(true);

        Label result = new Label(); result.setWrapText(true);
        Button sendBtn = Ui.button("Send Bill to Cashier");
        sendBtn.setOnAction(e -> {
            if (activeOrder == null) { Ui.err(result, "No active order."); return; }
            int orderId = activeOrder.getOrderId();
            Ui.async(() -> orderService.requestBill(orderId), (Bill bill) -> {
                Ui.ok(result, String.format(
                        "Bill #%d for table %s sent to the cashier — total %s (incl. 10%% tax).",
                        bill.getBillId(), bill.getTableNumber(), Ui.money(bill.getAmount() + bill.getTax())));
                loadReadyOrders();
            }, result);
        });

        root.getChildren().addAll(heading, note, new Separator(), previewLbl, sendBtn, result);
        tab.setContent(root);
        return tab;
    }

    // ── Active order handling ────────────────────────────────────────────

    /** Makes {@code order} the active one (or clears it) and refreshes everything that shows it. */
    private void setActiveOrder(Order order) {
        boolean sameOrder = order != null && activeOrder != null && activeOrder.getOrderId() == order.getOrderId();
        activeOrder = order;
        if (!sameOrder) {
            activeMeal = null;
            seatNumbers.clear();
        }
        if (order == null) {
            Ui.info(activeLbl, "No active order");
            orderLog.clear();
            orderLines.clear();
            previewLbl.setText("Start an order to see the bill preview.");
            return;
        }
        Ui.ok(activeLbl, "Active: table " + order.getTableNumber() + " · order #" + order.getOrderId()
                + " · kitchen: " + order.getStatus());
        showOrder(order);
        if (!sameOrder) {
            int tableId = order.getTableId();
            Ui.async(() -> tableDAO.findSeatsByTable(tableId), seats -> {
                List<Integer> nums = new ArrayList<>();
                seats.forEach(s -> nums.add(s.getSeatNumber()));
                seatNumbers.setAll(nums);
            }, activeLbl);
        }
    }

    /** Re-reads the active order; clears it once it has been paid or cancelled. */
    private void refreshActiveOrder() {
        if (activeOrder == null) return;
        int tableId = activeOrder.getTableId();
        int orderId = activeOrder.getOrderId();
        Ui.async(() -> orderDAO.findOpenOrderForTable(tableId), open -> {
            if (open == null || open.getOrderId() != orderId) {
                setActiveOrder(null);
                Ui.ok(activeLbl, "Order #" + orderId + " has been closed (paid or cancelled).");
                loadTables();
            } else {
                setActiveOrder(open);
            }
        }, activeLbl);
    }

    /** Fills the order log, the Update Order table and the bill preview. */
    private void showOrder(Order o) {
        List<String> lines = new ArrayList<>();
        List<OrderLine> rows = new ArrayList<>();
        lines.add("Order #" + o.getOrderId() + " · table " + o.getTableNumber() + " · kitchen: " + o.getStatus());
        for (Meal meal : o.getMeals()) {
            if (meal.getItems().isEmpty()) continue;
            lines.add("  Seat " + meal.getSeatNumber() + ":");
            for (MealItem item : meal.getItems()) {
                lines.add(String.format("    %d× %s — %s", item.getQuantity(), item.getMenuItemTitle(),
                        Ui.money(item.getLineTotal())));
                rows.add(new OrderLine(meal.getSeatNumber(), item));
            }
        }
        double sub = OrderService.round2(o.calculateTotal());
        double tax = OrderService.taxFor(sub);
        lines.add("  Subtotal: " + Ui.money(sub));
        orderLog.setAll(lines);
        orderLines.setAll(rows);
        previewLbl.setText(String.format("Subtotal %s   +   Tax (10%%) %s   =   Total %s",
                Ui.money(sub), Ui.money(tax), Ui.money(sub + tax)));
    }

    // ── Loaders ──────────────────────────────────────────────────────────

    private void loadTables() {
        Ui.async(() -> tableDAO.findByBranch(branchId), tables::setAll,
                e -> System.err.println("loadTables: " + Ui.messageOf(e)));
    }

    private void loadMenuItems() {
        Ui.async(() -> menuDAO.findAllItemsByBranch(branchId), menuItems::setAll,
                e -> System.err.println("loadMenuItems: " + Ui.messageOf(e)));
    }

    private void loadReadyOrders() {
        Ui.async(() -> orderDAO.findReadyByBranch(branchId), readyOrders::setAll,
                e -> System.err.println("loadReadyOrders: " + Ui.messageOf(e)));
    }
}
