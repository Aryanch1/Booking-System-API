package com.aryanmouli.booking.service;

import com.aryanmouli.booking.dto.Requests;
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
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The core promise of this API, tested under real contention: many threads race
 * for the same slot on the same resource, exactly one wins. Without the
 * pessimistic lock on the resource row, several threads would pass the overlap
 * check before any of them commits and the slot would be double booked.
 */
@SpringBootTest
class BookingConcurrencyTest {

    @Autowired
    BookingService bookings;
    @Autowired
    BookingRepository bookingRepo;
    @Autowired
    ResourceRepository resourceRepo;

    private Long roomId;

    @BeforeEach
    void setUp() {
        bookingRepo.deleteAll();
        resourceRepo.deleteAll();
        roomId = resourceRepo.save(new BookableResource(
                "Aurora Meeting Room", ResourceType.ROOM, "Glass room", 8, new BigDecimal("40.00"))).getId();
    }

    @Test
    void tenThreadsRaceForOneSlotExactlyOneWins() throws Exception {
        int threads = 10;
        LocalDateTime start = LocalDateTime.of(2027, 1, 4, 10, 0);
        LocalDateTime end = LocalDateTime.of(2027, 1, 4, 12, 0);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Callable<String>> attempts = java.util.stream.IntStream.range(0, threads)
                    .mapToObj(i -> (Callable<String>) () -> {
                        ready.countDown();
                        go.await(10, TimeUnit.SECONDS);
                        try {
                            bookings.create(new Requests.CreateBookingRequest(roomId,
                                    "Guest " + i, "guest" + i + "@example.com", 2, start, end, null));
                            return "CREATED";
                        } catch (BookingExceptions.SlotUnavailableException ex) {
                            return "REJECTED";
                        }
                    })
                    .toList();
            List<Future<String>> futures = attempts.stream().map(pool::submit).toList();
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            List<String> outcomes = new java.util.ArrayList<>();
            for (Future<String> future : futures) {
                outcomes.add(future.get(30, TimeUnit.SECONDS));
            }
            assertThat(outcomes.stream().filter("CREATED"::equals).count()).isEqualTo(1);
            assertThat(outcomes.stream().filter("REJECTED"::equals).count()).isEqualTo(threads - 1);
        } finally {
            pool.shutdownNow();
        }

        assertThat(bookingRepo.findByResourceIdOrderByStartTimeAsc(roomId))
                .hasSize(1)
                .allSatisfy(b -> assertThat(b.getStatus()).isEqualTo(BookingStatus.PENDING));
    }

    @Test
    void concurrentAdjacentSlotsAllSucceed() throws Exception {
        // Different, non-overlapping hours on the same resource: the lock
        // serializes the writes but every booking is legitimate.
        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<? extends Future<?>> futures = java.util.stream.IntStream.range(0, threads)
                    .mapToObj(i -> pool.submit(() -> bookings.create(new Requests.CreateBookingRequest(
                            roomId, "Guest " + i, "guest" + i + "@example.com", 2,
                            LocalDateTime.of(2027, 1, 4, 8 + i, 0),
                            LocalDateTime.of(2027, 1, 4, 9 + i, 0), null))))
                    .toList();
            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(bookingRepo.count()).isEqualTo(threads);
    }
}
