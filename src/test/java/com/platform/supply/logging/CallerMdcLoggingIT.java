package com.platform.supply.logging;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.supply.support.IntegrationTest;
import com.platform.supply.support.TestTokenIssuer;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(OutputCaptureExtension.class)
class CallerMdcLoggingIT extends IntegrationTest {

    @Test
    void request_shouldLogCallerClientIdOnEveryLine_whenAuthenticated(CapturedOutput output) {
        var result = post(Map.of("externalId", "SKU-MDC", "categoryId", categoryId, "name", "Sunflower oil 1 L", "baseUnitName", "bottle"), "/products");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(output.getAll().lines().filter(line -> line.contains("PRODUCT_CREATED")))
                .isNotEmpty()
                .allSatisfy(line -> assertThat(line)
                        .contains("\"callerClientId\":\"" + TestTokenIssuer.ALLOWED_CLIENT_ID + "\""));
    }
}
