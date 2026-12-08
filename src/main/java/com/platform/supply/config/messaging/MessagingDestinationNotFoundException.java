package com.platform.supply.config.messaging;

public class MessagingDestinationNotFoundException extends IllegalStateException {

    public MessagingDestinationNotFoundException(String message) {
        super(message);
    }

    public MessagingDestinationNotFoundException(String message, Throwable cause) {
        super(message, cause);
    }
}
