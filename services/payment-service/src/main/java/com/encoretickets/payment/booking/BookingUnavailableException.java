package com.encoretickets.payment.booking;

public class BookingUnavailableException extends RuntimeException {

    public BookingUnavailableException(Throwable cause) {
        super("Booking service is unavailable", cause);
    }
}