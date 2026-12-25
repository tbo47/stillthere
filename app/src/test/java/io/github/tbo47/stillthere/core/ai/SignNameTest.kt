package io.github.tbo47.stillthere.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignNameTest {

    private fun france(name: String) = SignName.fromCapitals(name, country = "fr")
    private fun elsewhere(name: String) = SignName.fromCapitals(name, country = "gb")

    @Test
    fun theNameTheRuleWasWrittenFor() {
        assertEquals("Pharmacie de l’Église", france("PHARMACIE DE L'EGLISE"))
    }

    @Test
    fun onlyANameWithoutAnySmallLetterIsInCapitals() {
        assertTrue(SignName.isAllCapitals("PHARMACIE DE L'EGLISE"))
        assertTrue(SignName.isAllCapitals("H&M"))
        assertTrue(SignName.isAllCapitals("ÉCOLE N°5"))
        assertFalse(SignName.isAllCapitals("Pharmacie"))
        assertFalse(SignName.isAllCapitals("McDONALD'S"))
        assertFalse(SignName.isAllCapitals("PHARMACIE de L'EGLISE"))
        // Nothing to make small: digits, and scripts without capitals.
        assertFalse(SignName.isAllCapitals("1664"))
        assertFalse(SignName.isAllCapitals("無印良品"))
        assertFalse(SignName.isAllCapitals(""))
    }

    @Test
    fun aNameThatIsNotInCapitalsIsLeftAlone() {
        for (name in listOf("Pharmacie de l'Eglise", "agnès b.", "McDONALD'S", "BOULANGERIE Martin", "無印良品", "")) {
            assertEquals(name, france(name))
        }
    }

    @Test
    fun everyWordGetsACapitalAndSmallLetters() {
        assertEquals("Boulangerie Martin", france("BOULANGERIE MARTIN"))
        assertEquals("Zara", elsewhere("ZARA"))
        assertEquals("The Red Lion", elsewhere("THE RED LION"))
        assertEquals("Jean-Pierre Coiffure", france("JEAN-PIERRE COIFFURE"))
        // Accents the sign has are kept.
        assertEquals("École Élémentaire", france("ÉCOLE ÉLÉMENTAIRE"))
        assertEquals("Bäckerei Müller", SignName.fromCapitals("BÄCKEREI MÜLLER", "de"))
        // Other alphabets with capitals work the same way.
        assertEquals("Аптека Здоровье", SignName.fromCapitals("АПТЕКА ЗДОРОВЬЕ", "ru"))
        assertEquals("Φαρμακείο Αθηνάς", SignName.fromCapitals("ΦΑΡΜΑΚΕΊΟ ΑΘΗΝΆΣ", "gr"))
    }

    @Test
    fun whatStandsBetweenTheWordsIsKept() {
        assertEquals("Tom & Jerry / Bar-Tabac", elsewhere("TOM & JERRY / BAR-TABAC"))
        assertEquals("Monop'", france("MONOP'"))
        assertEquals("« Le Zinc »", france("« LE ZINC »"))
    }

    @Test
    fun wordsThatLinkAreSmallExceptAtTheStart() {
        assertEquals("Café de la Paix", france("CAFE DE LA PAIX"))
        assertEquals("Bar du Marché", france("BAR DU MARCHE"))
        assertEquals("Au Bon Pain", france("AU BON PAIN"))
        assertEquals("De la Terre à l’Assiette", france("DE LA TERRE A L'ASSIETTE"))
        assertEquals("Saint-Germain-des-Pres", france("SAINT-GERMAIN-DES-PRES"))
        assertEquals("Fish and Chips", elsewhere("FISH AND CHIPS"))
        assertEquals("Once Upon a Time", elsewhere("ONCE UPON A TIME"))
        assertEquals("House of the Rising Sun", elsewhere("HOUSE OF THE RISING SUN"))
        assertEquals("Casa de la Abuela", SignName.fromCapitals("CASA DE LA ABUELA", "es"))
        assertEquals("Trattoria da Mario e Figli", SignName.fromCapitals("TRATTORIA DA MARIO E FIGLI", "it"))
        assertEquals("Hotel am See", SignName.fromCapitals("HOTEL AM SEE", "de"))
        assertEquals("Gasthaus an der Alster", SignName.fromCapitals("GASTHAUS AN DER ALSTER", "de"))
        assertEquals("Casa do Pão", SignName.fromCapitals("CASA DO PÃO", "pt"))
    }

    @Test
    fun anArticleIsSmallOnlyInsideAPhrase() {
        // After a preposition it belongs to the phrase...
        assertEquals("Hôtel de la Gare", france("HOTEL DE LA GARE"))
        assertEquals("Chez la Mère Catherine", france("CHEZ LA MERE CATHERINE"))
        assertEquals("Le Chat et la Souris", france("LE CHAT ET LA SOURIS"))
        // ...after anything else it begins the name proper.
        assertEquals("Tabac Le Balto", france("TABAC LE BALTO"))
        assertEquals("Restaurant L’Atelier", france("RESTAURANT L'ATELIER"))
        assertEquals("Bar El Rincon", SignName.fromCapitals("BAR EL RINCON", "es"))
        assertEquals("Pizzeria Il Forno", SignName.fromCapitals("PIZZERIA IL FORNO", "it"))
    }

    @Test
    fun aWordWithAnApostrophe() {
        assertEquals("L’Occitane", france("L'OCCITANE"))
        assertEquals("Le Lion d’Or", france("LE LION D'OR"))
        assertEquals("Chez l’Ami Jean", france("CHEZ L'AMI JEAN"))
        assertEquals("C’est La Vie", france("C'EST LA VIE"))
        assertEquals("J’adore", france("J'ADORE"))
        assertEquals("Aujourd’hui", france("AUJOURD'HUI"))
        assertEquals("Joe's Cafe", elsewhere("JOE'S CAFE"))
        assertEquals("O'Neill's", elsewhere("O'NEILL'S"))
        assertEquals("All's Well", elsewhere("ALL'S WELL"))
        assertEquals("Trattoria dell'Orso", SignName.fromCapitals("TRATTORIA DELL'ORSO", "it"))
    }

    @Test
    fun theApostropheIsTheTypographicOneInFranceOnly() {
        assertEquals("Pharmacie de l’Église", france("PHARMACIE DE L’EGLISE"))
        assertEquals("Joe’s", france("JOE'S"))
        // Elsewhere it stays as it was read, whichever it was.
        assertEquals("L'Antica Pizzeria", SignName.fromCapitals("L'ANTICA PIZZERIA", "it"))
        assertEquals("L’Antica Pizzeria", SignName.fromCapitals("L’ANTICA PIZZERIA", "it"))
    }

    @Test
    fun frenchAccentsComeBackInFrance() {
        assertEquals("Boulangerie Pâtisserie", france("BOULANGERIE PATISSERIE"))
        assertEquals("Épicerie Générale", france("EPICERIE GENERALE"))
        assertEquals("Crêperie Sainte-Geneviève", france("CREPERIE SAINTE-GENEVIEVE"))
        assertEquals("Dupont Frères", france("DUPONT FRERES"))
        assertEquals("Chez René", france("CHEZ RENE"))
        assertEquals("Bien-Être et Beauté", france("BIEN-ETRE ET BEAUTE"))
        assertEquals("Au Cœur du Marché", france("AU COEUR DU MARCHE"))
        assertEquals("Pompes Funèbres Générales", france("POMPES FUNEBRES GENERALES"))
        assertEquals("Monaco knows them too", "Hôtel de Paris", SignName.fromCapitals("HOTEL DE PARIS", "mc"))
    }

    @Test
    fun noFrenchAccentsOutsideFrance() {
        assertEquals("Hotel Adler", SignName.fromCapitals("HOTEL ADLER", "ch"))
        assertEquals("Joe's Cafe", elsewhere("JOE'S CAFE"))
        assertEquals("Cinema Paradiso", SignName.fromCapitals("CINEMA PARADISO", "it"))
        assertEquals("Pharmacie de l'Eglise", SignName.fromCapitals("PHARMACIE DE L'EGLISE", "be"))
        assertEquals("Pharmacie de l'Eglise", SignName.fromCapitals("PHARMACIE DE L'EGLISE", null))
        assertEquals("Pharmacie de l'Eglise", SignName.fromCapitals("PHARMACIE DE L'EGLISE"))
    }

    @Test
    fun aLoneAIsThePrepositionInFrance() {
        assertEquals("À la Bonne Heure", france("A LA BONNE HEURE"))
        assertEquals("Prêt-à-Porter", france("PRET-A-PORTER"))
        assertEquals("Vente à Emporter", france("VENTE A EMPORTER"))
        assertEquals("5 à Sec", france("5 A SEC"))
        // Not a word of its own.
        assertEquals("Vitamine A", france("VITAMINE A"))
        assertEquals("A.P.C.", france("A.P.C."))
        assertEquals("A & B Coiffure", france("A & B COIFFURE"))
        assertEquals("A Taste of Honey", elsewhere("A TASTE OF HONEY"))
    }

    @Test
    fun teaAfterItsPrepositionInFrance() {
        assertEquals("Salon de Thé", france("SALON DE THE"))
        assertEquals("Le Palais des Thés", france("LE PALAIS DES THES"))
        assertEquals("The Kooples", france("THE KOOPLES"))
        assertEquals("Rock the Casbah", france("ROCK THE CASBAH"))
    }

    @Test
    fun acronymsAndNumbersStayAsTheyWereRead() {
        assertEquals("KFC", elsewhere("KFC"))
        assertEquals("Gare SNCF", france("GARE SNCF"))
        assertEquals("BNP Paribas", france("BNP PARIBAS"))
        assertEquals("H&M", elsewhere("H&M"))
        assertEquals("S.A.R.L. Dupont et Fils", france("S.A.R.L. DUPONT ET FILS"))
        assertEquals("E.Leclerc", france("E.LECLERC"))
        assertEquals("Lycée Henri-IV", france("LYCEE HENRI-IV"))
        assertEquals("Café Louis XVI", france("CAFE LOUIS XVI"))
        assertEquals("Ouvert 24H", france("OUVERT 24H"))
        assertEquals("3M", elsewhere("3M"))
        // Without a vowel, but a word.
        assertEquals("St Mary's", elsewhere("ST MARY'S"))
        assertEquals("Dr. Martens", elsewhere("DR. MARTENS"))
        // With a vowel an acronym cannot be told from a word; the brand index knows some.
        assertEquals("Ikea", elsewhere("IKEA"))
    }

    @Test
    fun theBrandIndexDecidesWhenItKnowsTheName() {
        val brands = mapOf("IKEA" to "IKEA", "LIDL" to "Lidl", "CREDIT AGRICOLE" to "Crédit Agricole", "APC" to "APC")
        fun read(name: String) = SignName.fromCapitals(name, "fr", brands::get)
        assertEquals("IKEA", read("IKEA"))
        assertEquals("Lidl", read("LIDL"))
        assertEquals("Crédit Agricole", read("CREDIT AGRICOLE"))
        assertEquals("APC", read("APC"))
        assertEquals("Pharmacie de l’Église", read("PHARMACIE DE L'EGLISE"))
        // It is not asked about a name that is not in capitals.
        assertEquals("Ikea", SignName.fromCapitals("Ikea", "fr") { error("asked about $it") })
    }

    @Test
    fun theLetterIFollowsTheCountry() {
        assertEquals("Işık Kırtasiye", SignName.fromCapitals("IŞIK KIRTASİYE", "tr"))
        assertEquals("İstanbul Kebap", SignName.fromCapitals("İSTANBUL KEBAP", "tr"))
        assertEquals("Istanbul Kebap", SignName.fromCapitals("ISTANBUL KEBAP", "de"))
    }

    @Test
    fun everyFrenchWordIsListedUnderItsBareForm() {
        assertTrue(SignName.FRENCH.size > 200)
        for ((bare, word) in SignName.FRENCH) {
            assertTrue("$word has no accent to bring back", bare != word)
            assertTrue("$bare is not what capitals show", bare.all { it in 'a'..'z' })
            assertEquals("$word is not in small letters", word.lowercase(), word)
        }
    }
}
