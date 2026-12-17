package com.platform.supply.fixture;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public final class RecordingObservationHandler implements ObservationHandler<Observation.Context> {

    private final List<Observation.Context> started = new CopyOnWriteArrayList<>();
    private final List<Observation.Context> stopped = new CopyOnWriteArrayList<>();

    public static RecordingObservationHandler registeredOn(ObservationRegistry registry) {
        var handler = new RecordingObservationHandler();
        registry.observationConfig().observationHandler(handler);
        return handler;
    }

    @Override
    public void onStart(Observation.Context context) {
        started.add(context);
    }

    @Override
    public void onStop(Observation.Context context) {
        stopped.add(context);
    }

    @Override
    public boolean supportsContext(Observation.Context context) {
        return true;
    }

    public List<Observation.Context> started(String name) {
        return named(started, name);
    }

    public List<Observation.Context> stopped(String name) {
        return named(stopped, name);
    }

    private static List<Observation.Context> named(List<Observation.Context> contexts, String name) {
        return contexts.stream().filter(context -> name.equals(context.getName())).toList();
    }
}
