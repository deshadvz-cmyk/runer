package com.roomrunner

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class RunnerService : AccessibilityService() {
    companion object { @Volatile var instance: RunnerService? = null }

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private lateinit var lp: WindowManager.LayoutParams
    private lateinit var ctx: Context
    private lateinit var cfg: Cfg
    private lateinit var root: LinearLayout
    private lateinit var body: LinearLayout
    private lateinit var status: TextView
    private lateinit var listScroll: ScrollView
    private lateinit var listBox: LinearLayout
    private lateinit var addBtn: Button
    private lateinit var pauseBtn: Button
    private var expanded = true

    @Volatile private var running = false
    @Volatile private var paused = false
    @Volatile private var inRoom = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        cfg = Cfg(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        ctx = ContextThemeWrapper(this, android.R.style.Theme_DeviceDefault)
        buildPanel()
    }

    @Volatile private var armed = true
    @Volatile private var autoPending = false

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        val p = e?.packageName?.toString() ?: return
        if (p == packageName || p.contains("systemui") || p.contains("inputmethod")) return
        if (p != cfg.pkg) { armed = true; return }
        if (armed && cfg.autoStart && !running && !autoPending) { armed = false; scheduleAuto() }
    }

    private fun scheduleAuto() {
        autoPending = true
        Thread {
            for (i in 6 downTo 1) {
                if (!autoPending || running) return@Thread
                say("بدء تلقائي بعد $i ث (إيقاف للإلغاء)")
                nap(1000)
            }
            if (autoPending && !running) ui.post { start() }
        }.start()
    }
    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        running = false
        instance = null
        try { wm.removeView(root) } catch (e: Exception) {}
        return super.onUnbind(intent)
    }

    // ---------------- floating panel ----------------
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun mkBtn(t: String, f: () -> Unit) = Button(ctx).apply {
        text = t; textSize = 11f; isAllCaps = false; setPadding(0, 0, 0, 0)
        setOnClickListener { f() }
    }

    private fun buildPanel() {
        root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xE6202020.toInt())
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        status = TextView(ctx).apply { text = "جاهز (اسحب من هنا للتحريك)"; setTextColor(Color.WHITE); textSize = 12f }
        val toggle = mkBtn("▾") { setExpanded(!expanded) }
        header.addView(status, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(toggle, LinearLayout.LayoutParams(dp(44), dp(36)))

        body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        pauseBtn = mkBtn("مؤقت") { togglePause() }
        listOf(
            mkBtn("مسح") { scan() },
            mkBtn("كروت") { showCards() },
            mkBtn("ابدأ") { start() },
            pauseBtn,
            mkBtn("إيقاف") { stop() }
        ).forEach { row.addView(it, LinearLayout.LayoutParams(0, dp(40), 1f)) }
        body.addView(row)

        listBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        listScroll = ScrollView(ctx).apply { visibility = View.GONE; addView(listBox) }
        addBtn = mkBtn("إضافة المحدد للقائمة") { addSelected() }.apply { visibility = View.GONE }
        body.addView(listScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(220)))
        body.addView(addBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)))

        root.addView(header)
        root.addView(body)

        lp = WindowManager.LayoutParams(
            dp(300), ViewGroup.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(8); y = dp(120) }

        header.setOnTouchListener(object : View.OnTouchListener {
            var sx = 0f; var sy = 0f; var ox = 0; var oy = 0
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y }
                    MotionEvent.ACTION_MOVE -> {
                        lp.x = ox + (e.rawX - sx).toInt(); lp.y = oy + (e.rawY - sy).toInt()
                        wm.updateViewLayout(root, lp)
                    }
                }
                return true
            }
        })
        wm.addView(root, lp)
    }

    private fun setExpanded(v: Boolean) {
        expanded = v
        body.visibility = if (v) View.VISIBLE else View.GONE
        lp.width = if (v) dp(300) else dp(170)
        wm.updateViewLayout(root, lp)
    }

    private fun say(s: String) { ui.post { status.text = s } }

    // ---------------- scan & select rooms ----------------
    private fun collectLabels(): List<String> {
        val r = rootInActiveWindow ?: return emptyList()
        val out = LinkedHashSet<String>()
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null) return
            val t = (n.text ?: n.contentDescription)?.toString()?.trim()
            if (!t.isNullOrEmpty() && t.length <= 40 && n.isVisibleToUser) out.add(t)
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(r)
        return out.toList()
    }

    private fun scan() {
        val labels = collectLabels()
        listBox.removeAllViews()
        if (labels.isEmpty()) { say("لا نصوص ظاهرة. افتح شاشة الغرف أولاً"); return }
        labels.forEach { t ->
            listBox.addView(CheckBox(ctx).apply { text = t; setTextColor(Color.WHITE) })
        }
        listScroll.visibility = View.VISIBLE
        addBtn.visibility = View.VISIBLE
        say("اختر الغرف ثم «إضافة المحدد»")
    }

    private fun addSelected() {
        val cur = cfg.rooms.lines().map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
        var added = 0
        for (i in 0 until listBox.childCount) {
            val c = listBox.getChildAt(i) as? CheckBox ?: continue
            if (c.isChecked && !cur.contains(c.text.toString())) { cur.add(c.text.toString()); added++ }
        }
        cfg.rooms = cur.joinToString("\n")
        listScroll.visibility = View.GONE
        addBtn.visibility = View.GONE
        say("أضيف $added — الإجمالي ${cur.size} غرفة")
    }

    // ---------------- run control ----------------
    private fun start() {
        if (running) return
        autoPending = false
        running = true; paused = false; pauseBtn.text = "مؤقت"
        listScroll.visibility = View.GONE; addBtn.visibility = View.GONE
        setExpanded(false)
        Thread {
            try { if (cfg.auto) autoLoop() else loop() } catch (e: Exception) { say("خطأ: ${e.message}") }
            finally {
                if (inRoom) { try { leave() } catch (e: Exception) {} ; inRoom = false }
                running = false
            }
        }.start()
    }

    private fun stop() { autoPending = false; running = false; paused = false; say("جاري الإيقاف...") }

    private fun togglePause() {
        paused = !paused
        pauseBtn.text = if (paused) "استكمال" else "مؤقت"
    }

    private fun loop() {
        val rooms = cfg.rooms.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (rooms.isEmpty()) { say("القائمة فارغة"); return }
        val pkg = cfg.pkg
        if (!ensureForeground(pkg)) { say("تعذر فتح $pkg"); return }
        var fails = 0
        do {
            for (r in rooms) {
                if (!running) { say("تم الإيقاف"); return }
                if (r.startsWith("!")) { exec(r); continue }
                if (!ensureForeground(pkg)) { say("خرج التطبيق من الشاشة — توقف"); return }
                say("دخول: $r")
                if (!exec(r)) {
                    fails++
                    say("لم أجد: $r ($fails/3)")
                    if (fails >= 3) { say("توقف: 3 إخفاقات متتالية"); return }
                    nap(1500); continue
                }
                fails = 0; inRoom = true
                nap(2000) // وقت تحميل الغرفة
                countdown(cfg.duration, r)
                if (!leave()) { say("فشل الخروج من $r — توقف"); return }
                inRoom = false
                nap(1500)
            }
        } while (running && cfg.repeat)
        say(if (running) "انتهت القائمة" else "تم الإيقاف")
    }

    private fun countdown(sec: Int, label: String) {
        var left = sec * 1000L
        while (left > 0 && running) {
            if (!paused) left -= 250
            say("$label — ${(left + 999) / 1000}ث" + if (paused) " (مؤقت)" else "")
            nap(250)
        }
    }

    private fun leave(): Boolean {
        for (st in cfg.exit.split(";")) {
            if (st.isBlank()) continue
            if (!exec(st)) return false
            nap(800)
        }
        return true
    }

    // ---------------- الوضع التلقائي ----------------
    private class Card(val sig: String, val node: AccessibilityNodeInfo, val r: Rect)

    private fun collectTexts(n: AccessibilityNodeInfo?, acc: MutableList<String>) {
        if (n == null) return
        val t = (n.text ?: n.contentDescription)?.toString()?.trim()
        if (!t.isNullOrEmpty()) acc.add(t)
        for (i in 0 until n.childCount) collectTexts(n.getChild(i), acc)
    }

    private fun sigOf(t: List<String>): String {
        val letters = t.filter { s -> s.length >= 2 && s.any { it.isLetter() } }
        val use = if (letters.isNotEmpty()) letters.take(2) else t.take(2)
        return use.joinToString(" | ").replace(Regex("[0-9\u0660-\u0669]+"), "#").take(80)
    }

    private fun findCards(): List<Card> {
        val root = rootInActiveWindow ?: return emptyList()
        val m = resources.displayMetrics
        val h = m.heightPixels.toFloat()
        val top = h * cfg.topPct / 100f
        val bot = h * (1 - cfg.botPct / 100f)
        val minH = dp(60)
        val minW = m.widthPixels * 0.35f
        val maxH = h * 0.4f
        val out = ArrayList<Card>()
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null) return
            val r = Rect(); n.getBoundsInScreen(r)
            if (n.isClickable && n.isVisibleToUser && r.height() >= minH && r.height() <= maxH &&
                r.width() >= minW && r.top >= top && r.bottom <= bot) {
                val t = ArrayList<String>(); collectTexts(n, t)
                if (t.isNotEmpty()) { out.add(Card(sigOf(t), n, r)); return }
            }
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(root)
        return out.sortedBy { it.r.top }
    }

    private fun showCards() {
        val cs = findCards()
        listBox.removeAllViews()
        if (cs.isEmpty()) { say("لا كروت. اضبط الحدود أو استخدم الوضع اليدوي"); return }
        cs.forEachIndexed { i, c ->
            listBox.addView(TextView(ctx).apply { text = "${i + 1}. ${c.sig}"; setTextColor(Color.WHITE); textSize = 12f })
        }
        listScroll.visibility = View.VISIBLE
        addBtn.visibility = View.GONE
        say("وجدت ${cs.size} كارت")
    }

    private var scrolled = 0
    private fun toTop() { repeat(scrolled + 2) { exec("!scrollback") }; scrolled = 0; nap(2000) }

    private fun execSteps(steps: String): Boolean {
        for (st in steps.split(";")) { if (st.isBlank()) continue; if (!exec(st)) return false; nap(800) }
        return true
    }

    private fun autoLoop() {
        val pkg = cfg.pkg
        if (!ensureForeground(pkg)) { say("تعذر فتح $pkg"); return }
        nap(1500)
        val visited = HashMap<String, Long>()
        var fails = 0; var count = 0; var needPrep = true; scrolled = 0
        while (running) {
            if (!ensureForeground(pkg)) { say("خرج التطبيق من الشاشة — توقف"); return }
            if (needPrep) {
                if (cfg.prep.isNotBlank()) { execSteps(cfg.prep); nap(1500) }
                toTop(); needPrep = false
            }
            val cards = findCards()
            if (cards.isEmpty()) {
                fails++; say("لا كروت ($fails/5)")
                if (fails >= 5) { say("توقف: لا أجد غرفًا. اضغط «كروت» واضبط الإعدادات"); return }
                nap(1500); continue
            }
            val now = System.currentTimeMillis()
            val ttl = cfg.ttl * 60_000L
            visited.entries.removeAll { now - it.value > ttl }
            val pick = cards.firstOrNull { !visited.containsKey(it.sig) }
            if (pick == null) {
                if (scrolled < 3) { exec("!scroll"); scrolled++ }
                else {
                    say("لا غرف جديدة — انتظار 10ث ثم تحديث")
                    repeat(10) { if (running) nap(1000) }
                    toTop()
                }
                continue
            }
            visited[pick.sig] = now
            say("دخول: ${pick.sig}")
            val clicked = pick.node.performAction(AccessibilityNodeInfo.ACTION_CLICK) ||
                tap(pick.r.exactCenterX(), pick.r.exactCenterY())
            nap(2500)
            if (!clicked || findCards().any { it.sig == pick.sig }) {
                fails++; say("لم أدخل الغرفة ($fails/5)")
                if (fails >= 5) { say("توقف: 5 إخفاقات متتالية"); return }
                continue
            }
            fails = 0; inRoom = true; count++
            countdown(cfg.duration, "غرفة $count")
            if (!leave()) { say("فشل الخروج — توقف"); return }
            inRoom = false
            nap(1500)
            if (findCards().isEmpty()) {
                nap(1500)
                if (findCards().isEmpty()) {
                    exec("BACK"); nap(1500)
                    if (findCards().isEmpty()) { say("لم أعد لشاشة القائمة — توقف"); return }
                }
            }
            scrolled = 0; needPrep = true
        }
        say("تم الإيقاف")
    }

    // ---------------- actions ----------------
    private fun nap(ms: Long) = Thread.sleep(ms)

    private fun fg(pkg: String) = rootInActiveWindow?.packageName?.toString() == pkg

    private fun ensureForeground(pkg: String): Boolean {
        if (fg(pkg)) return true
        val i = packageManager.getLaunchIntentForPackage(pkg) ?: return false
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(i)
        repeat(12) { nap(500); if (fg(pkg)) return true }
        return false
    }

    private fun exec(raw: String): Boolean {
        val s = raw.trim()
        val m = resources.displayMetrics
        val w = m.widthPixels.toFloat(); val h = m.heightPixels.toFloat()
        return when {
            s.equals("BACK", true) || s.equals("!back", true) -> performGlobalAction(GLOBAL_ACTION_BACK)
            s.startsWith("!wait", true) -> {
                val n = s.substring(5).trim().toDoubleOrNull() ?: 1.0
                nap((n * 1000).toLong()); true
            }
            s.equals("!scroll", true) -> swipe(w / 2, h * 0.75f, w / 2, h * 0.35f)
            s.equals("!scrollback", true) -> swipe(w / 2, h * 0.35f, w / 2, h * 0.75f)
            s.startsWith("@") -> {
                val p = s.substring(1).split(",")
                val x = p.getOrNull(0)?.trim()?.toFloatOrNull()
                val y = p.getOrNull(1)?.trim()?.toFloatOrNull()
                if (x == null || y == null) false else tap(x, y)
            }
            else -> clickLabel(s)
        }
    }

    private fun clickLabel(label: String): Boolean {
        val r = rootInActiveWindow ?: return false
        val nodes = r.findAccessibilityNodeInfosByText(label)
        val n = nodes.firstOrNull {
            (it.text ?: it.contentDescription)?.toString()?.trim().equals(label, true) && it.isVisibleToUser
        } ?: nodes.firstOrNull { it.isVisibleToUser } ?: return false
        var c: AccessibilityNodeInfo? = n
        while (c != null && !c.isClickable) c = c.parent
        if (c != null && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        val b = Rect(); n.getBoundsInScreen(b)
        return tap(b.exactCenterX(), b.exactCenterY())
    }

    private fun tap(x: Float, y: Float): Boolean = gesture(Path().apply { moveTo(x, y) }, 60)

    private fun swipe(x1: Float, y1: Float, x2: Float, y2: Float): Boolean {
        val ok = gesture(Path().apply { moveTo(x1, y1); lineTo(x2, y2) }, 400)
        nap(600); return ok
    }

    private fun gesture(p: Path, dur: Long): Boolean {
        val latch = CountDownLatch(1)
        var ok = false
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, dur)).build()
        dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { ok = true; latch.countDown() }
            override fun onCancelled(d: GestureDescription?) { latch.countDown() }
        }, null)
        latch.await(3, TimeUnit.SECONDS)
        return ok
    }
}
