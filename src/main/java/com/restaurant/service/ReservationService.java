package com.restaurant.service;

import com.restaurant.dao.CustomerDAO;
import com.restaurant.dao.NotificationDAO;
import com.restaurant.dao.ReservationDAO;
import com.restaurant.dao.TableDAO;
import com.restaurant.exception.RestaurantException;
import com.restaurant.exception.TableNotAvailableException;
import com.restaurant.model.Notification;
import com.restaurant.model.Reservation;
import com.restaurant.model.RestaurantTable;
import com.restaurant.model.enums.NotificationType;
import com.restaurant.model.enums.ReservationStatus;
import com.restaurant.model.enums.TableStatus;
import com.restaurant.util.DatabaseUtil;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Business rules for table availability and reservations.
 *
 * <h3>Rules</h3>
 * <ul>
 *   <li>A party keeps a table for {@value #SEATING_HOURS} hours, so two
 *       bookings on one table must be at least that far apart.</li>
 *   <li>Guests may not exceed the table's capacity; bookings cannot be in the past.</li>
 *   <li>A future booking does <em>not</em> block the table today. The table is
 *       only held (status RESERVED) from {@value #HOLD_MINUTES} minutes before
 *       the booking until {@value #GRACE_MINUTES} minutes after it — this is
 *       applied at booking time and kept up to date by the background
 *       {@link ReservationNotificationService}.</li>
 *   <li>Check-in seats the party (table OCCUPIED); cancel / no-show release the hold.</li>
 * </ul>
 */
public class ReservationService {

    public static final int SEATING_HOURS = TableDAO.SEATING_HOURS;
    public static final int HOLD_MINUTES  = 60;
    public static final int GRACE_MINUTES = 30;
    public static final int MAX_GUESTS    = 50;

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm");

    private final ReservationDAO  reservationDAO  = new ReservationDAO();
    private final TableDAO        tableDAO        = new TableDAO();
    private final CustomerDAO     customerDAO     = new CustomerDAO();
    private final NotificationDAO notificationDAO = new NotificationDAO();

    /**
     * Tables that can take {@code guests} people at {@code when}
     * ({@code null} = a walk-in party right now).
     */
    public List<RestaurantTable> findAvailable(int branchId, int guests, LocalDateTime when) throws SQLException {
        checkGuests(guests);
        return when == null
                ? tableDAO.findAvailableTables(branchId, guests)
                : tableDAO.findAvailableAtTime(branchId, guests, when);
    }

    /** Books a table after checking capacity, time and conflicts. */
    public Reservation book(int tableId, Integer customerId, int receptionistId,
                            LocalDateTime when, int guests, String notes) throws SQLException {
        checkGuests(guests);
        checkTime(when);
        return DatabaseUtil.inTransaction(() -> {
            tableDAO.lock(tableId);   // one booking per table at a time
            RestaurantTable table = requireTable(tableId);
            checkFits(table, guests);
            if (reservationDAO.hasConflict(tableId, when, SEATING_HOURS, 0)) {
                throw new TableNotAvailableException("Table " + table.getTableNumber()
                        + " is already booked within " + SEATING_HOURS + " hours of " + when.format(WHEN) + ".");
            }
            if (isSoon(when) && table.getStatus() == TableStatus.OCCUPIED) {
                throw new TableNotAvailableException("Table " + table.getTableNumber()
                        + " is occupied right now. Pick another table or a later time.");
            }
            Reservation r = new Reservation();
            r.setTableId(tableId);
            r.setCustomerId(customerId);
            r.setReservedByUserId(receptionistId);
            r.setTimeOfReservation(when);
            r.setPeopleCount(guests);
            r.setStatus(ReservationStatus.CONFIRMED);
            r.setNotes(blankToNull(notes));
            reservationDAO.insert(r);
            applyHold(table, when);
            return reservationDAO.findById(r.getReservationId());
        });
    }

    /**
     * Seats a walk-in party right away: the table must be FREE, big enough and
     * have no booking in the next {@value #SEATING_HOURS} hours. The table
     * becomes OCCUPIED and the waiter can start the order.
     */
    public RestaurantTable seatWalkIn(int tableId, int guests) throws SQLException {
        checkGuests(guests);
        return DatabaseUtil.inTransaction(() -> {
            tableDAO.lock(tableId);
            RestaurantTable table = requireTable(tableId);
            checkFits(table, guests);
            if (table.getStatus() != TableStatus.FREE) {
                throw new TableNotAvailableException("Table " + table.getTableNumber() + " is "
                        + table.getStatus() + " right now.");
            }
            if (reservationDAO.hasConflict(tableId, LocalDateTime.now(), SEATING_HOURS, 0)) {
                throw new TableNotAvailableException("Table " + table.getTableNumber()
                        + " is booked within the next " + SEATING_HOURS + " hours.");
            }
            tableDAO.updateStatus(tableId, TableStatus.OCCUPIED);
            table.setStatus(TableStatus.OCCUPIED);
            return table;
        });
    }

    /** Changes the time, party size or notes of a confirmed booking. */
    public Reservation update(int reservationId, LocalDateTime when, int guests, String notes) throws SQLException {
        checkGuests(guests);
        checkTime(when);
        return DatabaseUtil.inTransaction(() -> {
            Reservation r = requireReservation(reservationId);
            tableDAO.lock(r.getTableId());
            if (r.getStatus() != ReservationStatus.CONFIRMED && r.getStatus() != ReservationStatus.PENDING) {
                throw new RestaurantException("Only confirmed reservations can be changed (this one is "
                        + r.getStatus() + ").");
            }
            RestaurantTable table = requireTable(r.getTableId());
            checkFits(table, guests);
            if (reservationDAO.hasConflict(r.getTableId(), when, SEATING_HOURS, reservationId)) {
                throw new TableNotAvailableException("Table " + table.getTableNumber()
                        + " is already booked within " + SEATING_HOURS + " hours of " + when.format(WHEN) + ".");
            }
            r.setTimeOfReservation(when);
            r.setPeopleCount(guests);
            r.setNotes(blankToNull(notes));
            reservationDAO.update(r);
            releaseHoldIfUnused(table.getTableId(), 0);
            applyHold(requireTable(r.getTableId()), when);
            return reservationDAO.findById(reservationId);
        });
    }

    /** Cancels a booking (requirement: customers can cancel) and releases the table hold. */
    public void cancel(int reservationId) throws SQLException {
        DatabaseUtil.inTransaction(() -> {
            Reservation r = requireReservation(reservationId);
            if (r.getStatus() == ReservationStatus.CHECKED_IN) {
                throw new RestaurantException("The guests are already seated — this reservation can no longer be cancelled.");
            }
            if (r.getStatus() == ReservationStatus.CANCELED || r.getStatus() == ReservationStatus.ABANDONED) {
                throw new RestaurantException("Reservation #" + reservationId + " is already closed.");
            }
            reservationDAO.cancel(reservationId);
            releaseHoldIfUnused(r.getTableId(), reservationId);

            Notification n = new Notification();
            n.setReservationId(reservationId);
            n.setCustomerId(r.getCustomerId());
            n.setNotificationType(NotificationType.SYSTEM);
            n.setSent(true);
            n.setContent(String.format("Cancelled: reservation #%d for %s (%d guests, Table %s) on %s.",
                    reservationId, r.getCustomerName(), r.getPeopleCount(), r.getTableNumber(),
                    r.getTimeOfReservation().format(WHEN)));
            notificationDAO.insert(n);
            return null;
        });
    }

    /** Marks a booking as a no-show and releases the table. */
    public void markNoShow(int reservationId) throws SQLException {
        DatabaseUtil.inTransaction(() -> {
            Reservation r = requireReservation(reservationId);
            if (r.getStatus() != ReservationStatus.CONFIRMED) {
                throw new RestaurantException("Only confirmed reservations can be marked as no-show.");
            }
            if (r.getTimeOfReservation().isAfter(LocalDateTime.now())) {
                throw new RestaurantException("The reservation time has not come yet.");
            }
            reservationDAO.updateStatus(reservationId, ReservationStatus.ABANDONED);
            releaseHoldIfUnused(r.getTableId(), reservationId);
            return null;
        });
    }

    /** Seats an arriving party: reservation CHECKED_IN, table OCCUPIED. */
    public void checkIn(int reservationId) throws SQLException {
        DatabaseUtil.inTransaction(() -> {
            Reservation r = requireReservation(reservationId);
            tableDAO.lock(r.getTableId());
            if (r.getStatus() != ReservationStatus.CONFIRMED) {
                throw new RestaurantException("Only confirmed reservations can be checked in (this one is "
                        + r.getStatus() + ").");
            }
            if (!r.getTimeOfReservation().toLocalDate().equals(LocalDate.now())) {
                throw new RestaurantException("This reservation is for " + r.getTimeOfReservation().format(WHEN)
                        + " — only today's guests can be checked in.");
            }
            RestaurantTable table = requireTable(r.getTableId());
            if (table.getStatus() == TableStatus.OCCUPIED) {
                throw new TableNotAvailableException("Table " + table.getTableNumber()
                        + " is still occupied. Wait until it is paid and free, or rebook on another table.");
            }
            reservationDAO.checkIn(reservationId);
            tableDAO.updateStatus(table.getTableId(), TableStatus.OCCUPIED);
            if (r.getCustomerId() != null) customerDAO.updateLastVisited(r.getCustomerId());
            return null;
        });
    }

    /**
     * Keeps table holds in line with the clock: holds FREE tables whose
     * booking is near and releases holds whose booking is long past.
     * Called by the background daemon every minute.
     */
    public void refreshTableHolds() throws SQLException {
        LocalDateTime now = LocalDateTime.now();
        for (Reservation r : reservationDAO.findUpcoming(now.minusMinutes(GRACE_MINUTES), now.plusMinutes(HOLD_MINUTES))) {
            RestaurantTable t = tableDAO.findById(r.getTableId());
            if (t != null && t.getStatus() == TableStatus.FREE) tableDAO.updateStatus(t.getTableId(), TableStatus.RESERVED);
        }
        for (RestaurantTable t : tableDAO.findReserved()) {
            releaseHoldIfUnused(t.getTableId(), 0);
        }
    }

    // ── Internal rules ──────────────────────────────────────

    private void checkGuests(int guests) {
        if (guests < 1 || guests > MAX_GUESTS) {
            throw new RestaurantException("Number of guests must be between 1 and " + MAX_GUESTS + ".");
        }
    }

    private void checkTime(LocalDateTime when) {
        if (when == null) throw new RestaurantException("Choose a date and time.");
        if (when.isBefore(LocalDateTime.now().minusMinutes(5))) {
            throw new RestaurantException("That time is in the past. Choose a future time.");
        }
    }

    private void checkFits(RestaurantTable table, int guests) {
        if (guests > table.getMaxCapacity()) {
            throw new TableNotAvailableException("Table " + table.getTableNumber() + " seats at most "
                    + table.getMaxCapacity() + " guests.");
        }
    }

    private boolean isSoon(LocalDateTime when) {
        return when.isBefore(LocalDateTime.now().plusHours(SEATING_HOURS));
    }

    private boolean isInHoldWindow(LocalDateTime when) {
        LocalDateTime now = LocalDateTime.now();
        return !when.isBefore(now.minusMinutes(GRACE_MINUTES)) && !when.isAfter(now.plusMinutes(HOLD_MINUTES));
    }

    /** Holds a FREE table when its booking is about to start. */
    private void applyHold(RestaurantTable table, LocalDateTime when) throws SQLException {
        if (isInHoldWindow(when) && table.getStatus() == TableStatus.FREE) {
            tableDAO.updateStatus(table.getTableId(), TableStatus.RESERVED);
        }
    }

    /** Frees a RESERVED table unless another booking still needs the hold. */
    private void releaseHoldIfUnused(int tableId, int ignoreReservationId) throws SQLException {
        RestaurantTable t = tableDAO.findById(tableId);
        if (t == null || t.getStatus() != TableStatus.RESERVED) return;
        LocalDateTime now = LocalDateTime.now();
        boolean stillNeeded = reservationDAO.hasConfirmedBetween(tableId,
                now.minusMinutes(GRACE_MINUTES), now.plusMinutes(HOLD_MINUTES), ignoreReservationId);
        if (!stillNeeded) tableDAO.updateStatus(tableId, TableStatus.FREE);
    }

    private RestaurantTable requireTable(int tableId) throws SQLException {
        RestaurantTable t = tableDAO.findById(tableId);
        if (t == null) throw new TableNotAvailableException("This table no longer exists.");
        return t;
    }

    private Reservation requireReservation(int reservationId) throws SQLException {
        Reservation r = reservationDAO.findById(reservationId);
        if (r == null) throw new RestaurantException("Reservation #" + reservationId + " no longer exists.");
        return r;
    }

    private static String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}
