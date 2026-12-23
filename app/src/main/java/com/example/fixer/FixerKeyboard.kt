package com.example.fixer

import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class FixerKeyboard : InputMethodService() {
    private val API_KEY = "ВСТАВЬ_СЮДА_КЛЮЧ_GEMINI"
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val rows = listOf(
        "йцукенгшщзхъ",
        "фывапролджэ",
        "ячсмитьбю"
    )

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF1E1E1E.toInt())
            setPadding(8, 8, 8, 8)
        }

        val fixBtn = Button(this).apply {
            text = "✨ Исправить"
            setOnClickListener { fixText() }
        }
        root.addView(fixBtn)

        val status = TextView(this).apply {
            text = "Fixer Keyboard"
            setTextColor(0xFFAAAAAA.toInt())
            textSize = 12f
            gravity = Gravity.CENTER
        }
        root.addView(status)

        for (row in rows) {
            val rowView = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            for (ch in row) {
                val b = Button(this).apply {
                    text = ch.toString()
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    setOnClickListener {
                        currentInputConnection?.commitText(ch.toString(), 1)
                    }
                }
                rowView.addView(b)
            }
            root.addView(rowView)
        }

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val space = Button(this).apply {
            text = "␣"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f)
            setOnClickListener {
                currentInputConnection?.commitText(" ", 1)
            }
        }
        val back = Button(this).apply {
            text = "⌫"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                currentInputConnection?.deleteSurroundingText(1, 0)
            }
        }
        val enter = Button(this).apply {
            text = "⏎"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                currentInputConnection?.sendKeyEvent(
                    android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER)
                )
                currentInputConnection?.sendKeyEvent(
                    android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_ENTER)
                )
            }
        }
        bottom.addView(space)
        bottom.addView(back)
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
                    put("contents", org.json.JSONArray().put(JSONObject().apply {
                        put("parts", org.json.JSONArray().put(JSONObject().apply {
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
