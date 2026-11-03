package sadhana.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import sadhana.core.library.Library
import java.io.File

fun main(args: Array<String>) {
    val json = buildJsonArray {
        for (a in Library.all) add(buildJsonObject {
            put("id", JsonPrimitive(a.id)); put("english", JsonPrimitive(a.english))
            put("sanskrit", JsonPrimitive(a.sanskrit)); put("style", JsonPrimitive(a.style.name))
        })
    }
    File(args[0]).writeText(Json.encodeToString(kotlinx.serialization.json.JsonArray.serializer(), json))
}
