package com.aryanmouli.booking.config;

import com.aryanmouli.booking.model.BookableResource;
import com.aryanmouli.booking.model.Booking;
import com.aryanmouli.booking.model.BookingStatus;
import com.aryanmouli.booking.model.ResourceType;
import com.aryanmouli.booking.repository.BookingRepository;
import com.aryanmouli.booking.repository.ResourceRepository;
import com.aryanmouli.booking.service.PricingService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Demo data so the API is explorable immediately after startup: five resources
 * and a few bookings tomorrow. Runs only when the resource table is empty and
 * {@code booking.seed.enabled} is true (tests turn it off).
 */
@Configuration
public class SeedData {

    @Bean
    CommandLineRunner seed(ResourceRepository resources, BookingRepository bookings,
                           PricingService pricing,
                           @Value("${booking.seed.enabled:true}") boolean enabled) {
        return args -> {
            if (!enabled || resources.count() > 0) {
                return;
            }
            BookableResource aurora = resources.save(new BookableResource(
                    "Aurora Meeting Room", ResourceType.ROOM,
                    "Glass-walled room with a 4K display and whiteboard", 8, new BigDecimal("40.00")));
            BookableResource harbor = resources.save(new BookableResource(
                    "Harbor Boardroom", ResourceType.ROOM,
                    "Boardroom with video conferencing for 20", 20, new BigDecimal("95.00")));
            BookableResource focus = resources.save(new BookableResource(
                    "Focus Pod 3", ResourceType.ROOM,
                    "Single-person quiet pod for calls and deep work", 1, new BigDecimal("12.00")));
            BookableResource massage = resources.save(new BookableResource(
                    "Deep Tissue Massage", ResourceType.SERVICE,
                    "60 to 90 minute session with a licensed therapist", 1, new BigDecimal("70.00")));
            resources.save(new BookableResource(
                    "Cinema Camera Kit", ResourceType.EQUIPMENT,
                    "Camera body, two lenses, tripod and lighting kit", 1, new BigDecimal("55.00")));

            LocalDate tomorrow = LocalDate.now().plusDays(1);
            seedBooking(bookings, pricing, aurora, "Priya Nair", "priya@example.com", 6,
                    tomorrow.atTime(LocalTime.of(10, 0)), tomorrow.atTime(LocalTime.of(11, 30)),
                    BookingStatus.CONFIRMED, "Sprint planning");
            seedBooking(bookings, pricing, aurora, "Marcus Lee", "marcus@example.com", 4,
                    tomorrow.atTime(LocalTime.of(11, 30)), tomorrow.atTime(LocalTime.of(12, 30)),
                    BookingStatus.PENDING, "Back to back with the previous booking");
            seedBooking(bookings, pricing, harbor, "Elena Ruiz", "elena@example.com", 14,
                    tomorrow.atTime(LocalTime.of(9, 0)), tomorrow.atTime(LocalTime.of(12, 0)),
                    BookingStatus.CONFIRMED, "Quarterly review");
            seedBooking(bookings, pricing, focus, "Sam Ortiz", "sam@example.com", 1,
                    tomorrow.atTime(LocalTime.of(14, 0)), tomorrow.atTime(LocalTime.of(15, 0)),
                    BookingStatus.CONFIRMED, null);
            seedBooking(bookings, pricing, massage, "Jordan Kim", "jordan@example.com", 1,
                    tomorrow.atTime(LocalTime.of(16, 0)), tomorrow.atTime(LocalTime.of(17, 0)),
                    BookingStatus.PENDING, null);
        };
    }

    private void seedBooking(BookingRepository bookings, PricingService pricing,
                             BookableResource resource, String name, String email, int guests,
                             LocalDateTime start, LocalDateTime end, BookingStatus status, String notes) {
        Booking booking = new Booking(resource, name, email, guests, start, end,
                pricing.quote(resource.getHourlyRate(), start, end).total(), notes);
        booking.setStatus(status);
        bookings.save(booking);
    }
}
