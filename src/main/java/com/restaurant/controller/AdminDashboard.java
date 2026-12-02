package com.restaurant.controller;

import com.restaurant.dao.BranchDAO;
import com.restaurant.dao.MenuDAO;
import com.restaurant.dao.TableDAO;
import com.restaurant.dao.UserDAO;
import com.restaurant.model.Branch;
import com.restaurant.model.Menu;
import com.restaurant.model.MenuItem;
import com.restaurant.model.MenuSection;
import com.restaurant.model.RestaurantTable;
import com.restaurant.model.User;
import com.restaurant.model.enums.TableStatus;
import com.restaurant.model.enums.UserRole;
import com.restaurant.util.InputRules;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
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

import java.util.List;

/**
 * Quick Setup — a compact "first day" window for managers, opened from the
 * Manager Dashboard's top bar. It was the Admin Dashboard before the ADMIN
 * role was merged into MANAGER.
 *
 * <p>Four short forms, one per tab, for setting up a new branch quickly:</p>
 * <ul>
 *   <li>Create / view restaurant branches</li>
 *   <li>Create staff accounts (waiter, receptionist, chef, cashier) for a branch</li>
 *   <li>Add tables (seats are generated automatically)</li>
 *   <li>Add menu items — the section is created on the fly if it is new</li>
 * </ul>
 * <p>Every database call runs on a background thread (see {@link Ui#async}).</p>
 */
public class AdminDashboard {

    private static final String DARK_BG   = "-fx-background-color: #1a1a2e;";
    private static final String CARD_BG   = "-fx-background-color: #16213e;";
    private static final String TEXT_W    = "-fx-text-fill: white;";

    private final User admin;
    private final Runnable onClose;
    private final BranchDAO branchDAO   = new BranchDAO();
    private final UserDAO   userDAO     = new UserDAO();
    private final TableDAO  tableDAO    = new TableDAO();
    private final MenuDAO   menuDAO     = new MenuDAO();

    private final Stage stage = new Stage();
    private final ObservableList<Branch> branches = FXCollections.observableArrayList();

    private AdminDashboard(User admin, Runnable onClose) {
        this.admin = admin;
        this.onClose = onClose;
    }

    /**
     * Opens the Quick Setup window.
     *
     * @param onClose run when the window closes (the manager dashboard refreshes its lists)
     */
    public static void open(User admin, Runnable onClose) {
        new AdminDashboard(admin, onClose).show();
    }

    private void show() {
        stage.setTitle("Quick Setup — " + admin.getUsername());
        stage.setMinWidth(900);
        stage.setMinHeight(600);

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.setStyle(DARK_BG);
        tabs.getTabs().addAll(
                buildBranchTab(),
                buildEmployeeTab(),
                buildTableTab(),
                buildMenuItemTab()
        );

        BorderPane root = new BorderPane();
        root.setStyle(DARK_BG);
        root.setTop(buildTopBar());
        root.setCenter(tabs);

        Scene scene = new Scene(root, 980, 700);
        stage.setScene(scene);
        stage.setOnHidden(e -> { if (onClose != null) onClose.run(); });
        stage.show();
        loadBranches();
    }

    private HBox buildTopBar() {
        HBox bar = new HBox(12);
        bar.setPadding(new Insets(10, 18, 10, 18));
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setStyle(CARD_BG);

        Label userLabel = new Label("Quick Setup · " + admin.getDisplayName());
        userLabel.setStyle("-fx-text-fill: #a8a8b3; -fx-font-size: 13;");
        HBox spacer = new HBox();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button closeBtn = styledButton("Close");
        closeBtn.setOnAction(e -> stage.close());

        bar.getChildren().addAll(userLabel, spacer, closeBtn);
        return bar;
    }

    // ── Branch Tab ───────────────────────────────────────────
    private Tab buildBranchTab() {
        Tab tab = new Tab("Branches");

        VBox root = new VBox(14);
        root.setPadding(new Insets(18));
        root.setStyle(DARK_BG);

        Label heading = heading("Restaurant Branches");

        TableView<Branch> table = new TableView<>(branches);
        table.setStyle(CARD_BG);
        TableColumn<Branch, Integer> idCol = new TableColumn<>("ID");
        idCol.setCellValueFactory(new PropertyValueFactory<>("branchId"));
        TableColumn<Branch, String> nameCol = new TableColumn<>("Name");
        nameCol.setCellValueFactory(new PropertyValueFactory<>("name"));
        nameCol.setPrefWidth(200);
        TableColumn<Branch, String> locCol = new TableColumn<>("Location");
        locCol.setCellValueFactory(new PropertyValueFactory<>("location"));
        locCol.setPrefWidth(300);
        table.getColumns().add(idCol);
        table.getColumns().add(nameCol);
        table.getColumns().add(locCol);
        table.setPrefHeight(280);

        // Add branch form
        HBox form = new HBox(10);
        form.setAlignment(Pos.CENTER_LEFT);
        TextField nameField = new TextField(); nameField.setPromptText("Branch name");
        TextField locField  = new TextField(); locField.setPromptText("Location / address");
        locField.setPrefWidth(250);
        Button addBtn = styledButton("Add Branch");
        Label status = new Label();

        addBtn.setOnAction(e -> {
            if (nameField.getText().isBlank()) { Ui.err(status, "Name required."); return; }
            Branch b = new Branch();
            b.setName(nameField.getText().trim());
            b.setLocation(locField.getText().trim());
            Ui.async(() -> branchDAO.insert(b), id -> {
                loadBranches();
                nameField.clear(); locField.clear();
                Ui.ok(status, "Branch created (ID " + id + ")");
            }, status);
        });

        Label formLabel = new Label("Add new branch:");
        formLabel.setStyle(TEXT_W);
        form.getChildren().addAll(nameField, locField, addBtn);
        root.getChildren().addAll(heading, table, formLabel, form, status);
        tab.setContent(root);
        return tab;
    }

