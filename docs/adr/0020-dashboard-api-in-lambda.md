# 0020. The dashboard API in Lambda: settings on first use, URL in SSM

- Status: Accepted
- Date: 2026-12-13

## Context

ADR 0003 and ADR 0012 put the Spring Boot API on Lambda, behind a function URL, through `aws-serverless-java-container`, with SnapStart on published versions. Until now the API only ran on the maintainer's machine (ADR 0016). Packaging it for Lambda raised five facts:

- **Spring starts slowly.** On the Lambda Java 21 runtime, run locally with the runtime interface emulator of the `public.ecr.aws/lambda/java:21` image, Spring takes 20 to 26 seconds to start. Without SnapStart, Lambda allows 10 seconds of initialization. With SnapStart, initialization happens when a version is published and may last up to 15 minutes ([SnapStart](https://docs.aws.amazon.com/lambda/latest/dg/snapstart.html)).
- **A snapshot keeps the memory of the initialization.** A secret read then would be stored in every snapshot. The webhook handler and the worker already read their secrets on their first request.
- **The callback URL of the sign-in contains the function URL**, which only exists once the function does. Passing it to the function as an environment variable would make Terraform depend on itself.
- **CORS headers were missing on Spring Security's own answers.** Spring Security used the CORS settings of Spring MVC, which only applied to the controllers, so a 401 had no `Access-Control-Allow-Origin` header. A dashboard on another origin, such as GitHub Pages, could not read it, and it would have reported an expired session as a network error. The [Spring Security reference](https://docs.spring.io/spring-security/reference/servlet/integrations/cors.html) recommends a `UrlBasedCorsConfigurationSource` bean.
- **Exceptions in Spring Security's filters escaped Spring.** Examples are DynamoDB not answering while a session is checked, or SSM failing on the first token. Tomcat turned them into its error page on the maintainer's machine. In Lambda, the adapter answered a bare 502, without Problem Details or CORS headers.

## Decision

- **Entry point.** `ApiFunction` starts Spring with the `lambda` profile when its class loads, through `SpringBootLambdaContainerHandler.getHttpApiV2ProxyHandler` (version 3.0.5 of `aws-serverless-java-container-springboot4`). The snapshot therefore holds a started application. **SnapStart is required for this function.**
- **Settings on first use.** The sign-in settings are loaded once, when a request first needs them:
  - the OAuth client ID and secret;
  - the session signing key;
  - the callback URL.

  On the maintainer's machine they come from `.env` and are still checked at startup. In Lambda they come from four SSM parameters, read in one call: `/firstpass/github/client-id`, `/firstpass/github/client-secret`, `/firstpass/auth/jwt-signing-key` and the new `/firstpass/api/url`. The last one is a `String` holding the function URL, and the callback URL is derived from it. If a parameter is missing, the request fails with a Problem Details, and the next request reads SSM again, so creating the parameter needs no redeployment.
- **Package.** The `api` module produces a `.zip` with the convention of the other functions (ADR 0011). It leaves out the embedded Tomcat, which only `bootRun` uses. The adapter also brings an auto-configuration, `ServerlessAutoConfiguration`, that replaces the web server with its own, which never listens. The default profile excludes it, so that `bootRun` keeps Tomcat, and the `lambda` profile puts it back.
- **CORS.** CORS is declared as a `UrlBasedCorsConfigurationSource` bean, which Spring Security applies before its own filters. The function URL gets no CORS settings of its own.
- **Errors.** A filter placed right after the CORS filter turns any unexpected failure into a 500 Problem Details. The CORS headers are kept, and the detail of the failure is logged, never sent.
- **Dashboard address.** `firstpass.dashboard-url` holds the dashboard's full address, so the sign-in returns to `https://yassineh04.github.io/firstpass/` in Lambda. CORS allows only its origin.

## Alternatives considered

- **Read the secrets during initialization, in a CRaC `afterRestore` hook.** That runs after each restore, but each restore must finish within 10 seconds. It also adds a dependency (`org.crac`), for no gain over reading on first use.
- **Put the function URL in an environment variable.** Terraform would need the URL to create the function that the URL points to.
- **Take the callback URL from the `Host` header of each request.** GitHub would still check it against the registered URLs, but the header is under the client's control, and the sign-in would trust a value it receives.
- **`SpringDelegatingLambdaContainerHandler`, named as the handler, with a `MAIN_CLASS` variable.** It also starts Spring during initialization. However, it routes requests through Spring Cloud Function's `ServerlessMVC` and finds the application through an environment variable. `ApiFunction` is our own class: it names the application and the event format in code, and the tests call it directly.
- **CORS settings on the function URL.** Lambda would answer the preflight itself, but the headers could be duplicated with Spring's, and the tests could no longer check CORS.

## Consequences

- Positive: no secret is ever stored in a snapshot, and the first apply needs no parameter that does not exist yet.
- Positive: the API answers every error as Problem Details, with CORS headers, both on the maintainer's machine and in Lambda.
- Positive: `ApiFunctionTest` sends function URL events to the real handler, and a local run on the Lambda Java 21 image checked the package itself, without Tomcat. `LocalServerTest` checks that the API still answers over HTTP through Tomcat on the maintainer's machine, and `LambdaWebServerTest` that the `lambda` profile never uses Tomcat.
- Negative: the package weighs about 45 MB of the 50 MB a direct upload allows. `checkLambdaSize` fails the build beyond that limit. A larger API would need its dependencies trimmed, since S3 is ruled out (ADR 0011).
- Negative: the first sign-in after each restore pays for one SSM call, and the first call to `/api/v1/openapi.json` takes several seconds while springdoc builds the description.
- Negative: the maintainer creates one more SSM parameter after the first apply, with the URL Terraform prints, and registers the callback URL in the GitHub App.
