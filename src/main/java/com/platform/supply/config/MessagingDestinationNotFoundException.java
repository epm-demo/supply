package com.platform.supply.config;

public class MessagingDestinationNotFoundException extends IllegalStateException {

    MessagingDestinationNotFoundException(String message) {
        super(message);
    }

    MessagingDestinationNotFoundException(String message, Throwable cause) {
        super(message, cause);
    }
}
