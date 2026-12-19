locals {
  cpu_target_percent     = 40
  cpu_fast_scale_out     = 60
  fast_scale_out_seconds = 120
}

resource "aws_appautoscaling_target" "service" {
  service_namespace  = "ecs"
  scalable_dimension = "ecs:service:DesiredCount"
  resource_id        = "service/${local.foundation["ecs/cluster-name"]}/${aws_ecs_service.service.name}"
  min_capacity       = 2
  max_capacity       = 4

  tags = {
    Service = "supply"
  }
}

resource "aws_appautoscaling_policy" "cpu" {
  name               = "${local.service_name}-cpu-${local.cpu_target_percent}"
  policy_type        = "TargetTrackingScaling"
  service_namespace  = aws_appautoscaling_target.service.service_namespace
  scalable_dimension = aws_appautoscaling_target.service.scalable_dimension
  resource_id        = aws_appautoscaling_target.service.resource_id

  target_tracking_scaling_policy_configuration {
    target_value       = local.cpu_target_percent
    scale_out_cooldown = 150
    scale_in_cooldown  = 60

    predefined_metric_specification {
      predefined_metric_type = "ECSServiceAverageCPUUtilization"
    }
  }
}

resource "aws_appautoscaling_policy" "cpu_fast_scale_out" {
  name               = "${local.service_name}-cpu-fast-scale-out"
  policy_type        = "StepScaling"
  service_namespace  = aws_appautoscaling_target.service.service_namespace
  scalable_dimension = aws_appautoscaling_target.service.scalable_dimension
  resource_id        = aws_appautoscaling_target.service.resource_id

  step_scaling_policy_configuration {
    adjustment_type         = "ChangeInCapacity"
    cooldown                = local.fast_scale_out_seconds
    metric_aggregation_type = "Average"

    step_adjustment {
      metric_interval_lower_bound = 0
      scaling_adjustment          = 1
    }
  }
}

resource "aws_cloudwatch_metric_alarm" "cpu_fast_scale_out" {
  alarm_name          = "${local.service_name}-cpu-fast-scale-out"
  alarm_description   = "supply CPU averaged over ${local.cpu_fast_scale_out}% for one minute; add a task."
  namespace           = "AWS/ECS"
  metric_name         = "CPUUtilization"
  dimensions          = { ClusterName = local.foundation["ecs/cluster-name"], ServiceName = aws_ecs_service.service.name }
  statistic           = "Average"
  period              = 60
  evaluation_periods  = 1
  datapoints_to_alarm = 1
  threshold           = local.cpu_fast_scale_out
  comparison_operator = "GreaterThanThreshold"
  treat_missing_data  = "notBreaching"
  alarm_actions       = [aws_appautoscaling_policy.cpu_fast_scale_out.arn]
}
