package com.platform.supply.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.supply.fixture.RecordingObservationHandler;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationPredicate;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JdbcObservationConfigTest {

    private final ObservationPredicate predicate = new JdbcObservationConfig().jdbcObservationsOnlyInsideTracedWork();
    private final ObservationRegistry registry = ObservationRegistry.create();

    JdbcObservationConfigTest() {
        RecordingObservationHandler.registeredOn(registry);
    }

    @ParameterizedTest
    @ValueSource(strings = {"jdbc.connection", "jdbc.query", "jdbc.result-set", "jdbc.generated-keys"})
    void predicate_shouldDropJdbcObservation_whenNoParentObservation(String name) {
        var context = new Observation.Context();

        assertThat(predicate.test(name, context)).isFalse();
    }

    @Test
    void predicate_shouldDropJdbcObservation_whenParentIsNoop() {
        var context = childOf(Observation.NOOP);

        assertThat(predicate.test("jdbc.query", context)).isFalse();
    }

    @Test
    void predicate_shouldDropJdbcObservation_whenParentWasDisabledByAnotherPredicate() {
        var disabledRegistry = ObservationRegistry.create();
        RecordingObservationHandler.registeredOn(disabledRegistry);
        disabledRegistry.observationConfig().observationPredicate((name, context) -> false);
        var context = childOf(Observation.start("tasks.scheduled.execution", disabledRegistry));

        assertThat(predicate.test("jdbc.query", context)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"jdbc.connection", "jdbc.query"})
    void predicate_shouldKeepJdbcObservation_whenParentIsRecorded(String name) {
        var context = childOf(Observation.start("http.server.requests", registry));

        assertThat(predicate.test(name, context)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"http.server.requests", "supply.bulkhead.wait", "sqs.listener", "jdbcish"})
    void predicate_shouldKeepNonJdbcObservation_whenNoParentObservation(String name) {
        var context = new Observation.Context();

        assertThat(predicate.test(name, context)).isTrue();
    }

    private static Observation.Context childOf(Observation parent) {
        var context = new Observation.Context();
        context.setParentObservation(parent);
        return context;
    }
}
