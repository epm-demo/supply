package com.platform.supply.tracing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;

import io.micrometer.tracing.CurrentTraceContext;
import io.micrometer.tracing.TraceContext;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CurrentTraceparentTest {

    private static final String TRACEPARENT = "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";

    @Mock
    private Tracer tracer;

    @Mock
    private CurrentTraceContext currentTraceContext;

    @Mock
    private TraceContext traceContext;

    @Mock
    private Propagator propagator;

    private CurrentTraceparent currentTraceparent;

    @BeforeEach
    void setUp() {
        currentTraceparent = new CurrentTraceparent(tracer, propagator);
        when(tracer.currentTraceContext()).thenReturn(currentTraceContext);
    }

    @Test
    void value_shouldReturnTraceparent_whenSpanActive() {
        when(currentTraceContext.context()).thenReturn(traceContext);
        doAnswer(invocation -> {
            Propagator.Setter<Object> setter = invocation.getArgument(2);
            setter.set(invocation.getArgument(1), "traceparent", TRACEPARENT);
            return null;
        }).when(propagator).inject(eq(traceContext), any(), any());

        var value = currentTraceparent.value();

        assertThat(value).contains(TRACEPARENT);
    }

    @Test
    void value_shouldBeEmpty_whenNoSpanActive() {
        when(currentTraceContext.context()).thenReturn(null);

        var value = currentTraceparent.value();

        assertThat(value).isEmpty();
    }

    @Test
    void value_shouldBeEmpty_whenPropagatorWritesNoTraceparent() {
        when(currentTraceContext.context()).thenReturn(traceContext);
        doNothing().when(propagator).inject(eq(traceContext), any(), any());

        var value = currentTraceparent.value();

        assertThat(value).isEmpty();
    }
}
