resource "aws_cognito_user_pool_client" "erp" {
  name                          = "epm-demo-supply-erp"
  user_pool_id                  = local.foundation["cognito/erp/pool-id"]
  generate_secret               = false
  explicit_auth_flows           = ["ALLOW_USER_PASSWORD_AUTH", "ALLOW_REFRESH_TOKEN_AUTH"]
  prevent_user_existence_errors = "ENABLED"
  enable_token_revocation       = true
  access_token_validity         = 60
  id_token_validity             = 60
  refresh_token_validity        = 30

  token_validity_units {
    access_token  = "minutes"
    id_token      = "minutes"
    refresh_token = "days"
  }
}

resource "aws_ssm_parameter" "erp_client_id" {
  name           = "/epm-demo/supply/erp-client-id"
  description    = "Cognito app client the supplier's ERP signs in with; the supply gateway authorizer accepts only its tokens."
  type           = "String"
  insecure_value = aws_cognito_user_pool_client.erp.id
}
