package com.aryanmouli.booking.controller;

import com.aryanmouli.booking.dto.Requests;
import com.aryanmouli.booking.dto.Responses;
import com.aryanmouli.booking.model.ResourceType;
import com.aryanmouli.booking.service.ResourceService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api")
public class ResourceController {

    private final ResourceService resources;

    public ResourceController(ResourceService resources) {
        this.resources = resources;
    }

    @GetMapping("/resources")
    public List<Responses.ResourceResponse> list(
            @RequestParam(required = false) ResourceType type,
            @RequestParam(defaultValue = "false") boolean includeInactive) {
        return resources.list(type, includeInactive);
    }

    @GetMapping("/resources/{id}")
    public Responses.ResourceResponse get(@PathVariable Long id) {
        return resources.get(id);
    }

    @PostMapping("/resources")
    @ResponseStatus(HttpStatus.CREATED)
    public Responses.ResourceResponse create(@Valid @RequestBody Requests.CreateResourceRequest request) {
        return resources.create(request);
    }

    @PutMapping("/resources/{id}")
    public Responses.ResourceResponse update(@PathVariable Long id,
                                             @Valid @RequestBody Requests.UpdateResourceRequest request) {
        return resources.update(id, request);
    }

    /** Is this one resource free for the window? Names conflicting bookings when not. */
    @GetMapping("/resources/{id}/availability")
    public Responses.AvailabilityResponse availability(
            @PathVariable Long id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime start,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime end) {
        return resources.availability(id, start, end);
    }

    /** Every active resource free for the window, optionally filtered. */
    @GetMapping("/availability")
    public List<Responses.ResourceResponse> searchAvailable(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime start,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime end,
            @RequestParam(required = false) ResourceType type,
            @RequestParam(defaultValue = "1") int minCapacity) {
        return resources.searchAvailable(start, end, type, minCapacity);
    }
}
