// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.common

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** The text of a field, or an empty string when there is none. */
fun JsonObject.text(name: String): String = get(name)?.takeIf { it.isJsonPrimitive }?.asString ?: ""

fun JsonObject.flag(name: String): Boolean =
    get(name)?.takeIf { it.isJsonPrimitive }?.asBoolean == true

/** The objects of a list; anything else in it is left out. */
fun JsonElement.objects(): List<JsonObject> =
    (this as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()

/** Null when the text is not an object. */
fun parseObject(text: String): JsonObject? =
    runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull()

/** An event for the chat, see [yuphy.engine.api.AgentEvents]. */
fun event(type: String, fill: JsonObject.() -> Unit = {}): JsonObject =
    JsonObject().apply {
        addProperty("type", type)
        fill()
    }
