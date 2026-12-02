package com.restaurant.controller;

import com.restaurant.exception.RestaurantException;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.util.Duration;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Small shared toolkit for the dashboards: the dark theme, formatted table
 * columns, status messages and the "run on a background thread, update the
 * UI on the FX thread" pattern used everywhere in this project.
 */
final class Ui {

    static final String DARK_BG = "-fx-background-color: #1a1a2e;";
    static final String CARD_BG = "-fx-background-color: #16213e;";
    static final String ACCENT  = "#e94560";
    static final String OK      = "#4ade80";
    static final String MUTED   = "#a8a8b3";
    static final String TEXT    = "#e0e0e0";
    static final String WARN    = "#fbbf24";

    static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm");
    static final DateTimeFormatter TIME      = DateTimeFormatter.ofPattern("HH:mm");

    private Ui() {}

    // ── Text & controls ─────────────────────────────────────

    static String money(double value) {
        return String.format("$%.2f", value);
    }

    static Label label(String text, int size, String color, boolean bold) {
        Label l = new Label(text);
        l.setFont(bold ? Font.font("System", FontWeight.BOLD, size) : Font.font("System", size));
        l.setStyle("-fx-text-fill: " + color + ";");
        return l;
    }

    static Button button(String text) {
        Button b = new Button(text);
        b.setStyle("-fx-background-color: #e94560; -fx-text-fill: white; "
                + "-fx-font-weight: bold; -fx-cursor: hand;");
        return b;
    }

    static Button secondaryButton(String text) {
        Button b = new Button(text);
        b.setStyle("-fx-background-color: #24304f; -fx-text-fill: #e0e0e0; "
                + "-fx-font-weight: bold; -fx-cursor: hand;");
        return b;
    }

    static Button dangerButton(String text) {
        Button b = new Button(text);
        b.setStyle("-fx-background-color: #7f1d1d; -fx-text-fill: #fca5a5; "
                + "-fx-font-weight: bold; -fx-cursor: hand;");
        return b;
    }

    /**
     * A scroll pane that keeps the dark background. Only the viewport is
     * recoloured (once the skin exists) — setting -fx-background on the pane
     * would also flip the text colour of table headers inside it.
     */
    static ScrollPane scroll(Node content) {
        ScrollPane sp = new ScrollPane(content);
        sp.setFitToWidth(true);
        sp.setStyle("-fx-background-color: #1a1a2e;");
        sp.skinProperty().addListener((obs, o, skin) -> {
            if (skin != null) Platform.runLater(() -> {
                Node viewport = sp.lookup(".viewport");
                if (viewport != null) viewport.setStyle("-fx-background-color: #1a1a2e;");
            });
        });
        return sp;
    }

    /** Placeholder text for lists and tables that sit on a dark background. */
    static Label placeholder(String text) {
        Label l = new Label(text);
        l.setStyle("-fx-text-fill: " + MUTED + ";");
        l.setWrapText(true);
        return l;
    }

    static void ok(Label l, String msg)   { l.setStyle("-fx-text-fill: " + OK + ";");     l.setText(msg); }
    static void info(Label l, String msg) { l.setStyle("-fx-text-fill: " + MUTED + ";");  l.setText(msg); }
    static void err(Label l, String msg)  { l.setStyle("-fx-text-fill: " + ACCENT + ";"); l.setText(msg); }

    /** Turns an exception into a sentence for the status line. */
    static String messageOf(Throwable t) {
        if (t instanceof RestaurantException) return t.getMessage();
        if (t instanceof SQLException) return "Database error: " + t.getMessage();
        return t.getClass().getSimpleName() + (t.getMessage() != null ? ": " + t.getMessage() : "");
    }

    // ── Table columns ───────────────────────────────────────

    static <S, T> TableColumn<S, T> col(String title, String property, double width) {
        TableColumn<S, T> c = new TableColumn<>(title);
        c.setCellValueFactory(new PropertyValueFactory<>(property));
        c.setPrefWidth(width);
        return c;
    }

    /** A column computed from the row object (e.g. a name looked up from an ID). */
    static <S, T> TableColumn<S, T> computed(String title, double width, Function<S, T> getter) {
        TableColumn<S, T> c = new TableColumn<>(title);
        c.setCellValueFactory(cd -> new SimpleObjectProperty<>(getter.apply(cd.getValue())));
        c.setPrefWidth(width);
        return c;
    }

    static <S> TableColumn<S, Double> moneyCol(String title, double width, Function<S, Double> getter) {
        TableColumn<S, Double> c = computed(title, width, getter);
        c.setCellFactory(column -> new TableCell<>() {
            @Override protected void updateItem(Double v, boolean empty) {
                super.updateItem(v, empty);
                setText(empty || v == null ? null : money(v));
            }
        });
        c.setStyle("-fx-alignment: CENTER-RIGHT;");
        return c;
    }

    static <S> TableColumn<S, LocalDateTime> dateTimeCol(String title, double width,
                                                         Function<S, LocalDateTime> getter,
                                                         DateTimeFormatter format) {
        TableColumn<S, LocalDateTime> c = computed(title, width, getter);
        c.setCellFactory(column -> new TableCell<>() {
            @Override protected void updateItem(LocalDateTime v, boolean empty) {
                super.updateItem(v, empty);
                setText(empty || v == null ? null : v.format(format));
            }
        });
        return c;
    }

    // ── Threads & timers ────────────────────────────────────

    /**
     * Runs {@code work} on a background thread so the window never freezes,
     * then hands the result (or the error) back on the JavaFX thread.
     */
    static <T> void async(Callable<T> work, Consumer<T> onSuccess, Consumer<Throwable> onError) {
        Thread t = new Thread(() -> {
            try {
                T result = work.call();
                Platform.runLater(() -> onSuccess.accept(result));
            } catch (Exception | Error e) {
                Platform.runLater(() -> onError.accept(e));
            }
        }, "db-worker");
        t.setDaemon(true);
        t.start();
    }

    /** Same as {@link #async} with the error shown on a status label. */
    static <T> void async(Callable<T> work, Consumer<T> onSuccess, Label errorLabel) {
        async(work, onSuccess, e -> err(errorLabel, messageOf(e)));
    }

    /** Repeats {@code action} on the FX thread until the returned timeline is stopped. */
    static Timeline every(double seconds, Runnable action) {
        Timeline tl = new Timeline(new KeyFrame(Duration.seconds(seconds), e -> action.run()));
        tl.setCycleCount(Timeline.INDEFINITE);
        tl.play();
        return tl;
    }
}
