package app.itsmesamey.myclock

import androidx.core.view.doOnPreDraw
import androidx.core.view.descendants
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.graphics.Rect
import kotlin.math.abs
import android.view.View
import android.widget.LinearLayout
import android.widget.FrameLayout
import android.widget.ScrollView
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import smallthingz.ui.common.ScreenControls
import smallthingz.ui.components.NativeThemeMode
import smallthingz.ui.icons.MaterialRoundedIcon
import smallthingz.ui.components.NativeCenteredTopBarLayout
import smallthingz.ui.components.NativeToolbarStyle
import kotlin.math.roundToInt

class ClockActivity : ComponentActivity() {
    val store by lazy { ClockStore(this) }
    var editing: Alarm? = null
    lateinit var ui: ScreenControls
        private set
    lateinit var body: LinearLayout
        private set
    val leases = mutableListOf<AutoCloseable>()
    var themeMode: NativeThemeMode
        get() = clockTheme()
        set(value) { setClockTheme(value) }
    var expandedCard: View? = null
    var editorDetails: smallthingz.ui.components.NativeExpansionView? = null
    var animateEditor = false
    internal var alarmActions: Map<String, String>? = null
    var savedId: String? = null
    var deleted: DeletedItems? = null
    internal val selectedIds = linkedSetOf<String>()
    internal val selecting get() = selectedIds.isNotEmpty()
    var undoUntil = 0L
    private var writingEdit = false

    fun editAlarm(original: Alarm? = null, animate: Boolean = false) {
        if (editing != null) finishEdit()
        pages.clear()
        tab = 0
        offsets[0] = if (original == null) 0 else scroller?.scrollY ?: 0
        editing = original ?: Alarm()
        animateEditor = animate
        render()
    }

    fun updateAlarm(value: Alarm) {
        if (editing?.id != value.id) return
        editing = value
        // Store observers run synchronously. Keep focus and the active wheel intact.
        writingEdit = true
        try { store.saveEdit(value) } finally { writingEdit = false }
    }

    private fun finishEdit() {
        hideKeyboard()
        editing?.let { alarm ->
            if (store.alarms.none { it.id == alarm.id }) updateAlarm(alarm)
        }
        editing = null
    }

    fun closeEditor() {
        val alarm = editing ?: return
        finishEdit()
        savedId = alarm.id
        collapseDetails()
    }

