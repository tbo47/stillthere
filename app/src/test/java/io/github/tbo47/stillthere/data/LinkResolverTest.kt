package io.github.tbo47.stillthere.data

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.IOException

class LinkResolverTest {
    private lateinit var server: MockWebServer
    private lateinit var resolver: LinkResolver

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        resolver = LinkResolver(OkHttpClient())
    }

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    private fun at(path: String): String = server.url(path).toString()

    private fun redirect(to: String, code: Int = 302) = MockResponse().setResponseCode(code).setHeader("Location", to)

    @Test
    fun aPageThatAnswersItselfIsAskedOnceAndOnlyForItsHeaders() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("never read"))
        assertEquals(listOf(at("/menu")), resolver.follow(at("/menu")))
        assertEquals(1, server.requestCount)
        val request = server.takeRequest()
        assertEquals("HEAD", request.method)
        assertEquals("/menu", request.path)
    }

    @Test
    fun everyRedirectIsReportedInOrder() {
        server.enqueue(redirect("/b", 301))             // relative to the address asked
        server.enqueue(redirect(at("/c?table=4"), 307)) // absolute
        server.enqueue(MockResponse().setResponseCode(200))
        assertEquals(listOf(at("/a"), at("/b"), at("/c?table=4")), resolver.follow(at("/a")))
        assertEquals(3, server.requestCount)
    }

    @Test
    fun aCircleIsLeft() {
        server.enqueue(redirect("/b"))
        server.enqueue(redirect("/a"))
        assertEquals(listOf(at("/a"), at("/b")), resolver.follow(at("/a")))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun noMoreThanFourRedirectsAreFollowed() {
        for (i in 1..8) server.enqueue(redirect("/$i"))
        val chain = resolver.follow(at("/0"))
        assertEquals(listOf(at("/0"), at("/1"), at("/2"), at("/3"), at("/4")), chain)
        assertEquals(LinkResolver.MAX_REDIRECTS, server.requestCount)
    }

    @Test
    fun onlyWebAddressesAreFollowed() {
        // A link that wants to open an app, as "get our app" codes do.
        server.enqueue(redirect("market://details?id=com.example"))
        assertEquals(listOf(at("/app")), resolver.follow(at("/app")))

        assertEquals(listOf("Table 12"), resolver.follow("Table 12"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun anErrorOrARedirectWithoutAnAddressEndsTheChain() {
        server.enqueue(MockResponse().setResponseCode(404))
        assertEquals(listOf(at("/gone")), resolver.follow(at("/gone")))

        server.enqueue(MockResponse().setResponseCode(302))
        assertEquals(listOf(at("/nowhere")), resolver.follow(at("/nowhere")))

        server.enqueue(redirect("/b"))
        server.enqueue(MockResponse().setResponseCode(405)) // the server does not answer HEAD
        assertEquals(listOf(at("/a"), at("/b")), resolver.follow(at("/a")))
    }

    @Test
    fun aServerThatCannotBeReachedLeavesTheLinkAsItIs() {
        val url = at("/menu")
        server.shutdown()
        assertEquals(listOf(url), resolver.follow(url))
    }

    // --- plain http ---

    /** Every address the resolver asked, in order. */
    private val asked = arrayListOf<String>()

    /**
     * A resolver for which made-up sites exist: a request to one of [sites] ("https://short.example")
     * is answered by the test server given for it, any other fails as an unreachable server does.
     */
    private fun resolverFor(vararg sites: Pair<String, MockWebServer>): LinkResolver {
        val table = sites.toMap()
        return LinkResolver(
            OkHttpClient.Builder().addInterceptor { chain ->
                val url = chain.request().url
                asked.add(url.toString())
                val target = table["${url.scheme}://${url.host}"] ?: throw IOException("not served")
                chain.proceed(chain.request().newBuilder().url(target.url(url.encodedPath)).build())
            }.build(),
        )
    }

    @Test
    fun aPlainHttpAddressIsAskedOverHttpsFirst() {
        // As on a phone, which refuses plain http: only the https addresses answer.
        val resolver = resolverFor("https://short.example" to server, "https://bistro.example" to server)
        server.enqueue(redirect("https://bistro.example/"))
        server.enqueue(MockResponse().setResponseCode(200))
        assertEquals(
            listOf("http://short.example/x", "https://short.example/x", "https://bistro.example/"),
            resolver.follow("http://short.example/x"),
        )
        // The https address is asked once, and the plain one never.
        assertEquals(listOf("https://short.example/x", "https://bistro.example/"), asked)
    }

    @Test
    fun aSiteThatAnswersOverHttpsIsReportedWithItsHttpsAddress() {
        val resolver = resolverFor("https://bistro.example" to server)
        server.enqueue(MockResponse().setResponseCode(200))
        assertEquals(
            listOf("http://bistro.example/menu", "https://bistro.example/menu"),
            resolver.follow("http://bistro.example/menu"),
        )
        assertEquals(listOf("https://bistro.example/menu"), asked)
    }

    @Test
    fun aRedirectToPlainHttpIsAskedOverHttpsToo() {
        val resolver = resolverFor("https://short.example" to server, "https://bistro.example" to server)
        server.enqueue(redirect("http://bistro.example/menu"))
        server.enqueue(MockResponse().setResponseCode(200))
        assertEquals(
            listOf("https://short.example/x", "http://bistro.example/menu", "https://bistro.example/menu"),
            resolver.follow("https://short.example/x"),
        )
        assertEquals(listOf("https://short.example/x", "https://bistro.example/menu"), asked)
    }

    @Test
    fun withoutAnAnswerOverHttpsThePlainAddressIsAsked() {
        // Where plain http is allowed: https has only an error page, http forwards.
        val plain = MockWebServer()
        plain.start()
        try {
            val resolver = resolverFor("https://old.example" to server, "http://old.example" to plain, "https://bistro.example" to server)
            server.enqueue(MockResponse().setResponseCode(404))
            plain.enqueue(redirect("https://bistro.example/"))
            server.enqueue(MockResponse().setResponseCode(200))
            assertEquals(listOf("http://old.example/x", "https://bistro.example/"), resolver.follow("http://old.example/x"))
            assertEquals(listOf("https://old.example/x", "http://old.example/x", "https://bistro.example/"), asked)
        } finally {
            plain.shutdown()
        }
    }

    @Test
    fun aPlainAddressThatAnswersNowhereStaysAsItIs() {
        val resolver = resolverFor()
        assertEquals(listOf("http://old.example/x"), resolver.follow("http://old.example/x"))
        assertEquals(listOf("https://old.example/x", "http://old.example/x"), asked)
    }

    @Test
    fun onlyPlainHttpOnItsUsualPortHasAnHttpsAddressToTry() {
        assertEquals("https://example.com/a?b=c", LinkResolver.secured("http://example.com/a?b=c".toHttpUrl()).toString())
        assertEquals("https://example.com/", LinkResolver.secured("http://example.com:80".toHttpUrl()).toString())
        assertNull(LinkResolver.secured("http://example.com:8080/a".toHttpUrl()))
        assertNull(LinkResolver.secured("https://example.com/a".toHttpUrl()))
    }
}
