package com.oguripet
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.*
import java.io.File
import java.io.Reader
import java.net.HttpURLConnection
import java.net.URL

private const val MAX = 2000
private fun Reader.head(): String = use { r ->
  val b = CharArray(MAX + 1); var n = 0
  while (n < b.size) { val k = r.read(b, n, b.size - n); if (k < 0) break; n += k }
  String(b, 0, n)
}

class CharacterActivity : Activity() {
  private val picked = mutableMapOf<Int, Uri>()
  private val buttons = mutableMapOf<Int, Button>()
  private lateinit var name: EditText
  private lateinit var link: EditText
  private lateinit var box: LinearLayout

  override fun onCreate(b: Bundle?) { super.onCreate(b); build() }
  private fun button(s: String, f: () -> Unit) = Button(this).apply { text = s; setOnClickListener { f() }; box.addView(this) }
  private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
  private fun build() {
    picked.clear()
    box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 24, 40, 40) }
    setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(box) })
    name = EditText(this).apply { hint = t("Nome (repita um nome para atualizar)", "Name (reuse a name to update)") }
    box.addView(name)
    listOf(1 to t("Imagem “Parado”", "“Idle” image"), 2 to t("Imagem “Falando”", "“Talking” image"),
      3 to t("Personalidade (arquivo .txt)", "Personality (.txt file)")).forEach { (code, label) ->
      buttons[code] = button(label) {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType(if (code == 3) "text/*" else "image/*")
          .addCategory(Intent.CATEGORY_OPENABLE), code)
      }
    }
    link = EditText(this).apply { hint = t("ou link https de um texto", "or https link to a text") }
    box.addView(link)
    button(t("Salvar personagem", "Save character")) { save() }
    box.addView(TextView(this).apply { text = t("Toque para usar; segure para apagar.", "Tap to use; long press to delete.") })
    button("Oguri Cap") { use("") }
    File(filesDir, "chars").listFiles()?.forEach { dir ->
      val label = File(dir, "name").takeIf { it.exists() }?.readText() ?: return@forEach
      button(label) { use(dir.name) }.setOnLongClickListener {
        AlertDialog.Builder(this).setMessage(t("Apagar $label?", "Delete $label?"))
          .setPositiveButton("OK") { _, _ ->
            dir.deleteRecursively(); File(filesDir, "history_${dir.name}.json").delete()
            val e = prefs.edit()
            listOf("memory", "pitch", "rate").forEach { e.remove("${it}_${dir.name}") }
            e.apply()
            if (charId == dir.name) use("") else build()
          }.setNegativeButton(android.R.string.cancel, null).show()
        true
      }
    }
  }
  private fun use(id: String) {
    prefs.edit().putString("char", id).apply(); OverlayService.refresh(); toast("OK: $charName"); finish()
  }
  override fun onActivityResult(code: Int, result: Int, data: Intent?) {
    val uri = data?.data ?: return
    if (result != RESULT_OK) return
    picked[code] = uri
    buttons[code]?.let { if (!it.text.startsWith("✓")) it.text = "✓ ${it.text}" }
  }
  private fun save() {
    val label = name.text.toString().trim()
    if (label.isEmpty()) return toast(t("Digite um nome.", "Type a name."))
    val id = "c" + label.lowercase().hashCode().toUInt()
    val dir = File(filesDir, "chars/$id")
    if (!dir.exists() && (1 !in picked || 2 !in picked)) return toast(t("Escolha as duas imagens.", "Pick both images."))
    val url = link.text.toString().trim()
    val files = picked.toMap()
    toast(t("Salvando…", "Saving…"))
    Thread {
      val result = runCatching {
        // Fetch the text first so a bad link leaves the saved character untouched.
        val persona = if (url.isNotEmpty()) {
          require(url.startsWith("https://"))
          val con = URL(url).openConnection() as HttpURLConnection
          con.connectTimeout = 15000; con.readTimeout = 15000
          check(con.responseCode == 200 && !(con.contentType ?: "").contains("html"))
          con.inputStream.bufferedReader().head()
        } else files[3]?.let { contentResolver.openInputStream(it)!!.bufferedReader().head() }
        dir.mkdirs()
        listOf(1 to "idle", 2 to "talk").forEach { (code, file) ->
          files[code]?.let { u -> contentResolver.openInputStream(u)!!.use { i -> File(dir, file).outputStream().use { i.copyTo(it) } } }
        }
        persona?.let { File(dir, "persona.txt").writeText(it.take(MAX)) }
        File(dir, "name").writeText(label)
        (persona?.length ?: 0) > MAX
      }
      runOnUiThread {
        result.onSuccess { cut ->
          if (cut) Toast.makeText(applicationContext, t("Texto cortado em 2000 caracteres.", "Text cut at 2000 characters."), Toast.LENGTH_LONG).show()
          use(id)
        }.onFailure { toast(t("Falhou. Confira os arquivos ou o link (https, texto puro).", "Failed. Check the files or link (https, plain text).")) }
      }
    }.start()
  }
}
