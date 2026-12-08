package com.platform.supply.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.Topic;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.QueueDoesNotExistException;

@Configuration
class MessagingDestinationConfig {

    @Bean
    @ConditionalOnBooleanProperty("supply.outbox.enabled")
    SnsTopic snsTopic(SnsClient snsClient, AwsProperties properties) {
        if (StringUtils.hasText(properties.topicArn())) {
            return new SnsTopic(properties.topicArn());
        }
        return new SnsTopic(findTopicArnByName(snsClient, properties.topicName()));
    }

    @Bean
    @ConditionalOnBooleanProperty("supply.consumer.enabled")
    SqsQueue sqsQueue(SqsClient sqsClient, AwsProperties properties) {
        try {
            var queueUrl = sqsClient.getQueueUrl(request -> request.queueName(properties.queueName())).queueUrl();
            return new SqsQueue(queueUrl);
        } catch (QueueDoesNotExistException e) {
            throw new MessagingDestinationNotFoundException("SQS queue " + properties.queueName() + " not found", e);
        }
    }

    private static String findTopicArnByName(SnsClient snsClient, String topicName) {
        var arnSuffix = ":" + topicName;
        return snsClient.listTopicsPaginator().topics().stream()
                .map(Topic::topicArn)
                .filter(arn -> arn.endsWith(arnSuffix))
                .findFirst()
                .orElseThrow(() -> new MessagingDestinationNotFoundException("SNS topic " + topicName + " not found"));
    }
}
