package com.restaurant.controller;

import com.restaurant.dao.CustomerDAO;
import com.restaurant.dao.NotificationDAO;
import com.restaurant.dao.ReservationDAO;
import com.restaurant.model.Customer;
import com.restaurant.model.Notification;
import com.restaurant.model.Reservation;
import com.restaurant.model.RestaurantTable;
import com.restaurant.model.User;
import com.restaurant.service.ReservationNotificationService;
import com.restaurant.service.ReservationService;
import com.restaurant.util.InputRules;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.Separator;
import javafx.scene.control.Spinner;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Receptionist Dashboard — availability, reservations, customers and alerts.
 *
 * <ul>
 *   <li><b>Search &amp; Reserve</b>: free tables for a party size, either right
 *       now (walk-in — the party can be seated at once) or at a date and time;
 *       book a table for a registered customer. Conflicts, capacity and past
 *       times are checked by {@link ReservationService}.</li>
 *   <li><b>Reservations</b>: today's and upcoming bookings with check-in,
 *       cancel, no-show and edit.</li>
 *   <li><b>Customers</b>: register and look up guests.</li>
 *   <li><b>Notifications</b>: reminders from the background daemon thread,
 *       30 minutes before each booking.</li>
 * </ul>
 */
public class ReceptionistDashboard {

    private final User user;
    private final int  branchId;
    private final ReservationNotificationService notificationService;
    private final ReservationService reservationService = new ReservationService();
    private final ReservationDAO     reservationDAO     = new ReservationDAO();
    private final CustomerDAO        customerDAO        = new CustomerDAO();
    private final NotificationDAO    notificationDAO    = new NotificationDAO();

    private final ObservableList<RestaurantTable> availableTables = FXCollections.observableArrayList();
    private final ObservableList<Reservation>     reservations    = FXCollections.observableArrayList();
    private final ObservableList<Customer>        customers       = FXCollections.observableArrayList();
    private final ObservableList<String>          alerts          = FXCollections.observableArrayList();

    private final Stage stage = new Stage();
    private Consumer<Notification> alertListener;

    private ReceptionistDashboard(User user, ReservationNotificationService svc) {
        this.user = user;
        this.branchId = user.getBranchId() != null ? user.getBranchId() : 1;
        this.notificationService = svc;
    }

    public static void open(User user, ReservationNotificationService svc) {
        new ReceptionistDashboard(user, svc).show();
    }

    private void show() {
        stage.setTitle("Receptionist Dashboard — " + user.getUsername());
        stage.setMinWidth(1040);
        stage.setMinHeight(680);

        alertListener = notif -> Platform.runLater(() ->
                alerts.add(0, timeNow() + "  " + notif.getContent()));
        notificationService.addListener(alertListener);
        stage.setOnHidden(e -> notificationService.removeListener(alertListener));

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.setStyle(Ui.DARK_BG);
        tabs.getTabs().addAll(buildSearchTab(), buildReservationTab(), buildCustomerTab(), buildNotifTab());

        BorderPane root = new BorderPane();
        root.setStyle(Ui.DARK_BG);
        root.setTop(buildTopBar());
        root.setCenter(tabs);

        stage.setScene(new Scene(root, 1080, 740));
        stage.show();
        loadReservations();
        loadCustomers();
        loadTodaysAlerts();
    }

    // ── Top bar ──────────────────────────────────────────────────────────

    private HBox buildTopBar() {
        HBox bar = new HBox(12);
        bar.setPadding(new Insets(10, 18, 10, 18));
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setStyle(Ui.CARD_BG);
        Label userLbl = Ui.label("Receptionist: " + user.getDisplayName(), 13, Ui.MUTED, false);
        HBox spacer = new HBox(); HBox.setHgrow(spacer, Priority.ALWAYS);
        Button logoutBtn = Ui.button("Logout");
        logoutBtn.setOnAction(e -> { stage.close(); com.restaurant.Main.showLogin(); });
        bar.getChildren().addAll(userLbl, spacer, logoutBtn);
        return bar;
    }

    // ── Tab 1: Search & Reserve ──────────────────────────────────────────

