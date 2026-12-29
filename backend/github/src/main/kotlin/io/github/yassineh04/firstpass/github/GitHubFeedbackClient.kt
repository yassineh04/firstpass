package io.github.yassineh04.firstpass.github

import io.github.yassineh04.firstpass.core.finding.CommentSignals
import io.github.yassineh04.firstpass.core.github.CommentFeedbackPort
import io.github.yassineh04.firstpass.core.webhook.RepositoryRef
import tools.jackson.databind.JsonNode
import java.net.HttpURLConnection.HTTP_OK

/**
 * The feedback on the inline comments of a pull request, read when it closes (ADR 0024). The thumbs
 * come from the REST list of the pull request's review comments, whose `reactions` field counts each
 * reaction: one call per hundred comments instead of one per comment. Whether a thread is resolved
 * only shows in the GraphQL API, through the pull request's review threads and the id of the first
 * comment of each. Any error fails the call, so that the job is tried again.
 */
class GitHubFeedbackClient(
    private val http: GitHubHttp,
    private val tokens: InstallationTokens,
) : CommentFeedbackPort {
    override fun commentSignals(
        installationId: Long,
        repository: RepositoryRef,
        number: Int,
    ): Map<Long, CommentSignals> {
        val authorization = tokens.authorization(installationId)
        val resolved = resolvedComments(repository, number, authorization)
        return http
            .getAll("/repos/${repository.fullName}/pulls/$number/comments?per_page=$PAGE_SIZE", authorization)
            .associate {
                val id = it.long("id")
                id to CommentSignals(it.int("reactions.+1"), it.int("reactions.-1"), resolved = id in resolved)
            }
    }

    /** The ids of the first comment of each resolved thread, a hundred threads at a time. */
    private fun resolvedComments(
        repository: RepositoryRef,
        number: Int,
        authorization: String,
    ): Set<Long> {
        val owner = repository.fullName.substringBefore('/')
        val name = repository.fullName.substringAfter('/')
        val resolved = mutableSetOf<Long>()
        var after: String? = null
        do {
            val variables = mapOf("owner" to owner, "name" to name, "number" to number, "after" to after)
            val threads = query(mapOf("query" to THREADS, "variables" to variables), authorization)
            threads
                .path("nodes")
                .values()
                .filter { it.flag("isResolved") }
                .mapNotNullTo(resolved) { firstComment(it)?.let(::databaseId) }
            after = threads.textOrNull("pageInfo.endCursor")?.takeIf { threads.flag("pageInfo.hasNextPage") }
        } while (after != null)
        return resolved
    }

    private fun query(
        request: Map<String, Any>,
        authorization: String,
    ): JsonNode {
        val response = http.send("POST", "/graphql", authorization, JSON.writeValueAsString(request))
        if (response.status != HTTP_OK) throw response.failure("Reading the review threads")
        return threadsOf(response)
    }

    /** The review threads of a GraphQL answer, which may come with HTTP 200, errors and no data. */
    private fun threadsOf(response: GitHubResponse): JsonNode {
        val answer = response.json()
        val threads = answer.dig("data.repository.pullRequest.reviewThreads")
        val error = answer.path("errors").values().firstOrNull()
        if (error == null && threads.isObject) return threads
        val reason =
            error?.let { it.textOrNull("message").orEmpty().take(MAX_MESSAGE) } ?: "the answer has no pull request"
        throw GitHubApiException(response.status, "Reading the review threads failed: $reason")
    }

    private fun firstComment(thread: JsonNode): JsonNode? = thread.dig("comments.nodes").values().firstOrNull()

    /** A BigInt, which GitHub's schema encodes as a string; a number is read too. */
    private fun databaseId(comment: JsonNode): Long? =
        comment.textOrNull("fullDatabaseId")?.toLongOrNull() ?: comment.longOrNull("fullDatabaseId")

    private companion object {
        const val PAGE_SIZE = 100
        const val MAX_MESSAGE = 200

        val THREADS =
            """
            query(${'$'}owner: String!, ${'$'}name: String!, ${'$'}number: Int!, ${'$'}after: String) {
              repository(owner: ${'$'}owner, name: ${'$'}name) {
                pullRequest(number: ${'$'}number) {
                  reviewThreads(first: 100, after: ${'$'}after) {
                    pageInfo { hasNextPage endCursor }
                    nodes { isResolved comments(first: 1) { nodes { fullDatabaseId } } }
                  }
                }
              }
            }
            """.trimIndent()
    }
}
