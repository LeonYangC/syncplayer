package com.example.syncplayer.playback

import android.content.Context

private const val PREFS = "overlay_subtitle_prefs"

fun loadOverlaySubtitleSettings(context: Context): OverlaySubtitleSettings {
    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    return OverlaySubtitleSettings(
        enabled = prefs.getBoolean("enabled", false),
        touchThrough = prefs.getBoolean("touch_through", false),
        fontSizeSp = prefs.getInt("font_size_sp", 24).coerceIn(14, 48),
        backgroundAlpha = prefs.getInt("background_alpha", 55).coerceIn(0, 100)
    )
}

fun saveOverlaySubtitleSettings(context: Context, settings: OverlaySubtitleSettings) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        .putBoolean("enabled", settings.enabled)
        .putBoolean("touch_through", settings.touchThrough)
        .putInt("font_size_sp", settings.fontSizeSp)
        .putInt("background_alpha", settings.backgroundAlpha)
        .apply()
    PlaybackRuntime.setOverlaySettings(settings)
}
