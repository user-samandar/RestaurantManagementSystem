package com.restaurant.controller;

import com.restaurant.dao.BranchDAO;
import com.restaurant.dao.MenuDAO;
import com.restaurant.dao.OrderDAO;
import com.restaurant.dao.ReportDAO;
import com.restaurant.dao.ReservationDAO;
import com.restaurant.dao.TableDAO;
import com.restaurant.dao.UserDAO;
import com.restaurant.model.Branch;
import com.restaurant.model.MenuItem;
import com.restaurant.model.MenuSection;
import com.restaurant.model.RestaurantTable;
import com.restaurant.model.User;
import com.restaurant.model.enums.TableStatus;
import com.restaurant.model.enums.UserRole;
import com.restaurant.util.InputRules;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Manager Dashboard — overview, workers, branches, tables and menus.
 *
 * <ul>
 *   <li><b>Overview</b>: today's revenue, open orders, unpaid bills, today's
 *       bookings, table occupancy, 7-day revenue chart and best sellers.</li>
 *   <li><b>Workers</b>: edit, approve new registrations, reset passwords.
 *       A manager cannot delete, deactivate or demote their own account, and
 *       the last active manager can never be removed.</li>
 *   <li><b>Branches / Tables / Menu</b>: full CRUD. Anything that already has
 *       history (orders, bills) is protected from hard deletion — deactivate
 *       a branch or mark a dish unavailable instead.</li>
 * </ul>
 *
 * CRITICAL: every database call runs on a background Thread.
 * Every UI update runs inside Platform.runLater().
 */
public class ManagerDashboard {

    private static final String DARK_BG = "-fx-background-color: #1a1a2e;";
    private static final String CARD_BG = "-fx-background-color: #16213e;";
    private static final String ACCENT  = "#e94560";
    private static final int    MAX_TABLE_SEATS = 20;

    private final User           manager;
    private final UserDAO        userDAO        = new UserDAO();
    private final BranchDAO      branchDAO      = new BranchDAO();
    private final TableDAO       tableDAO       = new TableDAO();
    private final MenuDAO        menuDAO        = new MenuDAO();
    private final OrderDAO       orderDAO       = new OrderDAO();
    private final ReportDAO      reportDAO      = new ReportDAO();
    private final ReservationDAO reservationDAO = new ReservationDAO();

    // Shared lists — branches is referenced by every tab's ComboBox
    private final ObservableList<Branch>          branches = FXCollections.observableArrayList();
    private final ObservableList<User>            workers  = FXCollections.observableArrayList();
    private final ObservableList<RestaurantTable> tables   = FXCollections.observableArrayList();
    private final ObservableList<MenuSection>     sections = FXCollections.observableArrayList();
    private final ObservableList<MenuItem>        items    = FXCollections.observableArrayList();

    private final Stage stage = new Stage();
    private final Label pendingLbl = new Label();
    private ComboBox<Branch> overviewBranch;
    private Label workersStatus;

    private ManagerDashboard(User manager) { this.manager = manager; }

    public static void open(User manager) {
        new ManagerDashboard(manager).show();
    }

    // ── Window setup ─────────────────────────────────────────

    private void show() {
        stage.setTitle("Manager Dashboard — " + manager.getUsername());
        stage.setMinWidth(1100);
        stage.setMinHeight(720);

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.setStyle(DARK_BG);
        tabs.getTabs().addAll(
                buildOverviewTab(),
                buildWorkersTab(),
                buildBranchesTab(),
                buildTablesTab(),
                buildMenuTab(),
                buildAddEmployeeTab()
        );

        BorderPane root = new BorderPane();
        root.setStyle(DARK_BG);
        root.setTop(buildTopBar());
        root.setCenter(tabs);

        stage.setScene(new Scene(root, 1180, 780));
        stage.show();

        // Prime the shared branches list so every tab's ComboBox is populated,
        // then show the first branch in the overview and every worker
        // (workers after branches, so the Branch column can show names).
        new Thread(() -> {
            try {
                List<Branch> list = branchDAO.findAll();
                Platform.runLater(() -> {
                    branches.setAll(list);
                    // Overview starts on the manager's own branch, else the oldest one
                    list.stream()
                            .filter(b -> manager.getBranchId() != null && b.getBranchId() == manager.getBranchId())
                            .findFirst()
                            .or(() -> list.stream().min(java.util.Comparator.comparingInt(Branch::getBranchId)))
                            .ifPresent(overviewBranch::setValue);
                    loadWorkersAsync(null, workersStatus);
                });
            } catch (SQLException ex) {
                Platform.runLater(() -> setErr(pendingLbl, ex.getMessage()));
            }
        }).start();
    }

    private HBox buildTopBar() {
        HBox bar = new HBox(12);
        bar.setPadding(new Insets(10, 18, 10, 18));
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setStyle(CARD_BG);

        Label who = new Label("Manager: " + manager.getDisplayName());
        who.setStyle("-fx-text-fill: #a8a8b3; -fx-font-size: 13;");
        pendingLbl.setStyle("-fx-text-fill: #fbbf24; -fx-font-weight: bold;");
        HBox spacer = new HBox();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button setupBtn = Ui.secondaryButton("Quick Setup");
        setupBtn.setOnAction(e -> AdminDashboard.open(manager, this::refreshAfterSetup));

        Button logoutBtn = styledBtn("Logout");
        logoutBtn.setOnAction(e -> { stage.close(); com.restaurant.Main.showLogin(); });

        bar.getChildren().addAll(who, pendingLbl, spacer, setupBtn, logoutBtn);
        return bar;
    }

    /** Called when the Quick Setup window closes. */
    private void refreshAfterSetup() {
        loadBranchesAsync(new Label());
        loadWorkersAsync(null, workersStatus);
    }

    // ══════════════ TAB 0 — OVERVIEW ═════════════════════════

