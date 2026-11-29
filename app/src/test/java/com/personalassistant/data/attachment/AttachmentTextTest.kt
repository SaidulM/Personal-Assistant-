package com.personalassistant.data.attachment

import org.junit.Assert.*
import org.junit.Test

class AttachmentTextTest {
    @Test fun readsBengaliText() {
        assertEquals("বাংলা", AttachmentText.read("বাংলা".byteInputStream()))
    }
    @Test fun rejectsOversizeAndBinary() {
        try { AttachmentText.read(ByteArray(AttachmentText.MAX_BYTES + 1) { 65 }.inputStream()); fail() }
        catch (_: IllegalArgumentException) { }
        try { AttachmentText.read(byteArrayOf(0, 1).inputStream()); fail() }
        catch (_: IllegalArgumentException) { }
    }
}
