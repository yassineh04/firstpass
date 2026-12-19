package io.github.yassineh04.firstpass.core.webhook

/** The `/firstpass` commands that a comment on a pull request can carry (ADR 0022). */
enum class PullRequestCommand {
    /** Reviews the whole pull request again, now. */
    REVIEW,

    /** Stops the reviews of new pushes to the pull request. */
    PAUSE,

    /** Reviews new pushes again. */
    RESUME,

    /** Lists the commands. */
    HELP,
}

/**
 * Reads a `/firstpass` command at the start of a comment: the first word after `/firstpass` on
 * the first line, in any case, whatever follows it. `/firstpass` alone asks for help. Anything
 * else, including a command further down the comment, is not a command.
 */
object CommandParser {
    private const val PREFIX = "/firstpass"
    private val WHITESPACE = Regex("\\s+")

    fun parse(body: String): PullRequestCommand? {
        val words =
            body
                .trimStart()
                .lineSequence()
                .first()
                .trim()
                .split(WHITESPACE)
        val word = words.getOrNull(1)
        return when {
            !words.first().equals(PREFIX, ignoreCase = true) -> null
            word == null -> PullRequestCommand.HELP
            else -> PullRequestCommand.entries.firstOrNull { it.name.equals(word, ignoreCase = true) }
        }
    }
}
