package org.asyncttwiz.android

import arcanum.api.Ability
import arcanum.api.Layout
import arcanum.engine.state.CardId
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItem
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.TargetRef
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import org.asyncttwiz.protocol.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * STK-057, STK-058, STK-125, STK-018, STK-134 (owner playtest 2026-11-07, Fractured Sanity): the line saying what the other player's top
 * Stack entry is, its target marks on the table and the Stack list's targeted entries, on boards made by hand.
 */
class StackLineTest {
    private val f = TableStatesFixture
    private val names = mapOf(f.a to "Alice", f.b to "Bob")
    private val reasonText = "Each opponent mills fourteen cards.\nCycling {R}\nWhen you cycle this card, each opponent mills four cards."
    private val reason = invented("reason", "Shattered Reason", "Instant", reasonText)
    private val spark = invented("spark", "Storm Spark", "Instant", "Storm Spark deals 3 damage to any target.")
    private val burst = invented("burst", "Ember Burst", "Sorcery", "Ember Burst deals X damage to any target.")
    private val snare = invented("snare", "Frost Snare", "Instant", "Tap up to two target creatures.")
    private val insight = invented("insight", "Borrowed Insight", "Sorcery", "Target player draws two cards.")
    private val whisper = invented("whisper", "Night Murmur", "Sorcery", "You draw two cards and you lose 2 life.")
    private val charm = invented("charm", "Cinder Charm", "Instant", "Choose one —\n• Cinder Charm deals 1 damage to any target.\n• You gain 2 life.")

    private class Invented(val submitted: SubmittedDefinition, val engine: arcanum.api.CardDefinition)

    private fun invented(id: String, name: String, type: String, text: String): Invented {
        val definition = CardDefinition(name, listOf(DefinitionFace(f.id("face/$id"), name, typeLine = type, manaCost = "{1}", rulesText = text)))
        return Invented(SubmittedDefinition(DeckJson.digest(definition), definition),
            arcanum.api.CardDefinition(Layout.Normal, listOf(OracleParser.parse(OracleCard(name, "{1}", type, text)))))
    }

    /** Bob's card of [card] in his [zone] with [item] on the Stack as its entry (top), Alice holding priority unless [holder]. */
    private fun board(card: Invented, zone: PlayZone, item: (String) -> MtgStackItem, holder: String? = f.a,
        below: List<StackEffect> = emptyList(), copy: Boolean = false): TableBoard {
        val b = f.initial.board
        val container = b.containers.single { it.zone == zone && it.accountId == f.b }
        val placed = PlayCard(f.id("card/${card.submitted.definition.name}"), card.submitted.digest, f.b, container.id,
            card.submitted.definition.faces.single().faceId)
        val entry = StackEffect(placed.id, placed.id, controller = f.b, isCopy = copy, item = item(placed.id))
        return tableBoard(f.initial.copy(definitions = f.initial.definitions + card.submitted, board = b.copy(
            cards = b.cards + placed,
            containers = b.containers.map { when {
                it.id == container.id -> it.copy(cards = it.cards + placed.id)
                it.zone == PlayZone.STACK -> it.copy(cards = listOf(placed.id) + below.map { e -> e.id })
                else -> it
            } },
            stackEffects = listOf(entry) + below, priority = MtgPriority(holder))))
    }

    /** [card]'s spell with [targets] chosen for its first target slot ([slot] when it names another key). */
    private fun spell(card: Invented, targets: List<MtgRef> = emptyList(), x: Int? = null, slot: String? = null,
        modes: List<Int> = emptyList(), controller: String = f.b): (String) -> MtgStackItem = { id ->
        val ability = card.engine.faces.single().abilities.filterIsInstance<Ability.Spell>().single()
        val key = slot ?: ability.instructions.targets.firstOrNull()?.name ?: "target"
        val engine = StackItem(ObjectId.Card(CardId(id), 0), StackItemKind.Spell, PlayerId(controller), ObjectId.Card(CardId(id), 0), ability,
            targets = if (targets.isEmpty()) emptyMap() else mapOf(key to targets.map(::engineRef)),
            announced = listOfNotNull(x?.let { "X" to it }).toMap(), modes = modes, timestamp = 1)
        structured(engine, MtgRef.Card(id, 0), MtgStackKind.Spell)
    }

