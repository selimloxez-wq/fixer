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
import android.widget.TextView
import android.widget.Toast
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class FixerKeyboard : InputMethodService() {
    private val API_KEY = "AQ.Ab8RN6JOIqiBFfeI5L7-XmnYPgA6aMTT3_mvd82kcDXKhjIWsA"
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private var russian = false
    private var caps = false
    private var symbols = false
    private var emojiPanel = false
    private var settingsPanel = false
    private var clipboardPanel = false

    private lateinit var prefs: android.content.SharedPreferences
    private val handler = Handler(Looper.getMainLooper())
    private var repeatRunnable: Runnable? = null

    private val ruRows = listOf("йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю")
    private val enRows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    private val symRows = listOf("1234567890", "-/:;()$&@\"", ".,?!'[]{}")
    private val emojiRows = listOf(
        listOf("😀","😃","😄","😁","😆","😅","😂","🤣"),
        listOf("😊","😇","🙂","😉","😍","🥰","😘","😋"),
        listOf("😎","🥳","😏","😒","😞","😔","😢","😭"),
        listOf("😤","😡","🤬","🤯","😳","🥵","🥶","😱")
    )

    private val themeNames = listOf("Синее", "Фиолетовое", "Зелёное", "Розовое", "Тёмное", "Светлое")

    private fun theme() = prefs.getInt("theme", 0)
    private fun size() = prefs.getInt("size", 1)

    private fun rowHeight() = when (size()) { 0 -> 110; 1 -> 130; else -> 150 }
    private fun keyTextSize() = when (size()) { 0 -> 18f; 1 -> 20f; else -> 22f }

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
            cornerRadius = 22f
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
                    MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(60).start()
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
                        v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(60).start()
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
        symbols = false
    }

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = bgDrawable()
            setPadding(2, 2, 2, 8)
        }

        val rh = rowHeight()

        if (settingsPanel) {
            val sizeNames = listOf("Малый", "Средний", "Большой")

            val themeBtn = makeKey("Стекло: ${themeNames[theme()]}", 1f, keyTextSize())
            themeBtn.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
            themeBtn.setOnClickListener(click {
                prefs.edit().putInt("theme", (theme() + 1) % themeNames.size).apply()
                setInputView(onCreateInputView())
            })
            root.addView(themeBtn)

            val sizeBtn = makeKey("Размер: ${sizeNames[size()]}", 1f, keyTextSize())
            sizeBtn.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
            sizeBtn.setOnClickListener(click {
                prefs.edit().putInt("size", (size() + 1) % 3).apply()
                setInputView(onCreateInputView())
            })
            root.addView(sizeBtn)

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

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 90)
        }
        val fixBtn = makeKey("✨ Исправить", 3f, 18f)
        fixBtn.setOnClickListener(click { fixText() })
        topBar.addView(fixBtn)

        val clipBtn = makeKey("📋", 0.9f, 20f)
        clipBtn.setOnClickListener(click {
            saveCurrentClipboard()
            clipboardPanel = true
            settingsPanel = false
            emojiPanel = false
            setInputView(onCreateInputView())
        })
        topBar.addView(clipBtn)

        val setBtn = makeKey("⚙", 0.9f, 22f)
        setBtn.setOnClickListener(click {
            settingsPanel = true
            clipboardPanel = false
            emojiPanel = false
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
            val space = makeKey("␣", 4f, keyTextSize())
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
            russian -> ruRows
            else -> enRows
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
                    val out = if (caps && !symbols) ch.toString().uppercase() else ch.toString()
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
            russian = !russian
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

        val space = makeKey("␣", if (symbols) 3.5f else 2.5f, keyTextSize())
        space.setOnClickListener(click { currentInputConnection?.commitText(" ", 1) })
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

    private fun fixText() {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(10000, 0)?.toString() ?: return
        if (before.isBlank()) return

        Thread {
            try {
                val prompt = "Исправь орфографию, пунктуацию и стиль. Верни только исправленный текст без пояснений:\n$before"
                val json = JSONObject().apply {
                    put("contents", JSONArray().put(JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().apply {
                            put("text", prompt)
                        }))
                    }))
                }
                val body = json.toString().toRequestBody("application/json".toMediaType())
                val req = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent")
                    .addHeader("x-goog-api-key", API_KEY)
                    .post(body)
                    .build()
                val resp = client.newCall(req).execute().body?.string() ?: ""
                if (resp.contains("\"error\"")) {
                    handler.post {
                        Toast.makeText(
                            this@FixerKeyboard,
                            "API error: " + resp.take(300),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    return@Thread
                }
                val fixed = JSONObject(resp)
                    .optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")?.optJSONObject(0)
                    ?.optString("text")?.trim()
                if (!fixed.isNullOrEmpty()) {
                    ic.beginBatchEdit()
                    ic.deleteSurroundingText(before.length, 0)
                    ic.commitText(fixed, 1)
                    ic.endBatchEdit()
                } else {
                    handler.post {
                        Toast.makeText(
                            this@FixerKeyboard,
                            "Пустой ответ: " + resp.take(300),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            } catch (e: Exception) {
                handler.post {
                    Toast.makeText(
                        this@FixerKeyboard,
                        "Ошибка: " + e.message,
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }.start()
    }
}
