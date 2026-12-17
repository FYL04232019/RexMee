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
    private val test: (AiProfile) -> Unit, private val select: (AiProfile) -> Unit,
    private val message: (String) -> Unit
) {
    private val ui = HubWidgets(host, colors)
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
                if (profile.id == current) addView(ui.text("在用", 13f).apply { setTextColor(colors.accent) })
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
            box.addView(ui.caption(label))
            box.addView(this)
        }
        section("连接")
        val name = field("名称", old?.name ?: preset?.takeUnless { it == "自定义" }.orEmpty())
        val protocol = Spinner(host).apply {
            adapter = ArrayAdapter(host, android.R.layout.simple_spinner_dropdown_item,
                arrayOf("OpenAI Chat Completions", "Anthropic Messages"))
            setSelection(if (old?.protocol == AiApiProtocol.ANTHROPIC_MESSAGES || preset == "Anthropic") 1 else 0)
        }
        box.addView(ui.caption("协议"))
        box.addView(protocol, LinearLayout.LayoutParams(-1, px(48)))
        val address = field("Base URL", old?.baseUrl ?: when (preset) {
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
        fun api() = if (protocol.selectedItemPosition == 0) AiApiProtocol.OPENAI_CHAT else AiApiProtocol.ANTHROPIC_MESSAGES
        fun base() = address.text.toString().trim()
        section("模型")
        val selected = old?.let { store.selected(it) }.orEmpty().toMutableSet()
        val available = selected.toMutableSet()
        val choices = column()
        fun draw() {
            choices.removeAllViews()
            available.forEach { id ->
                val check = CheckBox(host).apply {
                    text = id
                    setTextColor(colors.text)
                    isChecked = id in selected
                    setOnCheckedChangeListener { _, on -> if (on) selected.add(id) else selected.remove(id) }
                }
                choices.addView(check, ui.groupRow(check, choices.childCount, available.size))
            }
        }
        val status = ui.caption("")
        val fetch = ui.action("获取模型") {}
        fetch.setOnClickListener {
            val url = base()
            val kind = api()
            val typed = key.text.toString()
            val secret = try {
                AiModels.origin(url)
                if (typed.isNotBlank()) AiPolicy.apiKey(typed) else {
                    require(old != null && AiModels.origin(old.baseUrl) == AiModels.origin(url))
                    store.key(old)
                }
            } catch (_: Exception) { status.text = "请检查地址并为当前域名填写 API Key"; return@setOnClickListener }
            fetch.isEnabled = false
            status.text = "正在获取模型…"
            Thread {
                val result = runCatching { AiModels.fetch(url, kind, secret) }
                host.runOnUiThread {
                    if (!fetch.isAttachedToWindow) return@runOnUiThread
                    fetch.isEnabled = true
                    status.text = ""
                    if (base() != url || api() != kind || typed != key.text.toString()) return@runOnUiThread
                    result.onSuccess {
                        available.clear()
                        available.addAll(selected)
                        available.addAll(it)
                        draw()
                    }.onFailure { status.text = "获取失败，已保留选择，可手动填写模型 ID" }
                }
            }.start()
        }
        box.addView(fetch)
        box.addView(status)
        val manual = field("模型 ID", "")
        fun includeManual() {
            if (manual.text.isBlank()) return
            val id = AiPolicy.model(manual.text.toString())
            selected.add(id)
            available.add(id)
            manual.setText("")
            draw()
        }
        box.addView(ui.action("添加模型") {
            try { includeManual() } catch (_: Exception) { message("请检查模型 ID") }
        })
        box.addView(choices)
        draw()
        if (old != null) {
            box.addView(ui.action("测试连接") { test(old) })
            if (old.id != current) box.addView(ui.action("使用此配置") { select(old) })
            box.addView(ui.action("删除配置") {
                RexMeeAlertBuilder(host).setTitle("删除 ${old.name}？")
                    .setMessage("将永久删除该配置及在此设备保存的密钥。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("删除") { _, _ ->
                        try {
                            store.remove(old.id)
                            if (current == old.id) changed()
                            collapse()
                        } catch (_: Exception) { message("删除失败") }
                    }.show()
            })
        }
        box.addView(ui.row().apply {
            gravity = Gravity.END
            addView(ui.action("取消") { collapse() }.apply { background = null })
            addView(ui.action("保存", true) {
                try {
                    includeManual()
                    val model = old?.model?.takeIf { it in selected } ?: selected.firstOrNull()
                    require(model != null) { "请选择或填写模型" }
                    AiModels.origin(base())
                    store.save(old?.id, name.text.toString(), api(), base(), model, key.text.toString(), selected.toList())
                    if (old != null && old.id == current) changed()
                    collapse()
                } catch (e: IllegalArgumentException) { message(e.message ?: "请检查配置") }
                catch (_: Exception) { message("保存失败，请检查配置") }
            })
        })
        return box
    }
}
