package com.aryanmouli.booking.repository;

import com.aryanmouli.booking.model.Booking;
import com.aryanmouli.booking.model.BookingStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    /**
     * Bookings on one resource that overlap the half-open window
     * {@code [start, end)} and still hold their slot. Overlap for half-open
     * ranges is {@code existing.start < :end AND :start < existing.end}, so a
     * booking ending exactly when another starts is not a conflict.
     * {@code excludeId} lets a reschedule ignore the booking being moved
     * (pass {@code -1} when creating).
     */
    @Query("""
            select b from Booking b
            where b.resource.id = :resourceId
              and b.status in :statuses
              and b.id <> :excludeId
              and b.startTime < :end
              and :start < b.endTime
            order by b.startTime asc
            """)
    List<Booking> findOverlapping(@Param("resourceId") Long resourceId,
                                  @Param("start") LocalDateTime start,
                                  @Param("end") LocalDateTime end,
                                  @Param("statuses") Collection<BookingStatus> statuses,
                                  @Param("excludeId") Long excludeId);

    List<Booking> findByResourceIdOrderByStartTimeAsc(Long resourceId);

    List<Booking> findByStatusOrderByStartTimeAsc(BookingStatus status);

    List<Booking> findByGuestEmailIgnoreCaseOrderByStartTimeAsc(String guestEmail);

    List<Booking> findAllByOrderByStartTimeAsc();
}
