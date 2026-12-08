package dev.haauto.car

import androidx.car.app.CarContext
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.lifecycleScope
import dev.haauto.R
import dev.haauto.data.Dashboard
import dev.haauto.data.Lovelace
import dev.haauto.data.LovelaceView
import kotlinx.coroutines.launch

/** Startbildschirm: alle Lovelace-Dashboards. */
class DashboardListScreen(ctx: CarContext) : LiveScreen(ctx) {
    private var dashboards: List<Dashboard>? = null
    private var error: String? = null

    override val watchedEntities: Set<String> get() = emptySet()

    init { load() }

    private fun load() {
        error = null
        dashboards = null
        lifecycleScope.launch {
            try {
                dashboards = Lovelace.dashboards()
            } catch (e: Exception) {
                error = e.message ?: e.toString()
            }
            invalidate()
        }
    }

    override fun onGetTemplate(): Template {
        error?.let { return errorTemplate(it, Action.APP_ICON) { load(); invalidate() } }
        val builder = ListTemplate.Builder()
            .setTitle("Home Assistant")
            .setHeaderAction(Action.APP_ICON)
            .setActionStrip(
                ActionStrip.Builder().addAction(
                    Action.Builder()
                        .setIcon(EntityUi.icon(carContext, R.drawable.ic_refresh))
                        .setOnClickListener { load(); invalidate() }
                        .build()
                ).build()
            )
        val list = dashboards ?: return builder.setLoading(true).build()
        val items = ItemList.Builder()
        list.take(EntityList.listLimit(carContext)).forEach { d ->
            items.addItem(
                Row.Builder()
                    .setTitle(d.title)
                    .setImage(EntityUi.icon(carContext, if (d.urlPath == null) R.drawable.ic_home else R.drawable.ic_dashboard))
                    .setBrowsable(true)
                    .setOnClickListener { screenManager.push(DashboardScreen(carContext, d)) }
                    .build()
            )
        }
        return builder.setSingleList(items.build()).build()
    }
}

/** Ein Dashboard: Liste der Ansichten oder – bei nur einer Ansicht – direkt deren Entitäten. */
class DashboardScreen(ctx: CarContext, private val dashboard: Dashboard) : LiveScreen(ctx) {
    private var views: List<LovelaceView>? = null
    private var error: String? = null

    override val watchedEntities: Set<String>
        get() = views?.singleOrNull()?.entityIds ?: emptySet()

    init { load() }

    private fun load() {
        error = null
        views = null
        lifecycleScope.launch {
            try {
                views = Lovelace.views(dashboard)
            } catch (e: Exception) {
                error = e.message ?: e.toString()
            }
            invalidate()
        }
    }

    override fun onGetTemplate(): Template {
        error?.let { return errorTemplate(it, Action.BACK) { load(); invalidate() } }
        val v = views ?: return ListTemplate.Builder()
            .setTitle(dashboard.title).setHeaderAction(Action.BACK).setLoading(true).build()

        v.singleOrNull()?.let { return EntityList.build(this, dashboard.title, it.groups, 0) }

        val items = ItemList.Builder()
        if (v.isEmpty()) items.setNoItemsMessage("Dieses Dashboard enthält keine Entitäten")
        v.take(EntityList.listLimit(carContext)).forEach { view ->
            items.addItem(
                Row.Builder()
                    .setTitle(view.title)
                    .addText("${view.entityCount} Entitäten")
                    .setBrowsable(true)
                    .setOnClickListener {
                        screenManager.push(EntityListScreen(carContext, view.title, view.groups))
                    }
                    .build()
            )
        }
        return ListTemplate.Builder()
            .setTitle(dashboard.title)
            .setHeaderAction(Action.BACK)
            .setSingleList(items.build())
            .build()
    }
}
