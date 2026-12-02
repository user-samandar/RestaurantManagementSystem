package com.restaurant.controller;

import com.restaurant.dao.BillDAO;
import com.restaurant.dao.OrderDAO;
import com.restaurant.dao.PaymentDAO;
import com.restaurant.model.Bill;
import com.restaurant.model.CashPayment;
import com.restaurant.model.CheckPayment;
import com.restaurant.model.CreditCardPayment;
import com.restaurant.model.Meal;
import com.restaurant.model.MealItem;
import com.restaurant.model.Order;
import com.restaurant.model.Payment;
import com.restaurant.model.User;
import com.restaurant.service.OrderService;
import com.restaurant.util.InputRules;
import javafx.animation.Timeline;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Accordion;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleFunction;

/**
 * Cashier Dashboard — checkout and payments.
 *
 * <p>Waiters send bills here. Selecting a bill shows the itemised check per
 * seat; the cashier adds an optional tip and takes the payment by cash,
 * credit card or check. {@link OrderService#pay} records the payment, marks
 * the bill paid and frees the table in one transaction. The polymorphic
 * {@link Payment} hierarchy is used directly: each form builds its own
 * subclass.</p>
 */
public class CashierDashboard {

    private final User       user;
    private final int        branchId;
    private final BillDAO    billDAO      = new BillDAO();
    private final PaymentDAO paymentDAO   = new PaymentDAO();
    private final OrderDAO   orderDAO     = new OrderDAO();
    private final OrderService orderService = new OrderService();

    private final ObservableList<Bill>    unpaidBills = FXCollections.observableArrayList();
    private final ObservableList<String>  checkLines  = FXCollections.observableArrayList();
    private final ObservableList<Payment> todaysPayments = FXCollections.observableArrayList();

    private final Stage stage = new Stage();
    private final TextField tipField = new TextField("0.00");
    private final Label totalLbl = Ui.label("Total due: —", 18, Ui.ACCENT, true);
    private TableView<Bill> billView;
    private Timeline refresher;

    /** Subtotal + tax of the selected bill (recomputed from its order). */
    private double selectedBase = 0;
    private int shownBillId = -1;

    /** Builds the concrete payment for a bill once the final total is known. */
    @FunctionalInterface
    private interface PaymentBuilder {
        Payment build(int billId, double total);
    }

    private CashierDashboard(User user) {
        this.user = user;
        this.branchId = user.getBranchId() != null ? user.getBranchId() : 1;
    }

    public static void open(User user) { new CashierDashboard(user).show(); }

    private void show() {
        stage.setTitle("Cashier Dashboard — " + user.getUsername());
        stage.setMinWidth(980);
        stage.setMinHeight(680);

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.setStyle(Ui.DARK_BG);
        Tab paymentsTab = buildTodayTab();
        tabs.getTabs().addAll(buildBillsTab(), paymentsTab);
        tabs.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> {
            if (n == paymentsTab) loadTodaysPayments();
        });

        BorderPane root = new BorderPane();
        root.setStyle(Ui.DARK_BG);
        root.setTop(buildTopBar());
        root.setCenter(tabs);

