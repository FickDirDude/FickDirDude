package dev.haauto.data

/** `https://host:8123/` → `wss://host:8123/api/websocket` */
fun websocketUrl(base: String): String {
    var u = base.trim().trimEnd('/')
    if (u.endsWith("/api/websocket")) u = u.removeSuffix("/api/websocket")
    u = when {
        u.startsWith("https://", true) -> "wss://" + u.substring(8)
        u.startsWith("http://", true) -> "ws://" + u.substring(7)
        u.startsWith("wss://", true) || u.startsWith("ws://", true) -> u
        else -> "ws://$u"
    }
    return "$u/api/websocket"
}
