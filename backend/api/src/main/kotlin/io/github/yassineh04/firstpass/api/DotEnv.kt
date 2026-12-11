package io.github.yassineh04.firstpass.api

import java.nio.file.Files
import java.nio.file.Path

/**
 * The `.env` file read by `./gradlew :api:bootRun`, with the same rules as local-dev: `KEY=value`
 * lines, where comments, blank lines and malformed lines are ignored and quotes around a value are
 * removed. The values are never printed.
 */
internal object DotEnv {
    private val KEY = Regex("[A-Za-z_][A-Za-z0-9_]*")
    private const val BOM = '\uFEFF'

    fun read(file: Path): Map<String, String> =
        if (Files.isRegularFile(file)) parse(Files.readAllLines(file)) else emptyMap()

    fun parse(lines: List<String>): Map<String, String> =
        lines
            .map { it.trimStart(BOM).trim().removePrefix("export ") }
            .filter { !it.startsWith('#') && KEY.matches(it.substringBefore('=', missingDelimiterValue = "").trim()) }
            .associate { it.substringBefore('=').trim() to unquote(it.substringAfter('=').trim()) }

    private fun unquote(value: String): String =
        if (value.length >= 2 && value.first() in "\"'" && value.last() == value.first()) {
            value.substring(1, value.length - 1)
        } else {
            value
        }
}
