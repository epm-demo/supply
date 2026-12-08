package com.platform.supply.config.security;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("supply.security")
public record SecurityProperties(@NotBlank String issuerUri) {
}
