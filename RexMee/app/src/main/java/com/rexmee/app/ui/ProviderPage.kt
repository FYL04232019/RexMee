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
    private val message: (String) -> Unit
) {
    private val ui = HubWidgets(host, colors)
    private val fetched = mutableMapOf<String, List<String>>()
    private val presets = listOf("DeepSeek", "OpenAI", "Anthropic", "自定义")
    private var expanded: AiProfile? = null
    private var preset: String? = null
    private fun px(n: Int) = host.rexDp(n.toFloat()).toInt()
    private fun column() = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
    private fun collapse() { expanded = null; preset = null; render() }
    fun back() { if (expanded != null || preset != null) collapse() else exit() }

    fun add() {
        RexMeeDialogs.actions(host, "添加服务商", presets.map { label ->
            RexMeeDialogs.Action(label) {
                expanded = null
                preset = label
                render()
                (list.parent as? ScrollView)?.scrollTo(0, 0)
            }
        })
    }

    fun render() {
        fetched.clear()
        list.removeAllViews()
        val profiles = store.profiles()
        val current = runCatching { store.active().id }.getOrNull()
        val rows = mutableListOf<View>()
        if (preset != null) rows.add(form(null, current))
        for (profile in profiles) {
            val domain = URI(profile.baseUrl).host.orEmpty()
            val card = column()
            val header = LinearLayout(host).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(px(16), px(12), px(16), px(12))
                contentDescription = "${profile.name}，$domain"
                addView(column().apply {
                    addView(ui.subheading(profile.name))
                    addView(ui.caption(domain))
                }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(ui.text("⋮", 22f).apply {
                    gravity = Gravity.CENTER
                    contentDescription = "更多操作"
                    setOnClickListener {
                        RexMeeDialogs.actions(host, profile.name, listOf(
                            RexMeeDialogs.Action("测试连接") {
                                val selected = runCatching { store.active() }.getOrNull()
                                val model = selected?.takeIf { it.id == profile.id }?.model
                                    ?: store.manual(profile).firstOrNull() ?: fetched[profile.id]?.firstOrNull()
                                if (model == null) message("请展开服务商获取模型")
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
                }, LinearLayout.LayoutParams(px(44), px(44)))
                setOnClickListener {
                    preset = null
                    expanded = if (expanded?.id == profile.id) null else profile
                    render()
                }
            }
            card.addView(header)
            if (expanded?.id == profile.id) card.addView(form(profile, current))
            rows.add(card)
        }
        rows.forEachIndexed { i, row -> list.addView(row, ui.groupRow(row, i, rows.size)) }
        if (rows.isEmpty()) list.addView(ui.action("添加服务商") { add() })
    }

    private fun form(old: AiProfile?, current: String?): View {
        val box = column().apply { setPadding(px(14), px(8), px(14), px(14)) }
        fun section(title: String) {
            box.addView(ui.subheading(title).apply { setPadding(0, px(8), 0, px(8)) })
        }
        fun field(label: String, value: String) = ui.input(label).apply {
            setText(value)
            contentDescription = label
            val input = this
            box.addView(LinearLayout(host).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = roundedFill(host, colors.selected, 10f)
                setPadding(px(10), 0, px(8), 0)
                addView(ui.caption(label), LinearLayout.LayoutParams(px(76), -2))
                input.background = null
                input.minimumHeight = px(44)
                addView(input, LinearLayout.LayoutParams(0, -2, 1f))
            }, LinearLayout.LayoutParams(-1,-2).apply { topMargin = px(3) })
        }
        section("连接")
        val name = field("名称", old?.name ?: preset?.takeUnless { it == "自定义" }.orEmpty())
        val protocols = listOf("OpenAI Chat Completions", "Anthropic Messages")
        var index = if (old?.protocol == AiApiProtocol.ANTHROPIC_MESSAGES || preset == "Anthropic") 1 else 0
        val menu = column().apply { visibility = View.GONE }
        val protocol = ui.text("协议    " + protocols[index] + "  ⌄").apply {
            minimumHeight = px(44)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(10),0,px(10),0)
            setOnClickListener { menu.visibility = if (menu.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
        }
        box.addView(protocol)
        protocols.forEachIndexed { i, value ->
            menu.addView(ui.text(value).apply {
                minimumHeight = px(44)
                gravity = Gravity.CENTER_VERTICAL
                setOnClickListener {
                    index = i
                    protocol.text = "协议    $value  ⌄"
                    menu.visibility = View.GONE
                }
            })
        }
        box.addView(menu)
        val address = field("接口地址", old?.baseUrl ?: when (preset) {
            "DeepSeek" -> "https://api.deepseek.com"
            "OpenAI" -> "https://api.openai.com/v1"
            "Anthropic" -> "https://api.anthropic.com"
            else -> ""
        })
        val key = field("API Key", "").apply {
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
            }.view)
        } else box.addView(ui.caption("保存连接后可获取或手动添加模型"))
        box.addView(ui.row().apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(0, px(16), 0, 0)
            addView(ui.action("取消") { collapse() }.apply { setTextColor(colors.text) },
                LinearLayout.LayoutParams(-2,-2))
            addView(ui.action("保存", true) {
                try {
                    AiModels.origin(base())
                    val active = runCatching { store.active() }.getOrNull()
                    val saved = store.save(old?.id, name.text.toString(), api(), base(),
                        active?.takeIf { it.id == old?.id }?.model ?: AiPolicy.DEFAULT_MODEL,
                        key.text.toString(), emptyList())
                    if (active?.id == saved.id) changed()
                    if (old == null) { preset = null; expanded = saved; render() } else collapse()
                } catch (e: Exception) { message(e.message ?: "保存失败") }
            }, LinearLayout.LayoutParams(-2,-2))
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
    private val refresh = ui.text("刷新").apply { setTextColor(colors.accent); setOnClickListener { load() } }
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
            val input = ui.input("输入模型名称").apply { contentDescription = "输入模型名称" }
            view.addView(LinearLayout(host).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(input, LinearLayout.LayoutParams(0,-2,1f))
                addView(ui.iconAction(com.rexmee.app.R.drawable.ms_add, "添加模型") {
                    try {
                        store.addManual(profile, input.text.toString())
                        input.setText("")
                        draw()
                    } catch (_: Exception) { input.error = "请检查模型名称" }
                })
            })
        }
        draw()
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { load() }
            override fun onViewDetachedFromWindow(v: View) { generation++ }
        })
    }

    private fun draw() {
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
                if (!missing) setOnClickListener {
                    store.select(profile.id, name)
                    draw()
                    picked(profile.copy(model = name))
                }
            }
            rows.addView(row, ui.groupRow(row, i, names.size))
            if (chosen) row.background = roundedFill(host,
                if (android.graphics.Color.luminance(colors.surface) < 0.5f) 0xff284c76.toInt() else 0xffcfe3ff.toInt(), 10f)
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
