data "aws_caller_identity" "current" {}

data "aws_partition" "current" {}

data "aws_region" "current" {}

locals {
  foundation_path = "/epm-demo/foundation"
  required_foundation_parameters = formatlist("${local.foundation_path}/%s", [
    "vpc/id",
    "subnets/public",
    "sg/supply-task",
    "ecs/cluster-name",
    "ecs/cluster-arn",
    "sns/events-topic-arn",
    "sns/alarms-topic-arn",
    "alb/listener-arn",
    "apigw/api-id",
    "apigw/vpc-link-id",
    "cognito/erp/pool-id",
    "cognito/erp/issuer",
    "rds/endpoint",
    "rds/port",
    "rds/master-secret-arn",
  ])

  foundation = zipmap(
    [for name in data.aws_ssm_parameters_by_path.foundation.names : trimprefix(name, "${local.foundation_path}/")],
    nonsensitive(data.aws_ssm_parameters_by_path.foundation.values),
  )
}

data "aws_ssm_parameters_by_path" "foundation" {
  path      = local.foundation_path
  recursive = true

  lifecycle {
    postcondition {
      condition     = length(setsubtract(local.required_foundation_parameters, self.names)) == 0
      error_message = "Missing foundation SSM parameters: ${join(", ", sort(setsubtract(local.required_foundation_parameters, self.names)))}. Apply epm-demo/infra foundation first."
    }
  }
}

data "aws_ecr_repository" "service" {
  name = "epm-demo/supply"
}
