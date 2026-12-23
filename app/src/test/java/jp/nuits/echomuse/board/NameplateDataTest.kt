package jp.nuits.echomuse.board

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NameplateDataTest {

    @Test
    fun fixedWidthFitsReferencePlusTwoChars() {
        // The reference text at the landscape plate's 15px text
        // size: 6 full-width characters = 90px, one character =
        // 15px, horizontal padding 14px a side -> 90 + 2*15 + 28.
        assertEquals(148, NameplatePolicy.fixedWidth(90f, 15f, 14, 110, 330))
    }

    @Test
    fun fixedWidthClampsToMinAndMax() {
        assertEquals(110, NameplatePolicy.fixedWidth(10f, 2f, 4, 110, 330))
        assertEquals(330, NameplatePolicy.fixedWidth(900f, 90f, 40, 110, 330))
    }

    @Test
    fun overflowsOnlyPastTheInnerWidth() {
        // Plate 148 wide with 14px padding a side: the inner
        // width is 120, so text up to exactly 120 does not
        // scroll and anything wider does.
        assertFalse(NameplatePolicy.overflows(90f, 14, 148))
        assertFalse(NameplatePolicy.overflows(120f, 14, 148))
        assertTrue(NameplatePolicy.overflows(121f, 14, 148))
    }
}
