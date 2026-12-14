package com.platform.supply.event.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.sns.model.SnsException;

class SnsMessageFaultsTest {

    @ParameterizedTest
    @MethodSource("messageFaults")
    void isCausedByMessage_shouldReturnTrue_whenSnsRefusesTheMessageItself(SdkException failure) {
        assertThat(SnsMessageFaults.isCausedByMessage(failure)).isTrue();
    }

    @ParameterizedTest
    @MethodSource("topicOrEnvironmentFaults")
    void isCausedByMessage_shouldReturnFalse_whenFailureIsAboutTopicCredentialsOrConfiguration(SdkException failure) {
        assertThat(SnsMessageFaults.isCausedByMessage(failure)).isFalse();
    }

    @ParameterizedTest
    @MethodSource("errorCodes")
    void errorCode_shouldNameTheFailure_whenFailureGiven(SdkException failure, String expectedCode) {
        assertThat(SnsMessageFaults.errorCode(failure)).isEqualTo(expectedCode);
    }

    private static Stream<Named<SdkException>> messageFaults() {
        return Stream.of(
                Named.of("InvalidParameter message too long",
                        snsRefusal(400, "InvalidParameter", "Invalid parameter: Message too long")),
                Named.of("InvalidParameterValue message attribute",
                        snsRefusal(400, "InvalidParameterValue",
                                "The message attribute 'eventType' has an invalid message attribute type")),
                Named.of("ParameterValueInvalid message body",
                        snsRefusal(400, "ParameterValueInvalid", "Invalid parameter: Message")));
    }

    private static Stream<Named<SdkException>> topicOrEnvironmentFaults() {
        return Stream.of(
                Named.of("InvalidParameter malformed topic without naming TopicArn",
                        snsRefusal(400, "InvalidParameter", "Invalid parameter: arn:aws:sns:bad Reason: malformed")),
                Named.of("InvalidParameter naming TopicArn",
                        snsRefusal(400, "InvalidParameter", "Invalid parameter: TopicArn")),
                Named.of("InvalidParameterValue naming TopicArn",
                        snsRefusal(400, "InvalidParameterValue", "Invalid parameter: TopicArn Reason: malformed")),
                Named.of("NotFound topic", snsRefusal(404, "NotFound", "Topic does not exist")),
                Named.of("AuthorizationError", snsRefusal(403, "AuthorizationError", "Not authorized")),
                Named.of("InvalidClientTokenId", snsRefusal(403, "InvalidClientTokenId", "Bad credentials")),
                Named.of("ExpiredToken", snsRefusal(400, "ExpiredToken", "Token expired")),
                Named.of("KMSAccessDenied", snsRefusal(400, "KMSAccessDenied", "Access to KMS key denied")),
                Named.of("Throttling", snsRefusal(400, "Throttling", "Rate exceeded")),
                Named.of("InternalError", snsRefusal(500, "InternalError", "Internal failure")),
                Named.of("service exception without error details", SnsException.builder()
                        .statusCode(400)
                        .message("No details")
                        .build()),
                Named.of("SdkClientException", SdkClientException.create("Unable to execute HTTP request")));
    }

    private static Stream<Arguments> errorCodes() {
        return Stream.of(
                arguments(snsRefusal(404, "NotFound", "Topic does not exist"),
                        "NotFound"),
                arguments(SnsException.builder().statusCode(500).build(), ""),
                arguments(SdkClientException.create("Unreachable"),
                        "SdkClientException"));
    }

    private static AwsServiceException snsRefusal(int status, String errorCode, String errorMessage) {
        return SnsException.builder()
                .statusCode(status)
                .message(errorMessage)
                .awsErrorDetails(AwsErrorDetails.builder()
                        .errorCode(errorCode)
                        .errorMessage(errorMessage)
                        .serviceName("Sns")
                        .build())
                .build();
    }
}
