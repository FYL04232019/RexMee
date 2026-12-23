package com.rexmee.app.ui

import android.app.Activity
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import com.rexmee.app.ai.AiModels
import com.rexmee.app.core.AiApiProtocol
import com.rexmee.app.core.AiPolicy
import com.rexmee.app.core.AiProfile
import com.rexmee.app.storage.AiSettingsStore
import java.net.URI

internal class ProviderPage(
    private val host: Activity, private val colors: RexMeeColors,
    private val list: LinearLayout, private val store: AiSettingsStore,
    private val exit: () -> Unit, private val changed: () -> Unit,
    private val test: (AiProfile) -> Unit, 
    private val message: (String) -> Unit,
    private val toolbar: (String, Boolean, (() -> Unit)?) -> Unit = { _, _, _ -> }
) {
    private val ui = HubWidgets(host, colors)
    private val fetched = mutableMapOf<String, List<String>>()
    private val presets = listOf("DeepSeek", "OpenAI", "Anthropic", "自定义")
    private var detail: AiProfile? = null
    private var preset: String? = null
    private fun px(n: Int) = host.rexDp(n.toFloat()).toInt()
    private fun column() = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
    private fun collapse() { detail = null; preset = null; render() }
    fun back() { if (detail != null || preset != null) collapse() else exit() }

    fun add() {
        RexMeeDialogs.actions(host, "添加服务商", presets.map { label ->
            RexMeeDialogs.Action(label) {
                detail = null
                preset = label
                render()
                (list.parent as? ScrollView)?.scrollTo(0, 0)
            }
        })
    }

    fun render() {
        list.colorScope("provider-list")
        fetched.clear()
        list.removeAllViews()
        val profiles = store.profiles()
        val current = runCatching { store.active().id }.getOrNull()
        (list.parent as? ScrollView)?.scrollTo(0, 0)
        val selected = detail
        if (selected != null || preset != null) {
            toolbar(selected?.name ?: preset.orEmpty(), true,
                if (selected == null) null else ({ more(selected, current) }))
            list.addView(form(selected, current))
            return
        }
        toolbar("服务商", false, ::add)
        profiles.forEachIndexed { i, profile ->
            val domain = URI(profile.baseUrl).host.orEmpty()
            val header = LinearLayout(host).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(px(16), px(12), px(16), px(12))
                contentDescription = "${profile.name}，$domain"
                addView(column().apply {
                    addView(ui.subheading(profile.name))
                    addView(ui.caption(domain))
                }, LinearLayout.LayoutParams(0, -2, 1f))
                setOnClickListener {
                    detail = profile
                    render()
                }
            }
            header.colorKey("provider:" + profile.id)
            list.addView(header, ui.groupRow(header, i, profiles.size))
        }
        if (profiles.isEmpty()) list.addView(ui.action("添加服务商") { add() })
    }

    private fun more(profile: AiProfile, current: String?) {
        RexMeeDialogs.actions(host, profile.name, listOf(
            RexMeeDialogs.Action("测试连接") {
                val selected = runCatching { store.active() }.getOrNull()
                val model = selected?.takeIf { it.id == profile.id }?.model
                    ?: store.manual(profile).firstOrNull() ?: fetched[profile.id]?.firstOrNull()
                if (model == null) message("请刷新或添加模型")
                else test(profile.copy(model = model))
            },
            RexMeeDialogs.Action("删除") {
                RexMeeAlertBuilder(host).setTitle("删除 ${profile.name}？")
                    .setMessage("将删除此服务商、手动模型和密钥。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("删除") { _, _ ->
                        store.remove(profile.id)
                        if (current == profile.id) changed()
                        collapse()
                    }.show()
            }))
    }

    private fun form(old: AiProfile?, current: String?): View {
        val box = column().apply { colorScope("provider:" + (old?.id ?: preset.orEmpty())) }
        fun line(label: String, value: View, position: Int) = LinearLayout(host).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(12), 0, px(12), 0)
            addView(ui.text(label), LinearLayout.LayoutParams(px(80), -2))
            addView(value, LinearLayout.LayoutParams(0, -2, 1f))
            val rowIndex = if (position == 0) 0 else position - 2
            val count = if (position == 0) 1 else 2
            box.addView(this, ui.groupRow(this, rowIndex, count, role = GroupRole.PARAMETER).apply {
                if (position == 2) topMargin = px(12)
            })
        }
        fun field(label: String, value: String, position: Int) = ui.input(label).apply {
            setText(value)
            contentDescription = label
            setPadding(px(8), px(6), px(8), px(6))
            line(label, this, position)
        }
        box.addView(ui.subheading("连接").apply { setPadding(0, px(8), 0, px(12)) })
        val name = field("名称", old?.name ?: preset?.takeUnless { it == "自定义" }.orEmpty(), 0)
        val protocols = listOf("OpenAI Chat Completions", "Anthropic Messages")
        var index = if (old?.protocol == AiApiProtocol.ANTHROPIC_MESSAGES || preset == "Anthropic") 1 else 0
        val menu = column().apply { visibility = View.GONE }
        val protocol = ui.text(protocols[index], 15f)
        val protocolFold = ui.collapsible("协议", menu, role = GroupRole.CHOICE,
            summary = protocol, accessibilityLabel = "协议")
        ui.addSection(box, protocolFold)
        protocols.forEachIndexed { i, value ->
            val option = ui.text(value).apply {
                setPadding(px(16), 0, px(12), 0)
                minimumHeight = px(44)
                gravity = Gravity.CENTER_VERTICAL
                setOnClickListener {
                    index = i
                    protocol.text = value
                    for (j in protocols.indices) {
                        val other = menu.getChildAt(j)
                        other.layoutParams = ui.groupRow(other, j, protocols.size, j == index, GroupRole.CHOICE)
                    }
                    protocolFold.getChildAt(0).performClick()
                }
            }
            menu.addView(option, ui.groupRow(option, i, protocols.size, i == index, GroupRole.CHOICE))
        }
        val address = field("接口地址", old?.baseUrl ?: when (preset) {
            "DeepSeek" -> "https://api.deepseek.com"
            "OpenAI" -> "https://api.openai.com/v1"
            "Anthropic" -> "https://api.anthropic.com"
            else -> ""
        }, 2)
        val key = field("API Key", "", 3).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            isSaveEnabled = false
            if (old != null && store.hasKey(old)) hint = "已加密保存，留空不变"
        }
        address.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) { key.text.clear() }
        })
        fun api() = if (index == 0) AiApiProtocol.OPENAI_CHAT else AiApiProtocol.ANTHROPIC_MESSAGES
        fun base() = address.text.toString().trim()
        if (old != null) {
            box.addView(ModelRows(host, colors, store, old, true, { fetched[old.id] = it }) {
                if (current != old.id) changed()
            }.view, LinearLayout.LayoutParams(-1,-2).apply { topMargin = px(16) })
        } else box.addView(ui.caption("保存连接后可获取或手动添加模型"))
        val cancel = ui.text("取消").apply { setOnClickListener { collapse() } }
        val save = ui.text("保存").apply {
            setOnClickListener {
                try {
                    AiModels.origin(base())
                    val active = runCatching { store.active() }.getOrNull()
                    val saved = store.save(old?.id, name.text.toString(), api(), base(),
                        active?.takeIf { it.id == old?.id }?.model ?: AiPolicy.DEFAULT_MODEL,
                        key.text.toString(), emptyList())
                    if (active?.id == saved.id) changed()
                    if (old == null) { preset = null; detail = saved; render() } else collapse()
                } catch (e: Exception) { message(e.message ?: "保存失败") }
            }
        }
        box.addView(flowActions(colors, save, cancel),
            LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = px(12)
                leftMargin = -px(16)
                rightMargin = -px(16)
            })
        return box
    }
}