    private Tab buildOverviewTab() {
        Tab tab = new Tab("Overview");
        VBox root = new VBox(14);
        root.setPadding(new Insets(16));
        root.setStyle(DARK_BG);

        Label heading = label("Branch Overview", 18, ACCENT, true);
        overviewBranch = new ComboBox<>(branches);
        overviewBranch.setPromptText("Select branch");
        overviewBranch.setPrefWidth(240);
        Button refreshBtn = styledBtn("Refresh");
        Label status = new Label(); status.setStyle("-fx-text-fill: #a8a8b3;");
        HBox bar = new HBox(10, label("Branch:", 13, "#e0e0e0", false), overviewBranch, refreshBtn, status);
        bar.setAlignment(Pos.CENTER_LEFT);

        Label revenueToday = statValue();
        Label openOrders   = statValue();
        Label unpaidBills  = statValue();
        Label bookings     = statValue();
        Label occupancy    = statValue();
        HBox stats = new HBox(12,
                statCard("Revenue today", revenueToday),
                statCard("Open orders", openOrders),
                statCard("Bills awaiting payment", unpaidBills),
                statCard("Bookings today", bookings),
                statCard("Tables occupied", occupancy));

        CategoryAxis xAxis = new CategoryAxis();
        NumberAxis   yAxis = new NumberAxis();
        BarChart<String, Number> chart = new BarChart<>(xAxis, yAxis);
        chart.setLegendVisible(false);
        chart.setAnimated(false);
        chart.setPrefHeight(300);
        chart.setStyle("-fx-background-color: #16213e; -fx-padding: 10;");
        VBox chartBox = new VBox(8, label("Revenue — last 7 days (USD)", 14, "#e0e0e0", true), chart);
        VBox.setVgrow(chart, Priority.ALWAYS);
        HBox.setHgrow(chartBox, Priority.ALWAYS);

        ListView<String> topList = new ListView<>();
        topList.setPrefWidth(330);
        topList.setPlaceholder(new Label("No orders in the last 30 days."));
        topList.setStyle("-fx-font-size: 13;");
        VBox topBox = new VBox(8, label("Best sellers — last 30 days", 14, "#e0e0e0", true), topList);
        VBox.setVgrow(topList, Priority.ALWAYS);

        HBox lower = new HBox(14, chartBox, topBox);
        VBox.setVgrow(lower, Priority.ALWAYS);

        Runnable load = () -> {
            Branch b = overviewBranch.getValue();
            if (b == null) { status.setText("Select a branch."); return; }
            int bid = b.getBranchId();
            status.setText("Loading…");
            new Thread(() -> {
                try {
                    double rev  = reportDAO.revenueOn(bid, LocalDate.now());
                    int open    = reportDAO.countOpenOrders(bid);
                    int unpaid  = reportDAO.countUnpaidBills(bid);
                    int booked  = reservationDAO.countForDay(bid, LocalDate.now());
                    int occ     = reportDAO.countOccupiedTables(bid);
                    int total   = reportDAO.countTables(bid);
                    Map<LocalDate, Double> days = reportDAO.revenueByDay(bid, 7);
                    List<ReportDAO.TopItem> top = reportDAO.topItems(bid, 30, 8);
                    int pending = userDAO.countPending();
                    Platform.runLater(() -> {
                        revenueToday.setText(Ui.money(rev));
                        openOrders.setText(String.valueOf(open));
                        unpaidBills.setText(String.valueOf(unpaid));
                        bookings.setText(String.valueOf(booked));
                        occupancy.setText(occ + " / " + total);

                        XYChart.Series<String, Number> series = new XYChart.Series<>();
                        DateTimeFormatter f = DateTimeFormatter.ofPattern("EEE d");
                        days.forEach((d, v) -> series.getData().add(new XYChart.Data<>(d.format(f), v)));
                        chart.getData().setAll(List.of(series));
                        Platform.runLater(() -> styleChart(chart, xAxis, yAxis));   // after the bars exist

                        List<String> lines = new ArrayList<>();
                        int rank = 1;
                        for (ReportDAO.TopItem t : top) {
                            lines.add(String.format("%d. %s — %d sold (%s)", rank++, t.title(), t.quantity(), Ui.money(t.revenue())));
                        }
                        topList.getItems().setAll(lines);
                        showPending(pending);
                        status.setText("Updated " + java.time.LocalTime.now().format(Ui.TIME) + ".");
                    });
                } catch (SQLException ex) {
                    Platform.runLater(() -> setErr(status, ex.getMessage()));
                }
            }).start();
        };
        overviewBranch.valueProperty().addListener((obs, o, n) -> load.run());
        refreshBtn.setOnAction(e -> load.run());

        root.getChildren().addAll(heading, bar, stats, lower);
        ScrollPane scroll = Ui.scroll(root);
        scroll.setFitToHeight(true);
        tab.setContent(scroll);
        return tab;
    }

    /** Dark-theme the chart once its parts exist (they are created on first layout). */
    private void styleChart(BarChart<String, Number> chart, CategoryAxis x, NumberAxis y) {
        x.setTickLabelFill(javafx.scene.paint.Color.web("#a8a8b3"));
        y.setTickLabelFill(javafx.scene.paint.Color.web("#a8a8b3"));
        javafx.scene.Node plot = chart.lookup(".chart-plot-background");
        if (plot != null) plot.setStyle("-fx-background-color: #1a1a2e;");
        for (javafx.scene.Node n : chart.lookupAll(".axis-label")) n.setStyle("-fx-text-fill: #a8a8b3;");
        for (javafx.scene.Node n : chart.lookupAll(".chart-bar")) n.setStyle("-fx-bar-fill: #e94560;");
        for (javafx.scene.Node n : chart.lookupAll(".chart-horizontal-grid-lines")) n.setStyle("-fx-stroke: #24304f;");
        for (javafx.scene.Node n : chart.lookupAll(".chart-vertical-grid-lines")) n.setStyle("-fx-stroke: transparent;");
    }

    private Label statValue() {
        Label l = new Label("—");
        l.setFont(Font.font("System", FontWeight.BOLD, 24));
        l.setStyle("-fx-text-fill: #e0e0e0;");
        return l;
    }

    private VBox statCard(String title, Label value) {
        Label t = new Label(title);
        t.setStyle("-fx-text-fill: #a8a8b3; -fx-font-size: 12;");
        VBox card = new VBox(6, t, value);
        card.setPadding(new Insets(14));
        card.setPrefWidth(200);
        card.setStyle(CARD_BG + " -fx-background-radius: 8;");
        HBox.setHgrow(card, Priority.ALWAYS);
        return card;
    }

    private void showPending(int pending) {
        pendingLbl.setText(pending > 0 ? pending + " account(s) waiting for approval — see Workers" : "");
    }

    // ══════════════ TAB 1 — WORKERS ══════════════════════════

