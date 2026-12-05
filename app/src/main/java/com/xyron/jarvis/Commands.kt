package com.xyron.jarvis

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

sealed class Cmd {
    data class Reply(val text: String) : Cmd()
    data class News(val topic: String?, val query: String?, val label: String) : Cmd()
    data class NeedPermission(val permission: String) : Cmd()
    object Stop : Cmd()
    object Clear : Cmd()
    object None : Cmd()
}

/** Phone pe chalne wale Jarvis commands: news, alarm, timer, apps, torch, volume, call… */
class Commands(private val act: Activity, private val prefs: Prefs) {

    private data class AppInfo(val label: String, val key: String, val pkg: String)

    private var apps: List<AppInfo>? = null

    private fun t(a: String, b: String, c: String) = prefs.t(a, b, c)

    private fun norm(s: String): String = s.lowercase(Locale.ROOT)
        .replace(Regex("(?<!\\d)[.:]|[.:](?!\\d)"), " ")
        .replace(Regex("[?!,।;\"'“”‘’()\\-]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun has(p: String, vararg keys: String) = keys.any { p.contains(" $it ") }

    fun handle(raw: String): Cmd {
        val t = norm(raw)
        if (t.isEmpty()) return Cmd.None
        val p = " $t "
        val words = t.split(" ")
        val n = words.size

        if (n <= 3 && has(p, "stop", "chup", "bas", "ruko", "ruk", "shut up", "quiet", "चुप", "रुको", "बस")) return Cmd.Stop
        if (n <= 4 && has(p, "clear", "saaf", "new chat", "naya chat")) return Cmd.Clear
        if (has(p, *NEWS_WORDS.toTypedArray())) return news(words)
        if (has(p, "alarm", "alaram", "अलार्म")) return alarm(t, p)
        if (has(p, "timer", "टाइमर")) return timer(t, p)
        if (n <= 7 && has(p, "time", "samay", "kitne baje", "kitna baja", "kitne baj", "टाइम", "समय", "बजे")) return Cmd.Reply(timeText())
        if (n <= 7 && has(p, "date", "tareekh", "tarikh", "tarik", "kaun sa din", "konsa din", "kya din", "तारीख")) return Cmd.Reply(dateText())
        if (n <= 7 && has(p, "battery", "बैटरी")) return Cmd.Reply(batteryText())
        if (n <= 6 && has(p, "torch", "flashlight", "flash light", "flash", "टॉर्च")) return torch(p)
        if (n <= 6 && has(p, "volume", "awaaz", "aawaz", "awaz", "आवाज़", "आवाज", "वॉल्यूम", "mute")) return volume(p)
        if (n <= 5 && has(p, "wifi", "wi fi", "वाईफाई")) return settingsPanel(true)
        if (n <= 5 && has(p, "bluetooth", "ब्लूटूथ")) return settingsPanel(false)
        call(t, p)?.let { return it }
        youtube(words, p)?.let { return it }
        google(words, p)?.let { return it }
        if (has(p, *OPEN_WORDS.toTypedArray())) openApp(words)?.let { return it }
        return Cmd.None
    }

    // ---------------- News ----------------

    private fun news(words: List<String>): Cmd {
        val left = words.filter { it.isNotBlank() && it !in NEWS_FILLER && it !in NEWS_WORDS }
        if (left.any { it in QUESTION_WORDS }) return Cmd.None // "kyu/kaise" wale sawal → AI research
        if (left.isEmpty()) return Cmd.News(null, null, t("Top", "टॉप", "Top"))
        val nonTopic = left.filter { TOPICS[it] == null }
        if (nonTopic.isEmpty()) {
            val (code, label) = TOPICS.getValue(left.first())
            return Cmd.News(code, null, label)
        }
        val q = left.joinToString(" ")
        return Cmd.News(null, q, q.replaceFirstChar { it.uppercase() })
    }

    // ---------------- Alarm / Timer ----------------

    private fun alarm(txt: String, p: String): Cmd {
        if (has(p, "baad", "after", "बाद")) return timer(txt, p)
        val m = Regex("(\\d{1,2})(?:[:.](\\d{2}))?").find(txt)
            ?: return Cmd.Reply(t("Kitne baje ka alarm lagaun, Sir? Jaise bolo: \"subah 6:30 ka alarm\".",
                "कितने बजे का अलार्म लगाऊँ? जैसे बोलिए: \"सुबह 6:30 का अलार्म\"।",
                "What time should I set it for? Say something like \"alarm at 6:30 am\"."))
        var h = m.groupValues[1].toInt()
        var min = m.groupValues[2].toIntOrNull() ?: 0
        if (min == 0 && has(p, "saade", "sade", "साढ़े")) min = 30
        if (min == 0 && has(p, "sava", "savaa", "सवा")) min = 15
        if (min == 0 && has(p, "paune", "पौने")) { min = 45; h = if (h == 0) 23 else h - 1 }

        val night = has(p, "raat", "night", "रात")
        val pm = has(p, "pm", "p m", "shaam", "sham", "evening", "dopahar", "dophar", "afternoon", "शाम", "दोपहर") || (night && h in 7..11)
        val am = has(p, "am", "a m", "subah", "morning", "सुबह") || (night && h in 1..4)
        when {
            h == 12 && night -> h = 0
            pm && h in 1..11 -> h += 12
            am && h == 12 -> h = 0
            !pm && !am && h in 1..11 -> {
                // AM/PM nahi bola → jo pehle aayega wo
                val cal = Calendar.getInstance()
                val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
                val a = ((h * 60 + min) - nowMin + 1440) % 1440
                val b = (((h + 12) * 60 + min) - nowMin + 1440) % 1440
                if (b < a) h += 12
            }
        }
        if (h !in 0..23 || min !in 0..59) return Cmd.Reply(t("Ye time samajh nahi aaya, Sir.", "ये समय समझ नहीं आया।", "I couldn't understand that time."))

        val i = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, h)
            .putExtra(AlarmClock.EXTRA_MINUTES, min)
            .putExtra(AlarmClock.EXTRA_MESSAGE, "Jarvis")
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        val time = fmt(h, min)
        return if (launch(i)) Cmd.Reply(t("Done, Sir. $time ka alarm set hai.", "हो गया। $time का अलार्म लग गया है।", "Done. Alarm set for $time."))
        else Cmd.Reply(t("Is phone ka clock app alarm accept nahi kar raha.", "इस फ़ोन का क्लॉक ऐप अलार्म नहीं ले रहा।", "The clock app didn't accept the alarm."))
    }

    private fun timer(txt: String, p: String): Cmd {
        var secs = 0
        val rx = Regex("(\\d+)\\s*(seconds|second|secs|sec|minutes|minute|minat|mins|min|ghante|ghanta|hours|hour|hrs|hr|सेकंड|मिनट|घंटे|घंटा)")
        for (m in rx.findAll(txt)) {
            val v = m.groupValues[1].toInt()
            secs += when (m.groupValues[2]) {
                "seconds", "second", "secs", "sec", "सेकंड" -> v
                "ghante", "ghanta", "hours", "hour", "hrs", "hr", "घंटे", "घंटा" -> v * 3600
                else -> v * 60
            }
        }
        if (secs == 0 && has(p, "aadha ghanta", "adha ghanta", "half an hour", "आधा घंटा")) secs = 1800
        if (secs == 0) {
            Regex("(\\d+)").find(txt)?.let { secs = it.groupValues[1].toInt() * 60 }
        }
        if (secs <= 0) return Cmd.Reply(t("Kitne der ka timer, Sir? Jaise: \"10 minute ka timer\".", "कितनी देर का टाइमर? जैसे: \"10 मिनट का टाइमर\"।", "How long? Say \"timer for 10 minutes\"."))
        val i = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, secs)
            .putExtra(AlarmClock.EXTRA_MESSAGE, "Jarvis timer")
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        val label = when {
            secs >= 3600 && secs % 3600 == 0 -> "${secs / 3600} " + t("ghante", "घंटे", "hour")
            secs >= 60 && secs % 60 == 0 -> "${secs / 60} " + t("minute", "मिनट", "minute")
            else -> "$secs " + t("second", "सेकंड", "second")
        }
        return if (launch(i)) Cmd.Reply(t("$label ka timer shuru.", "$label का टाइमर शुरू।", "Timer started for $label."))
        else Cmd.Reply(t("Clock app ne timer accept nahi kiya.", "क्लॉक ऐप ने टाइमर नहीं लिया।", "The clock app didn't accept the timer."))
    }

