package com.cosmod.launcherglass.util

/** Per-package adjustments. Offsets are percentages of the icon plate's dimensions. */
internal object IconLogoOverrides {
    const val KEY = "app_icon_logo_overrides"
    val zoom = 50..180
    val offset = -35..35

    data class Placement(val zoom: Int = 100, val x: Int = 0, val y: Int = 0)
    val default = Placement()

    fun read(entries: Iterable<String>): Map<String, Placement> = buildMap {
        for (entry in entries) {
            val parts = entry.split('|', limit = 4)
            if (parts.size != 4 || parts[0].isEmpty()) continue
            val scale = parts[1].toIntOrNull() ?: continue
            val x = parts[2].toIntOrNull() ?: continue
            val y = parts[3].toIntOrNull() ?: continue
            val placement = Placement(scale.coerceIn(zoom), x.coerceIn(offset), y.coerceIn(offset))
            if (placement != default) put(parts[0], placement)
        }
    }

    fun encode(values: Map<String, Placement>): Set<String> = values.entries
        .filter { it.value != default }
        .mapTo(linkedSetOf()) { (name, value) -> "$name|${value.zoom}|${value.x}|${value.y}" }
}