    private Tab buildWorkersTab() {
        Tab tab = new Tab("Workers");
        VBox root = new VBox(12);
        root.setPadding(new Insets(16));
        root.setStyle(DARK_BG);

        Label heading   = label("Worker Management", 18, ACCENT, true);
        Label tabStatus = new Label();
        tabStatus.setStyle("-fx-text-fill: #4ade80;");
        workersStatus = tabStatus;

        // Filter bar
        ComboBox<Branch> filterBranch = new ComboBox<>(branches);
        filterBranch.setPromptText("All Branches");
        filterBranch.setPrefWidth(220);
        Button loadBtn = styledBtn("Load Workers");
        Button allBtn  = Ui.secondaryButton("Show All");
        HBox filterBar = new HBox(10,
                label("Branch:", 13, "#e0e0e0", false), filterBranch, loadBtn, allBtn, tabStatus);
        filterBar.setAlignment(Pos.CENTER_LEFT);

        // Workers table
        TableView<User> workerTable = new TableView<>(workers);
        workerTable.setStyle(CARD_BG);
        workerTable.getColumns().add(col("ID",        "userId",   50));
        workerTable.getColumns().add(col("Username",  "username", 130));
        workerTable.getColumns().add(col("Full Name", "fullName", 160));
        workerTable.getColumns().add(col("Role",      "role",     110));
        workerTable.getColumns().add(Ui.computed("Branch", 120, (User u) -> branchName(u.getBranchId())));
        workerTable.getColumns().add(Ui.computed("Status", 120, (User u) -> u.isActive() ? "Active" : "Pending / inactive"));
        workerTable.setPlaceholder(new Label("No workers loaded."));
        VBox.setVgrow(workerTable, Priority.ALWAYS);

        // Edit panel (right side)
        TextField     editName   = new TextField();
        ComboBox<UserRole> editRole = new ComboBox<>();
        editRole.getItems().addAll(
                UserRole.RECEPTIONIST, UserRole.WAITER,
                UserRole.CASHIER, UserRole.CHEF, UserRole.MANAGER);
        editRole.setPrefWidth(180);
        ComboBox<Branch> editBranch = new ComboBox<>(branches);
        editBranch.setPrefWidth(180);
        editBranch.setPromptText("No branch (all)");
        CheckBox editActive = new CheckBox("Active");
        editActive.setStyle("-fx-text-fill: #e0e0e0;");
        PasswordField newPassField = new PasswordField();
        newPassField.setPromptText("New password");
        Label editStatus = new Label();
        editStatus.setStyle("-fx-text-fill: #a8a8b3;");
        editStatus.setWrapText(true);

        Button approveBtn = Ui.button("Approve Account");
        Button saveBtn   = styledBtn("Save Changes");
        Button setPwdBtn = styledBtn("Set Password");
        Button deleteBtn = dangerBtn("Delete Worker");

        GridPane editForm = new GridPane();
        editForm.setHgap(8); editForm.setVgap(8);
        formRow(editForm, 0, "Full Name:", editName);
        formRow(editForm, 1, "Role:",      editRole);
        formRow(editForm, 2, "Branch:",    editBranch);
        editForm.add(editActive, 1, 3);

        VBox editPanel = new VBox(10,
                label("Edit Selected Worker", 14, "#e0e0e0", true),
                approveBtn,
                editForm, saveBtn,
                new Separator(),
                label("Change Password", 13, "#e0e0e0", true),
                newPassField, setPwdBtn,
                new Separator(),
                deleteBtn, editStatus);
        editPanel.setPadding(new Insets(12));
        editPanel.setStyle(CARD_BG);
        editPanel.setPrefWidth(292);
        editPanel.setMinWidth(292);

        // Populate edit panel when a row is selected
        workerTable.getSelectionModel().selectedItemProperty().addListener((obs, old, sel) -> {
            if (sel == null) return;
            editName.setText(sel.getFullName() != null ? sel.getFullName() : "");
            editRole.setValue(sel.getRole());
            // Always reset first — a worker without a branch must not inherit the previous selection
            editBranch.setValue(null);
            branches.stream()
                    .filter(b -> sel.getBranchId() != null && b.getBranchId() == sel.getBranchId())
                    .findFirst().ifPresent(editBranch::setValue);
            editActive.setSelected(sel.isActive());
            approveBtn.setDisable(sel.isActive());
            editStatus.setStyle("-fx-text-fill: #a8a8b3;");
            editStatus.setText("Editing: " + sel.getUsername()
                    + (sel.getEmail() != null ? " · " + sel.getEmail() : ""));
        });

        // Approve a self-registered account
        approveBtn.setOnAction(e -> {
            User sel = workerTable.getSelectionModel().getSelectedItem();
            if (sel == null) { setErr(editStatus, "Select a worker first."); return; }
            if (sel.isActive()) { setErr(editStatus, sel.getUsername() + " is already active."); return; }
            new Thread(() -> {
                try {
                    userDAO.setActive(sel.getUserId(), true);
                    Platform.runLater(() -> {
                        setOk(editStatus, "Approved " + sel.getUsername() + " — they can sign in now.");
                        loadWorkersAsync(filterBranch.getValue(), tabStatus);
                    });
                } catch (SQLException ex) {
                    Platform.runLater(() -> setErr(editStatus, ex.getMessage()));
                }
            }).start();
        });

        // Save changes
        saveBtn.setOnAction(e -> {
            User sel = workerTable.getSelectionModel().getSelectedItem();
            if (sel == null) { setErr(editStatus, "Select a worker first."); return; }
            boolean self = sel.getUserId() == manager.getUserId();
            if (self && !editActive.isSelected()) { setErr(editStatus, "You cannot deactivate your own account."); return; }
            if (self && editRole.getValue() != UserRole.MANAGER) { setErr(editStatus, "You cannot remove your own manager role."); return; }
            UserRole newRole = editRole.getValue() != null ? editRole.getValue() : sel.getRole();
            Integer newBranch = editBranch.getValue() != null ? editBranch.getValue().getBranchId() : null;
            if (newBranch == null && newRole != UserRole.MANAGER) {
                setErr(editStatus, "Staff other than managers must belong to a branch."); return;
            }
            boolean removesManager = sel.getRole() == UserRole.MANAGER && sel.isActive()
                    && (newRole != UserRole.MANAGER || !editActive.isSelected());
            String newName = editName.getText().trim();
            boolean newActive = editActive.isSelected();
            new Thread(() -> {
                try {
                    if (removesManager && userDAO.countOtherActiveManagers(sel.getUserId()) == 0) {
                        Platform.runLater(() -> setErr(editStatus, "This is the last active manager — keep at least one."));
                        return;
                    }
                    sel.setFullName(newName);
                    sel.setRole(newRole);
                    sel.setBranchId(newBranch);
                    sel.setActive(newActive);
                    userDAO.update(sel);
                    Platform.runLater(() -> {
                        setOk(editStatus, "Saved: " + sel.getUsername());
                        loadWorkersAsync(filterBranch.getValue(), tabStatus);
                    });
                } catch (SQLException ex) {
                    Platform.runLater(() -> setErr(editStatus, ex.getMessage()));
                }
            }).start();
        });

        // Change password
        setPwdBtn.setOnAction(e -> {
            User sel = workerTable.getSelectionModel().getSelectedItem();
            if (sel == null)              { setErr(editStatus, "Select a worker first."); return; }
            String problem = InputRules.checkPassword(newPassField.getText());
            if (problem != null) { setErr(editStatus, problem); return; }
            String pwd = newPassField.getText();
            new Thread(() -> {
                try {
                    userDAO.changePassword(sel.getUserId(), pwd);
                    Platform.runLater(() -> {
                        setOk(editStatus, "Password updated for " + sel.getUsername());
                        newPassField.clear();
                    });
                } catch (SQLException ex) {
                    Platform.runLater(() -> setErr(editStatus, ex.getMessage()));
                }
            }).start();
        });

        // Delete with confirmation
        deleteBtn.setOnAction(e -> {
            User sel = workerTable.getSelectionModel().getSelectedItem();
            if (sel == null) { setErr(editStatus, "Select a worker first."); return; }
            if (sel.getUserId() == manager.getUserId()) { setErr(editStatus, "You cannot delete your own account."); return; }
            confirm("Delete worker \"" + sel.getUsername() + "\"? This cannot be undone.\n"
                    + "Tip: unticking Active keeps their history instead.")
                    .ifPresent(bt -> {
                        if (bt != ButtonType.OK) return;
                        new Thread(() -> {
                            try {
                                if (sel.getRole() == UserRole.MANAGER && sel.isActive()
                                        && userDAO.countOtherActiveManagers(sel.getUserId()) == 0) {
                                    Platform.runLater(() -> setErr(editStatus, "This is the last active manager — keep at least one."));
                                    return;
                                }
                                userDAO.delete(sel.getUserId());
                                Platform.runLater(() -> {
                                    workers.remove(sel);
                                    setOk(editStatus, "Deleted: " + sel.getUsername());
                                });
                            } catch (SQLException ex) {
                                Platform.runLater(() -> setErr(editStatus, ex.getMessage()));
                            }
                        }).start();
                    });
        });

        loadBtn.setOnAction(e -> loadWorkersAsync(filterBranch.getValue(), tabStatus));
        allBtn.setOnAction(e -> { filterBranch.setValue(null); loadWorkersAsync(null, tabStatus); });

        HBox content = new HBox(10, workerTable, editPanel);
        HBox.setHgrow(workerTable, Priority.ALWAYS);
        VBox.setVgrow(content, Priority.ALWAYS);

        root.getChildren().addAll(heading, filterBar, content);
        tab.setContent(root);
        return tab;
    }

