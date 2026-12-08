package dev.haauto.car

import androidx.car.app.CarContext
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import dev.haauto.R
import dev.haauto.data.EntityState
import dev.haauto.data.HaClient
import org.json.JSONObject

/** Detailansicht mit den wichtigsten Attributen und Bedienelementen je nach Domäne. */
class EntityDetailScreen(
    ctx: CarContext,
    private val entityId: String,
    private val name: String,
) : LiveScreen(ctx) {

    private val domain = entityId.substringBefore('.')
    override val watchedEntities: Set<String> = setOf(entityId)

    override fun onGetTemplate(): Template {
        val s = HaClient.state(entityId)
        if (s == null) {
            if (!HaClient.isConnected) {
                return PaneTemplate.Builder(Pane.Builder().setLoading(true).build())
                    .setTitle(name).setHeaderAction(Action.BACK).build()
            }
            return MessageTemplate.Builder("Die Entität $entityId wurde nicht gefunden.")
                .setTitle(name).setHeaderAction(Action.BACK).build()
        }

        val pane = Pane.Builder()
        rows(s).take(4).forEach { (title, text) ->
            pane.addRow(Row.Builder().setTitle(title).apply { text?.let { addText(it) } }.build())
        }
        mainActions(s).take(2).forEach { pane.addAction(it) }

        val template = PaneTemplate.Builder(pane.build())
            .setTitle(name)
            .setHeaderAction(Action.BACK)
        stripActions(s).takeIf { it.isNotEmpty() }?.let { actions ->
            template.setActionStrip(ActionStrip.Builder().apply { actions.take(2).forEach { addAction(it) } }.build())
        }
        return template.build()
    }

    private fun rows(s: EntityState): List<Pair<String, String?>> {
        val rows = mutableListOf<Pair<String, String?>>(
            EntityUi.stateLabel(s) to EntityUi.formatTime(s.lastChanged)?.let { "Seit $it" }
        )
        fun num(v: Double?, unit: String) = v?.let { EntityUi.formatNumber(it) + unit }
        when (domain) {
            "climate" -> {
                num(s.attrDouble("current_temperature"), " °C")?.let { rows += "Aktuelle Temperatur" to it }
                num(s.attrDouble("temperature"), " °C")?.let { rows += "Zieltemperatur" to it }
                s.attrString("hvac_action")?.let { rows += "Aktivität" to it }
            }
            "cover" -> s.attrDouble("current_position")?.let { rows += "Position" to "${it.toInt()} %" }
            "light" -> s.attrDouble("brightness")?.takeIf { s.isOn }?.let { rows += "Helligkeit" to "${(it / 2.55).toInt()} %" }
            "media_player" -> {
                s.attrString("media_title")?.let { rows += "Titel" to listOfNotNull(it, s.attrString("media_artist")).joinToString(" – ") }
                s.attrString("source")?.let { rows += "Quelle" to it }
                s.attrDouble("volume_level")?.let { rows += "Lautstärke" to "${(it * 100).toInt()} %" }
            }
            "person", "device_tracker" -> s.attrString("source")?.let { rows += "Quelle" to it }
        }
        return rows
    }

    private fun action(title: String, icon: Int, onClick: () -> Unit): Action =
        Action.Builder()
            .setTitle(title)
            .setIcon(EntityUi.icon(carContext, icon))
            .setOnClickListener { onClick() }
            .build()

    private fun iconAction(icon: Int, onClick: () -> Unit): Action =
        Action.Builder().setIcon(EntityUi.icon(carContext, icon)).setOnClickListener { onClick() }.build()

    private fun svc(service: String, data: JSONObject? = null, d: String = domain) =
        callService(d, service, entityId, data)

    private fun mainActions(s: EntityState): List<Action> = when (domain) {
        in EntityUi.TOGGLE_DOMAINS -> listOf(
            action("Ein", R.drawable.ic_power) { svc("turn_on", d = "homeassistant") },
            action("Aus", R.drawable.ic_stop) { svc("turn_off", d = "homeassistant") },
        )
        in EntityUi.RUN_DOMAINS -> listOf(
            action("Ausführen", R.drawable.ic_play) { EntityList.run(this, domain, entityId, name) }
        )
        "cover" -> listOf(
            action("Öffnen", R.drawable.ic_up) { svc("open_cover") },
            action("Schließen", R.drawable.ic_down) { svc("close_cover") },
        )
        "lock" -> listOf(
            action("Verriegeln", R.drawable.ic_lock) { svc("lock") },
            action("Entriegeln", R.drawable.ic_lock) { svc("unlock") },
        )
        "climate" -> {
            val target = s.attrDouble("temperature")
            if (target == null) emptyList() else {
                val step = s.attrDouble("target_temp_step") ?: 0.5
                val min = s.attrDouble("min_temp") ?: 5.0
                val max = s.attrDouble("max_temp") ?: 35.0
                fun set(v: Double) = svc("set_temperature", JSONObject().put("temperature", v.coerceIn(min, max)))
                listOf(
                    action("${EntityUi.formatNumber(step)}°", R.drawable.ic_minus) { set(target - step) },
                    action("${EntityUi.formatNumber(step)}°", R.drawable.ic_plus) { set(target + step) },
                )
            }
        }
        "media_player" -> listOf(
            action(if (s.state == "playing") "Pause" else "Play", R.drawable.ic_play) { svc("media_play_pause") },
            action("Weiter", R.drawable.ic_next) { svc("media_next_track") },
        )
        else -> emptyList()
    }

    private fun stripActions(s: EntityState): List<Action> = when (domain) {
        "cover" -> listOf(iconAction(R.drawable.ic_stop) { svc("stop_cover") })
        "light" -> listOf(
            iconAction(R.drawable.ic_minus) { svc("turn_on", JSONObject().put("brightness_step_pct", -10)) },
            iconAction(R.drawable.ic_plus) { svc("turn_on", JSONObject().put("brightness_step_pct", 10)) },
        )
        "climate" -> listOf(
            iconAction(R.drawable.ic_power) { svc(if (s.state == "off") "turn_on" else "turn_off") }
        )
        "media_player" -> listOf(
            iconAction(R.drawable.ic_minus) { svc("volume_down") },
            iconAction(R.drawable.ic_plus) { svc("volume_up") },
        )
        else -> emptyList()
    }
}