        stage.setScene(new Scene(root, 1040, 740));
        stage.setOnHidden(e -> { if (refresher != null) refresher.stop(); });
        stage.show();
        loadUnpaidBills();
        refresher = Ui.every(15, this::loadUnpaidBills);
    }

    // ── Top bar ──────────────────────────────────────────────────────────

    private HBox buildTopBar() {
        HBox bar = new HBox(12);
        bar.setPadding(new Insets(10, 18, 10, 18));
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setStyle(Ui.CARD_BG);
        Label userLbl = Ui.label("Cashier: " + user.getDisplayName(), 13, Ui.MUTED, false);
        HBox spacer = new HBox(); HBox.setHgrow(spacer, Priority.ALWAYS);
        Button logoutBtn = Ui.button("Logout");
        logoutBtn.setOnAction(e -> { stage.close(); com.restaurant.Main.showLogin(); });
        bar.getChildren().addAll(userLbl, spacer, logoutBtn);
        return bar;
    }

    // ── Bills tab ────────────────────────────────────────────────────────

    private Tab buildBillsTab() {
        Tab tab = new Tab("Process Payments");

        // Left: unpaid bills + itemised check
        VBox left = new VBox(12);
        left.setPadding(new Insets(18));
        left.setPrefWidth(520);
        left.setMinWidth(500);

        billView = new TableView<>(unpaidBills);
        billView.getColumns().add(Ui.col("Bill #", "billId", 65));
        billView.getColumns().add(Ui.col("Table", "tableNumber", 80));
        billView.getColumns().add(Ui.moneyCol("Subtotal", 100, Bill::getAmount));
        billView.getColumns().add(Ui.moneyCol("Tax", 80, Bill::getTax));
        billView.getColumns().add(Ui.moneyCol("Due", 100, (Bill b) -> b.getAmount() + b.getTax()));
        billView.setPlaceholder(new Label("No bills waiting. Waiters send bills from their Bill tab."));
        billView.setPrefHeight(220);

        Button refreshBtn = Ui.secondaryButton("Refresh");
        refreshBtn.setOnAction(e -> loadUnpaidBills());

        ListView<String> checkView = new ListView<>(checkLines);
        checkView.setPlaceholder(new Label("Select a bill to see the itemised check."));
        checkView.setStyle("-fx-font-family: 'monospace';");
        VBox.setVgrow(checkView, Priority.ALWAYS);

        billView.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> showCheck(n));

        left.getChildren().addAll(
                Ui.label("Bills waiting for payment", 18, Ui.ACCENT, true),
                billView, refreshBtn,
                Ui.label("Itemised check", 14, Ui.TEXT, true), checkView);

        // Right: tip + payment methods
        VBox right = new VBox(14);
        right.setPadding(new Insets(18));
        HBox.setHgrow(right, Priority.ALWAYS);

        tipField.setPrefWidth(100);
        tipField.textProperty().addListener((obs, o, n) -> updateTotal());
        HBox tipRow = new HBox(10, Ui.label("Tip ($):", 13, Ui.TEXT, false), tipField);
        tipRow.setAlignment(Pos.CENTER_LEFT);

        TitledPane cashPane  = new TitledPane("Cash",        buildCashForm());
        TitledPane ccPane    = new TitledPane("Credit Card", buildCardForm());
        TitledPane checkPane = new TitledPane("Check",       buildCheckForm());
        Accordion accordion  = new Accordion(cashPane, ccPane, checkPane);
        accordion.setExpandedPane(cashPane);

        right.getChildren().addAll(
                Ui.label("Payment", 18, Ui.ACCENT, true),
                tipRow, totalLbl, new Separator(),
                Ui.label("Payment method", 14, Ui.TEXT, true), accordion);

        HBox root = new HBox(0, left, right);
        root.setStyle(Ui.DARK_BG);
        ScrollPane scroll = Ui.scroll(root);
        scroll.setFitToHeight(true);
        tab.setContent(scroll);
        return tab;
    }

    // ── Payment forms ────────────────────────────────────────────────────

    private VBox buildCashForm() {
        TextField tenderedField = new TextField(); tenderedField.setPromptText("Cash tendered, e.g. 50.00");
        Label result = resultLabel();
        Button payBtn = Ui.button("Take Cash");
        payBtn.setOnAction(e -> {
            double tendered;
            try { tendered = Double.parseDouble(tenderedField.getText().trim()); }
            catch (NumberFormatException ex) { Ui.err(result, "Enter the cash amount received."); return; }
            if (tendered <= 0) { Ui.err(result, "Enter the cash amount received."); return; }
            takePayment(result, (billId, total) -> new CashPayment(0, billId, total, tendered), pay -> {
                tenderedField.clear();
                return String.format("Paid. Change due: %s", Ui.money(((CashPayment) pay).getChange()));
            });
        });
        VBox box = new VBox(10, tenderedField, payBtn, result);
        box.setPadding(new Insets(10));
        return box;
    }

    private VBox buildCardForm() {
        TextField nameField = new TextField(); nameField.setPromptText("Name on card");
        TextField last4     = new TextField(); last4.setPromptText("Last 4 digits");
        Label result = resultLabel();
        Button payBtn = Ui.button("Charge Card");
        payBtn.setOnAction(e -> {
            String name = nameField.getText().trim();
            String last = last4.getText().trim();
            if (name.isEmpty())                  { Ui.err(result, "Enter the name on the card."); return; }
            if (!InputRules.isLastFour(last))    { Ui.err(result, "Enter exactly the last 4 digits of the card."); return; }
            takePayment(result, (billId, total) -> new CreditCardPayment(0, billId, total, name, last), pay -> {
                nameField.clear(); last4.clear();
                return "Card charged — " + pay.getPaymentDetail();
            });
        });
        VBox box = new VBox(10, nameField, last4, payBtn, result);
        box.setPadding(new Insets(10));
        return box;
    }

    private VBox buildCheckForm() {
        TextField bankField = new TextField(); bankField.setPromptText("Bank name");
        TextField checkNum  = new TextField(); checkNum.setPromptText("Check number");
        Label result = resultLabel();
        Button payBtn = Ui.button("Accept Check");
        payBtn.setOnAction(e -> {
            String bank  = bankField.getText().trim();
            String check = checkNum.getText().trim();
            if (bank.isEmpty() || check.isEmpty()) { Ui.err(result, "Enter the bank name and the check number."); return; }
            takePayment(result, (billId, total) -> new CheckPayment(0, billId, total, bank, check), pay -> {
                bankField.clear(); checkNum.clear();
                return "Check accepted — " + pay.getPaymentDetail();
            });
        });
        VBox box = new VBox(10, bankField, checkNum, payBtn, result);
        box.setPadding(new Insets(10));
        return box;
    }

    /** Shared by the three forms: validates the tip, pays through the service, refreshes. */
    private void takePayment(Label result, PaymentBuilder builder,
                             java.util.function.Function<Payment, String> successText) {
        Bill sel = billView.getSelectionModel().getSelectedItem();
        if (sel == null) { Ui.err(result, "Select a bill first."); return; }
        double tip;
        try {
            tip = tipField.getText().isBlank() ? 0 : Double.parseDouble(tipField.getText().trim());
        } catch (NumberFormatException ex) { Ui.err(result, "The tip must be a number, e.g. 2.50."); return; }
        if (tip < 0) { Ui.err(result, "The tip cannot be negative."); return; }

        int billId = sel.getBillId();
        String table = sel.getTableNumber();
        DoubleFunction<Payment> factory = total -> builder.build(billId, total);
        Ui.info(result, "Processing…");
        Ui.async(() -> orderService.pay(billId, tip, factory), pay -> {
            Ui.ok(result, successText.apply(pay) + "  ·  Bill #" + billId + " (table " + table + ") paid "
                    + Ui.money(pay.getAmount()) + ". Table is free.");
            tipField.setText("0.00");
            unpaidBills.remove(sel);
            checkLines.clear();
            selectedBase = 0;
            shownBillId = -1;
            updateTotal();
        }, result);
    }

    // ── Today tab ────────────────────────────────────────────────────────

    private Tab buildTodayTab() {
        Tab tab = new Tab("Today's Payments");
        VBox root = new VBox(12);
        root.setPadding(new Insets(18));
        root.setStyle(Ui.DARK_BG);

        TableView<Payment> view = new TableView<>(todaysPayments);
        view.getColumns().add(Ui.dateTimeCol("Time", 90, Payment::getCreatedAt, Ui.TIME));
        view.getColumns().add(Ui.col("Bill #", "billId", 70));
        view.getColumns().add(Ui.col("Method", "paymentType", 120));
        view.getColumns().add(Ui.moneyCol("Amount", 110, Payment::getAmount));
        view.getColumns().add(Ui.computed("Details", 380, Payment::getPaymentDetail));
        view.setPlaceholder(new Label("No payments yet today."));
        VBox.setVgrow(view, Priority.ALWAYS);

        Label sumLbl = Ui.label("", 14, Ui.OK, true);
        todaysPayments.addListener((javafx.collections.ListChangeListener<Payment>) c ->
                sumLbl.setText("Collected today: " + Ui.money(
                        todaysPayments.stream().mapToDouble(Payment::getAmount).sum())
                        + " in " + todaysPayments.size() + " payment(s)"));

        Button refresh = Ui.secondaryButton("Refresh");
        refresh.setOnAction(e -> loadTodaysPayments());

        root.getChildren().addAll(Ui.label("Payments taken today", 18, Ui.ACCENT, true), sumLbl, view, refresh);
        tab.setContent(root);
        return tab;
    }

    // ── Itemised check ───────────────────────────────────────────────────

    private void showCheck(Bill bill) {
        boolean sameBill = bill != null && bill.getBillId() == shownBillId;
        if (!sameBill) {            // a periodic refresh of the same bill should not flicker
            checkLines.clear();
            selectedBase = 0;
            updateTotal();
        }
        shownBillId = bill != null ? bill.getBillId() : -1;
        if (bill == null) return;
        int orderId = bill.getOrderId();
        Ui.async(() -> orderDAO.findById(orderId), (Order order) -> {
            if (order == null) return;
            List<String> lines = new ArrayList<>();
            lines.add(String.format("CHECK  · Bill #%d · Table %s · Order #%d",
                    bill.getBillId(), order.getTableNumber(), order.getOrderId()));
            lines.add("----------------------------------------");
            for (Meal meal : order.getMeals()) {
                if (meal.getItems().isEmpty()) continue;
                lines.add(String.format("Seat %d  (%s)", meal.getSeatNumber(), Ui.money(meal.getSubtotal())));
                for (MealItem item : meal.getItems()) {
                    lines.add(String.format("  %2d x %-24s %8s", item.getQuantity(),
                            shorten(item.getMenuItemTitle(), 24), Ui.money(item.getLineTotal())));
                }
            }
            double sub = OrderService.round2(order.calculateTotal());
            double tax = OrderService.taxFor(sub);
            lines.add("----------------------------------------");
            lines.add(String.format("%-31s %8s", "Subtotal", Ui.money(sub)));
            lines.add(String.format("%-31s %8s", "Tax (10%)", Ui.money(tax)));
            checkLines.setAll(lines);
            selectedBase = sub + tax;
            updateTotal();
        }, e -> checkLines.setAll("Could not load the order: " + Ui.messageOf(e)));
    }

    private void updateTotal() {
        if (selectedBase <= 0) { totalLbl.setText("Total due: —"); return; }
        double tip;
        try {
            tip = tipField.getText().isBlank() ? 0 : Math.max(0, Double.parseDouble(tipField.getText().trim()));
        } catch (NumberFormatException e) {
            tip = 0;
        }
        totalLbl.setText("Total due: " + Ui.money(OrderService.round2(selectedBase + tip))
                + (tip > 0 ? "  (incl. tip " + Ui.money(tip) + ")" : ""));
    }

    /** Status line under a payment form; wraps instead of widening the panel. */
    private static Label resultLabel() {
        Label l = new Label();
        l.setWrapText(true);
        l.setMaxWidth(440);
        return l;
    }

    private static String shorten(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    // ── Async loaders ─────────────────────────────────────────────────────

    /** Reloads the bill list, keeping the selection when that bill is still unpaid. */
    private void loadUnpaidBills() {
        Bill selected = billView != null ? billView.getSelectionModel().getSelectedItem() : null;
        int keepId = selected != null ? selected.getBillId() : -1;
        Ui.async(() -> billDAO.findUnpaidByBranch(branchId), list -> {
            unpaidBills.setAll(list);
            for (Bill b : list) {
                if (b.getBillId() == keepId) { billView.getSelectionModel().select(b); break; }
            }
        }, e -> System.err.println("loadUnpaidBills: " + Ui.messageOf(e)));
    }

    private void loadTodaysPayments() {
        LocalDate today = LocalDate.now();
        Ui.async(() -> paymentDAO.findByBranchBetween(branchId, today.atStartOfDay(), today.plusDays(1).atStartOfDay()),
                todaysPayments::setAll,
                e -> System.err.println("loadTodaysPayments: " + Ui.messageOf(e)));
    }
}
