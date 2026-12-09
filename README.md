# supply

Supply service: products, prices, clients and orders for the supplier's system.

## API reference

Swagger UI for the current `develop` API: https://epm-demo.github.io/supply

## Delivery

- Pull requests into `develop`: lint, unit and integration tests, coverage gate, package.
- Merges into `develop`: the same checks, then the container image, the API reference on GitHub Pages and the deployment to the single cloud environment (enabled once the AWS environment is provisioned).
- `main` is reserved for production: the same pipeline runs on every push, and the release is a manual "Run workflow" of Production. It needs a `production` environment with the `AWS_DEPLOY_ROLE_ARN`, `AWS_REGION`, `ECR_REPOSITORY`, `ECS_CLUSTER` and `ECS_SERVICE` variables. In this demo nothing is merged into `main` yet; the path is ready.
