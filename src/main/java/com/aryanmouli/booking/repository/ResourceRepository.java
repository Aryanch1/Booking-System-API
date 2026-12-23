package com.aryanmouli.booking.repository;

import com.aryanmouli.booking.model.BookableResource;
import com.aryanmouli.booking.model.ResourceType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ResourceRepository extends JpaRepository<BookableResource, Long> {

    /**
     * Loads the resource with a pessimistic write lock ({@code SELECT ... FOR UPDATE}).
     * Every booking create/reschedule takes this lock first, so concurrent attempts
     * for the same resource run one at a time: the second transaction waits, then
     * re-checks overlaps against the first transaction's committed booking and is
     * rejected instead of double booking. Different resources lock different rows,
     * so they never block each other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from BookableResource r where r.id = :id")
    Optional<BookableResource> findByIdForUpdate(@Param("id") Long id);

    List<BookableResource> findByActiveTrueOrderByNameAsc();

    List<BookableResource> findByActiveTrueAndTypeOrderByNameAsc(ResourceType type);
}
