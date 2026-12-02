package com.restaurant.dao;

import com.restaurant.model.Reservation;
import com.restaurant.model.enums.ReservationStatus;
import com.restaurant.util.DatabaseUtil;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * DAO for the {@code reservation} table.
 * Supports creation, cancellation, and time-based queries
 * used by both the Receptionist dashboard and the notification daemon.
 *
 * <p>Every query joins the customer and table so lists can show
 * "Laylo Hasanova · Table T-05" instead of raw IDs.</p>
 */
public class ReservationDAO {

    private static final String SELECT = """
            SELECT r.*, c.full_name AS customer_name, t.table_number
            FROM reservation r
            JOIN restaurant_table t ON r.table_id = t.table_id
            LEFT JOIN customer c ON r.customer_id = c.customer_id
            """;

    /**
     * Today's and upcoming reservations for a branch (cancelled and no-show
     * ones are hidden), soonest first.
     */
    public List<Reservation> findByBranch(int branchId) throws SQLException {
        String sql = SELECT + """
                WHERE t.branch_id = ? AND r.status NOT IN ('CANCELED','ABANDONED')
                  AND r.time_of_reservation >= ?
                ORDER BY r.time_of_reservation ASC
                """;
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, branchId);
            ps.setTimestamp(2, Timestamp.valueOf(LocalDateTime.now().toLocalDate().atStartOfDay()));
            return list(ps);
        }
    }

    public Reservation findById(int reservationId) throws SQLException {
        String sql = SELECT + " WHERE r.reservation_id = ?";
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, reservationId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return mapRow(rs);
            }
        }
        return null;
    }

    /**
     * Finds upcoming confirmed reservations within a time window.
     * Used by the background notification daemon to detect approaching reservations.
     *
     * @param from start of window (inclusive)
     * @param to   end of window (inclusive)
     * @return list of confirmed reservations in the window
     */
    public List<Reservation> findUpcoming(LocalDateTime from, LocalDateTime to) throws SQLException {
        String sql = SELECT + """
                WHERE r.status = 'CONFIRMED'
                  AND r.time_of_reservation BETWEEN ? AND ?
                ORDER BY r.time_of_reservation ASC
                """;
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setTimestamp(1, Timestamp.valueOf(from));
            ps.setTimestamp(2, Timestamp.valueOf(to));
            return list(ps);
        }
    }

    /**
     * True if the table already has a CONFIRMED or CHECKED_IN reservation
     * less than {@code seatingHours} before or after {@code time}.
     *
     * @param excludeReservationId reservation to ignore (when editing), or 0
     */
    public boolean hasConflict(int tableId, LocalDateTime time, int seatingHours,
                               int excludeReservationId) throws SQLException {
        String sql = """
                SELECT COUNT(*) FROM reservation
                WHERE table_id = ? AND status IN ('CONFIRMED','CHECKED_IN')
                  AND time_of_reservation > ? AND time_of_reservation < ?
                  AND reservation_id <> ?
                """;
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, tableId);
            ps.setTimestamp(2, Timestamp.valueOf(time.minusHours(seatingHours)));
            ps.setTimestamp(3, Timestamp.valueOf(time.plusHours(seatingHours)));
            ps.setInt(4, excludeReservationId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    /** True if another CONFIRMED reservation for the table falls inside the window. */
    public boolean hasConfirmedBetween(int tableId, LocalDateTime from, LocalDateTime to,
                                       int excludeReservationId) throws SQLException {
        String sql = """
                SELECT COUNT(*) FROM reservation
                WHERE table_id = ? AND status = 'CONFIRMED'
                  AND time_of_reservation BETWEEN ? AND ?
                  AND reservation_id <> ?
                """;
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, tableId);
            ps.setTimestamp(2, Timestamp.valueOf(from));
            ps.setTimestamp(3, Timestamp.valueOf(to));
            ps.setInt(4, excludeReservationId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    public int insert(Reservation reservation) throws SQLException {
        String sql = """
                INSERT INTO reservation
                    (table_id, customer_id, reserved_by_user_id,
                     time_of_reservation, people_count, status, notes)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = DatabaseUtil.getConnection()
                .prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, reservation.getTableId());
            setNullableInt(ps, 2, reservation.getCustomerId());
            setNullableInt(ps, 3, reservation.getReservedByUserId());
            ps.setTimestamp(4, Timestamp.valueOf(reservation.getTimeOfReservation()));
            ps.setInt(5, reservation.getPeopleCount());
            ps.setString(6, reservation.getStatus().name());
            ps.setString(7, reservation.getNotes());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    int id = keys.getInt(1);
                    reservation.setReservationId(id);
                    return id;
                }
            }
        }
        return -1;
    }

    public void updateStatus(int reservationId, ReservationStatus status) throws SQLException {
        String sql = "UPDATE reservation SET status = ? WHERE reservation_id = ?";
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setString(1, status.name());
            ps.setInt(2, reservationId);
            ps.executeUpdate();
        }
    }

    public void cancel(int reservationId) throws SQLException {
        updateStatus(reservationId, ReservationStatus.CANCELED);
    }

    public void checkIn(int reservationId) throws SQLException {
        String sql = "UPDATE reservation SET status = 'CHECKED_IN', checkin_time = ? WHERE reservation_id = ?";
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setTimestamp(1, Timestamp.valueOf(LocalDateTime.now()));
            ps.setInt(2, reservationId);
            ps.executeUpdate();
        }
    }

    public void update(Reservation reservation) throws SQLException {
        String sql = """
                UPDATE reservation
                SET table_id = ?, time_of_reservation = ?, people_count = ?, notes = ?, status = ?
                WHERE reservation_id = ?
                """;
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, reservation.getTableId());
            ps.setTimestamp(2, Timestamp.valueOf(reservation.getTimeOfReservation()));
            ps.setInt(3, reservation.getPeopleCount());
            ps.setString(4, reservation.getNotes());
            ps.setString(5, reservation.getStatus().name());
            ps.setInt(6, reservation.getReservationId());
            ps.executeUpdate();
        }
    }

    /** Searches reservations (past and future) by customer name or phone for a given branch. */
    public List<Reservation> searchByCustomer(String query, int branchId) throws SQLException {
        String sql = SELECT + """
                WHERE t.branch_id = ?
                  AND r.status NOT IN ('CANCELED','ABANDONED')
                  AND (c.full_name LIKE ? OR c.phone LIKE ?)
                ORDER BY r.time_of_reservation DESC
                """;
        String pattern = "%" + query + "%";
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, branchId);
            ps.setString(2, pattern);
            ps.setString(3, pattern);
            return list(ps);
        }
    }

    /** Reservations booked for today in a branch (any status) — for the manager overview. */
    public int countForDay(int branchId, java.time.LocalDate day) throws SQLException {
        String sql = """
                SELECT COUNT(*) FROM reservation r
                JOIN restaurant_table t ON r.table_id = t.table_id
                WHERE t.branch_id = ? AND r.status IN ('CONFIRMED','CHECKED_IN')
                  AND r.time_of_reservation >= ? AND r.time_of_reservation < ?
                """;
        try (PreparedStatement ps = DatabaseUtil.getConnection().prepareStatement(sql)) {
            ps.setInt(1, branchId);
            ps.setTimestamp(2, Timestamp.valueOf(day.atStartOfDay()));
            ps.setTimestamp(3, Timestamp.valueOf(day.plusDays(1).atStartOfDay()));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    // ── Helpers ─────────────────────────────────────────────

    private List<Reservation> list(PreparedStatement ps) throws SQLException {
        List<Reservation> list = new ArrayList<>();
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) list.add(mapRow(rs));
        }
        return list;
    }

    private void setNullableInt(PreparedStatement ps, int index, Integer value) throws SQLException {
        if (value != null) {
            ps.setInt(index, value);
        } else {
            ps.setNull(index, Types.INTEGER);
        }
    }

    private Reservation mapRow(ResultSet rs) throws SQLException {
        Reservation r = new Reservation();
        r.setReservationId(rs.getInt("reservation_id"));
        r.setTableId(rs.getInt("table_id"));
        int cid = rs.getInt("customer_id");
        r.setCustomerId(rs.wasNull() ? null : cid);
        int uid = rs.getInt("reserved_by_user_id");
        r.setReservedByUserId(rs.wasNull() ? null : uid);
        r.setTimeOfReservation(rs.getTimestamp("time_of_reservation").toLocalDateTime());
        r.setPeopleCount(rs.getInt("people_count"));
        r.setStatus(ReservationStatus.valueOf(rs.getString("status")));
        r.setNotes(rs.getString("notes"));
        Timestamp ci = rs.getTimestamp("checkin_time");
        if (ci != null) r.setCheckinTime(ci.toLocalDateTime());
        Timestamp ca = rs.getTimestamp("created_at");
        if (ca != null) r.setCreatedAt(ca.toLocalDateTime());
        String name = rs.getString("customer_name");
        r.setCustomerName(name != null ? name : "Walk-in");
        r.setTableNumber(rs.getString("table_number"));
        return r;
    }
}