internal class ModelRows(
    private val host: Activity, private val colors: RexMeeColors, private val store: AiSettingsStore,
    private val profile: AiProfile, editable: Boolean, private val fetched: (List<String>) -> Unit = {},
    private val picked: (AiProfile) -> Unit
) {
    private val ui = HubWidgets(host, colors)
    private fun px(n: Int) = host.rexDp(n.toFloat()).toInt()
    val view = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
    private val status = ui.caption("")
    private val rows = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
    private val refresh = ui.text("刷新").apply {
        setTextColor(colors.accent)
        PageTextRoles.markBareBlueAction(this)
        setOnClickListener { load() }
    }
    private var generation = 0
    private var remote: List<String>? = null

    init {
        view.addView(LinearLayout(host).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = px(48)
            addView(ui.subheading(if (editable) "模型" else profile.name), LinearLayout.LayoutParams(0,-2,1f))
            addView(refresh)
        })
        view.addView(status)
        view.addView(rows)
        if (editable) {
            val input = ui.input("输入模型名称").apply {
                contentDescription = "输入模型名称"
                background = null
            }
            view.addView(LinearLayout(host).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = colors.panel(host,Diffusion.Panel.MODEL,12f)
                addView(input, LinearLayout.LayoutParams(0,-2,1f))
                addView(ui.iconAction(com.rexmee.app.R.drawable.ms_add, "添加模型") {
                    try {
                        store.addManual(profile, input.text.toString())
                        input.setText("")
                        draw()
                    } catch (_: Exception) { input.error = "请检查模型名称" }
                }, LinearLayout.LayoutParams(px(48), px(48)))
            }, LinearLayout.LayoutParams(-1,-2).apply { topMargin = px(16) })
        }
        draw()
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { load() }
            override fun onViewDetachedFromWindow(v: View) { generation++ }
        })
    }

    private fun draw() {
        status.visibility = if (status.text.isEmpty()) View.GONE else View.VISIBLE
        rows.removeAllViews()
        val active = runCatching { store.active() }.getOrNull()?.takeIf { it.id == profile.id }
        val available = (remote.orEmpty() + store.manual(profile)).distinct()
        val names = (available + listOfNotNull(active?.model)).distinct()
        names.forEachIndexed { i, name ->
            val chosen = active?.model == name
            val missing = remote != null && name !in available
            val row = ui.text(if (missing) "$name · 列表中不可用" else name).apply {
                contentDescription = name
                gravity = Gravity.CENTER_VERTICAL
                setPadding(px(12), px(6), px(12), px(6))
                isEnabled = !missing
                if (!missing) setOnClickListener {
                    store.select(profile.id, name)
                    draw()
                    picked(profile.copy(model = name))
                }
            }
            row.colorKey("model:" + profile.id + ":" + name)
            rows.addView(row, ui.groupRow(row, i, names.size, chosen, GroupRole.CHOICE))
        }
    }

    private fun load() {
        val request = ++generation
        remote = null
        fetched(emptyList())
        refresh.isEnabled = false
        status.text = "正在获取模型…"
        draw()
        view.postDelayed({
            if (generation == request && !refresh.isEnabled) {
                generation++
                refresh.isEnabled = true
                status.text = "获取超时，请刷新"
            }
        }, 25000L)
        Thread {
            val result = runCatching { AiModels.fetch(profile.baseUrl, profile.protocol, store.key(profile)) }
            host.runOnUiThread {
                if (generation != request || !view.isAttachedToWindow) return@runOnUiThread
                refresh.isEnabled = true
                remote = result.getOrNull()
                fetched(remote.orEmpty())
                status.text = when {
                    remote == null -> "获取失败，请刷新"
                    remote.isNullOrEmpty() -> "列表为空，请刷新"
                    else -> ""
                }
                draw()
            }
        }.start()
    }
}

