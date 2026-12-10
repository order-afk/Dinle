package app.dinle.fonts

/** v1.4 spec §4.2: one imported font, stored as `filesDir/fonts/<sha256>.<ext>` and listed in `index.json`. */
data class CustomFont(
    val sha256: String,
    val displayName: String,
    /** `ttf` or `otf`, from the file's magic bytes, never from its name. */
    val ext: String,
    val byteSize: Long,
    /** Wall-clock millis of the import; orders the "My fonts" section. */
    val addedAt: Long,
) {
    val id: String get() = "$CUSTOM_PREFIX$sha256"

    val fileName: String get() = "$sha256.$ext"

    companion object {
        const val CUSTOM_PREFIX: String = "custom:"
        const val MAX_NAME_LENGTH: Int = 64

        /**
         * The provider's name without its extension, trimmed and cut to 64 chars; "Font 1a2b3c4d" when nothing is
         * left, so every row has something to show.
         */
        fun displayNameFrom(providerName: String?, sha256: String): String {
            val raw = providerName.orEmpty().trim()
            val dot = raw.lastIndexOf('.')
            return cleanName(if (dot > 0) raw.substring(0, dot) else raw, sha256)
        }

        /** A stored or restored name: trimmed, at most 64 chars, the fallback when blank. No extension stripping. */
        fun cleanName(name: String?, sha256: String): String =
            name.orEmpty().trim().take(MAX_NAME_LENGTH).trim().ifEmpty { "Font ${sha256.take(8)}" }

        /** The sha256 of a `custom:<sha>` id, or null for any other id. */
        fun shaOf(fontId: String): String? = fontId.removePrefix(CUSTOM_PREFIX).takeIf { fontId.startsWith(CUSTOM_PREFIX) && it.isNotEmpty() }
    }
}

/** Why an import was refused; each maps to its own localized message in the picker. */
enum class FontRejection { TOO_LARGE, NOT_A_FONT, UNREADABLE }

sealed interface FontImportResult {
    data class Added(val font: CustomFont) : FontImportResult

    /** The same bytes are already imported: the existing row, not a second one. */
    data class AlreadyPresent(val font: CustomFont) : FontImportResult

    data class Rejected(val reason: FontRejection) : FontImportResult
}
