package com.aryanmouli.booking.service;

import com.aryanmouli.booking.dto.Requests;
import com.aryanmouli.booking.dto.Responses;
import com.aryanmouli.booking.model.BookableResource;
import com.aryanmouli.booking.model.Booking;
import com.aryanmouli.booking.model.BookingStatus;
import com.aryanmouli.booking.repository.BookingRepository;
import com.aryanmouli.booking.repository.ResourceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Booking rules and lifecycle.
 *
 * <h2>How double booking is prevented</h2>
 * A naive "check for overlap, then insert" races: two concurrent requests can
 * both see a free slot and both insert. This service closes that race with a
 * pessimistic row lock, inside one transaction:
 * <ol>
 *   <li>{@code SELECT ... FOR UPDATE} on the resource row
 *       ({@link ResourceRepository#findByIdForUpdate}). Concurrent creates for
 *       the same resource queue on this lock; creates for different resources
 *       use different rows and never block each other.</li>
 *   <li>Only after the lock is held, query for overlapping PENDING/CONFIRMED
 *       bookings. Because the previous transaction had to commit (releasing
 *       the lock) before this one proceeds, its booking is visible here.</li>
 *   <li>Insert and commit, which releases the lock for the next waiter.</li>
 * </ol>
 * So exactly one of any set of concurrent overlapping requests succeeds and
 * the rest get {@link BookingExceptions.SlotUnavailableException} (HTTP 409).
 * The same lock guards reschedule, so a move cannot race a new booking into
 * the target slot either. Optimistic {@code @Version} columns additionally
 * protect single-row updates (cancel/confirm/complete) from lost updates.
 */
@Service
@Transactional(readOnly = true)
public class BookingService {

    static final Duration MIN_DURATION = Duration.ofMinutes(15);
    static final Duration MAX_DURATION = Duration.ofDays(7);
    private static final List<BookingStatus> SLOT_HOLDERS =
            List.of(BookingStatus.PENDING, BookingStatus.CONFIRMED);

    private final ResourceRepository resources;
    private final BookingRepository bookings;
    private final PricingService pricing;

    public BookingService(ResourceRepository resources, BookingRepository bookings, PricingService pricing) {
        this.resources = resources;
        this.bookings = bookings;
        this.pricing = pricing;
    }

    @Transactional
    public Responses.BookingResponse create(Requests.CreateBookingRequest request) {
        validateWindow(request.startTime(), request.endTime());

        // Step 1: lock the resource row. This is the serialization point.
        BookableResource resource = resources.findByIdForUpdate(request.resourceId()).orElseThrow(
                () -> new BookingExceptions.NotFoundException("Resource " + request.resourceId() + " not found"));

        if (!resource.isActive()) {
            throw new BookingExceptions.BookingValidationException(
                    "Resource '" + resource.getName() + "' is not accepting bookings");
        }
        if (request.guests() > resource.getCapacity()) {
            throw new BookingExceptions.BookingValidationException(
                    "Resource '" + resource.getName() + "' holds " + resource.getCapacity()
                            + " guests, but " + request.guests() + " were requested");
        }

        // Step 2: overlap check, now safe because no other create for this
        // resource can be between its own check and commit.
        assertSlotFree(resource, request.startTime(), request.endTime(), -1L);

        // Step 3: price and insert; commit releases the lock.
        PricingService.PriceQuote quote = pricing.quote(
                resource.getHourlyRate(), request.startTime(), request.endTime());
        Booking saved = bookings.save(new Booking(resource, request.guestName(), request.guestEmail(),
                request.guests(), request.startTime(), request.endTime(), quote.total(), request.notes()));
        return Responses.BookingResponse.from(saved);
    }

    /** Price for a window plus whether the slot is currently free. Read-only, takes no lock. */
    public Responses.QuoteResponse quote(Requests.QuoteRequest request) {
        validateWindow(request.startTime(), request.endTime());
        BookableResource resource = resources.findById(request.resourceId()).orElseThrow(
                () -> new BookingExceptions.NotFoundException("Resource " + request.resourceId() + " not found"));
        boolean available = resource.isActive() && bookings.findOverlapping(resource.getId(),
                request.startTime(), request.endTime(), SLOT_HOLDERS, -1L).isEmpty();
        PricingService.PriceQuote quote = pricing.quote(
                resource.getHourlyRate(), request.startTime(), request.endTime());
        return Responses.QuoteResponse.of(resource, request.startTime(), request.endTime(), available, quote);
    }

    /**
     * Moves a booking to a new window. Takes the same resource lock as create,
     * checks overlaps excluding the booking itself (so moving within its own
     * old window is fine), and reprices for the new window.
     */
    @Transactional
    public Responses.BookingResponse reschedule(Long bookingId, Requests.RescheduleRequest request) {
        validateWindow(request.startTime(), request.endTime());
        Booking booking = require(bookingId);
        if (!booking.getStatus().holdsSlot()) {
            throw new BookingExceptions.InvalidStateException(
                    "A " + booking.getStatus() + " booking cannot be rescheduled");
        }
        BookableResource resource = resources.findByIdForUpdate(booking.getResource().getId())
                .orElseThrow(() -> new BookingExceptions.NotFoundException(
                        "Resource " + booking.getResource().getId() + " not found"));
        assertSlotFree(resource, request.startTime(), request.endTime(), booking.getId());

        booking.setStartTime(request.startTime());
        booking.setEndTime(request.endTime());
        booking.setTotalPrice(pricing.quote(resource.getHourlyRate(),
                request.startTime(), request.endTime()).total());
        return Responses.BookingResponse.from(booking);
    }

    /** Cancelling frees the slot immediately: CANCELLED bookings never block new ones. */
    @Transactional
    public Responses.BookingResponse cancel(Long bookingId) {
        Booking booking = require(bookingId);
        if (!booking.getStatus().holdsSlot()) {
            throw new BookingExceptions.InvalidStateException(
                    "A " + booking.getStatus() + " booking cannot be cancelled");
        }
        booking.setStatus(BookingStatus.CANCELLED);
        return Responses.BookingResponse.from(booking);
    }

    @Transactional
    public Responses.BookingResponse confirm(Long bookingId) {
        Booking booking = require(bookingId);
        if (booking.getStatus() != BookingStatus.PENDING) {
            throw new BookingExceptions.InvalidStateException(
                    "Only a PENDING booking can be confirmed, this one is " + booking.getStatus());
        }
        booking.setStatus(BookingStatus.CONFIRMED);
        return Responses.BookingResponse.from(booking);
    }

    @Transactional
    public Responses.BookingResponse complete(Long bookingId) {
        Booking booking = require(bookingId);
        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            throw new BookingExceptions.InvalidStateException(
                    "Only a CONFIRMED booking can be completed, this one is " + booking.getStatus());
        }
        booking.setStatus(BookingStatus.COMPLETED);
        return Responses.BookingResponse.from(booking);
    }

    public Responses.BookingResponse get(Long bookingId) {
        return Responses.BookingResponse.from(require(bookingId));
    }

    /** Filtered list; every filter is optional, results sorted by start time. */
    public List<Responses.BookingResponse> list(Long resourceId, BookingStatus status, String guestEmail) {
        List<Booking> found;
        if (resourceId != null) {
            found = bookings.findByResourceIdOrderByStartTimeAsc(resourceId);
        } else if (status != null) {
            found = bookings.findByStatusOrderByStartTimeAsc(status);
        } else if (guestEmail != null && !guestEmail.isBlank()) {
            found = bookings.findByGuestEmailIgnoreCaseOrderByStartTimeAsc(guestEmail);
        } else {
            found = bookings.findAllByOrderByStartTimeAsc();
        }
        return found.stream()
                .filter(b -> status == null || b.getStatus() == status)
                .filter(b -> guestEmail == null || guestEmail.isBlank()
                        || b.getGuestEmail().equalsIgnoreCase(guestEmail))
                .map(Responses.BookingResponse::from)
                .toList();
    }

    private void assertSlotFree(BookableResource resource, LocalDateTime start, LocalDateTime end, Long excludeId) {
        List<Booking> conflicts = bookings.findOverlapping(resource.getId(), start, end, SLOT_HOLDERS, excludeId);
        if (!conflicts.isEmpty()) {
            Booking first = conflicts.get(0);
            throw new BookingExceptions.SlotUnavailableException(
                    "Resource '" + resource.getName() + "' is already booked from "
                            + first.getStartTime() + " to " + first.getEndTime()
                            + " (booking " + first.getId() + ")");
        }
    }

    private Booking require(Long bookingId) {
        return bookings.findById(bookingId).orElseThrow(
                () -> new BookingExceptions.NotFoundException("Booking " + bookingId + " not found"));
    }

    /** Shared window rules: ordered, at least 15 minutes, at most 7 days. */
    static void validateWindow(LocalDateTime start, LocalDateTime end) {
        if (start == null || end == null) {
            throw new BookingExceptions.BookingValidationException("Start and end times are required");
        }
        if (!end.isAfter(start)) {
            throw new BookingExceptions.BookingValidationException("End time must be after start time");
        }
        Duration duration = Duration.between(start, end);
        if (duration.compareTo(MIN_DURATION) < 0) {
            throw new BookingExceptions.BookingValidationException(
                    "Bookings must be at least " + MIN_DURATION.toMinutes() + " minutes long");
        }
        if (duration.compareTo(MAX_DURATION) > 0) {
            throw new BookingExceptions.BookingValidationException(
                    "Bookings can be at most " + MAX_DURATION.toDays() + " days long");
        }
    }
}