    private Tab buildSearchTab() {
        Tab tab = new Tab("Search & Reserve");
        VBox root = new VBox(14);
        root.setPadding(new Insets(18));
        root.setStyle(Ui.DARK_BG);

        Label heading = Ui.label("Find Available Tables", 18, Ui.ACCENT, true);
        Label explain = Ui.label("Leave the date empty to find tables for a walk-in party right now.", 12, Ui.MUTED, false);

        Spinner<Integer> guestsSpin = new Spinner<>(1, ReservationService.MAX_GUESTS, 2);
        guestsSpin.setPrefWidth(80);
        DatePicker datePicker = new DatePicker(); datePicker.setPromptText("Date (optional)");
        Spinner<Integer> hourSpin = new Spinner<>(0, 23, 19); hourSpin.setPrefWidth(70);
        Spinner<Integer> minSpin  = new Spinner<>(0, 45, 0, 15); minSpin.setPrefWidth(70);
        Button searchBtn = Ui.button("Search");
        Label searchStatus = new Label();
        HBox searchRow = new HBox(10,
                Ui.label("Guests:", 13, Ui.TEXT, false), guestsSpin,
                Ui.label("Date:", 13, Ui.TEXT, false), datePicker,
                Ui.label("Time:", 13, Ui.TEXT, false), hourSpin, Ui.label(":", 13, Ui.TEXT, false), minSpin,
                searchBtn, searchStatus);
        searchRow.setAlignment(Pos.CENTER_LEFT);

        TableView<RestaurantTable> tableView = new TableView<>(availableTables);
        tableView.getColumns().add(Ui.col("Table #",  "tableNumber",        100));
        tableView.getColumns().add(Ui.col("Capacity", "maxCapacity",        100));
        tableView.getColumns().add(Ui.col("Location", "locationIdentifier", 220));
        tableView.getColumns().add(Ui.col("Status now", "status",           120));
        tableView.setPlaceholder(new Label("Search to see which tables are free."));
        tableView.setPrefHeight(220);

        Label walkInStatus = new Label(); walkInStatus.setWrapText(true);
        Button walkInBtn = Ui.secondaryButton("Seat Walk-in Now");

        // Reservation form
        ComboBox<Customer> customerBox = new ComboBox<>(customers);
        customerBox.setPromptText("Select customer"); customerBox.setPrefWidth(240);
        Spinner<Integer> peopleSpin = new Spinner<>(1, ReservationService.MAX_GUESTS, 2);
        peopleSpin.setPrefWidth(80);
        DatePicker resDate = new DatePicker(LocalDate.now());
        Spinner<Integer> resHour = new Spinner<>(0, 23, 19); resHour.setPrefWidth(70);
        Spinner<Integer> resMin  = new Spinner<>(0, 45, 0, 15); resMin.setPrefWidth(70);
        TextField notesField = new TextField(); notesField.setPromptText("Notes (optional)"); notesField.setPrefWidth(220);
        Button reserveBtn = Ui.button("Confirm Reservation");
        Label reserveStatus = new Label(); reserveStatus.setWrapText(true);

        GridPane resForm = new GridPane(); resForm.setHgap(10); resForm.setVgap(10);
        resForm.addRow(0, Ui.label("Customer:", 13, Ui.TEXT, false), customerBox,
                Ui.label("Guests:", 13, Ui.TEXT, false), peopleSpin);
        HBox timeBox = new HBox(6, resDate, resHour, Ui.label(":", 13, Ui.TEXT, false), resMin);
        timeBox.setAlignment(Pos.CENTER_LEFT);
        resForm.addRow(1, Ui.label("Date & time:", 13, Ui.TEXT, false), timeBox,
                Ui.label("Notes:", 13, Ui.TEXT, false), notesField);

        searchBtn.setOnAction(e -> {
            int guests = guestsSpin.getValue();
            LocalDateTime when = datePicker.getValue() == null ? null
                    : datePicker.getValue().atTime(hourSpin.getValue(), minSpin.getValue());
            Ui.info(searchStatus, "Searching…");
            Ui.async(() -> reservationService.findAvailable(branchId, guests, when), list -> {
                availableTables.setAll(list);
                Ui.info(searchStatus, list.size() + " table(s) free "
                        + (when == null ? "right now." : "at " + when.format(Ui.DATE_TIME) + "."));
                // Carry the search into the booking form
                peopleSpin.getValueFactory().setValue(guests);
                if (when != null) {
                    resDate.setValue(when.toLocalDate());
                    resHour.getValueFactory().setValue(when.getHour());
                    resMin.getValueFactory().setValue(when.getMinute());
                }
            }, searchStatus);
        });

        walkInBtn.setOnAction(e -> {
            RestaurantTable sel = tableView.getSelectionModel().getSelectedItem();
            if (sel == null) { Ui.err(walkInStatus, "Select a table from the results."); return; }
            int guests = guestsSpin.getValue();
            Ui.async(() -> reservationService.seatWalkIn(sel.getTableId(), guests), t -> {
                Ui.ok(walkInStatus, "Walk-in party of " + guests + " seated at table " + t.getTableNumber()
                        + ". The waiter can start the order.");
                availableTables.remove(sel);
            }, walkInStatus);
        });

        reserveBtn.setOnAction(e -> {
            RestaurantTable sel = tableView.getSelectionModel().getSelectedItem();
            if (sel == null)                    { Ui.err(reserveStatus, "Select a table from the results."); return; }
            if (customerBox.getValue() == null) { Ui.err(reserveStatus, "Select a customer (register new ones on the Customers tab)."); return; }
            if (resDate.getValue() == null)     { Ui.err(reserveStatus, "Choose a date."); return; }
            LocalDateTime when = resDate.getValue().atTime(resHour.getValue(), resMin.getValue());
            int guests   = peopleSpin.getValue();
            int custId   = customerBox.getValue().getCustomerId();
            String notes = notesField.getText();
            Ui.info(reserveStatus, "Saving…");
            Ui.async(() -> reservationService.book(sel.getTableId(), custId, user.getUserId(), when, guests, notes), res -> {
                Ui.ok(reserveStatus, "Reservation #" + res.getReservationId() + " confirmed: " + res.getCustomerName()
                        + ", " + guests + " guests, table " + res.getTableNumber() + ", "
                        + res.getTimeOfReservation().format(Ui.DATE_TIME) + ".");
                notesField.clear();
                availableTables.remove(sel);
                loadReservations();
            }, reserveStatus);
        });

        HBox walkInRow = new HBox(10, walkInBtn, walkInStatus);
        walkInRow.setAlignment(Pos.CENTER_LEFT);

        root.getChildren().addAll(heading, explain, searchRow, tableView, walkInRow, new Separator(),
                Ui.label("Make Reservation", 15, Ui.TEXT, true), resForm, reserveBtn, reserveStatus);
        tab.setContent(Ui.scroll(root));
        return tab;
    }

