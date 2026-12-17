package com.drdisagree.diskgram.presentation.gallery

import org.junit.Assert.*
import org.junit.Test

class ExternalCaptionsTest {
    @Test fun readsSrtAndWebVtt() {
        val srt = "1\r\n00:00:01,200 --> 00:00:02,900\r\n<i>Olá</i>\r\nMundo"
        assertEquals(Cue(1200, 2900, "Olá\nMundo"), captions(srt.byteInputStream()).single())
        val vtt = "WEBVTT\n\n00:03.000 --> 00:04.500 align:start\nVídeo"
        assertEquals(Cue(3000, 4500, "Vídeo"), captions(vtt.byteInputStream()).single())
        assertTrue(runCatching { captions("invalid".byteInputStream()) }.isFailure)
    }
}
