package dev.haauto.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class Dashboard(val urlPath: String?, val title: String)
data class EntityRef(val entityId: String, val name: String?)
data class Group(val title: String?, val entities: List<EntityRef>)
data class LovelaceView(val title: String, val groups: List<Group>) {
    val entityIds: Set<String> get() = groups.flatMap { g -> g.entities.map { it.entityId } }.toSet()
    val entityCount: Int get() = groups.sumOf { it.entities.size }
}

/** Lädt Dashboards über die WebSocket-API und übersetzt Lovelace-Konfigurationen in Entitätslisten. */
object Lovelace {

    suspend fun dashboards(client: HaClient = HaClient): List<Dashboard> {
        val result = mutableListOf(Dashboard(null, "Übersicht"))
        val list = try {
            client.request(JSONObject().put("type", "lovelace/dashboards/list")) as? JSONArray
        } catch (e: HaException) {
            null // z. B. fehlende Rechte – dann nur das Standard-Dashboard
        } ?: return result
        for (i in 0 until list.length()) {
            val d = list.optJSONObject(i) ?: continue
            val path = d.optString("url_path")
            if (path.isBlank()) continue
            result += Dashboard(path, d.optString("title").ifBlank { path })
        }
        return result
    }

    suspend fun views(dashboard: Dashboard, client: HaClient = HaClient): List<LovelaceView> {
        val cmd = JSONObject().put("type", "lovelace/config")
        dashboard.urlPath?.let { cmd.put("url_path", it) }
        val config = try {
            client.request(cmd) as? JSONObject
        } catch (e: HaException) {
            null // "config_not_found" → automatisch generiertes Dashboard
        }
        return withContext(Dispatchers.Default) {
            config?.let { parseConfig(it) }?.takeIf { it.isNotEmpty() }
                ?: fallbackViews(client.allStates())
        }
    }

    /** Liefert null, wenn die Konfiguration keine Views enthält (z. B. Strategie-Dashboards). */
    fun parseConfig(config: JSONObject): List<LovelaceView>? {
        val views = config.optJSONArray("views") ?: return null
        val result = mutableListOf<LovelaceView>()
        for (i in 0 until views.length()) {
            val view = views.optJSONObject(i) ?: continue
            val title = view.optString("title").ifBlank { view.optString("path") }.ifBlank { "Ansicht ${i + 1}" }
            val groups = parseView(view)
            if (groups.isNotEmpty()) result += LovelaceView(title, groups)
        }
        return result
    }

    fun parseView(view: JSONObject): List<Group> {
        val builder = GroupBuilder()

        view.optJSONArray("badges")?.let { badges ->
            val refs = mutableListOf<EntityRef>()
            for (i in 0 until badges.length()) {
                when (val b = badges.opt(i)) {
                    is String -> refs.addEntity(b, null)
                    is JSONObject -> collectEntities(b, refs)
                }
            }
            builder.add("Status", refs)
        }

        view.optJSONArray("cards")?.forEachObject { card ->
            val refs = mutableListOf<EntityRef>()
            collectEntities(card, refs)
            builder.add(cardTitle(card), refs)
        }

        // "sections"-Ansicht (seit HA 2024.3)
        view.optJSONArray("sections")?.forEachObject { section ->
            var heading: String? = section.optString("title").ifBlank { null }
            section.optJSONArray("cards")?.forEachObject { card ->
                if (card.optString("type") == "heading") {
                    heading = card.optString("heading").ifBlank { heading }
                    val refs = mutableListOf<EntityRef>()
                    collectEntities(card, refs) // Heading-Badges
                    builder.add(heading, refs)
                } else {
                    val refs = mutableListOf<EntityRef>()
                    collectEntities(card, refs)
                    builder.add(cardTitle(card) ?: heading, refs)
                }
            }
        }
        return builder.build()
    }

    private fun cardTitle(card: JSONObject): String? =
        card.optString("title").ifBlank { null }
            ?: card.optString("heading").ifBlank { null }

    /** Sammelt rekursiv alle Entitäten einer Karte (inkl. Stacks, Conditional-, Picture-Elements-Karten). */
    fun collectEntities(node: JSONObject, out: MutableList<EntityRef>) {
        val name = (node.opt("name") as? String)?.ifBlank { null }
        (node.opt("entity") as? String)?.let { out.addEntity(it, name) }

        node.optJSONArray("entities")?.let { arr ->
            for (i in 0 until arr.length()) {
                when (val e = arr.opt(i)) {
                    is String -> out.addEntity(e, null)
                    is JSONObject -> collectEntities(e, out)
                }
            }
        }
        node.optJSONObject("card")?.let { collectEntities(it, out) }
        for (key in listOf("cards", "elements", "badges")) {
            node.optJSONArray(key)?.forEachObject { collectEntities(it, out) }
        }
    }

    private val FALLBACK_DOMAINS = linkedMapOf(
        "light" to "Licht",
        "switch" to "Schalter",
        "cover" to "Rollläden & Tore",
        "lock" to "Schlösser",
        "climate" to "Klima",
        "media_player" to "Medien",
        "scene" to "Szenen",
        "script" to "Skripte",
        "fan" to "Ventilatoren",
        "input_boolean" to "Helfer",
        "person" to "Personen",
        "binary_sensor" to "Binärsensoren",
        "sensor" to "Sensoren",
    )

    /** Ersatz für automatisch generierte Dashboards: Entitäten nach Domäne gruppiert. */
    fun fallbackViews(states: Collection<EntityState>): List<LovelaceView> {
        val byDomain = states
            .filter { it.attributes.optBoolean("hidden", false).not() }
            .groupBy { it.domain }
        return FALLBACK_DOMAINS.mapNotNull { (domain, title) ->
            val list = byDomain[domain]?.sortedBy { it.friendlyName.lowercase() } ?: return@mapNotNull null
            LovelaceView(title, listOf(Group(null, list.map { EntityRef(it.entityId, null) })))
        }
    }

    private fun MutableList<EntityRef>.addEntity(id: String, name: String?) {
        if ('.' in id && none { it.entityId == id }) add(EntityRef(id, name))
    }

    private inline fun JSONArray.forEachObject(block: (JSONObject) -> Unit) {
        for (i in 0 until length()) optJSONObject(i)?.let(block)
    }

    /** Fasst aufeinanderfolgende Karten mit gleichem (oder fehlendem) Titel zusammen. */
    private class GroupBuilder {
        private val groups = mutableListOf<Pair<String?, MutableList<EntityRef>>>()

        fun add(title: String?, refs: List<EntityRef>) {
            if (refs.isEmpty()) return
            val last = groups.lastOrNull()
            val target = if (last != null && last.first == title) last.second
            else mutableListOf<EntityRef>().also { groups += title to it }
            refs.forEach { r -> if (target.none { it.entityId == r.entityId }) target += r }
        }

        fun build(): List<Group> = groups.map { Group(it.first, it.second) }
    }
}