    // ══════════════ TAB 2 — BRANCHES ═════════════════════════

    private Tab buildBranchesTab() {
        Tab tab = new Tab("Branches");
        VBox root = new VBox(12);
        root.setPadding(new Insets(16));
        root.setStyle(DARK_BG);

        Label heading   = label("Branch Management", 18, ACCENT, true);
        Label tabStatus = new Label(); tabStatus.setStyle("-fx-text-fill: #4ade80;");

        // Separate list for this table — may include inactive rows.
        // The shared `branches` list (used by all ComboBoxes) stays active-only.
        ObservableList<Branch> displayBranches = FXCollections.observableArrayList();

        TableView<Branch> branchTable = new TableView<>(displayBranches);
        branchTable.setStyle(CARD_BG);
        branchTable.getColumns().add(col("ID",       "branchId", 50));
        branchTable.getColumns().add(col("Name",     "name",     200));
        branchTable.getColumns().add(col("Location", "location", 260));
        branchTable.getColumns().add(col("Active",   "active",   65));
        branchTable.setPrefHeight(260);

        CheckBox showInactiveChk = new CheckBox("Show Inactive");
        showInactiveChk.setStyle("-fx-text-fill: #e0e0e0;");

        Button deactivateBtn  = styledBtn("Deactivate");
        Button reactivateBtn  = styledBtn("Reactivate");
        Button deleteBtn      = dangerBtn("Delete Branch");
        Button refreshBtn     = styledBtn("Refresh");

        // Reloads only the display list, respecting the "Show Inactive" toggle.
        // Also refreshes the shared `branches` list (active-only) for ComboBoxes.
        Runnable reloadDisplay = () -> {
            boolean incl = showInactiveChk.isSelected();
            new Thread(() -> {
                try {
                    List<Branch> display = branchDAO.findAll(incl);
                    List<Branch> active  = incl ? branchDAO.findAll(false) : display;
                    Platform.runLater(() -> {
                        displayBranches.setAll(display);
                        branches.setAll(active);
                        tabStatus.setStyle("-fx-text-fill: #a8a8b3;");
                        tabStatus.setText(display.size() + " branch(es)"
                                + (incl ? " (including inactive)" : "") + ".");
                    });
                } catch (SQLException ex) {
                    Platform.runLater(() -> setErr(tabStatus, ex.getMessage()));
                }
            }).start();
        };

        showInactiveChk.setOnAction(e -> reloadDisplay.run());
        refreshBtn.setOnAction(e -> reloadDisplay.run());

        deactivateBtn.setOnAction(e -> {
            Branch sel = branchTable.getSelectionModel().getSelectedItem();
            if (sel == null)       { setErr(tabStatus, "Select a branch first."); return; }
            if (!sel.isActive())   { setErr(tabStatus, "Already inactive."); return; }
            new Thread(() -> {
                try {
                    branchDAO.setActive(sel.getBranchId(), false);
                    Platform.runLater(() -> {
                        setOk(tabStatus, "Deactivated: " + sel.getName());
                        reloadDisplay.run();
                    });
                } catch (SQLException ex) {
                    Platform.runLater(() -> setErr(tabStatus, ex.getMessage()));
                }
            }).start();
        });

        reactivateBtn.setOnAction(e -> {
            Branch sel = branchTable.getSelectionModel().getSelectedItem();
            if (sel == null)     { setErr(tabStatus, "Select a branch first."); return; }
            if (sel.isActive())  { setErr(tabStatus, "Branch is already active."); return; }
            new Thread(() -> {
                try {
                    branchDAO.setActive(sel.getBranchId(), true);
                    Platform.runLater(() -> {
                        setOk(tabStatus, "Reactivated: " + sel.getName());
                        reloadDisplay.run();
                    });
                } catch (SQLException ex) {
                    Platform.runLater(() -> setErr(tabStatus, ex.getMessage()));
                }
            }).start();
        });

        deleteBtn.setOnAction(e -> {
            Branch sel = branchTable.getSelectionModel().getSelectedItem();
            if (sel == null) { setErr(tabStatus, "Select a branch first."); return; }
            new Thread(() -> {
                try {
                    boolean busy = branchDAO.hasDependents(sel.getBranchId());
                    Platform.runLater(() -> {
                        if (busy) {
                            setErr(tabStatus, sel.getName() + " still has tables or staff (and their history). "
                                    + "Deactivate it instead.");
                            return;
                        }
                        confirm("Permanently delete branch \"" + sel.getName() + "\"? This cannot be undone.")
                                .ifPresent(bt -> {
                                    if (bt != ButtonType.OK) return;
                                    new Thread(() -> {
                                        try {
                                            branchDAO.delete(sel.getBranchId());
                                            Platform.runLater(() -> {
                                                setOk(tabStatus, "Deleted: " + sel.getName());
                                                reloadDisplay.run();
                                            });
                                        } catch (SQLException ex) {
                                            Platform.runLater(() -> setErr(tabStatus, ex.getMessage()));
                                        }
                                    }).start();
                                });
                    });
                } catch (SQLException ex) {
                    Platform.runLater(() -> setErr(tabStatus, ex.getMessage()));
                }
            }).start();
        });

        HBox actionBar = new HBox(10, deactivateBtn, reactivateBtn, deleteBtn,
                refreshBtn, showInactiveChk, tabStatus);
        actionBar.setAlignment(Pos.CENTER_LEFT);

        // Add branch form
        TextField nameField = new TextField(); nameField.setPromptText("Branch name");
        TextField locField  = new TextField(); locField.setPromptText("Address / location");
        locField.setPrefWidth(250);
        Label addStatus = new Label(); addStatus.setStyle("-fx-text-fill: #4ade80;");
        Button addBtn = styledBtn("Add Branch");

        addBtn.setOnAction(e -> {
            if (nameField.getText().isBlank()) { setErr(addStatus, "Name required."); return; }
            Branch b = new Branch();
            b.setName(nameField.getText().trim());
            b.setLocation(locField.getText().trim());
            new Thread(() -> {
                try {
                    branchDAO.insert(b);
                    Platform.runLater(() -> {
                        setOk(addStatus, "Created: " + b.getName() + " (ID " + b.getBranchId() + ")");
                        nameField.clear(); locField.clear();
                        reloadDisplay.run();
                    });
                } catch (SQLException ex) {
                    Platform.runLater(() -> setErr(addStatus, ex.getMessage()));
                }
            }).start();
        });

        HBox addForm = new HBox(10, nameField, locField, addBtn, addStatus);
        addForm.setAlignment(Pos.CENTER_LEFT);

        // Initial load
        reloadDisplay.run();

        root.getChildren().addAll(heading, branchTable, actionBar,
                new Separator(), label("Add New Branch", 14, "#e0e0e0", true), addForm);
        tab.setContent(root);
        return tab;
    }

