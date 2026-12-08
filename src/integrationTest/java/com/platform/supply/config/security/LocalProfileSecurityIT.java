package com.platform.supply.config.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.supply.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles("local")
@DirtiesContext
class LocalProfileSecurityIT extends IntegrationTest {

    @Test
    void request_shouldBePermitted_whenTokenMissingInLocalProfile() {
        var result = mvc.get()
                .uri("/categories")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
    }
}
