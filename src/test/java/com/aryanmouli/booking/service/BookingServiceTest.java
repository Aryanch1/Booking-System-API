package com.aryanmouli.booking.service;

import com.aryanmouli.booking.dto.Requests;
import com.aryanmouli.booking.dto.Responses;
import com.aryanmouli.booking.model.BookableResource;
import com.aryanmouli.booking.model.BookingStatus;
import com.aryanmouli.booking.model.ResourceType;
import com.aryanmouli.booking.repository.BookingRepository;
import com.aryanmouli.booking.repository.ResourceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Integration tests against real JPA/H2. Deliberately not {@code @Transactional}
 * on the test class: each service call must commit for real, exactly as in
 * production, so the overlap and locking behaviour under test is genuine.
 * 2027-01-04 is a Monday.
 */
@SpringBootTest
class BookingServiceTest {

    @Autowired
    BookingService bookings;
    @Autowired
    ResourceService resources;
    @Autowired
    BookingRepository bookingRepo;
    @Autowired
    ResourceRepository resourceRepo;

    private Long roomId;
    private Long otherRoomId;

    private static LocalDateTime at(int hour, int minute) {
        return LocalDateTime.of(2027, 1, 4, hour, minute);
    }

    @BeforeEach
    void setUp() {
        bookingRepo.deleteAll();
        resourceRepo.deleteAll();
        roomId = resourceRepo.save(new BookableResource(
                "Aurora Meeting Room", ResourceType.ROOM, "Glass room", 8, new BigDecimal("40.00"))).getId();
        otherRoomId = resourceRepo.save(new BookableResource(
                "Harbor Boardroom", ResourceType.ROOM, "Big room", 20, new BigDecimal("95.00"))).getId();
    }

    private Requests.CreateBookingRequest request(Long resourceId, LocalDateTime start, LocalDateTime end) {
        return new Requests.CreateBookingRequest(resourceId, "Priya Nair", "priya@example.com",
                4, start, end, null);
    }

    @Test
    void createsPendingBookingWithComputedPrice() {
        Responses.BookingResponse created = bookings.create(request(roomId, at(10, 0), at(12, 0)));
        assertThat(created.id()).isNotNull();
        assertThat(created.status()).isEqualTo(BookingStatus.PENDING);
        assertThat(created.resourceName()).isEqualTo("Aurora Meeting Room");
        // 2h * 40 = 80, plus 8% tax.
        assertThat(created.totalPrice()).isEqualByComparingTo("86.40");
    }

    @Test
    void overlappingBookingIsRejected() {
        bookings.create(request(roomId, at(10, 0), at(12, 0)));
        assertThatThrownBy(() -> bookings.create(request(roomId, at(11, 0), at(13, 0))))
                .isInstanceOf(BookingExceptions.SlotUnavailableException.class)
                .hasMessageContaining("already booked");
    }

    @Test
    void bookingFullyInsideExistingIsRejected() {
        bookings.create(request(roomId, at(10, 0), at(12, 0)));
        assertThatThrownBy(() -> bookings.create(request(roomId, at(10, 30), at(11, 30))))
                .isInstanceOf(BookingExceptions.SlotUnavailableException.class);
    }

    @Test
    void bookingFullyCoveringExistingIsRejected() {
        bookings.create(request(roomId, at(10, 0), at(12, 0)));
        assertThatThrownBy(() -> bookings.create(request(roomId, at(9, 0), at(13, 0))))
                .isInstanceOf(BookingExceptions.SlotUnavailableException.class);
    }

    @Test
    void adjacentBackToBackBookingsAreAllowed() {
        bookings.create(request(roomId, at(10, 0), at(11, 0)));
        Responses.BookingResponse after = bookings.create(request(roomId, at(11, 0), at(12, 0)));
        Responses.BookingResponse before = bookings.create(request(roomId, at(9, 0), at(10, 0)));
        assertThat(after.status()).isEqualTo(BookingStatus.PENDING);
        assertThat(before.status()).isEqualTo(BookingStatus.PENDING);
        assertThat(bookingRepo.count()).isEqualTo(3);
    }

    @Test
    void sameSlotOnDifferentResourceIsAllowed() {
        bookings.create(request(roomId, at(10, 0), at(12, 0)));
        Responses.BookingResponse other = bookings.create(request(otherRoomId, at(10, 0), at(12, 0)));
        assertThat(other.resourceId()).isEqualTo(otherRoomId);
    }