    // ── Tab 2: Reservations ──────────────────────────────────────────────

    private Tab buildReservationTab() {
        Tab tab = new Tab("Reservations");
        VBox root = new VBox(14);
        root.setPadding(new Insets(18));
        root.setStyle(Ui.DARK_BG);

        Label heading = Ui.label("Today & Upcoming Reservations", 18, Ui.ACCENT, true);

        TextField searchField = new TextField(); searchField.setPromptText("Customer name or phone"); searchField.setPrefWidth(260);
        Button searchBtn  = Ui.button("Search");
        Button showAllBtn = Ui.secondaryButton("Show Upcoming");
        Label searchStatus = new Label();
        HBox searchRow = new HBox(10, searchField, searchBtn, showAllBtn, searchStatus);
        searchRow.setAlignment(Pos.CENTER_LEFT);

        TableView<Reservation> resView = new TableView<>(reservations);
        resView.getColumns().add(Ui.col("#", "reservationId", 50));
        resView.getColumns().add(Ui.dateTimeCol("Time", 140, Reservation::getTimeOfReservation, Ui.DATE_TIME));
        resView.getColumns().add(Ui.col("Customer", "customerName", 170));
        resView.getColumns().add(Ui.col("Table", "tableNumber", 70));
        resView.getColumns().add(Ui.col("Guests", "peopleCount", 65));
        resView.getColumns().add(Ui.col("Status", "status", 105));
        resView.getColumns().add(Ui.col("Notes", "notes", 230));
        resView.setPlaceholder(new Label("No reservations today or later."));
        resView.setPrefHeight(260);

        Button checkinBtn = Ui.button("Check In");
        Button cancelBtn  = Ui.dangerButton("Cancel");
        Button noShowBtn  = Ui.secondaryButton("No-show");
        Button refreshBtn = Ui.secondaryButton("Refresh");
        Label actionStatus = new Label(); actionStatus.setWrapText(true);
        HBox actionRow = new HBox(10, checkinBtn, cancelBtn, noShowBtn, refreshBtn, actionStatus);
        actionRow.setAlignment(Pos.CENTER_LEFT);

        DatePicker editDate  = new DatePicker();
        Spinner<Integer> editHour = new Spinner<>(0, 23, 19); editHour.setPrefWidth(70);
        Spinner<Integer> editMin  = new Spinner<>(0, 59,  0, 15); editMin.setPrefWidth(70);
        Spinner<Integer> editGuests = new Spinner<>(1, ReservationService.MAX_GUESTS, 2); editGuests.setPrefWidth(80);
        TextField editNotes  = new TextField(); editNotes.setPrefWidth(220);
        Button saveBtn = Ui.button("Save Changes");
        Label editStatus = new Label(); editStatus.setWrapText(true);
        HBox editRow = new HBox(10,
                Ui.label("Date:", 13, Ui.TEXT, false), editDate,
                Ui.label("Time:", 13, Ui.TEXT, false), editHour, editMin,
                Ui.label("Guests:", 13, Ui.TEXT, false), editGuests,
                Ui.label("Notes:", 13, Ui.TEXT, false), editNotes, saveBtn);
        editRow.setAlignment(Pos.CENTER_LEFT);

        resView.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> {
            if (n == null) return;
            editDate.setValue(n.getTimeOfReservation().toLocalDate());
            editHour.getValueFactory().setValue(n.getTimeOfReservation().getHour());
            editMin.getValueFactory().setValue(n.getTimeOfReservation().getMinute());
            editGuests.getValueFactory().setValue(n.getPeopleCount());
            editNotes.setText(n.getNotes() != null ? n.getNotes() : "");
        });

