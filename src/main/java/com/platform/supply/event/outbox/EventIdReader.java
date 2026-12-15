package com.platform.supply.event.outbox;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
public class EventIdReader {

    private static final String EVENT_ID_FIELD = "eventId";

    private final JsonMapper jsonMapper;

    public Optional<String> read(String serializedEnvelope) {
        try {
            return Optional.ofNullable(serializedEnvelope)
                    .map(jsonMapper::readTree)
                    .map(envelope -> envelope.path(EVENT_ID_FIELD))
                    .filter(eventId -> eventId.isString())
                    .map(eventId -> eventId.asString())
                    .filter(eventId -> !eventId.isBlank());
        } catch (JacksonException e) {
            return Optional.empty();
        }
    }
}
