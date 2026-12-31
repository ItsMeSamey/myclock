package dev.dayclock

import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.text.format.DateFormat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.widget.doAfterTextChanged
import smallthingz.ui.text.NativeTypographyRole.*
import java.time.*
import java.time.format.TextStyle
import java.util.*
import android.view.View
import android.view.Gravity
import android.widget.LinearLayout
import android.text.InputType
import android.text.InputFilter
import android.widget.ImageView
import smallthingz.ui.components.*
import java.time.format.DateTimeFormatter

private val weekdays = DayOfWeek.values()
private val presets = mapOf(0 to "Once", 31 to "Weekdays", 96 to "Weekends", 127 to "Every day")
private fun DayOfWeek.bit() = 1 shl (value - 1)
fun repeatLabel(mask: Int) = presets[mask] ?: weekdays.filter { mask and it.bit() != 0 }
    .joinToString(" ") { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }

fun ClockActivity.time(a: Alarm): String {
    val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(),if (DateFormat.is24HourFormat(this)) "Hm" else "hm")
    return LocalTime.of(a.hour,a.minute).format(DateTimeFormatter.ofPattern(pattern))
}

fun until(target: Long): String {
    val minutes = (target - System.currentTimeMillis() + 59_999) / 60_000
    if (minutes <= 0) return "0m"
    return listOfNotNull((minutes / 1440).takeIf { it > 0 }?.let { "${it}d" },
        (minutes / 60 % 24).takeIf { it > 0 }?.let { "${it}h" },
        (minutes % 60).takeIf { it > 0 }?.let { "${it}m" }).joinToString(" ")
}

fun ClockActivity.whenDue(target: Long): String {
    val date = Instant.ofEpochMilli(target).atZone(ZoneId.systemDefault()).toLocalDate()
    val day = when(date) {
        LocalDate.now() -> "Today"
        LocalDate.now().plusDays(1) -> "Tomorrow"
        else -> DateFormat.format("EEE, MMM d",target)
    }
    return "$day  ·  " + DateFormat.getTimeFormat(this).format(Date(target))
}

private fun ClockActivity.overview(next: Alarm?) {
    val label = ui.text(when {
        next == null -> "Local time"
        next.snoozed -> "Snoozed for"
        else -> "Next alarm in"
    },TITLE_MEDIUM)
    val big = digits("",46)
    val detail = ui.text("",BODY_MEDIUM,singleLine = false)
    val dial = Dial(ui.colors)
    val side = if (resources.configuration.screenWidthDp < 365) 90 else 116
    val face = ImageView(this).apply { setImageDrawable(dial); minimumHeight = dp(side) }
    val info = stack(label,big,detail,gap = 2)
    val card = panel(withEnd(info,face,dp(side)))
    ui.appearance.groupSurfaces.rangeBufferPill.copy(cornerRadiusDp = 26f,fillAlpha = .58f).bindImmediately(card,ui.colors)
    add(card,8)
    val format = DateFormat.getTimeFormat(this)
    tick {
        dial.time = LocalTime.now()
        val value = next?.let { until(it.next) } ?: format.format(Date())
        if (big.text.toString() != value) {
            big.text = value
            detail.setText(next?.let { whenDue(it.next) } ?: DateFormat.format("EEEE, MMM d",Date()).toString())
        }
    }
}

