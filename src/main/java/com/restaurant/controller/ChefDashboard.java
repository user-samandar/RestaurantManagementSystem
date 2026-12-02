package com.restaurant.controller;

import com.restaurant.dao.OrderDAO;
import com.restaurant.model.Meal;
import com.restaurant.model.MealItem;
import com.restaurant.model.Order;
import com.restaurant.model.User;
import com.restaurant.service.OrderService;
import javafx.animation.Timeline;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Chef Dashboard — the kitchen queue.
 *
 * <p>Shows RECEIVED and PREPARING orders for the chef's branch, oldest first,
 * and refreshes every 10 seconds. Selecting an order lists what each seat
 * ordered. <b>Start Preparing</b> moves RECEIVED → PREPARING; <b>Mark
 * Ready</b> moves the order to COMPLETE, which puts it in the waiter's
 * "Ready to serve" list.</p>
 */
public class ChefDashboard {

    private final User         user;
    private final int          branchId;
    private final OrderDAO     orderDAO     = new OrderDAO();
    private final OrderService orderService = new OrderService();

    private final ObservableList<Order>  activeOrders = FXCollections.observableArrayList();
    private final ObservableList<String> orderDetail  = FXCollections.observableArrayList();

    private final Stage stage = new Stage();
    private Timeline refresher;

    private ChefDashboard(User user) {
        this.user = user;
        this.branchId = user.getBranchId() != null ? user.getBranchId() : 1;
    }

    public static void open(User user) { new ChefDashboard(user).show(); }

    private void show() {
        stage.setTitle("Chef Dashboard — " + user.getUsername());
        stage.setMinWidth(900);
        stage.setMinHeight(620);

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.setStyle(Ui.DARK_BG);
        tabs.getTabs().add(buildKitchenTab());

        BorderPane root = new BorderPane();
        root.setStyle(Ui.DARK_BG);
        root.setTop(buildTopBar());
        root.setCenter(tabs);

        stage.setScene(new Scene(root, 980, 680));
        stage.setOnHidden(e -> { if (refresher != null) refresher.stop(); });
        stage.show();
    }

    // ── Top bar ──────────────────────────────────────────────────────────

    private HBox buildTopBar() {
        HBox bar = new HBox(12);
        bar.setPadding(new Insets(10, 18, 10, 18));
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setStyle(Ui.CARD_BG);
        Label userLbl = Ui.label("Chef: " + user.getDisplayName(), 13, Ui.MUTED, false);
        HBox spacer = new HBox(); HBox.setHgrow(spacer, Priority.ALWAYS);
        Button logoutBtn = Ui.button("Logout");
        logoutBtn.setOnAction(e -> { stage.close(); com.restaurant.Main.showLogin(); });
        bar.getChildren().addAll(userLbl, spacer, logoutBtn);
        return bar;
    }

    // ── Kitchen tab ──────────────────────────────────────────────────────

    private Tab buildKitchenTab() {
        Tab tab = new Tab("Kitchen Queue");
        HBox root = new HBox(16);
        root.setPadding(new Insets(18));
        root.setStyle(Ui.DARK_BG);

        // ── Left: order list ──────────────────────────────────────────────
        VBox leftPane = new VBox(12);
        leftPane.setPrefWidth(470);

        Label heading = Ui.label("Active Orders", 18, Ui.ACCENT, true);
        Label hint = Ui.label("Oldest first · refreshes every 10 s", 12, Ui.MUTED, false);

        TableView<Order> orderView = new TableView<>(activeOrders);
        orderView.getColumns().add(Ui.col("Order #", "orderId", 75));
        orderView.getColumns().add(Ui.col("Table", "tableNumber", 80));
        orderView.getColumns().add(Ui.col("Status", "status", 110));
        orderView.getColumns().add(Ui.computed("Items", 60, Order::countItems));
        orderView.getColumns().add(Ui.computed("Waiting", 100, (Order o) -> minutesSince(o.getCreatedAt())));
        orderView.setPlaceholder(new Label("No orders in the queue."));
        VBox.setVgrow(orderView, Priority.ALWAYS);

        Label actionStatus = new Label(); actionStatus.setWrapText(true);
        Button preparingBtn = Ui.button("Start Preparing");
        Button completeBtn  = Ui.button("Mark Ready");
        Button refreshBtn   = Ui.secondaryButton("Refresh");

        HBox actionRow = new HBox(8, preparingBtn, completeBtn, refreshBtn);
        actionRow.setAlignment(Pos.CENTER_LEFT);

        leftPane.getChildren().addAll(heading, hint, orderView, actionRow, actionStatus);

        // ── Right: order details ──────────────────────────────────────────
        VBox rightPane = new VBox(12);
        HBox.setHgrow(rightPane, Priority.ALWAYS);

        Label detailHeading = Ui.label("Order Details", 16, Ui.ACCENT, true);
        ListView<String> detailView = new ListView<>(orderDetail);
        detailView.setStyle("-fx-background-color: #16213e; "
                + "-fx-control-inner-background: #16213e; -fx-text-fill: #e0e0e0;");
        detailView.setPlaceholder(Ui.placeholder("Select an order to see what each seat ordered."));
        VBox.setVgrow(detailView, Priority.ALWAYS);
        rightPane.getChildren().addAll(detailHeading, detailView);

        // ── Wire events ───────────────────────────────────────────────────

        orderView.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> showDetail(n));

