package com.encoretickets.payment.booking;

public class ReservationNotFoundException extends RuntimeException {

    public ReservationNotFoundException(String reservationId) {
        super("Reservation '" + reservationId + "' was not found");
    }
}