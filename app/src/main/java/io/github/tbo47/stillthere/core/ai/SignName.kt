package io.github.tbo47.stillthere.core.ai

import java.text.Normalizer
import java.util.Locale

/**
 * A name that a sign prints in capitals, written the way a map writes names:
 * "PHARMACIE DE L'EGLISE" becomes "Pharmacie de l’Église".
 *
 * Capitals on a sign are a matter of lettering, not of spelling, so the AI scanner's reading is
 * rewritten before the user sees it. A name with a single small letter in it was written that way
 * on purpose and is never touched. The result is a proposal like every other value of a scan: it
 * is shown in the review, where it can be corrected.
 */
object SignName {

    /** True when [name] has capital letters and no small one. A script without capitals never has. */
    fun isAllCapitals(name: String): Boolean = name.any(Char::isUpperCase) && name.none(Char::isLowerCase)

    /**
     * [name] in ordinary capitalisation when it [isAllCapitals], unchanged otherwise.
     *
     * @param country lower-case ISO code of the country the POI is in. It decides the French
     *   spelling rules (accents, apostrophe) and which small letter an `I` has.
     * @param brand how the brand index writes a name it knows, or null: "IKEA", "KFC" and "Lidl"
     *   cannot be told apart by rule. Its answer is used as it is.
     */
    fun fromCapitals(name: String, country: String? = null, brand: (String) -> String? = { null }): String {
        if (!isAllCapitals(name)) return name
        brand(name)?.let { return it }
        val french = country in FRENCH_SPEAKING
        val locale = if (country in DOTLESS_I) Locale.forLanguageTag("tr") else Locale.ROOT

        /** One run of letters. What reads as an acronym or a number stays as it was read. */
        fun cased(letters: String, capital: Boolean): String {
            if (letters.any(Char::isDigit)) return letters
            val lower = letters.lowercase(Locale.ROOT)
            if (capital && lower !in ABBREVIATIONS && (isAcronym(letters) || ROMAN.matches(letters))) return letters
            val spelled = FRENCH.takeIf { french }?.get(lower) ?: letters.lowercase(locale)
            return if (capital) spelled.replaceFirstChar { it.titlecase(locale) } else spelled
        }

        val words = WORD.findAll(name).toList()
        val out = StringBuilder(name.length)
        var end = 0
        var afterLink = false
        var previous = ""
        for ((i, word) in words.withIndex()) {
            out.append(name, end, word.range.first)
            val first = i == 0
            val parts = word.value.split('\'', '’')
            val marks = word.value.filter { it == '\'' || it == '’' }
            val lone = parts.size == 1
            val head = parts[0].lowercase(Locale.ROOT)

            // A single letter is a word of its own only between two words: the "A" of "A.P.C.",
            // "H&M" and "VITAMINE A" is not the one of "PRET A PORTER".
            val next = words.getOrNull(i + 1)
            val inPhrase = next != null &&
                GAP.matches(name.substring(word.range.last + 1, next.range.first)) &&
                (first || GAP.matches(name.substring(end, word.range.first)))

            val elided = !lone && parts[1].length > 1
            val link = when {
                !lone -> elided && head in ELIDED_LINKS
                head.length == 1 -> head in LETTER_LINKS && inPhrase
                else -> head in LINKS
            }
            // "Tabac Le Balto" but "Café de la Paix": an article is small only inside a phrase.
            val article = if (lone) head in ARTICLES else elided && head == "l"
            val small = !first && (link || (article && afterLink))

            out.append(
                when {
                    lone && french && head == "a" && link -> if (small) "à" else "À"
                    lone && french && head == "the" && previous in BEFORE_TEA -> "Thé"
                    lone -> cased(parts[0], capital = !small)
                    else -> {
                        // "l’Église", "d’Or", "O'Neill": a noun follows. "C’est", "Joe's": none does.
                        val noun = link || article || (elided && head == "o")
                        parts.withIndex().joinToString("") { (n, part) ->
                            val mark = if (n == 0) "" else if (french) "’" else marks[n - 1].toString()
                            mark + cased(part, capital = if (n == 0) !small else n == 1 && noun)
                        }
                    }
                }
            )
            afterLink = link || (lone && head == "chez")
            previous = if (lone) head else ""
            end = word.range.last + 1
        }
        out.append(name, end, name.length)
        return out.toString()
    }

    /** "KFC", "SNCF", "BNP": Latin capitals without a vowel are not read as a word. */
    private fun isAcronym(letters: String): Boolean =
        letters.length >= 2 && letters.all { it in 'A'..'Z' } && letters.none { it in "AEIOUY" }

    private fun wordSet(text: String): Set<String> =
        text.split(Regex("\\s+")).filterTo(LinkedHashSet()) { it.isNotEmpty() }

    /** A word without its accents, as capitals show it: "église" is `eglise`, "cœur" is `coeur`. */
    internal fun plain(word: String): String =
        Normalizer.normalize(word.replace("œ", "oe"), Normalizer.Form.NFD).replace(MARKS, "")

    /** Letters and digits, with the apostrophes inside them: "L'EGLISE" is one word. */
    private val WORD = Regex("[\\p{L}\\p{M}\\p{N}]+(?:['’][\\p{L}\\p{M}\\p{N}]+)*")

    /** What stands between two words of one phrase. */
    private val GAP = Regex("\\s+|-")
    private val MARKS = Regex("\\p{M}+")
    private val ROMAN = Regex("[IVX]{2,}")

