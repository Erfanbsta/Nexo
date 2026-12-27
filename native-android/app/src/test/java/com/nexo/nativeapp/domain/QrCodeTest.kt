package com.nexo.nativeapp.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class QrCodeTest {
    @Test fun picksTheSmallestVersionAndDrawsFinders() {
        val matrix = QrCode.encode("nexo")
        assertEquals(21, matrix.size)
        listOf(0 to 0, 14 to 0, 0 to 14).forEach { (x, y) ->
            for (i in 0..6) assertTrue(matrix[y][x + i] && matrix[y + i][x])
        }
    }

    @Test fun rejectsTextThatCannotFit() {
        assertThrows(IllegalArgumentException::class.java) { QrCode.encode("a".repeat(3000)) }
    }
}