    private fun engineRef(ref: MtgRef): TargetRef = when (ref) {
        is MtgRef.Card -> TargetRef.Object(ObjectId.Card(CardId(ref.cardId), ref.zoneChanges))
        is MtgRef.Player -> TargetRef.Player(PlayerId(ref.accountId))
        is MtgRef.StackItem -> TargetRef.Object(ObjectId.StackItem(ref.id))
    }

    /** The structured item the table gets of the engine's [item] (as the projection writes it). */
    private fun structured(item: StackItem, id: MtgRef, kind: MtgStackKind) = MtgStackItem(id, kind,
        item.controller.value, targets = item.targets.mapValues { (_, refs) -> refs.map { r -> when (r) {
            is TargetRef.Player -> MtgRef.Player(r.id.value)
            is TargetRef.Object -> when (val o = r.id) {
                is ObjectId.Card -> MtgRef.Card(o.card.value, o.zoneChanges)
                else -> MtgRef.StackItem((o as ObjectId.StackItem).id)
            }
        } } }, modes = item.modes, values = item.announced,
        timestamp = item.timestamp, data = kotlinx.serialization.json.Json { encodeDefaults = false }.encodeToString(StackItem.serializer(), item))

    private val cycleTrigger: (String) -> MtgStackItem = { id ->
        val ability = reason.engine.faces.single().abilities.filterIsInstance<Ability.Triggered>().single()
        structured(StackItem(ObjectId.StackItem("T1"), StackItemKind.Triggered, PlayerId(f.b), ObjectId.Card(CardId(id), 1),
            ability, timestamp = 2), MtgRef.StackItem("T1"), MtgStackKind.Triggered)
    }

    private fun name(card: PlayCard) = f.initial.definitions.single { it.digest == card.definition }.definition.faces
        .single { it.faceId == card.faceId }.name

    // STK-212, D7 (owner 2026-11-19, problem report MDLPM7), CR 707.10: a copied ability reads "Copy of …" by its kind in the Stack line, the
    // Stack list and Inspect, and carries the copy marker; the original doesn't
    @Test fun aCopiedAbilityReadsAsACopy() {
        val play = board(reason, PlayZone.GRAVEYARD, cycleTrigger, copy = true)
        val entry = CombatStackRules.stack(play.board).cards.first()
        assertEquals("Copy of Shattered Reason's cycling trigger · each opponent mills 4 cards", StackLine.text(play, f.a, names))
        val ability = assertNotNull(StackAbilities.of(play, entry, f.a))
        assertTrue(ability.copy)
        assertEquals("Copy of Shattered Reason's cycling trigger", ability.name)
        assertEquals("Copy of a cycling trigger", ability.shownKind)
        assertEquals("Cycling trigger", ability.kind, "its chip and kind stay the ability's (STK-046)")
        assertEquals("Copy of Shattered Reason's cycling trigger", contentsEntries(play, PileContents("stack", "Stack", listOf(entry), ordered = true), f.a).single().name)
        assertFalse(assertNotNull(StackAbilities.of(board(reason, PlayZone.GRAVEYARD, cycleTrigger), entry, f.a)).copy)
    }

