package com.restaurant.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The food ordered for one seat within an {@link Order}.
 * {@code seatNumber} is display data (1, 2, 3 …) loaded by the DAO with a JOIN;
 * {@code seatId} is the database key of the seat.
 */
public class Meal {
    private int mealId;
    private int orderId;
    private int seatId;
    private int seatNumber;
    private final List<MealItem> items = new ArrayList<>();

    public Meal(int mealId, int orderId, int seatId) {
        this.mealId = mealId;
        this.orderId = orderId;
        this.seatId = seatId;
    }

    public int getMealId()                  { return mealId; }
    public void setMealId(int mealId)       { this.mealId = mealId; }
    public int getOrderId()                 { return orderId; }
    public int getSeatId()                  { return seatId; }
    public int getSeatNumber()              { return seatNumber; }
    public void setSeatNumber(int number)   { this.seatNumber = number; }
    public List<MealItem> getItems()        { return Collections.unmodifiableList(items); }
    public void addItem(MealItem item)      { items.add(item); }

    /** Sum of every line on this seat's meal. */
    public double getSubtotal() {
        return items.stream().mapToDouble(MealItem::getLineTotal).sum();
    }

    @Override
    public String toString() { return "Meal #" + mealId + " — Seat " + (seatNumber > 0 ? seatNumber : seatId); }
}