        searchBtn.setOnAction(e -> {
            String q = searchField.getText().trim();
            if (q.isBlank()) { Ui.err(searchStatus, "Enter a name or phone number."); return; }
            Ui.async(() -> reservationDAO.searchByCustomer(q, branchId), list -> {
                reservations.setAll(list);
                Ui.info(searchStatus, list.size() + " result(s), including past visits.");
            }, searchStatus);
        });
        showAllBtn.setOnAction(e -> { searchStatus.setText(""); loadReservations(); });

        checkinBtn.setOnAction(e -> act(resView, actionStatus, id -> reservationService.checkIn(id),
                r -> "Checked in " + r.getCustomerName() + " at table " + r.getTableNumber() + "."));
        cancelBtn.setOnAction(e -> act(resView, actionStatus, id -> reservationService.cancel(id),
                r -> "Reservation #" + r.getReservationId() + " cancelled."));
        noShowBtn.setOnAction(e -> act(resView, actionStatus, id -> reservationService.markNoShow(id),
                r -> "Reservation #" + r.getReservationId() + " marked as no-show; the table is released."));
        refreshBtn.setOnAction(e -> loadReservations());

        saveBtn.setOnAction(e -> {
            Reservation sel = resView.getSelectionModel().getSelectedItem();
            if (sel == null)                 { Ui.err(editStatus, "Select a reservation first."); return; }
            if (editDate.getValue() == null) { Ui.err(editStatus, "Choose a date."); return; }
            LocalDateTime when = editDate.getValue().atTime(editHour.getValue(), editMin.getValue());
            int guests = editGuests.getValue();
            String notes = editNotes.getText();
            Ui.async(() -> reservationService.update(sel.getReservationId(), when, guests, notes), r -> {
                Ui.ok(editStatus, "Reservation #" + r.getReservationId() + " updated.");
                loadReservations();
            }, editStatus);
        });

