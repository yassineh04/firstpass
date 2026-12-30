# FirstPass

A GitHub App that posts a first-pass AI code review on pull requests in under two minutes. It only comments: it never approves, blocks, merges or pushes. Humans keep the decision.

> **Status: early development (phase 4 done, ready to deploy).** FirstPass reviews real pull requests when run locally with a development GitHub App (see [Run the app locally](#run-the-app-locally)), and a patch file can be reviewed from the command line (see [Review a patch locally](#review-a-patch-locally)). Its dashboard, where users sign in with GitHub to enable repositories, change settings and read past reviews, runs locally next to the API. Its AWS infrastructure is written and tested, but on purpose it is not deployed: no cloud account and no payment method are used ([ADR 0016](docs/adr/0016-deployment-ready-without-a-cloud-account.md)). Anyone with an AWS account can deploy it with [docs/deploy.md](docs/deploy.md). The public pages of the dashboard, including what is sent to the AI and what is kept, are at [yassineh04.github.io/firstpass](https://yassineh04.github.io/firstpass/) ([ADR 0019](docs/adr/0019-public-pages-only-on-github-pages.md)). This README grows with each phase.

## Why

Pull requests often wait for a reviewer, and simple mistakes (unhandled null, unclosed resource, committed secret, missing test) take senior developers' time. FirstPass catches the obvious problems first, so the human review can focus on design.

## How it works

The architecture below is the AWS deployment, written in Terraform and tested in CI. Locally, the `local-dev` module runs the same webhook intake and review worker in one process, with DynamoDB Local and an in-memory queue.

```mermaid
flowchart LR
  GH["GitHub"] -- "signed webhook" --> WH["Webhook handler<br/>Lambda, Kotlin"]
  WH -- "job" --> Q["SQS queue + DLQ"]
  Q --> WK["Review worker<br/>Lambda, Kotlin"]
  WK -- "redacted, annotated diff" --> LLM["LLM<br/>Gemini, Groq fallback"]
  WK -- "COMMENT review" --> GH
  WK --> DB[("DynamoDB")]
  SPA["Vue dashboard<br/>GitHub Pages"] --> API["Dashboard API<br/>Spring Boot, Lambda"]
  API --> DB
```

1. GitHub sends a signed webhook. The handler verifies the signature, drops duplicates, queues a job and answers within two seconds.
2. The worker fetches the diff, filters files, redacts secrets and sends annotated hunks to the LLM in batches. On a later push, it sends only the hunks that changed since the last reviewed commit ([ADR 0021](docs/adr/0021-incremental-review-of-pull-request-hunks.md)).
3. Only schema-valid findings that land on real diff lines are posted, as a single `COMMENT` review.
4. When the pull request closes, the worker reads the 👍, 👎 and resolved threads on its comments, and counts each comment as accepted, rejected or neither ([ADR 0024](docs/adr/0024-feedback-read-when-a-pull-request-closes.md)).

### Commands

Anyone who can push to the repository can write one of these at the start of a comment on a pull request ([ADR 0022](docs/adr/0022-pull-request-commands.md)):

| Command | What it does |
| --- | --- |
| `/firstpass review` | Reviews the whole pull request now, even when it is paused, a draft, or already reviewed. The check run shows that the review started. |
| `/firstpass pause` | Stops reviewing new pushes to the pull request. |
| `/firstpass resume` | Reviews new pushes again. |
| `/firstpass help` | Lists the commands. |

FirstPass answers `pause`, `resume` and `help` with a comment. It ignores edited comments, comments by bots or by people who cannot push, and closed pull requests, without a reply.

## Principles

- **Comment-only.** Reviews are always of type `COMMENT`. Never `APPROVE`, `REQUEST_CHANGES`, push, merge or thread resolution.
- **Untrusted input.** The diff, file names and PR description are treated as data, never as instructions. The model has no tools, and its JSON output is validated against a schema.
- **Privacy.** Secrets are redacted before any LLM call. No diff or prompt is stored. Private repositories are disabled until an admin consents.
- **Low noise.** Confidence threshold, minimum severity, comment cap and deduplication.
- **$0 per month.** AWS always-free allowances only (no S3, no API Gateway), plus free LLM tiers.
- **Accessible and bilingual.** The dashboard targets WCAG 2.1 AA, in English and French.

## Tech stack (planned)

| Layer | Choice |
| --- | --- |
| Backend | Kotlin 2, JVM 21, Gradle Kotlin DSL, hexagonal architecture |
| Event Lambdas | Plain Kotlin (no framework) with Lambda SnapStart |
| Dashboard API | Spring Boot 4 on AWS Lambda |
| Frontend | Vue 3, TypeScript, Vite, Pinia, vue-i18n, Tailwind CSS |
| Data and messaging | DynamoDB (provisioned), SQS |
| Infrastructure as code | Terraform, checked offline in CI (`terraform test` with a mocked provider, TFLint, Checkov) |
| CI/CD | GitHub Actions |
| LLM providers | Gemini (primary), Groq (fallback), Ollama (local) |

## Repository layout (target)

```text
backend/    Gradle multi-module build (core, adapters, Lambdas, API)
frontend/   Vue 3 dashboard
infra/      Terraform configuration and tests
eval/       Evaluation cases for review quality
docs/       Architecture decision records and guides
```

## Architecture decisions

Each structural choice, with the alternatives that were rejected and why, is recorded as an ADR in [docs/adr](docs/adr/README.md).

## Getting started

### Local services and configuration

```bash
cp .env.example .env      # then fill in the values; .env is never committed
docker compose up -d      # DynamoDB Local on http://localhost:8000
docker compose --profile ollama up -d   # optional: Ollama, a local LLM (large download)
```

The development GitHub App and the webhook relay are described in [docs/github-app-setup.md](docs/github-app-setup.md).

### Requirements

Requirements so far: JDK 21, Node.js 22.22.2 or later (or 24.15 or later), and npm 11 to add or update frontend dependencies (npm 10 fails on the current dependency tree). Gradle itself is not needed: the wrapper downloads the right version. For the infrastructure, Terraform 1.16.7, or Docker to run the official images.

### Backend

```bash
cd backend
./gradlew build          # compile, test, ktlint, detekt and coverage checks
./gradlew ktlintFormat   # fix formatting issues
```

On Windows, run the same commands from Git Bash, or use `gradlew.bat` in PowerShell.

The persistence tests start DynamoDB Local in a container with [Testcontainers](https://java.testcontainers.org/), so Docker must be running for `./gradlew build`. They do not need `docker compose`.

### Run the app locally

The `local-dev` module runs the webhook intake and the review worker together, against DynamoDB Local and the development GitHub App:

```bash
docker compose up -d
cd backend
./gradlew :local-dev:run    # listens on http://127.0.0.1:8080/webhook
```

GitHub's webhooks reach it through a smee channel, as described in [docs/github-app-setup.md](docs/github-app-setup.md#7-run-firstpass-locally-and-relay-webhooks-to-it).

The dashboard API is a Spring Boot application, started separately:

```bash
cd backend
./gradlew :api:bootRun      # http://127.0.0.1:8081/api/v1/health
```

Its OpenAPI description is served at `http://127.0.0.1:8081/api/v1/openapi.json`. Errors use Problem Details (RFC 9457) with a stable `code`, and browsers may call it only from the dashboard's origin, `http://localhost:5173`.

The same API is packaged for AWS Lambda, behind a function URL ([ADR 0020](docs/adr/0020-dashboard-api-in-lambda.md)). `./gradlew :api:lambdaZip` builds the package without the embedded Tomcat, about 45 MB of the 50 MB a direct upload allows. `ApiFunction` starts Spring when its class loads, so a SnapStart snapshot holds a started application. In Lambda, the sign-in settings come from SSM Parameter Store when a request first needs them, so no secret is kept in a snapshot. Terraform creates the function with SnapStart and its `live` alias; the `api_url` output gives its address. Once the repository variable `FIRSTPASS_API_URL` holds that address, the `Pages` workflow publishes the whole dashboard instead of its public pages ([docs/deploy.md](docs/deploy.md), step 6).

Users sign in with GitHub through the app's own user authorization ([ADR 0005](docs/adr/0005-github-app-user-authorization.md)), which needs a callback URL, a client secret and a signing key ([docs/github-app-setup.md](docs/github-app-setup.md#8-sign-in-to-the-dashboard-api)). Every route except the health check, the sign-in routes and the OpenAPI description needs the session token in an `Authorization: Bearer` header ([ADR 0006](docs/adr/0006-session-jwt-in-memory.md)). Signing out deletes the session, so the token stops working at once.

Once signed in, a user sees the installations FirstPass has recorded among theirs, the repositories they can reach with their permission on each, and today's reviews against the daily limit. Only an admin of a repository can enable or disable it. A private repository stays disabled until an admin enables it with an explicit `"consent": true`, and FirstPass records who consented and when. Permissions come from GitHub at sign-in and last as long as the session (1 hour).

The settings page of a repository shows every setting, its value and where it comes from: the default, the dashboard or the `.firstpass.yml` file, which always wins. An admin saves dashboard settings with the keys and values of that file, under the same rules. Each setting also says what the dashboard accepts for it, with its limits. A wrong setting refuses the whole save and every error is listed. The file's values come from a copy that the review worker keeps at each review, so the API never holds the app's private key ([ADR 0017](docs/adr/0017-dashboard-settings-with-file-rules.md)).

The review history of a repository lists its reviews newest first, 20 per page, with a link to each pull request. The detail of a review lists its findings, each with a link to its line in the reviewed commit. A finding posted as a comment on a line also has the link to that comment and its feedback: `ACCEPTED`, `REJECTED` or `NONE`, read when the pull request closes. Reviews and findings are kept 180 days.

The metrics of a repository (`GET /api/v1/repos/{id}/metrics?days=30`) give its counters for each of the last 1 to 120 UTC days: reviews and their total duration, findings posted as comments or kept in the summary, and the findings by severity and by category. A review counts once FirstPass published it, or found nothing new on a later push. The worker adds each review to the day it started, as its last step. When a pull request closes, it adds the inline comments people accepted or rejected to the day of their review: more 👍 than 👎 accepts a comment, more 👎 than 👍 rejects it, and a resolved thread accepts it when the votes are tied. Only that verdict is kept, never who reacted. The counters are kept 120 days and deleted with the repository.

With the API running, `npm run dev` in `frontend/` serves the dashboard on `http://localhost:5173`. Its **Sign in with GitHub** button goes through the API to GitHub and back to the dashboard, which trades the one-time code for the session token. The token stays in memory only, so a reload signs in again; GitHub comes straight back while the app stays authorized. The public page *How it works* (`/#/how-it-works`) explains what is sent to the AI, which providers receive it, what FirstPass keeps and what the review cannot do.

Once signed in, *My repositories* (`/#/repos`) shows each installation with today's reviews and a switch for each repository. Turning on a private repository first opens a dialog where its admin accepts how the AI providers treat its code. *Preferences* (`/#/settings`) picks the language and the theme (same as the device, light or dark); both stay in the browser.

The name of a repository opens its page (`/#/repos/<id>`), with three tabs. *Reviews* lists its reviews, newest first, and adds older ones on demand; each opens the detail of a review (`/#/reviews/<id>`): its commit, models and duration, then its findings by file, each with its severity in words and a link to its line on GitHub. A finding posted as a comment on a line also links to that comment and says in words whether people accepted or rejected it. *Settings* shows every setting in use and where it comes from, what the `.firstpass.yml` file said at the last review and, for an admin, a form that saves dashboard settings. The form asks the API what each setting accepts, and when a save is refused, every wrong setting is listed at the top with a link to its field. *Metrics* shows today's reviews against the installation's daily limit, then the last 4 or 12 weeks: totals, reviews per week, and findings by severity and by category. The acceptance rate appears once people have accepted or rejected findings. Each chart says in a sentence what it shows and offers the same data as a table ([ADR 0023](docs/adr/0023-hand-written-charts-with-tables.md)).

### Review a patch locally

The `eval` module runs the same review pipeline as the app on a git diff and prints the result as JSON. Paths are relative to the repository root.

```bash
git diff --output=changes.patch     # at the repository root
cd backend
./gradlew -q :eval:run --args="review changes.patch"                     # fake provider, no network
./gradlew -q :eval:run --args="review changes.patch --provider gemini"   # needs GEMINI_API_KEY in .env
./gradlew -q :eval:run --args="--help"                                   # every option
```

Settings come from environment variables first, then from `.env`. With `--provider gemini`, Groq is used as a fallback when `GROQ_API_KEY` is set. Use `--output review.json` to write the result to a UTF-8 file, which keeps accented characters intact in Windows consoles.

To measure review quality on the 30 cases with known problems in [eval/](eval/README.md), run `./gradlew -q :eval:run --args="eval --provider gemini"`. It reports precision, recall and noise in `eval/results/<date>-<model>.md`, with a JSON summary beside it, and compares them with the previous run on the cases both runs have: the command fails when precision dropped. The *Evaluation* workflow ([.github/workflows/eval.yml](.github/workflows/eval.yml)) runs the same command on GitHub. It is started by hand from the Actions tab, and can post the results as a comment on a pull request.

### Frontend

```bash
cd frontend
npm ci                    # install the exact versions from package-lock.json
npm run dev               # dashboard on http://localhost:5173
npm run lint              # ESLint, including the no-hardcoded-text rule
npm run test:coverage     # unit tests with the 70 % coverage threshold
npx playwright install chromium firefox webkit   # once, before the first end-to-end run
npm run test:e2e          # end-to-end and accessibility (axe) tests in the three engines
```

axe checks every page against WCAG 2.1 AA in light and dark mode, on a phone (320 pixels wide), a tablet and a laptop screen. The phone and tablet checks run in Chromium only, since the layout follows the screen's width, not the engine. Every page must also fit 320 pixels without scrolling sideways, in all three engines.

The dashboard reads its settings from `VITE_` variables when it is built or served: copy [frontend/.env.example](frontend/.env.example) to `frontend/.env.local` to change the API address or to show the install button. These values end up in the page, so they are never secret.

The public site is the same app built with `VITE_PUBLIC_ONLY=true` ([ADR 0019](docs/adr/0019-public-pages-only-on-github-pages.md)): only the home page and *How it works*, without a sign-in. [.github/workflows/pages.yml](.github/workflows/pages.yml) publishes it on GitHub Pages when the frontend changes on `main`, and each review links to its *How it works* page. Every build carries a Content Security Policy in a `meta` element, since GitHub Pages sets no headers, and the end-to-end tests fail on anything it blocks. The dev server has no policy, so CI runs them on the production build. To do the same locally:

```bash
npm run build-only && CI=1 npm run test:e2e                                  # the dashboard
VITE_PUBLIC_ONLY=true npm run build-only && PUBLIC_SITE=1 npm run test:e2e   # the public site
```

The API types come from the API contract, [backend/api/openapi.json](backend/api/openapi.json), which an API test keeps equal to what the API serves ([ADR 0018](docs/adr/0018-generated-api-types-hand-written-client.md)). After a change to the API routes or their JSON:

```bash
cd backend
./gradlew :api:test --tests '*OpenApiContractTest' -PupdateOpenApi   # rewrite the contract
cd ../frontend
npm run api:types         # regenerate src/api/schema.d.ts, then commit both files
```

### Infrastructure

No AWS account is needed at this stage: the Terraform tests use a mocked provider.

```bash
cd infra
terraform init -backend=false
terraform validate
terraform test
bash scripts/check-resource-types.sh   # only always-free AWS resource types are allowed
```

Without a local Terraform install, run the official image instead, for example `docker run --rm -v "$PWD:/infra" -w /infra hashicorp/terraform:1.16.7 test`.

## AI-assisted development

This project is built with an AI coding assistant used as a pair programmer. The maintainer reviews, tests and commits every change.

## License

Not licensed yet. An open-source license will be added before v1.0.0.

## En français

FirstPass est une GitHub App qui publie une première revue de code par IA sur chaque pull request, en moins de deux minutes. Elle se contente de commenter : elle n'approuve, ne bloque, ne fusionne et ne pousse jamais rien, et la décision reste humaine. Le projet tourne à 0 $ par mois sur les offres gratuites d'AWS et des fournisseurs d'IA. Le dashboard est bilingue et vise la conformité WCAG 2.1 AA. Le projet est en phase 3 (déploiement sur AWS) : l'application n'est pas encore installable, mais elle relit déjà de vraies pull requests quand elle tourne en local avec une GitHub App de développement, et un fichier de diff peut être relu en ligne de commande avec le module `eval`. Les pages publiques, dont ce qui est envoyé à l'IA et ce qui est conservé, sont sur [yassineh04.github.io/firstpass](https://yassineh04.github.io/firstpass/).
