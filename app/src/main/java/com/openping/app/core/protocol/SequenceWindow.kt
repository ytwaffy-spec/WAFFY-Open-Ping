package com.openping.app.core.protocol

/**
 * 256-bit sliding replay & deduplication window for unsigned 32-bit sequence numbers.
 * Safe across 32-bit integer wraparound.
 */
class SequenceWindow {
    enum class Status { ACCEPTED, DUPLICATE, OUT_OF_ORDER }

    data class Result(val status: Status, val gapCount: Int = 0)

    private var initialized = false
    private var maxSeq: Long = 0L
    private val words = LongArray(4)

    fun reset() {
        initialized = false
        maxSeq = 0L
        words.fill(0L)
    }

    fun record(rawSeq: Long): Result {
        val seq = rawSeq and 0xFFFFFFFFL
        if (!initialized) {
            initialized = true
            maxSeq = seq
            setBit(0)
            return Result(Status.ACCEPTED, 0)
        }

        // Signed 32-bit wrap-safe delta.
        val diff = (seq.toInt() - maxSeq.toInt())
        return when {
            diff == 0 -> Result(Status.DUPLICATE, 0)
            diff > 0 -> {
                val gap = diff - 1
                shiftLeft(diff)
                maxSeq = seq
                setBit(0)
                Result(Status.ACCEPTED, gap)
            }
            else -> {
                val age = -diff
                if (age >= WINDOW_SIZE || isBitSet(age)) {
                    Result(Status.DUPLICATE, 0)
                } else {
                    setBit(age)
                    Result(Status.OUT_OF_ORDER, 0)
                }
            }
        }
    }

    private fun isBitSet(offset: Int): Boolean {
        val wordIdx = offset ushr 6
        val bitIdx = offset and 63
        return (words[wordIdx] and (1L shl bitIdx)) != 0L
    }

    private fun setBit(offset: Int) {
        val wordIdx = offset ushr 6
        val bitIdx = offset and 63
        words[wordIdx] = words[wordIdx] or (1L shl bitIdx)
    }

    private fun shiftLeft(amount: Int) {
        if (amount >= WINDOW_SIZE) {
            words.fill(0L)
            return
        }
        val wordShift = amount ushr 6
        val bitShift = amount and 63
        val next = LongArray(4)
        for (i in 3 downTo 0) {
            val src = i - wordShift
            if (src < 0) continue
            var value = words[src] shl bitShift
            if (bitShift > 0 && src - 1 >= 0) {
                value = value or (words[src - 1] ushr (64 - bitShift))
            }
            next[i] = value
        }
        next.copyInto(words)
    }

    companion object {
        const val WINDOW_SIZE = 256
    }
}