    // ══════════════ TAB 3 — TABLES ═══════════════════════════

    private Tab buildTablesTab() {
        Tab tab = new Tab("Tables");
        VBox root = new VBox(12);
        root.setPadding(new Insets(16));
        root.setStyle(DARK_BG);

        Label heading   = label("Table Management", 18, ACCENT, true);
        Label tabStatus = new Label(); tabStatus.setStyle("-fx-text-fill: #4ade80;");

        ComboBox<Branch> branchSel = new ComboBox<>(branches);
        branchSel.setPromptText("Select branch"); branchSel.setPrefWidth(220);
        branchSel.valueProperty().addListener((obs, o, n) -> {
            if (n != null) loadTablesAsync(n.getBranchId(), tabStatus);
        });
        Button loadBtn = styledBtn("Load Tables");
        HBox filterBar = new HBox(10,
                label("Branch:", 13, "#e0e0e0", false), branchSel, loadBtn, tabStatus);
        filterBar.setAlignment(Pos.CENTER_LEFT);

        TableView<RestaurantTable> tableView = new TableView<>(tables);
        tableView.setStyle(CARD_BG);
        tableView.getColumns().add(col("ID",       "tableId",            55));
        tableView.getColumns().add(col("Table #",  "tableNumber",        100));
        tableView.getColumns().add(col("Capacity", "maxCapacity",        90));
        tableView.getColumns().add(col("Location", "locationIdentifier", 200));
        tableView.getColumns().add(col("Status",   "status",             110));
        VBox.setVgrow(tableView, Priority.ALWAYS);

        Button deleteBtn  = dangerBtn("Delete Selected");
        Button refreshBtn = styledBtn("Refresh");

        deleteBtn.setOnAction(e -> {
            RestaurantTable sel = tableView.getSelectionModel().getSelectedItem();
            if (sel == null) { setErr(tabStatus, "Select a table first."); return; }
            new Thread(() -> {
                try {
                    int history = orderDAO.countByTable(sel.getTableId()) + tableDAO.countReservations(sel.getTableId());
                    Platform.runLater(() -> {
                        if (history > 0) {
                            setErr(tabStatus, "Table " + sel.getTableNumber() + " has orders or reservations on record "
                                    + "and is kept for the history.");
                            return;
                        }
                        confirm("Delete table " + sel.getTableNumber() + "? All its seats will also be removed.")
                                .ifPresent(bt -> {
                                    if (bt != ButtonType.OK) return;
                                    new Thread(() -> {
                                        try {
                                            tableDAO.delete(sel.getTableId());
                                            Platform.runLater(() -> {
                                                tables.remove(sel);
                                                setOk(tabStatus, "Deleted table " + sel.getTableNumber());
                                            });
                                        } catch (SQLException ex) {
                                            Platform.runLater(() -> setErr(tabStatus, ex.getMessage()));
                                        }
                                    }).start();
                                });
                    });
                } catch (SQLException ex) {
                    Platform.runLater(() -> setErr(tabStatus, ex.getMessage()));
                }
            }).start();
        });

        loadBtn.setOnAction(e -> {
            if (branchSel.getValue() != null)
                loadTablesAsync(branchSel.getValue().getBranchId(), tabStatus);
            else setErr(tabStatus, "Select a branch.");
        });
        refreshBtn.setOnAction(e -> {
            if (branchSel.getValue() != null)
                loadTablesAsync(branchSel.getValue().getBranchId(), tabStatus);
        });

        HBox actionBar = new HBox(10, deleteBtn, refreshBtn);
        actionBar.setAlignment(Pos.CENTER_LEFT);

        // Add table form
        GridPane form = new GridPane(); form.setHgap(10); form.setVgap(8);
        TextField numField = new TextField(); numField.setPromptText("e.g. T-01");
        TextField capField = new TextField(); capField.setPromptText("Seats (1–" + MAX_TABLE_SEATS + ")");
        TextField locFld   = new TextField(); locFld.setPromptText("e.g. Window Side");
        formRow(form, 0, "Table #:",   numField);
        formRow(form, 1, "Capacity:",  capField);
        formRow(form, 2, "Location:",  locFld);

        Label addStatus = new Label(); addStatus.setStyle("-fx-text-fill: #4ade80;");
        Button addBtn = styledBtn("Add Table");
        addBtn.setOnAction(e -> {
            Branch branch = branchSel.getValue();
            if (branch == null) { setErr(addStatus, "Select a branch first."); return; }
            if (numField.getText().isBlank() || capField.getText().isBlank()) {
                setErr(addStatus, "Table # and capacity required."); return;
            }
            int cap;
            try {
                cap = Integer.parseInt(capField.getText().trim());
            } catch (NumberFormatException nfe) {
                setErr(addStatus, "Capacity must be a number."); return;
            }
            if (cap < 1 || cap > MAX_TABLE_SEATS) {
                setErr(addStatus, "Capacity must be between 1 and " + MAX_TABLE_SEATS + "."); return;
            }
            RestaurantTable t = new RestaurantTable();
            t.setBranchId(branch.getBranchId());
            t.setTableNumber(numField.getText().trim());
            t.setMaxCapacity(cap);
            t.setLocationIdentifier(locFld.getText().trim());
            t.setStatus(TableStatus.FREE);
            new Thread(() -> {
                try {
                    if (tableDAO.existsNumber(branch.getBranchId(), t.getTableNumber())) {
                        Platform.runLater(() -> setErr(addStatus, branch.getName() + " already has a table "
                                + t.getTableNumber() + "."));
                        return;
                    }
                    tableDAO.insert(t);
                    Platform.runLater(() -> {
                        setOk(addStatus, "Added: " + t.getTableNumber()
                                + " (ID " + t.getTableId() + ", " + cap + " seats)");
                        numField.clear(); capField.clear(); locFld.clear();
                        loadTablesAsync(branch.getBranchId(), tabStatus);
                    });
                } catch (SQLException ex) {
                    Platform.runLater(() -> setErr(addStatus, ex.getMessage()));
                }
            }).start();
        });

        root.getChildren().addAll(heading, filterBar, tableView, actionBar,
                new Separator(), label("Add Table", 14, "#e0e0e0", true),
                form, addBtn, addStatus);
        tab.setContent(root);
        return tab;
    }

    // ══════════════ TAB 4 — MENU ═════════════════════════════

