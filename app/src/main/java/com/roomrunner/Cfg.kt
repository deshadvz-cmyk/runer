package com.roomrunner

import android.content.Context

class Cfg(c: Context) {
    private val p = c.getSharedPreferences("cfg", Context.MODE_PRIVATE)

    var pkg: String
        get() = p.getString("pkg", "com.voicechat.live.group") ?: "com.voicechat.live.group"
        set(v) { p.edit().putString("pkg", v).apply() }

    var rooms: String
        get() = p.getString("rooms", "") ?: ""
        set(v) { p.edit().putString("rooms", v).apply() }

    var exit: String
        get() = p.getString("exit", "BACK") ?: "BACK"
        set(v) { p.edit().putString("exit", v).apply() }

    var duration: Int
        get() = p.getInt("duration", 10)
        set(v) { p.edit().putInt("duration", v).apply() }

    var repeat: Boolean
        get() = p.getBoolean("repeat", false)
        set(v) { p.edit().putBoolean("repeat", v).apply() }

    // ---- الوضع التلقائي ----
    var auto: Boolean
        get() = p.getBoolean("auto", true)
        set(v) { p.edit().putBoolean("auto", v).apply() }

    var autoStart: Boolean
        get() = p.getBoolean("autoStart", true)
        set(v) { p.edit().putBoolean("autoStart", v).apply() }

    var prep: String
        get() = p.getString("prep", "") ?: ""
        set(v) { p.edit().putString("prep", v).apply() }

    var ttl: Int
        get() = p.getInt("ttl", 30)
        set(v) { p.edit().putInt("ttl", v).apply() }

    var topPct: Int
        get() = p.getInt("topPct", 12)
        set(v) { p.edit().putInt("topPct", v).apply() }

    var botPct: Int
        get() = p.getInt("botPct", 10)
        set(v) { p.edit().putInt("botPct", v).apply() }
}
