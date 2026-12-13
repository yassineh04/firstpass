# 0018. Dashboard API types are generated from a committed contract; the client is hand-written

- Status: Accepted
- Date: 2026-12-12

## Context

The dashboard (Vue and TypeScript) calls the dashboard API (Spring Boot). Their types must not drift apart: a renamed field in the API must break the dashboard's build, not a page in production. springdoc already serves an OpenAPI 3.1 description of the API at `/api/v1/openapi.json`. Non-null Kotlin properties are listed as `required`, and nullable ones are typed `["string", "null"]`.

The usual tools for this are [openapi-typescript](https://github.com/openapi-ts/openapi-typescript), which turns the description into TypeScript types, and openapi-fetch, a small client built on those types. On 2026-09-19 their maintainer put the project in maintenance mode ([issue #2874](https://github.com/openapi-ts/openapi-typescript/issues/2874)). There will be no more releases, security fixes included. The maintainer asks users to move to another project, without recommending one. Published versions keep working.

Two more facts weigh in:

- openapi-typescript 7.13.0 declares `typescript ^5.x` as a peer dependency. The dashboard uses TypeScript 6.0, so `npm install` refuses it without an override. With the override, generation and a strict type check of the output both work. This was tested before the decision.
- The best-known alternative, [@hey-api/openapi-ts](https://heyapi.dev/), supports TypeScript 6, but it is still in initial development (0.x). Its last stable release was 0.99.0 in June 2026, and nothing was published after 2026-09-30.

## Decision

1. **The contract is a file in the repository.** `backend/api/openapi.json` is the description served by the API, with keys sorted and without the server URL. An API test compares the two and fails when they differ. `./gradlew :api:test --tests '*OpenApiContractTest' -PupdateOpenApi` rewrites the file. A change to the API is therefore reviewed together with its contract.
2. **Types are generated from that file.** `npm run api:types` runs openapi-typescript 7.13.0. The version is pinned exactly, with an npm `overrides` entry so it uses the dashboard's TypeScript. The output, `frontend/src/api/schema.d.ts`, is committed, and CI checks that regenerating it gives the same file. The generator runs only on developer machines and in CI, on our own file. None of its code reaches the browser.
3. **The client is ours.** `frontend/src/api/client.ts` (about 120 lines, with tests) reads the route, method, path and query parameters, body and answer of each call from the generated types. It adds the session token, turns Problem Details into an `ApiError` with the stable code, and ends the session on a 401. openapi-fetch is not used.

## Alternatives considered

- **openapi-typescript with openapi-fetch.** This was the original plan. openapi-fetch would run in the browser and receive no more security fixes.
- **@hey-api/openapi-ts.** It supports TypeScript 6, but it is 0.x, with breaking changes between minor versions, and it is quiet since September 2026. It stays the fallback for generating types: switching would change only the generation command and the type names, not the client.
- **Types written by hand.** There would be no dependency, but nothing would catch a drift between the API and the dashboard.

## Consequences

- Positive: an API change that the dashboard does not follow fails `npm run type-check`. Contract changes are visible in pull requests. No unmaintained code runs in the browser.
- Negative: the generator is frozen and runs only through an override. A future TypeScript major (7, with its new compiler) may break it; we would then move to the fallback above. The client's type helpers are ours to maintain. Problem Details are not in the description, so their type is written by hand in `frontend/src/api/problem.ts`.
