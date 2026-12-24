package org.asyncttwiz.storage

import org.asyncttwiz.protocol.DefinitionFace

/**
 * The best catalog token printing for a token Automatum makes (integration spec §4.6, tokens), drawn with its picture.
 *
 * 1. The related tokens of the card whose effect made it ([best]'s `related`) that have the token's name: the one
 *    sharing most of its characteristics (types and subtypes, colours, P/T, rules text), then of the source's set
 *    (`sourceSet`), then the newest.
 * 2. Otherwise a token of the token's name (`named`) with all those characteristics, of the source's set first, then
 *    the newest; else one whose rules text says the same in other words for itself ("When this token dies" for "When this
 *    creature dies", as printings of different years word it; an Aura's enchant keyword line aside; [Traits.looseText]).
 * 3. Otherwise none: the plain token frame.
 *
 * Only printings with a picture (a Scryfall id) are chosen: a front side, or a back side by its own face's name (problem
 * reports YGBZ39, X9232L, Z88YNY, G7ME9B: a Role printed only on the back of a token printing of two Roles), returned with
 * its side "b" so that side's picture is drawn.
 */
internal object TokenArtMatch {
    /** A token's characteristics, compared word by word: type words, subtypes, colours, P/T and rules-text parts. */
    data class Traits(val name: String, val types: Set<String>, val subtypes: Set<String>, val colors: Set<Char>,
        val power: String, val toughness: String, val text: List<String>) {
        /** [text] with the token's words for itself ("this token", "this creature", …) as "this", and without an Aura's enchant
         * keyword line ("Enchant creature"): a Role token Automatum makes doesn't read it in its rules text (SYS-086), while its
         * printing prints it (e2e WebTokenPictureTest: the Young Hero found by its name alone was kept out by it). */
        val looseText: List<String> get() = text.filterNot { it.startsWith("enchant ") }.map { it.replace(SELF, "this") }

        /** How many of the characteristics other than the name agree (0–4). */
        fun agreement(other: Traits) = listOf(types == other.types && subtypes == other.subtypes, colors == other.colors,
            power == other.power && toughness == other.toughness, text == other.text).count { it }

        /** [agreement] with the rules text compared as [looseText]. */
        fun looseAgreement(other: Traits) = agreement(other) + (if (text != other.text && looseText == other.looseText) 1 else 0)
    }

    private val SELF = Regex("\\bthis (token|creature|artifact|enchantment|land|permanent)\\b")

    /** The best of [related] (the maker's tokens) and [named] (the tokens of [face]'s name) for [face], null for the plain frame;
     * for none, [why] is told each printing looked at and what kept it out (for the log). */
    fun best(face: DefinitionFace, sourceSet: String?, related: List<CatalogPrinting>, named: List<CatalogPrinting>,
        why: ((String) -> Unit)? = null): CatalogPrinting? {
        val token = traits(face)
        fun usable(rows: List<CatalogPrinting>) = rows.filter { it.token && !it.scryfallId.isNullOrBlank() && (it.side in setOf("", "a") || backOf(it, token.name)) }
            .mapNotNull { row -> traits(row)?.takeIf { it.name == token.name }?.let { row to it } }
        val tie = compareBy<Pair<CatalogPrinting, Traits>> { if (sourceSet != null && it.first.set == sourceSet) 0 else 1 }
            .thenByDescending { it.first.releaseDate }.thenBy { it.first.id }
        usable(related).sortedWith(compareByDescending<Pair<CatalogPrinting, Traits>> { token.agreement(it.second) }
            .thenByDescending { token.looseAgreement(it.second) }.then(tie))
            .firstOrNull()?.let { return it.first }
        val usableNamed = usable(named)
        return (usableNamed.filter { token.agreement(it.second) == 4 }.ifEmpty { usableNamed.filter { token.looseAgreement(it.second) == 4 } })
            .sortedWith(tie).firstOrNull()?.first
            .also { if (it == null && why != null) why(rejected(token, related + named)) }
    }

