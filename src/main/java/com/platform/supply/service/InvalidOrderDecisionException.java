package com.platform.supply.service;

public class InvalidOrderDecisionException extends RuntimeException {

    public InvalidOrderDecisionException(String message) {
        super(message);
    }
}
