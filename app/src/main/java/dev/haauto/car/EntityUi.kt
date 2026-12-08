package dev.haauto.car

import androidx.car.app.CarContext
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.core.graphics.drawable.IconCompat
import dev.haauto.R
import dev.haauto.data.EntityState
import java.text.NumberFormat
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Darstellung von Entitäten im Auto: Texte, Icons, mögliche Aktionen. */
object EntityUi {

    val TOGGLE_DOMAINS = setOf("light", "switch", "fan", "input_boolean", "automation", "siren", "humidifier")
    val RUN_DOMAINS = setOf("scene", "script", "button", "input_button")

    private val STATE_LABELS = mapOf(
        "on" to "An", "off" to "Aus",
        "open" to "Offen", "closed" to "Geschlossen", "opening" to "Öffnet", "closing" to "Schließt",
        "locked" to "Verriegelt", "unlocked" to "Entriegelt", "locking" to "Verriegelt…", "unlocking" to "Entriegelt…", "jammed" to "Blockiert",
        "playing" to "Spielt", "paused" to "Pausiert", "idle" to "Bereit", "standby" to "Standby", "buffering" to "Lädt",
        "home" to "Zuhause", "not_home" to "Abwesend",
        "heat" to "Heizen", "cool" to "Kühlen", "heat_cool" to "Heizen/Kühlen", "auto" to "Automatik", "dry" to "Entfeuchten", "fan_only" to "Lüften",
        "unavailable" to "Nicht verfügbar", "unknown" to "Unbekannt",
        "above_horizon" to "Über dem Horizont", "below_horizon" to "Unter dem Horizont",
        "armed_away" to "Scharf (abwesend)", "armed_home" to "Scharf (zuhause)", "disarmed" to "Unscharf", "triggered" to "Ausgelöst",
    )

    private val number = NumberFormat.getNumberInstance(Locale.GERMANY).apply { maximumFractionDigits = 1 }
    private val timeFormat = DateTimeFormatter.ofPattern("dd.MM. HH:mm")

    fun formatNumber(v: Double): String = number.format(v)

    fun stateLabel(s: EntityState): String {
        when (s.domain) {
            "scene" -> return "Szene"
            "script" -> return if (s.state == "on") "Läuft" else "Skript"
            "button", "input_button" -> return "Taste"
        }
        if (s.attrString("device_class") == "timestamp") formatTime(s.state)?.let { return it }
        s.state.toDoubleOrNull()?.let { v -> return formatNumber(v) + (s.unit?.let { " $it" } ?: "") }
        return STATE_LABELS[s.state] ?: s.state.replaceFirstChar { it.uppercase() }
    }

    /** Statuszeile inkl. relevanter Attribute, z. B. „An · 80 %“ oder „Heizen · 21,5 °C → 22 °C“. */
    fun summary(s: EntityState): String {
        val parts = mutableListOf(stateLabel(s))
        when (s.domain) {
            "light" -> s.attrDouble("brightness")?.takeIf { s.isOn }?.let { parts += "${(it / 2.55).toInt()} %" }
            "cover" -> s.attrDouble("current_position")?.let { parts += "${it.toInt()} %" }
            "climate" -> {
                s.attrDouble("current_temperature")?.let { parts += "${formatNumber(it)} °C" }
                s.attrDouble("temperature")?.let { parts += "Ziel ${formatNumber(it)} °C" }
            }
            "media_player" -> listOfNotNull(s.attrString("media_title"), s.attrString("media_artist"))
                .takeIf { it.isNotEmpty() }?.let { parts += it.joinToString(" – ") }
            "fan" -> s.attrDouble("percentage")?.takeIf { s.isOn }?.let { parts += "${it.toInt()} %" }
        }
        return parts.joinToString(" · ")
    }

    fun formatTime(iso: String?): String? = try {
        OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).format(timeFormat)
    } catch (e: Exception) {
        null
    }

    fun iconRes(domain: String): Int = when (domain) {
        "light" -> R.drawable.ic_light
        "switch", "input_boolean", "automation", "fan", "siren", "humidifier" -> R.drawable.ic_power
        "climate", "water_heater" -> R.drawable.ic_thermo
        "lock" -> R.drawable.ic_lock
        "media_player" -> R.drawable.ic_play
        "scene", "script", "button", "input_button" -> R.drawable.ic_star
        "cover" -> R.drawable.ic_up
        "person", "device_tracker", "zone" -> R.drawable.ic_home
        else -> R.drawable.ic_info
    }

    fun icon(ctx: CarContext, res: Int, tint: CarColor? = null): CarIcon =
        CarIcon.Builder(IconCompat.createWithResource(ctx, res)).apply { tint?.let { setTint(it) } }.build()

    fun entityIcon(ctx: CarContext, s: EntityState?, domain: String): CarIcon {
        val tint = when {
            s == null || !s.isAvailable -> CarColor.DEFAULT
            s.isOn && domain == "light" -> CarColor.YELLOW
            s.isOn -> CarColor.BLUE
            else -> CarColor.DEFAULT
        }
        return icon(ctx, iconRes(domain), tint)
    }
}
