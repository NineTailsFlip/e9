package dev.e9.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import life.furrer.nine.core.ui.Dimens
import life.furrer.nine.core.ui.HintBar
import life.furrer.nine.core.ui.NineActivity
import life.furrer.nine.core.ui.Palette
import life.furrer.nine.core.ui.dp

/** A message's text, several lines, typed with the phone's keyboard (K9). Unlike a one-line
 *  field, OK makes a new line here (the keyboard's Enter); the Menu key keeps the text and goes
 *  back, Back with nothing typed goes back too (keeping what was there). */
class TextActivity : NineActivity() {

    private lateinit var field: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val heading = TextView(this).apply {
            text = "Text"
            textSize = 13f
            setTextColor(Palette.GRAY_MUTED)
            setPadding(dp(Dimens.SIDE_PADDING_DP), dp(12), dp(Dimens.SIDE_PADDING_DP), dp(4))
        }
        field = object : EditText(this) {
            // The Menu key is taken before the keyboard can: it keeps the text.
            override fun onKeyPreIme(keyCode: Int, event: KeyEvent): Boolean {
                if (keyCode == KeyEvent.KEYCODE_MENU) {
                    if (event.action == KeyEvent.ACTION_UP) done()
                    return true
                }
                // Back deletes the character before the cursor; with nothing typed it leaves.
                if (keyCode == KeyEvent.KEYCODE_BACK) {
                    if (text.isEmpty()) {
                        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) finish()
                    } else if (event.action == KeyEvent.ACTION_DOWN) {
                        val at = selectionStart.coerceAtLeast(0)
                        if (at > 0) text.delete(at - 1, at)
                    }
                    return true
                }
                return super.onKeyPreIme(keyCode, event)
            }
        }.apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            gravity = Gravity.TOP or Gravity.START
            textSize = 17f
            setTextColor(Color.WHITE)
            setBackgroundColor(Palette.BLACK)
            setPadding(dp(Dimens.SIDE_PADDING_DP), dp(4), dp(Dimens.SIDE_PADDING_DP), dp(4))
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            setText(savedInstanceState?.getString(STATE) ?: intent.getStringExtra(PromptActivity.EXTRA_TEXT).orEmpty())
            setSelection(0)
        }
        val hint = HintBar(this).apply { setText("menu key: done · ok new line · ‹ delete") }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.BLACK)
            addView(heading)
            addView(field, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(hint)
        })
        field.requestFocus()
    }

    private fun done() {
        setResult(Activity.RESULT_OK, Intent().putExtra(PromptActivity.EXTRA_TEXT, field.text.toString()))
        finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE, field.text.toString())
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_MENU) {
            if (event.action == KeyEvent.ACTION_UP) done()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    companion object {
        private const val STATE = "text"
        fun intent(context: Context, text: String): Intent = Intent(context, TextActivity::class.java).putExtra(PromptActivity.EXTRA_TEXT, text)
    }
}
