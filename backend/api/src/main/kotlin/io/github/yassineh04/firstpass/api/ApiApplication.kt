package io.github.yassineh04.firstpass.api

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication
import java.nio.file.Path

/** The dashboard API (design 9): Spring Boot finds the controllers and settings of this package. */
@SpringBootApplication
@ConfigurationPropertiesScan
class ApiApplication

// runApplication takes a vararg, so the arguments are spread once, at startup.
@Suppress("SpreadOperator")
fun main(args: Array<String>) {
    runApplication<ApiApplication>(*args) {
        // Default properties come last: the environment variables win over .env, as in local-dev.
        setDefaultProperties(DotEnv.read(Path.of(".env")))
    }
}
