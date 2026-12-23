package com.aryanmouli.booking.service;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Pricing rules, kept as a pure calculation so they are easy to unit test:
 * <ul>
 *   <li>Billable time is rounded up to the nearest half hour.</li>
 *   <li>Bookings starting on a Saturday or Sunday carry a 10% weekend surcharge.</li>
 *   <li>8% tax is added on the subtotal after the surcharge.</li>
 *   <li>All money is {@link BigDecimal}, rounded HALF_UP to cents.</li>
 * </ul>
 */
@Service
public class PricingService {

    public static final BigDecimal WEEKEND_SURCHARGE_RATE = new BigDecimal("0.10");
    public static final BigDecimal TAX_RATE = new BigDecimal("0.08");
    private static final long BILLING_BLOCK_MINUTES = 30;

    /** Itemised quote returned to callers and stored on the booking as the total. */
    public record PriceQuote(
            BigDecimal hourlyRate,
            double billableHours,
            BigDecimal baseAmount,
            BigDecimal weekendSurcharge,
            BigDecimal tax,
            BigDecimal total) {
    }

    public PriceQuote quote(BigDecimal hourlyRate, LocalDateTime start, LocalDateTime end) {
        long minutes = Duration.between(start, end).toMinutes();
        if (minutes <= 0) {
            throw new BookingExceptions.BookingValidationException("End time must be after start time");
        }
        long blocks = (minutes + BILLING_BLOCK_MINUTES - 1) / BILLING_BLOCK_MINUTES;
        double billableHours = blocks * (BILLING_BLOCK_MINUTES / 60.0);

        BigDecimal base = hourlyRate
                .multiply(BigDecimal.valueOf(blocks))
                .divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);

        DayOfWeek day = start.getDayOfWeek();
        boolean weekend = day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
        BigDecimal surcharge = weekend
                ? base.multiply(WEEKEND_SURCHARGE_RATE).setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        BigDecimal tax = base.add(surcharge).multiply(TAX_RATE).setScale(2, RoundingMode.HALF_UP);
        BigDecimal total = base.add(surcharge).add(tax).setScale(2, RoundingMode.HALF_UP);

        return new PriceQuote(hourlyRate, billableHours, base, surcharge, tax, total);
    }
}