    private fun collapseDetails() {
        val card = editorDetails
        expandedCard = null
        editorDetails = null
        if (card == null || card.height == 0 || !card.isAttachedToWindow) return render()
        card.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (card.height == 0) card.post { if (card.isAttachedToWindow && editing == null && timerDraft == null) render() }
        }
        card.visible(false)
    }

    internal fun selectCard(id: String) {
        timerDraft = null
        hideKeyboard()
        offsets[tab] = scroller?.scrollY ?: 0
        if (!selectedIds.add(id)) selectedIds.remove(id)
        render()
    }

    private fun clearSelection() {
        offsets[tab] = scroller?.scrollY ?: 0
        selectedIds.clear()
        render()
    }

    private fun deleteSelection() {
        val ids = selectedIds.toSet()
        val batch = DeletedItems(store.alarms.filter { it.id in ids }, store.timers.filter { it.id in ids })
        selectedIds.clear()
        if (editing?.id in ids) editing = null
        if (batch.count == 0) return render()
        deleted = batch
        undoUntil = android.os.SystemClock.elapsedRealtime() + 10000
        store.delete(ids)
    }

    fun hideKeyboard() {
        currentFocus?.let {
            getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.hideSoftInputFromWindow(it.windowToken,0)
        }
    }
    private var scroller: ScrollView? = null
    private val offsets = IntArray(4)
    internal val swipeOwners = mutableListOf<View>()
    private val hit = Rect()
    private var swipeTab = -1
    private var downX = 0f
    private var downY = 0f

    private lateinit var deck: FrameLayout
    private var slide: Slide? = null
    private var settling = false

    private inner class Slide(val target: Int, val side: Int) {
        private val outgoing = deck.getChildAt(0)
        private val leaseCount = leases.size
        private val tickCount = ticks.size
        private val ownerCount = swipeOwners.size
        private val incoming: View
        private val distance = side * deck.width.toFloat()

        init {
            val originalBody = body
            val originalTab = tab
            tab = target
            try {
                incoming = content(null, false, preview = true)
            } finally {
                tab = originalTab
                body = originalBody
            }
            incoming.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            deck.addView(incoming, -1, -1)
            outgoing.animate().cancel()
            outgoing.alpha = 1f
        }

        fun move(dx: Float) {
            val offset = -distance * (-dx/distance).coerceIn(0f,1f)
            outgoing.translationX = offset
            incoming.translationX = distance + offset
        }

        fun finish(commit: Boolean) {
            settling = true
            val end = if (commit) -distance else 0f
            val duration = (110 + 170 * abs((end-outgoing.translationX)/distance)).toLong()
            val ease = android.view.animation.DecelerateInterpolator()
            outgoing.animate().translationX(end).setDuration(duration).setInterpolator(ease).start()
            incoming.animate().translationX(end+distance).setDuration(duration).setInterpolator(ease)
                .withEndAction {
                    if (slide !== this) return@withEndAction
                    if (commit) {
                        lastTab = -1
                        switchTab(target)
                    } else {
                        deck.removeView(incoming)
                        while (ticks.size > tickCount) handler.removeCallbacks(ticks.removeAt(ticks.lastIndex))
                        while (leases.size > leaseCount) leases.removeAt(leases.lastIndex).close()
                        swipeOwners.subList(ownerCount, swipeOwners.size).clear()
                        slide = null
                        settling = false
                    }
                }.start()
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (settling) return true
        val dx = event.rawX - downX
        val dy = abs(event.rawY - downY)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                swipeTab = if (selecting || pages.isNotEmpty() || swipeOwners.any {
                    it.getGlobalVisibleRect(hit) && hit.contains(downX.toInt(), downY.toInt())
                }) -1 else tab
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                swipeTab = -1
                slide?.let { it.finish(false); return true }
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> if (swipeTab == tab) {
                if (slide == null && dy > dp(10) && dy >= abs(dx)) swipeTab = -1
                if (slide == null && swipeTab == tab && abs(dx) > dp(12) && abs(dx) > dy*1.5f &&
                    !selecting && pages.isEmpty() && deck.width > 0) {
                    val side = if (dx < 0) 1 else -1
                    val target = tab + if (deck.layoutDirection == View.LAYOUT_DIRECTION_RTL) -side else side
                    if (target in destinations.indices) {
                        val cancel = MotionEvent.obtain(event)
                        cancel.action = MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(cancel)
                        cancel.recycle()
                        slide = Slide(target, side)
                    }
                }
                slide?.let {
                    it.move(dx)
                    if (event.actionMasked == MotionEvent.ACTION_UP) it.finish(-dx*it.side >= dp(48))
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }

    fun switchTab(index: Int) {
        if (selecting) {
            if (index == tab) return clearSelection()
            selectedIds.clear()
        }
        if (index == tab) { scroller?.smoothScrollTo(0,0); return }
        if (editing != null) finishEdit() else hideKeyboard()
        offsets[tab] = scroller?.scrollY ?: 0
        timerDraft = null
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
        deleted = state?.getSerializable("deleted") as? DeletedItems
        state?.getStringArrayList("selection")?.let { selectedIds.addAll(it) }
        undoUntil = state?.getLong("undoUntil") ?: 0L

        @Suppress("DEPRECATION")
        val draft = state?.getSerializable("alarmDraft") as? Alarm ?: return
        editing = draft
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("tab", tab)
        if (selecting) outState.putStringArrayList("selection", ArrayList(selectedIds))

        deleted?.let { outState.putSerializable("deleted",it); outState.putLong("undoUntil",undoUntil) }
        editing?.let { outState.putSerializable("alarmDraft", it) }
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasExtra("tab")) {
            if (editing != null) finishEdit()
            selectedIds.clear()
            timerDraft = null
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
        if (pages.lastOrNull()?.first == "Alarm settings") {
            scheduleExpiry()
            render()
        } else refresh()
    }

    // AlarmManager still wakes the device. Short timers can expire before Android delivers FIRE.
    private val deadlines = Handler(Looper.getMainLooper())
    private val expire = Runnable { store.fire() }

    private fun scheduleExpiry() {
        deadlines.removeCallbacks(expire)
        val end = store.timers.filter { it.running }.minOfOrNull { it.end } ?: return
        deadlines.postDelayed(expire, (end - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0))
    }

    internal val timerFills = mutableMapOf<String, Float>()

    private fun refresh() {
        if (unsubscribe != null) scheduleExpiry()
        if (unsubscribe == null || writingEdit) return
        if (store.ringing.isNotEmpty()) startActivity(Intent(this, RingActivity::class.java))
        else if (!::ui.isInitialized || pages.isEmpty() && (tab == 0 || tab == 2)) {
            offsets[tab] = scroller?.scrollY ?: 0
            render()
        }
    }

    override fun onPause() {
        unsubscribe?.invoke()
        unsubscribe = null
        deadlines.removeCallbacks(expire)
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

    internal var timerDraft: String? = null
        private set

    internal fun editTimerRow(id: String?) {
        hideKeyboard()
        offsets[2] = scroller?.scrollY ?: 0
        timerDraft = id
        animateEditor = id != null
        if (id == null) collapseDetails() else render()
    }

    internal fun writeTimer(change: () -> Unit) {
        writingEdit = true
        try { change() } finally { writingEdit = false }
    }

    fun addTimer() {
        writeTimer { store.createTimer(300_000) }
        scroller?.scrollTo(0, 0)
        editTimerRow(store.timers.last().id)
    }

    fun back() {
        if (selecting) return clearSelection()
        if (tab == 2 && timerDraft != null) return editTimerRow(null)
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
        slide = null
        settling = false
        swipeTab = -1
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

    private var lastTab = -1
    private var lastDepth = 0

    fun render() {
        val previous = lastTab
        val direction = if (previous != tab) tab.compareTo(previous) else pages.size.compareTo(lastDepth)
        val moving = previous >= 0 && android.animation.ValueAnimator.areAnimatorsEnabled()
        if (tab != 0 || selecting || pages.isNotEmpty()) alarmActions = null
        lastTab = tab
        lastDepth = pages.size
        release()
        swipeOwners.clear()
        expandedCard = null
        editorDetails = null
        ui = ScreenControls(this, themeMode)
        val page = pages.lastOrNull()
        pop.isEnabled = timerDraft != null || selecting || page != null || (tab == 0 && editing != null)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val editor = page == null && tab == 0 && editing != null
        val style = NativeToolbarStyle.Compact
        fun action(icon: MaterialRoundedIcon, label: String, click: () -> Unit) =
            ui.action(icon,label,click=click).apply {
                bindStyle(style.action)
                accessibilityAction.tag = label
            }
        val leading = when {
            selecting -> action(MaterialRoundedIcon.Close,"Clear selection",::clearSelection)
            page != null -> action(MaterialRoundedIcon.ArrowBack,"Back",click=::back)
            else -> View(this)
        }
        val trailing = when {
            selecting -> action(MaterialRoundedIcon.Delete,"Delete selected",::deleteSelection)
            else -> View(this)
        }
        val title = if (selecting) "${selectedIds.size} selected" else page?.first ?: destinations[tab]
        val heading = ui.text(title,style.centeredTitleRole).apply { isAccessibilityHeading = true }
        root.addView(NativeCenteredTopBarLayout(this,resources.displayMetrics.density,
            leading,heading,trailing,style,useCompactActions=true),-1,-2)
        val stage = content(page?.second, editor)
        deck = FrameLayout(this).apply { addView(stage, -1, -1) }
        root.addView(deck,LinearLayout.LayoutParams(-1,0,1f))
        if (page == null) {
            root.addView(navigation(tab) { root.post { switchTab(it) } },-1,-2)
            animateEditor = false
        }
        val maxWidth = dp(620)
        val outer = android.widget.FrameLayout(this)
        val params = android.widget.FrameLayout.LayoutParams(
            if (resources.configuration.screenWidthDp > 620) maxWidth else -1,-1,Gravity.CENTER_HORIZONTAL)
        outer.addView(root,params)
        ui.install(outer)
        if (!moving) return
        if (direction != 0) {
            val sign = if (resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL) -1 else 1
            stage.doOnPreDraw {
                stage.translationX = stage.width * .22f * direction * sign
                stage.alpha = .15f
                stage.animate().translationX(0f).alpha(1f).setDuration(380)
                    .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
            }
        } else if (tab == 2 || tab == 3) {
            for (button in root.descendants.filter { it.tag == "Playback" }) {
                button.scaleX = .91f
                button.scaleY = .91f
                button.animate().scaleX(1f).scaleY(1f).setDuration(150).start()
            }
        }
    }

    private fun content(page: (() -> Unit)?, editor: Boolean, preview: Boolean = false): LinearLayout {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(24))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = tab in 1..3 && page == null
            addView(body,-1,-2)
            isVerticalScrollBarEnabled = false
        }
        if (!preview) scroller = scroll
        val stage = android.widget.FrameLayout(this)
        stage.addView(scroll,-1,-1)
        root.addView(stage,LinearLayout.LayoutParams(-1,0,1f))
        fun floating(label:String, click:()->Unit) {
            val recipe=smallthingz.ui.components.NativeFloatingActionRecipe.Default
            val plus=ui.primaryNavigationAction(MaterialRoundedIcon.Add,label,click).apply {
                bindStyle(ui.appearance.toolbars.action.copy(sizeDp=60f,glyphDp=30f))
                accessibilityAction.tag=label
            }
            stage.addView(plus,recipe.layoutParams(this).apply { width=dp(60); height=dp(60) })
            leases.add(recipe.bindScrollClearance(plus,body))
        }
        if (page==null && !selecting) when(tab) {
            0 -> if(!editor) floating("Add alarm") { editAlarm(animate=true) }
            1 -> floating("Add city",::addCity)
            2 -> floating("Add timer",::addTimer)
        }
        if (page != null) page()
        else {
            when (tab) {
                0 -> { alarms(preview); if (!preview) calendarEvents() }
                1 -> world()
                2 -> timers()
                3 -> root.addView(stopwatch(), LinearLayout.LayoutParams(-1,-2).apply {
                    setMargins(dp(16),dp(8),dp(16),controlInset())
                })
            }
            if (!preview && !selecting && (tab == 0 || tab == 2)) undoBar(tab)?.let { root.addView(it,LinearLayout.LayoutParams(-1,-2).apply { setMargins(dp(16),0,dp(16),dp(4)) }) }
        }
        val offset = offsets[tab]
        scroll.doOnPreDraw { scroll.scrollTo(0, offset) }
        return root
    }
}
