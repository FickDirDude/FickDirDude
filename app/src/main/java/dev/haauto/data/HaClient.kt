package dev.haauto.data

import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class HaException(message: String) : Exception(message)

/**
 * Minimaler Client für die Home-Assistant-WebSocket-API.
 * Hält einen lokalen Cache aller Entity-Zustände und hält ihn per `state_changed`-Events aktuell.
 */
object HaClient {
    private const val TAG = "HaClient"
    private const val TIMEOUT_MS = 15_000L

    fun interface StateListener {
        /** Wird auf dem Main-Thread aufgerufen. Ein leeres Set bedeutet „Verbindungsstatus hat sich geändert“. */
        fun onStatesChanged(changed: Set<String>)
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .pingInterval(30, TimeUnit.SECONDS)
        .build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()

    private var config: Pair<String, String>? = null
    private var socket: WebSocket? = null
    private var ready: CompletableDeferred<Unit>? = null
    private val ids = AtomicInteger(1)
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<JSONObject>>()
    private val states = ConcurrentHashMap<String, EntityState>()
    private val listeners = CopyOnWriteArraySet<StateListener>()
    private var reconnectScheduled = false

    // Ein exceptionell abgeschlossenes Deferred gilt als „cancelled“.
    val isConnected: Boolean get() = ready?.let { it.isCompleted && !it.isCancelled } == true
    val stateCount: Int get() = states.size

    fun state(entityId: String): EntityState? = states[entityId]
    fun allStates(): Collection<EntityState> = states.values

    fun configure(baseUrl: String, token: String) {
        synchronized(lock) {
            val cfg = baseUrl.trim() to token.trim()
            if (cfg == config) return
            config = cfg
            closeLocked("Konfiguration geändert")
            states.clear()
        }
    }

    fun addListener(l: StateListener) {
        listeners.add(l)
        // Verbindung im Hintergrund sicherstellen, solange jemand zuhört.
        scope.launch { runCatching { connect() } }
    }

    fun removeListener(l: StateListener) {
        listeners.remove(l)
    }

    /** Baut die Verbindung auf (falls nötig) und wartet, bis Authentifizierung + Initialzustände da sind. */
    suspend fun connect() {
        val d = synchronized(lock) {
            ready?.let { r ->
                if (!r.isCancelled) return@synchronized r
            }
            val cfg = config ?: throw HaException("Nicht konfiguriert – bitte URL und Token in der App auf dem Handy eintragen.")
            val r = CompletableDeferred<Unit>()
            ready = r
            val request = try {
                Request.Builder().url(websocketUrl(cfg.first)).build()
            } catch (e: IllegalArgumentException) {
                ready = null
                throw HaException("Ungültige URL: ${cfg.first}")
            }
            socket = http.newWebSocket(request, Listener(cfg.second, r))
            r
        }
        try {
            withTimeout(TIMEOUT_MS) { d.await() }
        } catch (e: TimeoutCancellationException) {
            synchronized(lock) { if (ready === d) closeLocked("Timeout") }
            throw HaException("Zeitüberschreitung beim Verbinden mit Home Assistant")
        }
    }

    /** Sendet ein Kommando und liefert das `result`-Feld der Antwort. */
    suspend fun request(command: JSONObject): Any? {
        connect()
        return rawRequest(command)
    }

    suspend fun callService(domain: String, service: String, entityId: String, data: JSONObject? = null) {
        request(
            JSONObject()
                .put("type", "call_service")
                .put("domain", domain)
                .put("service", service)
                .put("service_data", data ?: JSONObject())
                .put("target", JSONObject().put("entity_id", entityId))
        )
    }

    private suspend fun rawRequest(command: JSONObject): Any? {
        val ws = synchronized(lock) { socket } ?: throw HaException("Keine Verbindung")
        val id = ids.getAndIncrement()
        val d = CompletableDeferred<JSONObject>()
        pending[id] = d
        command.put("id", id)
        if (!ws.send(command.toString())) {
            pending.remove(id)
            throw HaException("Senden fehlgeschlagen")
        }
        val msg = try {
            withTimeout(TIMEOUT_MS) { d.await() }
        } catch (e: TimeoutCancellationException) {
            pending.remove(id)
            throw HaException("Keine Antwort von Home Assistant")
        }
        if (!msg.optBoolean("success", false)) {
            val err = msg.optJSONObject("error")
            throw HaException(err?.optString("message")?.ifBlank { null } ?: "Unbekannter Fehler")
        }
        return msg.opt("result")
    }

    private fun closeLocked(reason: String) {
        socket?.close(1000, reason)
        socket = null
        ready?.let { if (!it.isCompleted) it.completeExceptionally(HaException(reason)) }
        ready = null
        failPending(reason)
    }

    private fun failPending(reason: String) {
        val all = pending.values.toList()
        pending.clear()
        all.forEach { it.completeExceptionally(HaException(reason)) }
    }

    private fun notifyListeners(changed: Set<String>) {
        if (listeners.isEmpty()) return
        main.post { listeners.forEach { it.onStatesChanged(changed) } }
    }

    private fun scheduleReconnect() {
        synchronized(lock) {
            if (reconnectScheduled || listeners.isEmpty() || config == null) return
            reconnectScheduled = true
        }
        main.postDelayed({
            synchronized(lock) { reconnectScheduled = false }
            if (listeners.isNotEmpty()) scope.launch {
                runCatching { connect() }.onFailure { scheduleReconnect() }
            }
        }, 5_000)
    }

    private class Listener(
        private val token: String,
        private val signal: CompletableDeferred<Unit>,
    ) : WebSocketListener() {

        private fun isCurrent(ws: WebSocket) = synchronized(lock) { socket === ws }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (!isCurrent(webSocket)) return
            val msg = try { JSONObject(text) } catch (e: Exception) { return }
            when (msg.optString("type")) {
                "auth_required" -> webSocket.send(JSONObject().put("type", "auth").put("access_token", token).toString())
                "auth_ok" -> scope.launch { initialize() }
                "auth_invalid" -> {
                    signal.completeExceptionally(HaException("Token ungültig: ${msg.optString("message")}"))
                    synchronized(lock) { if (socket === webSocket) closeLocked("Authentifizierung fehlgeschlagen") }
                }
                "result" -> pending.remove(msg.optInt("id"))?.complete(msg)
                "event" -> handleEvent(msg.optJSONObject("event"))
            }
        }

        private suspend fun initialize() {
            try {
                val result = rawRequest(JSONObject().put("type", "get_states")) as? JSONArray ?: JSONArray()
                states.clear()
                for (i in 0 until result.length()) {
                    val s = EntityState.fromJson(result.getJSONObject(i))
                    states[s.entityId] = s
                }
                rawRequest(JSONObject().put("type", "subscribe_events").put("event_type", "state_changed"))
                signal.complete(Unit)
                notifyListeners(emptySet())
            } catch (e: Exception) {
                signal.completeExceptionally(e)
            }
        }

        private fun handleEvent(event: JSONObject?) {
            val data = event?.optJSONObject("data") ?: return
            val id = data.optString("entity_id").ifBlank { return }
            val newState = data.optJSONObject("new_state")
            if (newState == null) states.remove(id) else states[id] = EntityState.fromJson(newState)
            notifyListeners(setOf(id))
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            Log.w(TAG, "WebSocket-Fehler", t)
            onGone(webSocket, t.message ?: "Verbindung fehlgeschlagen")
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            onGone(webSocket, "Verbindung geschlossen")
        }

        private fun onGone(webSocket: WebSocket, reason: String) {
            synchronized(lock) {
                if (socket !== webSocket) return
                socket = null
                HaClient.ready = null
            }
            if (!signal.isCompleted) signal.completeExceptionally(HaException(reason))
            failPending(reason)
            notifyListeners(emptySet())
            scheduleReconnect()
        }
    }
}
