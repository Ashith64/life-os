package app.lifeos.export

import java.io.Writer

/**
 * Pure Kotlin RFC 4180 CSV writer with spreadsheet formula-injection neutralization.
 * Streams rows directly to a [Writer] / [java.io.BufferedWriter] without holding whole
 * tables in memory.
 */
object CsvWriterHelper {

    private const val CRLF = "\r\n"

    /**
     * Neutralizes potential spreadsheet formula-injection values by prefixing `'`.
     * Triggers when the raw string starts with `=`, `+`, `-`, `@`, `\t`, or `\r`,
     * or when the leading-whitespace-trimmed string starts with `=`, `+`, `-`, or `@`.
     */
    fun neutralizeFormula(value: String): String {
        if (value.isEmpty()) return value
        val rawFirst = value[0]
        val trimmedFirst = value.trimStart().firstOrNull()
        val isDangerousRaw = rawFirst == '=' ||
            rawFirst == '+' ||
            rawFirst == '-' ||
            rawFirst == '@' ||
            rawFirst == '\t' ||
            rawFirst == '\r'
        val isDangerousTrimmed = trimmedFirst == '=' ||
            trimmedFirst == '+' ||
            trimmedFirst == '-' ||
            trimmedFirst == '@'

        return if (isDangerousRaw || isDangerousTrimmed) {
            "'$value"
        } else {
            value
        }
    }

    /**
     * Neutralizes formula prefixes and applies RFC 4180 quoting (`"` doubled)
     * whenever the field contains commas, double quotes, CR, or LF.
     */
    fun escapeField(value: String?): String {
        if (value == null) return ""
        val safe = neutralizeFormula(value)
        val needsQuoting = safe.any { ch ->
            ch == ',' || ch == '"' || ch == '\n' || ch == '\r'
        }
        return if (!needsQuoting) {
            safe
        } else {
            buildString(safe.length + 4) {
                append('"')
                for (ch in safe) {
                    if (ch == '"') {
                        append("\"\"")
                    } else {
                        append(ch)
                    }
                }
                append('"')
            }
        }
    }

    /**
     * Writes one RFC 4180 CSV row terminated with CRLF directly to [writer].
     */
    fun writeRow(writer: Writer, fields: List<String?>) {
        for (index in fields.indices) {
            if (index > 0) {
                writer.write(','.code)
            }
            writer.write(escapeField(fields[index]))
        }
        writer.write(CRLF)
    }
}
