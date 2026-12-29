package io.github.yassineh04.firstpass.core.dashboard

/**
 * Links to github.com. A file is linked at the commit that was reviewed, so that the line stays
 * the one the finding is about, with the `#L` anchor of a single line. See
 * https://docs.github.com/en/repositories/working-with-files/using-files/getting-permanent-links-to-files
 */
object GitHubLinks {
    private const val BASE = "https://github.com"

    fun pullRequest(
        fullName: String,
        number: Int,
    ): String = "$BASE/$fullName/pull/$number"

    fun line(
        fullName: String,
        commit: String,
        path: String,
        line: Int,
    ): String {
        val encoded = path.split('/').joinToString("/", transform = ::encodeSegment)
        return "$BASE/$fullName/blob/$commit/$encoded#L$line"
    }

    /**
     * [url] when it is an https address on github.com, else null. An address FirstPass stored, such
     * as the one GitHub gave for a comment, never reaches the dashboard as another kind of link.
     */
    fun onGitHub(url: String?): String? = url?.takeIf { it.startsWith("$BASE/") }

    /** Percent-encodes every byte but the unreserved characters of RFC 3986: `#`, `?` or a space stay in the name. */
    private fun encodeSegment(segment: String): String =
        segment.toByteArray().joinToString("") { byte ->
            val char = byte.toInt().toChar()
            if (byte >= 0 && (char.isLetterOrDigit() || char in "-._~")) "$char" else "%%%02X".format(byte)
        }
}