    @Test
    void cancelFreesTheSlotForANewBooking() {
        Responses.BookingResponse first = bookings.create(request(roomId, at(10, 0), at(12, 0)));
        bookings.cancel(first.id());
        Responses.BookingResponse rebooked = bookings.create(request(roomId, at(10, 0), at(12, 0)));
        assertThat(rebooked.status()).isEqualTo(BookingStatus.PENDING);
        assertThat(bookings.get(first.id()).status()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Test
    void rescheduleIntoFreeSlotMovesAndReprices() {
        Responses.BookingResponse created = bookings.create(request(roomId, at(10, 0), at(11, 0)));
        Responses.BookingResponse moved = bookings.reschedule(created.id(),
                new Requests.RescheduleRequest(at(14, 0), at(17, 0)));
        assertThat(moved.startTime()).isEqualTo(at(14, 0));
        // 3h * 40 = 120, plus 8% tax.
        assertThat(moved.totalPrice()).isEqualByComparingTo("129.60");
        // The old slot is free again.
        bookings.create(request(roomId, at(10, 0), at(11, 0)));
    }

    @Test
    void rescheduleIntoConflictIsRejectedAndOriginalStands() {
        Responses.BookingResponse first = bookings.create(request(roomId, at(10, 0), at(11, 0)));
        bookings.create(request(roomId, at(13, 0), at(14, 0)));
        assertThatThrownBy(() -> bookings.reschedule(first.id(),
                new Requests.RescheduleRequest(at(13, 30), at(14, 30))))
                .isInstanceOf(BookingExceptions.SlotUnavailableException.class);
        assertThat(bookings.get(first.id()).startTime()).isEqualTo(at(10, 0));
    }

    @Test
    void rescheduleWithinOwnWindowIsAllowed() {
        Responses.BookingResponse created = bookings.create(request(roomId, at(10, 0), at(12, 0)));
        Responses.BookingResponse shrunk = bookings.reschedule(created.id(),
                new Requests.RescheduleRequest(at(10, 30), at(11, 30)));
        assertThat(shrunk.startTime()).isEqualTo(at(10, 30));
    }

    @Test
    void cancelledBookingCannotBeRescheduledOrCancelledAgain() {
        Responses.BookingResponse created = bookings.create(request(roomId, at(10, 0), at(11, 0)));
        bookings.cancel(created.id());
        assertThatThrownBy(() -> bookings.cancel(created.id()))
                .isInstanceOf(BookingExceptions.InvalidStateException.class);
        assertThatThrownBy(() -> bookings.reschedule(created.id(),
                new Requests.RescheduleRequest(at(12, 0), at(13, 0))))
                .isInstanceOf(BookingExceptions.InvalidStateException.class);
    }

    @Test
    void lifecyclePendingToConfirmedToCompleted() {
        Responses.BookingResponse created = bookings.create(request(roomId, at(10, 0), at(11, 0)));
        assertThatThrownBy(() -> bookings.complete(created.id()))
                .isInstanceOf(BookingExceptions.InvalidStateException.class);
        assertThat(bookings.confirm(created.id()).status()).isEqualTo(BookingStatus.CONFIRMED);
        assertThatThrownBy(() -> bookings.confirm(created.id()))
                .isInstanceOf(BookingExceptions.InvalidStateException.class);
        assertThat(bookings.complete(created.id()).status()).isEqualTo(BookingStatus.COMPLETED);
        assertThatThrownBy(() -> bookings.cancel(created.id()))
                .isInstanceOf(BookingExceptions.InvalidStateException.class);
    }

    @Test
    void confirmedBookingStillHoldsItsSlot() {
        Responses.BookingResponse created = bookings.create(request(roomId, at(10, 0), at(12, 0)));
        bookings.confirm(created.id());
        assertThatThrownBy(() -> bookings.create(request(roomId, at(11, 0), at(12, 0))))
                .isInstanceOf(BookingExceptions.SlotUnavailableException.class);
    }

    @Test
    void unknownResourceAndBookingAreNotFound() {
        assertThatThrownBy(() -> bookings.create(request(999999L, at(10, 0), at(11, 0))))
                .isInstanceOf(BookingExceptions.NotFoundException.class);
        assertThatThrownBy(() -> bookings.get(999999L))
                .isInstanceOf(BookingExceptions.NotFoundException.class);
        assertThatThrownBy(() -> bookings.cancel(999999L))
                .isInstanceOf(BookingExceptions.NotFoundException.class);
    }

    @Test
    void invalidWindowsAreRejected() {
        assertThatThrownBy(() -> bookings.create(request(roomId, at(11, 0), at(10, 0))))
                .isInstanceOf(BookingExceptions.BookingValidationException.class)
                .hasMessageContaining("after start");
        assertThatThrownBy(() -> bookings.create(request(roomId, at(10, 0), at(10, 0))))
                .isInstanceOf(BookingExceptions.BookingValidationException.class);
        assertThatThrownBy(() -> bookings.create(request(roomId, at(10, 0), at(10, 10))))
                .isInstanceOf(BookingExceptions.BookingValidationException.class)
                .hasMessageContaining("at least 15 minutes");
        assertThatThrownBy(() -> bookings.create(request(roomId,
                LocalDateTime.of(2027, 1, 4, 10, 0), LocalDateTime.of(2027, 1, 12, 10, 0))))
                .isInstanceOf(BookingExceptions.BookingValidationException.class)
                .hasMessageContaining("at most 7 days");
    }

    @Test
    void guestsBeyondCapacityAreRejected() {
        Requests.CreateBookingRequest tooMany = new Requests.CreateBookingRequest(
                roomId, "Priya Nair", "priya@example.com", 9, at(10, 0), at(11, 0), null);
        assertThatThrownBy(() -> bookings.create(tooMany))
                .isInstanceOf(BookingExceptions.BookingValidationException.class)
                .hasMessageContaining("holds 8 guests");
    }

    @Test
    void inactiveResourceRejectsBookings() {
        BookableResource resource = resourceRepo.findById(roomId).orElseThrow();
        resource.setActive(false);
        resourceRepo.save(resource);
        assertThatThrownBy(() -> bookings.create(request(roomId, at(10, 0), at(11, 0))))
                .isInstanceOf(BookingExceptions.BookingValidationException.class)
                .hasMessageContaining("not accepting bookings");
    }

    @Test
    void quoteReportsPriceAndAvailabilityWithoutBooking() {
        bookings.create(request(roomId, at(10, 0), at(12, 0)));
        Responses.QuoteResponse busy = bookings.quote(new Requests.QuoteRequest(roomId, at(11, 0), at(13, 0)));
        assertThat(busy.available()).isFalse();
        assertThat(busy.total()).isEqualByComparingTo("86.40");

        Responses.QuoteResponse free = bookings.quote(new Requests.QuoteRequest(roomId, at(12, 0), at(13, 0)));
        assertThat(free.available()).isTrue();
        assertThat(bookingRepo.count()).isEqualTo(1);
    }

    @Test
    void availabilitySearchExcludesBusyAndSmallResources() {
        bookings.create(request(roomId, at(10, 0), at(12, 0)));
        assertThat(resources.searchAvailable(at(10, 0), at(12, 0), null, 1))
                .extracting(Responses.ResourceResponse::id).containsExactly(otherRoomId);
        assertThat(resources.searchAvailable(at(12, 0), at(13, 0), null, 1))
                .extracting(Responses.ResourceResponse::id).contains(roomId, otherRoomId);
        assertThat(resources.searchAvailable(at(12, 0), at(13, 0), ResourceType.ROOM, 10))
                .extracting(Responses.ResourceResponse::id).containsExactly(otherRoomId);
        assertThat(resources.searchAvailable(at(12, 0), at(13, 0), ResourceType.SERVICE, 1)).isEmpty();
    }

    @Test
    void availabilityNamesTheConflictingBooking() {
        Responses.BookingResponse created = bookings.create(request(roomId, at(10, 0), at(12, 0)));
        Responses.AvailabilityResponse busy = resources.availability(roomId, at(11, 0), at(13, 0));
        assertThat(busy.available()).isFalse();
        assertThat(busy.conflicts()).extracting(Responses.BookingResponse::id).containsExactly(created.id());

        Responses.AvailabilityResponse free = resources.availability(roomId, at(12, 0), at(13, 0));
        assertThat(free.available()).isTrue();
        assertThat(free.conflicts()).isEmpty();
    }

    @Test
    void listFiltersByResourceStatusAndEmail() {
        Responses.BookingResponse first = bookings.create(request(roomId, at(10, 0), at(11, 0)));
        bookings.create(new Requests.CreateBookingRequest(otherRoomId, "Marcus Lee",
                "marcus@example.com", 2, at(10, 0), at(11, 0), null));
        bookings.confirm(first.id());

        assertThat(bookings.list(roomId, null, null)).hasSize(1);
        assertThat(bookings.list(null, BookingStatus.CONFIRMED, null)).hasSize(1);
        assertThat(bookings.list(null, null, "MARCUS@example.com")).hasSize(1);
        assertThat(bookings.list(null, null, null)).hasSize(2);
    }
}
