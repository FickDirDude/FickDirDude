# HA Dashboards – Home Assistant für Android Auto

Android-App, die deine **Home-Assistant-Dashboards in Android Auto** anzeigt und Geräte direkt vom Auto-Display aus steuern lässt.

## Funktionen

- **Alle Lovelace-Dashboards** (Standard-„Übersicht“ und eigene Dashboards) als Startliste
- **Ansichten → Karten → Entitäten**: Die Struktur deines Dashboards wird übernommen. Kartentitel und Überschriften (auch aus der neuen *Sections*-Ansicht) werden zu Abschnitten.
- **Live-Status** über die WebSocket-API: Änderungen erscheinen sofort im Auto
- **Bedienung**
  - Licht, Schalter, Ventilatoren, Automationen, `input_boolean`: Ein/Aus-Schalter direkt in der Liste
  - Szenen, Skripte, Buttons: Antippen führt sie aus
  - Rollläden/Tore: Öffnen, Schließen, Stopp
  - Thermostate: Zieltemperatur ±, Ein/Aus
  - Schlösser: Verriegeln/Entriegeln
  - Mediaplayer: Play/Pause, Weiter, Lautstärke
  - Licht-Detailseite: Helligkeit ±10 %
- Automatisch generierte Dashboards (ohne eigene Konfiguration) werden nach Domänen gruppiert angezeigt

> **Warum sieht das Dashboard im Auto anders aus als im Browser?**
> Android Auto erlaubt aus Sicherheitsgründen keine Webansichten, sondern nur vorgegebene Vorlagen (Listen, Detailseiten). Die App liest deshalb die Dashboard-Konfiguration aus und stellt die darin enthaltenen Entitäten fahrtauglich dar. Grafiken, Kameras, Karten und Markdown-Karten werden nicht angezeigt.

## Installation

1. **APK holen**: Unter *Actions → Build APK → letzter Lauf → Artifacts* `ha-dashboards-debug-apk` herunterladen, oder selbst bauen (siehe unten).
2. APK auf dem Handy installieren (Installation aus unbekannten Quellen erlauben).
3. App **„HA Dashboards“** öffnen, Server-URL und Token eintragen und **„Speichern & Verbindung testen“** antippen.
   - Token: in Home Assistant → *Profil → Sicherheit → Langlebige Zugangstoken → Token erstellen*
   - Die URL muss **unterwegs erreichbar** sein (z. B. Nabu-Casa-URL oder eigene externe Adresse mit HTTPS), sonst klappt es nur im heimischen WLAN.
4. **Android Auto für selbst installierte Apps freischalten** (nötig, weil die App nicht aus dem Play Store kommt):
   - Android-Auto-Einstellungen öffnen (*Einstellungen → Verbundene Geräte → Verbindungseinstellungen → Android Auto*)
   - Ganz unten **10× auf „Version“** tippen → Entwicklermodus bestätigen
   - Oben rechts ⋮ → **Entwicklereinstellungen** → **„Unbekannte Quellen“** aktivieren
5. Handy mit dem Auto verbinden – „HA Dashboards“ erscheint im App-Launcher (ggf. unter *Launcher anpassen* einblenden).

## Selbst bauen

Voraussetzung: Android Studio (oder JDK 17 + Android SDK 35).

```bash
./gradlew assembleDebug      # APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest  # Unit-Tests für den Dashboard-Parser
```

Ohne Auto testen: mit der [Desktop Head Unit (DHU)](https://developer.android.com/training/cars/testing/dhu) aus dem Android SDK.

## Aufbau

| Datei | Aufgabe |
|---|---|
| `data/HaClient.kt` | WebSocket-Verbindung, Authentifizierung, Zustands-Cache, `call_service` |
| `data/Lovelace.kt` | Lädt Dashboards (`lovelace/dashboards/list`, `lovelace/config`) und wandelt Karten in Entitätsgruppen um |
| `car/DashboardScreens.kt` | Dashboard-Liste und Ansichten |
| `car/EntityList.kt` | Entitätsliste mit Abschnitten, Schaltern und Seitenumbruch |
| `car/EntityDetailScreen.kt` | Detailseite mit Bedienelementen je Gerätetyp |
| `MainActivity.kt` | Einstellungen auf dem Handy |

## Hinweise

- Der Token wird im privaten App-Speicher abgelegt. Am besten einen eigenen Token nur für diese App anlegen, dann lässt er sich jederzeit widerrufen.
- Android Auto begrenzt die Anzahl der Listeneinträge (oft 6 während der Fahrt). Längere Ansichten werden auf mehrere Seiten verteilt („Weitere anzeigen …“).
- Unverschlüsseltes `http://` ist erlaubt (für lokale Adressen), außerhalb des Heimnetzes sollte aber immer `https://` verwendet werden.
