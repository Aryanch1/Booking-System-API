package com.aryanmouli.booking;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Booking System API: transactional reservations for rooms, services and
 * equipment, with double booking prevented at the database level.
 *
 * @author Aryanmouli Cherupalli
 */
@SpringBootApplication
public class BookingSystemApplication {

    public static void main(String[] args) {
        SpringApplication.run(BookingSystemApplication.class, args);
    }
}
