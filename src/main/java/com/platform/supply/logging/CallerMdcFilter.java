package com.platform.supply.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import org.slf4j.MDC;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

public class CallerMdcFilter extends OncePerRequestFilter {

    public static final String MDC_KEY = "callerClientId";

    private static final String CLIENT_ID_CLAIM = "client_id";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var clientId = authenticatedClientId();
        clientId.ifPresent(id -> MDC.put(MDC_KEY, id));
        try {
            chain.doFilter(request, response);
        } finally {
            if (clientId.isPresent()) {
                MDC.remove(MDC_KEY);
            }
        }
    }

    private Optional<String> authenticatedClientId() {
        return Optional.ofNullable(SecurityContextHolder.getContext().getAuthentication())
                .filter(JwtAuthenticationToken.class::isInstance)
                .map(JwtAuthenticationToken.class::cast)
                .map(JwtAuthenticationToken::getToken)
                .map(token -> token.getClaimAsString(CLIENT_ID_CLAIM));
    }
}
