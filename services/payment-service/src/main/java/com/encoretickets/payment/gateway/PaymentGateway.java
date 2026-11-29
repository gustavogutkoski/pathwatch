package com.encoretickets.payment.gateway;

import java.math.BigDecimal;

public interface PaymentGateway {

    ChargeResult charge(String cardToken, BigDecimal amount);
    void refund(String chargeId);
}