    // ── Employee Tab ─────────────────────────────────────────
    private Tab buildEmployeeTab() {
        Tab tab = new Tab("Employees");
        VBox root = new VBox(14);
        root.setPadding(new Insets(18));
        root.setStyle(DARK_BG);

        Label heading = heading("Create Employee Account");

        GridPane form = new GridPane();
        form.setHgap(12); form.setVgap(10);

        ComboBox<Branch> branchBox = new ComboBox<>(branches);
        branchBox.setPromptText("Select branch");
        branchBox.setPrefWidth(220);

        TextField userField = new TextField(); userField.setPromptText("Username");
        PasswordField passField = new PasswordField(); passField.setPromptText("Password (8+ chars, letter + digit)");
        TextField fullNameField = new TextField(); fullNameField.setPromptText("Full name");
        ComboBox<UserRole> roleBox = new ComboBox<>();
        roleBox.getItems().addAll(UserRole.WAITER, UserRole.RECEPTIONIST, UserRole.CHEF, UserRole.CASHIER);
        roleBox.setPromptText("Role");

        addRow(form, 0, "Branch:", branchBox);
        addRow(form, 1, "Username:", userField);
        addRow(form, 2, "Password:", passField);
        addRow(form, 3, "Full Name:", fullNameField);
        addRow(form, 4, "Role:", roleBox);

        Label status = new Label(); status.setWrapText(true);
        Button createBtn = styledButton("Create Employee");
        createBtn.setOnAction(e -> {
            if (branchBox.getValue() == null || userField.getText().isBlank()
                    || passField.getText().isBlank() || roleBox.getValue() == null) {
                Ui.err(status, "All fields are required.");
                return;
            }
            String username = userField.getText().trim();
            String problem = InputRules.checkUsername(username);
            if (problem == null) problem = InputRules.checkPassword(passField.getText());
            if (problem != null) { Ui.err(status, problem); return; }

            User u = new User();
            u.setUsername(username);
            u.setPassword(passField.getText());     // hashed by UserDAO.insert
            u.setFullName(fullNameField.getText().trim());
            u.setRole(roleBox.getValue());
            u.setBranchId(branchBox.getValue().getBranchId());
            Ui.async(() -> {
                if (userDAO.existsByUsername(username)) return false;
                userDAO.insert(u);
                return true;
            }, created -> {
                if (!created) { Ui.err(status, "The username \"" + username + "\" is already taken."); return; }
                Ui.ok(status, "Account created: " + u.getUsername() + " [" + u.getRole() + "]");
                userField.clear(); passField.clear(); fullNameField.clear();
            }, status);
        });

        root.getChildren().addAll(heading, form, createBtn, status);
        tab.setContent(root);
        return tab;
    }

    // ── Table Tab ────────────────────────────────────────────
    private Tab buildTableTab() {
        Tab tab = new Tab("Tables");
        VBox root = new VBox(14);
        root.setPadding(new Insets(18));
        root.setStyle(DARK_BG);

        Label heading = heading("Add Table to Branch");

        GridPane form = new GridPane();
        form.setHgap(12); form.setVgap(10);

        ComboBox<Branch> branchBox = new ComboBox<>(branches);
        branchBox.setPromptText("Select branch");
        TextField tableNumField = new TextField(); tableNumField.setPromptText("e.g. T-01");
        TextField capacityField = new TextField(); capacityField.setPromptText("Max seats (1–20)");
        TextField locField      = new TextField(); locField.setPromptText("e.g. Window Side");

        addRow(form, 0, "Branch:", branchBox);
        addRow(form, 1, "Table #:", tableNumField);
        addRow(form, 2, "Capacity:", capacityField);
        addRow(form, 3, "Location:", locField);

        Label status = new Label(); status.setWrapText(true);
        Button addBtn = styledButton("Add Table");
        addBtn.setOnAction(e -> {
            if (branchBox.getValue() == null || tableNumField.getText().isBlank()
                    || capacityField.getText().isBlank()) {
                Ui.err(status, "Branch, number, and capacity are required.");
                return;
            }
            int cap;
            try {
                cap = Integer.parseInt(capacityField.getText().trim());
            } catch (NumberFormatException nfe) {
                Ui.err(status, "Capacity must be a number.");
                return;
            }
            if (cap < 1 || cap > 20) { Ui.err(status, "Capacity must be between 1 and 20."); return; }
            RestaurantTable t = new RestaurantTable();
            t.setBranchId(branchBox.getValue().getBranchId());
            t.setTableNumber(tableNumField.getText().trim());
            t.setMaxCapacity(cap);
            t.setLocationIdentifier(locField.getText().trim());
            t.setStatus(TableStatus.FREE);
            Ui.async(() -> {
                if (tableDAO.existsNumber(t.getBranchId(), t.getTableNumber())) return false;
                tableDAO.insert(t);
                return true;
            }, created -> {
                if (!created) { Ui.err(status, "This branch already has a table " + t.getTableNumber() + "."); return; }
                Ui.ok(status, "Table " + t.getTableNumber() + " added (ID " + t.getTableId()
                        + ") with " + cap + " seats auto-generated.");
                tableNumField.clear(); capacityField.clear(); locField.clear();
            }, status);
        });

        root.getChildren().addAll(heading, form, addBtn, status);
        tab.setContent(root);
        return tab;
    }

