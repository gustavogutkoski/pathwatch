package com.encoretickets.payment.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import com.encoretickets.payment.booking.BookingClient;
import com.encoretickets.payment.booking.BookingUnavailableException;
import com.encoretickets.payment.booking.ReservationExpiredException;
import com.encoretickets.payment.booking.ReservationNotFoundException;
import com.encoretickets.payment.gateway.ChargeResult;
import com.encoretickets.payment.gateway.PaymentGateway;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;

class PaymentServiceTest {

    private static final BigDecimal AMOUNT = new BigDecimal("280.00");

    private final PaymentGateway gateway = mock(PaymentGateway.class);
    private final BookingClient booking = mock(BookingClient.class);
    private final PaymentService service = new PaymentService(gateway, booking);

    @Test
    void anApprovedPaymentConfirmsTheReservation() {
        when(gateway.charge("tok_approved", AMOUNT)).thenReturn(ChargeResult.approved("ch_1"));

        Payment payment = service.pay(new PaymentRequest("res-1", AMOUNT, "tok_approved"));

        assertThat(payment.status()).isEqualTo(PaymentStatus.COMPLETED);
        verify(booking).confirm("res-1");
    }

    @Test
    void aDeclinedCardDoesNotConfirmTheReservation() {
        when(gateway.charge("tok_declined", AMOUNT)).thenReturn(ChargeResult.declined());

        Payment payment = service.pay(new PaymentRequest("res-1", AMOUNT, "tok_declined"));

        assertThat(payment.status()).isEqualTo(PaymentStatus.DECLINED);
        verify(booking, never()).confirm(any());
    }

    @Test
    void refundsTheChargeWhenTheReservationHasExpired() {
        when(gateway.charge("tok_approved", AMOUNT)).thenReturn(ChargeResult.approved("ch_1"));
        doThrow(new ReservationExpiredException("res-1")).when(booking).confirm("res-1");

        Payment payment = service.pay(new PaymentRequest("res-1", AMOUNT, "tok_approved"));

        assertThat(payment.status()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(payment.refundReason()).isEqualTo(RefundReason.RESERVATION_EXPIRED);
        verify(gateway).refund("ch_1");
    }

    @Test
    void refundsTheChargeWhenTheReservationDoesNotExist() {
        when(gateway.charge("tok_approved", AMOUNT)).thenReturn(ChargeResult.approved("ch_1"));
        doThrow(new ReservationNotFoundException("res-1")).when(booking).confirm("res-1");

        Payment payment = service.pay(new PaymentRequest("res-1", AMOUNT, "tok_approved"));

        assertThat(payment.status()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(payment.refundReason()).isEqualTo(RefundReason.RESERVATION_NOT_FOUND);
        verify(gateway).refund("ch_1");
    }

    @Test
    void refundsTheChargeWhenTheBookingServiceIsUnavailable() {
        when(gateway.charge("tok_approved", AMOUNT)).thenReturn(ChargeResult.approved("ch_1"));
        doThrow(new BookingUnavailableException(new RuntimeException("connection refused")))
                .when(booking).confirm("res-1");

        Payment payment = service.pay(new PaymentRequest("res-1", AMOUNT, "tok_approved"));

        assertThat(payment.status()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(payment.refundReason()).isEqualTo(RefundReason.BOOKING_UNAVAILABLE);
        verify(gateway).refund("ch_1");
    }
}