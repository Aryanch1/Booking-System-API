package com.aryanmouli.booking.service;

import com.aryanmouli.booking.dto.Requests;
import com.aryanmouli.booking.dto.Responses;
import com.aryanmouli.booking.model.BookableResource;
import com.aryanmouli.booking.model.BookingStatus;
import com.aryanmouli.booking.model.ResourceType;
import com.aryanmouli.booking.repository.BookingRepository;
import com.aryanmouli.booking.repository.ResourceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/** Resource catalogue plus availability search across resources. */
@Service
@Transactional(readOnly = true)
public class ResourceService {

    private final ResourceRepository resources;
    private final BookingRepository bookings;

    public ResourceService(ResourceRepository resources, BookingRepository bookings) {
        this.resources = resources;
        this.bookings = bookings;
    }

    public List<Responses.ResourceResponse> list(ResourceType type, boolean includeInactive) {
        List<BookableResource> found;
        if (includeInactive) {
            found = resources.findAll();
        } else if (type != null) {
            found = resources.findByActiveTrueAndTypeOrderByNameAsc(type);
        } else {
            found = resources.findByActiveTrueOrderByNameAsc();
        }
        return found.stream()
                .filter(r -> type == null || r.getType() == type)
                .map(Responses.ResourceResponse::from)
                .toList();
    }

    public Responses.ResourceResponse get(Long id) {
        return Responses.ResourceResponse.from(require(id));
    }

    @Transactional
    public Responses.ResourceResponse create(Requests.CreateResourceRequest request) {
        BookableResource saved = resources.save(new BookableResource(
                request.name(), request.type(), request.description(),
                request.capacity(), request.hourlyRate()));
        return Responses.ResourceResponse.from(saved);
    }

    @Transactional
    public Responses.ResourceResponse update(Long id, Requests.UpdateResourceRequest request) {
        BookableResource resource = require(id);
        resource.setName(request.name());
        resource.setType(request.type());
        resource.setDescription(request.description());
        resource.setCapacity(request.capacity());
        resource.setHourlyRate(request.hourlyRate());
        resource.setActive(request.active());
        return Responses.ResourceResponse.from(resource);
    }

    /**
     * Active resources with no slot-holding booking overlapping the window,
     * optionally filtered by type and minimum capacity.
     */
    public List<Responses.ResourceResponse> searchAvailable(LocalDateTime start, LocalDateTime end,
                                                            ResourceType type, int minCapacity) {
        BookingService.validateWindow(start, end);
        return resources.findByActiveTrueOrderByNameAsc().stream()
                .filter(r -> type == null || r.getType() == type)
                .filter(r -> r.getCapacity() >= minCapacity)
                .filter(r -> bookings.findOverlapping(r.getId(), start, end,
                        List.of(BookingStatus.PENDING, BookingStatus.CONFIRMED), -1L).isEmpty())
                .map(Responses.ResourceResponse::from)
                .toList();
    }

    /** Availability of one resource for one window, naming any conflicting bookings. */
    public Responses.AvailabilityResponse availability(Long resourceId, LocalDateTime start, LocalDateTime end) {
        BookingService.validateWindow(start, end);
        BookableResource resource = require(resourceId);
        List<Responses.BookingResponse> conflicts = bookings.findOverlapping(resourceId, start, end,
                        List.of(BookingStatus.PENDING, BookingStatus.CONFIRMED), -1L).stream()
                .map(Responses.BookingResponse::from)
                .toList();
        return new Responses.AvailabilityResponse(resource.getId(), resource.getName(),
                start, end, resource.isActive() && conflicts.isEmpty(), conflicts);
    }

    BookableResource require(Long id) {
        return resources.findById(id).orElseThrow(
                () -> new BookingExceptions.NotFoundException("Resource " + id + " not found"));
    }
}
