package dev.dayclock

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import smallthingz.ui.common.ScreenControls
import smallthingz.ui.common.SegmentOption
import smallthingz.ui.components.NativeThemeMode
import smallthingz.ui.icons.MaterialRoundedIcon
import smallthingz.ui.text.NativeTypographyRole
import kotlin.math.roundToInt

class ClockActivity : ComponentActivity() {
    val store by lazy { ClockStore(this) }
    lateinit var ui: ScreenControls
        private set
    lateinit var body: LinearLayout
        private set
    val leases = mutableListOf<AutoCloseable>()
    private val tabs = listOf("Alarms", "Clocks", "Timers", "Stopwatch").mapIndexed { i, title -> SegmentOption(i, title) }
    private var tab = 0
    private val pages = ArrayDeque<Pair<String, () -> Unit>>()
    private val handler = Handler(Looper.getMainLooper())
    private val ticks = mutableListOf<Runnable>()
    private var unsubscribe: (() -> Unit)? = null
    private val pop by lazy { onBackPressedDispatcher.addCallback(this, false) { back() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tab = (savedInstanceState?.getInt("tab") ?: intent.getIntExtra("tab", 0)).coerceIn(tabs.indices)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("tab", tab)
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasExtra("tab")) {
            pages.clear()
            tab = intent.getIntExtra("tab", 0).coerceIn(tabs.indices)
            render()
        }
    }

    override fun onResume() {
        super.onResume()
        store.reconcile()
        unsubscribe = store.observe(::refresh)
        ticks.toList().forEach { it.run() }
        if (pages.lastOrNull()?.first == "Alarm settings") render() else refresh()
    }

    private fun refresh() {
        if (unsubscribe == null) return
        if (store.ringing.isNotEmpty()) startActivity(Intent(this, RingActivity::class.java))
        else if (!::ui.isInitialized || pages.isEmpty() && (tab == 0 || tab == 2)) render()
    }

    override fun onPause() {
        unsubscribe?.invoke()
        unsubscribe = null
        handler.removeCallbacksAndMessages(null)
        super.onPause()
    }

    fun tick(interval: Long = 1000, callback: () -> Unit) {
        val task = object : Runnable {
            override fun run() {
                if (unsubscribe != null) handler.postDelayed(this, interval)
                callback()
            }
        }
        ticks.add(task)
        task.run()
    }

    fun page(title: String, build: () -> Unit) {
        pages.addLast(title to build)
        render()
    }

    fun back() {
        leases.filterIsInstance<smallthingz.ui.common.DropdownGroup>().firstOrNull { it.isExpanded }?.let {
            it.dismiss()
            return
        }
        if (pages.removeLastOrNull() != null) render()
    }

    fun dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()

    fun add(view: View, gap: Int = 12) {
        body.addView(view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(gap) })
    }

    fun line(vararg items: View) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        items.forEachIndexed { i, view ->
            addView(view, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) marginStart = dp(8) })
        }
    }

    private fun release() {
        handler.removeCallbacksAndMessages(null)
        ticks.clear()
        leases.asReversed().forEach { it.close() }
        leases.clear()
        if (::ui.isInitialized) ui.close()
    }

    override fun onDestroy() {
        release()
        super.onDestroy()
    }

    fun render() {
        release()
        ui = ScreenControls(this, NativeThemeMode.SYSTEM)
        val page = pages.lastOrNull()
        pop.isEnabled = page != null
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(if (page == null) 20 else 4), dp(12), dp(20), dp(8))
            minimumHeight = dp(72)
            if (page != null) addView(ui.action(MaterialRoundedIcon.ArrowBack, "Back", click = ::back))
            addView(ui.text(page?.first ?: tabs[tab].label, NativeTypographyRole.HEADLINE_LARGE),
                LinearLayout.LayoutParams(0, -2, 1f))
            if (page == null && tab == 0) addView(ui.primaryNavigationAction(MaterialRoundedIcon.Add, "Add alarm") {
                editAlarm()
            }, dp(52), dp(52))
        }
        root.addView(header, -1, -2)
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), 0, dp(20), dp(24))
        }
        root.addView(ScrollView(this).apply { addView(body, -1, -2) }, LinearLayout.LayoutParams(-1, 0, 1f))
        if (page != null) page.second()
        else {
            if (tab == 0 || tab == 2) warnings()
            when (tab) {
                0 -> alarms()
                1 -> world()
                2 -> timers()
                3 -> stopwatch()
            }
            root.addView(ui.segments(tabs, tab) {
                tab = it
                root.post { render() }
            }, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(8), dp(8), dp(8), dp(12)) })
        }
        ui.install(root)
    }
}
