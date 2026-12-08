package com.platform.supply.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.ServletException;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class CallerMdcFilterTest {

    private final CallerMdcFilter filter = new CallerMdcFilter();
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @AfterEach
    void clearState() {
        SecurityContextHolder.clearContext();
        MDC.clear();
    }

    @Test
    void doFilter_shouldPutClientIdInMdcWhileChainRuns_whenJwtAuthenticated() throws Exception {
        authenticateWith("erp-client");
        var seen = new AtomicReference<String>();

        filter.doFilter(request, response, new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
                seen.set(MDC.get(CallerMdcFilter.MDC_KEY));
            }
        });

        assertThat(seen).hasValue("erp-client");
    }

    @Test
    void doFilter_shouldClearMdcAfterChain_whenJwtAuthenticated() throws Exception {
        authenticateWith("erp-client");

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(MDC.get(CallerMdcFilter.MDC_KEY)).isNull();
    }

    @Test
    void doFilter_shouldClearMdc_whenChainThrows() {
        authenticateWith("erp-client");
        var failingChain = new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res)
                    throws ServletException {
                throw new ServletException("boom");
            }
        };

        assertThatThrownBy(() -> filter.doFilter(request, response, failingChain))
                .isInstanceOf(ServletException.class);

        assertThat(MDC.get(CallerMdcFilter.MDC_KEY)).isNull();
    }

    @Test
    void doFilter_shouldPutNothingInMdc_whenUnauthenticated() throws Exception {
        var seen = new AtomicReference<String>("untouched");

        filter.doFilter(request, response, new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
                seen.set(MDC.get(CallerMdcFilter.MDC_KEY));
            }
        });

        assertThat(seen.get()).isNull();
    }

    private static void authenticateWith(String clientId) {
        var jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .claim("client_id", clientId)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }
}
