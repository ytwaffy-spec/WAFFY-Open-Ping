package com.openping.app

import com.openping.app.core.protocol.SequenceWindow
import org.junit.Assert.assertEquals
import org.junit.Test

class SequenceWindowTest {
    @Test
    fun handlesInOrderDuplicatesAndOutOfOrder() {
        val win = SequenceWindow()
        assertEquals(SequenceWindow.Result(SequenceWindow.Status.ACCEPTED, 0), win.record(10))
        assertEquals(SequenceWindow.Result(SequenceWindow.Status.ACCEPTED, 0), win.record(11))
        assertEquals(SequenceWindow.Result(SequenceWindow.Status.DUPLICATE, 0), win.record(11))
        assertEquals(SequenceWindow.Result(SequenceWindow.Status.ACCEPTED, 2), win.record(14))
        assertEquals(SequenceWindow.Result(SequenceWindow.Status.OUT_OF_ORDER, 0), win.record(12))
        assertEquals(SequenceWindow.Result(SequenceWindow.Status.DUPLICATE, 0), win.record(12))
        assertEquals(SequenceWindow.Result(SequenceWindow.Status.OUT_OF_ORDER, 0), win.record(13))
    }

    @Test
    fun handlesWraparoundSafely() {
        val win = SequenceWindow()
        assertEquals(SequenceWindow.Status.ACCEPTED, win.record(0xFFFFFFFEL).status)
        assertEquals(SequenceWindow.Status.ACCEPTED, win.record(0xFFFFFFFFL).status)
        assertEquals(SequenceWindow.Status.ACCEPTED, win.record(0L).status)
        assertEquals(SequenceWindow.Status.DUPLICATE, win.record(0xFFFFFFFFL).status)
    }
}
