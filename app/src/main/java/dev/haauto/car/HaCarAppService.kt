package dev.haauto.car

import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.Action
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import dev.haauto.data.Settings

class HaCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator =
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            HostValidator.Builder(applicationContext)
                .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample)
                .build()
        }

    override fun onCreateSession(): Session = HaSession()
}

class HaSession : Session() {
    override fun onCreateScreen(intent: Intent): Screen =
        if (Settings(carContext).applyTo()) DashboardListScreen(carContext) else SetupScreen(carContext)
}

/** Wird angezeigt, solange auf dem Handy noch keine Zugangsdaten hinterlegt sind. */
class SetupScreen(ctx: CarContext) : Screen(ctx) {
    override fun onGetTemplate(): Template =
        MessageTemplate.Builder(
            "Öffne die App „HA Dashboards“ auf deinem Handy (im Stand) und trage die Adresse deines Home Assistant sowie einen Access Token ein."
        )
            .setTitle("Einrichtung erforderlich")
            .setHeaderAction(Action.APP_ICON)
            .addAction(
                Action.Builder().setTitle("Erneut prüfen").setOnClickListener {
                    if (Settings(carContext).applyTo()) screenManager.push(DashboardListScreen(carContext))
                }.build()
            )
            .build()
}
