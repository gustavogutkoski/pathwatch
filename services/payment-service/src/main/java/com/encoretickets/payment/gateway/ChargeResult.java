package com.encoretickets.payment.gateway;

public record ChargeResult(boolean approved, String chargeId) {

    public static ChargeResult approved(String chargeId) {
        return new ChargeResult(true, chargeId);
    }

    public static ChargeResult declined() {
        return new ChargeResult(false, null);
    }
}