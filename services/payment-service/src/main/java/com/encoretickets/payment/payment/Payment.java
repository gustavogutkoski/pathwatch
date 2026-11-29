package com.encoretickets.payment.payment;

public record Payment(PaymentStatus status, RefundReason refundReason) {

    public static Payment completed() {
        return new Payment(PaymentStatus.COMPLETED, null);
    }

    public static Payment declined() {
        return new Payment(PaymentStatus.DECLINED, null);
    }

    public static Payment refunded(RefundReason reason) {
        return new Payment(PaymentStatus.REFUNDED, reason);
    }

    public static Payment pending() {
        return new Payment(PaymentStatus.CONFIRMATION_PENDING, null);
    }
}