package com.encoretickets.payment.payment;

import java.math.BigDecimal;

public record PaymentRequest(String reservationId, BigDecimal amount, String cardToken) {}