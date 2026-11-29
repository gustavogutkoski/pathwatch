package com.encoretickets.payment.booking;

public class ReservationExpiredException extends RuntimeException {

    public ReservationExpiredException(String reservationId) {
        super("Reservation '" + reservationId + "' has expired");
    }
}