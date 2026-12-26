package io.github.tbo47.stillthere.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rules of the update check. In `testDebug`, not `test`: a release without the check does
 * not have the code these tests are about.
 */
class AppUpdateTest {

    private val now = 1_797_000_000_000L
    private val hour = 60 * 60 * 1000L

    @Test
    fun gitHubIsAskedOnceADay() {
        assertTrue("never asked", AppUpdate.due(null, now))
        assertFalse(AppUpdate.due(now - 23 * hour, now))
        assertFalse(AppUpdate.due(now - 24 * hour + 1, now))
        assertTrue("a day exactly is a day", AppUpdate.due(now - 24 * hour, now))
        assertTrue(AppUpdate.due(now - 300 * hour, now))
    }

    @Test
    fun anAnswerFromTheFutureDoesNotStopTheQuestions() {
        assertTrue(AppUpdate.due(now + 5 * hour, now))
    }

    @Test
    fun aVersionIsLaterByItsNumbersNotItsLetters() {
        assertTrue(AppUpdate.isNewer("0.4", "0.3"))
        assertTrue(AppUpdate.isNewer("v0.4", "0.3"))
        assertTrue(AppUpdate.isNewer("0.10", "0.9"))
        assertTrue(AppUpdate.isNewer("1.0", "0.99"))
        assertTrue(AppUpdate.isNewer("0.3.1", "0.3"))
        assertFalse(AppUpdate.isNewer("0.3", "0.3"))
        assertFalse(AppUpdate.isNewer("v0.3", "0.3"))
        assertFalse(AppUpdate.isNewer("0.3.0", "0.3"))
        assertFalse(AppUpdate.isNewer("0.2", "0.3"))
        assertFalse(AppUpdate.isNewer("0.9", "0.10"))
    }

    @Test
    fun aVersionThatIsNotNumbersIsNeverLater() {
        assertFalse(AppUpdate.isNewer("0.4-beta", "0.3"))
        assertFalse(AppUpdate.isNewer("latest", "0.3"))
        assertFalse(AppUpdate.isNewer("", "0.3"))
        assertFalse(AppUpdate.isNewer("0..4", "0.3"))
        assertFalse(AppUpdate.isNewer("99999999999", "0.3"))
        assertFalse("nor is anything later than it", AppUpdate.isNewer("0.4", "0.3-debug"))
    }

    // What GitHub answered for the first release, shortened.
    private fun release(
        tag: String = "v0.4",
        flags: String = """"draft": false, "prerelease": false""",
        assets: String = """[{"name": "stillthere-0.4.apk", "size": 107341674,
            "browser_download_url": "https://github.com/tbo47/stillthere/releases/download/v0.4/stillthere-0.4.apk"}]""",
        page: String = "https://github.com/tbo47/stillthere/releases/tag/v0.4",
    ) = """{"tag_name": "$tag", "name": "Still There 0.4", $flags, "html_url": "$page", "assets": $assets, "body": "notes"}"""

    @Test
    fun aNewerReleaseIsOfferedWithItsApk() {
        assertEquals(
            AvailableUpdate(
                version = "0.4",
                url = "https://github.com/tbo47/stillthere/releases/download/v0.4/stillthere-0.4.apk",
                bytes = 107341674,
            ),
            AppUpdate.parse(release(), installed = "0.3"),
        )
    }

    @Test
    fun theSameOrAnOlderReleaseIsNotOffered() {
        assertNull(AppUpdate.parse(release(), installed = "0.4"))
        assertNull(AppUpdate.parse(release(), installed = "0.5"))
        assertNull(AppUpdate.parse(release(tag = "0.3"), installed = "0.3"))
    }

    @Test
    fun aTagWithoutVIsUnderstoodToo() {
        assertEquals("0.4", AppUpdate.parse(release(tag = "0.4"), installed = "0.3")?.version)
    }

    @Test
    fun draftsAndPreReleasesAreNotOffered() {
        assertNull(AppUpdate.parse(release(flags = """"draft": true, "prerelease": false"""), installed = "0.3"))
        assertNull(AppUpdate.parse(release(flags = """"draft": false, "prerelease": true"""), installed = "0.3"))
    }

    @Test
    fun aReleaseWithoutApkLeadsToItsPage() {
        val expected = AvailableUpdate("0.4", "https://github.com/tbo47/stillthere/releases/tag/v0.4", bytes = null)
        assertEquals(expected, AppUpdate.parse(release(assets = "[]"), installed = "0.3"))
        val otherFile = """[{"name": "mapping.txt", "size": 5,
            "browser_download_url": "https://github.com/tbo47/stillthere/releases/download/v0.4/mapping.txt"}]"""
        assertEquals(expected, AppUpdate.parse(release(assets = otherFile), installed = "0.3"))
    }

    @Test
    fun nothingOutsideGitHubIsOpened() {
        val elsewhere = """[{"name": "stillthere-0.4.apk", "size": 5, "browser_download_url": "https://example.com/stillthere-0.4.apk"}]"""
        assertEquals(
            "the page of the release instead of a file that is somewhere else",
            "https://github.com/tbo47/stillthere/releases/tag/v0.4",
            AppUpdate.parse(release(assets = elsewhere), installed = "0.3")?.url,
        )
        assertNull(AppUpdate.parse(release(assets = elsewhere, page = "https://example.com/v0.4"), installed = "0.3"))
        assertNull(AppUpdate.parse(release(assets = "[]", page = "http://github.com/tbo47/stillthere"), installed = "0.3"))
    }

    @Test
    fun anAnswerThatIsNotUnderstoodOffersNothing() {
        assertNull(AppUpdate.parse("", installed = "0.3"))
        assertNull(AppUpdate.parse("<html>Not here</html>", installed = "0.3"))
        assertNull(AppUpdate.parse("[]", installed = "0.3"))
        assertNull(AppUpdate.parse("""{"message": "Not Found"}""", installed = "0.3"))
        assertNull(AppUpdate.parse("""{"tag_name": 4, "html_url": "https://github.com/x/y"}""", installed = "0.3"))
        assertNull(AppUpdate.parse(release().dropLast(20), installed = "0.3"))
    }

    @Test
    fun theAddressNamesTheRepository() {
        assertEquals(
            "https://api.github.com/repos/tbo47/stillthere/releases/latest",
            AppUpdate.latestReleaseUrl("tbo47/stillthere"),
        )
    }
}
