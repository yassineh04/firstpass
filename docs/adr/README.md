# Architecture decision records

Each file records one structural decision: its context, the decision, the alternatives that were rejected and the consequences. Records are never rewritten after they are accepted; a new record supersedes an old one.

To add a record, copy [template.md](template.md), give it the next number and open a pull request.

| ADR | Decision | Status |
| --- | --- | --- |
| [0001](0001-lambda-function-urls.md) | Lambda function URLs instead of API Gateway | Accepted |
| [0002](0002-sqs-between-webhook-and-worker.md) | SQS queue between the webhook handler and the review worker | Accepted |
| [0003](0003-plain-kotlin-lambdas-spring-boot-api.md) | Plain Kotlin for event Lambdas, Spring Boot for the dashboard API | Accepted |
| [0004](0004-dynamodb-single-table-provisioned.md) | DynamoDB single-table design in provisioned mode | Accepted |
| [0005](0005-github-app-user-authorization.md) | Dashboard sign-in through GitHub App user authorization | Accepted |
| [0006](0006-session-jwt-in-memory.md) | Session JWT kept in memory, with silent re-login | Accepted |
| [0007](0007-comment-only-reviews.md) | COMMENT-only reviews | Accepted |
| [0008](0008-config-from-base-branch.md) | Read the configuration from the base branch | Accepted |
| [0009](0009-openai-compatible-llm-client.md) | One OpenAI-compatible chat client for several LLM providers | Accepted |
| [0010](0010-hash-routing-github-pages.md) | Hash routing for the dashboard on GitHub Pages | Accepted |
| [0011](0011-terraform-with-hcp-state.md) | Terraform with state in HCP Terraform, not AWS CDK | Accepted; state part superseded by ADR 0016 |
| [0012](0012-spring-boot-4.md) | Spring Boot 4 for the dashboard API | Accepted |
| [0013](0013-ssm-parameters-outside-terraform.md) | SSM parameters created by hand, outside Terraform | Accepted |
| [0014](0014-low-level-dynamodb-client.md) | Low-level DynamoDB client with explicit mappers | Accepted |
| [0015](0015-json-logs-without-powertools.md) | JSON logs with a small logger, without Powertools | Accepted |
| [0016](0016-deployment-ready-without-a-cloud-account.md) | Ready to deploy, without a cloud account | Accepted |
| [0017](0017-dashboard-settings-with-file-rules.md) | Dashboard settings use the file's rules, and the file comes from the last review | Accepted |
| [0018](0018-generated-api-types-hand-written-client.md) | Dashboard API types are generated from a committed contract; the client is hand-written | Accepted |
| [0019](0019-public-pages-only-on-github-pages.md) | Only the public pages on GitHub Pages | Accepted |
| [0020](0020-dashboard-api-in-lambda.md) | The dashboard API in Lambda: settings on first use, URL in SSM | Accepted |
| [0021](0021-incremental-review-of-pull-request-hunks.md) | Incremental review sends the pull request's hunks that changed since the last review | Accepted |
| [0022](0022-pull-request-commands.md) | Pull request commands, for those who can push, answered with a comment | Accepted |
| [0023](0023-hand-written-charts-with-tables.md) | Dashboard charts are HTML bars, each with a summary and a table | Accepted |
| [0024](0024-feedback-read-when-a-pull-request-closes.md) | Feedback on inline comments, read when a pull request closes | Accepted |