    /** What kept each of [rows] (at most eight) from being [token]'s picture, for the log. */
    private fun rejected(token: Traits, rows: List<CatalogPrinting>): String = rows.distinctBy { it.id }.let { all ->
        all.take(8).joinToString("; ") { row ->
            val traits = traits(row)
            "${row.name} of ${row.set} ${row.number} side ${row.side.ifEmpty { "a" }}: " + when {
                !row.token -> "not a token"
                row.scryfallId.isNullOrBlank() -> "no picture"
                traits == null -> "no record"
                traits.name != token.name -> "its face is ${traits.name}"
                row.side !in setOf("", "a") && !backOf(row, token.name) -> "a later side without its face's name"
                else -> "differs in " + listOfNotNull("type".takeIf { traits.types != token.types || traits.subtypes != token.subtypes },
                    "colour".takeIf { traits.colors != token.colors },
                    "P/T".takeIf { traits.power != token.power || traits.toughness != token.toughness },
                    "rules text".takeIf { traits.looseText != token.looseText }).joinToString(", ")
            }
        }.ifEmpty { "no token of its name or of its maker's" } + if (all.size > 8) "; and ${all.size - 8} more" else ""
    }

    /** Whether [row] is a later side of a token printing whose own face is named [wanted] ([name]'s form): the side its picture
     * is drawn with for that face (SYS-072). A later side without a face name of its own is no face of that name. */
    private fun backOf(row: CatalogPrinting, wanted: String): Boolean =
        row.side.isNotEmpty() && row.side != "a" && jsonObjectOrNull(row.json)?.primitive("faceName")?.let { name(it) == wanted } == true

    /** The face name of the token printing [row] ([name]'s form): its `faceName` for a side of a double-faced token. */
    fun sideName(row: CatalogPrinting): String = name(jsonObjectOrNull(row.json)?.primitive("faceName")?.ifBlank { null } ?: row.name)

    /** A token's name as the catalog writes it: without the "Token" a token's name ends with (CR 111.4), lower case. */
    fun name(name: String): String = name.trim().lowercase().removeSuffix(" token").trim()

    fun traits(face: DefinitionFace): Traits {
        val colors = (face.colorIndicator ?: face.manaCost).uppercase().filter { it in "WUBRG" }.toSet()
        return traits(face.name, face.typeLine, colors, face.power, face.toughness, face.rulesText)
    }

    private fun traits(row: CatalogPrinting): Traits? {
        val json = jsonObjectOrNull(row.json) ?: return null
        fun field(key: String) = json.primitive(key).orEmpty()
        val colors = json.array("colors")
            ?.mapNotNull { element -> element.primitiveText()?.singleOrNull() }.orEmpty().toSet()
        return traits(field("faceName").ifBlank { row.name }, field("type"), colors, field("power"), field("toughness"), field("text"))
    }

    private fun traits(name: String, typeLine: String, colors: Set<Char>, power: String, toughness: String, text: String): Traits {
        fun words(part: String) = part.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }.toSet()
        val dash = typeLine.indexOf('—')
        val front = if (dash < 0) typeLine else typeLine.substring(0, dash)
        val sub = if (dash < 0) "" else typeLine.substring(dash + 1)
        // Reminder text is left out; keyword lists ("Flying, haste") and separate lines ("Flying\nHaste") read alike
        val parts = text.lowercase().replace(Regex("\\([^)]*\\)"), " ").split(Regex("[\\n,.;]"))
            .map { it.trim().replace(Regex("\\s+"), " ") }.filter { it.isNotEmpty() }.sorted()
        return Traits(name(name), words(front) - "token", words(sub), colors.map { it.uppercaseChar() }.toSet(),
            power.trim(), toughness.trim(), parts)
    }
}

/** SYS-072: whether token printing [this] is a later half of a flip-layout token printing (a Role on the bottom of a two-Role
 * token): its picture is the whole printing with that half upside down, so the half is drawn turned 180° to read upright. */
fun CatalogPrinting.upsideDownHalf(): Boolean =
    side.isNotEmpty() && side != "a" && jsonObjectOrNull(json)?.primitive("layout") == "flip"