fun ClockActivity.alarms() {
    val all = store.alarms.sortedBy { it.hour * 60 + it.minute }
    val next = all.filter { it.enabled }.minByOrNull { it.next }
    if (all.isEmpty()) {
        val dial = Dial(ui.colors)
        val side = minOf(264,resources.configuration.screenHeightDp / 3)
        val face = ImageView(this).apply {
            setImageDrawable(dial)
            minimumHeight = dp(side)
        }
        val local = digits("",56).apply { gravity = Gravity.CENTER }
        val date = digits("",17,true).apply { gravity = Gravity.CENTER }
        val format = DateFormat.getTimeFormat(this)
        tick {
            dial.time = LocalTime.now()
            val now = Date()
            if (local.text.toString() != format.format(now)) {
                local.text = format.format(now)
                date.text = DateFormat.format("EEEE, MMMM d",now)
            }
        }
        add(face,24)
        add(local,16)
        add(date,0)
        add(ui.command("Set your first alarm",true) { editAlarm() }.apply {
            setLeadingIcon(getDrawable(R.drawable.ic_alarm))
        },32)
        return
    }
    overview(next)
    add(ui.text(if (next == null) "All alarms off" else "Your alarms",TITLE_MEDIUM, muted = true),24)
    all.forEach { a ->
        val value = time(a)
        val title = digits(value,39,!a.enabled)
        val summary = listOf(a.label,repeatLabel(a.days)).filter(String::isNotBlank).joinToString("  ·  ")
        val info = stack(title,ui.text(summary,BODY_MEDIUM,singleLine = false,muted = true),gap = 2).apply {
            contentDescription = "Edit $value, $summary"
            setOnClickListener { editAlarm(a) }
        }
        val toggle = NativeToggleRow(this,View(this),null,NativeMaterialSwitchView(this,ui.colors,a.enabled)) { enabled ->
            store.save(a.copy(enabled = enabled))
        }.apply {
            contentDescription = "Alarm $value ${a.label}"
            bindToggle(a.enabled,true,ui.colors)
            leases.add(this)
        }
        val content = withEnd(info,toggle,dp(84))
        val extras = when {
            a.snoozed -> ui.command("Cancel snooze  ·  " + DateFormat.getTimeFormat(this).format(Date(a.next))) {
                store.save(a.copy(enabled = a.days != 0))
            }
            a.skipDate.isNotEmpty() -> ui.command("Undo skip  ·  " + LocalDate.parse(a.skipDate).format(DateTimeFormatter.ofPattern("EEE, MMM d"))) {
                store.undoSkip(a.id)
            }
            a.days != 0 && a == next -> ui.command("Skip next alarm") { store.skip(a.id) }
            else -> null
        }
        val card = stack(*listOfNotNull(content,extras).toTypedArray(),gap = 4).apply {
            setPadding(dp(20),dp(14),dp(4),dp(if (extras == null) 16 else 6))
        }
        add(ui.group(card),10)
    }
}

