package dev.haauto.car

import android.os.Handler
import android.os.Looper
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Template
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import dev.haauto.data.HaClient
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Basis für Screens, die sich bei Zustandsänderungen in Home Assistant selbst aktualisieren.
 * Aktualisierungen werden gebündelt, damit der Android-Auto-Host nicht überlastet wird.
 */
abstract class LiveScreen(ctx: CarContext) : Screen(ctx), HaClient.StateListener, DefaultLifecycleObserver {

    private val handler = Handler(Looper.getMainLooper())
    private var refreshPending = false
    private val refresh = Runnable { refreshPending = false; invalidate() }

    init {
        lifecycle.addObserver(this)
    }

    /** Entitäten, die dieser Screen anzeigt; null = alle. */
    open val watchedEntities: Set<String>? get() = null

    override fun onStart(owner: LifecycleOwner) {
        HaClient.addListener(this)
        invalidate() // Zustände könnten sich geändert haben, während der Screen verdeckt war
    }

    override fun onStop(owner: LifecycleOwner) {
        HaClient.removeListener(this)
        handler.removeCallbacks(refresh)
        refreshPending = false
    }

    override fun onStatesChanged(changed: Set<String>) {
        val watched = watchedEntities
        if (changed.isNotEmpty() && watched != null && changed.none { it in watched }) return
        if (refreshPending) return
        refreshPending = true
        handler.postDelayed(refresh, 700)
    }

    fun callService(domain: String, service: String, entityId: String, data: JSONObject? = null, toast: String? = null) {
        lifecycleScope.launch {
            try {
                HaClient.callService(domain, service, entityId, data)
                toast?.let { CarToast.makeText(carContext, it, CarToast.LENGTH_SHORT).show() }
            } catch (e: Exception) {
                CarToast.makeText(carContext, "Fehler: ${e.message}", CarToast.LENGTH_LONG).show()
                invalidate()
            }
        }
    }
}

fun errorTemplate(message: String, headerAction: Action, onRetry: () -> Unit): Template =
    MessageTemplate.Builder(message)
        .setTitle("Keine Verbindung")
        .setHeaderAction(headerAction)
        .addAction(Action.Builder().setTitle("Erneut versuchen").setOnClickListener { onRetry() }.build())
        .build()
