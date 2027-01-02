package org.asyncttwiz.automatum

import arcanum.api.Zone
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * I-D50 on a game's own engine state: a raised hand card's cost chips ([HandCasts]): the ways to cast it (the regular
 * cast first) and its extras, each with its mana and whether it is paid now, and the sources Autotap would tap.
 */
class EngineHandCastsTest {
    private val table = EngineTable()
    private val alice get() = table.alice

    private fun options(card: String, way: Int = 0, times: List<Int> = emptyList()): HandCastOptions? {
        val state = table.state()
        val plays = HandPlays.of(state, alice, null).of(card)
        return HandCasts.options(table.source(state), table.definitions, alice, card, plays, way, times,
            CastFlow.Seeds(table::seed))
    }

    // ZON-080, ZON-082, ZON-113: the regular cast with its mana, chosen; the kicker an extra, unaffordable with two Mountains ({4}{R}); the
    // sources Autotap would tap follow the chosen way
    @Test fun regularCastAndAnUnaffordableKicker() {
        val mountains = table.put(alice, Zone.Battlefield, "Mountain", "Mountain")
        val (surge) = table.put(alice, Zone.Hand, "Flash Surge")
        val chips = assertNotNull(options(surge))
        assertEquals(listOf("Cast"), chips.ways.map { it.name })
        assertEquals("{R}", chips.chosen.cost)
        assertTrue(chips.chosen.affordable)
        val kicker = chips.extras.single()
        assertEquals("Kicker", kicker.name)
        assertEquals("{4}", kicker.cost)
        assertFalse(kicker.affordable)
        assertEquals(1, chips.sources.size)
        assertTrue(chips.sources.single() in mountains)
    }

