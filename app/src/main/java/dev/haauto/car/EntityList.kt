package dev.haauto.car

import androidx.car.app.CarContext
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.SectionedItemList
import androidx.car.app.model.Template
import androidx.car.app.model.Toggle
import androidx.car.app.versioning.CarAppApiLevels
import dev.haauto.data.EntityRef
import dev.haauto.data.Group
import dev.haauto.data.HaClient

/** Baut eine (ggf. seitenweise) Liste von Entitäten, gruppiert nach den Karten des Dashboards. */
object EntityList {

    fun listLimit(ctx: CarContext): Int =
        if (ctx.carAppApiLevel >= CarAppApiLevels.LEVEL_2)
            ctx.getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        else 6

    fun build(screen: LiveScreen, title: String, groups: List<Group>, offset: Int): Template {
        val ctx = screen.carContext
        val limit = listLimit(ctx).coerceAtLeast(2)
        val flat = groups.flatMap { g -> g.entities.map { g.title to it } }
        val remaining = flat.drop(offset)
        val hasMore = remaining.size > limit
        val shown = if (hasMore) remaining.take(limit - 1) else remaining

        // Aufeinanderfolgende Einträge mit gleichem Gruppentitel zu Abschnitten zusammenfassen
        val sections = mutableListOf<Pair<String?, ItemList.Builder>>()
        for ((groupTitle, ref) in shown) {
            val current = sections.lastOrNull()?.takeIf { it.first == groupTitle }
                ?: (groupTitle to ItemList.Builder()).also { sections += it }
            current.second.addItem(row(screen, ref))
        }
        if (hasMore) {
            val more = Row.Builder()
                .setTitle("Weitere anzeigen …")
                .addText("${remaining.size - shown.size} weitere Einträge")
                .setBrowsable(true)
                .setOnClickListener {
                    screen.screenManager.push(EntityListScreen(ctx, title, groups, offset + shown.size))
                }
                .build()
            if (sections.isEmpty()) sections += null to ItemList.Builder()
            sections.last().second.addItem(more)
        }

        val template = ListTemplate.Builder()
            .setTitle(if (offset > 0) "$title (Forts.)" else title)
            .setHeaderAction(Action.BACK)
        when {
            sections.isEmpty() -> template.setSingleList(ItemList.Builder().setNoItemsMessage("Keine steuerbaren Entitäten in dieser Ansicht").build())
            sections.size == 1 -> template.setSingleList(sections[0].second.build())
            else -> sections.forEach { (header, items) ->
                template.addSectionedList(SectionedItemList.create(items.build(), header ?: "Weitere"))
            }
        }
        return template.build()
    }

    private fun row(screen: LiveScreen, ref: EntityRef): Row {
        val ctx = screen.carContext
        val id = ref.entityId
        val domain = id.substringBefore('.')
        val s = HaClient.state(id)
        val name = ref.name ?: s?.friendlyName ?: id
        val b = Row.Builder()
            .setTitle(name)
            .setImage(EntityUi.entityIcon(ctx, s, domain))
        if (s == null) {
            return b.addText(if (HaClient.isConnected) "Nicht gefunden" else "Verbinde …").build()
        }
        b.addText(EntityUi.summary(s))
        when {
            domain in EntityUi.TOGGLE_DOMAINS && (s.state == "on" || s.state == "off") ->
                b.setToggle(
                    Toggle.Builder { checked ->
                        screen.callService("homeassistant", if (checked) "turn_on" else "turn_off", id)
                    }.setChecked(s.isOn).build()
                )
            domain in EntityUi.RUN_DOMAINS ->
                b.setOnClickListener { run(screen, domain, id, name) }
            else -> b.setBrowsable(true).setOnClickListener {
                screen.screenManager.push(EntityDetailScreen(ctx, id, name))
            }
        }
        return b.build()
    }

    fun run(screen: LiveScreen, domain: String, id: String, name: String) {
        val service = if (domain == "scene" || domain == "script") "turn_on" else "press"
        screen.callService(domain, service, id, toast = "$name ausgeführt")
    }

}

class EntityListScreen(
    ctx: CarContext,
    private val title: String,
    private val groups: List<Group>,
    private val offset: Int = 0,
) : LiveScreen(ctx) {
    private val ids = groups.flatMap { g -> g.entities.map { it.entityId } }.toSet()
    override val watchedEntities: Set<String> get() = ids
    override fun onGetTemplate(): Template = EntityList.build(this, title, groups, offset)
}
