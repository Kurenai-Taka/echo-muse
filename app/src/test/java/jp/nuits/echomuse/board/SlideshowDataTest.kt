package jp.nuits.echomuse.board

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlideshowDataTest {

    // -- format sniffing / portrait refusal --

    @Test
    fun sniffRecognizesJpegAndPngOnly() {
        assertEquals(
            "jpeg",
            SlideshowPolicy.sniffFormat(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())),
        )
        assertEquals(
            "png",
            SlideshowPolicy.sniffFormat(
                byteArrayOf(
                    0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                ),
            ),
        )
        assertNull(SlideshowPolicy.sniffFormat(byteArrayOf(0x47, 0x49, 0x46, 0x38))) // GIF
        assertNull(SlideshowPolicy.sniffFormat(ByteArray(0)))
        assertNull(SlideshowPolicy.sniffFormat(byteArrayOf(0xFF.toByte(), 0xD8.toByte())))
    }

    @Test
    fun portraitIsHeightGreaterThanWidth() {
        assertTrue(SlideshowPolicy.isPortrait(100, 101))
        assertFalse(SlideshowPolicy.isPortrait(101, 100))
        assertFalse(SlideshowPolicy.isPortrait(100, 100))
    }

    // -- caps --

    @Test
    fun canAcceptEnforcesCountAndTotalCaps() {
        val mb = 1024L * 1024
        assertTrue(SlideshowPolicy.canAccept(0, 0, 100))
        assertTrue(SlideshowPolicy.canAccept(29, 29 * mb, 1 * mb.toInt()))
        // The 31st photo never fits.
        assertFalse(SlideshowPolicy.canAccept(30, 0, 100))
        // Exactly 30 MB total fits; one byte more does not.
        assertTrue(SlideshowPolicy.canAccept(1, 30 * mb - 100, 100))
        assertFalse(SlideshowPolicy.canAccept(1, 30 * mb - 99, 100))
        assertFalse(SlideshowPolicy.canAccept(0, 0, 0))
    }

    // -- cover crop --

    @Test
    fun coverCropCenterSplitsVerticalOverflow() {
        // 2000x1500 photo on a 960x480 (2:1) surface: full width,
        // crop height 1000, centered -> y = 250.
        assertEquals(
            CropRect(0, 250, 2000, 1000),
            SlideshowPolicy.coverCrop(2000, 1500, 960, 480, CropAnchor.CENTER),
        )
    }

    @Test
    fun coverCropAnchorsMoveTheWindow() {
        assertEquals(
            CropRect(0, 0, 2000, 1000),
            SlideshowPolicy.coverCrop(2000, 1500, 960, 480, CropAnchor.TOP),
        )
        assertEquals(
            CropRect(0, 500, 2000, 1000),
            SlideshowPolicy.coverCrop(2000, 1500, 960, 480, CropAnchor.BOTTOM),
        )
    }

    @Test
    fun coverCropWidePhotoCropsSidesCentered() {
        // 3000x1000 photo on a 2:1 surface: full height, crop
        // width 2000, centered -> x = 500, anchor irrelevant.
        assertEquals(
            CropRect(500, 0, 2000, 1000),
            SlideshowPolicy.coverCrop(3000, 1000, 960, 480, CropAnchor.BOTTOM),
        )
    }

    @Test
    fun coverCropExactAspectIsTheWholePhoto() {
        assertEquals(
            CropRect(0, 0, 1920, 960),
            SlideshowPolicy.coverCrop(1920, 960, 960, 480, CropAnchor.CENTER),
        )
    }

    @Test
    fun anchorParseDefaultsToCenter() {
        assertEquals(CropAnchor.CENTER, CropAnchor.parse(null))
        assertEquals(CropAnchor.CENTER, CropAnchor.parse("center"))
        assertEquals(CropAnchor.CENTER, CropAnchor.parse("bogus"))
        assertEquals(CropAnchor.TOP, CropAnchor.parse("top"))
        assertEquals(CropAnchor.BOTTOM, CropAnchor.parse(" BOTTOM "))
    }

    // -- stored size --

    @Test
    fun scaledSizeCapsTheLongEdge() {
        assertEquals(1280 to 640, SlideshowPolicy.scaledSize(2560, 1280))
        assertEquals(800 to 600, SlideshowPolicy.scaledSize(800, 600))
        assertEquals(1280 to 1280, SlideshowPolicy.scaledSize(1280, 1280))
    }

    // -- transitions --

    @Test
    fun transitionResolvePassesConcretePatternsThrough() {
        for (t in SlideTransition.entries) {
            if (t == SlideTransition.RANDOM) continue
            assertEquals(t, t.resolve(3))
        }
    }

    @Test
    fun transitionRandomResolvesAcrossAllConcretePatterns() {
        val seen = (0..9).map { SlideTransition.RANDOM.resolve(it) }.toSet()
        assertEquals(
            setOf(
                SlideTransition.CROSSFADE, SlideTransition.SLIDE,
                SlideTransition.BLACK_FADE, SlideTransition.SLOW_ZOOM,
                SlideTransition.NONE,
            ),
            seen,
        )
        // Negative indices wrap too (floorMod).
        assertTrue(SlideTransition.RANDOM.resolve(-1) != SlideTransition.RANDOM)
    }

    @Test
    fun transitionParseDefaultsToCrossfade() {
        assertEquals(SlideTransition.CROSSFADE, SlideTransition.parse(null))
        assertEquals(SlideTransition.CROSSFADE, SlideTransition.parse("bogus"))
        assertEquals(SlideTransition.RANDOM, SlideTransition.parse("RANDOM"))
    }

    // -- manifest: pin / delete semantics --

    private fun manifestOf(vararg names: String): SlideshowManifest =
        SlideshowManifest(names.map { SlideEntry(it, 100L) })

    @Test
    fun pinnedIndexResolvesByFileName() {
        val m = manifestOf("a.jpg", "b.jpg", "c.jpg").copy(pinnedFile = "b.jpg")
        assertEquals(1, m.pinnedIndex())
        assertEquals(-1, manifestOf("a.jpg").pinnedIndex())
        assertEquals(-1, manifestOf("a.jpg").copy(pinnedFile = "gone.jpg").pinnedIndex())
    }

    @Test
    fun deletingPinnedPhotoClearsThePin() {
        val m = manifestOf("a.jpg", "b.jpg", "c.jpg").copy(pinnedFile = "b.jpg")
        val after = m.without(setOf("b.jpg"))
        assertEquals(listOf("a.jpg", "c.jpg"), after.entries.map { it.file })
        assertNull(after.pinnedFile)
        assertEquals(-1, after.pinnedIndex())
    }

    @Test
    fun deletingOtherPhotosKeepsThePin() {
        val m = manifestOf("a.jpg", "b.jpg", "c.jpg").copy(pinnedFile = "c.jpg")
        val after = m.without(setOf("a.jpg"))
        assertEquals("c.jpg", after.pinnedFile)
        assertEquals(1, after.pinnedIndex())
    }

    @Test
    fun deletingEverythingLeavesTheDefaultBackground() {
        val m = manifestOf("a.jpg", "b.jpg").copy(pinnedFile = "a.jpg")
        val after = m.without(setOf("a.jpg", "b.jpg"))
        assertTrue(after.entries.isEmpty())
        assertNull(after.pinnedFile)
        assertEquals(0L, after.totalBytes)
    }

    @Test
    fun manifestRoundTrip() {
        val m = SlideshowManifest(
            listOf(SlideEntry("a.jpg", 123L), SlideEntry("b.jpg", 456L)),
            pinnedFile = "b.jpg",
        )
        assertEquals(m, SlideshowManifest.parse(m.serialize()))
        assertEquals(SlideshowManifest(), SlideshowManifest.parse(null))
        assertEquals(SlideshowManifest(), SlideshowManifest.parse("junk"))
        // A pin pointing at a dropped entry is cleared on parse.
        val dangling = SlideshowManifest.parse(
            """{"entries":[{"f":"a.jpg","b":10}],"pinned":"gone.jpg"}""",
        )
        assertNull(dangling.pinnedFile)
    }
}
