package com.platform.supply.config;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationPredicate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class JdbcObservationConfig {

    private static final String JDBC_OBSERVATION_PREFIX = "jdbc.";

    @Bean
    ObservationPredicate jdbcObservationsOnlyInsideTracedWork() {
        return (name, context) -> !name.startsWith(JDBC_OBSERVATION_PREFIX) || hasRecordedParent(context);
    }

    private static boolean hasRecordedParent(Observation.Context context) {
        return context.getParentObservation() instanceof Observation parent && !parent.isNoop();
    }
}