fun ClockActivity.editAlarm(original: Alarm? = null, restored: Alarm? = null) {
    var draft = restored ?: original ?: Alarm()
    page(if (original == null) "New alarm" else "Edit alarm") {
        val full = DateFormat.is24HourFormat(this)
        var period = draft.hour / 12
        val hint = ui.text("",BODY_MEDIUM,singleLine = false,muted = true)
        fun field(name: String, value: Int) = ui.field(name,false).apply {
            applyStyle(NativeTextFieldStyle(minHeightDp = 96f,horizontalPaddingDp = 4f,
                textStyle = NativeTextStyle(sizeSp = (if (resources.configuration.screenWidthDp < 355) 42f else 54f) / resources.configuration.fontScale.coerceAtLeast(1f),weight = 500)))
            gravity = Gravity.CENTER
            inputType = InputType.TYPE_CLASS_NUMBER
            setHorizontallyScrolling(false)
            maxLines = 1
            filters = arrayOf(InputFilter.LengthFilter(2))
            setText("%02d".format(value))
            setSelectAllOnFocus(true)
        }
        val hour = field("Hour",if (full) draft.hour else (draft.hour + 11) % 12 + 1)
        val minute = field("Minute",draft.minute)
        val save = ui.command(if (original == null) "Set alarm" else "Save alarm",true) {
            store.save(draft.copy(enabled = true,label = draft.label.trim()))
            back()
        }
        footer = save.apply { minimumHeight = dp(54) }
        fun update() {
            val h = hour.text.toString().toIntOrNull()
            val m = minute.text.toString().toIntOrNull()
            val valid = h != null && h in (if (full) 0..23 else 1..12) && m != null && m in 0..59
            save.bind(if (original == null) "Set alarm" else "Save alarm",valid,ui.colors.buttonPalette)
            if (!valid) {
                hint.setText(if (full) "Enter a time from 00:00 to 23:59" else "Enter a time from 1:00 to 12:59")
                return
            }
            draft = draft.copy(hour = if (full) h else h % 12 + period * 12,minute = m)
            val changed = original?.hour != draft.hour || original.minute != draft.minute || original.days != draft.days
            val target = draft.copy(enabled = true,skipDate = if (changed) "" else draft.skipDate,
                lastDate = if (changed) "" else draft.lastDate).scheduled(System.currentTimeMillis()).next
            hint.setText(whenDue(target) + "   ·   In " + until(target))
            editing = draft
        }
        hour.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_NEXT
        minute.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        hour.doAfterTextChanged {
            update()
            if (it?.length == 2 && hour.hasFocus()) { minute.requestFocus(); minute.selectAll() }
        }
        minute.doAfterTextChanged { update() }
        val clock = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            val height = dp(100)
            addView(hour,LinearLayout.LayoutParams(0,height,1f))
            addView(ui.text(":",DISPLAY_SMALL).apply { setPadding(dp(8),0,dp(8),0) },-2,-2)
            addView(minute,LinearLayout.LayoutParams(0,height,1f))
            if (!full) {
                val buttons = mutableListOf<NativeMaterialButtonView>()
                fun bind() = buttons.forEachIndexed { i,b ->
                    b.bind(if (i == 0) "AM" else "PM",true,if (i == period) ui.colors.primary else ui.colors.surfaceContainerHigh,
                        if (i == period) ui.colors.onPrimary else ui.colors.onSurface)
                    b.isSelected = i == period
                }
                repeat(2) { i -> buttons += ui.command("",true) { period = i; bind(); update() } }
                bind()
                addView(stack(*buttons.toTypedArray()),LinearLayout.LayoutParams(dp(78),-2).apply { marginStart = dp(10) })
            }
        }
        add(clock,20)
        add(hint,10)
        tick(15000) { update() }
        add(ui.field("Alarm name").apply {
            setText(draft.label)
            doAfterTextChanged { draft = draft.copy(label = it.toString()); editing = draft }
        },22)
        val repeat = ui.text("",TITLE_MEDIUM)
        add(repeat,20)
        val buttons = mutableListOf<NativeMaterialButtonView>()
        val days = weekdays.toList()
        fun select(mask: Int) {
            draft = draft.copy(days = mask)
            repeat.setText(if (mask == 0) "Repeat  ·  Once" else repeatLabel(mask))
            buttons.forEachIndexed { i,b ->
                val d = days[i]
                val selected = mask and d.bit() != 0
                b.bind(d.getDisplayName(TextStyle.NARROW,Locale.getDefault()),true,
                    if (selected) ui.colors.primary else ui.colors.surfaceContainerHigh,
                    if (selected) ui.colors.onPrimary else ui.colors.onSurface)
                b.isSelected = selected
                b.contentDescription = d.getDisplayName(TextStyle.FULL,Locale.getDefault()) + if (selected) ", selected" else ", off"
            }
            update()
        }
        val row = LinearLayout(this)
        val recipe = ui.appearance.buttons.filled.let { it.copy(elevated = false,
            surface = it.surface.copy(horizontalPaddingDp = 0,minimumWidthDp = 0,minimumHeightDp = 44)) }
        days.forEach { d ->
            val b = NativeMaterialButtonView(this,recipe,ui.theme.textDensity,ui.theme.sharedFontResolver,
                onClick = { select(draft.days xor d.bit()) })
            buttons.add(b)
            leases.add(b)
            row.addView(b,LinearLayout.LayoutParams(0,dp(46),1f).apply { setMargins(dp(2),0,dp(2),0) })
        }
        select(draft.days)
        add(row)
        add(line(ui.command("Once") { select(0) },ui.command("Weekdays") { select(31) },ui.command("Daily") { select(127) }),2)
        val picker = activityResultRegistry.register("sound", ActivityResultContracts.StartActivityForResult()) {
            if (it.resultCode == android.app.Activity.RESULT_OK) {
                @Suppress("DEPRECATION")
                val uri = it.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
                draft = draft.copy(sound = uri?.toString().orEmpty())
                window.decorView.post { render() }
            }
        }
        leases.add(AutoCloseable { picker.unregister() })
        val sound = draft.sound.takeIf { it.isNotBlank() }?.let(Uri::parse)
        val name = sound?.let { runCatching { RingtoneManager.getRingtone(this,it)?.getTitle(this) }.getOrNull() }
        add(ui.group(ui.row("Sound",name ?: "Default alarm") {
            val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE,RingtoneManager.TYPE_ALARM)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT,false)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,sound ?: android.provider.Settings.System.DEFAULT_ALARM_ALERT_URI)
            runCatching { picker.launch(intent) }.onFailure { startActivity(Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)) }
        },ui.toggle("Vibrate",draft.vibrate) { draft = draft.copy(vibrate = it); editing = draft }))
        add(ui.group(choice("Snooze",draft.snoozeMinutes,1..60,{ "$it min" }) {
            draft = draft.copy(snoozeMinutes = it)
            editing = draft
        }))
        if (original != null) add(ui.command("Delete alarm") {
            page("Delete alarm?") {
                add(ui.text(time(draft),DISPLAY_SMALL))
                add(line(ui.command("Cancel") { back() },ui.command("Delete",true) {
                    store.delete(draft.id)
                    back()
                    back()
                }))
            }
        })
    }
}
