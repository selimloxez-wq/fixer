package com.example.fixer

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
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
    private val API_KEY = "ВСТАВЬ_КЛЮЧ_GEMINI"
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private var russian = false
    private var caps = false

    private val ruRows = listOf(
        "йцукенгшщзхъ",
        "фывапролджэ",
        "ячсмитьбю"
    )
    private val enRows = listOf(
        "qwertyuiop",
        "asdfghjkl",
        "zxcvbnm"
    )

    override fun onWindowShown() {
        super.onWindowShown()
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                window?.window?.setBackgroundBlurRadius(40)
            } catch (_: Exception) {}
        }
    }

    private fun keyBg(fill: Int, stroke: Int, radius: Float): GradientDrawable {
        return GradientDrawable().apply {
            setColor(fill)
            cornerRadius = radius
            setStroke(2, stroke)
        }
    }

    private fun makeKey(
        text: String,
        weight: Float,
        fill: Int,
        stroke: Int,
        textColor: Int = Color.WHITE,
        textSize: Float = 22f,
        onClick: () -> Unit
    ): TextView {
        val tv = TextView(this).apply {
            this.text = text
            this.textSize = textSize
            gravity = Gravity.CENTER
            setTextColor(textColor)
            background = keyBg(fill, stroke, 28f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight).apply {
                setMargins(6, 6, 6, 6)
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
        return tv
    }

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xB31C1C1E.toInt())
            setPadding(4, 4, 4, 12)
        }

        val fixBtn = makeKey(
            "✨ Исправить", 1f,
            0xFF2C2C2E.toInt(), 0xFF4A4A4C.toInt()
        ) { fixText() }
        fixBtn.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 110
        ).apply { setMargins(6, 6, 6, 8) }
        root.addView(fixBtn)

        val rows = if (russian) ruRows else enRows
        val rowHeight = 150

        for ((index, row) in rows.withIndex()) {
            val rowView = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, rowHeight
                )
            }

            if (index == 2) {
                rowView.addView(makeKey("⇧", 1f, 0xFF2C2C2E.toInt(), 0xFF4A4A4C.toInt()) {
                    caps = !caps
                    setInputView(onCreateInputView())
                })
            }

            for (ch in row) {
                rowView.addView(makeKey(
                    ch.toString(), 1f,
                    0xFF3A3A3C.toInt(), 0xFF4A4A4C.toInt()
                ) {
                    val out = if (caps) ch.toString().uppercase() else ch.toString().lowercase()
                    currentInputConnection?.commitText(out, 1)
                })
            }

            if (index == 2) {
                rowView.addView(makeKey("⌫", 1f, 0xFF2C2C2E.toInt(), 0xFF4A4A4C.toInt()) {
                    currentInputConnection?.deleteSurroundingText(1, 0)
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

        bottom.addView(makeKey("🌐", 1f, 0xFF2C2C2E.toInt(), 0xFF4A4A4C.toInt(), textSize = 20f) {
            russian = !russian
            setInputView(onCreateInputView())
        })
        bottom.addView(makeKey("␣", 4f, 0xFF3A3A3C.toInt(), 0xFF4A4A4C.toInt()) {
            currentInputConnection?.commitText(" ", 1)
        })
        bottom.addView(makeKey("⏎", 1.5f, 0xFF2C2C2E.toInt(), 0xFF4A4A4C.toInt(), textSize = 22f) {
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