    private Tab buildMenuTab() {
        Tab tab = new Tab("Menu");
        VBox root = new VBox(12);
        root.setPadding(new Insets(16));
        root.setStyle(DARK_BG);

        Label heading      = label("Menu Management", 18, ACCENT, true);
        Label globalStatus = new Label(); globalStatus.setStyle("-fx-text-fill: #4ade80;");

        ComboBox<Branch> branchSel = new ComboBox<>(branches);
        branchSel.setPromptText("Select branch"); branchSel.setPrefWidth(220);
        branchSel.valueProperty().addListener((obs, o, n) -> {
            if (n != null) loadSectionsAsync(n.getBranchId(), globalStatus);
        });
        Button loadMenuBtn = styledBtn("Load Menu");
        HBox branchBar = new HBox(10,
                label("Branch:", 13, "#e0e0e0", false), branchSel, loadMenuBtn, globalStatus);
        branchBar.setAlignment(Pos.CENTER_LEFT);

        // ── Sections panel (left) ──────────────────────────
        ListView<MenuSection> sectionList = new ListView<>(sections);
        sectionList.setPrefHeight(200);
        sectionList.setStyle(CARD_BG);

        TextField secTitle = new TextField(); secTitle.setPromptText("Section title");
        TextField secDesc  = new TextField(); secDesc.setPromptText("Description");
        Label secStatus = new Label(); secStatus.setStyle("-fx-text-fill: #4ade80;");
        secStatus.setWrapText(true);

        Button addSecBtn  = styledBtn("Add");
        Button saveSecBtn = styledBtn("Save Edit");
        Button delSecBtn  = dangerBtn("Delete");

        // Populate fields + load items when section is selected
        sectionList.getSelectionModel().selectedItemProperty().addListener((obs, old, sel) -> {
            if (sel == null) return;
            secTitle.setText(sel.getTitle());
            secDesc.setText(sel.getDescription() != null ? sel.getDescription() : "");
            items.clear();
            loadItemsAsync(sel.getSectionId(), globalStatus);
        });

        addSecBtn.setOnAction(e -> {
            Branch branch = branchSel.getValue();
            if (branch == null) { setErr(secStatus, "Select branch first."); return; }
            if (secTitle.getText().isBlank()) { setErr(secStatus, "Title required."); return; }
            new Thread(() -> {
                try {
                    com.restaurant.model.Menu menu = menuDAO.getOrCreateMenu(branch.getBranchId());
                    MenuSection sec = new MenuSection(0, menu.getMenuId(),
                            secTitle.getText().trim(), secDesc.getText().trim());
                    menuDAO.insertSection(sec);
                    Platform.runLater(() -> {
                        setOk(secStatus, "Added: " + sec.getTitle());
                        secTitle.clear(); secDesc.clear();
                        loadSectionsAsync(branch.getBranchId(), globalStatus);
                    });
                } catch (SQLException ex) {
                    Platform.runLater(() -> setErr(secStatus, ex.getMessage()));
                }
            }).start();
        });

        saveSecBtn.setOnAction(e -> {
            MenuSection sel = sectionList.getSelectionModel().getSelectedItem();
            if (sel == null) { setErr(secStatus, "Select section first."); return; }
            if (secTitle.getText().isBlank()) { setErr(secStatus, "Title required."); return; }
            sel.setTitle(secTitle.getText().trim());
            sel.setDescription(secDesc.getText().trim());
            new Thread(() -> {
                try {
                    menuDAO.updateSection(sel);
                    Platform.runLater(() -> {
                        setOk(secStatus, "Updated: " + sel.getTitle());
                        if (branchSel.getValue() != null)
                            loadSectionsAsync(branchSel.getValue().getBranchId(), globalStatus);
                    });
                } catch (SQLException ex) {
                    Platform.runLater(() -> setErr(secStatus, ex.getMessage()));
                }
            }).start();
        });

        delSecBtn.setOnAction(e -> {
            MenuSection sel = sectionList.getSelectionModel().getSelectedItem();
            if (sel == null) { setErr(secStatus, "Select section first."); return; }
            new Thread(() -> {
                try {
                    boolean used = menuDAO.isSectionUsed(sel.getSectionId());
                    Platform.runLater(() -> {
                        if (used) {
                            setErr(secStatus, "Dishes in \"" + sel.getTitle() + "\" appear on past orders. "
                                    + "Mark them unavailable instead.");
                            return;
                        }
                        confirm("Delete section \"" + sel.getTitle() + "\" and ALL its items?")
                                .ifPresent(bt -> {
                                    if (bt != ButtonType.OK) return;
                                    new Thread(() -> {
                                        try {
                                            menuDAO.deleteSection(sel.getSectionId());
                                            Platform.runLater(() -> {
                                                sections.remove(sel);
                                                items.clear();
                                                setOk(secStatus, "Deleted: " + sel.getTitle());
                                            });
                                        } catch (SQLException ex) {
                                            Platform.runLater(() -> setErr(secStatus, ex.getMessage()));
                                        }
                                    }).start();
                                });
                    });
                } catch (SQLException ex) {
                    Platform.runLater(() -> setErr(secStatus, ex.getMessage()));
                }
            }).start();
        });

        VBox secPanel = new VBox(8,
                label("Sections", 14, "#e0e0e0", true),
                sectionList,
                label("Title:", 12, "#a8a8b3", false), secTitle,
                label("Description:", 12, "#a8a8b3", false), secDesc,
                new HBox(6, addSecBtn, saveSecBtn, delSecBtn),
                secStatus);
        secPanel.setPrefWidth(280); secPanel.setMinWidth(280);
        secPanel.setPadding(new Insets(10));
        secPanel.setStyle(CARD_BG);

        // ── Items panel (right) ───────────────────────────
        TableView<MenuItem> itemTable = new TableView<>(items);
        itemTable.setStyle(CARD_BG);
        itemTable.getColumns().add(col("ID",    "itemId",    50));
        itemTable.getColumns().add(col("Title", "title",     200));
        itemTable.getColumns().add(Ui.moneyCol("Price", 80, MenuItem::getPrice));
        itemTable.getColumns().add(Ui.computed("Available", 80, (MenuItem m) -> m.isAvailable() ? "Yes" : "No"));
        itemTable.setPrefHeight(180);

        TextField itemTitle = new TextField(); itemTitle.setPromptText("Item title");
        TextField itemDesc  = new TextField(); itemDesc.setPromptText("Description");
        TextField itemPrice = new TextField(); itemPrice.setPromptText("Price e.g. 9.99");
        CheckBox  itemAvail = new CheckBox("Available");
        itemAvail.setSelected(true); itemAvail.setStyle("-fx-text-fill: #e0e0e0;");
        Label itemStatus = new Label(); itemStatus.setStyle("-fx-text-fill: #4ade80;");
        itemStatus.setWrapText(true);

        itemTable.getSelectionModel().selectedItemProperty().addListener((obs, old, sel) -> {
            if (sel == null) return;
            itemTitle.setText(sel.getTitle());
            itemDesc.setText(sel.getDescription() != null ? sel.getDescription() : "");
            itemPrice.setText(String.format(java.util.Locale.ROOT, "%.2f", sel.getPrice()));
            itemAvail.setSelected(sel.isAvailable());
        });

        Button addItemBtn  = styledBtn("Add Item");
        Button saveItemBtn = styledBtn("Save Edit");
        Button delItemBtn  = dangerBtn("Delete");

        addItemBtn.setOnAction(e -> {
            MenuSection secSel = sectionList.getSelectionModel().getSelectedItem();
            if (secSel == null) { setErr(itemStatus, "Select a section first."); return; }
            if (itemTitle.getText().isBlank() || itemPrice.getText().isBlank()) {
                setErr(itemStatus, "Title and price required."); return;
            }
            Double price = parsePrice(itemPrice.getText(), itemStatus);
            if (price == null) return;
            MenuItem item = new MenuItem(0, secSel.getSectionId(),
                    itemTitle.getText().trim(), itemDesc.getText().trim(), price);
            item.setAvailable(itemAvail.isSelected());
            new Thread(() -> {
                try {
                    menuDAO.insertItem(item);
                    Platform.runLater(() -> {
                        setOk(itemStatus, "Added: " + item.getTitle());
                        itemTitle.clear(); itemDesc.clear(); itemPrice.clear();
                        loadItemsAsync(secSel.getSectionId(), globalStatus);
                    });
                } catch (SQLException ex) {
                    Platform.runLater(() -> setErr(itemStatus, ex.getMessage()));
                }
            }).start();
        });

        saveItemBtn.setOnAction(e -> {
            MenuItem selItem = itemTable.getSelectionModel().getSelectedItem();
            if (selItem == null) { setErr(itemStatus, "Select an item first."); return; }
            if (itemTitle.getText().isBlank() || itemPrice.getText().isBlank()) {
                setErr(itemStatus, "Title and price required."); return;
            }
            Double price = parsePrice(itemPrice.getText(), itemStatus);
            if (price == null) return;
            selItem.setTitle(itemTitle.getText().trim());
            selItem.setDescription(itemDesc.getText().trim());
            selItem.setPrice(price);
            selItem.setAvailable(itemAvail.isSelected());
            new Thread(() -> {
                try {
                    menuDAO.updateItem(selItem);
                    Platform.runLater(() -> {
                        setOk(itemStatus, "Updated: " + selItem.getTitle()
                                + " (new price applies to new orders only)");
                        MenuSection secSel = sectionList.getSelectionModel().getSelectedItem();
                        if (secSel != null) loadItemsAsync(secSel.getSectionId(), globalStatus);
                    });
                } catch (SQLException ex) {
                    Platform.runLater(() -> setErr(itemStatus, ex.getMessage()));
                }
            }).start();
        });

        delItemBtn.setOnAction(e -> {
            MenuItem selItem = itemTable.getSelectionModel().getSelectedItem();
            if (selItem == null) { setErr(itemStatus, "Select an item."); return; }
            new Thread(() -> {
                try {
                    boolean used = menuDAO.isItemUsed(selItem.getItemId());
                    Platform.runLater(() -> {
                        if (used) {
                            setErr(itemStatus, "\"" + selItem.getTitle() + "\" appears on past orders. "
                                    + "Untick Available and save instead.");
                            return;
                        }
                        confirm("Delete \"" + selItem.getTitle() + "\" from the menu?").ifPresent(bt -> {
                            if (bt != ButtonType.OK) return;
                            new Thread(() -> {
                                try {
                                    menuDAO.deleteItem(selItem.getItemId());
                                    Platform.runLater(() -> {
                                        items.remove(selItem);
                                        setOk(itemStatus, "Deleted: " + selItem.getTitle());
                                    });
                                } catch (SQLException ex) {
                                    Platform.runLater(() -> setErr(itemStatus, ex.getMessage()));
                                }
                            }).start();
                        });
                    });
                } catch (SQLException ex) {
                    Platform.runLater(() -> setErr(itemStatus, ex.getMessage()));
                }
            }).start();
        });

        GridPane itemForm = new GridPane(); itemForm.setHgap(8); itemForm.setVgap(6);
        formRow(itemForm, 0, "Title:",    itemTitle);
        formRow(itemForm, 1, "Desc:",     itemDesc);
        formRow(itemForm, 2, "Price ($):", itemPrice);
        itemForm.add(itemAvail, 1, 3);

        VBox itemPanel = new VBox(8,
                label("Menu Items", 14, "#e0e0e0", true),
                itemTable, itemForm,
                new HBox(6, addItemBtn, saveItemBtn, delItemBtn),
                itemStatus);
        itemPanel.setPadding(new Insets(10));
        itemPanel.setStyle(CARD_BG);
        HBox.setHgrow(itemPanel, Priority.ALWAYS);

        HBox menuContent = new HBox(10, secPanel, itemPanel);
        VBox.setVgrow(menuContent, Priority.ALWAYS);

        loadMenuBtn.setOnAction(e -> {
            Branch branch = branchSel.getValue();
            if (branch == null) { setErr(globalStatus, "Select a branch."); return; }
            loadSectionsAsync(branch.getBranchId(), globalStatus);
        });

        root.getChildren().addAll(heading, branchBar, menuContent);
        tab.setContent(root);
        return tab;
    }

