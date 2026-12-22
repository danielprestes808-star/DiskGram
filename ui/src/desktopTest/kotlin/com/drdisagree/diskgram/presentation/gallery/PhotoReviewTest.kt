package com.drdisagree.diskgram.presentation.gallery

import org.junit.Assert.*
import org.junit.Test

class PhotoReviewTest {
    @Test fun compareThumbnailsWithinAspectAndColorTolerance() {
        val original = PhotoSample("a", IntArray(256) { 0x101010 }, 1.0)
        assertTrue(original.similar(PhotoSample("b", IntArray(256) { 0x151515 },1.01)))
        assertFalse(original.similar(original.copy(aspect = 1.5)))
        assertFalse(original.similar(original.copy(rgb = IntArray(256) { 0xffffff })))
    }
}
