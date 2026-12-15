package com.platform.supply.event.outbox;

import com.platform.supply.logging.LogEvent;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.interceptor.Context;
import software.amazon.awssdk.core.interceptor.ExecutionAttributes;
import software.amazon.awssdk.core.interceptor.ExecutionInterceptor;
import software.amazon.awssdk.services.sns.model.MessageAttributeValue;
import software.amazon.awssdk.services.sns.model.PublishRequest;

@Slf4j
@Component
@RequiredArgsConstructor
public class PublishResendLogger implements ExecutionInterceptor {

    private static final String RETRY_INFO_HEADER = "amz-sdk-request";
    private static final Pattern RETRY_INFO = Pattern.compile("attempt=(\\d+);\\s*max=(\\d+)");
    private static final String EVENT_TYPE_ATTRIBUTE = "eventType";

    private final EventIdReader eventIdReader;

    @Override
    public void beforeTransmission(Context.BeforeTransmission context, ExecutionAttributes executionAttributes) {
        try {
            logResendIfRetried(context);
        } catch (RuntimeException exception) {
            log.debug("Could not inspect SNS publish for resend logging", exception);
        }
    }

    private void logResendIfRetried(Context.BeforeTransmission context) {
        if (context.request() instanceof PublishRequest request) {
            context.httpRequest()
                    .firstMatchingHeader(RETRY_INFO_HEADER)
                    .map(RETRY_INFO::matcher)
                    .filter(Matcher::find)
                    .filter(retryInfo -> Integer.parseInt(retryInfo.group(1)) > 1)
                    .ifPresent(retryInfo -> logResend(request, retryInfo));
        }
    }

    private void logResend(PublishRequest request, Matcher retryInfo) {
        var logEvent = log.atWarn()
                .addKeyValue("event", LogEvent.OUTBOX_PUBLISH_RESEND)
                .addKeyValue("attempt", Integer.parseInt(retryInfo.group(1)))
                .addKeyValue("max", Integer.parseInt(retryInfo.group(2)));
        eventType(request).ifPresent(eventType -> logEvent.addKeyValue("eventType", eventType));
        eventIdReader.read(request.message()).ifPresent(eventId -> logEvent.addKeyValue("eventId", eventId));
        logEvent.log("SNS publish is being resent by the SDK");
    }

    private Optional<String> eventType(PublishRequest request) {
        return Optional.ofNullable(request.messageAttributes().get(EVENT_TYPE_ATTRIBUTE))
                .map(MessageAttributeValue::stringValue);
    }
}
