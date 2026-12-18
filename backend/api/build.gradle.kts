// Entry point: the dashboard API, on Spring Boot 4 (design 9). It runs on this machine with
// ./gradlew :api:bootRun, next to local-dev (ADR 0016), and in Lambda behind a Function URL
// (ADR 0020), packaged by lambdaZip.
import org.springframework.boot.gradle.plugin.SpringBootPlugin

plugins {
    id("firstpass.kotlin-jvm")
    id("firstpass.lambda")
    id("org.springframework.boot")
    // Kotlin classes are final by default; Spring needs to subclass (proxy) its annotated classes.
    id("org.jetbrains.kotlin.plugin.spring")
}

dependencies {
    implementation(project(":core"))
    implementation(project(":github"))
    implementation(project(":persistence"))
    // Spring's versions come from Spring Boot's BOM, through Gradle's own platform support.
    implementation(platform(SpringBootPlugin.BOM_COORDINATES))
    // Spring MVC with embedded Tomcat (Apache-2.0; alternative: Ktor, outside the stack of this project).
    implementation(libs.spring.boot.starter.webmvc)
    // Kotlin classes to and from JSON; Spring registers it when present.
    implementation(libs.jackson.module.kotlin)
    // The OpenAPI description, from which the dashboard's TypeScript types are generated (Apache-2.0;
    // alternative: an OpenAPI file written by hand, which drifts from the code).
    implementation(libs.springdoc.openapi.webmvc.api)
    // Session JWTs (design 9, ADR 0006): Spring Security checks each request, and Nimbus JOSE + JWT
    // signs and verifies the tokens (both Apache-2.0; alternative: a hand-written HMAC filter, easy
    // to get wrong).
    implementation(libs.spring.boot.starter.security.oauth2.resource.server)
    // In Lambda: the secrets come from SSM Parameter Store, read on first use (ADR 0013).
    implementation(project(":aws"))
    implementation(libs.aws.lambda.java.core)
    // Turns each Function URL event into a servlet request for Spring MVC, without a web server
    // (Apache-2.0, maintained by AWS; alternative: a hand-written mapping of the events to the
    // controllers, which would give up Spring Security's filters and MockMvc's tests).
    implementation(libs.aws.serverless.java.container.springboot4)
    testImplementation(libs.spring.boot.starter.webmvc.test)
    testImplementation(libs.spring.boot.starter.security.oauth2.resource.server.test)
}

// openapi.json is the API contract the dashboard's types come from; -PupdateOpenApi rewrites it.
tasks.test {
    // A file collection, so the first run with -PupdateOpenApi works before the file exists.
    inputs.files("openapi.json").withPropertyName("openApiContract")
    systemProperty("firstpass.openapi.update", providers.gradleProperty("updateOpenApi").isPresent)
    // Lambda gives the region in AWS_REGION; ApiFunctionTest starts the Lambda profile, whose
    // DynamoDB client needs one to be built. No AWS call is made.
    systemProperty("aws.region", "ca-central-1")
}

// Lambda receives requests through the adapter: the embedded Tomcat of bootRun is left out of the
// package, which keeps it under the 50 MB of a direct upload.
tasks.named<Zip>("lambdaZip") {
    exclude("tomcat-embed-*.jar")
}

// The .env file is read from the repository root, as local-dev does.
tasks.named<JavaExec>("bootRun") {
    workingDir = rootDir.parentFile
}

springBoot {
    // Writes META-INF/build-info.properties, from which /api/v1/health reads the version.
    buildInfo()
}

// The API's own minimum line coverage: the root project checks 70 % across all modules only.
kover {
    reports {
        verify {
            rule {
                minBound(70)
            }
        }
    }
}
