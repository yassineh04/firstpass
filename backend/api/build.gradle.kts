// Entry point: the dashboard API, on Spring Boot 4 (design 9). It runs on this machine with
// ./gradlew :api:bootRun, next to local-dev (ADR 0016).
import org.springframework.boot.gradle.plugin.SpringBootPlugin

plugins {
    id("firstpass.kotlin-jvm")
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
    testImplementation(libs.spring.boot.starter.webmvc.test)
    testImplementation(libs.spring.boot.starter.security.oauth2.resource.server.test)
}

// openapi.json is the API contract the dashboard's types come from; -PupdateOpenApi rewrites it.
tasks.test {
    // A file collection, so the first run with -PupdateOpenApi works before the file exists.
    inputs.files("openapi.json").withPropertyName("openApiContract")
    systemProperty("firstpass.openapi.update", providers.gradleProperty("updateOpenApi").isPresent)
}

// The .env file is read from the repository root, as local-dev does.
tasks.named<JavaExec>("bootRun") {
    workingDir = rootDir.parentFile
}

springBoot {
    // Writes META-INF/build-info.properties, from which /api/v1/health reads the version.
    buildInfo()
}
