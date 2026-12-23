package com.aryanmouli.booking.controller;

import com.aryanmouli.booking.dto.Requests;
import com.aryanmouli.booking.dto.Responses;
import com.aryanmouli.booking.model.BookingStatus;
import com.aryanmouli.booking.service.BookingService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/bookings")
public class BookingController {

    private final BookingService bookings;

    public BookingController(BookingService bookings) {
        this.bookings = bookings;
    }

    /** Creates a PENDING booking. 409 if the slot overlaps an existing booking. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Responses.BookingResponse create(@Valid @RequestBody Requests.CreateBookingRequest request) {
        return bookings.create(request);
    }

    /** Itemised price quote for a window, plus whether the slot is free. Books nothing. */
    @PostMapping("/quote")
    public Responses.QuoteResponse quote(@Valid @RequestBody Requests.QuoteRequest request) {
        return bookings.quote(request);
    }

    @GetMapping
    public List<Responses.BookingResponse> list(
            @RequestParam(required = false) Long resourceId,
            @RequestParam(required = false) BookingStatus status,
            @RequestParam(required = false) String guestEmail) {
        return bookings.list(resourceId, status, guestEmail);
    }

    @GetMapping("/{id}")
    public Responses.BookingResponse get(@PathVariable Long id) {
        return bookings.get(id);
    }

    @PostMapping("/{id}/reschedule")
    public Responses.BookingResponse reschedule(@PathVariable Long id,
                                                @Valid @RequestBody Requests.RescheduleRequest request) {
        return bookings.reschedule(id, request);
    }

    @PostMapping("/{id}/cancel")
    public Responses.BookingResponse cancel(@PathVariable Long id) {
        return bookings.cancel(id);
    }

    @PostMapping("/{id}/confirm")
    public Responses.BookingResponse confirm(@PathVariable Long id) {
        return bookings.confirm(id);
    }

    @PostMapping("/{id}/complete")
    public Responses.BookingResponse complete(@PathVariable Long id) {
        return bookings.complete(id);
    }
}