    // STK-212, STK-018, D7, CR 707.10: a copy of a spell reads "Copy of …" in the Stack list and as a copy in the Stack line
    @Test fun aSpellCopyReadsAsACopy() {
        val copyItem: (String) -> MtgStackItem = { id ->
            val ability = spark.engine.faces.single().abilities.filterIsInstance<Ability.Spell>().single()
            structured(StackItem(ObjectId.StackItem("copy:9"), StackItemKind.SpellCopy(ObjectId.Card(CardId(id), 1)), PlayerId(f.b),
                ObjectId.Card(CardId(id), 1), ability, timestamp = 3, copyOf = ObjectId.Card(CardId(id), 1)), MtgRef.StackItem("copy:9"), MtgStackKind.SpellCopy)
        }
        val play = board(spark, PlayZone.HAND, copyItem, copy = true)
        val entry = CombatStackRules.stack(play.board).cards.first()
        assertTrue(StackLine.text(play, f.a, names)!!.startsWith("Bob's copy of Storm Spark"))
        val listed = contentsEntries(play, PileContents("stack", "Stack", listOf(entry), ordered = true), f.a).single()
        assertEquals("Copy of Storm Spark", listed.name)
        assertTrue(listed.location.endsWith(" · Copy"))
        assertTrue(CombatStackRules.copyEntry(play.board, entry))
        // STK-212, HIS-231 (release fix 0.3.0): its controller's own line (a play shown) reads "Your copy of …", never "You's copy of …"
        val own = assertNotNull(StackLine.entryPieces(play, entry, f.b, names)).plain()
        assertTrue(own.startsWith("Your copy of Storm Spark"), own)
    }

    // STK-057, STK-129, STK-130: the other player's spell names its caster and what it does, in short
    @Test fun aSpellSaysWhoCastItAndWhatItDoes() {
        assertEquals("Bob cast Shattered Reason · each opponent mills 14 cards",
            StackLine.text(board(reason, PlayZone.HAND, spell(reason)), f.a, names))
    }

    // STK-057, STK-129, STK-046: a cycling trigger is named as its source's cycling trigger, with what it does
    @Test fun aCyclingTriggerIsNamedByItsKind() {
        val play = board(reason, PlayZone.GRAVEYARD, cycleTrigger)
        assertEquals("Shattered Reason's cycling trigger · each opponent mills 4 cards", StackLine.text(play, f.a, names))
        // STK-050: the kind shows on the token, in the Stack list and in Inspect
        assertEquals("Cycling trigger", StackAbilities.of(play, CombatStackRules.stack(play.board).cards.first(), f.a)?.kind)
    }

    // STK-057, STK-131, STK-130 (owner 2026-11-07: "Lightning Bolt deals 3 damage to Llanowar Elves"): each target is named where the effect
    // names it, a player after the phrase in brackets (owner 2026-12-01), X filled in; the name carries its controller, which colours it
    @Test fun targetsAndXShowInTheEffect() {
        val sentinel = f.source(f.a, "1/3")
        val play = board(spark, PlayZone.HAND, spell(spark, listOf(MtgRef.Card(sentinel.id, 0))))
        assertEquals("Bob cast Storm Spark · deals 3 damage to ${name(sentinel)}", StackLine.text(play, f.a, names))
        assertEquals(StackTextPiece(name(sentinel), f.a), StackLine.pieces(play, f.a, names)!!.last())
        assertEquals("Bob cast Ember Burst · deals 4 damage to any target (Alice)",
            StackLine.text(board(burst, PlayZone.HAND, spell(burst, listOf(MtgRef.Player(f.a)), x = 4)), f.a, names))
        // A player target is in their own colour
        assertEquals(listOf(StackTextPiece("any target ("), StackTextPiece("Bob", f.b), StackTextPiece(")")),
            StackLine.pieces(board(spark, PlayZone.HAND, spell(spark, listOf(MtgRef.Player(f.b)))), f.a, names)!!.takeLast(3))
    }

    // STK-057, STK-129 (owner, 2026-11-09): the band shows who cast what as its main line and what it does small under it; X and the
    // targets that follow the effect stay with the effect
    @Test fun theBandSplitsTheLineIntoItsMainPartAndWhatItDoes() {
        val sentinel = f.source(f.a, "1/3")
        val (main, detail) = StackLine.split(StackLine.pieces(board(spark, PlayZone.HAND, spell(spark, listOf(MtgRef.Card(sentinel.id, 0)))), f.a, names)!!)
        assertEquals("Bob cast Storm Spark", main.plain())
        assertEquals("deals 3 damage to ${name(sentinel)}", detail.plain())
        assertEquals(StackTextPiece(name(sentinel), f.a), detail.last())
        val (_, after) = StackLine.split(StackLine.pieces(board(spark, PlayZone.HAND, spell(spark, listOf(MtgRef.Card(sentinel.id, 0)), slot = "elsewhere")), f.a, names)!!)
        assertEquals("deals 3 damage to any target → ${name(sentinel)}", after.plain())
        // Without text of its own a permanent spell has only its main line
        assertEquals(emptyList(), StackLine.split(listOf(StackTextPiece("Bob cast Ember Cub"))).second)
    }

