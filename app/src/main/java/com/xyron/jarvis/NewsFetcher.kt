package com.xyron.jarvis

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale

data class NewsItem(val title: String, val source: String, val link: String, val time: Long)

/** Google News RSS se taaza headlines (koi API key nahi chahiye). */
object NewsFetcher {

    fun feedUrl(topic: String?, query: String?, hindi: Boolean): String {
        val loc = if (hindi) "hl=hi&gl=IN&ceid=IN:hi" else "hl=en-IN&gl=IN&ceid=IN:en"
        return when {
            !query.isNullOrBlank() ->
                "https://news.google.com/rss/search?q=" + URLEncoder.encode("$query when:3d", "UTF-8") + "&" + loc
            topic != null -> "https://news.google.com/rss/headlines/section/topic/$topic?$loc"
            else -> "https://news.google.com/rss?$loc"
        }
    }

    fun fetch(url: String, limit: Int = 10): List<NewsItem> {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 12000
            conn.readTimeout = 15000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) JarvisNews/1.0")
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("News server ne $code diya")
            conn.inputStream.use { return parse(it, limit) }
        } finally {
            conn.disconnect()
        }
    }

    private fun parse(input: InputStream, limit: Int): List<NewsItem> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, null)
        val out = ArrayList<NewsItem>()
        var inItem = false
        var tag: String? = null
        val title = StringBuilder()
        val link = StringBuilder()
        val source = StringBuilder()
        val pub = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT && out.size < limit) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    tag = parser.name
                    if (tag == "item") {
                        inItem = true
                        title.setLength(0); link.setLength(0); source.setLength(0); pub.setLength(0)
                    }
                }
                XmlPullParser.TEXT -> if (inItem) {
                    val t = parser.text ?: ""
                    when (tag) {
                        "title" -> title.append(t)
                        "link" -> link.append(t)
                        "source" -> source.append(t)
                        "pubDate" -> pub.append(t)
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "item" && inItem) {
                        inItem = false
                        val src = source.toString().trim()
                        var ttl = title.toString().trim()
                        if (src.isNotEmpty() && ttl.endsWith(" - $src")) ttl = ttl.removeSuffix(" - $src").trim()
                        if (ttl.isNotEmpty()) out.add(NewsItem(ttl, src, link.toString().trim(), parseDate(pub.toString().trim())))
                    }
                    tag = null
                }
            }
            event = parser.next()
        }
        return out
    }

    private fun parseDate(s: String): Long = try {
        SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).parse(s)?.time ?: 0L
    } catch (e: Exception) {
        0L
    }

    fun ago(time: Long, prefs: Prefs? = null): String {
        if (time <= 0L) return ""
        val mins = ((System.currentTimeMillis() - time) / 60000L).coerceAtLeast(0L)
        val p = prefs
        return when {
            mins < 1 -> p?.t("abhi", "अभी", "just now") ?: "abhi"
            mins < 60 -> p?.t("$mins min pehle", "$mins मिनट पहले", "$mins min ago") ?: "$mins min pehle"
            mins < 1440 -> {
                val h = mins / 60
                p?.t("$h ghante pehle", "$h घंटे पहले", "${h}h ago") ?: "$h ghante pehle"
            }
            else -> {
                val d = mins / 1440
                p?.t("$d din pehle", "$d दिन पहले", "${d}d ago") ?: "$d din pehle"
            }
        }
    }
}