        root.getChildren().addAll(heading, searchRow, resView, actionRow, new Separator(),
                Ui.label("Edit Selected Reservation", 14, Ui.TEXT, true), editRow, editStatus);
        tab.setContent(Ui.scroll(root));
        return tab;
    }

    /** A reservation action that may be refused by a business rule. */
    @FunctionalInterface
    private interface ReservationAction { void run(int reservationId) throws Exception; }

    private void act(TableView<Reservation> view, Label status, ReservationAction action,
                     java.util.function.Function<Reservation, String> successText) {
        Reservation sel = view.getSelectionModel().getSelectedItem();
        if (sel == null) { Ui.err(status, "Select a reservation."); return; }
        Ui.async(() -> { action.run(sel.getReservationId()); return null; }, v -> {
            Ui.ok(status, successText.apply(sel));
            loadReservations();
        }, status);
    }

    // ── Tab 3: Customers ─────────────────────────────────────────────────

    private Tab buildCustomerTab() {
        Tab tab = new Tab("Customers");
        VBox root = new VBox(14);
        root.setPadding(new Insets(18));
        root.setStyle(Ui.DARK_BG);

        Label heading = Ui.label("Register New Customer", 18, Ui.ACCENT, true);

        GridPane form = new GridPane(); form.setHgap(12); form.setVgap(10);
        TextField nameField  = new TextField(); nameField.setPromptText("Full name");
        TextField phoneField = new TextField(); phoneField.setPromptText("Phone, e.g. +998 90 000 11 22");
        TextField emailField = new TextField(); emailField.setPromptText("Email (optional)");
        form.addRow(0, Ui.label("Full Name:", 13, Ui.TEXT, false), nameField);
        form.addRow(1, Ui.label("Phone:",     13, Ui.TEXT, false), phoneField);
        form.addRow(2, Ui.label("Email:",     13, Ui.TEXT, false), emailField);

        Label status = new Label(); status.setWrapText(true);
        Button registerBtn = Ui.button("Register Customer");
        registerBtn.setOnAction(e -> {
            String name  = nameField.getText().trim();
            String phone = phoneField.getText().trim();
            String email = emailField.getText().trim();
            if (name.isEmpty() || phone.isEmpty()) { Ui.err(status, "Name and phone are required."); return; }
            if (!email.isEmpty() && InputRules.checkEmail(email) != null) { Ui.err(status, InputRules.checkEmail(email)); return; }
            Ui.async(() -> {
                if (customerDAO.existsByPhone(phone)) return null;
                Customer c = new Customer();
                c.setFullName(name); c.setPhone(phone); c.setEmail(email.isEmpty() ? null : email);
                customerDAO.insert(c);
                return c;
            }, c -> {
                if (c == null) { Ui.err(status, "A customer with phone " + phone + " is already registered."); return; }
                Ui.ok(status, "Registered " + c.getFullName() + " (customer #" + c.getCustomerId() + ").");
                nameField.clear(); emailField.clear(); phoneField.clear();
                loadCustomers();
            }, status);
        });

        TextField filter = new TextField(); filter.setPromptText("Search name, phone or email"); filter.setPrefWidth(260);
        Button findBtn = Ui.secondaryButton("Search");
        findBtn.setOnAction(e -> {
            String q = filter.getText().trim();
            if (q.isEmpty()) { loadCustomers(); return; }
            Ui.async(() -> customerDAO.search(q), customers::setAll, status);
        });

        TableView<Customer> custView = new TableView<>(customers);
        custView.getColumns().add(Ui.col("ID",    "customerId", 60));
        custView.getColumns().add(Ui.col("Name",  "fullName",   200));
        custView.getColumns().add(Ui.col("Phone", "phone",      170));
        custView.getColumns().add(Ui.col("Email", "email",      220));
        custView.getColumns().add(Ui.col("Last visit", "lastVisited", 110));
        custView.setPrefHeight(240);
        VBox.setVgrow(custView, Priority.ALWAYS);

        HBox filterRow = new HBox(10, filter, findBtn);
        root.getChildren().addAll(heading, form, registerBtn, status, new Separator(),
                Ui.label("All Customers", 14, Ui.TEXT, true), filterRow, custView);
        tab.setContent(root);
        return tab;
    }

    // ── Tab 4: Notifications ─────────────────────────────────────────────

    private Tab buildNotifTab() {
        Tab tab = new Tab("Notifications");
        VBox root = new VBox(14);
        root.setPadding(new Insets(18));
        root.setStyle(Ui.DARK_BG);
        ListView<String> notifList = new ListView<>(alerts);
        notifList.setPlaceholder(new Label("No alerts today."));
        VBox.setVgrow(notifList, Priority.ALWAYS);
        root.getChildren().addAll(
                Ui.label("Reservation Alerts (background daemon)", 18, Ui.ACCENT, true),
                Ui.label("Reminders appear 30 minutes before each booking; cancellations are listed too.", 12, Ui.MUTED, false),
                notifList);
        tab.setContent(root);
        return tab;
    }

    // ── Async loaders ─────────────────────────────────────────────────────

    private void loadReservations() {
        Ui.async(() -> reservationDAO.findByBranch(branchId), reservations::setAll,
                e -> System.err.println("loadReservations: " + Ui.messageOf(e)));
    }

    private void loadCustomers() {
        Ui.async(customerDAO::findAll, customers::setAll,
                e -> System.err.println("loadCustomers: " + Ui.messageOf(e)));
    }

    /** Alerts created earlier today (e.g. before this receptionist signed in). */
    private void loadTodaysAlerts() {
        Ui.async(() -> notificationDAO.findSince(LocalDate.now().atStartOfDay()), list -> {
            List<String> lines = new ArrayList<>();
            for (Notification n : list) {
                String at = n.getCreatedAt() != null ? n.getCreatedAt().format(Ui.TIME) : "--:--";
                lines.add(at + "  " + n.getContent());
            }
            alerts.addAll(lines);
        }, e -> System.err.println("loadTodaysAlerts: " + Ui.messageOf(e)));
    }

    private static String timeNow() {
        return LocalTime.now().format(Ui.TIME);
    }
}
