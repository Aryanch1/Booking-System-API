package com.aryanmouli.booking.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Pure unit tests for the pricing rules. 2027-01-04 is a Monday, 2027-01-02 a Saturday. */
class PricingServiceTest {

    private final PricingService pricing = new PricingService();
    private static final BigDecimal RATE = new BigDecimal("40.00");

    @Test
    void weekdayTwoHoursIsBasePlusTaxOnly() {
        PricingService.PriceQuote quote = pricing.quote(RATE,
                LocalDateTime.of(2027, 1, 4, 10, 0), LocalDateTime.of(2027, 1, 4, 12, 0));
        assertThat(quote.billableHours()).isEqualTo(2.0);
        assertThat(quote.baseAmount()).isEqualByComparingTo("80.00");
        assertThat(quote.weekendSurcharge()).isEqualByComparingTo("0.00");
        assertThat(quote.tax()).isEqualByComparingTo("6.40");
        assertThat(quote.total()).isEqualByComparingTo("86.40");
    }

    @Test
    void partialHalfHourRoundsUpToNextBlock() {
        // 70 minutes bills as 1.5 hours.
        PricingService.PriceQuote quote = pricing.quote(RATE,
                LocalDateTime.of(2027, 1, 4, 10, 0), LocalDateTime.of(2027, 1, 4, 11, 10));
        assertThat(quote.billableHours()).isEqualTo(1.5);
        assertThat(quote.baseAmount()).isEqualByComparingTo("60.00");
    }

    @Test
    void exactHalfHourDoesNotRoundFurther() {
        PricingService.PriceQuote quote = pricing.quote(RATE,
                LocalDateTime.of(2027, 1, 4, 10, 0), LocalDateTime.of(2027, 1, 4, 10, 30));
        assertThat(quote.billableHours()).isEqualTo(0.5);
        assertThat(quote.baseAmount()).isEqualByComparingTo("20.00");
    }

    @Test
    void saturdayAddsTenPercentSurchargeBeforeTax() {
        PricingService.PriceQuote quote = pricing.quote(RATE,
                LocalDateTime.of(2027, 1, 2, 10, 0), LocalDateTime.of(2027, 1, 2, 12, 0));
        assertThat(quote.baseAmount()).isEqualByComparingTo("80.00");
        assertThat(quote.weekendSurcharge()).isEqualByComparingTo("8.00");
        assertThat(quote.tax()).isEqualByComparingTo("7.04");
        assertThat(quote.total()).isEqualByComparingTo("95.04");
    }

    @Test
    void sundayAlsoGetsSurcharge() {
        PricingService.PriceQuote quote = pricing.quote(RATE,
                LocalDateTime.of(2027, 1, 3, 10, 0), LocalDateTime.of(2027, 1, 3, 11, 0));
        assertThat(quote.weekendSurcharge()).isEqualByComparingTo("4.00");
    }

    @Test
    void zeroRateResourceQuotesZero() {
        PricingService.PriceQuote quote = pricing.quote(BigDecimal.ZERO,
                LocalDateTime.of(2027, 1, 4, 10, 0), LocalDateTime.of(2027, 1, 4, 12, 0));
        assertThat(quote.total()).isEqualByComparingTo("0.00");
    }

    @Test
    void endBeforeStartIsRejected() {
        assertThatThrownBy(() -> pricing.quote(RATE,
                LocalDateTime.of(2027, 1, 4, 12, 0), LocalDateTime.of(2027, 1, 4, 10, 0)))
                .isInstanceOf(BookingExceptions.BookingValidationException.class);
    }
}
