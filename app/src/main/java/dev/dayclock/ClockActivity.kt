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
import smallthingz.ui.components.NativeThemeMode
import smallthingz.ui.icons.MaterialRoundedIcon
import smallthingz.ui.text.NativeTypographyRole
import kotlin.math.roundToInt

class ClockActivity : ComponentActivity() {
    val store by lazy { ClockStore(this) }
    var editing: Alarm? = null
    var pendingTime: Array<String>? = null
    lateinit var ui: ScreenControls
        private set
    lateinit var body: LinearLayout
        private set
    val leases = mutableListOf<AutoCloseable>()
    var themeMode: NativeThemeMode
        get() = NativeThemeMode.valueOf(getPreferences(0).getString("mode","SYSTEM")!!)
        set(value) { getPreferences(0).edit().putString("mode",value.name).apply() }
    var expandedCard: smallthingz.ui.components.NativeExpansionView? = null
    var animateEditor = false
    var savedId: String? = null
    var deleted: Alarm? = null
    var undoUntil = 0L
    private var drafts = Bundle()
    fun hasDraft(id: String) = drafts.containsKey(id)
    private var returnOffset = 0

    fun editAlarm(original: Alarm? = null, animate: Boolean = false) {
        if (tab != 0 || pages.isNotEmpty()) {
            pages.clear()
            tab = 0
        }
        if (editing == null) returnOffset = scroller?.scrollY ?: 0
        editing?.let { current ->
            hideKeyboard()
            val live = store.alarms.find { it.id == current.id }
            if (current != (live ?: Alarm(id=current.id)) || pendingTime != null) {
                drafts.putBundle(live?.id.orEmpty(), Bundle().apply {
                    putSerializable("alarm",current)
                    putStringArray("time",pendingTime)
                })
            }
        }
        val key = original?.id.orEmpty()
        val saved = drafts.getBundle(key)
        drafts.remove(key)
        pendingTime = saved?.getStringArray("time")
        @Suppress("DEPRECATION")
        editing = saved?.getSerializable("alarm") as? Alarm ?: original ?: Alarm()
        animateEditor = animate
        render()
    }

    fun finishEdit() {
        hideKeyboard()
        pendingTime = null
        editing = null
        offsets[0] = returnOffset
        scroller?.scrollTo(0,returnOffset)
    }

    fun closeEditor() {
        finishEdit()
        render()
    }

