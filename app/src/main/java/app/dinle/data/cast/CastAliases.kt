package app.dinle.data.cast

import app.dinle.core.backup.BackupJson
import app.dinle.core.backup.BackupJsonException
import app.dinle.core.backup.JsonArray
import app.dinle.core.backup.JsonString

/** `book_characters.aliasesJson`: a JSON array of strings, read leniently (a bad value reads as no aliases). */
internal object CastAliases {
    fun encode(aliases: Collection<String>): String = BackupJson.write(JsonArray(aliases.map(::JsonString)))

    fun decode(json: String): List<String> = try {
        (BackupJson.parse(json) as? JsonArray)?.items?.mapNotNull { (it as? JsonString)?.value }.orEmpty()
    } catch (e: BackupJsonException) {
        emptyList()
    }
}