    /** Where signs are in French. Elsewhere "HOTEL" and "CINEMA" may be another language's word. */
    private val FRENCH_SPEAKING = setOf("fr", "mc")

    /** Where the small letter of `I` is `ı` and the capital of `i` is `İ`. */
    private val DOTLESS_I = setOf("tr", "az")

    /** Words without a vowel that are no acronyms. */
    private val ABBREVIATIONS = setOf("st", "dr", "mr", "mrs", "jr", "ltd")

    /**
     * Prepositions, conjunctions and the like, small anywhere but at the start of a name, in the
     * languages the app is most likely used in. Left out on purpose: `van` and `al`, which begin
     * as many proper names ("Van Dijk", "Al Diwan") as they link words.
     */
    private val LINKS = wordSet(
        """
        de du des au aux à et en sur sous pour par dans avec sans
        of and at in on for by to with from the an
        del y con por para
        di da della dello dei degli delle alla alle per
        do dos das em
        und am im zum zur von vom bei für mit
        op
        """
    )

    /** The same, of one letter. */
    private val LETTER_LINKS = setOf("a", "à", "y", "e")

    /** The same, with an apostrophe: "d'Or", "dell'Orso". */
    private val ELIDED_LINKS = setOf("d", "dell", "all", "nell", "sull", "dall")

    /** Small after one of the above or after "chez", capital where they begin the name proper. */
    private val ARTICLES = wordSet("le la les un une el los las il lo gli der die den dem het een")

    /** After these, "THE" is the French for tea: "Salon de Thé". */
    private val BEFORE_TEA = setOf("de", "du", "au")

    /**
     * French words that lose their accents in capitals, for names read in France: a word of the
     * name that equals one of them without its accents ([plain]) is written like it. Only words
     * whose bare form is no other word a shop name is likely to hold – so no `côte` (cote, côté),
     * `pâte` (pâté), `prés` (près), `très` (the Spanish three) or `comté` (comte).
     */
    internal val FRENCH: Map<String, String> = wordSet(
        """
        église épicerie épicier épices école hôtel hôtels hôtellerie hôpital théâtre cinéma cinémas
        ciné musée opéra lycée collège université faculté académie bibliothèque médiathèque
        ludothèque crèche préfecture cathédrale château châteaux cité résidence gîte gîtes dépôt
        déchetterie trésorerie sénat assemblée cimetière presbytère comédie variétés

        café cafés cafétéria pâtisserie pâtisseries pâtissier crêperie crêpe crêpes crémerie crémier
        crème rôtisserie rôtisseur brûlerie supermarché hypermarché marché marchés supérette
        dégustation spécialité spécialités gâteau gâteaux thés bière bières légumes pêche pêcheur
        pêcheurs pêcherie marée crustacés huître huîtres blé blés bœuf œuf œufs apéro apéritif
        fraîche fraîches goût goûter délice délices régal méditerranée méditerranéen
        méditerranéenne végétarien végétal français française françaises régional régionale

        beauté esthétique esthéticienne épilation santé médical médicale médicaux médecin médecins
        médecine vétérinaire vétérinaires kinésithérapeute kinésithérapie ostéopathe ostéopathie
        orthopédie pédiatre pédicure prothèse prothésiste infirmière infirmières diététique

        téléphone téléphonie télé télévision télécom vidéo électricité électricien électrique
        électroménager électronique numérique réparation réparations dépannage clé clés sécurité
        métallerie rénovation bâtiment matériaux matériel décoration déco créateur créateurs
        création créations céramique antiquités contrôle énergie énergies vélo vélos équipement
        équipements établissement établissements équitation événement événements évasion édition
        éditions sérigraphie détail dégriffé ébéniste ébénisterie géomètre comptabilité
        immobilière crédit société général générale générales épargne mutualité intérim funéraire
        funéraires funèbres prêt vêtement vêtements bébé bébés nouveautés qualité proximité
        étudiant étudiants pépinière pépiniériste

        étoile étoiles été époque épi épis écrin éclat écluse écurie écureuil élégance émeraude
        équilibre étang éveil étape élysée élysées âme âge île îles îlot forêt fête fêtes rêve rêves
        trésor trésors idéal idéale idée idées fée fées pensée pensées légende lumière lumières
        rivière matière matières bergère boulangère chaumière verrière première modèle bohème
        vallée allée entrée océan chêne chênes cèdre cèdres abbé maréchal président noël
        république liberté égalité fraternité amitié vérité sérénité félicité défense réunion
        région métropole communauté pyrénées châtelet trocadéro ménilmontant sébastopol médicis
        frère frères père mère sœur sœurs cœur cœurs maître maîtres hôte hôtes tête être après
        déjà voilà

        andré andrée rené renée hélène irène adèle angèle gisèle jérôme frédéric frédérique
        stéphane stéphanie sébastien béatrice cécile céline valérie véronique gérard léon léa
        léonie léonard léopold théo théodore théophile timothée dorothée amédée aimée désiré
        désirée chloé zoé noé salomé josé joséphine agnès inès anaïs loïc joël gaël gaëlle maël
        maëlle raphaël michaël mickaël éloïse héloïse eugène eugénie étienne émile émilie émeric
        édith édouard élodie élise élie élisabeth éléonore amélie aurélie aurélien mélanie
        mélodie clément clémence cédric hervé honoré jérémie régis régine rémi séverine thérèse
        geneviève benoît françois françoise félix éric barthélemy jésus
        """
    ).associateBy(::plain)
}