    // TRN-066, TRN-152 (owner, 2026-11-09): the wait for a player who is behind says where they are, "your" in the viewer's own turn
    @Test fun aPlayerBehindIsAtTheirTurnAndStep() {
        assertEquals("Bob is at turn 5 · their combat", behindText(org.asyncttwiz.protocol.game.GameDevice.OpponentAt(5,
            arcanum.api.TurnStep.DeclareBlockers, PlayerId(f.b)), f.a, "Bob"))
        assertEquals("Bob is at turn 4 · your precombat main", behindText(org.asyncttwiz.protocol.game.GameDevice.OpponentAt(4,
            arcanum.api.TurnStep.PrecombatMain, PlayerId(f.a)), f.a, "Bob"))
    }

    // STK-057, STK-131 (owner 2026-12-01): a player target's phrase keeps its words, the player's name in brackets after it, the
    // same whoever reads it
    @Test fun aPlayerTargetsPhraseKeepsItsWords() {
        assertEquals("Bob cast Borrowed Insight · Target player (Alice) draws 2 cards",
            StackLine.text(board(insight, PlayZone.HAND, spell(insight, listOf(MtgRef.Player(f.a)))), f.a, names))
        assertEquals("Bob cast Borrowed Insight · Target player (Bob) draws 2 cards",
            StackLine.text(board(insight, PlayZone.HAND, spell(insight, listOf(MtgRef.Player(f.b)))), f.a, names))
    }

    // STK-057, STK-131: two targets of one phrase are named together
    @Test fun twoTargetsOfOnePhrase() {
        val sentinel = f.source(f.a, "1/3")
        val other = f.source(f.b, "2/3")
        assertEquals("Bob cast Frost Snare · tap ${name(sentinel)} and ${name(other)}", StackLine.text(board(snare, PlayZone.HAND,
            spell(snare, listOf(MtgRef.Card(sentinel.id, 0), MtgRef.Card(other.id, 0)))), f.a, names))
    }

    // STK-057, STK-132: a target whose phrase isn't known (here kept under another key) follows the effect, as before
    @Test fun aTargetWithoutItsPhraseFollowsTheEffect() {
        val sentinel = f.source(f.a, "1/3")
        assertEquals("Bob cast Storm Spark · deals 3 damage to any target → ${name(sentinel)}",
            StackLine.text(board(spark, PlayZone.HAND, spell(spark, listOf(MtgRef.Card(sentinel.id, 0)), slot = "elsewhere")), f.a, names))
    }

    // STK-057, STK-132, HIS-062: a target the viewer can't see is "a card", never named
    @Test fun aHiddenTargetIsACard() {
        val hidden = f.initial.board.cards.first { it.containerId == f.id("b/HAND") }
        assertEquals("Bob cast Storm Spark · deals 3 damage to a card",
            StackLine.text(board(spark, PlayZone.HAND, spell(spark, listOf(MtgRef.Card(hidden.id, 0)))), f.a, names))
    }

    // STK-057: never for your own entries, nor while you don't hold priority
    @Test fun notForYourOwnEntriesOrWithoutPriority() {
        val play = board(spark, PlayZone.HAND, spell(spark, listOf(MtgRef.Player(f.a))))
        assertNull(StackLine.text(play, f.b, names), "Bob's own spell")
        assertNull(StackLine.text(board(spark, PlayZone.HAND, spell(spark), holder = f.b), f.a, names), "Bob holds priority")
    }

