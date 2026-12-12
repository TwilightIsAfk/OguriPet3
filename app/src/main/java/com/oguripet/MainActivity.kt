package com.oguripet
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.*
import java.io.File

class MainActivity : Activity() {
  private lateinit var box: LinearLayout
  private lateinit var status: TextView

  override fun onCreate(b: Bundle?) { super.onCreate(b); build() }

  override fun onRestart() { super.onRestart(); build() }
  private fun restart() { if (OverlayService.pet != null) startForegroundService(Intent(this, OverlayService::class.java)) }
  private fun label(s: String) = TextView(this).apply { text = s; textSize = 15f; setPadding(0, 24, 0, 8) }.also { box.addView(it) }
  private fun button(s: String, f: () -> Unit) = box.addView(Button(this).apply { text = s; setOnClickListener { f() } })
  private fun toggle(s: String, key: String, def: Boolean, f: (Boolean) -> Unit = {}) = box.addView(Switch(this).apply {
    text = s; isChecked = prefs.getBoolean(key, def)
    setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean(key, v).apply(); f(v) }
  })
  private fun slider(s: String, key: String, def: Int, lo: Int, hi: Int, done: () -> Unit = {}) {
    label(s)
    box.addView(SeekBar(this).apply {
      min = lo; max = hi; progress = prefs.getInt(key, def)
      setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(x: SeekBar, v: Int, u: Boolean) { prefs.edit().putInt(key, v).apply() }
        override fun onStartTrackingTouch(x: SeekBar) {}
        override fun onStopTrackingTouch(x: SeekBar) { done() }
      })
    })
  }
  private fun build() {
    box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 24, 40, 40) }
    setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(box) })
    label("OguriPet · $charName" + if (charId.isEmpty()) " · 自由" else "")
    button(t("Adicionar / trocar personagem", "Add / switch character")) { startActivity(Intent(this, CharacterActivity::class.java)) }
    button(t("Mostrar Oguri flutuante", "Show floating Oguri")) {
      if (!Settings.canDrawOverlays(this)) startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
      else {
        requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 3)
        startForegroundService(Intent(this, OverlayService::class.java))
      }
    }
    label(t("Toque duplo: escrever. Segurar: falar.", "Double tap: type. Hold: talk."))
    button(t("Ver histórico", "View history")) {
      val h = History.all(this)
      val s = (0 until h.length()).joinToString("\n\n") { val m = h.getJSONObject(it); (if (m.getString("r") == "user") "> " else "$charName: ") + m.getString("t") }
      android.app.AlertDialog.Builder(this).setMessage(s.ifEmpty { "-" }).setPositiveButton("OK", null).show()
    }
    button(t("Testar voz (com ela na tela)", "Test voice (with pet on screen)")) { OverlayService.testVoice() }
    button(t("Instalar voz japonesa", "Install Japanese voice")) {
      runCatching { startActivity(Intent(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) }
    }
    button(t("Ler texto de um print", "Read text from a screenshot")) {
      if (prefs.getBoolean("screen", false)) startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), 2)
      else Toast.makeText(this, t("Ative a análise de tela abaixo.", "Enable screen analysis below."), Toast.LENGTH_LONG).show()
    }
    button("Idioma / Language: " + lang.uppercase()) { prefs.edit().putString("lang", if (lang == "pt") "en" else "pt").apply(); build() }
    button(t("Selecionar modelo GGUF", "Select GGUF model")) {
      startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE), 1)
    }
    status = label(t("Modelo: ", "Model: ") + (prefs.getString("name", null) ?: t("Qwen3-1.7B (incluído)", "Qwen3-1.7B (bundled)")))
    button(t("Carregar e ver informações do modelo", "Load and show model info")) {
      status.text = t("Carregando…", "Loading…")
      Llm.worker.execute {
        if (!Llm.loaded) Llm.loaded = ensureModel() && Llm.load(modelFile.path.toByteArray())
        val s = if (Llm.loaded) String(Llm.info()) + " | ${modelFile.length() / 1048576} MB" else t("Não foi possível carregar", "Could not load")
        runOnUiThread { status.text = s }
      }
    }
    slider(t("Volume da voz", "Voice volume"), "volume", 80, 0, 100)
    slider(t("Velocidade da voz", "Voice speed"), key("rate"), 90, 50, 200)
    slider(t("Tom da voz", "Voice pitch"), key("pitch"), 100, 50, 150)
    slider(t("Tempo do balão (3 a 60 segundos)", "Bubble time (3 to 60 seconds)"), "bubble", 12, 3, 60)
    slider(t("Tamanho na tela", "Size on screen"), "size", 130, 80, 260) { OverlayService.refresh() }
    toggle(t("Microfone", "Microphone"), "mic", false) { if (it) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 4) else restart() }
    toggle(t("Reconhecimento de voz online (o áudio pode sair do aparelho)", "Online speech recognition (audio may leave the device)"), "online", false)
    toggle(t("Chamar pelo nome “Oguri” (microfone sempre ligado)", "Wake on “Oguri” (microphone always on)"), "wake", false) {
      if (it) { prefs.edit().putBoolean("mic", true).apply(); requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 4) }
      else restart()
      build()
    }
    toggle(t("Voz japonesa (desligada responde mais rápido)", "Japanese voice (off replies faster)"), "voice", true)
    toggle(t("Análise de tela (texto de um print que você escolher)", "Screen analysis (text from a screenshot you pick)"), "screen", false)
    toggle(t("Usar memória persistente", "Use persistent memory"), "memOn", true)
    val memory = EditText(this).apply { setText(prefs.getString(key("memory"), "")); minLines = 3 }
    box.addView(memory)
    button(t("Salvar memória", "Save memory")) { prefs.edit().putString(key("memory"), memory.text.toString()).apply() }
    button(t("Apagar histórico", "Clear history")) {
      android.app.AlertDialog.Builder(this).setMessage(t("Apagar todo o histórico?", "Delete all history?"))
        .setPositiveButton("OK") { _, _ -> History.clear(this) }.setNegativeButton(android.R.string.cancel, null).show()
    }
  }
  override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) {
    if (code != 4) return
    if (r.firstOrNull() != PackageManager.PERMISSION_GRANTED) { prefs.edit().putBoolean("mic", false).putBoolean("wake", false).apply(); build() }
    else if (OverlayService.pet != null) startForegroundService(Intent(this, OverlayService::class.java))
  }
  override fun onActivityResult(code: Int, result: Int, data: Intent?) {
    val uri = data?.data ?: return
    if (result != RESULT_OK) return
    if (code == 2) {
      com.google.mlkit.vision.text.TextRecognition.getClient(com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS)
        .process(com.google.mlkit.vision.common.InputImage.fromFilePath(this, uri))
        .addOnSuccessListener { Llm.screen = it.text; Toast.makeText(this, t("Texto lido. Agora pergunte a ela.", "Text read. Now ask."), Toast.LENGTH_LONG).show() }
      return
    }
    if (code != 1) return
    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    var name = "model.gguf"; var size = 0L
    contentResolver.query(uri, null, null, null, null)?.use {
      if (it.moveToFirst()) {
        name = it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
        size = it.getLong(it.getColumnIndexOrThrow(OpenableColumns.SIZE))
      }
    }
    if (size > filesDir.usableSpace) { status.text = t("Espaço insuficiente", "Not enough space"); return }
    status.text = t("Copiando o modelo, não feche o app…", "Copying the model, keep the app open…")
    val app = applicationContext
    Llm.worker.execute {
      val tmp = File(app.filesDir, "model.tmp")
      val ok = runCatching {
        app.contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it, 1 shl 20) } }
        val magic = ByteArray(4); tmp.inputStream().use { it.read(magic) }
        check(String(magic) == "GGUF")
        check(tmp.renameTo(app.modelFile))
      }.isSuccess
      if (ok) { app.prefs.edit().putString("name", name).putString("uri", uri.toString()).apply(); Llm.loaded = false } else tmp.delete()
      runOnUiThread { status.text = if (ok) "OK: $name" else t("Arquivo inválido ou erro na cópia", "Invalid file or copy error") }
    }
  }
}
