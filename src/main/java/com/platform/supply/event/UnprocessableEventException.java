package com.platform.supply.event;

class UnprocessableEventException extends RuntimeException {

    UnprocessableEventException(String message) {
        super(message);
    }

    UnprocessableEventException(String message, Throwable cause) {
        super(message, cause);
    }
}