    // ══════════════ TAB 5 — ADD EMPLOYEE ═════════════════════

    private Tab buildAddEmployeeTab() {
        Tab tab = new Tab("Add Employee");
        VBox root = new VBox(14);
        root.setPadding(new Insets(16));
        root.setStyle(DARK_BG);

        Label heading = label("Create Employee Account", 18, ACCENT, true);
        Label note = label("Accounts created here are active immediately. Passwords need 8+ characters "
                + "with a letter and a digit.", 12, "#a8a8b3", false);

        GridPane form = new GridPane(); form.setHgap(12); form.setVgap(10);
        ComboBox<Branch>   branchBox = new ComboBox<>(branches);
        branchBox.setPromptText("Select branch"); branchBox.setPrefWidth(220);
        TextField   userField = new TextField();  userField.setPromptText("Username");
        PasswordField passField = new PasswordField(); passField.setPromptText("Password");
        TextField   nameField = new TextField();  nameField.setPromptText("Full name");
        TextField   mailField = new TextField();  mailField.setPromptText("Email (optional)");
        ComboBox<UserRole> roleBox = new ComboBox<>();
        roleBox.getItems().addAll(UserRole.RECEPTIONIST, UserRole.WAITER,
                                  UserRole.CASHIER, UserRole.CHEF, UserRole.MANAGER);
        roleBox.setPromptText("Role");

        formRow(form, 0, "Branch:",    branchBox);
        formRow(form, 1, "Username:",  userField);
        formRow(form, 2, "Password:",  passField);
        formRow(form, 3, "Full Name:", nameField);
        formRow(form, 4, "Email:",     mailField);
        formRow(form, 5, "Role:",      roleBox);

        Label status = new Label(); status.setStyle("-fx-text-fill: #4ade80;");
        status.setWrapText(true);
        Button createBtn = styledBtn("Create Employee");
        createBtn.setOnAction(e -> {
            if (branchBox.getValue() == null || userField.getText().isBlank()
                    || passField.getText().isBlank() || roleBox.getValue() == null) {
                setErr(status, "Branch, username, password and role are required."); return;
            }
            String username = userField.getText().trim();
            String email    = mailField.getText().trim();
            String problem = InputRules.checkUsername(username);
            if (problem == null) problem = InputRules.checkPassword(passField.getText());
            if (problem == null && !email.isEmpty()) problem = InputRules.checkEmail(email);
            if (problem != null) { setErr(status, problem); return; }

            User u = new User();
            u.setUsername(username);
            u.setPassword(passField.getText());     // hashed by UserDAO.insert
            u.setFullName(nameField.getText().trim());
            u.setEmail(email.isEmpty() ? null : email);
            u.setRole(roleBox.getValue());
            u.setBranchId(branchBox.getValue().getBranchId());
            new Thread(() -> {
                try {
                    if (userDAO.existsByUsername(username)) {
                        Platform.runLater(() -> setErr(status, "The username \"" + username + "\" is already taken."));
                        return;
                    }
                    if (u.getEmail() != null && userDAO.existsByEmail(u.getEmail())) {
                        Platform.runLater(() -> setErr(status, "Another account already uses this email."));
                        return;
                    }
                    userDAO.insert(u);
                    Platform.runLater(() -> {
                        setOk(status, "Created: " + u.getUsername() + " [" + u.getRole() + "]");
                        userField.clear(); passField.clear(); nameField.clear(); mailField.clear();
                        loadWorkersAsync(null, workersStatus);
                    });
                } catch (SQLException ex) {
                    Platform.runLater(() -> setErr(status, ex.getMessage()));
                }
            }).start();
        });

        root.getChildren().addAll(heading, note, form, createBtn, status);
        tab.setContent(root);
        return tab;
    }