    // ZON-082, ZON-113: with the kicker chosen the sources follow the extras (five Mountains for {4}{R}); the way keeps its own cost
    @Test fun sourcesFollowTheChosenExtras() {
        val mountains = table.put(alice, Zone.Battlefield, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        val (surge) = table.put(alice, Zone.Hand, "Flash Surge")
        val kicked = assertNotNull(options(surge, times = listOf(1)))
        assertEquals(listOf(1), kicked.times)
        assertEquals(mountains.toSet(), kicked.sources)
        assertEquals("{R}", kicked.chosen.cost)
    }

    // ZON-082, STK-051: a cast begun with the chosen kicker never asks it: the cast asks only for its target, then pays
    @Test fun aCastWithTheChosenKickerAsksOnlyTheTarget() {
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        val (surge) = table.put(alice, Zone.Hand, "Flash Surge")
        val state = table.state()
        val begin = HandPlays.of(state, alice, null).of(surge).first()
        val flow = CastFlow.start(table.source(state), alice, begin, CastFlow.Seeds(table::seed), extras = listOf(1))
        assertIs<Decision.Targets>(flow.pending)
        assertTrue(flow.steps.isEmpty())
    }

    // ZON-080, ZON-108, ZON-112: an alternative cost is a way of its own (Evoke) with its own mana; the regular cast is greyed when unpaid
    @Test fun evokeIsAWay() {
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain")
        val (vivacity) = table.put(alice, Zone.Hand, "Vivacity")
        val chips = assertNotNull(options(vivacity))
        assertEquals(listOf("Cast", "Evoke"), chips.ways.map { it.name })
        assertFalse(chips.ways[0].affordable)
        assertTrue(chips.ways[1].affordable)
        assertEquals("{R/G}{R/G}", chips.ways[1].cost)
        assertIs<Input.Cast>(assertNotNull(options(vivacity, way = 1)).chosen.input)
    }

    // ZON-080, ZON-112: a land's only way is Play, without a cost; a card the player can't pay for now keeps its chips, greyed
    @Test fun aLandPlaysAndAnUnpaidCastIsGreyed() {
        val (mountain) = table.put(alice, Zone.Hand, "Mountain")
        val (surge) = table.put(alice, Zone.Hand, "Flash Surge")
        assertEquals(listOf("Play"), assertNotNull(options(mountain)).ways.map { it.name })
        val chips = assertNotNull(options(surge))
        assertEquals(listOf("Cast"), chips.ways.map { it.name })
        assertFalse(chips.affordable)
        assertTrue(chips.sources.isEmpty())
    }

    // STK-023, STK-138 (owner playtest 2026-11-05 evening): X can't be set past what the player can pay: with four Mountains
    // Doomfire ({X}{R}) goes up to X = 3; with none even X = 0 can't be paid (one less than its least)
    @Test fun theMostXIsWhatTheManaPays() {
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain", "Mountain", "Mountain")
        val (doomfire) = table.put(alice, Zone.Hand, "Doomfire")
        val state = table.state()
        val flow = CastFlow.start(table.source(state), alice, HandPlays.of(state, alice, null).of(doomfire).first(), CastFlow.Seeds(table::seed))
        val open = assertIs<Decision.Announce>(flow.pending)
        assertEquals(0, open.min)
        assertEquals(3, HandCasts.mostAnnounced(flow))
    }

    /** "Creature spells you cast with mana value [least] or greater cost {2} less to cast", as an invented card named [name]. */
    private fun drover(name: String, least: Int): String =
        drover(name, arcanum.api.ObjectFilter.ManaValue(arcanum.api.Comparison.AtLeast, arcanum.api.Value.Fixed(least)))

    /** "Creature spells you cast cost {2} less to cast" for spells matching [filter], as an invented card named [name]. */
    private fun drover(name: String, filter: arcanum.api.ObjectFilter): String {
        val cards = arcanum.engine.cards.Cards
        val face = cards.definition(cards.invent("$name Base", "{0}", "Enchantment", "Creature spells you cast cost {2} less to cast.")).faces.single()
        val static = face.abilities.single() as arcanum.api.Ability.Static
        val m = static.mechanics.single() as arcanum.api.Mechanic.CostChange
        return cards.define(name, arcanum.api.CardDefinition(arcanum.api.Layout.Normal, listOf(face.copy(name = name,
            abilities = listOf(static.copy(mechanics = listOf(m.copy(what = arcanum.api.ObjectFilter.And(listOf(m.what, filter))))))))))
    }

    private fun giantFlow(): CastFlow {
        val giant = arcanum.engine.cards.Cards.invent("Hand X Giant", "{X}{4}", "Creature — Giant", "", "4/4")
        val (card) = table.put(alice, Zone.Hand, giant)
        val state = table.state()
        return CastFlow.start(table.source(state), alice, HandPlays.of(state, alice, null).of(card).first(), CastFlow.Seeds(table::seed))
    }

    // STK-052, STK-141, STK-023, CR 601.2f (castability review): two reducers start to apply at mana value 6: with three Forests X = 0
    // ({4}) and X = 1 ({5}) can't be paid, X = 2 and 3 can; the values the stepper offers that can't be paid are known, so Cast
    // greys on them; X = 4 can't be paid even at the most both reductions take, which ends the look exactly: 3 is the most
    @Test fun gapsInWhatAnXCanBePaidAreKnownAndTheMostStaysExact() {
        val reducer = drover("Hand Drover", 6)
        table.put(alice, Zone.Battlefield, reducer, reducer, "Forest", "Forest", "Forest")
        val flow = giantFlow()
        assertIs<Decision.Announce>(flow.pending)
        val shown = assertNotNull(HandCasts.announceable(flow, cap = 30))
        assertEquals(3, shown.most)
        assertEquals(setOf(0, 1), shown.unpayable)
    }

    // STK-023, STK-052, STK-141, CR 106.6, 202.3e: a land whose mana is only for spells with mana value 4 or greater and two Forests: Doomfire ({X}{R}) can be
    // cast, with X = 3 and no other: the smaller values the stepper passes are known not to be payable, and 3 is the most
    @Test fun manaForBigSpellsOnlyLeavesGapsBelowTheXThatMakesItOne() {
        val cinder = arcanum.engine.cards.Cards.invent("Hand Cinder Land", null, "Land", "{T}: Add two mana of any one color. Spend this mana only to cast spells with mana value 4 or greater.")
        table.put(alice, Zone.Battlefield, cinder, "Forest", "Forest")
        val (doomfire) = table.put(alice, Zone.Hand, "Doomfire")
        val state = table.state()
        val flow = CastFlow.start(table.source(state), alice, HandPlays.of(state, alice, null).of(doomfire).first(), CastFlow.Seeds(table::seed))
        assertIs<Decision.Announce>(flow.pending)
        val shown = assertNotNull(HandCasts.announceable(flow, cap = 30))
        assertEquals(3, shown.most)
        assertEquals(setOf(0, 1, 2), shown.unpayable)
    }

    // STK-138, CR 601.2b, c: "target nonland permanent with mana value X" with only an artifact of 2 to target: the smaller values, which leave nothing to
    // target, are no dead end but passed on the way to 2, the most; with "X or less" everything from 2 on works
    @Test fun anXThatSaysWhatCanBeTargetedIsLookedThrough() =
        assertEquals(HandCasts.Announceable(2, untargeted = setOf(0, 1)), recalled("Hand Recall", "mana value X"))

    @Test fun anXThatBoundsWhatCanBeTargetedIsLookedThrough() =
        assertEquals(HandCasts.Announceable(3, untargeted = setOf(0, 1)), recalled("Hand Wide Recall", "mana value X or less"))

    // STK-023, STK-138: with thirty Islands more than twenty values in a row leave nothing to target, which is known of each: 2 is still the most
    @Test fun anXWithNothingToTargetIsKnownHoweverMuchManaThereIs() {
        val shown = recalled("Hand Recall", "mana value X", islands = 30)
        assertEquals(2, shown.most)
        assertEquals(setOf(0, 1), shown.untargeted)
    }

    /** What the X stepper offers for "{X}{U}: Return target nonland permanent with [which]" with [islands] Islands and an artifact of mana value 2. */
    private fun recalled(name: String, which: String, islands: Int = 4): HandCasts.Announceable {
        val cards = arcanum.engine.cards.Cards
        table.put(alice, Zone.Battlefield, cards.invent("Hand Plain Relic", "{2}", "Artifact", ""), *Array(islands) { "Island" })
        return stepper(cards.invent(name, "{X}{U}", "Instant", "Return target nonland permanent with $which to its owner's hand."))
    }

    /** What the X stepper offers for casting the card named [name] from Alice's hand. */
    private fun stepper(name: String): HandCasts.Announceable {
        val (card) = table.put(alice, Zone.Hand, name)
        val state = table.state()
        return stepper(state, HandPlays.of(state, alice, null).of(card).first())
    }

    private fun stepper(state: arcanum.engine.state.GameState, begin: Input): HandCasts.Announceable {
        val flow = CastFlow.start(table.source(state), alice, begin, CastFlow.Seeds(table::seed))
        assertIs<Decision.Announce>(flow.pending)
        return assertNotNull(HandCasts.announceable(flow, cap = 30))
    }

    // STK-023, STK-138, CR 601.2d, 601.2h: X cards to discard and X damage divided as one likes: with three other cards in hand 3 is the most: a bigger X only asks more, so the look ends there
    @Test fun anXOfCardsToDiscardEndsAtTheCardsThereAre() {
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain")
        table.put(alice, Zone.Hand, "Mountain", "Mountain", "Mountain")
        val volley = arcanum.engine.cards.Cards.invent("Hand Rash Volley", "{1}{R}", "Sorcery", "As an additional cost to cast this spell, discard X cards.\n" +
            "Hand Rash Volley deals X damage divided as you choose among any number of targets.")
        assertEquals(HandCasts.Announceable(3), stepper(volley))
    }

    // STK-023, STK-138, CR 107.3a, 601.2h, 702.34a: the same of an X in a flashback cost, looked at value by value because of a rule about some spells: with three cards in hand 3 is the most
    @Test fun anXOfAFlashbackCostEndsAtTheCardsThereAre() {
        val cards = arcanum.engine.cards.Cards
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain", cards.invent("Hand Austere Shrine", "{1}", "Enchantment", "You can't cast permanent spells."))
        table.put(alice, Zone.Hand, "Mountain", "Mountain", "Mountain")
        val (embers) = table.put(alice, Zone.Graveyard, cards.invent("Hand Spread Embers", "{X}{X}{R}", "Sorcery",
            "Hand Spread Embers deals X damage divided as you choose among any number of targets.\nFlashback—{R}{R}, Discard X cards."))
        val state = table.state()
        val begin = arcanum.engine.Engine.options(state, arcanum.engine.state.PlayerId(alice)).filterIsInstance<Input.Cast>().single { it.card == table.obj(embers) }
        assertEquals(HandCasts.Announceable(3), stepper(state, begin))
    }

    // STK-052, STK-138, CR 601.2b, 601.2h: "sacrifice an artifact or creature with mana value X" with ones of 2 and 5: X can be those, with nothing to pay with at the values below and between
    @Test fun anXThatSaysWhatIsSacrificedIsLookedThrough() {
        val cards = arcanum.engine.cards.Cards
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain", cards.invent("Hand Plain Relic", "{2}", "Artifact", ""), cards.invent("Hand Large Golem", "{5}", "Artifact Creature — Golem", "", "5/5"))
        val volley = cards.invent("Hand Costly Volley", "{1}{R}", "Sorcery", "As an additional cost to cast this spell, sacrifice an artifact or creature with mana value X.\n" +
            "Hand Costly Volley deals X damage divided as you choose among any number of target creatures.")
        assertEquals(HandCasts.Announceable(5, unpayable = setOf(0, 1, 3, 4)), stepper(volley))
    }

    // STK-023, CR 601.2b, 601.2h: the other additional costs with X. Two creatures to sacrifice: 2 is the most, whichever creatures are targeted
    @Test fun anXOfCreaturesToSacrificeEndsAtTheCreaturesThereAre() {
        table.put(alice, Zone.Battlefield, "Swamp", bear(), bear())
        table.put(table.bob, Zone.Battlefield, bear(), bear(), bear())
        assertEquals(HandCasts.Announceable(2), stepper(arcanum.engine.cards.Cards.invent("Hand Grim Culling", "{B}", "Sorcery",
            "As an additional cost to cast this spell, sacrifice X creatures.\nDestroy X target creatures.")))
    }

    // STK-023, CR 119.4, 601.2h: X life can be paid up to all of it
    @Test fun anXOfLifeToPayEndsAtTheLifeThereIs() {
        table.put(alice, Zone.Battlefield, "Swamp")
        assertEquals(HandCasts.Announceable(20), stepper(arcanum.engine.cards.Cards.invent("Hand Bitter Flood", "{B}", "Sorcery",
            "As an additional cost to cast this spell, pay X life.\nAll creatures get -X/-X until end of turn.")))
    }

    // STK-023, CR 601.2h, 701.67a: waterbend {X}: two Islands beyond the mana cost and a creature to tap make 3
    @Test fun anXToWaterbendEndsAtTheManaAndPermanentsThereAre() {
        table.put(alice, Zone.Battlefield, "Island", "Island", "Island", bear())
        assertEquals(HandCasts.Announceable(3), stepper(arcanum.engine.cards.Cards.invent("Hand Rolling Wave", "{U}", "Sorcery",
            "As an additional cost to cast this spell, waterbend {X}.\nTap up to X target creatures.")))
    }

    private fun bear() = arcanum.engine.cards.Cards.invent("Hand Dun Bear", "{1}{G}", "Creature — Bear", "", "2/2")

    // STK-023, STK-138, CR 606.6: "[−X]: Return target creature card with mana value X": of cards of 2 and 5, X can only be 2 with three loyalty counters, which end the look
    @Test fun anXOfLoyaltyEndsAtTheCountersThereAre() {
        val cards = arcanum.engine.cards.Cards
        val (caller) = table.put(alice, Zone.Battlefield, cards.invent("Hand Grave Caller", "{2}{W}{B}", "Legendary Planeswalker — Sorin",
            "[−X]: Return target creature card with mana value X from your graveyard to the battlefield. That creature is a Vampire in addition to its other types.", loyalty = "4"))
        table.update(caller) { it.copy(counters = listOf(arcanum.engine.state.CounterEntry(arcanum.api.CounterKind.Loyalty, 3, 1))) }
        table.put(alice, Zone.Graveyard, cards.invent("Hand Old Boar", "{1}{G}", "Creature — Boar", "", "2/2"), cards.invent("Hand Great Wurm", "{4}{G}", "Creature — Wurm", "", "5/5"))
        val state = table.state()
        val begin = arcanum.engine.Engine.options(state, arcanum.engine.state.PlayerId(alice)).filterIsInstance<Input.Activate>().single { it.source == table.obj(caller) }
        assertEquals(HandCasts.Announceable(2, untargeted = setOf(0, 1)), stepper(state, begin))
    }

    // STK-023, STK-138, CR 202.3e, 601.2e, 601.3a: "Your opponents can't cast spells with mana value 3 or less": {X}{R} can be cast with X = 3 or more: the values before are known to be
    // forbidden and passed
    @Test fun anXThatARuleForbidsIsLookedThrough() {
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        table.put(table.bob, Zone.Battlefield, arcanum.engine.cards.Cards.invent("Hand Quiet Warden", "{1}{W}", "Creature — Human", "Your opponents can't cast spells with mana value 3 or less.", "2/2"))
        assertEquals(HandCasts.Announceable(4, prohibited = setOf(0, 1, 2)), stepper("Doomfire"))
    }

    // STK-052, STK-141 (castability review): twelve reducers for kicked spells, which never apply to the unkicked Giant, could take
    // {24} as far as anything proves: with three Forests twenty values in a row can't be paid without proof that larger ones
    // can't: that bound is no "no", so the stepper stays open up to the top, the values tried greying Cast
    @Test fun aRunOfUnpayableValuesWithoutProofLeavesTheStepperOpen() {
        val reducer = drover("Hand Kicked Drover", arcanum.api.ObjectFilter.WasPaid(arcanum.api.Keyword.Kicker.Kind, 1))
        table.put(alice, Zone.Battlefield, *Array(12) { reducer }, "Forest", "Forest", "Forest")
        val flow = giantFlow()
        assertIs<Decision.Announce>(flow.pending)
        val shown = assertNotNull(HandCasts.announceable(flow, cap = 30))
        assertEquals(30, shown.most, "the look ran out of tries before the top")
        assertEquals((0..19).toSet(), shown.unpayable)
    }

    // STK-024, STK-159: five any-colour sources tapped by hand for five colours: past the first combinations of colours the engine's search decides
    @Test fun aSetOfSourcesPaysPastTheFirstCombinations() {
        val sources = (1..5).map { arcanum.engine.state.ObjectId.Card(arcanum.engine.state.CardId("alice.$it"), 0) }
        val options = sources.flatMap { s -> arcanum.api.Color.all.map { c -> arcanum.engine.decision.ManaUse.Ability(s, arcanum.engine.view.AbilityOrigin.Printed(0, 0), c) } }
        val d = Decision.ManaPayment(arcanum.engine.decision.DecisionId("pay"), arcanum.engine.state.PlayerId("alice"), sources.first(), arcanum.api.ManaCost.parse("{W}{U}{B}{R}{G}")!!, options, emptyList())
        val pays = { uses: List<arcanum.engine.decision.ManaUse> -> uses.size == 5 && uses.map { (it as arcanum.engine.decision.ManaUse.Ability).color }.toSet().size == 5 }
        val answer = sources.zip(arcanum.api.Color.all).map { (s, c) -> arcanum.engine.decision.ManaUse.Ability(s, arcanum.engine.view.AbilityOrigin.Printed(0, 0), c) }
        var current: List<arcanum.engine.decision.ManaUse> = emptyList()
        ManaPicks.groups(d).forEach { group -> current = ManaPicks.toggle(d, current, group, pays) { pinned, _ -> if (pinned.size == 5) answer else emptyList() } }
        assertTrue(pays(current), "the five can pay it: $current")
    }

    // STK-023, STK-138: X counted twice ({X}{X}{G}): five Mountains and a Forest pay up to X = 2
    @Test fun aDoubleXCountsTwice() {
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Forest")
        val (outbreak) = table.put(alice, Zone.Hand, "Vermin Outbreak")
        val state = table.state()
        val flow = CastFlow.start(table.source(state), alice, HandPlays.of(state, alice, null).of(outbreak).first(), CastFlow.Seeds(table::seed))
        assertIs<Decision.Announce>(flow.pending)
        assertEquals(2, HandCasts.mostAnnounced(flow))
    }

    // ZON-080, ZON-112 (owner playtest 2026-11-05 evening, fix): a bestow creature whose bestow needs collect evidence it can't
    // collect showed no Bestow chip at all: every way the card has is a chip, the engine only greys it
    @Test fun aBestowNeedingEvidenceStillShowsGreyed() {
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain", "Mountain")
        val (firebird) = table.put(alice, Zone.Hand, "Inspector's Firebird")
        val chips = assertNotNull(options(firebird))
        assertEquals(listOf("Cast", "Bestow"), chips.ways.map { it.name })
        assertTrue(chips.ways[0].affordable)
        assertFalse(chips.ways[1].affordable)
        assertEquals("{R}", chips.ways[1].cost)
    }

    // ZON-080, ZON-108, ZON-112 (owner playtest 2026-11-05 evening): the card's special actions from the hand are ways of their own, after its
    // casts: Plot with its cost; with two Mountains the plain cast ({3}{R}) is greyed and Plot ({1}{R}) can be paid
    @Test fun plotIsAWayFromTheHand() {
        val schemer = arcanum.engine.cards.Cards.invent("Ember Schemer", "{3}{R}", "Sorcery", "Ember Schemer deals 2 damage to any target.\nPlot {1}{R}")
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain")
        val (card) = table.put(alice, Zone.Hand, schemer)
        val chips = assertNotNull(options(card))
        assertEquals(listOf("Cast", "Plot"), chips.ways.map { it.name })
        assertFalse(chips.ways[0].affordable)
        assertTrue(chips.ways[1].affordable)
        assertEquals("{1}{R}", chips.ways[1].cost)
        assertIs<Input.Activate>(chips.ways[1].input)
    }

    // ZON-080, ZON-108, ZON-112: foretell (CR 702.143b) is a way from the hand during its owner's turn ({2}), greyed in the other player's
    @Test fun foretellIsAWayInYourTurn() {
        val omen = arcanum.engine.cards.Cards.invent("Ember Omen", "{3}{R}", "Instant", "Ember Omen deals 3 damage to any target.\nForetell {1}{R}")
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain")
        val (card) = table.put(alice, Zone.Hand, omen)
        val chips = assertNotNull(options(card))
        assertEquals(listOf("Cast", "Foretell"), chips.ways.map { it.name })
        assertTrue(chips.ways[1].affordable)
        assertEquals("{2}", chips.ways[1].cost)
        table.active = table.bob; table.priority = table.bob
        val theirs = assertNotNull(options(card))
        assertEquals(listOf("Cast", "Foretell"), theirs.ways.map { it.name })
        assertFalse(theirs.ways[1].affordable)
    }

    // ZON-080, ZON-112: dash (an alternative cost) is a way, greyed when its mana can't be paid
    @Test fun dashShowsGreyedWhenUnpaid() {
        val raider = arcanum.engine.cards.Cards.invent("Ember Raider", "{R}", "Creature — Human Warrior", "Dash {3}{R}", "2/1")
        table.put(alice, Zone.Battlefield, "Mountain")
        val (card) = table.put(alice, Zone.Hand, raider)
        val chips = assertNotNull(options(card))
        assertEquals(listOf("Cast", "Dash"), chips.ways.map { it.name })
        assertTrue(chips.ways[0].affordable)
        assertFalse(chips.ways[1].affordable)
        assertEquals("{3}{R}", chips.ways[1].cost)
    }

    // ZON-080, ZON-108, ZON-112 (batch B 2026-11-06): an ability used from the hand is a chip after the casts: Cycling with its cost, paid
    // with one Mountain while the cast ({3}{R}) is greyed; with no Mountain it is greyed too
    @Test fun cyclingIsAChipFromTheHand() {
        val musing = arcanum.engine.cards.Cards.invent("Ember Musing", "{3}{R}", "Sorcery", "Draw two cards.\nCycling {1}")
        val (card) = table.put(alice, Zone.Hand, musing)
        val none = assertNotNull(options(card))
        assertEquals(listOf("Cast", "Cycling"), none.ways.map { it.name })
        assertFalse(none.ways[1].affordable)
        assertEquals("{1}", none.ways[1].cost)
        table.put(alice, Zone.Battlefield, "Mountain")
        val chips = assertNotNull(options(card))
        assertFalse(chips.ways[0].affordable)
        assertTrue(chips.ways[1].affordable)
        assertIs<Input.Activate>(chips.ways[1].input)
    }

    // ZON-080, ZON-108: channel (an ability word over "{1}, Discard this card: …") is a chip named Channel
    @Test fun channelIsAChipFromTheHand() {
        val sprout = arcanum.engine.cards.Cards.invent("Ember Sprout", "{2}{R}", "Creature — Elemental",
            "Channel — {1}, Discard this card: Draw a card.", "2/2")
        table.put(alice, Zone.Battlefield, "Mountain")
        val (card) = table.put(alice, Zone.Hand, sprout)
        val chips = assertNotNull(options(card))
        assertEquals(listOf("Cast", "Channel"), chips.ways.map { it.name })
        assertTrue(chips.ways[1].affordable)
    }

    // ZON-080, ZON-108, ZON-112: a land with cycling: Play, then Cycling; in the other player's turn Play is greyed and Cycling (any time)
    // can still be paid
    @Test fun aCyclingLandPlaysOrCycles() {
        val flats = arcanum.engine.cards.Cards.invent("Ash Flats", null, "Land", "{T}: Add {R}.\nCycling {2}")
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain")
        val (card) = table.put(alice, Zone.Hand, flats)
        val chips = assertNotNull(options(card))
        assertEquals(listOf("Play", "Cycling"), chips.ways.map { it.name })
        assertTrue(chips.ways.all { it.affordable })
        table.active = table.bob; table.priority = table.alice
        val later = assertNotNull(options(card))
        assertEquals(listOf("Play", "Cycling"), later.ways.map { it.name })
        assertFalse(later.ways[0].affordable)
        assertTrue(later.ways[1].affordable)
    }

    // ZON-080, ZON-108, ZON-112, CR 118.9b (owner, 2026-12-31): where cycling may be paid with {0}, each cost is a chip, its own first, whichever can be
    // done; one that costs no mana says its words beside "Cycling {0}"
    @Test fun aFreeCyclingCostIsAChipOfItsOwn() {
        val cards = arcanum.engine.cards.Cards
        table.put(alice, Zone.Battlefield, cards.invent("Ways Vantage", "{5}{U}", "Enchantment", "You may pay {0} rather than pay cycling costs."))
        val (musing) = table.put(alice, Zone.Hand, cards.invent("Ember Musing", "{3}{R}", "Sorcery", "Draw two cards.\nCycling {1}"))
        val (leech) = table.put(alice, Zone.Hand, cards.invent("Ways Leech", "{3}{B}", "Creature — Leech", "Cycling—Pay 2 life.", "2/2"))
        fun shown(card: String) = assertNotNull(chips(card)).chips.map { Triple(it.name, it.cost, it.affordable) }
        assertEquals(listOf(Triple("Cast", "{3}{R}", false), Triple("Cycling", "{1}", false), Triple("Cycling", "{0}", true)), shown(musing))
        assertEquals(listOf(Triple("Cast", "{3}{B}", false), Triple("Cycling—Pay 2 life", null, true), Triple("Cycling", "{0}", true)), shown(leech))
        assertEquals(CardPlay.Refusal.Mana, assertNotNull(chips(musing)).chips[1].refused?.refusal)
        // Each says its cost in words too: a chip's details, a menu row
        assertEquals(listOf(null, "Cycling {1}", "Cycling {0}"), assertNotNull(chips(musing)).chips.map { it.text })
        assertEquals(listOf(null, "Cycling—Pay 2 life", "Cycling {0}"), assertNotNull(chips(leech)).chips.map { it.text })
        table.put(alice, Zone.Battlefield, "Mountain")
        assertEquals(listOf(Triple("Cast", "{3}{R}", false), Triple("Cycling", "{1}", true), Triple("Cycling", "{0}", true)), shown(musing))
        // The {0} chip cycles at once, nothing asked or tapped
        val state = table.state()
        val flow = CastFlow.start(table.source(state), alice, assertNotNull(chips(musing)).chips[2].input, CastFlow.Seeds(table::seed))
        assertNull(flow.pending)
        assertEquals(1, flow.state.stack.size)
    }

    // ZON-112, ZON-107, TBL-252, CR 116.2a (owner, 2026-12-31): a land in the graveyard she may play that can't enter keeps its greyed Play chip, saying
    // so; a double-faced card castable as a creature has it beside its live Cast
    @Test fun aLandThatCantEnterKeepsItsGreyedPlay() {
        val cards = arcanum.engine.cards.Cards
        table.put(alice, Zone.Battlefield, cards.invent("Ways Digger", "{2}{G}", "Creature — Badger", "You may play lands from your graveyard.", "2/3"))
        table.put(table.bob, Zone.Battlefield, cards.invent("Ways Turnkey", "{2}", "Artifact Creature — Golem", "Permanent cards in graveyards can't enter the battlefield.", "2/1"))
        val (forest) = table.put(alice, Zone.Graveyard, "Forest")
        fun shown(card: String) = assertNotNull(chips(card)).chips.map { Triple(it.name, it.affordable, it.refused?.refusal) }
        assertEquals(listOf(Triple("Play", false, CardPlay.Refusal.CantEnter)), shown(forest))
        assertEquals(CardPlay.Refusal.CantEnter, assertNotNull(chips(forest)).refused?.refusal)
        val (hand) = table.put(alice, Zone.Hand, "Forest")
        assertEquals(listOf(Triple("Play", true, null)), shown(hand), "the hand's land isn't barred")
    }

    // ZON-080, ZON-108 (batch B 2026-11-06): a split card's fused halves show as a chip even while they can't be cast (greyed)
    @Test fun fusedHalvesShowGreyed() {
        val fuse = "Fuse (You may cast one or both halves of this card from your hand.)"
        val split = arcanum.engine.cards.Cards.inventFaces("Split",
            arcanum.parser.OracleCard("Spark", "{R}", "Instant", "Spark deals 1 damage to any target.\n$fuse"),
            arcanum.parser.OracleCard("Ember", "{2}{R}", "Instant", "Ember deals 2 damage to any target.\n$fuse"))
        table.put(alice, Zone.Battlefield, "Mountain")
        val (card) = table.put(alice, Zone.Hand, split)
        val chips = assertNotNull(options(card))
        assertEquals(listOf("Cast", "Ember", "Spark // Ember (fused)"), chips.ways.map { it.name })
        assertTrue(chips.ways[0].affordable)
        assertFalse(chips.ways[1].affordable)
        assertFalse(chips.ways[2].affordable)
    }

    private fun chips(card: String): HandCastChips? {
        val state = table.state()
        return HandCasts.chips(table.source(state), table.definitions, alice, card, HandPlays.of(state, alice, null).of(card),
            CastFlow.Seeds(table::seed))
    }

    // ZON-080, ZON-102, ZON-101 (owner 2026-11-07): a card with one complete way and nothing to ask has one chip and no choice (its raised
    // card's tap casts it), with the Mountain Autotap would tap
    @Test fun oneWayIsOneChipAndNoChoice() {
        val pup = arcanum.engine.cards.Cards.invent("Ember Pup", "{R}", "Creature — Elemental Dog", "", "2/1")
        val mountains = table.put(alice, Zone.Battlefield, "Mountain")
        val (card) = table.put(alice, Zone.Hand, pup)
        val chips = assertNotNull(chips(card))
        assertEquals(listOf("Cast" to "{R}"), chips.chips.map { it.name to it.cost })
        assertFalse(chips.choice)
        assertFalse(chips.more)
        assertTrue(chips.chips.single().affordable)
        assertEquals(mountains.toSet(), chips.chips.single().sources)
        assertEquals(mountains.toSet(), chips.sources)
    }

    // TBL-212, TBL-252, ZON-112, CR 305.1, 307.1, 601.2g, 602.2b (review and owner, 2026-12-24): a greyed chip carries why it can't be used, as the
    // card menu says it: a land's play and a sorcery in the other player's turn their timing, an ability or a spell its missing mana; the
    // card has a reason of its own once nothing of it can be done
    @Test fun aGreyedChipCarriesWhyItCantBeUsed() {
        val cards = arcanum.engine.cards.Cards
        table.put(alice, Zone.Battlefield, "Mountain")
        val (musing) = table.put(alice, Zone.Hand, cards.invent("Ember Musing", "{3}{R}", "Sorcery", "Draw two cards.\nCycling {1}"))
        val (flats) = table.put(alice, Zone.Hand, cards.invent("Ash Flats", null, "Land", "{T}: Add {R}.\nCycling {2}"))
        fun why(card: String) = assertNotNull(chips(card)).chips.map { it.refused?.refusal }
        assertEquals(listOf(CardPlay.Refusal.Mana, null), why(musing))
        assertEquals(listOf(null, CardPlay.Refusal.Mana), why(flats))
        table.active = table.bob
        assertEquals(listOf(CardPlay.Refusal.Timing, null), why(musing))
        assertEquals(listOf<CardPlay.Refusal?>(CardPlay.Refusal.Timing, CardPlay.Refusal.Mana), why(flats))
        assertNull(assertNotNull(chips(musing)).refused, "it can be cycled")
        assertEquals(CardPlay.Refusal.Timing, assertNotNull(chips(flats)).refused?.refusal)
        table.priority = table.bob
        assertEquals(List<CardPlay.Refusal?>(2) { CardPlay.Refusal.Priority(table.bob) }, why(musing))
    }

    // TBL-212, TBL-252, CR 118.9 (owner, 2026-12-24): a card none of whose ways can be done says what they all lack, or, when they fail differently,
    // nothing in particular; a way with an extra that can't be paid says so of itself (CR 702.33a)
    @Test fun aCardSaysWhatAllItsWaysLack() {
        val cards = arcanum.engine.cards.Cards
        val (dasher) = table.put(alice, Zone.Hand, cards.invent("Ember Dasher", "{3}{R}", "Creature — Goblin", "Dash {1}{R}", "3/1"))
        val (gale) = table.put(alice, Zone.Hand, cards.invent("Ember Gale", "{4}{U}", "Instant",
            "You may exile a blue card from your hand rather than pay this spell's mana cost.\nDraw two cards."))
        val (kicker) = table.put(alice, Zone.Hand, cards.invent("Ember Kicker", "{0}", "Creature — Goblin", "Kicker {2}", "2/2"))
        assertEquals(List<CardPlay.Refusal?>(2) { CardPlay.Refusal.Mana }, assertNotNull(chips(dasher)).chips.map { it.refused?.refusal })
        assertEquals(CardPlay.Refusal.Mana, assertNotNull(chips(dasher)).refused?.refusal)
        assertIs<CardPlay.Refusal.Other>(assertNotNull(chips(gale)).refused?.refusal)
        assertEquals(listOf(null, CardPlay.Refusal.Mana), assertNotNull(chips(kicker)).chips.map { it.refused?.refusal })
        assertNull(assertNotNull(chips(kicker)).refused, "it can be cast unkicked")
    }

    // ZON-079, ZON-102 (owner 2026-11-07): a greyed way beside the regular cast is no choice (the raised card's tap casts it); a card
    // whose only payable way isn't the regular cast (cycling) has one (its panel opens)
    @Test fun aGreyedWayIsNoChoice() {
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain", "Mountain")
        val (firebird) = table.put(alice, Zone.Hand, "Inspector's Firebird")
        val bestow = assertNotNull(chips(firebird))
        assertEquals(listOf(true, false), bestow.chips.map { it.affordable })
        assertFalse(bestow.choice)
        val musing = arcanum.engine.cards.Cards.invent("Ember Musing", "{3}{R}", "Sorcery", "Draw two cards.\nCycling {1}")
        val (card) = table.put(alice, Zone.Hand, musing)
        val cycling = assertNotNull(chips(card))
        assertEquals(listOf(false, true), cycling.chips.map { it.affordable })
        assertTrue(cycling.choice)
    }

    // ZON-080, ZON-108, ZON-109 (owner 2026-11-07): a kicker spell has two complete ways, "Cast" and "Cast with kicker" with its whole cost;
    // with two Mountains the kicked one is greyed; both ask for a target
    @Test fun kickerMakesTwoChips() {
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain")
        val (surge) = table.put(alice, Zone.Hand, "Flash Surge")
        val chips = assertNotNull(chips(surge))
        assertEquals(listOf("Cast" to "{R}", "Cast with kicker" to "{4}{R}"), chips.chips.map { it.name to it.cost })
        assertEquals(listOf(listOf(0), listOf(1)), chips.chips.map { it.times })
        assertEquals(listOf(true, false), chips.chips.map { it.affordable })
        assertTrue(chips.chips.all { it.asks }, "a target to choose")
        assertTrue(chips.choice)
    }

    // ZON-080, ZON-108, ZON-109 (owner 2026-11-07): kicker × offspring gives four complete ways, extras off first, each with its total cost
    @Test fun kickerTimesOffspringMakesFourChips() {
        val brood = arcanum.engine.cards.Cards.invent("Ember Brood", "{1}{R}", "Creature — Elemental",
            "Kicker {1} (You may pay an additional {1} as you cast this spell.)\nOffspring {2} (You may pay an additional {2} as you cast this spell. If you do, when this creature enters, create a 1/1 token copy of it.)", "2/2")
        val mountains = table.put(alice, Zone.Battlefield, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        val (card) = table.put(alice, Zone.Hand, brood)
        val chips = assertNotNull(chips(card))
        assertEquals(listOf("Cast" to "{1}{R}", "Cast with kicker" to "{2}{R}", "Cast with offspring" to "{3}{R}",
            "Cast with kicker and offspring" to "{4}{R}"), chips.chips.map { it.name to it.cost })
        assertTrue(chips.chips.all { it.affordable && !it.asks })
        assertEquals(mountains.toSet(), chips.chips.last().sources, "five Mountains for {4}{R}")
        assertEquals(2, chips.chips.first().sources.size)
    }

    // ZON-082, ZON-108 (owner 2026-12-01: card-derived text uses the card's wording): a multikicker's extra and its complete way say
    // "Multikicker" as the card prints it, never "Kicker" (CR 702.33c: a kicker of its kind); it counts up ("×N")
    @Test fun aMultikickerSaysMultikicker() {
        val hatchling = arcanum.engine.cards.Cards.invent("Ember Hatchling", "{0}", "Creature — Elemental",
            "Multikicker {R} (You may pay an additional {R} any number of times as you cast this spell.)\n" +
                "This creature enters with a +1/+1 counter on it for each time it was kicked.", "1/1")
        table.put(alice, Zone.Battlefield, "Mountain")
        val (card) = table.put(alice, Zone.Hand, hatchling)
        val extra = assertNotNull(options(card)).extras.single()
        assertEquals("Multikicker" to "{R}", extra.name to extra.cost)
        assertTrue(extra.repeatable)
        assertEquals(listOf("Cast", "Cast with multikicker"), assertNotNull(chips(card)).chips.map { it.name })
    }

    // ZON-080, ZON-110 (owner 2026-11-07): more than four complete ways (two ways × kicker × offspring) make one "Cast…" chip with
    // the cheapest cost the player can pay
    @Test fun moreThanFourWaysMakeOneCastChip() {
        val raider = arcanum.engine.cards.Cards.invent("Ember Broodraider", "{2}{R}", "Creature — Elemental",
            "Kicker {1}\nOffspring {2}\nDash {R}", "2/2")
        table.put(alice, Zone.Battlefield, "Mountain")
        val (card) = table.put(alice, Zone.Hand, raider)
        val chips = assertNotNull(chips(card))
        assertEquals(8, chips.count)
        assertTrue(chips.more)
        assertTrue(chips.choice)
        assertTrue(chips.chips.isEmpty())
        assertEquals("{R}", chips.cheapest, "Dash, the only way one Mountain pays")
        assertTrue(chips.affordable)
    }

    // ZON-080, ZON-108 (owner 2026-11-07): an Adventure is a complete way of its own; an alternative cost (evoke) too
    @Test fun adventureAndEvokeAreChips() {
        table.put(alice, Zone.Battlefield, "Island", "Island", "Island")
        table.put(table.bob, Zone.Battlefield, "Elvish Seer")
        val (pilferer) = table.put(alice, Zone.Hand, "Brash Pilferer")
        val adventure = assertNotNull(chips(pilferer))
        assertEquals(listOf("Cast" to "{1}{U}{U}", "Petty Pinch" to "{1}{U}"), adventure.chips.map { it.name to it.cost })
        assertEquals(listOf(false, true), adventure.chips.map { it.asks }, "the Adventure targets")
        val (vivacity) = table.put(alice, Zone.Hand, "Vivacity")
        assertEquals(listOf("Cast", "Evoke"), assertNotNull(chips(vivacity)).chips.map { it.name })
    }

    // STK-024, STK-164 (owner 2026-11-07): a cast whose target is still open is taken on to its payment, which the panel shows
    @Test fun aheadReachesThePayment() {
        table.put(alice, Zone.Battlefield, "Mountain")
        val (surge) = table.put(alice, Zone.Hand, "Flash Surge")
        val state = table.state()
        val flow = CastFlow.start(table.source(state), alice, HandPlays.of(state, alice, null).of(surge).first(), CastFlow.Seeds(table::seed),
            extras = listOf(0))
        assertIs<Decision.Targets>(flow.pending)
        val ahead = assertNotNull(HandCasts.ahead(flow))
        val payment = assertIs<Decision.ManaPayment>(ahead.pending)
        assertEquals("{R}", payment.cost.toString())
        assertTrue(ahead.pays(payment.suggestion))
    }

    // STK-024, STK-164 (owner 2026-11-14: changing X didn't change the outlined sources): the payment ahead follows the X being set, the
    // smallest way still taken for the questions after it; a refused X falls back to X at its least
    @Test fun aheadFollowsTheXBeingSet() {
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain", "Mountain", "Mountain")
        val (doomfire) = table.put(alice, Zone.Hand, "Doomfire")
        val state = table.state()
        val flow = CastFlow.start(table.source(state), alice, HandPlays.of(state, alice, null).of(doomfire).first(), CastFlow.Seeds(table::seed))
        assertIs<Decision.Announce>(flow.pending)
        fun cost(open: arcanum.engine.decision.Answer?) = assertIs<Decision.ManaPayment>(assertNotNull(HandCasts.ahead(flow, open)).pending).cost.toString()
        assertEquals("{R}", cost(null))
        assertEquals("{2}{R}", cost(arcanum.engine.decision.Answer.Number(2)))
        val three = assertNotNull(HandCasts.ahead(flow, arcanum.engine.decision.Answer.Number(3)))
        val payment = assertIs<Decision.ManaPayment>(three.pending)
        assertEquals(4, payment.suggestion.size)
        assertTrue(three.pays(payment.suggestion))
        assertEquals("{R}", cost(arcanum.engine.decision.Answer.Number(-1)))
    }

    // ZON-080, ZON-113 (owner 2026-11-07): the cast panel changes the way and extras, keeping the answers that still fit
    @Test fun withChoiceKeepsTheTarget() {
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        val (surge) = table.put(alice, Zone.Hand, "Flash Surge")
        val state = table.state()
        val begin = HandPlays.of(state, alice, null).of(surge).first()
        val flow = CastFlow.start(table.source(state), alice, begin, CastFlow.Seeds(table::seed), extras = listOf(0))
        val targeted = flow.answer(arcanum.engine.decision.Answer.Targets(listOf((flow.pending as Decision.Targets).options.first())))
        assertEquals("{R}", (targeted.pending as Decision.ManaPayment).cost.toString())
        val kicked = targeted.withChoice(begin, listOf(1))
        assertEquals(1, kicked.answers.size, "the target kept")
        assertEquals("{4}{R}", (kicked.pending as Decision.ManaPayment).cost.toString())
    }
    // ZON-107, ZON-108 (owner playtest 2026-11-19, N9): a way's name never reads "With permission": the card cast from exile after
    // its Adventure resolved (CR 716.3d: a permission without an ability of the card's) is a plain "Cast" (its Adventure by its
    // name); another object's permission adds nothing either; the card's own permission by its keyword; an own permission ability
    // whose text can't be found shows "Cast" and is reported (placeholder rule)
    @Test fun aWayCastUnderAPermissionIsNamedAsZon108Says() {
        val pilferer = arcanum.engine.cards.Cards.definition("Brash Pilferer")
        val card = arcanum.engine.state.ObjectId.Card(arcanum.engine.state.CardId("alice.1"), 2)
        fun cast(face: Int, permission: arcanum.engine.input.Permission) =
            Input.Cast(arcanum.engine.state.PlayerId(alice), card, arcanum.engine.input.CastWay(face, permission = permission))
        val afterAdventure = arcanum.engine.input.Permission(source = card, effect = arcanum.engine.state.EffectId("E7"))
        assertEquals("Cast", HandCasts.wayName(pilferer, cast(0, afterAdventure)))
        assertEquals("Brash Pilferer", CastFlow.wayLabel(pilferer, cast(0, afterAdventure)), "the cast panel names the face, nothing more")
        assertEquals("Petty Pinch", HandCasts.wayName(pilferer, cast(1, afterAdventure)))
        val other = arcanum.engine.state.ObjectId.Card(arcanum.engine.state.CardId("bob.2"), 0)
        assertEquals("Cast", HandCasts.wayName(pilferer, cast(0, arcanum.engine.input.Permission(source = other,
            ability = arcanum.engine.view.AbilityOrigin.Printed(0, 0)))))
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        val (bolt) = table.put(alice, Zone.Graveyard, "Cinder Bolt")
        val state = table.state()
        val flashback = HandPlays.of(state, alice, null).of(bolt).filterIsInstance<Input.Cast>().single()
        assertEquals("Flashback", HandCasts.wayName(state.obj(flashback.card)?.definition, flashback))
        val faults = mutableListOf<org.asyncttwiz.protocol.Fault>()
        val sink = org.asyncttwiz.protocol.Faults.sink
        org.asyncttwiz.protocol.Faults.sink = { faults += it }
        try {
            val missing = cast(0, arcanum.engine.input.Permission(source = card, ability = arcanum.engine.view.AbilityOrigin.Printed(0, 40)))
            assertEquals("Cast", HandCasts.wayName(pilferer, missing))
            assertEquals(listOf("CastFlow: own permission ability without its text"), faults.map { it.key })
        } finally { org.asyncttwiz.protocol.Faults.sink = sink }
    }

    /** [state] after Alice cast the creature [card] and everything on the Stack resolved, its trigger targeting the only card it can. */
    private fun resolved(state: arcanum.engine.state.GameState, card: String): arcanum.engine.state.GameState {
        fun perform(input: Input) = arcanum.engine.Engine.perform(state, input, org.asyncttwiz.protocol.game.EnginePreferences.of(state)).changes.forEach(state::apply)
        perform(Input.Cast(arcanum.engine.state.PlayerId(alice), table.obj(card)))
        repeat(20) {
            when (val open = state.pending?.decision) {
                null -> if (state.stack.isEmpty()) return state else perform(Input.PassPriority(assertNotNull(state.priority.holder)))
                is Decision.ManaPayment -> perform(Input.Answer(open.id, arcanum.engine.decision.Answer.ManaPayment(open.suggestion)))
                is Decision.Targets -> perform(Input.Answer(open.id, arcanum.engine.decision.Answer.Targets(listOf(open.options.first()))))
                else -> error("unexpected question $open")
            }
        }
        error("never resolved")
    }

    // ZON-107, ZON-108, problem report JNS5SC (CR 702.34a, 613.1f): a card an effect gave flashback ("gains flashback until end of turn. The flashback
    // cost is equal to its mana cost") is cast by a chip reading "Flashback" with that cost, in the cast panel too; an own permission whose
    // ability the card hasn't now either is still reported, with the abilities it has
    @Test fun aCardGivenFlashbackIsNamedByIt() {
        table.put(alice, Zone.Battlefield, "Island", "Island", "Mountain")
        val (adept) = table.put(alice, Zone.Hand, "Echoflash Adept")
        val (spark) = table.put(alice, Zone.Graveyard, "Storm Spark")
        val faults = mutableListOf<org.asyncttwiz.protocol.Fault>()
        val sink = org.asyncttwiz.protocol.Faults.sink
        org.asyncttwiz.protocol.Faults.sink = { faults += it }
        try {
            val state = resolved(table.state(), adept)
            val plays = HandPlays.of(state, alice, null).of(spark)
            val cast = plays.filterIsInstance<Input.Cast>().single()
            val definition = state.obj(cast.card)?.definition
            val chips = assertNotNull(HandCasts.chips(table.source(state), table.definitions, alice, spark, plays, CastFlow.Seeds(table::seed)))
            assertEquals(listOf("Flashback" to "{R}"), chips.chips.map { it.name to it.cost })
            val granted = GrantedAbilities.of(state, cast.card)
            assertTrue(assertNotNull(CastFlow.wayLabel(definition, cast, granted)).startsWith("Flashback"))
            assertTrue(table.plays(state).of(spark).any { it.text.startsWith("Flashback") }, "the card's menu names it too: ${table.plays(state).of(spark)}")
            assertEquals(emptyList(), faults.map { it.key }, "nothing reported")
            val missing = cast.copy(way = cast.way.copy(permission = cast.way.permission?.copy(ability = arcanum.engine.view.AbilityOrigin.Printed(0, 40))))
            assertEquals("Cast", HandCasts.wayName(definition, missing, granted))
            assertEquals(listOf("CastFlow: own permission ability without its text"), faults.map { it.key })
        } finally { org.asyncttwiz.protocol.Faults.sink = sink }
    }

    // ZON-107, ZON-108, problem reports GNSKNT, 8BQ8T5 (CR 702.143a, 702.170d): a foretold card cast from exile on a later turn for
    // its foretell cost, and a plotted card cast from exile without paying its mana cost, are plain casts from exile: a rule's
    // permission, with no text of the card's to add. Their chips and the cast panel's name read "Cast", and nothing is reported
    // (the foretold one reported an own permission ability without its text)
    @Test fun aForetoldOrPlottedCardCastFromExileIsAPlainCast() {
        val omen = arcanum.engine.cards.Cards.invent("Ember Omen", "{3}{R}", "Instant", "Ember Omen deals 3 damage to any target.\nForetell {1}{R}")
        val schemer = arcanum.engine.cards.Cards.invent("Ember Schemer", "{3}{R}", "Sorcery", "Ember Schemer deals 2 damage to any target.\nPlot {1}{R}")
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain")
        val (foretold) = table.put(alice, Zone.Exile, omen)
        val (plotted) = table.put(alice, Zone.Exile, schemer)
        // As foretelling and plotting left them, on Alice's turn before this one
        for ((card, mark) in listOf(foretold to arcanum.api.ObjectMark.Foretold, plotted to arcanum.api.ObjectMark.Plotted)) table.update(card) {
            it.copy(faceDown = mark == arcanum.api.ObjectMark.Foretold, marks = listOf(mark), statuses = it.statuses +
                arcanum.engine.state.ObjectStatus.MarksGained(listOf(arcanum.engine.state.MarkGained(mark, turn = table.turn - 2))))
        }
        val faults = mutableListOf<org.asyncttwiz.protocol.Fault>()
        val sink = org.asyncttwiz.protocol.Faults.sink
        org.asyncttwiz.protocol.Faults.sink = { faults += it }
        try {
            val state = table.state()
            for ((card, rule) in listOf(foretold to "foretold", plotted to "plotted")) {
                val plays = HandPlays.of(state, alice, null).of(card)
                val cast = plays.filterIsInstance<Input.Cast>().single()
                assertEquals(arcanum.engine.view.AbilityOrigin.Rule(rule), cast.way.permission?.ability, "$rule: the rule's permission")
                assertEquals("Cast", HandCasts.wayName(state.obj(cast.card)?.definition, cast), rule)
                assertEquals(null, CastFlow.wayLabel(state.obj(cast.card)?.definition, cast), "$rule: the cast panel adds nothing")
                val chips = assertNotNull(HandCasts.chips(table.source(state), table.definitions, alice, card, plays, CastFlow.Seeds(table::seed)), rule)
                assertEquals(listOf("Cast"), chips.chips.map { it.name }, rule)
                assertTrue(chips.chips.single().affordable, rule)
            }
            assertEquals("{1}{R}", HandCasts.chips(table.source(state), table.definitions, alice, foretold, HandPlays.of(state, alice, null).of(foretold),
                CastFlow.Seeds(table::seed))?.chips?.single()?.cost, "the foretell cost")
            assertEquals(emptyList(), faults.map { it.key }, "nothing reported")
        } finally { org.asyncttwiz.protocol.Faults.sink = sink }
    }

    // ZON-107, ZON-080 (CR 701.18b, 712.9, 716.3a): the ways of a card of the hand row from another zone are those its permission is for: a modal
    // double-faced card's land back in the graveyard is played ("Play" with that face's name), greyed when it can't be now; a land's
    // Adventure under "You may cast spells from the top" is cast, not the land
    @Test fun aCardFromAnotherZoneHasTheWaysItsPermissionIsFor() {
        val reef = arcanum.engine.cards.Cards.inventFaces("ModalDoubleFaced",
            arcanum.engine.cards.face("Ways Scholar", "{1}{U}", "Creature — Human Wizard", "", "2/1", null, null),
            arcanum.engine.cards.face("Ways Reef", null, "Land", "{T}: Add {U}.", null, null, null))
        val harbor = arcanum.engine.cards.Cards.inventFaces("Adventure",
            arcanum.engine.cards.face("Ways Harbor", null, "Land — Town", "{T}: Add {U}.", null, null, null),
            arcanum.engine.cards.face("Ways Aria", "{4}{U}{U}", "Sorcery — Adventure", "Draw two cards.", null, null, null))
        val archivist = arcanum.engine.cards.Cards.invent("Ways Archivist", "{4}{G}{G}", "Creature — Elf Druid", "You may play lands from your graveyard.", "4/4")
        val tally = arcanum.engine.cards.Cards.invent("Ways Tally", "{1}{G}{W}{U}", "Enchantment", LOOK_AT_TOP +
            "You may cast spells from the top of your library by removing a counter from a creature you control in addition to paying their other costs.")
        waysAre(Ways(archivist, Zone.Graveyard, reef, listOf("Play Ways Reef")), affordable = true)
        waysAre(Ways(archivist, Zone.Graveyard, harbor, listOf("Play")), affordable = true)
        waysAre(Ways(tally, Zone.Library, harbor, listOf("Ways Aria")), affordable = false)
    }

    // ZON-107, ZON-080 (CR 701.18b): a card "you may play" that is no land is cast: no greyed "Play" beside its Cast
    @Test fun aCardToBePlayedThatIsNoLandHasNoPlay() {
        val bear = arcanum.engine.cards.Cards.invent("Ways Bear", "{1}{G}", "Creature — Bear", "", "2/2")
        val courage = arcanum.engine.cards.Cards.invent("Ways Courage", "{3}{G}{G}{G}", "Enchantment", LOOK_AT_TOP + "You may play cards from the top of your library.")
        waysAre(Ways(courage, Zone.Library, bear, listOf("Cast")), affordable = true)
    }

    /** The ways of a card outside Alice's hand that a permission of hers is for are [ways]' names, on her turn ([affordable] then) and greyed on Bob's. */
    private fun waysAre(ways: Ways, affordable: Boolean) {
        val (permission, zone, card, names) = ways
        for (own in listOf(true, false)) {
            val table = EngineTable().apply { if (!own) active = bob }
            table.put(alice, Zone.Battlefield, permission, "Forest", "Forest", "Forest", "Forest")
            val (id) = table.put(alice, zone, card)
            val state = table.state()
            val chips = assertNotNull(HandCasts.chips(table.source(state), table.definitions, alice, id, HandPlays.of(state, alice, null).of(id),
                CastFlow.Seeds(table::seed)), "$card under $permission")
            assertEquals(names, chips.chips.map { it.name }, "$card under $permission, ${if (own) "her" else "Bob's"} turn")
            assertEquals(own && affordable, chips.chips.single().affordable, "$card under $permission, ${if (own) "her" else "Bob's"} turn")
        }
    }

    private data class Ways(val permission: String, val zone: Zone, val card: String, val names: List<String>)

    private companion object { const val LOOK_AT_TOP = "You may look at the top card of your library any time.\n" }

    private val stage = arcanum.engine.cards.Cards.inventFaces("Split",
        arcanum.engine.cards.face("Gilded Stage", "{3}{W}", "Enchantment — Room", "Creature spells you cast have convoke.", null, null, null),
        arcanum.engine.cards.face("Prop Closet", "{2}{W}", "Enchantment — Room",
            "Untap each creature you control during each other player's untap step.", null, null, null),
    )
    private val eye = arcanum.engine.cards.Cards.invent("Peeping Eye", "{1}{U}", "Creature — Eye",
        "{T}: Add {U}. Spend this mana only to cast an enchantment spell, unlock a door, or turn a permanent face up.", "1/1")
    private val tumbler = arcanum.engine.cards.Cards.invent("Plucky Tumbler", "{1}{W}", "Creature — Human Performer", "Vigilance", "2/2")

    // STK-024, STK-161 (CR 702.51a, 106.6; prod reports V5LJML, SFBXD9): with every land tapped, a creature spell given convoke by a
    // Room is paid by tapping a blue creature for {1} and a white one for {W}; the blue creature's own mana, spendable only on
    // enchantments, doors and turning face up, is no way to pay it
    @Test fun aRoomsConvokePaysWithTwoCreatures() {
        table.put(alice, Zone.Battlefield, "Plains", "Plains", tapped = true)
        val (room) = table.put(alice, Zone.Battlefield, stage)
        table.update(room) { it.copy(marks = it.marks + arcanum.api.ObjectMark.Unlocked(arcanum.api.Door.Left)) }
        val (peeper, white) = table.put(alice, Zone.Battlefield, eye, tumbler)
        val (card) = table.put(alice, Zone.Hand, tumbler)
        val state = table.state()
        val flow = CastFlow.start(table.source(state), alice, HandPlays.of(state, alice, null).of(card).single(), CastFlow.Seeds(table::seed))
        val payment = assertIs<Decision.ManaPayment>(flow.pending)
        val convokes = payment.options.filterIsInstance<arcanum.engine.decision.ManaUse.Special>().filter { it.way == arcanum.api.ManaPaymentWay.TapCreatures }
        assertEquals(setOf(table.obj(peeper), table.obj(white)), convokes.flatMap { it.objects }.toSet(), "both creatures may convoke")
        assertTrue(flow.pays(convokes), "the two creatures pay {1}{W}: " + convokes)
        assertTrue(flow.pays(payment.suggestion), "Autotap's suggestion pays: " + payment.suggestion)
        val eyeMana = payment.options.filterIsInstance<arcanum.engine.decision.ManaUse.Ability>().filter { it.source == table.obj(peeper) }
        assertTrue(eyeMana.none { flow.pays(convokes.filter { c -> table.obj(peeper) !in c.objects } + it) },
            "the Eye's mana can't be spent on a creature spell: " + eyeMana)
    }

    // ZON-108, ZON-082 (owner 2026-11-29): an optional cost another permanent gives the spell (the Defilers' wording) is an extra too:
    // its chip names it by what it costs, "Cast paying 2 life" ({R} less: free), and the panel's extra says its whole line with
    // the permanent
    @Test fun aGrantedOptionalCostIsAnExtraNamedByWhatItCosts() {
        val defiler = arcanum.engine.cards.Cards.invent("Vahor's Ember Defiler", "{2}{R}", "Legendary Creature — Elemental",
            "As an additional cost to cast red permanent spells, you may pay 2 life. Those spells cost {R} less to cast if you paid life this way. " +
                "This effect reduces only the amount of red mana you pay.", "3/3")
        val whelp = arcanum.engine.cards.Cards.invent("Ember Whelp", "{1}{R}", "Creature — Elemental Dragon", "", "2/2")
        table.put(alice, Zone.Battlefield, defiler, "Mountain")
        val (card) = table.put(alice, Zone.Hand, whelp)
        assertEquals(listOf("Cast" to "{1}{R}", "Cast paying 2 life" to "{1}"), assertNotNull(chips(card)).chips.map { it.name to it.cost })
        val extra = assertNotNull(options(card)).extras.single()
        assertEquals("Pay 2 life", extra.name)
        assertEquals("From Vahor's Ember Defiler: As an additional cost to cast red permanent spells, you may pay 2 life. Those spells cost {R} " +
            "less to cast if you paid life this way. This effect reduces only the amount of red mana you pay.", extra.full)
    }

    // ZON-082, ZON-108, STK-140 (problem report 9RSRF5): the extras' counts the panel sends name their extras, so they reach the same
    // extras on a board where the extras before them changed: with two Defilers out, the kicker and the second Defiler's life
    // chosen; the first Defiler gone, the second's extra moves up a place and still counts once (by place it would count none)
    @Test fun theExtrasCountsReachTheirExtrasWhenTheExtrasBeforeThemChange() {
        fun defiler(name: String) = arcanum.engine.cards.Cards.invent(name, "{2}{R}", "Legendary Creature — Elemental",
            "As an additional cost to cast red permanent spells, you may pay 2 life. Those spells cost {R} less to cast if you paid life this way. " +
                "This effect reduces only the amount of red mana you pay.", "3/3")
        val drake = arcanum.engine.cards.Cards.invent("Ember Kicked Drake", "{1}{R}", "Creature — Elemental Dragon",
            "Kicker {1} (You may pay an additional {1} as you cast this spell.)", "2/2")
        val (first) = table.put(alice, Zone.Battlefield, defiler("Vahor's Ember Defiler"))
        table.put(alice, Zone.Battlefield, defiler("Kesh's Ember Defiler"))
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain", "Mountain", "Mountain")
        val (card) = table.put(alice, Zone.Hand, drake)
        val before = assertNotNull(options(card)).extras
        fun place(extras: List<CastExtraChip>, from: String) = extras.indexOfFirst { it.full?.startsWith("From $from") == true }
        val kicker = before.indexOfFirst { it.name == "Kicker" }
        val second = place(before, "Kesh's")
        assertTrue(kicker >= 0 && place(before, "Vahor's") in 0 until second, "the kicker, then the first Defiler's extra before the second's: ${before.map { it.key }}")
        val times = before.indices.map { if (it == kicker || it == second) 1 else 0 }
        val keys = before.map { it.key }
        table.update(first) { it.copy(zone = Zone.Exile, controller = null) }
        val after = assertNotNull(HandCasts.options(table.source(table.state()), table.definitions, alice, card,
            HandPlays.of(table.state(), alice, null).of(card), 0, times, CastFlow.Seeds(table::seed), keys))
        assertEquals(2, after.extras.size, "the first Defiler's extra gone")
        assertEquals(after.extras.indices.map { if (it == after.extras.indexOfFirst { e -> e.name == "Kicker" } || it == place(after.extras, "Kesh's")) 1 else 0 },
            after.times, "the kicker and the second Defiler's life still chosen")
        assertEquals(assertNotNull(options(card, times = after.times)).total, after.total, "worked out with those extras paid")
    }

    // ZON-108: the chips' names of extras without a keyword: by what they cost after "paying", after the keywords' "with"
    @Test fun chipNamesOfExtrasWithoutAKeyword() {
        fun cost(vararg parts: arcanum.api.CostPart) = arcanum.api.Mechanic.AdditionalCost(cost = arcanum.api.Cost(parts.toList()), optional = true)
        val life = cost(arcanum.api.CostPart.PayLife(arcanum.api.Value.Fixed(2)))
        val kicker = arcanum.api.Mechanic.AdditionalCost(arcanum.api.Keyword.Kicker.Kind, arcanum.api.Cost(listOf(arcanum.api.CostPart.Mana(arcanum.api.ManaCost.parse("{1}")!!))), optional = true)
        assertEquals("Cast paying 2 life", HandCasts.chipName("Cast", listOf(life)))
        assertEquals("Cast with kicker, paying 2 life", HandCasts.chipName("Cast", listOf(kicker, life)))
        assertEquals("Cast with optional cost", HandCasts.chipName("Cast", listOf(cost(arcanum.api.CostPart.Sacrifice(arcanum.api.CostObjects.Self)))))
    }

    // STK-258, CR 601.2b, 601.2h: while Bob's Ghorvash-like creature bars sacrificing nonland permanents to cast spells, Alice's kicker that
    // sacrifices a creature can't be paid: asked in a cast begun from a menu, its Yes can't be given (the question isn't payable), and the
    // kicker's extra chip is greyed
    @Test fun aKickerThatCantBePaidIsOnlyDeclined() {
        val ward = arcanum.engine.cards.Cards.invent("Rooted Test Warden", "{2}{G}{W}", "Creature — Elemental Boar",
            "Players can't pay life or sacrifice nonland permanents to cast spells or activate abilities.", "4/4")
        val culler = arcanum.engine.cards.Cards.invent("Test Culler's Bargain", "{0}", "Instant",
            "Kicker—Sacrifice a creature. (You may sacrifice a creature in addition to any other costs as you cast this spell.)\n" +
                "Draw a card. If this spell was kicked, draw two cards instead.")
        table.put(table.bob, Zone.Battlefield, ward)
        table.put(alice, Zone.Battlefield, arcanum.engine.cards.Cards.invent("Test Culler's Bear", "{1}{G}", "Creature — Bear", "", "2/2"))
        table.put(alice, Zone.Library, "Mountain", "Mountain")
        val (card) = table.put(alice, Zone.Hand, culler)
        val state = table.state()
        val flow = CastFlow.start(table.source(state), alice, HandPlays.of(state, alice, null).of(card).first(), CastFlow.Seeds(table::seed))
        val kicker = assertIs<Decision.May>(flow.pending)
        assertFalse(kicker.payable, "the kicker can't be paid: ${kicker.text}")
        assertFalse(assertNotNull(options(card)).extras.single().affordable)
    }
}
