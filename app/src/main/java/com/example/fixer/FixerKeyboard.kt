package com.example.fixer

import android.content.ClipboardManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class FixerKeyboard : InputMethodService() {
    private val API_KEY="вставить"
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private var russian = false
    private var caps = false
    private var symbols = false
    private var emojiPanel = false

    private val ruRows = listOf("йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю")
    private val enRows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    private val symRows = listOf("1234567890", "-/:;()$&@\"", ".,?!'[]{}")
    private val emojiRows = listOf(
        listOf("😀","😃","😄","😁","😆","😅","😂","🤣"),
        listOf("😊","😇","🙂","😉","😍","🥰","😘","😋"),
        listOf("😎","🥳","😏","😒","😞","😔","😢","😭"),
        listOf("😤","😡","🤬","🤯","😳","🥵","🥶","😱")
    )

    private val handler = Handler(Looper.getMainLooper())
    private var repeatRunnable: Runnable? = null

    override fun onWindowShown() {
        super.onWindowShown()
        if (Build.VERSION.SDK_INT >= 31) {
            try { window?.window?.setBackgroundBlurRadius(60) } catch (_: Exception) {}
        }
    }

    private fun glassBg(stroke: Int, radius: Float): LayerDrawable {
        val base = GradientDrawable().apply {
            orientation = GradientDrawable.Orientation.TOP_BOTTOM
            colors = intArrayOf(0x55FFFFFF.toInt(), 0x18FFFFFF.toInt())
            cornerRadius = radius
            setStroke(2, stroke)
        }
        val highlight = GradientDrawable().apply {
            orientation = GradientDrawable.Orientation.TOP_BOTTOM
            colors = intArrayOf(0x44FFFFFF.toInt(), 0x00FFFFFF)
            cornerRadius = radius
        }
        return LayerDrawable(arrayOf(base, highlight))
    }

    private fun makeKey(
        text: String,
        weight: Float,
        textSize: Float = 26f,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            this.text = text
            this.textSize = textSize
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setShadowLayer(2f, 0f, 1f, 0x80000000.toInt())
            background = glassBg(0x66FFFFFF.toInt(), 28f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight).apply {
                setMargins(3, 4, 3, 4)
            }
            setOnClickListener { onClick() }
            setOnTouchListener { v, e ->
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(60).start()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        v.animate().scaleX(1f).scaleY(1f).setDuration(60).start()
                }
                false
            }
        }
    }

    private fun makeBackspace(weight: Float): TextView {
        val tv = makeKey("⌫", weight) {}
        tv.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(60).start()
                    currentInputConnection?.deleteSurroundingText(1, 0)
                    repeatRunnable = object : Runnable {
                        override fun run() {
                            currentInputConnection?.deleteSurroundingText(1, 0)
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
            true
        }
        return tv
    }

    private fun pasteClipboard() {
        try {
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            val text = cm.primaryClip?.getItemAt(0)?.text?.toString()
            if (!text.isNullOrEmpty()) currentInputConnection?.commitText(text, 1)
        } catch (_: Exception) {}
    }

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                orientation = GradientDrawable.Orientation.TOP_BOTTOM
                colors = intArrayOf(0xCC1A1D28.toInt(), 0xE6101218.toInt())
            }
            setPadding(2, 2, 2, 10)
        }

        val fixBtn = makeKey("✨ Исправить", 1f, 22f) { fixText() }
        fixBtn.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 110
        ).apply { setMargins(4, 4, 4, 6) }
        root.addView(fixBtn)

        val rowHeight = 170

        if (emojiPanel) {
            for (row in emojiRows) {
                val rowView = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, rowHeight
                    )
                }
                for (e in row) {
                    rowView.addView(makeKey(e, 1f, 30f) {
                        currentInputConnection?.commitText(e, 1)
                    })
                }
                root.addView(rowView)
            }

            val bottom = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, rowHeight
                )
            }
            bottom.addView(makeKey("ABC", 1.3f, 20f) {
                emojiPanel = false
                setInputView(onCreateInputView())
            })
            bottom.addView(makeKey("␣", 4f) {
                currentInputConnection?.commitText(" ", 1)
            })
            bottom.addView(makeBackspace(1.3f))
            bottom.addView(makeKey("⏎", 1.3f) {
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
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, rowHeight
                )
            }

            if (index == 2 && !symbols) {
                rowView.addView(makeKey("⇧", 1f) {
                    caps = !caps
                    setInputView(onCreateInputView())
                })
            }

            for (ch in row) {
                rowView.addView(makeKey(ch.toString(), 1f) {
                    val out = if (caps && !symbols) ch.toString().uppercase() else ch.toString()
                    currentInputConnection?.commitText(out, 1)
                })
            }

            if (index == 2) rowView.addView(makeBackspace(1f))
            root.addView(rowView)
        }

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, rowHeight
            )
        }

        bottom.addView(makeKey(if (symbols) "ABC" else "123", 1.1f, 18f) {
            symbols = !symbols
            emojiPanel = false
            setInputView(onCreateInputView())
        })
        bottom.addView(makeKey("🌐", 1f, 20f) {
            russian = !russian
            setInputView(onCreateInputView())
        })
        bottom.addView(makeKey("😊", 1f, 22f) {
            emojiPanel = true
            symbols = false
            setInputView(onCreateInputView())
        })
        bottom.addView(makeKey("📋", 1f, 20f) { pasteClipboard() })
        if (!symbols) {
            bottom.addView(makeKey(",", 0.9f) { currentInputConnection?.commitText(",", 1) })
        }
        bottom.addView(makeKey("␣", if (symbols) 3.5f else 2.5f) {
            currentInputConnection?.commitText(" ", 1)
        })
        if (!symbols) {
            bottom.addView(makeKey(".", 0.9f) { currentInputConnection?.commitText(".", 1) })
        }
        bottom.addView(makeKey("⏎", 1.2f, 26f) {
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
