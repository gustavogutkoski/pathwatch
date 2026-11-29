package com.encoretickets.payment.booking;

public interface BookingClient {

    /**
     * Confirms a held reservation in booking-service.
     *
     * @throws ReservationExpiredException  if the reservation has expired
     * @throws ReservationNotFoundException if the reservation does not exist
     * @throws BookingUnavailableException  if booking-service could not be reached,
     *                                      after retrying technical failures
     */
    void confirm(String reservationId);
}