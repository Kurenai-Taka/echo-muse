package jp.nuits.echomuse.web

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MultipartFormTest {

    private fun buildBody(boundary: String, parts: List<String>): ByteArray {
        val sb = StringBuilder()
        for (part in parts) {
            sb.append("--").append(boundary).append("\r\n").append(part)
        }
        sb.append("--").append(boundary).append("--\r\n")
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    @Test
    fun boundaryExtraction() {
        assertEquals("abc123", multipartBoundary("multipart/form-data; boundary=abc123"))
        assertEquals("abc123", multipartBoundary("multipart/form-data; boundary=\"abc123\""))
        assertNull(multipartBoundary("application/x-www-form-urlencoded"))
        assertNull(multipartBoundary("multipart/form-data"))
        assertNull(multipartBoundary(null))
    }

    @Test
    fun parsesTextAndFileParts() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0x10, 0x00, 0x0D, 0x0A, 0x55)
        val head = (
            "--B\r\n" +
                "Content-Disposition: form-data; name=\"token\"\r\n\r\n" +
                "tok1\r\n" +
                "--B\r\n" +
                "Content-Disposition: form-data; name=\"anchor\"\r\n\r\n" +
                "top\r\n" +
                "--B\r\n" +
                "Content-Disposition: form-data; name=\"photo\"; filename=\"IMG 1.jpg\"\r\n" +
                "Content-Type: image/jpeg\r\n\r\n"
            ).toByteArray(Charsets.US_ASCII)
        val tail = "\r\n--B--\r\n".toByteArray(Charsets.US_ASCII)
        val body = head + jpeg + tail
        val parts = parseMultipartForm(body, "B")
        assertEquals("tok1", parts["token"]?.text())
        assertEquals("top", parts["anchor"]?.text())
        val photo = parts["photo"]!!
        assertEquals("IMG 1.jpg", photo.filename)
        assertEquals("image/jpeg", photo.contentType)
        // The binary content survives byte-for-byte, including
        // the CRLF pair inside it.
        assertArrayEquals(jpeg, photo.bytes)
    }

    @Test
    fun parsesBrowserStyleBody() {
        val body = buildBody(
            "----WebKitFormBoundary7MA4YWxkTrZu0gW",
            listOf(
                "Content-Disposition: form-data; name=\"token\"\r\n\r\nabc\r\n",
                "Content-Disposition: form-data; name=\"photo\"; filename=\"\"\r\n" +
                    "Content-Type: application/octet-stream\r\n\r\n\r\n",
            ),
        )
        val parts = parseMultipartForm(body, "----WebKitFormBoundary7MA4YWxkTrZu0gW")
        assertEquals("abc", parts["token"]?.text())
        assertTrue(parts["photo"]!!.bytes.isEmpty())
    }

    @Test
    fun malformedBodiesYieldNoParts() {
        assertTrue(parseMultipartForm(ByteArray(0), "B").isEmpty())
        assertTrue(parseMultipartForm("hello".toByteArray(), "B").isEmpty())
        assertTrue(
            parseMultipartForm(
                "--B\r\nContent-Disposition: form-data; name=\"x\"\r\n\r\nunterminated".toByteArray(),
                "B",
            ).isEmpty(),
        )
    }

    @Test
    fun multiValueFormParsingKeepsRepeats() {
        val multi = parseFormMultiUrlEncoded("del=0&del=2&token=t&del=5")
        assertEquals(listOf("0", "2", "5"), multi["del"])
        assertEquals(listOf("t"), multi["token"])
        assertTrue(parseFormMultiUrlEncoded("").isEmpty())
    }
}