    // ══════════════ ASYNC LOADERS ═════════════════════════════

    private void loadBranchesAsync(Label status) {
        new Thread(() -> {
            try {
                List<Branch> list = branchDAO.findAll();
                Platform.runLater(() -> {
                    branches.setAll(list);
                    status.setStyle("-fx-text-fill: #a8a8b3;");
                    status.setText(list.size() + " branch(es) loaded.");
                });
            } catch (SQLException ex) {
                Platform.runLater(() -> setErr(status, ex.getMessage()));
            }
        }).start();
    }

    private void loadWorkersAsync(Branch branch, Label status) {
        new Thread(() -> {
            try {
                Integer bid = branch != null ? branch.getBranchId() : null;
                List<User> list = userDAO.findAll(bid);
                int pending = userDAO.countPending();
                Platform.runLater(() -> {
                    workers.setAll(list);
                    showPending(pending);
                    if (status != null) {
                        status.setStyle("-fx-text-fill: #a8a8b3;");
                        status.setText("Loaded " + list.size() + " worker(s).");
                    }
                });
            } catch (SQLException ex) {
                Platform.runLater(() -> { if (status != null) setErr(status, ex.getMessage()); });
            }
        }).start();
    }

    private void loadTablesAsync(int branchId, Label status) {
        new Thread(() -> {
            try {
                List<RestaurantTable> list = tableDAO.findByBranch(branchId);
                Platform.runLater(() -> {
                    tables.setAll(list);
                    status.setStyle("-fx-text-fill: #a8a8b3;");
                    status.setText("Loaded " + list.size() + " table(s).");
                });
            } catch (SQLException ex) {
                Platform.runLater(() -> setErr(status, ex.getMessage()));
            }
        }).start();
    }

    private void loadSectionsAsync(int branchId, Label status) {
        new Thread(() -> {
            try {
                com.restaurant.model.Menu menu = menuDAO.findMenuByBranch(branchId);
                if (menu == null) {
                    Platform.runLater(() -> {
                        sections.clear();
                        items.clear();
                        status.setStyle("-fx-text-fill: #a8a8b3;");
                        status.setText("No menu yet — add a section to create one.");
                    });
                    return;
                }
                List<MenuSection> list = menuDAO.findSectionsByMenu(menu.getMenuId());
                Platform.runLater(() -> {
                    sections.setAll(list);
                    items.clear();
                    status.setStyle("-fx-text-fill: #a8a8b3;");
                    status.setText("Loaded " + list.size() + " section(s).");
                });
            } catch (SQLException ex) {
                Platform.runLater(() -> setErr(status, ex.getMessage()));
            }
        }).start();
    }

    private void loadItemsAsync(int sectionId, Label status) {
        new Thread(() -> {
            try {
                List<MenuItem> list = menuDAO.findItemsBySection(sectionId);
                Platform.runLater(() -> {
                    items.setAll(list);
                    status.setStyle("-fx-text-fill: #a8a8b3;");
                    status.setText("Loaded " + list.size() + " item(s).");
                });
            } catch (SQLException ex) {
                Platform.runLater(() -> setErr(status, ex.getMessage()));
            }
        }).start();
    }

    // ══════════════ HELPERS ═══════════════════════════════════

    private String branchName(Integer branchId) {
        if (branchId == null) return "All branches";
        return branches.stream().filter(b -> b.getBranchId() == branchId)
                .map(Branch::getName).findFirst().orElse("#" + branchId);
    }

    /** Parses a positive price with at most two decimals; shows an error and returns null otherwise. */
    private Double parsePrice(String text, Label status) {
        try {
            double price = Double.parseDouble(text.trim());
            if (price <= 0 || price > 10_000) { setErr(status, "Price must be between 0.01 and 10000."); return null; }
            return Math.round(price * 100.0) / 100.0;
        } catch (NumberFormatException nfe) {
            setErr(status, "Invalid price — use a number like 9.99.");
            return null;
        }
    }

    private <S, T> TableColumn<S, T> col(String title, String prop, double w) {
        TableColumn<S, T> c = new TableColumn<>(title);
        c.setCellValueFactory(new PropertyValueFactory<>(prop));
        c.setPrefWidth(w);
        return c;
    }

    private Label label(String text, int size, String color, boolean bold) {
        Label l = new Label(text);
        l.setFont(bold ? Font.font("System", FontWeight.BOLD, size) : Font.font("System", size));
        l.setStyle("-fx-text-fill: " + color + ";");
        return l;
    }

    private Button styledBtn(String text) {
        Button b = new Button(text);
        b.setStyle("-fx-background-color: #e94560; -fx-text-fill: white; "
                + "-fx-font-weight: bold; -fx-cursor: hand;");
        return b;
    }

    private Button dangerBtn(String text) {
        Button b = new Button(text);
        b.setStyle("-fx-background-color: #7f1d1d; -fx-text-fill: #fca5a5; "
                + "-fx-font-weight: bold; -fx-cursor: hand;");
        return b;
    }

    private void formRow(GridPane grid, int row, String labelText, javafx.scene.Node field) {
        Label l = new Label(labelText);
        l.setStyle("-fx-text-fill: #e0e0e0;");
        grid.add(l, 0, row);
        grid.add(field, 1, row);
    }

    private void setOk(Label lbl, String msg) {
        lbl.setStyle("-fx-text-fill: #4ade80;");
        lbl.setText(msg);
    }

    private void setErr(Label lbl, String msg) {
        lbl.setStyle("-fx-text-fill: #e94560;");
        lbl.setText("Error: " + msg);
    }

    private java.util.Optional<ButtonType> confirm(String message) {
        Alert a = new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.OK, ButtonType.CANCEL);
        a.setTitle("Confirm");
        a.initOwner(stage);
        return a.showAndWait();
    }
}
