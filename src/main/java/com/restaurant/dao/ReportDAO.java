package com.restaurant.dao;

import com.restaurant.util.DatabaseUtil;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Read-only queries behind the manager's Overview tab
 * (revenue, open work and best-selling dishes for one branch).
 *
 * <p>Revenue counts what was actually collected: the payment amount
 * (subtotal + tax + tip) on the day the payment was taken.</p>
 */
public class ReportDAO {

    /** One row of the "best sellers" list. */
    public record TopItem(String title, int quantity, double revenue) {}

    /** Money collected in a branch on a calendar day. */
    public double revenueOn(int branchId, LocalDate day) throws SQLException {
        String sql = """
                SELECT COALESCE(SUM(p.amount), 0) FROM payment p
                JOIN bill b ON p.bill_id = b.bill_id
                JOIN `order` o ON b.order_id = o.order_id
                JOIN restaurant_table t ON o.table_id = t.table_id
                WHERE t.branch_id = ? AND p.created_at >= ? AND p.created_at < ?
                """;
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, branchId);
            ps.setTimestamp(2, Timestamp.valueOf(day.atStartOfDay()));
            ps.setTimestamp(3, Timestamp.valueOf(day.plusDays(1).atStartOfDay()));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getDouble(1) : 0;
            }
        }
    }

    /** Revenue for each of the last {@code days} days, oldest first (zero-filled). */
    public Map<LocalDate, Double> revenueByDay(int branchId, int days) throws SQLException {
        Map<LocalDate, Double> result = new LinkedHashMap<>();
        LocalDate today = LocalDate.now();
        for (int i = days - 1; i >= 0; i--) result.put(today.minusDays(i), 0.0);

        String sql = """
                SELECT DATE(p.created_at) AS d, SUM(p.amount) AS total FROM payment p
                JOIN bill b ON p.bill_id = b.bill_id
                JOIN `order` o ON b.order_id = o.order_id
                JOIN restaurant_table t ON o.table_id = t.table_id
                WHERE t.branch_id = ? AND p.created_at >= ?
                GROUP BY DATE(p.created_at)
                """;
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, branchId);
            ps.setTimestamp(2, Timestamp.valueOf(today.minusDays(days - 1L).atStartOfDay()));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    LocalDate d = rs.getDate("d").toLocalDate();
                    if (result.containsKey(d)) result.put(d, rs.getDouble("total"));
                }
            }
        }
        return result;
    }

    /** Orders still running (not cancelled, not paid). */
    public int countOpenOrders(int branchId) throws SQLException {
        return count("""
                SELECT COUNT(*) FROM `order` o
                JOIN restaurant_table t ON o.table_id = t.table_id
                LEFT JOIN bill b ON b.order_id = o.order_id
                WHERE t.branch_id = ? AND o.status <> 'CANCELED'
                  AND (b.bill_id IS NULL OR b.is_paid = FALSE)
                """, branchId);
    }

    public int countUnpaidBills(int branchId) throws SQLException {
        return count("""
                SELECT COUNT(*) FROM bill b
                JOIN `order` o ON b.order_id = o.order_id
                JOIN restaurant_table t ON o.table_id = t.table_id
                WHERE t.branch_id = ? AND b.is_paid = FALSE
                """, branchId);
    }

    public int countTables(int branchId) throws SQLException {
        return count("SELECT COUNT(*) FROM restaurant_table WHERE branch_id = ?", branchId);
    }

    public int countOccupiedTables(int branchId) throws SQLException {
        return count("SELECT COUNT(*) FROM restaurant_table WHERE branch_id = ? AND status = 'OCCUPIED'", branchId);
    }

    /** Best sellers by quantity over the last {@code days} days (paid and unpaid orders). */
    public List<TopItem> topItems(int branchId, int days, int limit) throws SQLException {
        String sql = """
                SELECT m.title, SUM(mi.quantity) AS qty,
                       SUM(mi.quantity * COALESCE(mi.unit_price, m.price)) AS revenue
                FROM meal_item mi
                JOIN menu_item m ON mi.menu_item_id = m.item_id
                JOIN meal ml ON mi.meal_id = ml.meal_id
                JOIN `order` o ON ml.order_id = o.order_id
                JOIN restaurant_table t ON o.table_id = t.table_id
                WHERE t.branch_id = ? AND o.status <> 'CANCELED' AND o.created_at >= ?
                GROUP BY m.item_id, m.title
                ORDER BY qty DESC, revenue DESC
                LIMIT ?
                """;
        List<TopItem> list = new ArrayList<>();
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, branchId);
            ps.setTimestamp(2, Timestamp.valueOf(LocalDate.now().minusDays(days - 1L).atStartOfDay()));
            ps.setInt(3, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new TopItem(rs.getString("title"), rs.getInt("qty"), rs.getDouble("revenue")));
                }
            }
        }
        return list;
    }

    private int count(String sql, int branchId) throws SQLException {
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }
}
