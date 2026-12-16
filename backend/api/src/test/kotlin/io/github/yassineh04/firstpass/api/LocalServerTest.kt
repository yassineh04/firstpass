package io.github.yassineh04.firstpass.api

import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.boot.tomcat.TomcatWebServer
import org.springframework.boot.web.server.context.WebServerApplicationContext
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

/**
 * The application as `./gradlew :api:bootRun` starts it on the maintainer's machine: Tomcat,
 * listening on a port. The Lambda adapter brings a web server of its own, which never listens.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LocalServerTest : ApiTest() {
    @LocalServerPort
    private var port: Int = 0

    @Test
    fun `answers over HTTP on its own port, through Tomcat`() {
        val response =
            HttpClient.newHttpClient().use { http ->
                http.send(
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port/api/v1/health")).build(),
                    HttpResponse.BodyHandlers.ofString(),
                )
            }

        response.statusCode() shouldBe 200
        (context as WebServerApplicationContext).webServer.shouldBeInstanceOf<TomcatWebServer>()
    }
}
