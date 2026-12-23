package com.aryanmouli.booking.controller;

import com.aryanmouli.booking.repository.BookingRepository;
import com.aryanmouli.booking.repository.ResourceRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** End-to-end HTTP tests: status codes, JSON shape, validation and error bodies. */
@SpringBootTest
@AutoConfigureMockMvc
class BookingControllerTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    BookingRepository bookingRepo;
    @Autowired
    ResourceRepository resourceRepo;

    private long roomId;

    @BeforeEach
    void setUp() throws Exception {
        bookingRepo.deleteAll();
        resourceRepo.deleteAll();
        MvcResult result = mvc.perform(post("/api/resources")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Aurora Meeting Room","type":"ROOM",
                                 "description":"Glass room","capacity":8,"hourlyRate":40.00}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Aurora Meeting Room"))
                .andExpect(jsonPath("$.active").value(true))
                .andReturn();
        roomId = json.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private String bookingBody(String start, String end) {
        return """
                {"resourceId":%d,"guestName":"Priya Nair","guestEmail":"priya@example.com",
                 "guests":4,"startTime":"%s","endTime":"%s"}
                """.formatted(roomId, start, end);
    }

    private long createBooking(String start, String end) throws Exception {
        MvcResult result = mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(start, end)))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    @Test
    void createBookingReturns201WithPriceAndPendingStatus() throws Exception {
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody("2027-01-04T10:00:00", "2027-01-04T12:00:00")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.totalPrice").value(86.40))
                .andExpect(jsonPath("$.resourceName").value("Aurora Meeting Room"));
    }

    @Test
    void overlappingBookingReturns409WithErrorBody() throws Exception {
        createBooking("2027-01-04T10:00:00", "2027-01-04T12:00:00");
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody("2027-01-04T11:00:00", "2027-01-04T13:00:00")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("already booked")));
    }

    @Test
    void adjacentBookingOverHttpIsAllowed() throws Exception {
        createBooking("2027-01-04T10:00:00", "2027-01-04T11:00:00");
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody("2027-01-04T11:00:00", "2027-01-04T12:00:00")))
                .andExpect(status().isCreated());
    }

    @Test
    void validationErrorsReturn400WithFieldErrors() throws Exception {
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"resourceId":%d,"guestName":"","guestEmail":"not-an-email",
                                 "guests":0,"startTime":"2027-01-04T10:00:00","endTime":"2027-01-04T11:00:00"}
                                """.formatted(roomId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.guestName").exists())
                .andExpect(jsonPath("$.fieldErrors.guestEmail").exists())
                .andExpect(jsonPath("$.fieldErrors.guests").exists());
    }

    @Test
    void endBeforeStartReturns400() throws Exception {
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody("2027-01-04T12:00:00", "2027-01-04T10:00:00")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("after start")));
    }

    @Test
    void unknownIdsReturn404() throws Exception {
        mvc.perform(get("/api/bookings/999999")).andExpect(status().isNotFound());
        mvc.perform(get("/api/resources/999999")).andExpect(status().isNotFound());
        mvc.perform(post("/api/bookings/999999/cancel")).andExpect(status().isNotFound());
    }

    @Test
    void quoteEndpointItemisesPrice() throws Exception {
        mvc.perform(post("/api/bookings/quote")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"resourceId":%d,"startTime":"2027-01-02T10:00:00","endTime":"2027-01-02T12:00:00"}
                                """.formatted(roomId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.billableHours").value(2.0))
                .andExpect(jsonPath("$.weekendSurcharge").value(8.00))
                .andExpect(jsonPath("$.total").value(95.04));
    }

    @Test
    void cancelThenRebookOverHttp() throws Exception {
        long bookingId = createBooking("2027-01-04T10:00:00", "2027-01-04T12:00:00");
        mvc.perform(post("/api/bookings/" + bookingId + "/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody("2027-01-04T10:00:00", "2027-01-04T12:00:00")))
                .andExpect(status().isCreated());
    }

    @Test
    void rescheduleConflictReturns409() throws Exception {
        long first = createBooking("2027-01-04T10:00:00", "2027-01-04T11:00:00");
        createBooking("2027-01-04T13:00:00", "2027-01-04T14:00:00");
        mvc.perform(post("/api/bookings/" + first + "/reschedule")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"startTime":"2027-01-04T13:30:00","endTime":"2027-01-04T14:30:00"}
                                """))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/bookings/" + first))
                .andExpect(jsonPath("$.startTime").value("2027-01-04T10:00:00"));
    }

    @Test
    void confirmAndCompleteFlow() throws Exception {
        long bookingId = createBooking("2027-01-04T10:00:00", "2027-01-04T11:00:00");
        mvc.perform(post("/api/bookings/" + bookingId + "/complete"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/bookings/" + bookingId + "/confirm"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        mvc.perform(post("/api/bookings/" + bookingId + "/complete"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    void availabilityEndpointsReflectBookings() throws Exception {
        createBooking("2027-01-04T10:00:00", "2027-01-04T12:00:00");
        mvc.perform(get("/api/resources/" + roomId + "/availability")
                        .param("start", "2027-01-04T11:00:00")
                        .param("end", "2027-01-04T13:00:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.conflicts.length()").value(1));

        MvcResult search = mvc.perform(get("/api/availability")
                        .param("start", "2027-01-04T10:00:00")
                        .param("end", "2027-01-04T12:00:00"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode available = json.readTree(search.getResponse().getContentAsString());
        assertThat(available.size()).isEqualTo(0);
    }

    @Test
    void updateResourceCanDeactivateIt() throws Exception {
        mvc.perform(put("/api/resources/" + roomId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Aurora Meeting Room","type":"ROOM","description":"Glass room",
                                 "capacity":8,"hourlyRate":45.00,"active":false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.hourlyRate").value(45.00));

        mvc.perform(get("/api/resources"))
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/resources").param("includeInactive", "true"))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void listBookingsFiltersByStatus() throws Exception {
        long bookingId = createBooking("2027-01-04T10:00:00", "2027-01-04T11:00:00");
        mvc.perform(post("/api/bookings/" + bookingId + "/confirm")).andExpect(status().isOk());
        mvc.perform(get("/api/bookings").param("status", "CONFIRMED"))
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/bookings").param("status", "CANCELLED"))
                .andExpect(jsonPath("$.length()").value(0));
    }
}
