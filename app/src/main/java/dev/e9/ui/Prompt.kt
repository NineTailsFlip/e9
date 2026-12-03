package dev.e9.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.autofill.AutofillManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import life.furrer.nine.core.ui.Dimens
import life.furrer.nine.core.ui.HintBar
import life.furrer.nine.core.ui.NineActivity
import life.furrer.nine.core.ui.Palette
import life.furrer.nine.core.ui.dp

/** An EditText that sees OK and Back *before* the input method — [onKeyPreIme] is the one hook
 *  Android calls ahead of it — so OK submits instead of typing a space, and Back on an empty
 *  field leaves (as L9's rename field). With text, Back deletes one character.
 *
 *  Both act on the key's UP, and only on an UP whose DOWN this field saw: the lists open a field
 *  on OK's DOWN, so the UP of that same press arrives here a moment later and would otherwise
 *  close the field at once, empty. */
class PromptField(context: Context) : EditText(context) {
    var onSubmit: () -> Unit = {}
    var onBackWhenEmpty: () -> Unit = {}
    private var downKey = 0

    override fun onKeyPreIme(keyCode: Int, event: KeyEvent): Boolean =
        handleOwnKey(event) || super.onKeyPreIme(keyCode, event)

    /** True for the UP of a press that started here; remembers the DOWN. */
    private fun completes(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.repeatCount == 0) downKey = event.keyCode
            return false
        }
        val mine = event.action == KeyEvent.ACTION_UP && downKey == event.keyCode && !event.isCanceled
        if (event.action == KeyEvent.ACTION_UP) downKey = 0
        return mine
    }

    fun handleOwnKey(event: KeyEvent): Boolean = when (event.keyCode) {
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
            if (completes(event)) onSubmit()
            true
        }
        KeyEvent.KEYCODE_BACK -> if (text.isEmpty()) {
            if (completes(event)) onBackWhenEmpty()
            true
        } else {
            downKey = 0
            if (event.action == KeyEvent.ACTION_DOWN) text.delete(text.length - 1, text.length)
            true
        }
        else -> false
    }
}

/** The screen every E9 field uses: a small grey heading, a line of explanation, the field, the
 *  hint bar. Secrets (passwords, keys) are masked, kept out of Autofill and off screenshots. */
abstract class PromptScreen : NineActivity() {
    protected lateinit var field: PromptField
    protected lateinit var message: TextView
    protected lateinit var hintBar: HintBar

    protected abstract val heading: String
    protected open val explanation: String = ""
    protected open val secret: Boolean = false
    protected open val inputType: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    protected open val hintText: String = "ok keep · ‹ delete / cancel"
    protected abstract fun onSubmit(text: String)
    protected open fun onCancel() = finish()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (secret) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val title = TextView(this).apply {
            text = heading
            textSize = 13f
            setTextColor(Palette.GRAY_MUTED)
            setPadding(dp(Dimens.SIDE_PADDING_DP), dp(16), dp(Dimens.SIDE_PADDING_DP), dp(6))
        }
        val about = TextView(this).apply {
            text = explanation
            textSize = 15f
            setTextColor(Palette.GRAY_DIM)
            setPadding(dp(Dimens.SIDE_PADDING_DP), dp(4), dp(Dimens.SIDE_PADDING_DP), dp(8))
            visibility = if (explanation.isEmpty()) View.GONE else View.VISIBLE
        }
        field = PromptField(this).apply {
            inputType = if (secret) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else this@PromptScreen.inputType
            setSingleLine()
            textSize = 20f
            setTextColor(Color.WHITE)
            setBackgroundColor(Palette.BLACK)
            setPadding(dp(Dimens.SIDE_PADDING_DP), dp(6), dp(Dimens.SIDE_PADDING_DP), dp(6))
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            onSubmit = { this@PromptScreen.onSubmit(text.toString()) }
            onBackWhenEmpty = { onCancel() }
        }
        message = TextView(this).apply {
            textSize = 15f
            setTextColor(Palette.WHITE)
            setPadding(dp(Dimens.SIDE_PADDING_DP), dp(8), dp(Dimens.SIDE_PADDING_DP), dp(8))
            visibility = View.GONE
        }
        hintBar = HintBar(this).apply { setText(hintText) }
        setContentView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Palette.BLACK)
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                addView(title)
                addView(about)
                addView(field, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                addView(View(this@PromptScreen).apply { setBackgroundColor(Palette.GRAY_FAINT) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
                addView(message)
                addView(View(this@PromptScreen), LinearLayout.LayoutParams(0, 0, 1f))
                addView(hintBar)
            },
        )
        field.requestFocus()
    }

    protected fun showMessage(text: String) {
        message.text = text
        message.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
    }

    override fun onDestroy() {
        super.onDestroy()
        getSystemService(AutofillManager::class.java)?.cancel()
    }

    /** With the field focused the IME sees keys first; this is for the ones it lets through. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        field.handleOwnKey(event) || super.dispatchKeyEvent(event)
}

/** One line of text returned to the caller: an address, a subject, a password. */
class PromptActivity : PromptScreen() {
    override val heading: String get() = intent.getStringExtra(EXTRA_TITLE).orEmpty()
    override val explanation: String get() = intent.getStringExtra(EXTRA_EXPLANATION).orEmpty()
    override val inputType: Int get() = intent.getIntExtra(EXTRA_INPUT_TYPE, super.inputType)
    override val secret: Boolean get() = intent.getBooleanExtra(EXTRA_SECRET, false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        field.setText(savedInstanceState?.getString(EXTRA_TEXT) ?: intent.getStringExtra(EXTRA_TEXT).orEmpty())
        field.setSelection(field.text.length)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(EXTRA_TEXT, field.text.toString())
    }

    override fun onSubmit(text: String) {
        setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_TEXT, text.trim()))
        finish()
    }

    companion object {
        const val EXTRA_TEXT = "text"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_EXPLANATION = "explanation"
        private const val EXTRA_INPUT_TYPE = "inputType"
        private const val EXTRA_SECRET = "secret"

        fun intent(context: Context, title: String, text: String, explanation: String = "", inputType: Int? = null, secret: Boolean = false): Intent =
            Intent(context, PromptActivity::class.java)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_TEXT, text)
                .putExtra(EXTRA_EXPLANATION, explanation)
                .putExtra(EXTRA_SECRET, secret)
                .apply { if (inputType != null) putExtra(EXTRA_INPUT_TYPE, inputType) }
    }
}
