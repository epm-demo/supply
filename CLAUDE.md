# supply

The Supply service: CRUD for categories, products, units, price types, prices, clients and orders, called by the supplier's system. Publishes `ProductChanged`, `ClientChanged`, `OrderAccepted`, `OrderRejected`; consumes `OrderPlaced`.

## Layout (`com.platform.supply`)

- `api` - `controllers` implement the generated interfaces as thin pass-throughs to services, `errors` holds `ApiExceptionHandler`. Generated interfaces land in `build/generated/openapi`.
- `dto` - the generated `*Dto` request and response models (build output, shared contract used by `api` and `service`).
- `service` - transactional use cases grouped by concept (`category`, `product`, `client`, `pricetype`, `order`), each with its `*Mapper` that maps entities to DTOs and request DTOs to entities inside the transaction; `exceptions` shared service exceptions, `format` `DecimalStrings`, `payload` the published event payloads, `outbox` the outbox writer and `EventEnvelope`.
- `entities` - JPA entities grouped by concept (`category`, `product`, `client`, `pricetype`, `order`, `outbox`); `repositories` - all Spring Data repositories.
- `event` - `orderplaced` holds the `@SqsListener`, its handler and `UnprocessableEventException`; `outbox` holds the publisher and its scheduler.
- `config` - `security` (resource server and local no-auth config, properties), `messaging` (AWS properties, SNS topic lookup), `OutboxProperties` for the rest.
- `src/main/resources` - `openapi.yaml`, `application.yaml` (the `local` profile is its second document), Liquibase changelog.

## Commands

- Build: `./gradlew build` (`-x test` to skip tests). Tests: `./gradlew test` (Testcontainers needs Docker).
- Run locally: start the platform stack with `docker compose up -d` in `..`, then `./gradlew bootRun --args='--spring.profiles.active=local'`. The `local` profile turns token validation off and logs a WARN saying so; never enable it outside a developer machine.
- Image: `./gradlew jibBuildTar` writes `build/jib-image.tar`.

## Configuration

- `SUPPLY_DB_URL`, `SUPPLY_DB_USERNAME`, `SUPPLY_DB_PASSWORD` - PostgreSQL.
- `SUPPLY_JWT_ISSUER_URI` - Cognito user pool issuer; keys come from `<issuer>/.well-known/jwks.json`, fetched on first request.
- `SUPPLY_ALLOWED_CLIENT_IDS` - comma-separated app client ids accepted in the `client_id` claim.
- `SUPPLY_AWS_ENDPOINT` (empty in AWS), `SUPPLY_AWS_REGION`, `SUPPLY_AWS_ACCESS_KEY_ID`, `SUPPLY_AWS_SECRET_ACCESS_KEY` (empty to use the default credential chain); mapped onto `spring.cloud.aws.*`.
- `SUPPLY_TOPIC_ARN` or `SUPPLY_TOPIC_NAME`, `SUPPLY_QUEUE_NAME`.
- `SUPPLY_OUTBOX_ENABLED`, `SUPPLY_OUTBOX_POLL_INTERVAL`, `SUPPLY_OUTBOX_BATCH_SIZE`; `SUPPLY_CONSUMER_ENABLED`, `SUPPLY_CONSUMER_MAX_MESSAGES`, `SUPPLY_CONSUMER_WAIT_TIME` (SQS long-poll).

## Working rules

- We are on a Spring Cloud AWS milestone (4.3.0-M1); move to 4.3.x GA when it is released.

- Change `src/main/resources/openapi.yaml` first, then implement the regenerated interface in `api`.
- Payload records live in `service.payload`, one per event, each with an `EVENT_TYPE` constant; keep them field for field with `../docs/events.md`.
- `OrderPlaced` messages that fail with an unexpected error or cannot be read stay on the queue (the listener throws, SCA acknowledges only on success); SQS redrive moves them to the `supply-dlq` queue.
- `OrderPlaced` idempotency rests on the unique `source_order_id`; a duplicate is skipped, never an error.
- Schema changes are new Liquibase changesets under `db/changelog/changes`.
- An outbox row SNS rejects permanently gets `failed_at` and `failure_reason` and is never retried; transient SNS failures leave rows unsent.
