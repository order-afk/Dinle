package app.dinle.core.text

import org.junit.Assert.assertEquals
import org.junit.Test

class TextCleanerTest {
    @Test
    fun nfdBecomesNfc() {
        val nfd = "şehir"
        assertEquals("şehir", TextCleaner.clean(nfd))
        assertEquals(5, TextCleaner.clean(nfd).length)
    }

    @Test
    fun invisibleCharactersAreRemoved() =
        assertEquals("softhyphenzerowidth", TextCleaner.clean("soft­hyphen​zero‌‍⁠width﻿"))

    @Test
    fun specialSpacesAndTabsBecomeSpacesAndCollapse() =
        assertEquals("a b c d", TextCleaner.clean("  a  b c\t\n d  "))

    @Test
    fun blankBecomesEmpty() = assertEquals("", TextCleaner.clean(" ​ \n "))
}
