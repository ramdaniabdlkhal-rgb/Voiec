package com.voice.agent
import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.*
import android.view.*
import android.view.accessibility.*
import android.widget.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.*
import java.util.concurrent.*

class AgentService : AccessibilityService() {
  companion object { var instance: AgentService? = null }
  private val ui = Handler(Looper.getMainLooper())
  @Volatile private var running = false
  private var panel: View? = null
  private val http = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .writeTimeout(20, TimeUnit.SECONDS)
    .build()
  private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
  private val danger = Regex("إرسال|أرسل|حذف|شراء|دفع|تحويل|send|delete|buy|pay|transfer", RegexOption.IGNORE_CASE)

  override fun onServiceConnected() { instance = this }
  override fun onDestroy() { instance = null; running = false; super.onDestroy() }
  override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
  override fun onInterrupt() { running = false }

  fun run(cmd: String) {
    if (running) return
    running = true
    Thread {
      val history = StringBuilder()
      var result = "توقفت"
      try {
        for (step in 1..15) {
          if (!running) break
          show("أنفّذ: $cmd")
          Thread.sleep(1500)
          val nodes = mutableListOf<AccessibilityNodeInfo>()
          val screen = StringBuilder()
          read(rootInActiveWindow, nodes, screen)
          val a = plan(cmd, screen, nodes)
          if (!running) break
          val action = a.getString("action")
          val say = a.optString("say")
          if (action == "done") { result = say; break }
          val node = nodes.getOrNull(a.optInt("id", -1))
          val label = "${node?.text ?: ""} ${node?.contentDescription ?: ""}"
          if ((a.optBoolean("risky") || danger.containsMatchIn(label)) && !confirm(say)) break
          if (!running) break
          val ok = act(action, node, a.optString("text"))
          if (ok && action in listOf("open", "back", "home", "scroll")) {
            result = say
            break
          }
          history.append("$say (${if (ok) "تم" else "فشل"})\n")
        }
      } catch (e: Exception) {
        val detail = e.message.orEmpty()
        result = if (Regex("\\b404\\b").containsMatchIn(detail)) {
          "الخدمة المطلوبة غير متاحة حالياً. تحقق من الإعدادات."
        } else {
          "خطأ: ${detail.ifBlank { "تعذر تنفيذ الأمر" }}"
        }
      }
      running = false
      ui.post { hide(); Toast.makeText(this, result, Toast.LENGTH_LONG).show() }
    }.start()
  }

  private fun read(n: AccessibilityNodeInfo?, list: MutableList<AccessibilityNodeInfo>, out: StringBuilder) {
    if (n == null || list.size >= 100) return
    val t = if (n.isPassword) "(كلمة سر)" else "${n.text ?: ""} ${n.contentDescription ?: ""}".trim().take(80)
    if (n.isVisibleToUser && (t.isNotEmpty() || n.isClickable || n.isEditable || n.isScrollable)) {
      out.append("${list.size}: $t${if (n.isClickable) " [زر]" else ""}${if (n.isEditable) " [حقل]" else ""}${if (n.isScrollable) " [قائمة]" else ""}\n")
      list.add(n)
    }
    for (i in 0 until n.childCount) read(n.getChild(i), list, out)
  }

