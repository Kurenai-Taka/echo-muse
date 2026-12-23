package jp.nuits.echomuse.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSetupTest {

    private var now = 1_000_000L
    private var tokenSeq = 0
    private var stored = "https://calendar.example.com/secret/basic.ics"
    private var savedText: String? = null

    private var logText = "2026-12-23 17:05:00 SERVICE_START sensitivity=標準\n"

    private fun newCore(pin: String = "012345"): WebSetupCore {
        tokenSeq = 0
        savedText = null
        val session = WebSetupSession.forTest(
            pin = pin,
            formToken = "formtok",
            expiresAtMs = now + WebSetupPolicy.SESSION_MS,
        )
        return WebSetupCore(
            session = session,
            nowMs = { now },
            currentUrlsText = { stored },
            saveUrls = { text -> savedText = text; true },
            newToken = { "tok${++tokenSeq}" },
            detectionLogText = { logText },
        )
    }

    private fun authenticate(core: WebSetupCore) {
        val resp = core.handle("POST", "/auth", mapOf("token" to "formtok", "pin" to "012345"))
        assertEquals(200, resp.status)
        assertTrue(core.session.authenticated)
    }

    @Test
    fun pinFormDoesNotLeakStoredAddresses() {
        val core = newCore()
        val resp = core.handle("GET", "/", emptyMap())
        assertEquals(200, resp.status)
        assertTrue(resp.html.contains("name=\"pin\""))
        assertTrue(resp.html.contains("value=\"formtok\""))
        // The stored ICS addresses are secrets: they must not be
        // served before PIN authentication.
        assertFalse(resp.html.contains("calendar.example.com"))
    }

    @Test
    fun authRejectsForgedFormTokenWithoutCountingPin() {
        val core = newCore()
        val resp = core.handle("POST", "/auth", mapOf("token" to "forged", "pin" to "012345"))
        assertEquals(403, resp.status)
        assertFalse(core.session.authenticated)
        assertEquals(0, core.session.pinAttempts)
    }

    @Test
    fun wrongPinsAreCountedAndSessionDiesAtLimit() {
        val core = newCore()
        repeat(WebSetupPolicy.MAX_PIN_ATTEMPTS - 1) {
            val resp = core.handle("POST", "/auth", mapOf("token" to "formtok", "pin" to "999999"))
            assertEquals(200, resp.status)
            assertTrue(resp.html.contains("PINが違います"))
            assertFalse(core.session.closed)
        }
        val last = core.handle("POST", "/auth", mapOf("token" to "formtok", "pin" to "999999"))
        assertEquals(403, last.status)
        assertTrue(core.session.closed)
        assertEquals("attempts", core.session.closeReason)
        val after = core.handle("GET", "/", emptyMap())
        assertEquals(410, after.status)
    }

    @Test
    fun editorEscapesStoredText() {
        stored = "https://example.com/\"><script>alert(1)</script>"
        val core = newCore()
        authenticate(core)
        val resp = core.handle("GET", "/", emptyMap())
        assertEquals(200, resp.status)
        assertFalse(resp.html.contains("<script>alert"))
        assertTrue(resp.html.contains("&lt;script&gt;"))
    }

    @Test
    fun saveRequiresAuthentication() {
        val core = newCore()
        val resp = core.handle(
            "POST", "/save",
            mapOf("token" to "whatever", "urls" to "https://example.com/a.ics"),
        )
        assertEquals(403, resp.status)
        assertEquals(null, savedText)
    }

    @Test
    fun saveRejectsWrongToken() {
        val core = newCore()
        authenticate(core)
        val resp = core.handle(
            "POST", "/save",
            mapOf("token" to "forged", "urls" to "https://example.com/a.ics"),
        )
        assertEquals(403, resp.status)
        assertEquals(null, savedText)
        assertFalse(core.session.closed)
    }

    @Test
    fun saveValidationErrorStaysOpenAndRotatesToken() {
        val core = newCore()
        authenticate(core)
        val token = core.session.saveToken!!
        val resp = core.handle(
            "POST", "/save",
            mapOf("token" to token, "urls" to "http://example.com/a.ics"),
        )
        assertEquals(200, resp.status)
        assertTrue(resp.html.contains("https のアドレスだけ使えます"))
        assertFalse(core.session.closed)
        assertEquals(null, savedText)
        // The token was single-use: replaying it must fail.
        val replay = core.handle(
            "POST", "/save",
            mapOf("token" to token, "urls" to "https://example.com/a.ics"),
        )
        assertEquals(403, replay.status)
    }

    @Test
    fun submittedScriptIsEscapedOnErrorPage() {
        val core = newCore()
        authenticate(core)
        val evil = "https://example.com/\"><script>alert(1)</script>"
        val resp = core.handle(
            "POST", "/save",
            mapOf("token" to core.session.saveToken!!, "urls" to evil),
        )
        assertEquals(200, resp.status)
        assertFalse(resp.html.contains("<script>alert"))
        assertTrue(resp.html.contains("&lt;script&gt;"))
        assertEquals(null, savedText)
    }

    @Test
    fun successfulSaveClosesSession() {
        val core = newCore()
        authenticate(core)
        val resp = core.handle(
            "POST", "/save",
            mapOf(
                "token" to core.session.saveToken!!,
                "urls" to "https://example.com/a.ics\nhttps://example.org/b.ics",
            ),
        )
        assertEquals(200, resp.status)
        assertTrue(resp.html.contains("保存しました"))
        assertEquals("https://example.com/a.ics\nhttps://example.org/b.ics", savedText)
        assertTrue(core.session.closed)
        assertEquals("saved", core.session.closeReason)
        assertEquals(2, core.session.savedFeedCount)
        val after = core.handle("GET", "/", emptyMap())
        assertEquals(410, after.status)
    }

    @Test
    fun expiredSessionIsClosed() {
        val core = newCore()
        now += WebSetupPolicy.SESSION_MS + 1
        val resp = core.handle("GET", "/", emptyMap())
        assertEquals(410, resp.status)
        assertTrue(core.session.closed)
        assertEquals("expired", core.session.closeReason)
    }

    @Test
    fun unknownPathsAndMethods() {
        val core = newCore()
        assertEquals(404, core.handle("GET", "/admin", emptyMap()).status)
        assertEquals(404, core.handle("POST", "/", emptyMap()).status)
        assertEquals(405, core.handle("DELETE", "/", emptyMap()).status)
    }

    @Test
    fun escapeHtmlEscapesMarkup() {
        assertEquals(
            "&lt;script&gt;alert(&quot;x&quot;)&lt;/script&gt; &amp; &#39;",
            escapeHtml("<script>alert(\"x\")</script> & '"),
        )
        assertEquals("plain", escapeHtml("plain"))
    }

    @Test
    fun formDecodingHandlesPercentPlusAndUtf8() {
        val form = parseFormUrlEncoded(
            "pin=012345&urls=https%3A%2F%2Fexample.com%2Fa.ics%0Ahttps%3A%2F%2Fb.example%2Fx+y&empty=&noval",
        )
        assertEquals("012345", form["pin"])
        assertEquals("https://example.com/a.ics\nhttps://b.example/x y", form["urls"])
        assertEquals("", form["empty"])
        assertEquals("", form["noval"])
        // A malformed % sequence stays literal instead of throwing.
        assertEquals("100%", parseFormUrlEncoded("a=100%")["a"])
        assertEquals("%zz", parseFormUrlEncoded("a=%zz")["a"])
    }

    @Test
    fun lanIpPickingPrefersWlanAndSkipsPublic() {
        assertEquals(
            "192.168.1.6",
            pickLanIpv4(listOf("eth0" to "192.168.1.5", "wlan0" to "192.168.1.6")),
        )
        assertEquals(
            "192.168.1.5",
            pickLanIpv4(listOf("lo" to "127.0.0.1", "eth0" to "192.168.1.5")),
        )
        assertEquals(null, pickLanIpv4(listOf("eth0" to "8.8.8.8")))
        assertEquals(null, pickLanIpv4(emptyList()))
    }

    @Test
    fun responseHeadCarriesSecurityHeaders() {
        val head = webResponseHead(200, "OK", 42)
        assertTrue(head.startsWith("HTTP/1.1 200 OK\r\n"))
        assertTrue(head.contains("Content-Length: 42\r\n"))
        assertTrue(head.contains("Content-Security-Policy: default-src 'none'"))
        assertTrue(head.contains("form-action 'self'"))
        assertTrue(head.contains("X-Content-Type-Options: nosniff"))
        assertTrue(head.contains("Cache-Control: no-store"))
    }

    // -- Destination chat + slideshow (second feature batch) --

    private var destSaved: Pair<String, String>? = null
    private var destGeneratedLabel: String? = null
    private var destCleared = false
    private var destEntries: List<Pair<String, String>> = emptyList()
    private var destSelectedLabel: String? = null
    private var photoSizes: List<Long> = emptyList()
    private var photoPinned: Int = -1
    private var addedPhoto: ByteArray? = null
    private var addedAnchor: jp.nuits.echomuse.board.CropAnchor? = null
    private var photoResult: jp.nuits.echomuse.board.SlideAddResult =
        jp.nuits.echomuse.board.SlideAddResult.OK
    private var deletedIndices: List<Int>? = null
    private var pinSet: Int? = null
    private var pinTouched = false

    private fun newFullCore(pin: String = "012345"): WebSetupCore {
        tokenSeq = 0
        savedText = null
        destSaved = null
        destGeneratedLabel = null
        destCleared = false
        destEntries = emptyList()
        destSelectedLabel = null
        photoSizes = emptyList()
        photoPinned = -1
        photoResult = jp.nuits.echomuse.board.SlideAddResult.OK
        addedPhoto = null
        addedAnchor = null
        deletedIndices = null
        pinSet = null
        pinTouched = false
        val session = WebSetupSession.forTest(
            pin = pin,
            formToken = "formtok",
            expiresAtMs = now + WebSetupPolicy.SESSION_MS,
        )
        return WebSetupCore(
            session = session,
            nowMs = { now },
            currentUrlsText = { stored },
            saveUrls = { text -> savedText = text; true },
            newToken = { "tok${++tokenSeq}" },
            currentDestination = { DestinationView(destSelectedLabel, destEntries) },
            saveDestination = { id, label -> destSaved = id to label; true },
            generateDestination = { label -> destGeneratedLabel = label; true },
            clearDestination = { destCleared = true },
            slideshowInfo = { SlideshowView(photoSizes, photoPinned) },
            addPhoto = { bytes, anchor ->
                addedPhoto = bytes
                addedAnchor = anchor
                photoResult
            },
            deletePhotos = { deletedIndices = it },
            pinPhoto = { pinTouched = true; pinSet = it },
        )
    }

    @Test
    fun destinationSaveRequiresAuthAndToken() {
        val core = newFullCore()
        val unauth = core.handle(
            "POST", "/save-dest",
            mapOf("token" to "x", "action" to "save", "dest_id" to "id-1", "dest_label" to "受付"),
        )
        assertEquals(403, unauth.status)
        authenticate(core)
        val forged = core.handle(
            "POST", "/save-dest",
            mapOf("token" to "forged", "action" to "save", "dest_id" to "id-1", "dest_label" to "受付"),
        )
        assertEquals(403, forged.status)
        assertEquals(null, destSaved)
        val ok = core.handle(
            "POST", "/save-dest",
            mapOf(
                "token" to core.session.saveToken!!, "action" to "save",
                "dest_id" to "id-1", "dest_label" to "受付",
            ),
        )
        assertEquals(200, ok.status)
        assertTrue(ok.html.contains("宛先を保存しました"))
        assertEquals("id-1" to "受付", destSaved)
        // Destination saves do not close the session (more
        // setup work may follow in the same session).
        assertFalse(core.session.closed)
    }

    @Test
    fun destinationGenerateAndClear() {
        val core = newFullCore()
        authenticate(core)
        val gen = core.handle(
            "POST", "/save-dest",
            mapOf("token" to core.session.saveToken!!, "action" to "generate", "gen_label" to "新規受付"),
        )
        assertEquals(200, gen.status)
        assertEquals("新規受付", destGeneratedLabel)
        val clear = core.handle(
            "POST", "/save-dest",
            mapOf("token" to core.session.saveToken!!, "action" to "clear"),
        )
        assertEquals(200, clear.status)
        assertTrue(destCleared)
    }

    @Test
    fun linkPrefillIsStashedNotApplied() {
        val core = newFullCore()
        core.noteLinkPrefill(mapOf("dest_id" to "chat-xyz", "dest_label" to "配送受付"))
        // Nothing is saved by the link alone...
        assertEquals(null, destSaved)
        // ...but after PIN auth the form is prefilled with the
        // stashed values (escaped like everything else).
        authenticate(core)
        val resp = core.handle("GET", "/", emptyMap())
        assertEquals(200, resp.status)
        assertTrue(resp.html.contains("value=\"chat-xyz\""))
        assertTrue(resp.html.contains("value=\"配送受付\""))
    }

    @Test
    fun linkPrefillEscapesMarkup() {
        val core = newFullCore()
        core.noteLinkPrefill(mapOf("dest_label" to "\"><script>alert(1)</script>"))
        authenticate(core)
        val resp = core.handle("GET", "/", emptyMap())
        assertFalse(resp.html.contains("<script>alert"))
        assertTrue(resp.html.contains("&lt;script&gt;"))
    }

    private fun multipartBody(token: String, anchor: String, photo: ByteArray): ByteArray {
        val head = (
            "--B\r\nContent-Disposition: form-data; name=\"token\"\r\n\r\n" + token + "\r\n" +
                "--B\r\nContent-Disposition: form-data; name=\"anchor\"\r\n\r\n" + anchor + "\r\n" +
                "--B\r\nContent-Disposition: form-data; name=\"photo\"; filename=\"p.jpg\"\r\n" +
                "Content-Type: image/jpeg\r\n\r\n"
            ).toByteArray(Charsets.US_ASCII)
        val tail = "\r\n--B--\r\n".toByteArray(Charsets.US_ASCII)
        return head + photo + tail
    }

    @Test
    fun photoUploadFlowsThroughMultipart() {
        val core = newFullCore()
        authenticate(core)
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0x42)
        val resp = core.handleUpload(
            "multipart/form-data; boundary=B",
            multipartBody(core.session.saveToken!!, "bottom", jpeg),
        )
        assertEquals(200, resp.status)
        assertTrue(resp.html.contains("写真を追加しました"))
        assertTrue(jpeg.contentEquals(addedPhoto!!))
        assertEquals(jp.nuits.echomuse.board.CropAnchor.BOTTOM, addedAnchor)
        assertFalse(core.session.closed)
    }

    @Test
    fun photoUploadRejectsForgedTokenAndUnauthenticated() {
        val core = newFullCore()
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
        val unauth = core.handleUpload(
            "multipart/form-data; boundary=B",
            multipartBody("whatever", "center", jpeg),
        )
        assertEquals(403, unauth.status)
        authenticate(core)
        val forged = core.handleUpload(
            "multipart/form-data; boundary=B",
            multipartBody("forged", "center", jpeg),
        )
        assertEquals(403, forged.status)
        assertEquals(null, addedPhoto)
    }

    @Test
    fun photoUploadSurfacesPortraitRejection() {
        val core = newFullCore()
        photoResult = jp.nuits.echomuse.board.SlideAddResult.PORTRAIT
        authenticate(core)
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
        val resp = core.handleUpload(
            "multipart/form-data; boundary=B",
            multipartBody(core.session.saveToken!!, "center", jpeg),
        )
        assertEquals(200, resp.status)
        assertTrue(resp.html.contains("縦長の写真は登録できません"))
    }

    @Test
    fun photoWorkExtendsTheSessionToTenMinutes() {
        val core = newFullCore()
        authenticate(core)
        assertEquals(now + WebSetupPolicy.SESSION_MS, core.session.effectiveExpiresAtMs)
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
        core.handleUpload(
            "multipart/form-data; boundary=B",
            multipartBody(core.session.saveToken!!, "center", jpeg),
        )
        // Extended: 10 minutes from the photo operation.
        assertEquals(now + WebSetupPolicy.PHOTO_SESSION_MS, core.session.effectiveExpiresAtMs)
        // Past the plain 5-minute mark the session still serves.
        now += WebSetupPolicy.SESSION_MS + 60_000L
        val resp = core.handle("GET", "/", emptyMap())
        assertEquals(200, resp.status)
        // And past 10 minutes from the photo work it expires.
        now += WebSetupPolicy.PHOTO_SESSION_MS
        val gone = core.handle("GET", "/", emptyMap())
        assertEquals(410, gone.status)
    }

    @Test
    fun photoDeleteUsesMultiValueIndices() {
        val core = newFullCore()
        photoSizes = listOf(100L, 200L, 300L)
        authenticate(core)
        val resp = core.handle(
            "POST", "/background-delete",
            mapOf("token" to core.session.saveToken!!),
            mapOf("del" to listOf("0", "2", "bogus")),
        )
        assertEquals(200, resp.status)
        assertEquals(listOf(0, 2), deletedIndices)
        assertTrue(resp.html.contains("2 枚削除しました"))
    }

    @Test
    fun photoPinAndUnpin() {
        val core = newFullCore()
        photoSizes = listOf(100L, 200L)
        authenticate(core)
        val pin = core.handle(
            "POST", "/background-pin",
            mapOf("token" to core.session.saveToken!!, "pin_index" to "1"),
        )
        assertEquals(200, pin.status)
        assertTrue(pinTouched)
        assertEquals(1, pinSet)
        val unpin = core.handle(
            "POST", "/background-pin",
            mapOf("token" to core.session.saveToken!!, "pin_index" to "none"),
        )
        assertEquals(200, unpin.status)
        assertEquals(null, pinSet)
    }

    @Test
    fun editPageShowsDestinationAndPhotoSections() {
        val core = newFullCore()
        destEntries = listOf("id-9" to "受付")
        destSelectedLabel = "受付"
        photoSizes = listOf(2048L)
        photoPinned = 0
        authenticate(core)
        val resp = core.handle("GET", "/", emptyMap())
        assertEquals(200, resp.status)
        assertTrue(resp.html.contains("宛先チャット"))
        assertTrue(resp.html.contains("現在の宛先"))
        assertTrue(resp.html.contains("待受の背景写真"))
        assertTrue(resp.html.contains("写真 1"))
        assertTrue(resp.html.contains("固定中"))
        // The stored photo list is numbered; no file names exist
        // on this surface at all.
        assertFalse(resp.html.contains(".jpg"))
    }

    @Test
    fun detectionLogDownloadNeedsAuthOrToken() {
        val core = newCore()
        // Neither PIN-authenticated nor carrying the token.
        val noToken = core.handle("GET", "/detection-log", emptyMap())
        assertEquals(403, noToken.status)
        val wrongToken = core.handle("GET", "/detection-log", mapOf("t" to "forged"))
        assertEquals(403, wrongToken.status)
        assertFalse(wrongToken.html.contains("SERVICE_START"))
    }

    @Test
    fun detectionLogDownloadWithQrTokenSkipsPin() {
        val core = newCore()
        // The QR flow: the session's download token alone is
        // enough (forTest fixes it to "testdownloadtoken").
        val resp = core.handle("GET", "/detection-log", mapOf("t" to "testdownloadtoken"))
        assertEquals(200, resp.status)
        assertEquals(logText, resp.html)
        assertEquals("text/plain; charset=utf-8", resp.contentType)
        assertEquals(
            "attachment; filename=\"echomuse-detection-log.txt\"",
            resp.contentDisposition,
        )
        assertFalse(core.session.authenticated)
    }

    @Test
    fun detectionLogDownloadAfterPinAuthAndEditPageLink() {
        val core = newCore()
        authenticate(core)
        val resp = core.handle("GET", "/detection-log", emptyMap())
        assertEquals(200, resp.status)
        assertEquals(logText, resp.html)
        val edit = core.handle("GET", "/", emptyMap())
        assertTrue(edit.html.contains("href=\"/detection-log\""))
    }
}
