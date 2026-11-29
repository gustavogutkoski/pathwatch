package com.encoretickets.payment.payment;

import com.encoretickets.payment.booking.BookingClient;
import com.encoretickets.payment.gateway.PaymentGateway;

public class PaymentService {

    private final PaymentGateway gateway;
    private final BookingClient booking;

    public PaymentService(PaymentGateway gateway, BookingClient booking) {
        this.gateway = gateway;
        this.booking = booking;
    }

    public Payment pay(PaymentRequest request) {
        booking.confirm(request.reservationId());
        return new Payment(PaymentStatus.COMPLETED);
    }
}