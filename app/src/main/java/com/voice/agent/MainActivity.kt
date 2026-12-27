package com.voice.agent
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.Manifest
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.widget.*
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : Activity() {
  companion object {
    const val REQUEST_MIC = 101
  }

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    val prefs = getSharedPreferences("p", MODE_PRIVATE)
    val root = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setBackgroundColor(Color.parseColor("#F4F7FB"))
      setPadding(dp(20), dp(24), dp(20), dp(20))
    }

    val title = TextView(this).apply {
      text = "المساعد الصوتي"
      textSize = 24f
      setTypeface(typeface, android.graphics.Typeface.BOLD)
      setTextColor(Color.parseColor("#182033"))
    }
    val subtitle = TextView(this).apply {
      text = "تحكم في هاتفك بأوامر عربية"
      textSize = 14f
      setTextColor(Color.parseColor("#667085"))
      setPadding(0, dp(4), 0, dp(18))
    }
    root.addView(title)
    root.addView(subtitle)

    val statusCard = card().apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(16), dp(16), dp(16), dp(16))
    }
    val accessibilityStatus = TextView(this).apply {
      text = "١  تفعيل خدمة التحكم"
      textSize = 16f
      setTypeface(typeface, android.graphics.Typeface.BOLD)
      setTextColor(Color.parseColor("#182033"))
    }
    val accessibilityHint = TextView(this).apply {
      text = "ابحث عن «المساعد الصوتي» وفعل خدمة الوصول"
      setTextColor(Color.parseColor("#667085"))
      setPadding(0, dp(6), 0, dp(12))
    }
    val enableButton = primaryButton("فتح إعدادات التحكم") {
      startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }
    statusCard.addView(accessibilityStatus)
    statusCard.addView(accessibilityHint)
    statusCard.addView(enableButton)
    root.addView(statusCard)

    val keyCard = card().apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(16), dp(16), dp(16), dp(16))
    }
    val keyTitle = TextView(this).apply {
      text = "مفتاح Anthropic"
      textSize = 16f
      setTypeface(typeface, android.graphics.Typeface.BOLD)
      setTextColor(Color.parseColor("#182033"))
    }
    val key = EditText(this).apply {
      hint = "sk-ant-..."
      inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
      setText(prefs.getString("key", ""))
      setTextColor(Color.parseColor("#182033"))
      setHintTextColor(Color.parseColor("#98A2B3"))
      setSingleLine(true)
      background = fieldBackground()
      setPadding(dp(14), dp(13), dp(14), dp(13))
    }
    keyCard.addView(keyTitle)
    keyCard.addView(TextView(this).apply {
      text = "يُحفظ على الجهاز ولا يُشارك خارج طلب الذكاء الاصطناعي"
      textSize = 12f
      setTextColor(Color.parseColor("#667085"))
      setPadding(0, dp(6), 0, dp(10))
    })
    keyCard.addView(key)
    root.addView(keyCard)

    val micButton = primaryButton("🎤  اضغط وقل الأمر") {
      prefs.edit().putString("key", key.text.toString().trim()).apply()
      if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
        ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
      } else {
        listenForCommand()
      }
    }.apply {
      setBackgroundColor(Color.parseColor("#6C5CE7"))
      setPadding(dp(12), dp(18), dp(12), dp(18))
    }
    root.addView(micButton)

    val tip = TextView(this).apply {
      text = "أمثلة: افتح واتساب  ·  افتح الإعدادات  ·  ارجع للخلف"
      textSize = 13f
      setTextColor(Color.parseColor("#667085"))
      gravity = android.view.Gravity.CENTER
      setPadding(0, dp(14), 0, 0)
    }
    root.addView(tip)
    setContentView(root)
  }

  private fun listenForCommand() {
    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
      .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
      .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-SA")
      .putExtra(RecognizerIntent.EXTRA_PROMPT, "قل الأمر...")
    try {
      startActivityForResult(intent, 1)
    } catch (e: Exception) {
      toast("التعرف على الصوت غير متوفر")
    }
  }

  private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

  private fun card() = LinearLayout(this).apply {
    layoutParams = LinearLayout.LayoutParams(
      LinearLayout.LayoutParams.MATCH_PARENT,
      LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { setMargins(0, 0, 0, dp(12)) }
    background = GradientDrawable().apply {
      setColor(Color.WHITE)
      cornerRadius = dp(16).toFloat()
      setStroke(dp(1), Color.parseColor("#E6EAF2"))
    }
  }

  private fun fieldBackground() = GradientDrawable().apply {
    setColor(Color.parseColor("#F8FAFC"))
    cornerRadius = dp(10).toFloat()
    setStroke(dp(1), Color.parseColor("#D8DEEA"))
  }

  private fun primaryButton(text: String, action: () -> Unit) = Button(this).apply {
    this.text = text
    setTextColor(Color.WHITE)
    textSize = 15f
    background = GradientDrawable().apply {
      setColor(Color.parseColor("#182033"))
      cornerRadius = dp(12).toFloat()
    }
    setOnClickListener { action() }
  }

  override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
    super.onRequestPermissionsResult(requestCode, permissions, grantResults)
    if (requestCode == REQUEST_MIC && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) listenForCommand()
    else if (requestCode == REQUEST_MIC) toast("يرجى السماح باستخدام الميكروفون")
  }

  private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

  override fun onActivityResult(r: Int, c: Int, d: Intent?) {
    super.onActivityResult(r, c, d)
    if (r != 1) return
    val cmd = d?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: return
    val s = AgentService.instance ?: return toast("فعّل خدمة التحكم أولاً")
    moveTaskToBack(true)
    s.run(cmd, getSharedPreferences("p", MODE_PRIVATE).getString("key", "")!!)
  }
}
