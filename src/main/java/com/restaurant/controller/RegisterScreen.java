package com.restaurant.controller;

import com.restaurant.dao.BranchDAO;
import com.restaurant.dao.UserDAO;
import com.restaurant.model.Branch;
import com.restaurant.model.User;
import com.restaurant.model.enums.UserRole;
import com.restaurant.util.InputRules;
import javafx.animation.PauseTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.Duration;

import java.util.List;
import java.util.function.Consumer;

/**
 * The "Register" window (CS 210 week-12 lab: User Login &amp; Registration),
 * adapted to the restaurant: new staff create their own account.
 *
 * <p>Validation follows the lab — no empty fields, the two passwords must
 * match, username and email must be unique — plus the project's password
 * policy. The account is saved to the {@code users} table (instead of a
 * {@code users.txt} file) with a hashed password and starts <b>inactive</b>:
 * a manager approves it in the Workers tab before it can sign in. This keeps
 * self-registration from granting access to anyone (least privilege).</p>
 *
 * <p>On success the window shows a confirmation, then returns to the Login
 * window with the new username filled in.</p>
 */
public final class RegisterScreen {

    private final Stage stage = new Stage();
    private final Window owner;
    private final Consumer<String> onRegistered;

    private final UserDAO   userDAO   = new UserDAO();
    private final BranchDAO branchDAO = new BranchDAO();

    private RegisterScreen(Window owner, Consumer<String> onRegistered) {
        this.owner = owner;
        this.onRegistered = onRegistered;
    }

    /**
     * Opens the window on top of the login window.
     *
     * @param onRegistered receives the new username after a successful registration
     */
    public static void open(Window owner, Consumer<String> onRegistered) {
        new RegisterScreen(owner, onRegistered).show();
    }

    private void show() {
        stage.setTitle("Register");
        stage.initOwner(owner);
        stage.initModality(Modality.WINDOW_MODAL);
        stage.setResizable(false);

        Label title    = Ui.label("Create a staff account", 22, Ui.ACCENT, true);
        Label subtitle = Ui.label("A manager approves new accounts before the first sign-in.", 12, Ui.MUTED, false);

        TextField     fullName  = new TextField();     fullName.setPromptText("e.g. Aziz Rahimov");
        TextField     username  = new TextField();     username.setPromptText("3–30 letters, digits, . _ -");
        TextField     email     = new TextField();     email.setPromptText("name@example.com");
        PasswordField password  = new PasswordField(); password.setPromptText("At least 8 characters, a letter and a digit");
        PasswordField confirm   = new PasswordField(); confirm.setPromptText("Repeat the password");

        ComboBox<UserRole> role = new ComboBox<>();
        role.getItems().addAll(UserRole.WAITER, UserRole.RECEPTIONIST, UserRole.CHEF, UserRole.CASHIER);
        role.setPromptText("Choose your job");
        role.setPrefWidth(280);

        ComboBox<Branch> branch = new ComboBox<>();
        branch.setPromptText("Loading branches…");
        branch.setPrefWidth(280);

        for (TextField f : List.of(fullName, username, email, password, confirm)) f.setPrefWidth(280);

        GridPane form = new GridPane();
        form.setHgap(12);
        form.setVgap(10);
        row(form, 0, "Full name:", fullName);
        row(form, 1, "Username:", username);
        row(form, 2, "Email:", email);
        row(form, 3, "Password:", password);
        row(form, 4, "Confirm password:", confirm);
        row(form, 5, "Role:", role);
        row(form, 6, "Branch:", branch);

        Label status = new Label();
        status.setWrapText(true);
        status.setMaxWidth(420);

        Button registerBtn = Ui.button("Register");
        registerBtn.setPrefWidth(160);
        registerBtn.setDefaultButton(true);

        Hyperlink back = new Hyperlink("Back to login");
        back.setStyle("-fx-text-fill: #8ab4f8; -fx-border-color: transparent;");
        back.setOnAction(e -> stage.close());

        registerBtn.setOnAction(e -> {
            String name  = fullName.getText().trim();
            String user  = username.getText().trim();
            String mail  = email.getText().trim();
            String pwd   = password.getText();
            String pwd2  = confirm.getText();

            if (name.isEmpty() || user.isEmpty() || mail.isEmpty() || pwd.isEmpty() || pwd2.isEmpty()
                    || role.getValue() == null || branch.getValue() == null) {
                Ui.err(status, "Please fill in every field.");
                return;
            }
            String problem = firstProblem(
                    InputRules.checkUsername(user),
                    InputRules.checkEmail(mail),
                    InputRules.checkPassword(pwd),
                    pwd.equals(pwd2) ? null : "The two passwords do not match.");
            if (problem != null) {
                Ui.err(status, problem);
                return;
            }

            User u = new User();
            u.setFullName(name);
            u.setUsername(user);
            u.setEmail(mail);
            u.setPassword(pwd);                 // hashed by UserDAO.insert
            u.setRole(role.getValue());
            u.setBranchId(branch.getValue().getBranchId());
            u.setActive(false);                 // waits for manager approval

            registerBtn.setDisable(true);
            Ui.info(status, "Saving…");
            Ui.async(() -> {
                if (userDAO.existsByUsername(user)) return "The username \"" + user + "\" is already taken.";
                if (userDAO.existsByEmail(mail))    return "An account with this email already exists.";
                userDAO.insert(u);
                return null;
            }, error -> {
                if (error != null) {
                    registerBtn.setDisable(false);
                    Ui.err(status, error);
                    return;
                }
                Ui.ok(status, "Account created for " + user + ". A manager must approve it before you can sign in.");
                PauseTransition back2Login = new PauseTransition(Duration.seconds(2.5));
                back2Login.setOnFinished(ev -> {
                    stage.close();
                    onRegistered.accept(user);
                });
                back2Login.play();
            }, ex -> {
                registerBtn.setDisable(false);
                Ui.err(status, Ui.messageOf(ex));
            });
        });

        VBox root = new VBox(14, title, subtitle, form, registerBtn, status, back);
        root.setAlignment(Pos.CENTER);
        root.setPadding(new Insets(28));
        root.setStyle(Ui.DARK_BG);

        stage.setScene(new Scene(root, 520, 560));
        stage.show();
        fullName.requestFocus();

        // Branches for the dropdown
        Ui.async(branchDAO::findAll, list -> {
            branch.getItems().setAll(list);
            if (list.isEmpty()) {
                branch.setPromptText("No branches yet");
                registerBtn.setDisable(true);
                Ui.err(status, "No branch exists yet — a manager has to create one first.");
            } else {
                branch.setPromptText("Choose your branch");
                if (list.size() == 1) branch.setValue(list.get(0));
            }
        }, status);
    }

    private static void row(GridPane grid, int row, String text, javafx.scene.Node field) {
        grid.add(Ui.label(text, 13, Ui.TEXT, false), 0, row);
        grid.add(field, 1, row);
    }

    private static String firstProblem(String... problems) {
        for (String p : problems) if (p != null) return p;
        return null;
    }
}
