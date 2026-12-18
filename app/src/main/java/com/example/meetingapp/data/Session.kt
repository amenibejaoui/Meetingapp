package com.example.meetingai.data

import android.content.Context

/** Réglages gardés d'un lancement à l'autre. */
class Session(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var server: String
        get() = prefs.getString("server", null) ?: "http://10.0.2.2:8000"
        set(value) = prefs.edit().putString("server", value.trim().trimEnd('/')).apply()

    var token: String?
        get() = prefs.getString("token", null)
        set(value) = prefs.edit().putString("token", value).apply()

    fun rating(meetingId: Int): Float = prefs.getFloat("rating_$meetingId", 0f)

    fun saveRating(meetingId: Int, value: Float) =
        prefs.edit().putFloat("rating_$meetingId", value).apply()

    fun api() = Api(server, token)
}
