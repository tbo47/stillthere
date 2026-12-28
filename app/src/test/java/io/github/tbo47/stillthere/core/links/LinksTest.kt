package io.github.tbo47.stillthere.core.links

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinksTest {
    private val restaurant = mapOf("amenity" to "restaurant", "name" to "Le Troquet")
    private val shop = mapOf("shop" to "bakery")

    private fun link(text: String): String = (Links.read(text) as QrContent.Link).url

    /** What is offered for a QR code holding [text], scanned at a restaurant. */
    private fun offer(text: String, tags: Map<String, String> = restaurant): LinkProposal =
        Links.propose(listOf(link(text)), tags)

    private fun kinds(proposal: LinkProposal) = proposal.choices.map { it.kind }

    @Test
    fun aWebAddressIsTidied() {
        // QR codes are often all capitals, which makes them smaller; the path keeps its case.
        assertEquals("https://www.example.com/Menu?id=3", link("HTTPS://WWW.EXAMPLE.COM/Menu?utm_source=qr&id=3&fbclid=abc#"))
        assertEquals("https://www.example.fr", link("  www.example.fr \n"))
        assertEquals("https://example.com/menu.pdf", link("example.com/menu.pdf"))
        assertEquals("https://example.com/a", link("URL:https://example.com/a"))
        assertEquals("https://example.com/", link("https://example.com/?utm_medium=table"))
        assertEquals("http://example.com:8080/a#top", link("http://example.com:8080/a#top"))
    }

    @Test
    fun trackingParametersAreCutOffAndOthersKept() {
        assertEquals("https://example.com/?ref=door&page=2", link("https://example.com/?ref=door&igsh=abc&page=2&utm_whatever=1"))
        assertTrue("fbclid" in TRACKING_PARAMS && "utm_source" in TRACKING_PARAMS && "igsh" in TRACKING_PARAMS)
        assertFalse("id" in TRACKING_PARAMS || "ref" in TRACKING_PARAMS || "page" in TRACKING_PARAMS)
        // Ids of a campaign, of an advertisement and of the reader of a newsletter.
        assertEquals(
            "https://example.com/menu?lang=fr",
            link("https://example.com/menu?pk_source=flyer&_hsmi=12&mkt_tok=AbC&lang=fr&ref_src=twsrc%5Etfw&fbadid=7&sfmc_id=9"),
        )
        // Names that are in the registry but select the page on other sites stay.
        assertEquals("https://example.com/?cid=4&sid=2&pp=1&adid=8&kb=3", link("https://example.com/?cid=4&sid=2&pp=1&adid=8&kb=3"))
        // Compared exactly: a parameter is not cut off for resembling one.
        assertEquals("https://example.com/?fbclid2=a&Si=b", link("https://example.com/?fbclid2=a&Si=b&si=c"))
        assertEquals(210, TRACKING_PARAMS.size)
    }

    @Test
    fun aLinkCopiedFromAnInstagramBioLosesAllItsTracking() {
        // What "Copy link" gives for the website in a place's Instagram profile: Instagram adds
        // three utm_ parameters to it and a click id of some 180 characters.
        val copied = "https://www.example.fr/?utm_source=ig&utm_medium=social&utm_content=link_in_bio&fbclid=" +
            "PAb21jcAAaBbCcleHRuA2FlbQIxMQBwZG9mAnNydGMGYXBwX2lkDzAwMDAwMDAwMDAwMDAwMAABp-aBcDeF-gHiJkLmNoPqRsTuVwXyZ_aem_aBcDeFgHiJkLmNoPqRsTuV"
        assertEquals("https://www.example.fr/", link(copied))
        assertEquals("https://www.example.fr/", Links.pasted(copied))
        assertEquals("https://www.example.fr/", Links.pasted("Le Troquet\n$copied"))
        // Also when a forwarder adds them on the way, and for whatever is offered.
        for (chain in listOf(listOf(copied), listOf("https://qr.example/x9", copied))) {
            val proposal = Links.propose(chain, shop)
            assertEquals("https://www.example.fr/", proposal.url)
            assertEquals(listOf(LinkChoice(LinkKind.WEBSITE, "https://www.example.fr/")), proposal.choices)
        }
        assertEquals("https://www.example.fr/", Links.settle(listOf(copied, "https://www.example.fr/fr/?fbclid=abc")))
    }

    @Test
    fun whatIsNoWebAddressStaysText() {
        assertEquals(QrContent.Wifi, Links.read("WIFI:S:Troquet;T:WPA;P:secret;;"))
        for (text in listOf(
            "tel:+33123456789", "mailto:hello@example.com", "Table 12", "ftp://example.com/a", "v1.2",
            "https://user:password@example.com/", "https://exa mple.com", "BEGIN:VCARD\nFN:Le Troquet\nEND:VCARD",
        )) {
            assertEquals(text, QrContent.Other(text), Links.read(text))
        }
    }

    @Test
    fun aPastedTextGivesTheAddressInIt() {
        // The address alone, in every form a QR code may hold it.
        assertEquals("https://www.instagram.com/le_troquet/", Links.pasted("https://www.instagram.com/le_troquet/?igsh=MWx5"))
        assertEquals("https://www.example.fr", Links.pasted("  www.example.fr \n"))
        assertEquals("https://example.com/Menu", Links.pasted("HTTPS://EXAMPLE.COM/Menu"))
        // Among other words, as "Share" writes it; the first one counts.
        assertEquals(
            "https://example.com/troquet?id=4",
            Links.pasted("Le Troquet on Example:\nhttps://example.com/troquet?utm_source=share&id=4 and https://example.com/other"),
        )
        // Without what closes the sentence, but with a bracket of its own.
        assertEquals("https://example.com/menu", Links.pasted("Our menu (https://example.com/menu)."))
        assertEquals("https://example.com/a", Links.pasted("See “https://example.com/a”, please"))
        assertEquals("https://en.wikipedia.org/wiki/Troquet_(bar)", Links.pasted("Read https://en.wikipedia.org/wiki/Troquet_(bar)."))
        // Only the whole text may do without https://.
        for (text in listOf(
            "", "  ", "Le Troquet", "see example.com for more", "tel:+33123456789", "sk-ant-secret",
            "WIFI:S:Troquet;T:WPA;P:secret;;", "https://", "ftp://example.com/a", "https://user:password@example.com/",
        )) {
            assertNull(text, Links.pasted(text))
        }
    }

    @Test
    fun aPastedInstagramLinkGoesToContactInstagram() {
        for (text in listOf(
            "https://www.instagram.com/le_troquet?igsh=MWx5",
            "https://www.instagram.com/le_troquet/profilecard/?igsh=MWx5",
            "Le Troquet (@le_troquet) https://www.instagram.com/le_troquet/",
        )) {
            val proposal = Links.propose(listOf(Links.pasted(text)!!), restaurant)
            assertEquals(text, listOf(LinkChoice(LinkKind.INSTAGRAM, "le_troquet")), proposal.choices)
            assertEquals(text, mapOf("contact:instagram" to "le_troquet"), Links.apply(emptyMap(), proposal.choices.single()))
        }
    }

    @Test
    fun aPlainLinkIsTheWebsiteOrForPlacesWithAMenuMaybeTheMenu() {
        assertEquals(listOf(LinkKind.WEBSITE), kinds(offer("https://example.com/", shop)))
        assertEquals(listOf(LinkKind.WEBSITE), kinds(offer("https://example.com/menu", mapOf("tourism" to "hotel"))))

        val home = offer("https://example.com/")
        assertEquals(listOf(LinkKind.WEBSITE, LinkKind.MENU), kinds(home))
        assertEquals(LinkChoice(LinkKind.WEBSITE, "https://example.com/"), home.choices[home.suggested])
        assertNull(home.shortLink)

        for (menu in listOf("https://example.com/carte.pdf", "https://menu.example.com/t/12", "https://example.com/la-carte", "https://example.com/files/ETE.PDF")) {
            val proposal = offer(menu)
            assertEquals(menu, LinkKind.MENU, proposal.choices[proposal.suggested].kind)
        }
        // Also a bar, and a restaurant that is marked as closed.
        assertTrue(LinkKind.MENU in kinds(offer("https://example.com/", mapOf("amenity" to "bar"))))
        assertTrue(LinkKind.MENU in kinds(offer("https://example.com/", mapOf("disused:amenity" to "restaurant"))))
    }

    @Test
    fun aProfileOnASocialNetworkGetsItsOwnKey() {
        val expected = mapOf(
            "https://m.facebook.com/LeTroquet/" to LinkChoice(LinkKind.FACEBOOK, "https://www.facebook.com/LeTroquet"),
            "https://www.facebook.com/LeTroquet/menu" to LinkChoice(LinkKind.FACEBOOK, "https://www.facebook.com/LeTroquet"),
            "https://www.facebook.com/profile.php?id=100064" to LinkChoice(LinkKind.FACEBOOK, "https://www.facebook.com/profile.php?id=100064"),
            "https://www.facebook.com/people/Le-Troquet/100064123/" to LinkChoice(LinkKind.FACEBOOK, "https://www.facebook.com/people/Le-Troquet/100064123"),
            "https://x.com/troquet" to LinkChoice(LinkKind.TWITTER, "https://x.com/troquet"),
            "https://twitter.com/troquet?s=20" to LinkChoice(LinkKind.TWITTER, "https://twitter.com/troquet"),
            "https://www.tiktok.com/@troquet?lang=fr" to LinkChoice(LinkKind.TIKTOK, "https://www.tiktok.com/@troquet"),
            "https://youtube.com/@troquet" to LinkChoice(LinkKind.YOUTUBE, "https://www.youtube.com/@troquet"),
            "https://www.youtube.com/channel/UC123/videos" to LinkChoice(LinkKind.YOUTUBE, "https://www.youtube.com/channel/UC123"),
            "https://www.linkedin.com/company/troquet/about/" to LinkChoice(LinkKind.LINKEDIN, "https://www.linkedin.com/company/troquet"),
            "https://t.me/troquet" to LinkChoice(LinkKind.TELEGRAM, "https://t.me/troquet"),
        )
        for ((text, choice) in expected) {
            val proposal = offer(text)
            assertEquals(text, listOf(choice), proposal.choices)
            assertEquals(text, choice.value, proposal.url)
        }
    }

    @Test
    fun anInstagramProfileIsStoredAsTheAccountName() {
        // The second one is what Instagram's own "QR code" of a profile holds.
        val expected = mapOf(
            "https://www.instagram.com/le_troquet/?igshid=abc" to "le_troquet",
            "https://www.instagram.com/LeTroquet?igsh=MWx5&utm_source=qr" to "LeTroquet",
            "instagram.com/le.troquet" to "le.troquet",
            "HTTPS://INSTAGRAM.COM/troquet/reels/" to "troquet",
        )
        for ((text, name) in expected) {
            val proposal = offer(text)
            assertEquals(text, listOf(LinkChoice(LinkKind.INSTAGRAM, name)), proposal.choices)
            // What "Open in the browser" opens is still the profile.
            assertEquals(text, "https://www.instagram.com/$name", proposal.url)
            assertEquals(text, name, Links.apply(restaurant, proposal.choices.single())["contact:instagram"])
        }
        // Over an address that is there already, under the key the object uses.
        val old = restaurant + ("instagram" to "https://www.instagram.com/le_troquet/")
        val after = Links.apply(old, offer("https://www.instagram.com/le_troquet/").choices.single())
        assertEquals("le_troquet", after["instagram"])
        assertFalse("contact:instagram" in after)
    }

    @Test
    fun aWhatsAppLinkIsStoredAsTheNumber() {
        for (text in listOf("https://wa.me/33612345678", "https://api.whatsapp.com/send?phone=%2B33612345678&text=hi")) {
            val proposal = offer(text)
            assertEquals(text, listOf(LinkChoice(LinkKind.WHATSAPP, "+33612345678")), proposal.choices)
            assertEquals(text, "https://wa.me/33612345678", proposal.url)
        }
    }

    @Test
    fun otherPagesOfASocialNetworkAreOrdinaryLinks() {
        for (text in listOf(
            "https://www.instagram.com/p/Cxyz123/", "https://www.instagram.com/", "https://www.facebook.com/sharer/sharer.php?u=x",
            "https://www.facebook.com/profile.php", "https://x.com/intent/follow?screen_name=troquet",
            "https://www.youtube.com/watch?v=abc", "https://t.me/+AbCdEf123", "https://wa.me/message/ABCDEF",
            "https://www.tiktok.com/tag/food", "https://www.linkedin.com/feed/",
            // Not x.com, although it ends the same way.
            "https://netflix.com/troquet",
        )) {
            assertEquals(text, LinkKind.WEBSITE, offer(text).choices.first().kind)
        }
    }

    @Test
    fun aForwarderIsReplacedByWhereItLeads() {
        val short = "https://qr.example.net/a1"

        val menu = Links.propose(listOf(short, "https://www.restaurant.example/carte.pdf?utm_source=qr"), restaurant)
        assertEquals("https://www.restaurant.example/carte.pdf", menu.url)
        assertEquals(short, menu.shortLink)
        assertEquals(LinkChoice(LinkKind.MENU, "https://www.restaurant.example/carte.pdf"), menu.choices[menu.suggested])

        // The network then sends visitors without an account to its login page: not followed.
        val profile = Links.propose(
            listOf(short, "https://www.instagram.com/troquet/", "https://www.instagram.com/accounts/login/?next=%2Ftroquet%2F"),
            restaurant,
        )
        assertEquals(listOf(LinkChoice(LinkKind.INSTAGRAM, "troquet")), profile.choices)
        assertEquals("https://www.instagram.com/troquet", profile.url)
        assertEquals(short, profile.shortLink)

        // Two forwarders in a row.
        assertEquals(
            "https://shop.example/",
            Links.settle(listOf(short, "https://bit.example/x", "https://shop.example/", "https://shop.example/fr/")),
        )
    }

    @Test
    fun whatASiteDoesWithinItselfIsNotFollowed() {
        // The printed address outlives this summer's menu file, but the file says it is a menu.
        val menu = Links.propose(listOf("https://restaurant.example/qr", "https://restaurant.example/carte-ete.pdf"), restaurant)
        assertEquals("https://restaurant.example/qr", menu.url)
        assertNull(menu.shortLink)
        assertEquals(LinkKind.MENU, menu.choices[menu.suggested].kind)

        assertEquals("https://example.com/", Links.settle(listOf("https://example.com/", "https://www.example.com/fr/")))
        assertEquals("https://example.com/a", Links.settle(listOf("https://example.com/a")))

        // A share link that leads to the page it shares.
        val shared = Links.propose(listOf("https://www.facebook.com/share/1Abc/", "https://www.facebook.com/LeTroquet/"), restaurant)
        assertEquals(listOf(LinkChoice(LinkKind.FACEBOOK, "https://www.facebook.com/LeTroquet")), shared.choices)
        assertNull(shared.shortLink)
    }

    @Test
    fun aMoveToHttpsIsTakenOver() {
        assertEquals("https://example.com/a", Links.settle(listOf("http://example.com/a", "https://example.com/a")))
        assertEquals("https://example.com", Links.settle(listOf("http://example.com", "https://example.com/", "https://example.com/fr/")))
        // Another host may not answer on https under the printed name.
        assertEquals("http://example.com", Links.settle(listOf("http://example.com", "https://www.example.com/")))
        // What the resolver reports for a code that says http://: the https address comes as a hop.
        assertEquals(
            "https://bistro.example/",
            Links.settle(listOf("http://short.example/x", "https://short.example/x", "https://bistro.example/")),
        )
        assertEquals(
            "https://example.com",
            Links.settle(listOf("http://example.com", "https://example.com/", "https://www.example.com/")),
        )
        assertEquals("http://example.com/a", Links.settle(listOf("http://example.com/a", "http://example.com/b")))
    }

    @Test
    fun theKeyIsTheOneTheObjectAlreadyUses() {
        assertEquals("website", Links.keyFor(LinkKind.WEBSITE, restaurant))
        assertEquals("contact:website", Links.keyFor(LinkKind.WEBSITE, restaurant + ("contact:website" to "https://old.example")))
        assertEquals("website", Links.keyFor(LinkKind.WEBSITE, mapOf("website" to "a", "contact:website" to "b")))
        assertEquals("website:menu", Links.keyFor(LinkKind.MENU, restaurant))
        assertEquals("contact:instagram", Links.keyFor(LinkKind.INSTAGRAM, restaurant))
        assertEquals("instagram", Links.keyFor(LinkKind.INSTAGRAM, mapOf("instagram" to "troquet")))

        val after = Links.apply(restaurant + ("contact:website" to "https://old.example"), LinkChoice(LinkKind.WEBSITE, "https://new.example"))
        assertEquals("https://new.example", after["contact:website"])
        assertFalse("website" in after)
        assertEquals("https://example.com/carte", Links.apply(restaurant, LinkChoice(LinkKind.MENU, "https://example.com/carte"))["website:menu"])
    }

    @Test
    fun theLinksOfAnObjectAreListedInAFixedOrder() {
        val tags = mapOf(
            "contact:instagram" to "troquet", "amenity" to "restaurant", "website:menu" to "https://example.com/carte",
            "contact:website" to "https://www.example.com/", "url" to "https://elsewhere.example",
        )
        assertEquals(
            listOf(
                StoredLink(LinkKind.WEBSITE, "contact:website", "https://www.example.com/"),
                StoredLink(LinkKind.MENU, "website:menu", "https://example.com/carte"),
                StoredLink(LinkKind.INSTAGRAM, "contact:instagram", "troquet"),
            ),
            Links.present(tags),
        )
        assertEquals("example.com", Links.display("https://www.example.com/"))
        assertEquals("example.com/carte?t=1", Links.display("http://example.com/carte?t=1"))
        assertEquals("troquet", Links.display("troquet"))
    }

    @Test
    fun aStoredValueCanBeOpenedWhenItIsOrMakesAnAddress() {
        assertEquals("https://example.com/a", Links.openUrl(LinkKind.WEBSITE, "https://example.com/a"))
        assertEquals("https://www.example.com", Links.openUrl(LinkKind.WEBSITE, "www.example.com"))
        assertEquals("https://www.instagram.com/troquet", Links.openUrl(LinkKind.INSTAGRAM, "@troquet"))
        assertEquals("https://www.facebook.com/LeTroquet", Links.openUrl(LinkKind.FACEBOOK, "LeTroquet"))
        assertEquals("https://www.tiktok.com/@troquet", Links.openUrl(LinkKind.TIKTOK, "troquet"))
        // A name with a dot is a name, where names are understood; elsewhere it is an address.
        assertEquals("https://www.instagram.com/le.troquet", Links.openUrl(LinkKind.INSTAGRAM, "le.troquet"))
        assertEquals("https://instagram.com/troquet", Links.openUrl(LinkKind.INSTAGRAM, "instagram.com/troquet"))
        assertEquals("https://troquet.example", Links.openUrl(LinkKind.YOUTUBE, "troquet.example"))
        assertEquals("https://wa.me/33612345678", Links.openUrl(LinkKind.WHATSAPP, "+33 6 12 34 56 78"))
        assertNull(Links.openUrl(LinkKind.WEBSITE, "see the sign"))
        assertNull(Links.openUrl(LinkKind.YOUTUBE, "troquet"))
        assertNull(Links.openUrl(LinkKind.WHATSAPP, "yes"))
    }

    @Test
    fun aValueLongerThanATagMayBeDoesNotFit() {
        val base = "https://example.com/"
        assertTrue(Links.fits(base + "a".repeat(255 - base.length)))
        assertFalse(Links.fits(base + "a".repeat(256 - base.length)))
    }
}
