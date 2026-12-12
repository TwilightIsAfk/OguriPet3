package com.oguripet
import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.provider.Settings
import android.speech.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.*
import android.view.WindowManager.LayoutParams
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import java.util.Locale

class OverlayService : Service() {
  companion object {
    var pet: ImageView? = null
    private var instance: OverlayService? = null
    fun refresh() { instance?.update() }
    fun testVoice() { instance?.run { val s = "こんにちは、トレーナー。お腹がすいたな。"; bubble(s); speak(s) } }
  }
  private val handler = Handler(Looper.getMainLooper())
  private val wm by lazy { getSystemService(WindowManager::class.java) }
  private lateinit var at: LayoutParams
  private var balloon: TextView? = null
  private var box: EditText? = null
  private var ear: SpeechRecognizer? = null
  private var tts: TextToSpeech? = null
  private var voiceReady = false
  private var micAllowed = false
  private var asking = false
  private var busy = false
  private val wake = Runnable { listen(false) }
  private val hide = object : Runnable {
    override fun run() { if (tts?.isSpeaking == true) handler.postDelayed(this, 1000) else removeBalloon() }
  }
  private val unload = Runnable { Llm.worker.execute { Llm.unload(); Llm.loaded = false } }

  override fun onBind(i: Intent?) = null
  override fun onCreate() { super.onCreate(); instance = this; initVoice() }
  override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
    val nm = getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel("pet", "OguriPet", NotificationManager.IMPORTANCE_LOW))
    val stop = PendingIntent.getService(this, 1, Intent(this, OverlayService::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)
    val n = Notification.Builder(this, "pet").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("OguriPet")
      .addAction(Notification.Action.Builder(null, t("Fechar", "Close"), stop).build()).build()
    val base = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
    micAllowed = prefs.getBoolean("mic", false) && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    if (micAllowed) micAllowed = runCatching { startForeground(1, n, base or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) }.isSuccess
    if (!micAllowed) { if (base != 0) startForeground(1, n, base) else startForeground(1, n) }
    if (i?.action == "stop" || !Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
    if (pet == null) show()
    resume()
    return START_STICKY
  }

  private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
  private fun size() = dp(prefs.getInt("size", 130))
  private fun show() {
    at = LayoutParams(size(), size(), LayoutParams.TYPE_APPLICATION_OVERLAY, LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
    at.gravity = Gravity.TOP or Gravity.START; at.x = 40; at.y = 300
    val v = ImageView(this).apply { chibi(false) }
    val taps = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
      override fun onDoubleTap(e: MotionEvent): Boolean {
        if (box == null) showBox(true) else closeBox()
        return true
      }
      override fun onLongPress(e: MotionEvent) = listen(true)
    })
    var dx = 0f; var dy = 0f
    v.setOnTouchListener { _, e ->
      taps.onTouchEvent(e)
      if (e.action == MotionEvent.ACTION_DOWN) { dx = at.x - e.rawX; dy = at.y - e.rawY }
      if (e.action == MotionEvent.ACTION_MOVE) { at.x = (dx + e.rawX).toInt(); at.y = (dy + e.rawY).toInt(); wm.updateViewLayout(v, at); follow() }
      true
    }
    wm.addView(v, at); pet = v
  }
  private fun update() {
    val v = pet ?: return
    v.chibi(false); at.width = size(); at.height = size(); wm.updateViewLayout(v, at); follow()
  }

  private fun style(v: TextView) {
    v.textSize = 14f; v.setTextColor(Color.BLACK); v.setHintTextColor(Color.GRAY)
    v.setPadding(dp(12), dp(8), dp(12), dp(8))
    v.background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(16).toFloat() }
  }
  private fun place(v: View, above: Boolean) {
    val lp = v.layoutParams as LayoutParams
    val screen = resources.displayMetrics
    lp.x = (at.x + at.width / 2 - v.width / 2).coerceIn(0, maxOf(0, screen.widthPixels - v.width))
    // The input box stays in the upper half so the keyboard does not cover it.
    lp.y = if (above) maxOf(0, at.y - v.height) else (at.y + at.height).coerceIn(0, screen.heightPixels * 45 / 100)
    wm.updateViewLayout(v, lp)
  }
  private fun follow() { balloon?.let { place(it, true) }; box?.let { place(it, false) } }
  private fun add(v: View, width: Int, flags: Int, alpha: Float, above: Boolean) {
    val lp = LayoutParams(width, -2, LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT)
    lp.gravity = Gravity.TOP or Gravity.START; lp.alpha = alpha
    wm.addView(v, lp); v.post { if (v.isAttachedToWindow) place(v, above) }
  }
  private fun bubble(s: String) {
    removeBalloon()
    if (pet == null) return
    val v = TextView(this).apply { text = s.take(300); maxWidth = dp(240); style(this) }
    add(v, -2, LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE, 0.8f, true); balloon = v
    handler.postDelayed(hide, prefs.getInt("bubble", 12) * 1000L)
  }
  private fun removeBalloon() {
    handler.removeCallbacks(hide)
    balloon?.let { wm.removeView(it) }; balloon = null
  }
  private fun showBox(typing: Boolean) {
    closeBox()
    if (typing) { asking = false; ear?.destroy(); ear = null; handler.removeCallbacks(wake) }
    val v = EditText(this).apply {
      style(this); hint = t("Mensagem", "Message")
      inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
      imeOptions = EditorInfo.IME_ACTION_SEND
      setOnEditorActionListener { view, action, _ ->
        if (action == EditorInfo.IME_ACTION_SEND) { val q = view.text.toString(); closeBox(); ask(q); resume(); true } else false
      }
    }
    add(v, dp(250), if (typing) LayoutParams.FLAG_NOT_TOUCH_MODAL else LayoutParams.FLAG_NOT_FOCUSABLE, 1f, false); box = v
    if (typing) v.postDelayed({ v.requestFocus(); getSystemService(InputMethodManager::class.java).showSoftInput(v, 0) }, 250)
  }
  private fun closeBox() {
    box?.let { getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0); wm.removeView(it) }
    box = null
  }

  private fun ask(text: String) {
    val q = text.trim()
    if (q.isEmpty()) return
    if (q.startsWith("/lembrar ") || q.startsWith("/remember ")) {
      prefs.edit().putString(key("memory"), prefs.getString(key("memory"), "") + q.substringAfter(' ') + "\n").apply()
      return bubble(t("Vou lembrar.", "I'll remember."))
    }
    if (busy) return bubble(t("Ainda estou pensando…", "I'm still thinking…"))
    busy = true; handler.removeCallbacks(unload)
    val id = charId
    History.add(this, "user", q)
    bubble("…")
    Llm.worker.execute {
      val r = runCatching { Llm.reply(applicationContext) }.getOrNull()
      if (r != null) History.add(applicationContext, "assistant", r.first, id)
      handler.post {
        busy = false; handler.postDelayed(unload, 300_000)
        if (r == null) bubble(t("Não consegui responder. Confira o modelo.", "I couldn't answer. Check the model."))
        else { bubble(r.first); speak(r.second) }
      }
    }
  }

  private fun initVoice() {
    tts = TextToSpeech(this) { status ->
      val v = tts ?: return@TextToSpeech
      if (status != TextToSpeech.SUCCESS || v.isLanguageAvailable(Locale.JAPAN) < 0) return@TextToSpeech
      v.setLanguage(Locale.JAPAN)
      v.voices?.firstOrNull { it.locale.language == "ja" && !it.isNetworkConnectionRequired && "notInstalled" !in it.features }?.let { v.voice = it }
      v.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
        override fun onStart(id: String?) = face(true)
        override fun onDone(id: String?) = face(false)
        @Deprecated("Deprecated in Java") override fun onError(id: String?) = face(false)
        override fun onStop(id: String?, interrupted: Boolean) = face(false)
      })
      voiceReady = true
    }
  }
  private fun face(talking: Boolean) { handler.post { pet?.chibi(talking) } }
  private fun speak(ja: String) {
    if (!prefs.getBoolean("voice", true) || ja.isEmpty()) return
    if (!voiceReady) {
      tts?.shutdown(); initVoice()
      Toast.makeText(this, t("Voz japonesa indisponível. Instale em Ajustes e tente de novo.", "Japanese voice unavailable. Install it in Settings and retry."), Toast.LENGTH_LONG).show()
      return
    }
    tts?.setSpeechRate(prefs.getInt(key("rate"), 90) / 100f); tts?.setPitch(prefs.getInt(key("pitch"), 100) / 100f)
    val p = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, prefs.getInt("volume", 80) / 100f) }
    tts?.speak(ja, TextToSpeech.QUEUE_FLUSH, p, "r")
  }

  private fun resume(delay: Long = 1200) {
    asking = false; handler.removeCallbacks(wake)
    if (micAllowed && prefs.getBoolean("wake", false)) handler.postDelayed(wake, delay)
  }
  /** question = false waits for the character's name; true records what the person says to them. */
  private fun listen(question: Boolean) {
    handler.removeCallbacks(wake); ear?.destroy(); ear = null
    if (!micAllowed) {
      if (question) bubble(t("Ative o microfone em Ajustes e toque em Mostrar de novo.", "Enable the microphone in Settings, then tap Show again."))
      return
    }
    if (!question && (box != null || busy || tts?.isSpeaking == true)) return resume()
    val online = prefs.getBoolean("online", false)
    if (!online && !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
      if (question) bubble(t("Sem reconhecimento offline. Ative o reconhecimento online em Ajustes.", "No offline recognition. Enable online recognition in Settings."))
      return
    }
    asking = question
    if (question) { tts?.stop(); closeBox(); bubble(t("Estou ouvindo.", "I'm listening.")) }
    val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
      .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
      .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (lang == "pt") "pt-BR" else "en-US")
      .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
    val r = if (online) SpeechRecognizer.createSpeechRecognizer(this) else SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
    ear = r
    r.setRecognitionListener(object : Ears() {
      override fun onPartialResults(p: Bundle?) {
        val s = p?.heard() ?: return
        if (asking && s.isNotEmpty()) { if (box == null) showBox(false); box?.setText(s) }
      }
      override fun onResults(results: Bundle) {
        val said = results.heard().orEmpty()
        if (asking) { closeBox(); ask(said); resume(); return }
        val name = if (charId.isEmpty()) "(?:o ?g[uo]r[iey]|hoguri)" else Regex.escape(charName.substringBefore(' '))
        val m = Regex(name, RegexOption.IGNORE_CASE).find(said) ?: return resume()
        val rest = said.substring(m.range.last + 1).trim(' ', ',', '.', '!', '?')
        if (rest.length > 2) { ask(rest); resume() } else listen(true)
      }
      override fun onError(error: Int) {
        val silence = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
        if (!online && Build.VERSION.SDK_INT >= 33 && (error == 12 || error == 13)) {
          r.triggerModelDownload(request)
          bubble(t("Falta o idioma offline. Pedi o download; tente daqui a pouco.", "Offline language missing. Download requested; try again soon."))
        } else if (asking) {
          closeBox(); bubble(if (silence) t("Não ouvi nada.", "I didn't hear anything.") else t("Erro no microfone: $error", "Microphone error: $error"))
        }
        resume(if (silence) 1200 else 15000)
      }
    })
    r.startListening(request)
  }
  override fun onDestroy() {
    handler.removeCallbacksAndMessages(null); ear?.destroy(); tts?.shutdown(); instance = null
    removeBalloon(); closeBox(); pet?.let { wm.removeView(it) }; pet = null
    unload.run()
  }
}