  private fun act(action: String, node: AccessibilityNodeInfo?, text: String): Boolean = when (action) {
    "tap" -> generateSequence(node) { it.parent }.firstOrNull { it.isClickable }?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    "type" -> node?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }) == true
    "scroll" -> node?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) == true
    "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
    "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
    "open" -> open(text)
    else -> false
  }

  private fun open(name: String): Boolean {
    val apps = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
    val app = apps.firstOrNull { it.loadLabel(packageManager).contains(name, true) } ?: return false
    val i = packageManager.getLaunchIntentForPackage(app.activityInfo.packageName) ?: return false
    startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    return true
  }

  private fun plan(cmd: String, screen: StringBuilder, nodes: MutableList<AccessibilityNodeInfo>): JSONObject {
    val command = cmd.lowercase()
      .replace("إفتح", "افتح")
      .replace("إلى", "")
      .trim()

    if (Regex("افتح|فتح|شغل|ابدا|ابدأ").containsMatchIn(command)) {
      val name = command
        .replace(Regex("افتح|فتح|شغل|ابدا|ابدأ"), "")
        .replace(Regex("تطبيق|برنامج"), "")
        .trim()
      if (name.isNotBlank()) {
        return JSONObject().put("action", "open").put("text", name).put("say", "فتح $name")
      }
    }
    if (Regex("رجوع|ارجع|السابق|back").containsMatchIn(command))
      return JSONObject().put("action", "back").put("say", "الرجوع للخلف")
    if (Regex("الشاشة الرئيسية|الرئيسية|home").containsMatchIn(command))
      return JSONObject().put("action", "home").put("say", "الانتقال للشاشة الرئيسية")
    if (Regex("مرر|تمرير|انزل|اصعد|scroll").containsMatchIn(command))
      return JSONObject().put("action", "scroll").put("say", "تمرير الشاشة")

    val typeMatch = Regex("(اكتب|أكتب|كتابة)\\s*(.*)").find(command)
    if (typeMatch != null) {
      val text = typeMatch.groupValues[2].trim()
      val target = nodes.firstOrNull { it.isEditable }
      if (target != null && text.isNotBlank())
        return JSONObject().put("action", "type").put("id", nodes.indexOf(target)).put("text", text).put("say", "كتابة النص")
    }

    val tapMatch = Regex("(اضغط|انقر|اضغطي|اضغط على|انقر على)\\s*(.*)").find(command)
    val tapTarget = if (tapMatch != null) tapMatch.groupValues[2].trim() else ""
    val labelQuery = tapTarget.ifBlank {
      Regex("(اضغط|انقر).*?([^\\u0600-\\u06FF\\s]+.*)").find(command)?.groupValues?.get(2)?.trim().orEmpty()
    }
    if (labelQuery.isNotBlank()) {
      val target = nodes.firstOrNull {
        val label = "${it.text ?: ""} ${it.contentDescription ?: ""}".trim()
        it.isClickable && label.contains(labelQuery, ignoreCase = true)
      }
      if (target != null)
        return JSONObject().put("action", "tap").put("id", nodes.indexOf(target)).put("say", "النقر على $labelQuery")
    }

    val known = nodes.firstOrNull { node ->
      val label = "${node.text ?: ""} ${node.contentDescription ?: ""}".trim()
      label.isNotBlank() && command.contains(label, ignoreCase = true)
    }
    if (known != null)
      return JSONObject().put("action", "tap").put("id", nodes.indexOf(known)).put("say", "النقر على العنصر")

    val ai = planWithFreeAI(cmd, screen)
    if (ai != null) {
      val action = ai.optString("action")
      val id = ai.optInt("id", -1)
      if (action in listOf("tap", "type") && id in nodes.indices) return ai
      if (action in listOf("back", "home", "scroll", "open", "done")) return ai
    }
    return JSONObject().put("action", "done").put("say", "تعذر تنفيذ الأمر: $cmd")
  }

  private fun planWithFreeAI(command: String, screen: StringBuilder): JSONObject? {
    val prompt = """
      أنت محلل أوامر أندرويد عربي. أرجع JSON فقط.
      افهم الأمر، واختر action من: tap,type,scroll,back,home,open,done.
      استخدم id لعنصر الشاشة عند وجوده، وtext للنص عند open/type، وsay وصفًا عربيًا موجزًا، وrisky=true للإرسال والحذف والشراء والدفع والتحويل.
      إذا كان الأمر غير واضح أرجع done.
      الأمر: $command
      الشاشة: ${screen.toString().take(5000)}
    """.trimIndent()
    val body = JSONObject()
      .put("model", "openai")
      .put("messages", JSONArray().put(JSONObject()
        .put("role", "system")
        .put("content", "أنت منظم إجراءات للهاتف. أرجع JSON صالحًا فقط بلا Markdown."))
        .put(JSONObject().put("role", "user").put("content", prompt)))
      .toString()
    val request = Request.Builder()
      .url("https://text.pollinations.ai/")
      .post(body.toRequestBody(jsonMediaType))
      .header("Accept", "application/json")
      .build()
    return try {
      http.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return@use null
        val raw = response.body?.string().orEmpty()
        val jsonText = Regex("\\{.*\\}", RegexOption.DOT_MATCHES_ALL).find(raw)?.groupValues?.get(0) ?: raw
        JSONObject(jsonText)
      }
    } catch (_: Exception) {
      null
    }
  }

  private fun overlay(vararg views: View) {
    hide()
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xEE222222.toInt()); setPadding(24, 16, 24, 16) }
    views.forEach { box.addView(it) }
    val p = WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, -3)
    p.gravity = Gravity.BOTTOM
    getSystemService(WindowManager::class.java).addView(box, p)
    panel = box
  }
  private fun hide() { panel?.let { getSystemService(WindowManager::class.java).removeView(it) }; panel = null }
  private fun button(t: String, f: () -> Unit) = Button(this).apply { text = t; setOnClickListener { f() } }
  private fun label(t: String) = TextView(this).apply { text = t; setTextColor(-1) }
  private fun show(s: String) { ui.post { if (running) overlay(label(s), button("إيقاف ■") { running = false; hide() }) } }

  private fun confirm(what: String): Boolean {
    val latch = CountDownLatch(1)
    var yes = false
    ui.post { overlay(label("هل توافق؟ $what"), button("نعم") { yes = true; hide(); latch.countDown() }, button("لا") { hide(); latch.countDown() }) }
    latch.await(30, TimeUnit.SECONDS)
    return yes && running
  }
}