    // ── Menu Item Tab ────────────────────────────────────────
    private Tab buildMenuItemTab() {
        Tab tab = new Tab("Menu Items");
        VBox root = new VBox(14);
        root.setPadding(new Insets(18));
        root.setStyle(DARK_BG);

        Label heading = heading("Add Menu Item");

        GridPane form = new GridPane();
        form.setHgap(12); form.setVgap(10);

        ComboBox<Branch> branchBox = new ComboBox<>(branches);
        branchBox.setPromptText("Select branch");

        TextField sectionField = new TextField(); sectionField.setPromptText("Section name (e.g. Starters)");
        TextField itemNameField = new TextField(); itemNameField.setPromptText("Item name");
        TextField descField     = new TextField(); descField.setPromptText("Description");
        TextField priceField    = new TextField(); priceField.setPromptText("Price (e.g. 12.50)");

        addRow(form, 0, "Branch:", branchBox);
        addRow(form, 1, "Section:", sectionField);
        addRow(form, 2, "Item Name:", itemNameField);
        addRow(form, 3, "Description:", descField);
        addRow(form, 4, "Price ($):", priceField);

        Label status = new Label(); status.setWrapText(true);
        Button addBtn = styledButton("Add Item");
        addBtn.setOnAction(e -> {
            if (branchBox.getValue() == null || sectionField.getText().isBlank()
                    || itemNameField.getText().isBlank() || priceField.getText().isBlank()) {
                Ui.err(status, "Branch, section, item name, and price are required.");
                return;
            }
            double price;
            try {
                price = Double.parseDouble(priceField.getText().trim());
            } catch (NumberFormatException nfe) {
                Ui.err(status, "Price must be a valid number.");
                return;
            }
            if (price <= 0) { Ui.err(status, "Price must be greater than zero."); return; }
            Branch branch = branchBox.getValue();
            String sectionName = sectionField.getText().trim();
            String itemName = itemNameField.getText().trim();
            String desc = descField.getText().trim();
            double finalPrice = Math.round(price * 100.0) / 100.0;

            Ui.async(() -> {
                Menu menu = menuDAO.getOrCreateMenu(branch.getBranchId());

                // Find or create section
                List<MenuSection> sections = menuDAO.findSectionsByMenu(menu.getMenuId());
                MenuSection section = sections.stream()
                        .filter(s -> s.getTitle().equalsIgnoreCase(sectionName))
                        .findFirst()
                        .orElse(null);
                if (section == null) {
                    section = new MenuSection(0, menu.getMenuId(), sectionName, "");
                    menuDAO.insertSection(section);
                }

                MenuItem item = new MenuItem(0, section.getSectionId(), itemName, desc, finalPrice);
                menuDAO.insertItem(item);
                return "Item \"" + item.getTitle() + "\" added to [" + section.getTitle() + "].";
            }, msg -> {
                Ui.ok(status, msg);
                itemNameField.clear(); descField.clear(); priceField.clear();
            }, status);
        });

        root.getChildren().addAll(heading, form, addBtn, status);
        tab.setContent(root);
        return tab;
    }

    // ── Helpers ──────────────────────────────────────────────
    private void loadBranches() {
        Ui.async(branchDAO::findAll, branches::setAll,
                e -> System.err.println("[QuickSetup] " + Ui.messageOf(e)));
    }

    private Label heading(String text) {
        Label heading = new Label(text);
        heading.setFont(Font.font("System", FontWeight.BOLD, 18));
        heading.setStyle("-fx-text-fill: #e94560;");
        return heading;
    }

    private Button styledButton(String text) {
        Button btn = new Button(text);
        btn.setStyle("-fx-background-color: #e94560; -fx-text-fill: white; "
                + "-fx-font-weight: bold; -fx-cursor: hand;");
        return btn;
    }

    private void addRow(GridPane grid, int row, String label, javafx.scene.Node field) {
        Label lbl = new Label(label);
        lbl.setStyle("-fx-text-fill: #e0e0e0;");
        grid.add(lbl, 0, row);
        grid.add(field, 1, row);
    }
}
