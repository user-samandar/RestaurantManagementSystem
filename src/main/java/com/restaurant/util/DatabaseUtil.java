package com.restaurant.util;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * Singleton utility for managing the JDBC connection to MySQL/MariaDB.
 *
 * <h3>Connection resolution order:</h3>
 * <ol>
 *   <li>Environment variables: {@code DB_URL}, {@code DB_USER}, {@code DB_PASS}</li>
 *   <li>Defaults for a local install: database {@code restaurant_ms},
 *       user {@code restaurant} / {@code restaurant123}</li>
 * </ol>
 *
 * <h3>Transactions</h3>
 * <p>Most work runs on one shared connection. Multi-step business operations
 * (taking a payment, booking a table) run inside {@link #inTransaction(SqlWork)},
 * which opens a <em>dedicated</em> connection for the calling thread. While the
 * transaction is open, every DAO call made on that thread transparently uses
 * it (see {@link #getConnection()}), so the DAOs need no changes and other
 * threads' statements can never be committed or rolled back by accident.</p>
 *
 * <h3>OOP &amp; SOLID principles applied:</h3>
 * <ul>
 *   <li><b>Encapsulation</b> — all connection internals are private.</li>
 *   <li><b>Single Responsibility (S)</b> — this class handles connectivity only.</li>
 *   <li><b>Open/Closed (O)</b> — behaviour is configurable via env vars without
 *       modifying source code.</li>
 * </ul>
 *
 * @author Restaurant Management System
 */
public final class DatabaseUtil {

    // ── Defaults ─────────────────────────────────────────────
    // No serverTimezone override: Connector/J 8.3 then uses the JVM time zone,
    // which matches a local MySQL/XAMPP server, so DATETIME values are shown
    // exactly as stored (no hour shifts on created_at / check-in times).
    private static final String DEFAULT_URL =
            "jdbc:mysql://localhost:3306/restaurant_ms"
                    + "?useSSL=false&allowPublicKeyRetrieval=true";
    private static final String DEFAULT_USER = "restaurant";
    private static final String DEFAULT_PASS = "restaurant123";

    /** Re-validate the shared connection at most this often (ms). */
    private static final long VALIDATE_EVERY_MS = 30_000;

    // ── Resolved at class-load time ─────────────────────────
    private static final String DB_URL;
    private static final String DB_USER;
    private static final String DB_PASS;

    static {
        DB_URL  = env("DB_URL",  DEFAULT_URL);
        DB_USER = env("DB_USER", DEFAULT_USER);
        DB_PASS = env("DB_PASS", DEFAULT_PASS, true);
        try {
            // JDBC 4 drivers register themselves; this only helps older setups.
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException ignored) {
            // Another JDBC driver (e.g. MariaDB Connector/J) may be on the path.
        }
    }

    // ── Singleton state ─────────────────────────────────────
    private static DatabaseUtil instance;
    private final Connection connection;
    private long lastValidated;

    /** Connection bound to the current thread while a transaction is open. */
    private static final ThreadLocal<Connection> TX = new ThreadLocal<>();

    // ── Private constructor ─────────────────────────────────
    private DatabaseUtil() throws SQLException {
        this.connection = open();
        this.lastValidated = System.currentTimeMillis();
    }

    // ── Public API ──────────────────────────────────────────

    /**
     * Returns the connection to use on the current thread: the open
     * transaction's connection if there is one, otherwise the shared one
     * (re-created if it was closed or went stale).
     */
    public static Connection getConnection() throws SQLException {
        Connection tx = TX.get();
        if (tx != null) return tx;

        synchronized (DatabaseUtil.class) {
            if (instance != null && !instance.connection.isClosed()) {
                long now = System.currentTimeMillis();
                if (now - instance.lastValidated < VALIDATE_EVERY_MS) return instance.connection;
                if (instance.connection.isValid(2)) {
                    instance.lastValidated = now;
                    return instance.connection;
                }
                try { instance.connection.close(); } catch (SQLException ignored) { /* stale */ }
            }
            instance = new DatabaseUtil();
            return instance.connection;
        }
    }

    /** A unit of database work that may throw {@link SQLException}. */
    @FunctionalInterface
    public interface SqlWork<T> {
        T run() throws SQLException;
    }

    /**
     * Runs {@code work} atomically: everything commits together or nothing does.
     * Nested calls on the same thread join the outer transaction.
     */
    public static <T> T inTransaction(SqlWork<T> work) throws SQLException {
        if (TX.get() != null) return work.run();

        Connection c = open();
        try {
            c.setAutoCommit(false);
            TX.set(c);
            T result = work.run();
            c.commit();
            return result;
        } catch (SQLException | RuntimeException e) {
            try { c.rollback(); } catch (SQLException rollbackError) { e.addSuppressed(rollbackError); }
            throw e;
        } finally {
            TX.remove();
            try { c.close(); } catch (SQLException ignored) { /* already closed */ }
        }
    }

    /**
     * Gracefully closes the shared connection (call on application shutdown).
     */
    public static void closeConnection() {
        synchronized (DatabaseUtil.class) {
            if (instance != null) {
                try {
                    if (!instance.connection.isClosed()) instance.connection.close();
                } catch (SQLException e) {
                    System.err.println("[DatabaseUtil] Error closing connection: " + e.getMessage());
                } finally {
                    instance = null;
                }
            }
        }
    }

    // ── Helpers ──────────────────────────────────────────────

    private static Connection open() throws SQLException {
        try {
            return DriverManager.getConnection(DB_URL, DB_USER, DB_PASS);
        } catch (SQLException e) {
            throw new SQLException("Cannot connect to the database at " + safeUrl()
                    + ". Is MySQL running and was schema.sql imported? (" + e.getMessage() + ")",
                    e.getSQLState(), e.getErrorCode(), e);
        }
    }

    /** The URL without query parameters — safe to show in error messages. */
    private static String safeUrl() {
        int q = DB_URL.indexOf('?');
        return q >= 0 ? DB_URL.substring(0, q) : DB_URL;
    }

    private static String env(String key, String fallback) {
        return env(key, fallback, false);
    }

    /**
     * Reads an environment variable. For the password an explicitly empty
     * value is respected (XAMPP's root user has no password).
     */
    private static String env(String key, String fallback, boolean allowEmpty) {
        String value = System.getenv(key);
        if (value == null) return fallback;
        if (value.isBlank() && !allowEmpty) return fallback;
        return value;
    }

    /** Smoke-test — run this main method to verify your DB setup. */
    public static void main(String[] args) {
        try {
            Connection conn = getConnection();
            System.out.println("Database connection test PASSED.");
            System.out.println("  Catalog : " + conn.getCatalog());
            System.out.println("  URL     : " + safeUrl());
        } catch (SQLException e) {
            System.err.println("Database connection test FAILED: " + e.getMessage());
        } finally {
            closeConnection();
        }
    }
}
