package dev.e9

import android.view.KeyEvent
import dev.e9.ui.PromptField
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class PromptFieldTest {
    private fun field(): Pair<PromptField, IntArray> {
        val calls = IntArray(2)
        val f = PromptField(RuntimeEnvironment.getApplication()).apply {
            onSubmit = { calls[0]++ }
            onBackWhenEmpty = { calls[1]++ }
        }
        return f to calls
    }

    private fun PromptField.key(action: Int, code: Int) = onKeyPreIme(code, KeyEvent(action, code))

    @Test
    fun theUpOfThePressThatOpenedTheFieldDoesNothing() {
        // The list opened this field on OK's DOWN; only the UP arrives here.
        val (f, calls) = field()
        f.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        f.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)
        assertEquals(listOf(0, 0), calls.toList())
    }

    @Test
    fun aWholePressSubmitsOrLeaves() {
        val (f, calls) = field()
        f.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        f.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(1, calls[0])
        f.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
        f.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)
        assertEquals(1, calls[1])
    }

    @Test
    fun backWithTextDeletesACharacter() {
        val (f, calls) = field()
        f.setText("ab")
        f.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
        f.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)
        assertEquals("a", f.text.toString())
        assertEquals(0, calls[1])
    }
}
