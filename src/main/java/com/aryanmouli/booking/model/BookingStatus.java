package com.aryanmouli.booking.model;

/**
 * Booking lifecycle:
 * PENDING -&gt; CONFIRMED -&gt; COMPLETED, and PENDING/CONFIRMED -&gt; CANCELLED.
 * Only PENDING and CONFIRMED bookings hold their time slot; a CANCELLED or
 * COMPLETED booking never blocks a new reservation.
 */
public enum BookingStatus {
    PENDING,
    CONFIRMED,
    CANCELLED,
    COMPLETED;

    /** True while this status still reserves the slot against other bookings. */
    public boolean holdsSlot() {
        return this == PENDING || this == CONFIRMED;
    }
}
