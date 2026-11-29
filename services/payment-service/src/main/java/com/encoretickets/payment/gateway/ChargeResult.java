package com.encoretickets.payment.gateway;

public record ChargeResult(String chargeId) {

    public static ChargeResult approved(String chargeId) {
        return new ChargeResult(chargeId);
    }
}