    // STK-058, STK-125: the top entry's targets are marked where they are on the table: a battlefield card, a life square; in the
    // controller's colour (the other player's here)
    @Test fun theTopEntrysTargetsAreMarked() {
        val sentinel = f.source(f.a, "1/3")
        val play = board(spark, PlayZone.HAND, spell(spark, listOf(MtgRef.Card(sentinel.id, 0), MtgRef.Player(f.a))))
        val scene = TablePresentation.scene(f.game, play, f.a, 412f, 892f, false)
        val marks = requireNotNull(StackTargets.of(play, scene, f.a, names))
        assertEquals(false, marks.own)
        assertEquals(listOf(sentinel.id, null), marks.items.map { id -> scene.items.single { it.id == id }.cardId })
        assertEquals("life/${f.a}", marks.items.last())
        assertEquals("Targets of the top Stack entry: ${name(sentinel)}, you", marks.label)
        // Without targets nothing is marked
        assertNull(StackTargets.of(board(reason, PlayZone.HAND, spell(reason)), scene, f.a, names))
    }

    // STK-058, STK-126, STK-018, STK-134: a target that is another Stack entry rings the Stack, and the Stack list says which entry targets it
    @Test fun aStackEntryTargetIsMarkedOnTheStack() {
        val sentinel = f.source(f.b, "2/3")
        val below = StackEffect(sentinel.id, sentinel.id, controller = f.a, item = MtgStackItem(MtgRef.Card(sentinel.id, 0),
            MtgStackKind.Spell, f.a, timestamp = 0))
        val play = board(spark, PlayZone.HAND, spell(spark, listOf(MtgRef.Card(sentinel.id, 0))), below = listOf(below))
        val scene = TablePresentation.scene(f.game, play, f.a, 412f, 892f, false)
        val marks = requireNotNull(StackTargets.of(play, scene, f.a, names))
        assertTrue(marks.stack)
        assertTrue(marks.items.isEmpty())
        val top = CombatStackRules.stack(play.board).cards.first()
        assertEquals(mapOf(sentinel.id to listOf(top)), stackTargetedBy(play, CombatStackRules.stack(play.board).cards))
    }

    // STK-018, STK-133: the Stack list's rows show what was chosen for each entry (StackAbilities.details), here a spell's X and target
    @Test fun theStackListShowsTheChoices() {
        val play = board(burst, PlayZone.HAND, spell(burst, listOf(MtgRef.Player(f.a)), x = 4))
        val entry = CombatStackRules.stack(play.board).cards.first()
        assertEquals(listOf("X = 4", "Target: You"), StackAbilities.details(play, entry, f.a, names))
        // STK-018, STK-133, STK-050, STK-124 (owner 2026-11-07): the entry's text names its targets and fills in X; its details then list only
        // the targets the text doesn't name
        val text = requireNotNull(StackAbilities.text(play, entry, f.a, names))
        assertEquals("Ember Burst deals 4 damage to any target (Alice).", text.pieces.plain())
        assertEquals(listOf("X = 4"), StackAbilities.details(play, entry, f.a, names, text))
    }

    // STK-057, STK-130, STK-133, STK-018, STK-220: the other player's modal spell says its chosen mode in the line, and the Stack list
    // shows it, its "you" with their name in brackets
    @Test fun theChosenModeShowsInTheLineAndTheStackList() {
        val play = board(charm, PlayZone.HAND, spell(charm, modes = listOf(1)))
        assertEquals("Bob cast Cinder Charm · you (Bob) gain 2 life", StackLine.text(play, f.a, names))
        val entry = CombatStackRules.stack(play.board).cards.first()
        assertEquals(listOf("Mode: You (Bob) gain 2 life."), StackAbilities.details(play, entry, f.a, names))
    }

