package dev.haauto

import android.app.Activity
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import dev.haauto.data.HaClient
import dev.haauto.data.Lovelace
import dev.haauto.data.Settings
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Einstellungen auf dem Handy: Server-URL und Access Token. */
class MainActivity : Activity() {
    private val scope = MainScope()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        val settings = Settings(this)
        val url = findViewById<EditText>(R.id.url)
        val token = findViewById<EditText>(R.id.token)
        val status = findViewById<TextView>(R.id.status)
        val save = findViewById<Button>(R.id.save)

        url.setText(settings.url)
        token.setText(settings.token)

        save.setOnClickListener {
            settings.url = url.text.toString()
            settings.token = token.text.toString()
            if (!settings.applyTo()) {
                status.text = "Bitte URL und Token ausfüllen."
                return@setOnClickListener
            }
            status.text = "Verbinde …"
            save.isEnabled = false
            scope.launch {
                status.text = try {
                    val dashboards = Lovelace.dashboards()
                    "✓ Verbunden – ${HaClient.stateCount} Entitäten\n\nDashboards:\n" +
                        dashboards.joinToString("\n") { "• ${it.title}" } +
                        "\n\nDu kannst die App jetzt in Android Auto öffnen."
                } catch (e: Exception) {
                    "✗ Fehler: ${e.message}"
                }
                save.isEnabled = true
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