        preparingBtn.setOnAction(e -> {
            Order sel = orderView.getSelectionModel().getSelectedItem();
            if (sel == null) { Ui.err(actionStatus, "Select an order."); return; }
            int orderId = sel.getOrderId();
            Ui.async(() -> { orderService.markPreparing(orderId); return null; }, v -> {
                Ui.ok(actionStatus, "Order #" + orderId + " → PREPARING");
                loadActiveOrders(orderView);
            }, actionStatus);
        });

        completeBtn.setOnAction(e -> {
            Order sel = orderView.getSelectionModel().getSelectedItem();
            if (sel == null) { Ui.err(actionStatus, "Select an order."); return; }
            int orderId = sel.getOrderId();
            Ui.async(() -> { orderService.markComplete(orderId); return null; }, v -> {
                Ui.ok(actionStatus, "Order #" + orderId + " is ready — the waiter has been notified.");
                orderDetail.clear();
                loadActiveOrders(orderView);
            }, actionStatus);
        });

        refreshBtn.setOnAction(e -> loadActiveOrders(orderView));

        root.getChildren().addAll(leftPane, rightPane);
        tab.setContent(root);

        loadActiveOrders(orderView);
        refresher = Ui.every(10, () -> loadActiveOrders(orderView));
        return tab;
    }

    /** Lists each seat's dishes (the order list already holds them — no extra query). */
    private void showDetail(Order order) {
        if (order == null) { orderDetail.clear(); return; }
        List<String> lines = new ArrayList<>();
        lines.add("Order #" + order.getOrderId() + " · Table " + order.getTableNumber()
                + "  [" + order.getStatus() + "]");
        if (order.getCreatedAt() != null) {
            lines.add("Placed " + order.getCreatedAt().format(Ui.TIME) + " (" + minutesSince(order.getCreatedAt()) + " ago)");
        }
        lines.add("─────────────────────");
        for (Meal meal : order.getMeals()) {
            if (meal.getItems().isEmpty()) continue;
            lines.add("Seat " + meal.getSeatNumber() + ":");
            for (MealItem item : meal.getItems()) {
                lines.add("    " + item.getQuantity() + " ×  " + item.getMenuItemTitle());
            }
        }
        if (order.countItems() == 0) lines.add("(No items yet — the waiter is still taking the order.)");
        orderDetail.setAll(lines);
    }

    // ── Async loaders ─────────────────────────────────────────────────────

    /** Reloads the queue and keeps the current selection if that order is still there. */
    private void loadActiveOrders(TableView<Order> view) {
        Order selected = view.getSelectionModel().getSelectedItem();
        int keepId = selected != null ? selected.getOrderId() : -1;
        Ui.async(() -> orderDAO.findActiveByBranch(branchId), list -> {
            activeOrders.setAll(list);
            for (Order o : list) {
                if (o.getOrderId() == keepId) {
                    view.getSelectionModel().select(o);
                    showDetail(o);
                    break;
                }
            }
        }, e -> System.err.println("loadActiveOrders: " + Ui.messageOf(e)));
    }

    private static String minutesSince(LocalDateTime t) {
        if (t == null) return "";
        long m = Math.max(0, Duration.between(t, LocalDateTime.now()).toMinutes());
        return m < 60 ? m + " min" : (m / 60) + " h " + (m % 60) + " min";
    }
}
