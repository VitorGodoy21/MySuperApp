package com.vfdeginformatica.mysuperapp.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class QrVideoLinkTest {

    /** Mesmos casos usados pelo teste da página pública (`web/functions/test/qrPageYouTube.test.js`). */
    private val fixture = generateSequence(File("").absoluteFile) { it.parentFile }
        .map { File(it, "web/functions/test/fixtures/youtubeLinks.txt") }
        .first { it.isFile }

    @Test
    fun `agrees with the shared fixture on every link`() {
        val cases = fixture.readLines().filter { it.isNotBlank() && !it.startsWith("#") }
        assertTrue(cases.size > 30)

        cases.forEach { line ->
            val link = line.substringBeforeLast(" => ")
            val expected = line.substringAfterLast(" => ").split(' ')
            val video = QrVideoLink.parse(link)

            if (expected[0] == "-") {
                assertNull(link, video)
            } else {
                assertEquals(link, QrVideo(expected[0], isShort = expected.getOrNull(1) == "short"), video)
            }
        }
    }

    @Test
    fun `ignores surrounding spaces and rejects blank or oversized input`() {
        assertEquals("dQw4w9WgXcQ", QrVideoLink.parse("  https://youtu.be/dQw4w9WgXcQ \n")?.id)
        assertNull(QrVideoLink.parse(""))
        assertNull(QrVideoLink.parse("   "))
        assertNull(QrVideoLink.parse("https://youtu.be/dQw4w9WgXcQ?x=" + "a".repeat(500)))
    }

    @Test
    fun `builds thumbnail and watch urls from the id only`() {
        val video = QrVideoLink.parse("https://www.youtube.com/shorts/dQw4w9WgXcQ?feature=share")!!

        assertEquals("https://img.youtube.com/vi/dQw4w9WgXcQ/hqdefault.jpg", video.thumbnailUrl)
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", video.watchUrl)
    }
}
