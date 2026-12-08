package dev.haauto.data

import org.json.JSONObject

data class EntityState(
    val entityId: String,
    val state: String,
    val attributes: JSONObject,
    val lastChanged: String?,
) {
    val domain: String get() = entityId.substringBefore('.')
    val friendlyName: String get() = attributes.optString("friendly_name").ifBlank { entityId }
    val unit: String? get() = attributes.optString("unit_of_measurement").ifBlank { null }
    val isOn: Boolean get() = state in ON_STATES
    val isAvailable: Boolean get() = state != "unavailable" && state != "unknown"

    fun attrDouble(name: String): Double? =
        if (attributes.has(name) && !attributes.isNull(name)) attributes.optDouble(name).takeUnless { it.isNaN() } else null

    fun attrString(name: String): String? =
        if (attributes.has(name) && !attributes.isNull(name)) attributes.optString(name).ifBlank { null } else null

    companion object {
        private val ON_STATES = setOf("on", "open", "opening", "unlocked", "playing", "home", "heat", "cool", "heat_cool", "auto", "dry", "fan_only")

        fun fromJson(o: JSONObject): EntityState = EntityState(
            entityId = o.getString("entity_id"),
            state = o.optString("state"),
            attributes = o.optJSONObject("attributes") ?: JSONObject(),
            lastChanged = o.optString("last_changed").ifBlank { null },
        )
    }
}
