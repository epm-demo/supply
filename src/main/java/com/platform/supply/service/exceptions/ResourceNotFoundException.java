package com.platform.supply.service.exceptions;

import java.util.UUID;

public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String resourceType, UUID id) {
        super("%s %s not found".formatted(resourceType, id));
    }
}
