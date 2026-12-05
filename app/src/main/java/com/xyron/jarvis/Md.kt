package com.xyron.jarvis

import android.graphics.Color
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan

/** AI ke chhote markdown (**bold**, bullets) ko sundar text mein badlo, aur bolne ke liye saaf karo. */
object Md {
    private val boldRx = Regex("\\*\\*(.+?)\\*\\*")
    private val linkRx = Regex("\\[([^\\]]+)]\\((https?://[^)]+)\\)")
    private val citeRx = Regex("\\[(\\d+(?:,\\s*\\d+)*)]")
    private val urlRx = Regex("https?://\\S+")
    private val emojiRx = Regex("[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{FE0F}\\x{200D}\\x{2B00}-\\x{2BFF}]")

    private fun cleanLine(raw: String): String {
        var line = linkRx.replace(raw) { it.groupValues[1] }
        line = citeRx.replace(line, "")
        return line.trimEnd()
    }

    fun render(src: String, accent: Int): CharSequence {
        val out = SpannableStringBuilder()
        val lines = src.replace("\r", "").replace(Regex("\n{3,}"), "\n\n").trim().split("\n")
        lines.forEachIndexed { idx, raw ->
            var line = cleanLine(raw)
            val trimmed = line.trimStart()
            var heading = false
            when {
                trimmed.startsWith("#") -> {
                    line = trimmed.trimStart('#').trim()
                    heading = true
                }
                trimmed.startsWith("* ") || trimmed.startsWith("- ") || trimmed.startsWith("• ") -> {
                    val indent = line.length - trimmed.length
                    line = (if (indent >= 2) "    ◦ " else "• ") + trimmed.substring(2).trim()
                }
            }
            val lineStart = out.length
            var last = 0
            for (m in boldRx.findAll(line)) {
                out.append(line.substring(last, m.range.first).replace("*", ""))
                val bs = out.length
                out.append(m.groupValues[1].replace("*", ""))
                out.setSpan(StyleSpan(Typeface.BOLD), bs, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                out.setSpan(ForegroundColorSpan(Color.WHITE), bs, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                last = m.range.last + 1
            }
            out.append(line.substring(last).replace("*", ""))
            if (heading && out.length > lineStart) {
                out.setSpan(StyleSpan(Typeface.BOLD), lineStart, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                out.setSpan(ForegroundColorSpan(accent), lineStart, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            if (idx < lines.size - 1) out.append("\n")
        }
        return out
    }

    /** TTS ke liye: symbols, links, emoji hatao; har line ke end pe ruko. */
    fun plain(src: String): String {
        val sb = StringBuilder()
        for (raw in src.replace("\r", "").split("\n")) {
            var line = cleanLine(raw)
            line = urlRx.replace(line, "")
            line = emojiRx.replace(line, "")
            line = line.replace("**", "").replace("*", "").replace("#", "")
                .replace("•", "").replace("◦", "").replace("_", " ")
            line = line.trim().removePrefix("- ").trim()
            if (line.isEmpty()) continue
            val end = line.last()
            if (end != '.' && end != '!' && end != '?' && end != '।' && end != ':') line += "."
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(line)
        }
        return sb.toString()
    }

    /** TTS ki max length se chhote tukde, sentence pe tod ke. */
    fun chunks(text: String, max: Int = 3000): List<String> {
        if (text.length <= max) return listOf(text)
        val out = ArrayList<String>()
        var rest = text
        while (rest.length > max) {
            var cut = -1
            for (ch in charArrayOf('.', '।', '?', '!')) {
                val i = rest.lastIndexOf(ch, max)
                if (i > cut) cut = i
            }
            if (cut < max / 3) cut = rest.lastIndexOf(' ', max)
            if (cut <= 0) cut = max - 1
            out.add(rest.substring(0, cut + 1).trim())
            rest = rest.substring(cut + 1)
        }
        if (rest.isNotBlank()) out.add(rest.trim())
        return out
    }
}
