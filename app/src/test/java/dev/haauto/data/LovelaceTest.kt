package dev.haauto.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LovelaceTest {

    @Test
    fun parsesMasonryViewWithStacksAndEntityObjects() {
        val config = JSONObject(
            """
            {"views":[{"title":"Wohnzimmer","cards":[
              {"type":"entities","title":"Licht","entities":["light.decke",{"entity":"light.stehlampe","name":"Lampe"},{"type":"divider"}]},
              {"type":"vertical-stack","cards":[{"type":"tile","entity":"climate.wohnzimmer"},{"type":"button","entity":"scene.kino","tap_action":{"action":"call-service","target":{"entity_id":"light.x"}}}]},
              {"type":"markdown","content":"Hallo"}
            ]},{"title":"Karte","cards":[{"type":"map"}]}]}
            """
        )
        val views = Lovelace.parseConfig(config)!!
        assertEquals(1, views.size) // Ansicht ohne Entitäten wird übersprungen
        val groups = views[0].groups
        assertEquals("Licht", groups[0].title)
        assertEquals(listOf("light.decke", "light.stehlampe"), groups[0].entities.map { it.entityId })
        assertEquals("Lampe", groups[0].entities[1].name)
        assertNull(groups[1].title)
        assertEquals(listOf("climate.wohnzimmer", "scene.kino"), groups[1].entities.map { it.entityId })
    }

    @Test
    fun parsesSectionsViewWithHeadings() {
        val config = JSONObject(
            """
            {"views":[{"type":"sections","path":"home","sections":[
              {"type":"grid","cards":[
                {"type":"heading","heading":"Küche"},
                {"type":"tile","entity":"light.kueche"},
                {"type":"tile","entity":"switch.kaffee","name":"Kaffeemaschine"}
              ]},
              {"type":"grid","cards":[
                {"type":"heading","heading":"Garage","badges":[{"type":"entity","entity":"binary_sensor.tor"}]},
                {"type":"tile","entity":"cover.garage"}
              ]}
            ]}]}
            """
        )
        val view = Lovelace.parseConfig(config)!!.single()
        assertEquals("home", view.title)
        assertEquals(listOf("Küche", "Garage"), view.groups.map { it.title })
        assertEquals(listOf("binary_sensor.tor", "cover.garage"), view.groups[1].entities.map { it.entityId })
    }

    @Test
    fun strategyDashboardReturnsNull() {
        assertNull(Lovelace.parseConfig(JSONObject("""{"strategy":{"type":"map"}}""")))
    }

    @Test
    fun websocketUrl() {
        assertEquals("wss://ha.example.org/api/websocket", websocketUrl("https://ha.example.org/"))
        assertEquals("ws://192.168.1.5:8123/api/websocket", websocketUrl("192.168.1.5:8123"))
    }
}
