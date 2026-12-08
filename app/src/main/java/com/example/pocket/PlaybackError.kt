package com.example.pocket

import android.content.Context

object PlaybackError {
    private const val PREFS = "playback_diagnostics"
    private const val KEY = "pending_error"

    fun describe(mode: String, videoUrl: String?, error: Throwable): String {
        val chain = generateSequence(error) { it.cause }.take(4).toList()
        val details = chain.joinToString(" → ") { cause ->
            val message = cause.message.orEmpty()
                .replace(Regex("https?://[^\\s]+"), "[URL]")
                .take(200)
            "${cause.javaClass.simpleName}: $message"
        }
        val id = videoUrl?.let { android.net.Uri.parse(it).getQueryParameter("v")
            ?: android.net.Uri.parse(it).lastPathSegment } ?: "unknown"
        return "Pocket 0.1 | $mode | video=$id\n$details"
    }

    fun save(context: Context, details: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, details).apply()
    }

    fun take(context: Context): String? {
        val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val details = preferences.getString(KEY, null)
        if (details != null) preferences.edit().remove(KEY).apply()
        return details
    }
}
