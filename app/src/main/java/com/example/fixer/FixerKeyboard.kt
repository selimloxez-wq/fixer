package com.example.fixer

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class FixerKeyboard : InputMethodService() {
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private var language = 0 // 0=RU, 1=EN, 2=TR
    private var caps = false
    private var symbols = false
    private var emojiPanel = false
    private var settingsPanel = false
    private var clipboardPanel = false
    private var snippetPanel = false

    private var lastOriginal: String? = null
    private var lastFixed: String? = null

    private lateinit var prefs: android.content.SharedPreferences
    private val handler = Handler(Looper.getMainLooper())
    private var repeatRunnable: Runnable? = null

    private val ruRows = listOf("йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю")
    private val enRows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    private val trRows = listOf("qwertyuıopğü", "asdfghjklşi", "zxcvbnmöç")
    private val symRows = listOf("1234567890", "-/:;()$&@\"", ".,?!'[]{}")
    private val emojiRows = listOf(
        listOf("😀","😃","😄","😁","😆","😅","😂","🤣"),
        listOf("😊","😇","🙂","😉","😍","🥰","😘","😋"),
        listOf("😎","🥳","😏","😒","😞","😔","😢","😭"),
        listOf("😤","😡","🤬","🤯","😳","🥵","🥶","😱")
    )

    private val themeNames = listOf("Синее", "Фиолетовое", "Зелёное", "Розовое", "Тёмное", "Светлое")
    private val defaultSnippets = listOf("привет", "как дела?", "ок", "спасибо", "позже", "на связи")

    private fun theme() = prefs.getInt("theme", 0)
    private fun clipboardEnabled() = prefs.getBoolean("clipboard_enabled", true)

    private fun rowHeight() = 100 + (prefs.getInt("sizeLevel", 50) * 0.8f).toInt()
    private fun keyTextSize() = when {
        rowHeight() < 120 -> 16f
        rowHeight() < 150 -> 19f
        else -> 22f
    }

    private fun click(action: () -> Unit): View.OnClickListener {
        return object : View.OnClickListener {
            override fun onClick(v: View) {
                action()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = getSharedPreferences("kb", Context.MODE_PRIVATE)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        saveCurrentClipboard()
    }

    private fun saveCurrentClipboard() {
        try {
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            val text = cm.primaryClip?.getItemAt(0)?.text?.toString()?.trim()
            if (text.isNullOrEmpty()) return
            val arr = JSONArray(prefs.getString("clip_history", "[]"))
            val list = mutableListOf<String>()
            for (i in 0 until arr.length()) list.add(arr.optString(i))
            list.remove(text)
            list.add(0, text)
            while (list.size > 10) list.removeAt(list.size - 1)
            val newArr = JSONArray()
            for (s in list) newArr.put(s)
            prefs.edit().putString("clip_history", newArr.toString()).apply()
        } catch (_: Exception) {}
    }

    private fun keyBg(): GradientDrawable {
        val t = theme()
        val top: Int
        val bottom: Int
        val stroke: Int
        when (t) {
            0 -> { top = 0x55FFFFFF.toInt(); bottom = 0x18FFFFFF.toInt(); stroke = 0x66FFFFFF.toInt() }
            1 -> { top = 0x66CC99FF.toInt(); bottom = 0x22AA66FF.toInt(); stroke = 0x80CC99FF.toInt() }
            2 -> { top = 0x6699FFCC.toInt(); bottom = 0x2255CC88.toInt(); stroke = 0x8099FFCC.toInt() }
            3 -> { top = 0x66FF99CC.toInt(); bottom = 0x22CC5588.toInt(); stroke = 0x80FF99CC.toInt() }
            4 -> { top = 0xFF3A3A3C.toInt(); bottom = 0xFF2C2C2E.toInt(); stroke = 0xFF4A4A4C.toInt() }
            else -> { top = 0xFFFFFFFF.toInt(); bottom = 0xFFE5E5EA.toInt(); stroke = 0xFFCCCCCC.toInt() }
        }
        return GradientDrawable().apply {
            orientation = GradientDrawable.Orientation.TOP_BOTTOM
            colors = intArrayOf(top, bottom)
            setStroke(2, stroke)
            cornerRadius = 24f
        }
    }

    private fun keyTextColor(): Int = if (theme() == 5) 0xFF111111.toInt() else Color.WHITE

    private fun makeKey(text: String, weight: Float, textSize: Float): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = textSize
        tv.gravity = Gravity.CENTER
        tv.setTextColor(keyTextColor())
        tv.background = keyBg()
        tv.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight).apply {
            setMargins(4, 5, 4, 5)
        }
        tv.setOnTouchListener(object : View.OnTouchListener {
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.93f).scaleY(0.93f).setDuration(60).start()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        v.animate().scaleX(1f).scaleY(1f).setDuration(60).start()
                }
                return false
            }
        })
        return tv
    }

    private fun deleteOnce() {
        val ic = currentInputConnection ?: return
        val et = ic.getExtractedText(ExtractedTextRequest(), 0)
        if (et != null && et.selectionStart != et.selectionEnd) {
            val start = minOf(et.selectionStart, et.selectionEnd)
            val end = maxOf(et.selectionStart, et.selectionEnd)
            ic.setSelection(start, start)
            ic.deleteSurroundingText(0, end - start)
        } else {
            ic.deleteSurroundingText(1, 0)
        }
    }

    private fun makeBackspace(weight: Float): TextView {
        val tv = makeKey("⌫", weight, keyTextSize())
        tv.setOnTouchListener(object : View.OnTouchListener {
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        v.animate().scaleX(0.93f).scaleY(0.93f).setDuration(60).start()
                        deleteOnce()
                        repeatRunnable = object : Runnable {
                            override fun run() {
                                deleteOnce()
                                handler.postDelayed(this, 60)
                            }
                        }
                        handler.postDelayed(repeatRunnable!!, 300)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.animate().scaleX(1f).scaleY(1f).setDuration(60).start()
                        repeatRunnable?.let { handler.removeCallbacks(it) }
                        repeatRunnable = null
                    }
                }
                return true
            }
        })
        return tv
    }

    private fun bgDrawable(): GradientDrawable {
        val t = theme()
        val c1: Int
        val c2: Int
        when (t) {
            0 -> { c1 = 0xCC1A1D28.toInt(); c2 = 0xE6101218.toInt() }
            1 -> { c1 = 0xCC1A1228.toInt(); c2 = 0xE6100818.toInt() }
            2 -> { c1 = 0xCC12281A.toInt(); c2 = 0xE6081810.toInt() }
            3 -> { c1 = 0xCC28121A.toInt(); c2 = 0xE6180810.toInt() }
            4 -> { c1 = 0xFF1C1C1E.toInt(); c2 = 0xFF1C1C1E.toInt() }
            else -> { c1 = 0xFFE5E5EA.toInt(); c2 = 0xFFD1D1D6.toInt() }
        }
        return GradientDrawable().apply {
            orientation = GradientDrawable.Orientation.TOP_BOTTOM
            colors = intArrayOf(c1, c2)
        }
    }

    private fun closePanels() {
        settingsPanel = false
        clipboardPanel = false
        emojiPanel = false
        snippetPanel = false
        symbols = false
    }

    private fun snippets(): MutableList<String> {
        val arr = JSONArray(prefs.getString("snippets", "[]"))
        val list = mutableListOf<String>()
        if (arr.length() == 0) list.addAll(defaultSnippets)
        else for (i in 0 until arr.length()) list.add(arr.optString(i))
        return list
    }

    private fun saveSnippets(list: List<String>) {
        val arr = JSONArray()
        for (s in list) arr.put(s)
        prefs.edit().putString("snippets", arr.toString()).apply()
    }

    private fun cleanup(text: String): String {
        var s = text
        s = s.replace(Regex("\\s+"), " ")
        s = s.replace(Regex("([,.!?;:])(?=[^\\s])"), "$1 ")
        s = s.replace(Regex("\\s+([,.!?;:])"), "$1")
        if (s.isNotEmpty()) s = s.replaceFirstChar { it.lowercase() }
        return s.trim()
    }

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = bgDrawable()
            setPadding(2, 2, 2, 8)
        }

        val rh = rowHeight()

        if (settingsPanel) {
            val themeBtn = makeKey("Стекло: ${themeNames[theme()]}", 1f, keyTextSize())
            themeBtn.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
            themeBtn.setOnClickListener(click {
                prefs.edit().putInt("theme", (theme() + 1) % themeNames.size).apply()
                setInputView(onCreateInputView())
            })
            root.addView(themeBtn)

            val clipBtn = makeKey(
                "Буфер: ${if (clipboardEnabled()) "Вкл" else "Выкл"}", 1f, keyTextSize()
            )
            clipBtn.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
            clipBtn.setOnClickListener(click {
                prefs.edit().putBoolean("clipboard_enabled", !clipboardEnabled()).apply()
                setInputView(onCreateInputView())
            })
            root.addView(clipBtn)

            val sizeLabel = makeKey("Размер клавиш", 1f, keyTextSize())
            sizeLabel.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
            root.addView(sizeLabel)

            val seek = SeekBar(this).apply {
                max = 100
                progress = prefs.getInt("sizeLevel", 50)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {}
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {
                        prefs.edit().putInt("sizeLevel", sb?.progress ?: 50).apply()
                        setInputView(onCreateInputView())
                    }
                })
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            root.addView(seek)

            val backBtn = makeKey("Назад", 1f, keyTextSize())
            backBtn.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
            backBtn.setOnClickListener(click {
                closePanels()
                setInputView(onCreateInputView())
            })
            root.addView(backBtn)
            return root
        }

        if (clipboardPanel) {
            val scroll = ScrollView(this).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            }
            val listView = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val arr = JSONArray(prefs.getString("clip_history", "[]"))
            if (arr.length() == 0) {
                val empty = makeKey("Пусто", 1f, keyTextSize())
                empty.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
                listView.addView(empty)
            } else {
                for (i in 0 until arr.length()) {
                    val text = arr.optString(i)
                    val preview = if (text.length > 40) text.substring(0, 40) + "…" else text
                    val b = makeKey(preview.replace("\n", " "), 1f, 18f)
                    b.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
                    b.setOnClickListener(click {
                        currentInputConnection?.commitText(text, 1)
                        closePanels()
                        setInputView(onCreateInputView())
                    })
                    listView.addView(b)
                }
            }
            scroll.addView(listView)
            root.addView(scroll)

            val bottom = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
            }
            val clearBtn = makeKey("Очистить", 1f, 18f)
            clearBtn.setOnClickListener(click {
                prefs.edit().putString("clip_history", "[]").apply()
                setInputView(onCreateInputView())
            })
            bottom.addView(clearBtn)
            val backBtn = makeKey("Назад", 1f, 18f)
            backBtn.setOnClickListener(click {
                closePanels()
                setInputView(onCreateInputView())
            })
            bottom.addView(backBtn)
            root.addView(bottom)
            return root
        }

        if (snippetPanel) {
            val scroll = ScrollView(this).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            }
            val listView = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val list = snippets()
            for (s in list) {
                val preview = if (s.length > 40) s.substring(0, 40) + "…" else s
                val b = makeKey(preview.replace("\n", " "), 1f, 18f)
                b.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
                b.setOnClickListener(click {
                    currentInputConnection?.commitText(s, 1)
                    closePanels()
                    setInputView(onCreateInputView())
                })
                listView.addView(b)
            }
            scroll.addView(listView)
            root.addView(scroll)

            val bottom = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
            }
            val addBtn = makeKey("+ из буфера", 1.3f, 16f)
            addBtn.setOnClickListener(click {
                try {
                    val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                    val text = cm.primaryClip?.getItemAt(0)?.text?.toString()?.trim()
                    if (!text.isNullOrEmpty()) {
                        val l = snippets().toMutableList()
                        if (!l.contains(text)) l.add(text)
                        saveSnippets(l)
                        setInputView(onCreateInputView())
                    }
                } catch (_: Exception) {}
            })
            bottom.addView(addBtn)
            val backBtn = makeKey("Назад", 1f, 18f)
            backBtn.setOnClickListener(click {
                closePanels()
                setInputView(onCreateInputView())
            })
            bottom.addView(backBtn)
            root.addView(bottom)
            return root
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 90)
        }
        val fixBtn = makeKey("✨ Исправить", 2.5f, 18f)
        fixBtn.setOnClickListener(click { fixText() })
        topBar.addView(fixBtn)

        val undoBtn = makeKey("↶", 0.8f, 22f)
        undoBtn.setOnClickListener(click { undo() })
        topBar.addView(undoBtn)

        val snipBtn = makeKey("⚡", 0.8f, 22f)
        snipBtn.setOnClickListener(click {
            snippetPanel = true
            settingsPanel = false
            clipboardPanel = false
            emojiPanel = false
            setInputView(onCreateInputView())
        })
        topBar.addView(snipBtn)

        if (clipboardEnabled()) {
            val clipBtn = makeKey("📋", 0.8f, 20f)
            clipBtn.setOnClickListener(click {
                saveCurrentClipboard()
                clipboardPanel = true
                settingsPanel = false
                emojiPanel = false
                snippetPanel = false
                setInputView(onCreateInputView())
            })
            topBar.addView(clipBtn)
        }

        val setBtn = makeKey("⚙", 0.8f, 22f)
        setBtn.setOnClickListener(click {
            settingsPanel = true
            clipboardPanel = false
            emojiPanel = false
            snippetPanel = false
            setInputView(onCreateInputView())
        })
        topBar.addView(setBtn)
        root.addView(topBar)

        if (emojiPanel) {
            for (row in emojiRows) {
                val rowView = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
                }
                for (e in row) {
                    val b = makeKey(e, 1f, 26f)
                    b.setOnClickListener(click { currentInputConnection?.commitText(e, 1) })
                    rowView.addView(b)
                }
                root.addView(rowView)
            }
            val bottom = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
            }
            val abc = makeKey("ABC", 1.3f, 18f)
            abc.setOnClickListener(click {
                emojiPanel = false
                setInputView(onCreateInputView())
            })
            bottom.addView(abc)
            val space = makeKey("␣", 5f, keyTextSize())
            space.setOnClickListener(click { currentInputConnection?.commitText(" ", 1) })
            bottom.addView(space)
            bottom.addView(makeBackspace(1.3f))
            val enter = makeKey("⏎", 1.3f, keyTextSize())
            enter.setOnClickListener(click {
                currentInputConnection?.sendKeyEvent(
                    android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER)
                )
                currentInputConnection?.sendKeyEvent(
                    android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_ENTER)
                )
            })
            bottom.addView(enter)
            root.addView(bottom)
            return root
        }

        val rows = when {
            symbols -> symRows
            language == 0 -> ruRows
            language == 1 -> enRows
            else -> trRows
        }

        for ((index, row) in rows.withIndex()) {
            val rowView = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
            }
            if (index == 2 && !symbols) {
                val shift = makeKey("⇧", 1f, keyTextSize())
                shift.setOnClickListener(click {
                    caps = !caps
                    setInputView(onCreateInputView())
                })
                rowView.addView(shift)
            }
            for (ch in row) {
                val b = makeKey(ch.toString(), 1f, keyTextSize())
                b.setOnClickListener(click {
                    val out = if (caps && !symbols) ch.toString().uppercase() else ch.toString().lowercase()
                    currentInputConnection?.commitText(out, 1)
                })
                rowView.addView(b)
            }
            if (index == 2) rowView.addView(makeBackspace(1f))
            root.addView(rowView)
        }

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
        }
        val symBtn = makeKey(if (symbols) "ABC" else "123", 1.1f, 18f)
        symBtn.setOnClickListener(click {
            symbols = !symbols
            emojiPanel = false
            setInputView(onCreateInputView())
        })
        bottom.addView(symBtn)

        val langBtn = makeKey("🌐", 1f, 18f)
        langBtn.setOnClickListener(click {
            language = (language + 1) % 3
            setInputView(onCreateInputView())
        })
        bottom.addView(langBtn)

        val emojiBtn = makeKey("😊", 1f, 20f)
        emojiBtn.setOnClickListener(click {
            emojiPanel = true
            symbols = false
            setInputView(onCreateInputView())
        })
        bottom.addView(emojiBtn)

        if (!symbols) {
            val comma = makeKey(",", 0.9f, keyTextSize())
            comma.setOnClickListener(click { currentInputConnection?.commitText(",", 1) })
            bottom.addView(comma)
        }

        val space = makeKey("␣", if (symbols) 4f else 3.2f, keyTextSize())
        space.setOnTouchListener(object : View.OnTouchListener {
            var downX = 0f
            var startSel = 0
            var moved = false
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                val ic = currentInputConnection ?: return false
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = e.x
                        moved = false
                        val et = ic.getExtractedText(ExtractedTextRequest(), 0)
                        startSel = et?.selectionStart ?: 0
                        v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(60).start()
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = e.x - downX
                        if (abs(dx) > 40f) {
                            moved = true
                            val delta = (dx / 30f).toInt()
                            val newPos = (startSel + delta).coerceAtLeast(0)
                            ic.setSelection(newPos, newPos)
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.animate().scaleX(1f).scaleY(1f).setDuration(60).start()
                        if (!moved) {
                            ic.commitText(" ", 1)
                        }
                    }
                }
                return true
            }
        })
        bottom.addView(space)

        if (!symbols) {
            val dot = makeKey(".", 0.9f, keyTextSize())
            dot.setOnClickListener(click { currentInputConnection?.commitText(".", 1) })
            bottom.addView(dot)
        }

        val enter = makeKey("⏎", 1.2f, 22f)
        enter.setOnClickListener(click {
            currentInputConnection?.sendKeyEvent(
                android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER)
            )
            currentInputConnection?.sendKeyEvent(
                android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_ENTER)
            )
        })
        bottom.addView(enter)
        root.addView(bottom)

        return root
    }

    private fun undo() {
        val ic = currentInputConnection ?: return
        val orig = lastOriginal ?: return
        val fixed = lastFixed ?: return
        val before = ic.getTextBeforeCursor(fixed.length, 0)?.toString() ?: return
        if (before == fixed) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(fixed.length, 0)
            ic.commitText(orig, 1)
            ic.endBatchEdit()
            lastOriginal = null
            lastFixed = null
        }
    }

    private fun fixText() {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(10000, 0)?.toString() ?: return
        if (before.isBlank()) return

        Thread {
            try {
                val body = FormBody.Builder()
                    .add("text", before)
                    .add("language", "ru-RU")
                    .build()
                val req = Request.Builder()
                    .url("https://api.languagetool.org/v2/check")
                    .post(body)
                    .build()
                val resp = client.newCall(req).execute().body?.string() ?: "{}"
                val matches = JSONObject(resp).optJSONArray("matches") ?: JSONArray()
                val list = mutableListOf<JSONObject>()
                for (i in 0 until matches.length()) list.add(matches.getJSONObject(i))
                list.sortByDescending { it.optInt("offset", 0) }

                val sb = StringBuilder(before)
                for (m in list) {
                    val offset = m.optInt("offset", 0)
                    val length = m.optInt("length", 0)
                    val repls = m.optJSONArray("replacements")
                    if (repls != null && repls.length() > 0) {
                        val value = repls.getJSONObject(0).optString("value", "")
                        if (offset >= 0 && offset + length <= sb.length) {
                            sb.replace(offset, offset + length, value)
                        }
                    }
                }
                var fixed = cleanup(sb.toString())

                if (fixed.isNotEmpty()) {
                    lastOriginal = before
                    lastFixed = fixed
                    ic.beginBatchEdit()
                    ic.deleteSurroundingText(before.length, 0)
                    ic.commitText(fixed, 1)
                    ic.endBatchEdit()
                }
            } catch (e: Exception) {
                ic.commitText("\n[ERR: ${e.message}]", 1)
            }
        }.start()
    }
}
