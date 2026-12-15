package com.platform.supply.event.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class EventIdReaderTest {

    private final EventIdReader reader = new EventIdReader(JsonMapper.builder().build());

    @Test
    void read_shouldReturnEventId_whenEnvelopeHasIt() {
        var result = reader.read("{\"eventId\":\"5b1f0c2e\",\"eventType\":\"ClientChanged\"}");

        assertThat(result).contains("5b1f0c2e");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "not json", "{\"eventId\":", "{}", "{\"eventType\":\"ClientChanged\"}",
            "{\"eventId\":null}", "{\"eventId\":\"\"}", "{\"eventId\":\"  \"}", "{\"eventId\":42}",
            "{\"eventId\":{\"nested\":\"x\"}}", "[]", "\"text\""})
    void read_shouldReturnEmpty_whenEventIdIsNotReadable(String serializedEnvelope) {
        var result = reader.read(serializedEnvelope);

        assertThat(result).isEmpty();
    }
}
