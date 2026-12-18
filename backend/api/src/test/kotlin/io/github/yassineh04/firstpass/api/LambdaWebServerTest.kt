package io.github.yassineh04.firstpass.api

import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldNotBeInstanceOf
import org.junit.jupiter.api.Test
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory
import org.springframework.boot.web.server.servlet.ServletWebServerFactory
import org.springframework.test.context.ActiveProfiles

/**
 * In Lambda, requests come through the adapter (ADR 0020), so the API keeps the adapter's web
 * server, which never listens. Tomcat is on the test classpath but left out of the Lambda package.
 */
@ActiveProfiles(LAMBDA_PROFILE)
class LambdaWebServerTest : ApiTest() {
    @Test
    fun `uses the adapter's web server, never Tomcat`() {
        val factory = context.getBean(ServletWebServerFactory::class.java)

        factory.shouldNotBeInstanceOf<TomcatServletWebServerFactory>()
        factory::class.java.name shouldContain ".serverless."
    }
}
