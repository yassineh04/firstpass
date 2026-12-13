# 0019. Only the public pages on GitHub Pages

- Status: Accepted
- Date: 2026-12-13

## Context

The dashboard was meant to be served by GitHub Pages and to call the API on AWS Lambda (ADR 0003, 0010). Since ADR 0016 the API is not deployed: it runs on the maintainer's machine, next to `local-dev`. A dashboard published as it is would offer a sign-in that cannot work, and its pages would call an API that is not there.

Two pages need no API: the home page and *How it works*, which says what is sent to the AI providers, what is kept and what the review cannot do. Each review links to a page like that, and until now it was the repository README.

GitHub Pages serves static files over HTTPS and sets no custom headers. Its documentation asks that sites not be used for sensitive transactions such as passwords or credit card numbers ([GitHub Pages limits](https://docs.github.com/en/pages/getting-started-with-github-pages/github-pages-limits)).

## Decision

GitHub Pages publishes **only the public pages** of the dashboard, at `https://yassineh04.github.io/firstpass/`.

- The same app is built with `VITE_PUBLIC_ONLY=true`. It offers no sign-in, and any page that needs the API leads back to the home page, which says that the dashboard runs locally for now and links to the README.
- `.github/workflows/pages.yml` publishes that build with the official `upload-pages-artifact` and `deploy-pages` actions, on each push to `main` that changes the frontend, or by hand. Only its deploy job may write to Pages.
- Every build carries a Content Security Policy in a `meta` element, since Pages sets no headers. It allows the page's own scripts, styles and images, and calls to the API only; the public build allows no calls. CI runs the end-to-end tests against the production build, so any request the policy blocks fails a test, and it also tests the public build on its own.
- Reviews link to `https://yassineh04.github.io/firstpass/#/how-it-works` by default.
- The build uses relative paths, so it works both at the root of a server and under `/firstpass/`.

## Alternatives considered

- **Publish the whole dashboard.** Visitors would find a sign-in that fails, and an API address for this machine.
- **Publish nothing until the API is deployed.** Reviews would keep linking to the README, which mixes setup instructions with what users need to know about their code.
- **A separate static page for transparency.** It would repeat texts that the dashboard already has in English and French, and the two copies would drift.

## Consequences

- Positive: a public, bilingual and accessible page explains every review, at no cost and with no account other than GitHub.
- Positive: deploying the API later only needs a build without `VITE_PUBLIC_ONLY`, with the API address in `VITE_API_BASE_URL`.
- Negative: a policy in a `meta` element ignores `frame-ancestors`, so the site cannot refuse to be framed. The public pages hold no account and no form, which limits the risk.
- Negative: the maintainer must set the Pages source of the repository to GitHub Actions once.
