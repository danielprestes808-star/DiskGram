package com.drdisagree.diskgram.presentation.gallery

import org.junit.Assert.*
import org.junit.Test

class PhotoPrintTest {
    @Test fun comparableAtDifferentSizesAndSensitiveToColorAndDirection() {
        fun bars(width: Int, flip: Boolean = false) = photoPrint(IntArray(width * 40) {
            if ((it % width < width / 2) xor flip) 0x000000 else 0xffffff
        }, width, 40)
        assertTrue(bars(90).matches(bars(180)))
        assertFalse(bars(90).matches(bars(90, true)))
        assertFalse(photoPrint(intArrayOf(0xff0000), 1, 1).matches(photoPrint(intArrayOf(0x0000ff), 1, 1)))
    }
}
