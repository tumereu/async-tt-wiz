package org.asyncttwiz.automatum

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CostPart
import arcanum.api.FaceDefinition
import arcanum.api.HasAmount
import arcanum.api.HasCost
import arcanum.api.Keyword
import arcanum.api.KeywordKind
import arcanum.api.Layout
import arcanum.api.PrintedNumber
import arcanum.api.Supertype
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.asyncttwiz.protocol.CommandIds
import org.asyncttwiz.protocol.DeckJson
import org.asyncttwiz.protocol.Faults
import org.asyncttwiz.protocol.DefinitionFace
import org.asyncttwiz.protocol.PhysicalCardFaces
import org.asyncttwiz.protocol.SubmittedDefinition
import org.asyncttwiz.protocol.CardDefinition as AtwCard

/**
 * ATW card data for an engine definition: what ATW shows of a token the engine creates (D35): one ATW face per engine face where ATW shows faces separately (transform, modal
 * double-faced), else one face holding every part as a card's does ([PhysicalCardFaces.sharedFace]: a token copy of a Room or an adventurer card), with its printed
 * values and rules text ([rulesText]).
 */
internal object AtwTokens {
    /** A fixed namespace for these face ids. */
    private const val NAMESPACE = "2e9b7c41-6d0a-4f3e-8b52-91c7a4d0e6f8"

    /** I-D13: the card data an ability-only Stack entry shows (`StackAction.AddAbility`): one face named after its
     * source ([source], "Ability" when unknown, reported with [details]) with the ability's own text as its rules text. */
    fun ability(source: String?, ability: Ability?, details: Map<String, String> = emptyMap()): SubmittedDefinition {
        val name = source?.takeIf { it.isNotBlank() }
            ?: Faults.placeholder("AtwTokens", "ability entry without its source's name", "Ability",
                details + ("ability" to (ability?.let(::text) ?: ability?.toString()?.take(300)).orEmpty()))
        val text = ability?.let(::text).orEmpty()
        val face = DefinitionFace(CommandIds.uuidV5(NAMESPACE, "ability/$name/$text"), name, typeLine = "Ability", rulesText = text)
        val card = AtwCard(name, listOf(face), token = true)
        return SubmittedDefinition(DeckJson.digest(card), card)
    }

    fun submitted(definition: CardDefinition, token: Boolean = true, gained: List<Ability> = emptyList()): SubmittedDefinition {
        val separate = definition.layout == Layout.Transform || definition.layout == Layout.ModalDoubleFaced
        // What it has in no face ([arcanum.engine.state.ObjectStatus.GainedInCopying]) reads with every part: it counts whichever is in use
        val shown = definition.faces.map { if (gained.isEmpty()) it else it.copy(abilities = it.abilities + gained) }
        val ids = shown.mapIndexed { i, face -> CommandIds.uuidV5(NAMESPACE, "${face.name}/$i/${shown.size}") }
        val faces = shown.mapIndexed { i, face ->
            DefinitionFace(ids[i], face.name, otherFaceIds = ids - ids[i], typeLine = typeLine(face, token),
                manaCost = face.manaCost?.toString().orEmpty(), rulesText = rulesText(face), power = number(face.power), toughness = number(face.toughness),
                loyalty = number(face.loyalty), defense = number(face.defense),
                colorIndicator = face.colorIndicator?.let { colors -> Color.all.filter { it in colors }.joinToString("") { "${it.symbol}" } }
                    ?.takeIf { it.isNotEmpty() })
        }
        val layout = when (definition.layout) {
            Layout.Transform -> "transform"
            Layout.ModalDoubleFaced -> "modal_dfc"
            Layout.Split -> "split"
            Layout.Flip -> "flip"
            Layout.Adventure -> "adventure"
            else -> "normal"
        }
        val name = if (separate) shown.first().name else shown.joinToString(" // ") { it.name }
        val card = AtwCard(name, faces, layout = layout, token = token).let { if (separate || faces.size == 1) it else PhysicalCardFaces.sharedFace(it) }
        return SubmittedDefinition(DeckJson.digest(card), card)
    }

    private fun typeLine(face: FaceDefinition, token: Boolean): String {
        fun word(element: kotlinx.serialization.json.JsonElement) =
            (element.jsonObject["type"]?.jsonPrimitive?.content ?: element.toString().also {
                Faults.report("AtwTokens", "type word without a serial name", mapOf("element" to it))
            }).replaceFirstChar { it.uppercase() }
        val supertypes = face.supertypes.map { word(EngineCodec.json.encodeToJsonElement(Supertype.serializer(), it)) }
        val types = face.types.map { word(EngineCodec.json.encodeToJsonElement(CardType.serializer(), it)) }
        val front = ((if (token) listOf("Token") else emptyList()) + supertypes + types).joinToString(" ")
        return if (face.subtypes.isEmpty()) front else front + " — " + face.subtypes.joinToString(" ") { it.name }
    }

    /**
     * The face's rules text as oracle text writes it, so players see what a token does (and play it by hand), and ATW's
     * own parse of the card data (I-D2) reads its abilities back: the text each ability was parsed from; keywords by
     * name (runs of plain keywords on one line, "Flying, haste"), with their number or mana cost; a predefined token's
     * ability as CR 111.10 words it ([arcanum.api.PredefinedTokens] gives each its text). An ability with no text of its own (a keyword with another
     * kind of value, an ability an effect built) is left out, reported unless a keyword: the token's ledger still holds the engine's whole
     * definition.
     */
    fun rulesText(face: FaceDefinition): String {
        val lines = mutableListOf<String>()
        var keywords = mutableListOf<String>()
        fun flush() {
            if (keywords.isNotEmpty()) lines += keywords.first() + keywords.drop(1).joinToString("") { ", " + it.replaceFirstChar(Char::lowercase) }
            keywords = mutableListOf()
        }
        for (ability in face.abilities) {
            if (ability is Keyword && ability is KeywordKind) { keywords += ability.text; continue }
            flush()
            val text = text(ability)
            if (text != null) lines += text
            // A predefined token's ability carries CR 111.10's words and a parsed one its oracle text (owner fault 2PTQG5): one without is
            // reported, so the next report names the token and the ability players couldn't read
            else if (ability !is Keyword) Faults.report("AtwTokens", "token ability without text left out of its rules text",
                mapOf("face" to face.name, "ability" to ability.toString().take(300)))
        }
        flush()
        return lines.joinToString("\n")
    }

    /** The text [ability] was parsed from, or what it says of itself (a keyword's number or cost); null when none. */
    fun text(ability: Ability): String? = when (ability) {
        is Keyword -> when (ability) {
            // CR 702.139a: a copy of a companion (its own card is drawn from its card data) reads its line too
            is Keyword.CompanionAbility -> "${ability.kind.text} — ${ability.requirement}"
            is HasAmount -> "${ability.text} ${ability.amount}"
            is HasCost -> (ability.cost.parts.singleOrNull() as? CostPart.Mana)?.let { "${ability.text} ${it.cost}" }
            else -> null
        }
        is Ability.Spell -> ability.text
        is Ability.Activated -> ability.text
        is Ability.Triggered -> ability.text
        is Ability.Static -> ability.text
        is Ability.SpecialAction -> ability.text
        is Ability.Unparsed -> ability.text
        else -> null
    }

    private fun number(value: PrintedNumber?): String = when (value) {
        null -> ""
        is PrintedNumber.Fixed -> "${value.value}"
        is PrintedNumber.Star -> if (value.plus == 0) "*" else "${value.plus}+*"
        PrintedNumber.X -> "X"
    }
}
