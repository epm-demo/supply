package com.platform.supply.api.bulkhead;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.platform.supply.fixture.RecordingObservationHandler;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class SharedBulkheadWaitObservationTest {

    private static final String WAIT_OBSERVATION = "supply.bulkhead.wait";
    private static final String ACQUIRED_KEY = "supply.bulkhead.acquired";
    private static final Duration NO_WAIT = Duration.ZERO;
    private static final Object HANDLER = new Object();

    private final ObservationRegistry registry = ObservationRegistry.create();
    private final RecordingObservationHandler observations = RecordingObservationHandler.registeredOn(registry);
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/products");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @AfterEach
    void clearInterruptFlag() {
        Thread.interrupted();
    }

    @Test
    void preHandle_shouldStartAndStopOneWaitObservation_whenPermitAcquired() {
        var bulkhead = new SharedBulkhead(1, NO_WAIT, registry);

        bulkhead.preHandle(request, response, HANDLER);

        assertThat(observations.started(WAIT_OBSERVATION)).hasSize(1);
        assertThat(observations.stopped(WAIT_OBSERVATION)).hasSize(1);
    }

    @Test
    void preHandle_shouldNameWaitSpanBulkheadWait_whenPermitAcquired() {
        var bulkhead = new SharedBulkhead(1, NO_WAIT, registry);

        bulkhead.preHandle(request, response, HANDLER);

        assertThat(observations.stopped(WAIT_OBSERVATION))
                .singleElement()
                .extracting(Observation.Context::getContextualName)
                .isEqualTo("bulkhead wait");
    }

    @Test
    void preHandle_shouldMarkWaitAcquired_whenPermitAcquired() {
        var bulkhead = new SharedBulkhead(1, NO_WAIT, registry);

        bulkhead.preHandle(request, response, HANDLER);

        assertThat(acquiredValues()).containsExactly("true");
    }

    @Test
    void preHandle_shouldStopWaitObservation_whenRejected() {
        var bulkhead = saturated(1);

        assertThatThrownBy(() -> bulkhead.preHandle(request, response, HANDLER))
                .isInstanceOf(BulkheadFullException.class);

        assertThat(observations.stopped(WAIT_OBSERVATION)).hasSize(2);
    }

    @Test
    void preHandle_shouldMarkWaitNotAcquired_whenRejected() {
        var bulkhead = saturated(1);

        assertThatThrownBy(() -> bulkhead.preHandle(request, response, HANDLER))
                .isInstanceOf(BulkheadFullException.class);

        assertThat(acquiredValues()).containsExactly("true", "false");
    }

    @Test
    void preHandle_shouldStopWaitObservation_whenInterruptedWhileWaiting() {
        var bulkhead = interruptedWhileSaturated();

        assertThatThrownBy(() -> bulkhead.preHandle(request, response, HANDLER))
                .isInstanceOf(BulkheadFullException.class);

        assertThat(observations.stopped(WAIT_OBSERVATION)).hasSize(2);
    }

    @Test
    void preHandle_shouldMarkWaitNotAcquired_whenInterruptedWhileWaiting() {
        var bulkhead = interruptedWhileSaturated();

        assertThatThrownBy(() -> bulkhead.preHandle(request, response, HANDLER))
                .isInstanceOf(BulkheadFullException.class);

        assertThat(acquiredValues()).containsExactly("true", "false");
    }

    @Test
    void preHandle_shouldRecordOneWaitObservationPerCall_whenSeveralCallsAdmitted() {
        var bulkhead = new SharedBulkhead(3, NO_WAIT, registry);

        for (var call = 0; call < 3; call++) {
            bulkhead.preHandle(request, response, HANDLER);
        }

        assertThat(observations.stopped(WAIT_OBSERVATION)).hasSize(3).doesNotHaveDuplicates();
    }

    @Test
    void preHandle_shouldNestWaitObservationUnderRequestObservation_whenRequestObservationInScope() {
        var bulkhead = new SharedBulkhead(1, NO_WAIT, registry);
        var requestObservation = Observation.start("http.server.requests", registry);

        requestObservation.scoped(() -> bulkhead.preHandle(request, response, HANDLER));
        requestObservation.stop();

        assertThat(observations.stopped(WAIT_OBSERVATION))
                .singleElement()
                .extracting(Observation.Context::getParentObservation)
                .isSameAs(requestObservation);
    }

    @Test
    void afterCompletion_shouldNotRecordWaitObservation_whenPermitReleased() {
        var bulkhead = new SharedBulkhead(1, NO_WAIT, registry);
        bulkhead.preHandle(request, response, HANDLER);

        bulkhead.afterCompletion(request, response, HANDLER, null);

        assertThat(observations.started(WAIT_OBSERVATION)).hasSize(1);
    }

    private SharedBulkhead interruptedWhileSaturated() {
        var bulkhead = new SharedBulkhead(1, Duration.ofSeconds(10), registry);
        bulkhead.preHandle(request, response, HANDLER);
        Thread.currentThread().interrupt();
        return bulkhead;
    }

    private SharedBulkhead saturated(int permits) {
        var bulkhead = new SharedBulkhead(permits, NO_WAIT, registry);
        for (var call = 0; call < permits; call++) {
            bulkhead.preHandle(request, response, HANDLER);
        }
        return bulkhead;
    }

    private List<String> acquiredValues() {
        return observations.stopped(WAIT_OBSERVATION)
                .stream()
                .map(context -> context.getLowCardinalityKeyValue(ACQUIRED_KEY).getValue())
                .toList();
    }
}
