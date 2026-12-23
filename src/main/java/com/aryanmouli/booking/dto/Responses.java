package com.aryanmouli.booking.dto;

import com.aryanmouli.booking.model.BookableResource;
import com.aryanmouli.booking.model.Booking;
import com.aryanmouli.booking.model.BookingStatus;
import com.aryanmouli.booking.model.ResourceType;
import com.aryanmouli.booking.service.PricingService;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Outbound response bodies. Entities never leave the service layer directly. */
public final class Responses {

    private Responses() {
    }

    public record ResourceResponse(Long id, String name, ResourceType type, String description,
                                   int capacity, BigDecimal hourlyRate, boolean active) {
        public static ResourceResponse from(BookableResource r) {
            return new ResourceResponse(r.getId(), r.getName(), r.getType(), r.getDescription(),
                    r.getCapacity(), r.getHourlyRate(), r.isActive());
        }
    }

    public record BookingResponse(Long id, Long resourceId, String resourceName,
                                  String guestName, String guestEmail, int guests,
                                  LocalDateTime startTime, LocalDateTime endTime,
                                  BookingStatus status, BigDecimal totalPrice, String notes,
                                  LocalDateTime createdAt, LocalDateTime updatedAt) {
        public static BookingResponse from(Booking b) {
            return new BookingResponse(b.getId(), b.getResource().getId(), b.getResource().getName(),
                    b.getGuestName(), b.getGuestEmail(), b.getGuests(),
                    b.getStartTime(), b.getEndTime(), b.getStatus(), b.getTotalPrice(), b.getNotes(),
                    b.getCreatedAt(), b.getUpdatedAt());
        }
    }

    public record QuoteResponse(Long resourceId, String resourceName,
                                LocalDateTime startTime, LocalDateTime endTime,
                                boolean available,
                                BigDecimal hourlyRate, double billableHours,
                                BigDecimal baseAmount, BigDecimal weekendSurcharge,
                                BigDecimal tax, BigDecimal total) {
        public static QuoteResponse of(BookableResource r, LocalDateTime start, LocalDateTime end,
                                       boolean available, PricingService.PriceQuote q) {
            return new QuoteResponse(r.getId(), r.getName(), start, end, available,
                    q.hourlyRate(), q.billableHours(), q.baseAmount(),
                    q.weekendSurcharge(), q.tax(), q.total());
        }
    }

    /** Availability of one resource for one window, with the conflicting bookings named. */
    public record AvailabilityResponse(Long resourceId, String resourceName,
                                       LocalDateTime startTime, LocalDateTime endTime,
                                       boolean available, List<BookingResponse> conflicts) {
    }
}
