package com.aryanmouli.booking.service;

/** Domain exceptions, mapped to HTTP status codes by the API error handler. */
public final class BookingExceptions {

    private BookingExceptions() {
    }

    /** 404: the referenced resource or booking does not exist. */
    public static class NotFoundException extends RuntimeException {
        public NotFoundException(String message) {
            super(message);
        }
    }

    /** 409: the requested slot overlaps a booking that already holds it. */
    public static class SlotUnavailableException extends RuntimeException {
        public SlotUnavailableException(String message) {
            super(message);
        }
    }

    /** 409: the booking's current status does not allow this transition. */
    public static class InvalidStateException extends RuntimeException {
        public InvalidStateException(String message) {
            super(message);
        }
    }

    /** 400: the request is well-formed but breaks a booking rule. */
    public static class BookingValidationException extends RuntimeException {
        public BookingValidationException(String message) {
            super(message);
        }
    }
}
