package com.encoretickets.payment.payment;

import com.encoretickets.payment.booking.BookingClient;
import com.encoretickets.payment.booking.BookingUnavailableException;
import com.encoretickets.payment.booking.ReservationExpiredException;
import com.encoretickets.payment.booking.ReservationNotFoundException;
import com.encoretickets.payment.gateway.ChargeResult;
import com.encoretickets.payment.gateway.PaymentGateway;

public class PaymentService {

    private final PaymentGateway gateway;
    private final BookingClient booking;

    public PaymentService(PaymentGateway gateway, BookingClient booking) {
        this.gateway = gateway;
        this.booking = booking;
    }

    public Payment pay(PaymentRequest request) {
        ChargeResult charge = gateway.charge(request.cardToken(), request.amount());
        if (!charge.approved()) {
            return Payment.declined();
        }

        try {
            booking.confirm(request.reservationId());
        } catch (ReservationExpiredException e) {
            return refund(charge, RefundReason.RESERVATION_EXPIRED);
        } catch (ReservationNotFoundException e) {
            return refund(charge, RefundReason.RESERVATION_NOT_FOUND);
        } catch (BookingUnavailableException e) {
            return refund(charge, RefundReason.BOOKING_UNAVAILABLE);
        }

        return Payment.completed();
    }

    private Payment refund(ChargeResult charge, RefundReason reason) {
        gateway.refund(charge.chargeId());
        return Payment.refunded(reason);
    }
}