package com.example.fixer

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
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

    private val ruRows = listOf("йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю")
    private val enRows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    private val symRows = listOf("1234567890", "-/:;()$&@\"", ".,?!'[]{}")
    private val emojiRows = listOf(
        listOf("😀","😃","😄","😁","😆","😅","😂","🤣"),
        listOf("😊","😇","🙂","😉","😍","🥰","😘","😋"),
        listOf("😎","🥳","😏","😒","😞","😔","😢","😭"),
        listOf("😤","😡","🤬","🤯","😳","🥵","🥶","😱")
    )

    private fun theme() = prefs.getInt("theme", 0)
    private fun size() = prefs.getInt("size", 1)

    private fun rowHeight() = when (size()) { 0 -> 110; 1 -> 130; else -> 150 }
    private fun keyTextSize() = when (size()) { 0 -> 18f; 1 -> 20f; else -> 22f }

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
        return GradientDrawable().apply {
            orientation = GradientDrawable.Orientation.TOP_BOTTOM
            when (t) {
                0 -> {
                    colors = intArrayOf(0x55FFFFFF.toInt(), 0x18FFFFFF.toInt())
                    setStroke(2, 0x66FFFFFF.toInt())
                }
                1 -> {
                    colors = intArrayOf(0xFF3A3A3C.toInt(), 0xFF2C2C2E.toInt())
                    setStroke(2, 0xFF4A4A4C.toInt())
                }
                else -> {
                    colors = intArrayOf(0xFFFFFFFF.toInt(), 0xFFE5E5EA.toInt())
                    setStroke(2, 0xFFCCCCCC.toInt())
                }
            }
            cornerRadius = 22f
        }
    }

    private fun keyTextColor(): Int = if (theme() == 2) 0xFF111111.toInt() else Color.WHITE

    private fun makeKey(text: String, weight: Float, textSize: Float, click: () -> Unit): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = textSize
        tv.gravity = Gravity.CENTER
        tv.setTextColor(keyTextColor())
        tv.background = keyBg()
        tv.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight).apply {
            setMargins(4, 5, 4, 5)
        }
        tv.setOnClickListener {
            click()
        }
        return tv
    }

    private fun bgDrawable(): GradientDrawable {
        return GradientDrawable().apply {
            orientation = GradientDrawable.Orientation.TOP_BOTTOM
            colors = when (theme()) {
                0 -> intArrayOf(0xCC1A1D28.toInt(), 0xE6101218.toInt())
                1 -> intArrayOf(0xFF1C1C1E.toInt(), 0xFF1C1C1E.toInt())
                else -> intArrayOf(0xFFE5E5EA.toInt(), 0xFFD1D1D6.toInt())
            }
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
            val themeNames = listOf("Стекло", "Тёмная", "Светлая")
            val sizeNames = listOf("Малый", "Средний", "Большой")

            val themeBtn = makeKey("Тема: ${themeNames[theme()]}", 1f, keyTextSize()) {
                prefs.edit().putInt("theme", (theme() + 1) % 3).apply()
                setInputView(onCreateInputView())
            }
            themeBtn.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
            root.addView(themeBtn)

            val sizeBtn = makeKey("Размер: ${sizeNames[size()]}", 1f, keyTextSize()) {
                prefs.edit().putInt("size", (size() + 1) % 3).apply()
                setInputView(onCreateInputView())
            }
            sizeBtn.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
            root.addView(sizeBtn)

            val backBtn = makeKey("Назад", 1f, keyTextSize()) {
                closePanels()
                setInputView(onCreateInputView())
            }
            backBtn.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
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
                listView.addView(makeKey("Пусто", 1f, keyTextSize()) {})
            } else {
                for (i in 0 until arr.length()) {
                    val text = arr.optString(i)
                    val preview = if (text.length > 40) text.substring(0, 40) + "…" else text
                    val b = makeKey(preview.replace("\n", " "), 1f, 18f) {
                        currentInputConnection?.commitText(text, 1)
                        closePanels()
                        setInputView(onCreateInputView())
                    }
                    b.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
                    listView.addView(b)
                }
            }
            scroll.addView(listView)
            root.addView(scroll)

            val bottom = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
            }
            bottom.addView(makeKey("Очистить", 1f, 18f) {
                prefs.edit().putString("clip_history", "[]").apply()
                setInputView(onCreateInputView())
            })
            bottom.addView(makeKey("Назад", 1f, 18f) {
                closePanels()
                setInputView(onCreateInputView())
            })
            root.addView(bottom)
            return root
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 90)
        }
        topBar.addView(makeKey("✨ Исправить", 3f, 18f) { fixText() })
        topBar.addView(makeKey("📋", 0.9f, 20f) {
            saveCurrentClipboard()
            clipboardPanel = true
            settingsPanel = false
            emojiPanel = false
            setInputView(onCreateInputView())
        })
        topBar.addView(makeKey("⚙", 0.9f, 22f) {
            settingsPanel = true
            clipboardPanel = false
            emojiPanel = false
            setInputView(onCreateInputView())
        })
        root.addView(topBar)

        if (emojiPanel) {
            for (row in emojiRows) {
                val rowView = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
                }
                for (e in row) {
                    rowView.addView(makeKey(e, 1f, 26f) {
                        currentInputConnection?.commitText(e, 1)
                    })
                }
                root.addView(rowView)
            }
            val bottom = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
            }
            bottom.addView(makeKey("ABC", 1.3f, 18f) {
                emojiPanel = false
                setInputView(onCreateInputView())
            })
            bottom.addView(makeKey("␣", 4f, keyTextSize()) {
                currentInputConnection?.commitText(" ", 1)
            })
            bottom.addView(makeKey("⌫", 1.3f, keyTextSize()) {
                currentInputConnection?.deleteSurroundingText(1, 0)
            })
            bottom.addView(makeKey("⏎", 1.3f, keyTextSize()) {
                currentInputConnection?.sendKeyEvent(
                    android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER)
                )
                currentInputConnection?.sendKeyEvent(
                    android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_ENTER)
                )
            })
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
                rowView.addView(makeKey("⇧", 1f, keyTextSize()) {
                    caps = !caps
                    setInputView(onCreateInputView())
                })
            }
            for (ch in row) {
                rowView.addView(makeKey(ch.toString(), 1f, keyTextSize()) {
                    val out = if (caps && !symbols) ch.toString().uppercase() else ch.toString()
                    currentInputConnection?.commitText(out, 1)
                })
            }
            if (index == 2) {
                rowView.addView(makeKey("⌫", 1f, keyTextSize()) {
                    val ic = currentInputConnection
                    val sel = ic?.getSelectedText()?.toString()
                    if (!sel.isNullOrEmpty()) ic.commitText("", 1)
                    else ic?.deleteSurroundingText(1, 0)
                })
            }
            root.addView(rowView)
        }

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rh)
        }
        bottom.addView(makeKey(if (symbols) "ABC" else "123", 1.1f, 18f) {
            symbols = !symbols
            emojiPanel = false
            setInputView(onCreateInputView())
        })
        bottom.addView(makeKey("🌐", 1f, 18f) {
            russian = !russian
            setInputView(onCreateInputView())
        })
        bottom.addView(makeKey("😊", 1f, 20f) {
            emojiPanel = true
            symbols = false
            setInputView(onCreateInputView())
        })
        if (!symbols) {
            bottom.addView(makeKey(",", 0.9f, keyTextSize()) {
                currentInputConnection?.commitText(",", 1)
            })
        }
        bottom.addView(makeKey("␣", if (symbols) 3.5f else 2.5f, keyTextSize()) {
            currentInputConnection?.commitText(" ", 1)
        })
        if (!symbols) {
            bottom.addView(makeKey(".", 0.9f, keyTextSize()) {
                currentInputConnection?.commitText(".", 1)
            })
        }
        bottom.addView(makeKey("⏎", 1.2f, 22f) {
            currentInputConnection?.sendKeyEvent(
                android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER)
            )
            currentInputConnection?.sendKeyEvent(
                android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_ENTER)
            )
        })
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
                    .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=$API_KEY")
                    .post(body)
                    .build()
                val resp = client.newCall(req).execute().body?.string() ?: return@Thread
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
                }
            } catch (_: Exception) {}
        }.start()
    }
}
