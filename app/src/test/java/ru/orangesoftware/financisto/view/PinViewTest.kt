// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.view

import android.os.Looper
import android.view.ContextThemeWrapper
import android.widget.Button
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import ru.orangesoftware.financisto.R
import ru.orangesoftware.financisto.utils.PinCodec
import java.util.concurrent.Executor

@RunWith(RobolectricTestRunner::class)
class PinViewTest {

    private fun themedContext() = ContextThemeWrapper(
        RuntimeEnvironment.getApplication(),
        R.style.AppTheme,
    )

    @Test
    fun nextStepMovesPbkdf2OffMainThreadAndBlocksOverlappingInput() {
        val queuedTasks = ArrayDeque<Runnable>()
        val manualExecutor = Executor { runnable -> queuedTasks.addLast(runnable) }
        val confirmedPins = mutableListOf<String>()
        val succeededPins = mutableListOf<String>()
        val listener = object : PinView.PinListener {
            override fun onConfirm(pinBase64: String) {
                confirmedPins.add(pinBase64)
            }

            override fun onSuccess(pinBase64: String) {
                succeededPins.add(pinBase64)
            }
        }

        val pinView = PinView(themedContext(), listener, null, R.layout.lock, manualExecutor)
        val root = pinView.view
        val digit1 = root.findViewById<Button>(R.id.b1)
        val digit2 = root.findViewById<Button>(R.id.b2)
        val okButton = root.findViewById<Button>(R.id.bClear)
        val clearButton = root.findViewById<Button>(R.id.bHelp)
        val firstField = root.findViewById<TextView>(R.id.result1)

        digit1.performClick()
        digit2.performClick()
        assertEquals("12", firstField.text.toString())

        okButton.performClick()
        assertEquals(1, queuedTasks.size)
        assertFalse(okButton.isEnabled)
        assertFalse(digit1.isEnabled)
        assertTrue(confirmedPins.isEmpty())

        digit2.performClick()
        clearButton.performClick()
        okButton.performClick()
        assertEquals("12", firstField.text.toString())
        assertEquals(1, queuedTasks.size)

        queuedTasks.removeFirst().run()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertTrue(okButton.isEnabled)
        assertTrue(digit1.isEnabled)
        assertEquals(1, confirmedPins.size)
        val encodedPin = confirmedPins.single()
        assertTrue(PinCodec.verify("12", encodedPin))

        digit1.performClick()
        digit2.performClick()
        okButton.performClick()
        assertEquals(1, queuedTasks.size)
        assertFalse(okButton.isEnabled)
        assertTrue(succeededPins.isEmpty())

        okButton.performClick()
        assertEquals(1, queuedTasks.size)

        queuedTasks.removeFirst().run()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertTrue(okButton.isEnabled)
        assertEquals(listOf(encodedPin), succeededPins)
    }

    @Test
    fun mismatchDoesNotUnlockAndReEnablesKeypad() {
        val queuedTasks = ArrayDeque<Runnable>()
        val manualExecutor = Executor { runnable -> queuedTasks.addLast(runnable) }
        val succeededPins = mutableListOf<String>()
        val encodedPin = PinCodec.encode("1234")
        val listener = object : PinView.PinListener {
            override fun onConfirm(pinBase64: String) = Unit

            override fun onSuccess(pinBase64: String) {
                succeededPins.add(pinBase64)
            }
        }

        val pinView = PinView(themedContext(), listener, encodedPin, R.layout.lock, manualExecutor)
        val root = pinView.view
        val digit1 = root.findViewById<Button>(R.id.b1)
        val digit2 = root.findViewById<Button>(R.id.b2)
        val digit9 = root.findViewById<Button>(R.id.b9)
        val clearButton = root.findViewById<Button>(R.id.bHelp)
        val okButton = root.findViewById<Button>(R.id.bClear)
        val firstField = root.findViewById<TextView>(R.id.result1)

        digit9.performClick()
        okButton.performClick()
        assertEquals(1, queuedTasks.size)
        assertFalse(okButton.isEnabled)

        digit1.performClick()
        clearButton.performClick()
        okButton.performClick()
        assertEquals("9", firstField.text.toString())
        assertEquals(1, queuedTasks.size)

        queuedTasks.removeFirst().run()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertTrue(okButton.isEnabled)
        assertTrue(succeededPins.isEmpty())

        clearButton.performClick()
        digit1.performClick()
        digit2.performClick()
        root.findViewById<Button>(R.id.b3).performClick()
        root.findViewById<Button>(R.id.b4).performClick()
        okButton.performClick()
        assertEquals(1, queuedTasks.size)

        queuedTasks.removeFirst().run()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(listOf(encodedPin), succeededPins)
    }
}
