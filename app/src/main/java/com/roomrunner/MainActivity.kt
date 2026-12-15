package com.roomrunner

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {
    private lateinit var cfg: Cfg
    private lateinit var pkgE: EditText
    private lateinit var roomsE: EditText
    private lateinit var exitE: EditText
    private lateinit var durE: EditText
    private lateinit var prepE: EditText
    private lateinit var ttlE: EditText
    private lateinit var topE: EditText
    private lateinit var botE: EditText
    private lateinit var repC: CheckBox
    private lateinit var autoC: CheckBox
    private lateinit var autoStartC: CheckBox
    private lateinit var stateT: TextView

    private fun tv(t: String) = TextView(this).apply { text = t; textSize = 14f; setPadding(0, 24, 0, 4) }
    private fun btn(t: String, f: () -> Unit) = Button(this).apply { text = t; isAllCaps = false; setOnClickListener { f() } }
    private fun num(v: Int) = EditText(this).apply { setText(v.toString()); inputType = InputType.TYPE_CLASS_NUMBER }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        cfg = Cfg(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 32, 32, 64) }

        stateT = TextView(this).apply { textSize = 16f }
        col.addView(stateT)
        col.addView(btn("1) تفعيل خدمة الوصول (Accessibility)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        col.addView(btn("2) السماح بالعمل في الخلفية (البطارية)") {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        })

        col.addView(tv("اسم حزمة التطبيق (يوهو افتراضياً)"))
        pkgE = EditText(this).apply { setText(cfg.pkg); setSingleLine() }
        col.addView(pkgE)

        autoC = CheckBox(this).apply { text = "الوضع التلقائي: يبحث عن الغرف بنفسه ويدخل الأحدث (يتجاهل القائمة اليدوية)"; isChecked = cfg.auto }
        col.addView(autoC)
        autoStartC = CheckBox(this).apply { text = "ابدأ تلقائياً بعد 6 ثواني من فتح التطبيق المستهدف"; isChecked = cfg.autoStart }
        col.addView(autoStartC)

        col.addView(tv("مدة البقاء في كل غرفة (ثواني)"))
        durE = num(cfg.duration)
        col.addView(durE)

        col.addView(tv("طريقة الخروج من الغرفة (BACK أو اسم زر أو @x,y — الخطوات المتعددة بـ ; مثال: BACK;خروج)"))
        exitE = EditText(this).apply { setText(cfg.exit); setSingleLine() }
        col.addView(exitE)

        col.addView(tv("(اختياري) خطوة تجهيز القائمة قبل البحث، مثل اسم تبويب «جديد» أو «Latest»"))
        prepE = EditText(this).apply { setText(cfg.prep); setSingleLine() }
        col.addView(prepE)

        col.addView(tv("عدم إعادة دخول نفس الغرفة قبل (دقائق)"))
        ttlE = num(cfg.ttl)
        col.addView(ttlE)

        col.addView(tv("تجاهل أعلى الشاشة % (الشريط العلوي) / أسفل الشاشة % (التبويبات السفلية)"))
        topE = num(cfg.topPct); botE = num(cfg.botPct)
        col.addView(topE); col.addView(botE)

        col.addView(tv("الوضع اليدوي — قائمة الغرف: سطر لكل غرفة (اسم، @x,y، !scroll، !scrollback، !back، !wait 3)"))
        roomsE = EditText(this).apply {
            setText(cfg.rooms); minLines = 4; gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        col.addView(roomsE)
        repC = CheckBox(this).apply { text = "(يدوي) كرر القائمة حتى أضغط إيقاف"; isChecked = cfg.repeat }
        col.addView(repC)

        col.addView(btn("حفظ") { save(); Toast.makeText(this, "تم الحفظ", Toast.LENGTH_SHORT).show() })
        col.addView(btn("3) حفظ وفتح التطبيق المستهدف") {
            save()
            val i = packageManager.getLaunchIntentForPackage(cfg.pkg)
            if (i == null) Toast.makeText(this, "التطبيق غير مثبت", Toast.LENGTH_LONG).show() else startActivity(i)
        })
        col.addView(tv("اللوحة العائمة: «كروت» يعرض ما اكتشفه التطبيق كغرف (للتأكد قبل البدء) — «ابدأ» أو انتظر البدء التلقائي."))

        setContentView(ScrollView(this).apply { addView(col) })
    }

    private fun save() {
        cfg.pkg = pkgE.text.toString().trim().ifEmpty { "com.voicechat.live.group" }
        cfg.rooms = roomsE.text.toString()
        cfg.exit = exitE.text.toString().trim().ifEmpty { "BACK" }
        cfg.prep = prepE.text.toString().trim()
        cfg.duration = (durE.text.toString().toIntOrNull() ?: 10).coerceIn(3, 3600)
        cfg.ttl = (ttlE.text.toString().toIntOrNull() ?: 30).coerceIn(0, 1440)
        cfg.topPct = (topE.text.toString().toIntOrNull() ?: 12).coerceIn(0, 40)
        cfg.botPct = (botE.text.toString().toIntOrNull() ?: 10).coerceIn(0, 40)
        cfg.repeat = repC.isChecked
        cfg.auto = autoC.isChecked
        cfg.autoStart = autoStartC.isChecked
    }

    override fun onPause() { super.onPause(); save() }

    override fun onResume() {
        super.onResume()
        val en = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
        val on = RunnerService.instance != null || (en.contains("com.roomrunner") && en.contains("RunnerService"))
        stateT.text = if (on) "✅ الخدمة مفعّلة" else "❌ الخدمة غير مفعّلة"
    }
}
