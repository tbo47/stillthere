package io.github.tbo47.stillthere.data

import io.github.tbo47.stillthere.core.update.AvailableUpdate
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * The update check against a fake GitHub: when it asks, what it keeps, and what it offers.
 * In `testDebug`, not `test`: a release without the check does not have the code.
 */
class UpdatesTest {

    private class Memory(override var answeredAt: Long? = null, override var found: AvailableUpdate? = null) : UpdateMemory

    private lateinit var server: MockWebServer
    private val memory = Memory()
    private val now = 1_797_000_000_000L
    private val day = 24 * 60 * 60 * 1000L

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun updates(installed: String = "0.3", repo: String = "tbo47/stillthere") =
        Updates(OkHttpClient(), memory, repo, installed, apiBase = server.url("").toString().trimEnd('/'))

    private val apk = "https://github.com/tbo47/stillthere/releases/download/v0.4/stillthere-0.4.apk"
    private val version04 = AvailableUpdate("0.4", apk, 107341674)

    private fun release(tag: String) = MockResponse().setBody(
        """{"tag_name": "$tag", "draft": false, "prerelease": false,
            "html_url": "https://github.com/tbo47/stillthere/releases/tag/$tag",
            "assets": [{"name": "stillthere-0.4.apk", "size": 107341674, "browser_download_url": "$apk"}]}"""
    )

    @Test
    fun aNewerReleaseIsOfferedAndKept() = runTest {
        server.enqueue(release("v0.4"))
        val updates = updates()

        updates.check(now)

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/repos/tbo47/stillthere/releases/latest", request.path)
        assertEquals("application/vnd.github+json", request.getHeader("Accept"))
        assertNull("nobody is logged in to GitHub", request.getHeader("Authorization"))
        assertEquals(version04, updates.offer.value)
        assertEquals(version04, updates.available.value)
        assertEquals(version04, memory.found)
        assertEquals(now, memory.answeredAt)
    }

    @Test
    fun theOfferGoesOnceSeenButTheReleaseStaysKnown() = runTest {
        server.enqueue(release("v0.4"))
        val updates = updates()
        updates.check(now)

        updates.offerSeen()

        assertNull(updates.offer.value)
        assertEquals(version04, updates.available.value)
    }

    @Test
    fun gitHubIsNotAskedTwiceInADay() = runTest {
        server.enqueue(release("v0.4"))
        val updates = updates()
        updates.check(now)
        updates.offerSeen()

        updates.check(now + day - 1)

        assertEquals(1, server.requestCount)
        assertNull("no second offer either", updates.offer.value)
    }

    @Test
    fun theNextDayItIsAskedAndOfferedAgain() = runTest {
        server.enqueue(release("v0.4"))
        server.enqueue(release("v0.4"))
        val updates = updates()
        updates.check(now)
        updates.offerSeen()

        updates.check(now + day)

        assertEquals(2, server.requestCount)
        assertEquals(version04, updates.offer.value)
        assertEquals(now + day, memory.answeredAt)
    }

    @Test
    fun theReleaseTheAppAlreadyIsOffersNothing() = runTest {
        server.enqueue(release("v0.3"))
        val updates = updates()

        updates.check(now)

        assertNull(updates.offer.value)
        assertNull(updates.available.value)
        assertNull(memory.found)
        assertEquals("but it was an answer", now, memory.answeredAt)
    }

    @Test
    fun withoutAConnectionTheNextStartAsksAgain() = runTest {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        server.enqueue(release("v0.4"))
        val updates = updates()

        updates.check(now)
        assertNull(updates.offer.value)
        assertNull("no answer, no day to wait", memory.answeredAt)

        updates.check(now + 60_000)
        assertEquals(version04, updates.offer.value)
    }

    @Test
    fun aRefusalCountsAsAnAnswerAndKeepsWhatWasKnown() = runTest {
        memory.found = version04
        memory.answeredAt = now - day
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"message": "API rate limit exceeded"}"""))
        val updates = updates()

        updates.check(now)

        assertEquals(now, memory.answeredAt)
        assertEquals(version04, memory.found)
        assertEquals(version04, updates.available.value)
        assertNull("nothing new to offer", updates.offer.value)
    }

    @Test
    fun aRepositoryWithoutReleasesOffersNothing() = runTest {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"message": "Not Found"}"""))
        val updates = updates()

        updates.check(now)

        assertNull(updates.offer.value)
        assertEquals(now, memory.answeredAt)
    }

    @Test
    fun whatWasFoundBeforeIsKnownAtTheNextStart() {
        memory.found = version04
        assertEquals(version04, updates(installed = "0.3").available.value)
    }

    @Test
    fun onceInstalledTheReleaseIsNoLongerNews() {
        memory.found = version04
        assertNull(updates(installed = "0.4").available.value)
    }

    @Test
    fun aBuildWithoutRepositoryNeverAsks() = runTest {
        val updates = updates(repo = "")

        updates.check(now)

        assertEquals(0, server.requestCount)
        assertNull(memory.answeredAt)
    }
}
