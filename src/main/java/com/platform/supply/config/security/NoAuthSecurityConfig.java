package com.platform.supply.config.security;

import com.platform.supply.logging.LogEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Slf4j
@Configuration
@Profile("local")
public class NoAuthSecurityConfig {

    @Bean
    public SecurityFilterChain noAuthSecurityFilterChain(HttpSecurity http) {
        log.atWarn()
                .addKeyValue("event", LogEvent.LOCAL_AUTH_DISABLED)
                .log("Access token validation is OFF and every request is permitted");
        return http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> ActuatorAccess.onlyReadinessOpen(requests).anyRequest().permitAll())
                .build();
    }
}
