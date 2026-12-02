package com.restaurant;

import com.restaurant.controller.DashboardRouter;
import com.restaurant.controller.RegisterScreen;
import com.restaurant.dao.UserDAO;
import com.restaurant.model.User;
import com.restaurant.service.ReservationNotificationService;
import com.restaurant.util.DatabaseUtil;
import com.restaurant.util.PasswordHasher;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.sql.SQLException;
import java.util.Optional;

/**
 * Application entry point.
 *
 * <p>Extends {@link Application} as required by JavaFX.
 * The static {@link #main} calls {@link #launch} which bootstraps
 * the JavaFX toolkit and calls {@link #start(Stage)} on the FX thread.</p>
 *
 * <p>The window titled "Login" checks credentials against the database
 * (salted PBKDF2 hashes), opens the dashboard for the user's role and offers
 * a "Create an account" link to the {@link RegisterScreen}. After five wrong
 * passwords in a row the form locks for 30 seconds.</p>
 */
public class Main extends Application {

    private static final ReservationNotificationService notificationService =
            new ReservationNotificationService();

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final int LOCK_SECONDS        = 30;

    /**
     * Hash checked when the username does not exist, so a wrong username takes
     * as long as a wrong password (no hint about which accounts exist).
     * Created lazily on the login thread, not during start-up.
     */
    private static final class DummyHash {
        static final String VALUE = PasswordHasher.hash("timing-equaliser");
    }

    private static Main instance;
    private Stage primaryStage;
    private TextField userField;
    private PasswordField passField;
    private Label statusLabel;
    private Button loginBtn;
    private Hyperlink registerLink;
    private int failedAttempts;

    /** Re-shows the login window after a dashboard logout. */
    public static void showLogin() {
        instance.userField.clear();
        instance.passField.clear();
        instance.statusLabel.setText("");
        instance.primaryStage.show();
        instance.userField.requestFocus();
    }

    @Override
    public void start(Stage primaryStage) {
        instance = this;
        this.primaryStage = primaryStage;

        primaryStage.setTitle("Login");
        primaryStage.setResizable(false);

        // ── Root layout ──────────────────────────────────────
        VBox root = new VBox(18);
        root.setAlignment(Pos.CENTER);
        root.setPadding(new Insets(36));
        root.setStyle("-fx-background-color: #1a1a2e;");

        // ── Title ────────────────────────────────────────────
        Label title = new Label("RestaurantMS");
        title.setFont(Font.font("System", FontWeight.BOLD, 26));
        title.setStyle("-fx-text-fill: #e94560;");

        Label subtitle = new Label("Restaurant Management System — please sign in to continue");
        subtitle.setStyle("-fx-text-fill: #a8a8b3;");

        // ── Form grid ────────────────────────────────────────
        GridPane form = new GridPane();
        form.setHgap(12);
        form.setVgap(14);
        form.setAlignment(Pos.CENTER);

        Label userLabel = new Label("Username:");
        userLabel.setStyle("-fx-text-fill: #e0e0e0;");
        userField = new TextField();
        userField.setPromptText("Enter username");
        userField.setPrefWidth(260);

        Label passLabel = new Label("Password:");
        passLabel.setStyle("-fx-text-fill: #e0e0e0;");
        passField = new PasswordField();
        passField.setPromptText("Enter password");

        form.add(userLabel, 0, 0);
        form.add(userField, 1, 0);
        form.add(passLabel, 0, 1);
        form.add(passField, 1, 1);

        // ── Status label ─────────────────────────────────────
        statusLabel = new Label();
        statusLabel.setWrapText(true);
        statusLabel.setMaxWidth(400);
        statusLabel.setAlignment(Pos.CENTER);
        statusLabel.setStyle("-fx-text-fill: #e94560;");

        // ── Login button ─────────────────────────────────────
        loginBtn = new Button("Log In");
        loginBtn.setPrefWidth(160);
        loginBtn.setDefaultButton(true);   // Enter key triggers login
        loginBtn.setStyle("-fx-background-color: #e94560; -fx-text-fill: white; "
                + "-fx-font-weight: bold; -fx-cursor: hand;");
        loginBtn.setOnAction(e -> handleLogin(userField.getText().trim(), passField.getText()));

        // ── Register link (week-12 requirement) ──────────────
        registerLink = new Hyperlink("New staff member? Create an account");
        registerLink.setStyle("-fx-text-fill: #8ab4f8; -fx-border-color: transparent;");
        registerLink.setCursor(Cursor.HAND);
        registerLink.setOnAction(e -> RegisterScreen.open(primaryStage, username -> {
            userField.setText(username);
            passField.clear();
            statusLabel.setStyle("-fx-text-fill: #4ade80;");
            statusLabel.setText("Account created. You can sign in once a manager approves it.");
            passField.requestFocus();
        }));

        root.getChildren().addAll(title, subtitle, form, loginBtn, statusLabel, registerLink);

        Scene scene = new Scene(root, 520, 400);
        primaryStage.setScene(scene);
        primaryStage.show();

        // Start the background notification daemon
        notificationService.start();
    }