    fun hideKeyboard() {
        currentFocus?.let {
            getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.hideSoftInputFromWindow(it.windowToken,0)
        }
    }
    private var scroller: ScrollView? = null
    private val offsets = IntArray(4)
    fun switchTab(index: Int) {
        if (index == tab) { scroller?.smoothScrollTo(0,0); return }
        hideKeyboard()
        offsets[tab] = scroller?.scrollY ?: 0
        tab = index
        render()
    }
    private var tab = 0
    private val pages = ArrayDeque<Pair<String, () -> Unit>>()
    private val handler = Handler(Looper.getMainLooper())
    private val ticks = mutableListOf<Runnable>()
    private var unsubscribe: (() -> Unit)? = null
    private val pop by lazy { onBackPressedDispatcher.addCallback(this, false) { back() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tab = (savedInstanceState?.getInt("tab") ?: intent.getIntExtra("tab", 0)).coerceIn(destinations.indices)
    }

    override fun onPostCreate(state: Bundle?) {
        super.onPostCreate(state)
        @Suppress("DEPRECATION")
        deleted = state?.getSerializable("deleted") as? Alarm
        undoUntil = state?.getLong("undoUntil") ?: 0L
        drafts = state?.getBundle("drafts") ?: Bundle()
        pendingTime = state?.getStringArray("pendingTime")
        @Suppress("DEPRECATION")
        val draft = state?.getSerializable("alarmDraft") as? Alarm ?: return
        editing = draft
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("tab", tab)
        outState.putBundle("drafts",drafts)
        outState.putStringArray("pendingTime",pendingTime)
        deleted?.let { outState.putSerializable("deleted",it); outState.putLong("undoUntil",undoUntil) }
        editing?.let { outState.putSerializable("alarmDraft", it) }
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasExtra("tab")) {
            pages.clear()
            tab = intent.getIntExtra("tab", 0).coerceIn(destinations.indices)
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
        else if (!::ui.isInitialized || pages.isEmpty() && (tab == 0 || tab == 2)) {
            offsets[tab] = scroller?.scrollY ?: 0
            render()
        }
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
                if (unsubscribe != null) handler.postDelayed(this, if (interval==60_000L) interval-System.currentTimeMillis()%interval else interval)
                callback()
            }
        }
        ticks.add(task)
        task.run()
    }

    fun page(title: String, build: () -> Unit) {
        if (pages.isEmpty()) offsets[tab] = scroller?.scrollY ?: 0
        pages.addLast(title to build)
        render()
    }

    fun back() {
        leases.filterIsInstance<smallthingz.ui.common.DropdownGroup>().firstOrNull { it.isExpanded }?.let {
            it.dismiss()
            return
        }
        hideKeyboard()
        if (pages.removeLastOrNull() != null) render()
        else if (tab == 0 && editing != null) closeEditor()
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
        expandedCard = null
        ui = materialScreen(themeMode)
        val page = pages.lastOrNull()
        pop.isEnabled = page != null || (tab == 0 && editing != null)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val creating = tab == 0 && editing?.let { draft -> store.alarms.none { it.id == draft.id } } == true
        val compact = resources.configuration.screenHeightDp < 740
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(dp(if (page == null) 20 else 4),0,dp(12),0)
            minimumHeight = dp(if (compact) 56 else 72)
            fun action(icon: MaterialRoundedIcon, label: String, click: () -> Unit) {
                val button = ui.action(icon,label,click=click).apply {
                    bindStyle(ui.appearance.toolbars.action.copy(sizeDp=48f, glyphDp=24f))
                    accessibilityAction.tag = label
                }
                addView(button,dp(48),dp(48))
            }
            if (page != null) action(MaterialRoundedIcon.ArrowBack,"Back",::back)
            val title = page?.first ?: if (creating) "New alarm" else destinations[tab]
            addView(ui.text(title,NativeTypographyRole.HEADLINE_LARGE),LinearLayout.LayoutParams(0,-2,1f))
            if (page == null) {
                if (tab == 0) action(MaterialRoundedIcon.Settings,"Alarm settings",::settings)
            }
        }
        root.addView(header,-1,-2)
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(24))
        }
        val scroll = ScrollView(this).apply { addView(body,-1,-2); isVerticalScrollBarEnabled = false }
        scroller = scroll
        val stage = android.widget.FrameLayout(this)
        stage.addView(scroll,-1,-1)
        root.addView(stage,LinearLayout.LayoutParams(-1,0,1f))
        fun floating(label:String, click:()->Unit) {
            val recipe=smallthingz.ui.components.NativeFloatingActionRecipe.Default
            val plus=ui.primaryNavigationAction(MaterialRoundedIcon.Add,label,click).apply {
                bindStyle(ui.appearance.toolbars.action.copy(sizeDp=60f,glyphDp=38f))
                accessibilityAction.tag=label
            }
            stage.addView(plus,recipe.layoutParams(this).apply { width=dp(60); height=dp(60) })
            leases.add(recipe.bindScrollClearance(plus,body))
        }
        if (page==null) when(tab) {
            0 -> if(!creating) floating("Add alarm") { editAlarm(animate=true) }
            1 -> floating("Add city",::addCity)
            2 -> if(store.timers.isNotEmpty()) floating("Add timer",::addTimer)
        }
        if (page != null) page.second()
        else {
            when (tab) {
                0 -> { alarms(); if (editing == null) calendarEvents() }
                1 -> world()
                2 -> timers()
                3 -> stopwatch()
            }
            if (tab == 0) undoBar()?.let { root.addView(it,LinearLayout.LayoutParams(-1,-2).apply { setMargins(dp(16),0,dp(16),dp(4)) }) }
            root.addView(navigation(tab) { root.post { switchTab(it) } },-1,-2)
            val offset = offsets[tab]
            val card = expandedCard
            if (card != null) {
                animateEditor = false
                card.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
                    override fun onLayoutChange(v: View,l:Int,t:Int,r:Int,b:Int,ol:Int,ot:Int,or:Int,ob:Int) {
                        if (card.height == 0) return
                        if (card.height >= (card.content?.view?.height ?: 0)) card.removeOnLayoutChangeListener(this)
                        scroll.scrollTo(0,(card.top - dp(8)).coerceAtLeast(0))
                    }
                })
            } else scroll.post {
                scroll.scrollTo(0,offset)
                scroll.findViewWithTag<View>("Saved alarm")?.let {
                    it.requestRectangleOnScreen(android.graphics.Rect(0,0,it.width,it.height),true)
                }
            }
        }
        val maxWidth = dp(620)
        val outer = android.widget.FrameLayout(this)
        val params = android.widget.FrameLayout.LayoutParams(
            if (resources.configuration.screenWidthDp > 620) maxWidth else -1,-1,Gravity.CENTER_HORIZONTAL)
        outer.addView(root,params)
        ui.install(outer)
    }
}
