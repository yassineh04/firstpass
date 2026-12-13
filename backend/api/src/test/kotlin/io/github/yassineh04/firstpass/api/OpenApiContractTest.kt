package io.github.yassineh04.firstpass.api

import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import tools.jackson.databind.JsonNode
import java.io.File

/**
 * The API contract. The dashboard generates its TypeScript types from openapi.json, so any change to
 * the API shows up in that file and is reviewed with the code.
 */
class OpenApiContractTest : ApiTest() {
    @Test
    fun `the served description matches the contract file`() {
        val response = mvc.perform(get("/api/v1/openapi.json")).andReturn().response
        val served = canonical(response.contentAsString)
        val contract = File(CONTRACT)
        if (System.getProperty(UPDATE).toBoolean()) {
            contract.writeText(served)
        }

        withClue(
            "The API changed: run ./gradlew :api:test --tests '*OpenApiContractTest' -PupdateOpenApi, " +
                "then npm run api:types in frontend, and commit both files.",
        ) {
            contract.readText().replace("\r\n", "\n") shouldBe served
        }
    }

    /**
     * Keys sorted at every level, so the file does not depend on the order Spring finds the routes;
     * the server URL is left out, as it only reflects the test request.
     */
    private fun canonical(description: String): String {
        val tree = json.readTree(description)
        val sorted = sorted(tree) as Map<*, *>
        val text = json.writerWithDefaultPrettyPrinter().writeValueAsString(sorted - "servers")
        return text.replace("\r\n", "\n") + "\n"
    }

    private fun sorted(node: JsonNode): Any =
        when {
            node.isObject -> node.properties().sortedBy { it.key }.associate { it.key to sorted(it.value) }
            node.isArray -> node.values().map(::sorted)
            else -> node
        }

    private companion object {
        const val CONTRACT = "openapi.json"
        const val UPDATE = "firstpass.openapi.update"
    }
}