    private void handleLogin(String username, String password) {
        if (username.isEmpty() || password.isEmpty()) {
            setError("Please enter both username and password.");
            return;
        }

        setBusy(true);
        statusLabel.setStyle("-fx-text-fill: #a8a8b3;");
        statusLabel.setText("Signing in…");

        // Database work + password hashing on a background thread so the window never freezes
        Thread worker = new Thread(() -> {
            try {
                UserDAO dao = new UserDAO();
                Optional<User> opt = dao.findByUsername(username);
                boolean valid;
                if (opt.isEmpty()) {
                    PasswordHasher.verify(password, DummyHash.VALUE);   // same cost as a real check
                    valid = false;
                } else {
                    valid = opt.get().checkPassword(password);
                }

                if (valid && opt.get().isActive() && opt.get().passwordNeedsUpgrade()) {
                    // Old plain-text password → replace it with a hash now that we know it
                    try {
                        dao.upgradePasswordHash(opt.get().getUserId(), password);
                    } catch (SQLException ex) {
                        System.err.println("[Login] Could not upgrade password hash: " + ex.getMessage());
                    }
                }

                final boolean ok = valid;
                Platform.runLater(() -> {
                    setBusy(false);
                    if (!ok) {
                        failedAttempts++;
                        if (failedAttempts >= MAX_FAILED_ATTEMPTS) {
                            lockForAWhile();
                        } else {
                            setError("Incorrect username or password.");
                        }
                        passField.clear();
                        return;
                    }
                    User user = opt.get();
                    if (!user.isActive()) {
                        setError("This account is not active. New accounts must be approved by a manager; "
                                + "deactivated accounts can be re-activated by a manager.");
                        return;
                    }
                    failedAttempts = 0;
                    statusLabel.setText("");
                    primaryStage.hide();
                    DashboardRouter.open(user, notificationService);
                });

            } catch (SQLException ex) {
                // Handle DB errors on the UI thread safely
                Platform.runLater(() -> {
                    setBusy(false);
                    setError(ex.getMessage());
                    ex.printStackTrace();
                });
            }
        }, "login-worker");
        worker.setDaemon(true);
        worker.start();
    }

    /** Disables the form for {@value #LOCK_SECONDS} seconds after too many wrong passwords. */
    private void lockForAWhile() {
        setBusy(true);
        final int[] remaining = {LOCK_SECONDS};
        setError("Too many failed attempts. Try again in " + remaining[0] + " s.");
        Timeline countdown = new Timeline(new KeyFrame(Duration.seconds(1), e -> {
            remaining[0]--;
            if (remaining[0] > 0) {
                statusLabel.setText("Too many failed attempts. Try again in " + remaining[0] + " s.");
            }
        }));
        countdown.setCycleCount(LOCK_SECONDS);
        countdown.setOnFinished(e -> {
            failedAttempts = 0;
            setBusy(false);
            statusLabel.setText("");
            passField.requestFocus();
        });
        countdown.play();
    }

    private void setBusy(boolean busy) {
        loginBtn.setDisable(busy);
        userField.setDisable(busy);
        passField.setDisable(busy);
        registerLink.setDisable(busy);
    }

    private void setError(String message) {
        statusLabel.setStyle("-fx-text-fill: #e94560;");
        statusLabel.setText(message);
    }

    @Override
    public void stop() {
        notificationService.stop();
        DatabaseUtil.closeConnection();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
