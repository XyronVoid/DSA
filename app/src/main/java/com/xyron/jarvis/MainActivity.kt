package com.xyron.jarvis

import android.Manifest
import android.animation.ValueAnimator
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    companion object {
        const val ACTION_NEWS = "com.xyron.jarvis.NEWS"
        const val ACTION_VOICE = "com.xyron.jarvis.VOICE"
        const val KEY_URL = "https://aistudio.google.com/apikey"
    }

    private lateinit var prefs: Prefs
    private lateinit var gemini: GeminiClient
    private lateinit var commands: Commands

    private lateinit var orb: OrbView
    private lateinit var orbBox: FrameLayout
    private lateinit var statusText: TextView
    private lateinit var hintText: TextView
    private lateinit var scroll: ScrollView
    private lateinit var msgList: LinearLayout
    private lateinit var input: EditText
    private lateinit var btnMic: ImageButton

    private val ui = Handler(Looper.getMainLooper())
    private val io: ExecutorService = Executors.newFixedThreadPool(2)
    private var generation = 0

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var speaking = false
    private var pendingSpeech: String? = null

    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var lastInputVoice = false
    private var pendingCommand: String? = null
    private var orbCollapsed = false
    private var keyTipShown = false

    // ---------------- Permissions / results ----------------

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startListening()
        else addJarvis(prefs.t(
            "Mic permission ke bina main sun nahi paunga, Sir. Type karke bhi pooch sakte ho.",
            "माइक की परमिशन के बिना मैं सुन नहीं पाऊँगा। आप टाइप करके भी पूछ सकते हैं।",
            "I can't listen without mic permission. You can type instead."), say = false)
    }

    private val contactsPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val cmd = pendingCommand
        pendingCommand = null
        if (ok && cmd != null) runCommand(cmd)
        else addJarvis(prefs.t(
            "Contacts permission nahi mili, isliye naam se call nahi laga sakta. Number bol do.",
            "कॉन्टैक्ट्स की परमिशन नहीं मिली, इसलिए नाम से कॉल नहीं लगा सकता। नंबर बोल दीजिए।",
            "No contacts permission, so I can't call by name. Tell me the number."))
    }

    private val voiceFallback = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        listening = false
        setIdle()
        val text = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (res.resultCode == RESULT_OK && !text.isNullOrBlank()) handleInput(text, true)
    }

    // ---------------- Lifecycle ----------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = Prefs(this)
        gemini = GeminiClient(prefs)
        commands = Commands(this, prefs)

        orb = findViewById(R.id.orb)
        orbBox = findViewById(R.id.orbBox)
        statusText = findViewById(R.id.statusText)
        hintText = findViewById(R.id.hintText)
        scroll = findViewById(R.id.scroll)
        msgList = findViewById(R.id.msgList)
        input = findViewById(R.id.input)
        btnMic = findViewById(R.id.btnMic)

        hintText.text = prefs.t("Orb ko tap karo aur bolo", "ऑर्ब को टैप करें और बोलें", "Tap the orb and speak")
        input.hint = prefs.t("Kuch bhi poocho ya bolo…", "कुछ भी पूछिए…", "Ask me anything…")

        buildChips()
        orb.setOnClickListener { if (listening) stopListening() else startListening() }
        orb.setOnLongClickListener { showHelp(); true }
        btnMic.setOnClickListener {
            when {
                listening -> stopListening()
                speaking -> stopSpeaking()
                else -> startListening()
            }
        }
        findViewById<ImageButton>(R.id.btnSend).setOnClickListener { sendTyped() }
        input.setOnEditorActionListener { _, actionId, event ->
            val enter = event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_SEND || enter) {
                sendTyped()
                true
            } else false
        }
        findViewById<ImageButton>(R.id.btnSettings).setOnClickListener { showSettings() }
        findViewById<ImageButton>(R.id.btnClear).setOnClickListener { clearChat() }

        initTts()
        setIdle()
        if (savedInstanceState == null) {
            val action = intent?.action
            greet(voice = prefs.greetOnOpen && action != ACTION_VOICE && action != Intent.ACTION_ASSIST && action != Intent.ACTION_VOICE_COMMAND && action != ACTION_NEWS)
            handleIntent(intent)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        orb.paused = false
    }

    override fun onPause() {
        super.onPause()
        orb.paused = true
        if (listening) {
            recognizer?.cancel()
            listening = false
            setIdle()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        generation++
        tts?.stop()
        tts?.shutdown()
        recognizer?.destroy()
        io.shutdownNow()
    }

    private fun handleIntent(i: Intent?) {
        when (i?.action) {
            ACTION_NEWS -> ui.postDelayed({
                lastInputVoice = false
                addUser(prefs.t("Aaj ki top news", "आज की टॉप खबरें", "Today's top news"))
                runNews(null, null, prefs.t("Top", "टॉप", "Top"))
            }, 250)
            ACTION_VOICE, Intent.ACTION_ASSIST, Intent.ACTION_VOICE_COMMAND -> ui.postDelayed({ startListening() }, 450)
        }
    }

    // ---------------- Input ----------------

    private fun sendTyped() {
        val text = input.text.toString()
        if (text.isBlank()) return
        hideKeyboard()
        handleInput(text, false)
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        imm.hideSoftInputFromWindow(input.windowToken, 0)
        input.clearFocus()
    }

    private fun handleInput(raw: String, voice: Boolean) {
        val text = raw.trim()
        if (text.isEmpty()) return
        lastInputVoice = voice
        input.setText("")
        addUser(text)
        runCommand(text)
    }

    private fun runCommand(text: String) {
        when (val c = commands.handle(text)) {
            Cmd.Stop -> {
                stopSpeaking()
                addJarvis(prefs.t("Theek hai.", "ठीक है।", "Okay."), say = false)
            }
            Cmd.Clear -> clearChat()
            is Cmd.Reply -> {
                setIdle()
                addJarvis(c.text)
            }
            is Cmd.News -> runNews(c.topic, c.query, c.label)
            is Cmd.NeedPermission -> {
                pendingCommand = text
                contactsPermission.launch(c.permission)
            }
            Cmd.None -> askAi(text)
        }
    }

    // ---------------- AI ----------------

    private fun systemPrompt(): String {
        val now = SimpleDateFormat("EEEE, d MMMM yyyy, h:mm a", Locale.ENGLISH).format(Date())
        val name = prefs.userName.ifBlank { "Sir" }
        val lang = when (prefs.lang) {
            "hindi" -> "Always reply in simple Hindi written in Devanagari script."
            "english" -> "Always reply in simple, clear English."
            else -> "Always reply in casual Hinglish: Hindi written in English (Roman) letters, mixed naturally with English words, like a friendly young Indian. Never use Devanagari script."
        }
        return "You are JARVIS, the personal AI assistant on $name's Android phone, inspired by Tony Stark's JARVIS: calm, sharp, slightly witty and loyal. Address the user as \"$name\" now and then, not in every line.\n" +
            "Current date and time: $now (India Standard Time). The user lives in India.\n" +
            "$lang\n" +
            "Keep answers short and easy to scan on a phone. Use **bold** for key names and numbers, and \"- \" bullets for lists. No tables, no # headings, at most one emoji.\n" +
            "For news, current events, prices, scores, results, launches or anything that may have changed recently, use Google Search and give the latest facts with dates and numbers. Never invent facts; if you are not sure, say so.\n" +
            "Your replies are also read aloud, so do not include URLs or citation markers."
    }

    private fun askAi(prompt: String) {
        if (prefs.apiKey.isBlank()) {
            setIdle()
            addJarvis(prefs.t(
                "Iske liye mujhe internet pe research karni padegi, Sir — aur uske liye ek FREE Gemini key chahiye. Settings mein daal do, phir kuch bhi poocho.",
                "इसके लिए मुझे इंटरनेट पर रिसर्च करनी होगी — उसके लिए एक फ्री Gemini key चाहिए। सेटिंग्स में डाल दीजिए।",
                "I need to research this online, which needs a FREE Gemini key. Add it in Settings and ask again."))
            showKeyCard()
            return
        }
        val gen = generation
        val thinking = addThinking(prefs.t("Research kar raha hoon", "रिसर्च कर रहा हूँ", "Researching"))
        io.execute {
            val res = runCatching { gemini.ask(prompt, systemPrompt()) }
            ui.post {
                if (gen != generation || isFinishing) return@post
                msgList.removeView(thinking)
                res.onSuccess { addJarvisRich(it.text, it.sources) }
                    .onFailure { showError(it) }
            }
        }
    }

    private fun runNews(topic: String?, query: String?, label: String) {
        val gen = generation
        val thinking = addThinking(prefs.t("$label headlines la raha hoon", "$label खबरें ला रहा हूँ", "Fetching $label headlines"))
        val url = NewsFetcher.feedUrl(topic, query, prefs.lang == "hindi")
        io.execute {
            val res = runCatching { NewsFetcher.fetch(url, 10) }
            ui.post {
                if (gen != generation || isFinishing) return@post
                msgList.removeView(thinking)
                val items = res.getOrElse {
                    showError(it)
                    return@post
                }
                if (items.isEmpty()) {
                    setIdle()
                    addJarvis(prefs.t("\"$label\" pe abhi koi taaza news nahi mili, Sir.", "\"$label\" पर अभी कोई ताज़ा खबर नहीं मिली।", "No fresh news found for \"$label\"."))
                    return@post
                }
                addNewsCards(items.take(6), label)
                if (prefs.apiKey.isBlank()) {
                    setIdle()
                    val top = items.take(5).mapIndexed { i, n -> "${i + 1}. ${n.title}" }.joinToString("\n")
                    addJarvis(prefs.t("Ye rahi top 5 headlines, Sir:\n$top", "ये रहीं टॉप 5 खबरें:\n$top", "Here are the top 5 headlines:\n$top"))
                    if (!keyTipShown) showKeyCard()
                } else {
                    briefing(items, label, gen)
                }
            }
        }
    }

    private fun briefing(items: List<NewsItem>, label: String, gen: Int) {
        val thinking = addThinking(prefs.t("Research karke samjha raha hoon", "रिसर्च करके समझा रहा हूँ", "Researching and summarising"))
        val list = items.take(10).mapIndexed { i, n ->
            val ago = NewsFetcher.ago(n.time)
            "${i + 1}. ${n.title} (${n.source}${if (ago.isNotEmpty()) ", $ago" else ""})"
        }.joinToString("\n")
        val prompt = "These are the latest \"$label\" headlines from Google News India, fetched just now:\n" + list + "\n\n" +
            "Pick the 5 most important stories (merge duplicates). Use Google Search to check the latest facts on each, then brief me like JARVIS in this format:\n" +
            "**1. Short headline**\n" +
            "Two or three short lines: what happened, and why it matters (especially for India and common people).\n" +
            "Continue up to 5. End with one line that starts with \"Bottom line:\".\n" +
            "No intro line, start directly with story 1. Keep the whole briefing under 230 words."
        io.execute {
            val res = runCatching { gemini.ask(prompt, systemPrompt()) }
            ui.post {
                if (gen != generation || isFinishing) return@post
                msgList.removeView(thinking)
                res.onSuccess { addJarvisRich(it.text, it.sources) }
                    .onFailure { showError(it) }
            }
        }
    }

    private fun explainStory(n: NewsItem) {
        lastInputVoice = false
        addUser(prefs.t("Samjhao: ", "समझाओ: ", "Explain: ") + n.title)
        askAi(
            "Research this news story using Google Search and explain it to me simply:\n\"${n.title}\" (${n.source})\n\n" +
                "Cover: what exactly happened, 1-2 lines of background, why it matters, and what could happen next. Max 150 words."
        )
    }

    private fun showError(e: Throwable) {
        setIdle()
        val msg = when {
            e is GeminiException && e.message == "NO_KEY" -> prefs.t("Pehle Settings mein Gemini key daalo, Sir.", "पहले सेटिंग्स में Gemini key डालिए।", "Add your Gemini key in Settings first.")
            e is GeminiException && e.message == "BAD_KEY" -> prefs.t(
                "API key galat lag rahi hai, Sir. Settings mein dobara copy-paste karke dekho.",
                "API key गलत लग रही है। सेटिंग्स में दोबारा पेस्ट करके देखिए।",
                "The API key looks invalid. Paste it again in Settings.")
            e is GeminiException && e.code == 429 -> prefs.t(
                "Google ki free limit abhi khatam ho gayi. Thodi der baad try karo, Sir — headlines tab tak upar hain.",
                "Google की फ्री लिमिट अभी खत्म हो गई। थोड़ी देर बाद कोशिश कीजिए।",
                "Google's free limit is used up for now. Try again in a bit.")
            e is GeminiException -> prefs.t("AI se jawab nahi aaya: ${e.message}", "AI से जवाब नहीं आया: ${e.message}", "AI didn't answer: ${e.message}")
            e is java.io.IOException -> prefs.t(
                "Internet check karo, Sir — connection nahi ban raha.",
                "इंटरनेट चेक कीजिए — कनेक्शन नहीं बन रहा।",
                "Check your internet — I can't connect.")
            else -> prefs.t("Kuch gadbad ho gayi: ${e.message}", "कुछ गड़बड़ हो गई: ${e.message}", "Something went wrong: ${e.message}")
        }
        addJarvis(msg)
    }

    // ---------------- Voice input ----------------

    private fun speechLang() = if (prefs.lang == "hindi") "hi-IN" else "en-IN"

    private fun startListening() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        stopSpeaking()
        val lang = speechLang()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            try {
                listening = true
                orb.state = OrbView.State.LISTENING
                voiceFallback.launch(intent)
            } catch (e: ActivityNotFoundException) {
                listening = false
                setIdle()
                addJarvis(prefs.t(
                    "Is phone mein voice recognition nahi mila. Google app install/update karo, Sir.",
                    "इस फ़ोन में वॉइस रिकग्निशन नहीं मिला। Google ऐप अपडेट कीजिए।",
                    "Voice recognition isn't available. Install or update the Google app."), say = false)
            }
            return
        }
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).also { it.setRecognitionListener(listener) }
        }
        listening = true
        orb.state = OrbView.State.LISTENING
        setStatus(prefs.t("Sun raha hoon…", "सुन रहा हूँ…", "Listening…"))
        updateMicIcon()
        input.setText("")
        try {
            recognizer?.startListening(intent)
        } catch (e: Exception) {
            listening = false
            setIdle()
        }
    }

    private fun stopListening() {
        recognizer?.stopListening()
        setStatus(prefs.t("Samajh raha hoon…", "समझ रहा हूँ…", "Processing…"))
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            orb.state = OrbView.State.LISTENING
        }

        override fun onBeginningOfSpeech() {}

        override fun onRmsChanged(rmsdB: Float) {
            orb.setLevel(rmsdB)
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            setStatus(prefs.t("Samajh raha hoon…", "समझ रहा हूँ…", "Processing…"))
        }

        override fun onError(error: Int) {
            listening = false
            orb.setLevel(0f)
            setIdle()
            val msg = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    prefs.t("Kuch sunai nahi diya — orb tap karke dobara bolo", "कुछ सुनाई नहीं दिया — फिर से बोलिए", "Didn't catch that — tap and try again")
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    prefs.t("Voice ke liye internet chahiye", "वॉइस के लिए इंटरनेट चाहिए", "Voice needs internet")
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    micPermission.launch(Manifest.permission.RECORD_AUDIO)
                    null
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> {
                    recognizer?.destroy()
                    recognizer = null
                    null
                }
                else -> prefs.t("Voice error ($error) — dobara try karo", "वॉइस एरर ($error)", "Voice error ($error)")
            }
            if (msg != null) setStatus(msg)
        }

        override fun onResults(results: Bundle?) {
            listening = false
            orb.setLevel(0f)
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (text.isNullOrBlank()) {
                setIdle()
                return
            }
            handleInput(text, true)
            if (orb.state == OrbView.State.LISTENING) setIdle()
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!text.isNullOrBlank()) {
                input.setText(text)
                input.setSelection(text.length)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    // ---------------- Voice output ----------------

    private fun initTts() {
        tts = TextToSpeech(applicationContext) { status ->
            ui.post {
                if (status != TextToSpeech.SUCCESS) {
                    ttsReady = false
                    return@post
                }
                ttsReady = true
                applyTtsSettings()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        ui.post {
                            if (!listening) {
                                speaking = true
                                orb.state = OrbView.State.SPEAKING
                                setStatus(prefs.t("Bol raha hoon…", "बोल रहा हूँ…", "Speaking…"))
                                updateMicIcon()
                            }
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        if (utteranceId?.startsWith("last_") == true) ui.post { onSpeechDone() }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        ui.post { speaking = false; if (!listening) setIdle() }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        ui.post { speaking = false; if (!listening) setIdle() }
                    }

                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        ui.post { speaking = false; if (!listening) setIdle() }
                    }
                })
                pendingSpeech?.let {
                    pendingSpeech = null
                    speakPlain(it)
                }
            }
        }
    }

    private fun applyTtsSettings() {
        val t = tts ?: return
        if (!ttsReady) return
        val loc = if (prefs.lang == "hindi") Locale("hi", "IN") else Locale("en", "IN")
        val r = t.setLanguage(loc)
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) t.setLanguage(Locale.ENGLISH)
        t.setSpeechRate(prefs.speechRate)
        t.setPitch(0.92f)
    }

    private fun speak(markdown: String, force: Boolean = false) {
        if (!prefs.autoSpeak && !force) return
        speakPlain(Md.plain(markdown))
    }

    private fun speakPlain(plain: String) {
        if (plain.isBlank()) return
        val t = tts
        if (t == null || !ttsReady) {
            pendingSpeech = plain
            return
        }
        val parts = Md.chunks(plain)
        parts.forEachIndexed { i, part ->
            val id = if (i == parts.lastIndex) "last_${System.nanoTime()}" else "part_${i}_${System.nanoTime()}"
            t.speak(part, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, id)
        }
    }

    private fun stopSpeaking() {
        pendingSpeech = null
        tts?.stop()
        speaking = false
        if (!listening) setIdle()
    }

    private fun onSpeechDone() {
        speaking = false
        if (listening) return
        setIdle()
        if (prefs.conversationMode && lastInputVoice && !isFinishing && hasWindowFocus()) {
            ui.postDelayed({ if (!listening && !speaking) startListening() }, 350)
        }
    }

    // ---------------- UI state ----------------

    private fun setIdle() {
        if (!listening && !speaking) {
            orb.state = OrbView.State.IDLE
            orb.setLevel(0f)
            setStatus(prefs.t("Online • Ready", "ऑनलाइन • तैयार", "Online • Ready"))
        }
        updateMicIcon()
    }

    private fun setStatus(s: String) {
        statusText.text = s
    }

    private fun updateMicIcon() {
        btnMic.setImageResource(if (listening || speaking) R.drawable.ic_stop else R.drawable.ic_mic)
    }

    private fun collapseOrb() {
        if (orbCollapsed) return
        orbCollapsed = true
        hintText.visibility = View.GONE
        animateOrb(dp(200), dp(120))
    }

    private fun expandOrb() {
        if (!orbCollapsed) return
        orbCollapsed = false
        hintText.visibility = View.VISIBLE
        animateOrb(orbBox.height, dp(200))
    }

    private fun animateOrb(from: Int, to: Int) {
        ValueAnimator.ofInt(from, to).apply {
            duration = 350
            addUpdateListener {
                val lp = orbBox.layoutParams
                lp.height = it.animatedValue as Int
                orbBox.layoutParams = lp
            }
            start()
        }
    }

    private fun clearChat() {
        generation++
        stopSpeaking()
        msgList.removeAllViews()
        gemini.clearHistory()
        expandOrb()
        setIdle()
        addJarvis(prefs.t("Sab saaf. Naya topic batao, Sir.", "सब साफ़। नया टॉपिक बताइए।", "All clear. What's next?"), say = false)
    }

    // ---------------- Chat views ----------------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

    private fun color(id: Int) = ContextCompat.getColor(this, id)

    private fun scrollDown() {
        scroll.post { scroll.smoothScrollTo(0, msgList.height) }
    }

    private fun addUser(text: String) {
        collapseOrb()
        val tv = TextView(this).apply {
            this.text = text
            setTextColor(color(R.color.text))
            textSize = 15f
            setBackgroundResource(R.drawable.bg_bubble_user)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            maxWidth = (resources.displayMetrics.widthPixels * 0.78f).toInt()
            setTextIsSelectable(true)
        }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.END
            topMargin = dp(14)
            marginStart = dp(40)
        }
        msgList.addView(tv, lp)
        scrollDown()
    }

    private fun jarvisBubble(): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_bubble_jarvis)
            setPadding(dp(14), dp(10), dp(14), dp(12))
        }
        val tag = TextView(this).apply {
            text = "JARVIS"
            setTextColor(color(R.color.cyan))
            textSize = 10f
            letterSpacing = 0.25f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        box.addView(tag)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(14)
            marginEnd = dp(24)
        }
        msgList.addView(box, lp)
        return box
    }

    private fun bodyText(text: CharSequence) = TextView(this).apply {
        this.text = text
        setTextColor(color(R.color.text))
        textSize = 15f
        setLineSpacing(dp(3).toFloat(), 1f)
        setTextIsSelectable(true)
        setPadding(0, dp(6), 0, 0)
    }

    private fun addJarvis(text: String, say: Boolean = true): LinearLayout {
        val box = jarvisBubble()
        box.addView(bodyText(Md.render(text, color(R.color.cyan))))
        scrollDown()
        if (say) speak(text)
        return box
    }

    private fun smallButton(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label
        setTextColor(color(R.color.cyan))
        textSize = 12f
        gravity = Gravity.CENTER
        setBackgroundResource(R.drawable.bg_small_btn)
        setPadding(dp(12), 0, dp(12), 0)
        setOnClickListener { onClick() }
    }

    private fun addJarvisRich(text: String, sources: List<Source>) {
        setIdle()
        val box = addJarvis(text)
        if (sources.isNotEmpty()) {
            val label = TextView(this).apply {
                this.text = prefs.t("SOURCES", "स्रोत", "SOURCES")
                setTextColor(color(R.color.text3))
                textSize = 10f
                letterSpacing = 0.15f
                setPadding(0, dp(12), 0, dp(6))
            }
            box.addView(label)
            val hs = HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
            }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            sources.forEach { s ->
                val chip = TextView(this).apply {
                    this.text = s.title
                    textSize = 11f
                    setTextColor(color(R.color.text2))
                    setBackgroundResource(R.drawable.bg_source)
                    setPadding(dp(10), dp(5), dp(10), dp(5))
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    maxWidth = dp(170)
                    setOnClickListener { openUrl(s.url) }
                }
                row.addView(chip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) })
            }
            hs.addView(row)
            box.addView(hs)
        }
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val blp = { LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)).apply { marginStart = dp(8) } }
        actions.addView(smallButton(prefs.t("🔊 Suno", "🔊 सुनो", "🔊 Play")) { speak(text, force = true) }, blp())
        actions.addView(smallButton("Copy") {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Jarvis", Md.render(text, 0).toString()))
            Toast.makeText(this, prefs.t("Copy ho gaya", "कॉपी हो गया", "Copied"), Toast.LENGTH_SHORT).show()
        }, blp())
        actions.addView(smallButton("Share") {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Md.render(text, 0).toString())
            try {
                startActivity(Intent.createChooser(send, "Share"))
            } catch (e: ActivityNotFoundException) {
                // ignore
            }
        }, blp())
        box.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
        scrollDown()
    }

    private fun addThinking(label: String): View {
        orb.state = OrbView.State.THINKING
        setStatus(prefs.t("Soch raha hoon…", "सोच रहा हूँ…", "Thinking…"))
        val box = jarvisBubble()
        val tv = TextView(this).apply {
            text = label
            setTextColor(color(R.color.amber))
            textSize = 14f
            setPadding(0, dp(6), 0, 0)
        }
        box.addView(tv)
        scrollDown()
        var dots = 0
        val tick = object : Runnable {
            override fun run() {
                if (box.parent == null) return
                dots = (dots + 1) % 4
                tv.text = label + ".".repeat(dots)
                ui.postDelayed(this, 400)
            }
        }
        ui.postDelayed(tick, 400)
        return box
    }

    private fun addNewsCards(items: List<NewsItem>, label: String) {
        collapseOrb()
        val header = TextView(this).apply {
            text = prefs.t("▍ $label headlines", "▍ $label खबरें", "▍ $label headlines").uppercase(Locale.ROOT)
            setTextColor(color(R.color.cyan))
            textSize = 11f
            letterSpacing = 0.15f
            setPadding(dp(2), dp(18), 0, dp(2))
        }
        msgList.addView(header)
        val explain = prefs.t("Samjhao ›", "समझाओ ›", "Explain ›")
        items.forEachIndexed { i, n ->
            val v = layoutInflater.inflate(R.layout.item_news, msgList, false)
            v.findViewById<TextView>(R.id.num).text = (i + 1).toString()
            v.findViewById<TextView>(R.id.title).text = n.title
            v.findViewById<TextView>(R.id.meta).text =
                listOf(n.source, NewsFetcher.ago(n.time, prefs)).filter { it.isNotBlank() }.joinToString("  •  ")
            val btn = v.findViewById<TextView>(R.id.btnExplain)
            btn.text = explain
            btn.setOnClickListener { explainStory(n) }
            v.setOnClickListener { openUrl(n.link) }
            msgList.addView(v)
        }
        scrollDown()
    }

    private fun showKeyCard() {
        keyTipShown = true
        val box = jarvisBubble()
        box.addView(bodyText(Md.render(prefs.t(
            "**Full power ke liye:** news ko research karke samjhane aur kisi bhi sawal ka taaza jawab dene ke liye ek **FREE Gemini API key** chahiye (Google account se 1 minute).\nBina key ke bhi headlines, alarm, timer, apps, torch sab chalega.",
            "**पूरी ताकत के लिए:** खबरों को रिसर्च करके समझाने के लिए एक **फ्री Gemini API key** चाहिए (Google अकाउंट से 1 मिनट)।\nबिना key के भी हेडलाइंस, अलार्म, टाइमर, ऐप्स सब चलेगा।",
            "**For full power:** a **FREE Gemini API key** lets me research news and answer anything with fresh info (1 minute with a Google account).\nHeadlines, alarms, timers and apps work without it."),
            color(R.color.cyan))))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val lp = { LinearLayout.LayoutParams(0, dp(36), 1f).apply { marginEnd = dp(8) } }
        row.addView(smallButton(prefs.t("1. Free key lo", "1. फ्री key लें", "1. Get free key")) { openUrl(KEY_URL) }, lp())
        row.addView(smallButton(prefs.t("2. Key daalo", "2. Key डालें", "2. Paste key")) { showSettings() }, lp())
        box.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
        scrollDown()
    }

    private fun greet(voice: Boolean) {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val g = when (h) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Hello"
        }
        val name = prefs.userName.ifBlank { "Sir" }
        addJarvis(prefs.t(
            "$g, $name. Jarvis online hai. Aaj ki news, kisi bhi topic pe research, alarm, timer, apps kholna — bas bolo.",
            "$g, $name. जार्विस ऑनलाइन है। आज की खबरें, किसी भी टॉपिक पर रिसर्च, अलार्म, टाइमर, ऐप खोलना — बस बोलिए।",
            "$g, $name. Jarvis is online. News, research, alarms, timers, opening apps — just ask."), say = voice)
        if (prefs.apiKey.isBlank()) showKeyCard()
    }

    private fun showHelp() {
        lastInputVoice = false
        addJarvis(prefs.t(
            "Main ye sab kar sakta hoon, Sir:\n" +
                "- **News:** \"aaj ki news\", \"tech news\", \"cricket ki khabar\"\n" +
                "- **Research:** kuch bhi poocho — \"sensex aaj kyu gira?\"\n" +
                "- **Alarm / Timer:** \"subah 6:30 ka alarm\", \"10 minute ka timer\"\n" +
                "- **Apps:** \"Instagram kholo\", \"YouTube pe lofi songs chalao\"\n" +
                "- **Phone:** \"torch on\", \"volume 50\", \"battery kitni hai\", \"papa ko call karo\"\n" +
                "- **Time / Date:** \"kitne baje hain\", \"aaj kya date hai\"\n" +
                "Orb tap karke bolo. App icon ko long-press karoge to shortcuts bhi milenge.",
            "मैं ये सब कर सकता हूँ:\n" +
                "- **खबरें:** \"आज की खबरें\", \"टेक न्यूज़\"\n" +
                "- **रिसर्च:** कुछ भी पूछिए\n" +
                "- **अलार्म / टाइमर:** \"सुबह 6:30 का अलार्म\", \"10 मिनट का टाइमर\"\n" +
                "- **ऐप्स:** \"YouTube खोलो\"\n" +
                "- **फ़ोन:** \"टॉर्च ऑन\", \"बैटरी कितनी है\"\n" +
                "ऑर्ब टैप करके बोलिए।",
            "Here's what I can do:\n" +
                "- **News:** \"today's news\", \"tech news\", \"cricket news\"\n" +
                "- **Research:** ask anything — \"why did the Sensex fall today?\"\n" +
                "- **Alarm / Timer:** \"alarm at 6:30 am\", \"timer for 10 minutes\"\n" +
                "- **Apps:** \"open Instagram\", \"YouTube pe lofi songs\"\n" +
                "- **Phone:** \"torch on\", \"volume 50\", \"battery\", \"call papa\"\n" +
                "Tap the orb and speak. Long-press the app icon for shortcuts."), say = false)
    }

    private fun buildChips() {
        val row = findViewById<LinearLayout>(R.id.chipRow)
        row.removeAllViews()
        val chips = listOf(
            "🔥 " + prefs.t("Top News", "टॉप खबरें", "Top News") to { chipNews(null, prefs.t("Top", "टॉप", "Top")) },
            "🇮🇳 India" to { chipNews("NATION", "India") },
            "🌍 World" to { chipNews("WORLD", "World") },
            "💻 Tech" to { chipNews("TECHNOLOGY", "Tech") },
            "💰 Business" to { chipNews("BUSINESS", "Business") },
            "🏏 Sports" to { chipNews("SPORTS", "Sports") },
            "🎬 Entertainment" to { chipNews("ENTERTAINMENT", "Entertainment") },
            "🔬 Science" to { chipNews("SCIENCE", "Science") },
            "❓ " + prefs.t("Kya kar sakte ho?", "क्या कर सकते हो?", "What can you do?") to { showHelp() }
        )
        chips.forEach { (label, action) ->
            val tv = TextView(this, null, 0, R.style.Chip).apply {
                text = label
                setOnClickListener { action() }
            }
            row.addView(tv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply { marginEnd = dp(8) })
        }
    }

    private fun chipNews(topic: String?, label: String) {
        lastInputVoice = false
        addUser("$label news")
        runNews(topic, null, label)
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Browser nahi mila", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------------- Settings ----------------

    private fun showSettings() {
        val v = layoutInflater.inflate(R.layout.dialog_settings, null)
        val etName = v.findViewById<EditText>(R.id.etName)
        val etKey = v.findViewById<EditText>(R.id.etKey)
        val etModel = v.findViewById<EditText>(R.id.etModel)
        val rg = v.findViewById<RadioGroup>(R.id.rgLang)
        val swSpeak = v.findViewById<MaterialSwitch>(R.id.swSpeak)
        val swConvo = v.findViewById<MaterialSwitch>(R.id.swConvo)
        val swGreet = v.findViewById<MaterialSwitch>(R.id.swGreet)
        val tvRate = v.findViewById<TextView>(R.id.tvRate)
        val seek = v.findViewById<SeekBar>(R.id.seekRate)

        etName.setText(prefs.userName)
        etKey.setText(prefs.apiKey)
        etModel.setText(prefs.model)
        rg.check(when (prefs.lang) {
            "hindi" -> R.id.rbHindi
            "english" -> R.id.rbEnglish
            else -> R.id.rbHinglish
        })
        swSpeak.isChecked = prefs.autoSpeak
        swConvo.isChecked = prefs.conversationMode
        swGreet.isChecked = prefs.greetOnOpen

        fun rateOf(progress: Int) = 0.5f + progress / 100f
        fun showRate(progress: Int) {
            tvRate.text = String.format(Locale.ENGLISH, "BOLNE KI SPEED  •  %.1fx", rateOf(progress))
        }
        seek.progress = ((prefs.speechRate - 0.5f) * 100).roundToInt().coerceIn(0, 100)
        showRate(seek.progress)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) = showRate(progress)
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        v.findViewById<View>(R.id.btnGetKey).setOnClickListener { openUrl(KEY_URL) }

        MaterialAlertDialogBuilder(this)
            .setTitle("Jarvis Settings")
            .setView(v)
            .setPositiveButton("Save") { _, _ ->
                val hadKey = prefs.apiKey.isNotBlank()
                val oldLang = prefs.lang
                prefs.userName = etName.text.toString().trim().ifBlank { "Sir" }
                prefs.apiKey = etKey.text.toString().replace(Regex("\\s"), "")
                prefs.model = etModel.text.toString().trim().ifBlank { GeminiClient.DEFAULT_MODEL }
                prefs.lang = when (rg.checkedRadioButtonId) {
                    R.id.rbHindi -> "hindi"
                    R.id.rbEnglish -> "english"
                    else -> "hinglish"
                }
                prefs.autoSpeak = swSpeak.isChecked
                prefs.conversationMode = swConvo.isChecked
                prefs.greetOnOpen = swGreet.isChecked
                prefs.speechRate = rateOf(seek.progress)
                gemini.lastWorkingModel = null
                applyTtsSettings()
                if (oldLang != prefs.lang) {
                    buildChips()
                    hintText.text = prefs.t("Orb ko tap karo aur bolo", "ऑर्ब को टैप करें और बोलें", "Tap the orb and speak")
                    input.hint = prefs.t("Kuch bhi poocho ya bolo…", "कुछ भी पूछिए…", "Ask me anything…")
                }
                setIdle()
                val msg = if (!hadKey && prefs.apiKey.isNotBlank()) prefs.t(
                    "Key mil gayi. Ab main full power mein hoon, Sir — \"aaj ki news\" bol ke dekho.",
                    "Key मिल गई। अब मैं पूरी ताकत में हूँ — \"आज की खबरें\" बोलकर देखिए।",
                    "Key saved. I'm at full power now — try \"today's news\".")
                else prefs.t("Settings save ho gayi.", "सेटिंग्स सेव हो गईं।", "Settings saved.")
                addJarvis(msg)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