    // STK-220, STK-131, STK-123, STK-133 (owner 2026-12-01): the other player's own "you" stays with their name in brackets after the
    // first of them, in their colour, in the line, the Stack list's and Inspect's text; their own table keeps the card's words
    @Test fun theControllersYouKeepsItsWordsWithTheirName() {
        val play = board(charm, PlayZone.HAND, spell(charm, modes = listOf(1)))
        val entry = CombatStackRules.stack(play.board).cards.first()
        val (_, detail) = StackLine.split(StackLine.pieces(play, f.a, names)!!)
        assertEquals(listOf(StackTextPiece("you ("), StackTextPiece("Bob", f.b), StackTextPiece(") gain 2 life")), detail)
        // The rewrite is in the app log, for problem reports
        assertTrue("\"you gain 2 life\" -> \"you (Bob) gain 2 life\"" in AppLog.text())
        assertTrue(StackAbilities.text(play, entry, f.a, names)!!.pieces.plain().endsWith("• You (Bob) gain 2 life."))
        assertEquals("You cast Cinder Charm · you gain 2 life", StackLine.entryPieces(play, entry, f.b, names)!!.plain())
        assertEquals(listOf("Mode: You gain 2 life."), StackAbilities.details(play, entry, f.b, names))
        assertTrue(StackAbilities.text(play, entry, f.b, names)!!.pieces.plain().endsWith("• You gain 2 life."))
        // A third player's spell names them, never assuming two seats
        val carol = names + ("carol" to "Carol")
        val hers = board(whisper, PlayZone.HAND, spell(whisper, controller = "carol"))
        assertEquals("Carol cast Night Murmur · you (Carol) draw 2 cards and you lose 2 life", StackLine.text(hers, f.a, carol))
        assertEquals("Carol cast Night Murmur · you (Carol) draw 2 cards and you lose 2 life",
            StackLine.text(board(whisper, PlayZone.HAND, spell(whisper, controller = "carol"), holder = f.b), f.b, carol))
    }

    // LOB-090: the other player's missing name reads "The other player" in the Stack line and after their "you" as "(the other player)",
    // both reported as stand-ins
    @Test fun aMissingCasterNameIsReported() {
        val faults = mutableListOf<org.asyncttwiz.protocol.Fault>()
        val sink = Faults.sink
        Faults.sink = { faults += it }
        try {
            val play = board(charm, PlayZone.HAND, spell(charm, modes = listOf(1)))
            assertEquals("The other player cast Cinder Charm · you (the other player) gain 2 life", StackLine.text(play, f.a, mapOf(f.a to "Alice")))
        } finally { Faults.sink = sink }
        assertEquals(setOf("StackLine: player without a name", "StackTargetText: player without a name"), faults.map { it.key }.toSet())
        assertTrue(faults.all { it.details["player"] == f.b })
    }

    // LOB-090: a play shown of a player without a name says "The other player cast …", reported
    @Test fun aMissingPlayerNameInAPlayShownIsReported() {
        val faults = mutableListOf<org.asyncttwiz.protocol.Fault>()
        val sink = Faults.sink
        Faults.sink = { faults += it }
        val play = board(charm, PlayZone.HAND, spell(charm, modes = listOf(1)))
        val card = play.board.cards.single { it.definition == charm.submitted.digest }
        val show = org.asyncttwiz.protocol.game.GameDevice.PlayShow("e1", PlayerId(f.b), ObjectId.StackItem("gone"),
            org.asyncttwiz.protocol.game.GameDevice.PlayKind.Cast, CardId(card.id))
        try {
            assertEquals("The other player cast Cinder Charm", PlayShows.of(play, show, f.a, mapOf(f.a to "Alice")).description)
        } finally { Faults.sink = sink }
        assertEquals(listOf("PlayShows: player without a name"), faults.map { it.key })
    }

    // edgeToward: an arrow leaves the Stack at its edge, towards its target
    @Test fun anArrowLeavesARectangleAtItsEdge() {
        val b = TableBounds(100f, 100f, 40f, 60f)
        assertEquals(TablePoint(100f, 130f), b.edgeToward(TablePoint(0f, 130f)))
        assertEquals(TablePoint(120f, 97f), b.edgeToward(TablePoint(120f, 0f), gap = 3f))
    }
}