    // ---------------- Info ----------------

    private fun fmt(h: Int, m: Int): String {
        val h12 = if (h % 12 == 0) 12 else h % 12
        return String.format(Locale.ENGLISH, "%d:%02d %s", h12, m, if (h < 12) "AM" else "PM")
    }

    private fun timeText(): String {
        val c = Calendar.getInstance()
        val time = fmt(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
        return t("Abhi $time ho rahe hain, Sir.", "अभी $time हो रहे हैं।", "It's $time.")
    }

    private fun dateText(): String {
        val loc = if (prefs.lang == "hindi") Locale("hi", "IN") else Locale.ENGLISH
        val d = SimpleDateFormat("EEEE, d MMMM yyyy", loc).format(Date())
        return t("Aaj $d hai.", "आज $d है।", "Today is $d.")
    }

    private fun batteryText(): String {
        val bm = act.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val charging = bm.isCharging
        return if (charging) t("Battery $pct% hai, aur charging chal rahi hai.", "बैटरी $pct% है, और चार्ज हो रही है।", "Battery is at $pct% and charging.")
        else t("Battery $pct% hai, Sir.", "बैटरी $pct% है।", "Battery is at $pct%.")
    }

    // ---------------- Phone controls ----------------

    private fun torch(p: String): Cmd {
        val off = has(p, "off", "band", "bujha", "bujhao", "बंद")
        return try {
            val cm = act.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return Cmd.Reply(t("Is phone mein flash nahi mila.", "इस फ़ोन में फ्लैश नहीं मिला।", "No flash found on this phone."))
            cm.setTorchMode(id, !off)
            Cmd.Reply(if (off) t("Torch band.", "टॉर्च बंद।", "Torch off.") else t("Torch on, Sir.", "टॉर्च चालू।", "Torch on."))
        } catch (e: Exception) {
            Cmd.Reply(t("Torch abhi control nahi ho payi — camera shayad busy hai.", "टॉर्च अभी कंट्रोल नहीं हो पाई।", "Couldn't control the torch right now."))
        }
    }

    private fun volume(p: String): Cmd {
        return try {
            val am = act.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val s = AudioManager.STREAM_MUSIC
            val max = am.getStreamMaxVolume(s)
            val cur = am.getStreamVolume(s)
            val pct = Regex("(\\d{1,3})").find(p)?.groupValues?.get(1)?.toIntOrNull()
            val target = when {
                has(p, "mute", "band", "zero", "silent", "बंद") -> 0
                pct != null -> (pct.coerceIn(0, 100) * max / 100f).roundToInt()
                has(p, "full", "max", "maximum", "poora", "pura", "फुल") -> max
                has(p, "kam", "down", "low", "ghatao", "dheere", "decrease", "कम") -> (cur - (max / 5).coerceAtLeast(1)).coerceAtLeast(0)
                has(p, "badhao", "badha", "up", "increase", "zyada", "jyada", "tez", "high", "बढ़ाओ", "तेज़") -> (cur + (max / 5).coerceAtLeast(1)).coerceAtMost(max)
                else -> return Cmd.Reply(t("Volume abhi ${cur * 100 / max}% hai.", "वॉल्यूम अभी ${cur * 100 / max}% है।", "Volume is at ${cur * 100 / max}%."))
            }
            am.setStreamVolume(s, target, AudioManager.FLAG_SHOW_UI)
            val now = target * 100 / max
            Cmd.Reply(t("Volume $now% kar diya.", "वॉल्यूम $now% कर दिया।", "Volume set to $now%."))
        } catch (e: Exception) {
            Cmd.Reply(t("Volume change nahi ho paya.", "वॉल्यूम नहीं बदल पाया।", "Couldn't change the volume."))
        }
    }

    private fun settingsPanel(wifi: Boolean): Cmd {
        val i = when {
            wifi && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> Intent(Settings.Panel.ACTION_WIFI)
            wifi -> Intent(Settings.ACTION_WIFI_SETTINGS)
            else -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
        }
        launch(i)
        val what = if (wifi) "WiFi" else "Bluetooth"
        return Cmd.Reply(t("$what settings khol di — ek tap mein on/off kar lo.", "$what सेटिंग्स खोल दी।", "Opened $what settings."))
    }

    private fun call(txt: String, p: String): Cmd? {
        val isCall = has(p, "call", "dial", "कॉल") ||
            (has(p, "phone", "फोन", "फ़ोन") && has(p, "lagao", "laga", "karo", "kar", "milao", "लगाओ", "करो", "मिलाओ"))
        if (!isCall) return null
        val digits = txt.replace(Regex("[^0-9+]"), "")
        if (digits.count { it.isDigit() } >= 5) {
            dial(digits)
            return Cmd.Reply(t("$digits dial kar raha hoon.", "$digits डायल कर रहा हूँ।", "Dialing $digits."))
        }
        val name = txt.split(" ").filter { it.isNotBlank() && it !in CALL_STRIP }.joinToString(" ")
        if (name.isBlank() || name.split(" ").size > 3) return null
        if (ContextCompat.checkSelfPermission(act, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return Cmd.NeedPermission(Manifest.permission.READ_CONTACTS)
        }
        val c = findContact(name) ?: findContact(name.split(" ").first())
            ?: return Cmd.Reply(t("Contacts mein \"$name\" nahi mila, Sir.", "कॉन्टैक्ट्स में \"$name\" नहीं मिला।", "Couldn't find \"$name\" in contacts."))
        dial(c.second)
        return Cmd.Reply(t("${c.first} ka number laga diya — bas call button dabao.", "${c.first} का नंबर लगा दिया — बस कॉल बटन दबाइए।", "Calling ${c.first} — just tap the call button."))
    }

    private fun findContact(name: String): Pair<String, String>? {
        if (name.isBlank()) return null
        return try {
            act.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$name%"),
                null
            )?.use { c ->
                if (c.moveToFirst()) Pair(c.getString(0) ?: name, c.getString(1) ?: "") else null
            }?.takeIf { it.second.isNotBlank() }
        } catch (e: Exception) {
            null
        }
    }

    private fun dial(number: String) {
        launch(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number.replace(" ", "")))))
    }

    // ---------------- YouTube / Google / Apps ----------------

    private fun youtube(words: List<String>, p: String): Cmd? {
        if (!has(p, "youtube", "yt", "यूट्यूब")) return null
        if (!has(p, "pe", "par", "per", "on", "chalao", "chala", "play", "lagao", "search", "dhundo", "dhoondo", "dikhao", "पे", "पर", "चलाओ")) return null
        val q = words.filter { it.isNotBlank() && it !in YT_STRIP }.joinToString(" ")
        if (q.isBlank()) return null
        openUrl("https://www.youtube.com/results?search_query=" + URLEncoder.encode(q, "UTF-8"))
        return Cmd.Reply(t("YouTube pe \"$q\" chala raha hoon.", "यूट्यूब पर \"$q\" खोल रहा हूँ।", "Searching YouTube for \"$q\"."))
    }

    private fun google(words: List<String>, p: String): Cmd? {
        if (words.firstOrNull() != "google" && words.firstOrNull() != "गूगल") return null
        if (!has(p, "pe", "par", "per", "search", "karo", "dhundo", "dhoondo", "khojo", "पे", "पर", "सर्च")) return null
        val q = words.filter { it.isNotBlank() && it !in GOOGLE_STRIP }.joinToString(" ")
        if (q.isBlank()) return null
        openUrl("https://www.google.com/search?q=" + URLEncoder.encode(q, "UTF-8"))
        return Cmd.Reply(t("Google pe \"$q\" search kar diya.", "गूगल पर \"$q\" सर्च कर दिया।", "Searched Google for \"$q\"."))
    }

    private fun openApp(words: List<String>): Cmd? {
        val left = words.filter { it.isNotBlank() && it !in OPEN_STRIP }
        if (left.isEmpty() || left.size > 3) return null
        if (left.any { it in QUESTION_WORDS || it in setOf("kya", "hai", "what", "is", "kaise", "how", "क्या", "है") }) return null
        var name = left.joinToString(" ")
        name = APP_ALIAS[name] ?: name
        val key = keyOf(name)
        if (key.isEmpty()) return null

        var best: AppInfo? = null
        var bestScore = 0
        for (a in installedApps()) {
            val score = when {
                a.key == key -> 100
                a.key.startsWith(key) -> 80 - (a.key.length - key.length).coerceAtMost(30)
                key.length >= 3 && a.key.contains(key) -> 50 - (a.key.length - key.length).coerceAtMost(30)
                a.key.length >= 4 && key.contains(a.key) -> 30
                else -> 0
            }
            if (score > bestScore) {
                bestScore = score
                best = a
            }
        }
        val app = best ?: return Cmd.Reply(t("\"$name\" naam ka koi app nahi mila, Sir.", "\"$name\" नाम का कोई ऐप नहीं मिला।", "No app called \"$name\" found."))
        val i = act.packageManager.getLaunchIntentForPackage(app.pkg)
            ?: return Cmd.Reply(t("${app.label} khul nahi raha.", "${app.label} नहीं खुल रहा।", "${app.label} can't be opened."))
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        launch(i)
        return Cmd.Reply(t("${app.label} khol raha hoon.", "${app.label} खोल रहा हूँ।", "Opening ${app.label}."))
    }

    private fun keyOf(s: String) = s.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    private fun installedApps(): List<AppInfo> {
        apps?.let { return it }
        val pm = act.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val list = pm.queryIntentActivities(main, 0)
            .filter { it.activityInfo.packageName != act.packageName }
            .map {
                val label = it.loadLabel(pm).toString()
                AppInfo(label, keyOf(label), it.activityInfo.packageName)
            }
        apps = list
        return list
    }

    private fun openUrl(url: String) {
        launch(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun launch(i: Intent): Boolean = try {
        act.startActivity(i)
        true
    } catch (e: Exception) {
        false
    }

    companion object {
        val NEWS_WORDS = setOf(
            "news", "khabar", "khabre", "khabren", "khabrein", "khabaren", "samachar", "headlines", "headline",
            "न्यूज़", "न्यूज", "खबर", "ख़बर", "खबरें", "ख़बरें", "समाचार", "हेडलाइन", "हेडलाइंस"
        )

        val NEWS_FILLER = setOf(
            "aaj", "aj", "ki", "ka", "ke", "kee", "baare", "bare", "mein", "me", "main", "about", "on", "of", "for",
            "latest", "top", "batao", "bataao", "bata", "sunao", "suna", "do", "de", "dikhao", "kya", "hai", "hain",
            "today", "todays", "the", "jarvis", "mujhe", "muje", "abhi", "taaza", "taza", "tazaa", "breaking",
            "please", "plz", "sir", "se", "related", "wali", "wala", "waali", "koi", "kuch", "aur", "and", "bhi",
            "ko", "show", "tell", "give", "get", "what", "whats", "is", "are", "any", "new", "naya", "nayi", "nai",
            "important", "badi", "bade", "big", "major", "pe", "par", "samjhao", "samjha", "explain", "brief",
            "briefing", "short", "me", "my", "a", "in", "chahiye", "sunni", "sunna", "dekhni", "padhni",
            "आज", "की", "का", "के", "बताओ", "सुनाओ", "दो", "मुझे", "में", "और", "ताज़ा", "ताजा", "कुछ", "है",
            "क्या", "टॉप", "जार्विस", "लेटेस्ट", "समझाओ"
        )

        val QUESTION_WORDS = setOf(
            "kyu", "kyun", "kyon", "kyoon", "why", "kaise", "how", "kab", "kaun", "who", "matlab", "kitna", "kitne",
            "क्यों", "कैसे", "कौन", "कब"
        )

        /** word → (Google News topic, label) */
        val TOPICS = mapOf(
            "india" to ("NATION" to "India"), "bharat" to ("NATION" to "India"), "desh" to ("NATION" to "India"),
            "national" to ("NATION" to "India"), "indian" to ("NATION" to "India"), "भारत" to ("NATION" to "India"),
            "देश" to ("NATION" to "India"),
            "world" to ("WORLD" to "World"), "duniya" to ("WORLD" to "World"), "international" to ("WORLD" to "World"),
            "global" to ("WORLD" to "World"), "videsh" to ("WORLD" to "World"), "दुनिया" to ("WORLD" to "World"),
            "विदेश" to ("WORLD" to "World"),
            "business" to ("BUSINESS" to "Business"), "market" to ("BUSINESS" to "Business"),
            "stock" to ("BUSINESS" to "Business"), "share" to ("BUSINESS" to "Business"),
            "economy" to ("BUSINESS" to "Business"), "finance" to ("BUSINESS" to "Business"),
            "बिज़नेस" to ("BUSINESS" to "Business"), "बाजार" to ("BUSINESS" to "Business"),
            "tech" to ("TECHNOLOGY" to "Tech"), "technology" to ("TECHNOLOGY" to "Tech"),
            "gadget" to ("TECHNOLOGY" to "Tech"), "gadgets" to ("TECHNOLOGY" to "Tech"), "टेक" to ("TECHNOLOGY" to "Tech"),
            "sports" to ("SPORTS" to "Sports"), "sport" to ("SPORTS" to "Sports"), "khel" to ("SPORTS" to "Sports"),
            "खेल" to ("SPORTS" to "Sports"),
            "entertainment" to ("ENTERTAINMENT" to "Entertainment"), "bollywood" to ("ENTERTAINMENT" to "Entertainment"),
            "movie" to ("ENTERTAINMENT" to "Entertainment"), "movies" to ("ENTERTAINMENT" to "Entertainment"),
            "film" to ("ENTERTAINMENT" to "Entertainment"), "filmi" to ("ENTERTAINMENT" to "Entertainment"),
            "मनोरंजन" to ("ENTERTAINMENT" to "Entertainment"), "बॉलीवुड" to ("ENTERTAINMENT" to "Entertainment"),
            "science" to ("SCIENCE" to "Science"), "vigyan" to ("SCIENCE" to "Science"), "विज्ञान" to ("SCIENCE" to "Science"),
            "health" to ("HEALTH" to "Health"), "sehat" to ("HEALTH" to "Health"), "स्वास्थ्य" to ("HEALTH" to "Health")
        )

        val OPEN_WORDS = setOf("open", "kholo", "khol", "launch", "chalu", "start", "खोलो", "ओपन")

        val OPEN_STRIP = OPEN_WORDS + setOf(
            "karo", "kar", "do", "de", "app", "application", "ko", "zara", "please", "plz", "jarvis", "the", "mera",
            "meri", "my", "to", "ek", "se", "dena", "दो", "करो", "को", "ऐप", "जरा"
        )

        val APP_ALIAS = mapOf(
            "insta" to "instagram", "ig" to "instagram", "yt" to "youtube", "wp" to "whatsapp", "whats app" to "whatsapp",
            "gpay" to "gpay", "fb" to "facebook", "snap" to "snapchat", "maps" to "maps", "playstore" to "play store",
            "यूट्यूब" to "youtube", "व्हाट्सएप" to "whatsapp", "व्हाट्सऐप" to "whatsapp", "इंस्टाग्राम" to "instagram",
            "कैमरा" to "camera", "सेटिंग्स" to "settings", "सेटिंग" to "settings", "गैलरी" to "gallery",
            "फोटोज" to "photos", "क्रोम" to "chrome", "स्पॉटिफाई" to "spotify"
        )

        val CALL_STRIP = setOf(
            "call", "dial", "karo", "kar", "do", "de", "lagao", "laga", "phone", "ko", "se", "please", "plz", "jarvis",
            "zara", "milao", "baat", "karni", "hai", "karwa", "karao", "to", "on", "a", "the", "number", "pe", "par",
            "कॉल", "फोन", "फ़ोन", "को", "करो", "लगाओ", "मिलाओ", "से", "बात"
        )

        val YT_STRIP = setOf(
            "youtube", "yt", "यूट्यूब", "pe", "par", "per", "on", "mein", "me", "chalao", "chala", "lagao", "play",
            "karo", "kar", "search", "dhundo", "dhoondo", "sunao", "dikhao", "open", "kholo", "do", "de", "jarvis",
            "please", "plz", "पे", "पर", "चलाओ", "लगाओ"
        )

        val GOOGLE_STRIP = setOf(
            "google", "गूगल", "pe", "par", "per", "search", "karo", "kar", "dhundo", "dhoondo", "khojo", "do", "de",
            "on", "for", "please", "पे", "पर", "सर्च", "करो"
        )
    }
}
