package com.xyron.jarvis

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)

    var apiKey: String
        get() = sp.getString("api_key", "") ?: ""
        set(v) { sp.edit().putString("api_key", v.trim()).apply() }

    var model: String
        get() = sp.getString("model", GeminiClient.DEFAULT_MODEL) ?: GeminiClient.DEFAULT_MODEL
        set(v) { sp.edit().putString("model", v.trim()).apply() }

    var userName: String
        get() = sp.getString("user_name", "Sir") ?: "Sir"
        set(v) { sp.edit().putString("user_name", v.trim()).apply() }

    /** "hinglish" | "hindi" | "english" */
    var lang: String
        get() = sp.getString("lang", "hinglish") ?: "hinglish"
        set(v) { sp.edit().putString("lang", v).apply() }

    var autoSpeak: Boolean
        get() = sp.getBoolean("auto_speak", true)
        set(v) { sp.edit().putBoolean("auto_speak", v).apply() }

    var greetOnOpen: Boolean
        get() = sp.getBoolean("greet", true)
        set(v) { sp.edit().putBoolean("greet", v).apply() }

    var conversationMode: Boolean
        get() = sp.getBoolean("convo", false)
        set(v) { sp.edit().putBoolean("convo", v).apply() }

    var speechRate: Float
        get() = sp.getFloat("rate", 1.0f)
        set(v) { sp.edit().putFloat("rate", v).apply() }

    /** Bhasha ke hisaab se sahi text chuno. */
    fun t(hinglish: String, hindi: String, english: String): String = when (lang) {
        "hindi" -> hindi
        "english" -> english
        else -> hinglish
    }
}
