package arcanum.engine.sets.reaudit

import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dgm.ownAlternative
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tmt.sneakOf
import arcanum.engine.setup.Companions
import arcanum.engine.state.GameObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 55 (from an independent review of the week's fixes), played: tokens attacking as they enter (CR 702.190b, 508.4, 603.4),
 * what a copy of a permanent spell knows of its costs (CR 707.10, 400.7d), a creature tapped for another part of the cost returned (CR 702.188a, 601.2h),
 * creature types with an apostrophe (CR 205.3e), the mana value of a static ability's copy (CR 202.3b, c), cards with different names (CR 201.2a, b),
 * milling more cards than there are (CR 701.17b) and who does a keyword action in a loop over opponents (CR 608.2c, 701.53a, 701.54a). The cards are
 * invented, with real cards' oracle wording.
 */
class ReauditCr55ScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val bear = Cards.invent("Harbor Bear C55", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Harbor Ogre C55", "{4}{R}", "Creature — Ogre", "", "3/3")
    private val twin = Cards.invent("Rooftop Twin C55", "{1}{U}", "Instant", "Copy target creature spell you control.")

    private fun Scenario.libraries(count: Int = 12) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun lands(player: ScenarioPlayer, name: String, count: Int) = player.battlefield(*Array(count) { name })
    private fun Scenario.tokens(): List<GameObject> = state.battlefield.map { state.objOrThrow(it) }.filter { it.isToken }
    private fun Scenario.counters(of: GameObject): Int = of.counters(p1p1)

    // ---- 1. A token attacking as it enters (CR 702.190b, 508.4, 603.4)

    private val ninja = Cards.invent("Dusk Rooftop Ninja C55", "{3}{B}", "Creature — Human Ninja",
        "Sneak {1}{B} (You may cast this spell for {1}{B} if you also return an unblocked attacker you control to hand during the declare blockers step. It enters tapped and attacking.)\nWhen this creature enters, if it's attacking, draw a card.", "3/3")
    private val shade = Cards.invent("Splitting Shade C55", "{2}{U}", "Creature — Shade",
        "Whenever this creature attacks, create a token that's a copy of another target attacking creature. The token enters tapped and attacking.", "2/2")

    // CR 702.190b, 707.10, 603.4: the card and the copy's token are both attacking as they enter, so both draw
    @Test
    fun aSneakedCopyIsAttackingAsItEnters() = scenario(players = 3) {
        libraries()
        alice.battlefield(bear)
        lands(alice, "Swamp", 2)
        alice.hand(ninja, twin)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, defender = "carol")
        allPass()
        if (state.priority.holder == null) carol.blocks()
        alice.casts(ninja, way = sneakOf(ninja), choosing = listOf(bear))
        alice.castsWithoutCosts(twin, target = ninja)
        val library = alice.library.size
        playOut()
        assertEquals(library - 2, alice.library.size)
        assertEquals(2, state.combat!!.attackers.size)
        assertTrue(state.combat!!.attackers.all { it.target == target("carol") })
    }

    // CR 508.4, 603.4: so is a token an effect creates attacking
    @Test
    fun aTokenCreatedAttackingIsAttackingAsItEnters() = scenario(players = 3) {
        libraries()
        alice.battlefield(shade, ninja)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(shade, ninja, defender = "bob")
        val library = alice.library.size
        if (pending != null) alice.chooses(ninja)
        playOut("bob")
        assertEquals(1, tokens().size)
        assertEquals(library - 1, alice.library.size)
        assertTrue(tokens().single().id in state.combat!!.attackers.map { it.id })
    }

    // ---- 2. What the token a copied spell becomes knows of the costs (CR 707.10, 400.7d)

    private val vaulter = Cards.invent("Crimson Vaulter C55", "{1}{R}{G}", "Legendary Creature — Spider Hero", """
        Web-slinging {R}{G} (You may cast this spell for {R}{G} if you also return a tapped creature you control to its owner's hand.)
        Sensational Save — If Crimson Vaulter C55 was cast using web-slinging, he enters with X +1/+1 counters on him, where X is the mana value of the returned creature.
    """, "4/3")
    private val mirror = Cards.invent("Mirror Hall C55", "{2}{U}", "Enchantment", "The \"legend rule\" doesn't apply to permanents you control.")

    // CR 707.10: the copy was cast using web-slinging too, with the mana value 5 Ogre returned for the original
    @Test
    fun aCopysTokenKnowsTheReturnedCreature() = scenario {
        alice.battlefield(ogre, tapped = true)
        alice.battlefield(mirror, "Mountain", "Forest")
        alice.hand(vaulter, twin)
        alice.casts(vaulter, way = ownAlternative(vaulter), choosing = listOf(ogre))
        alice.castsWithoutCosts(twin, target = vaulter)
        playOut()
        val both = state.battlefield.map { state.objOrThrow(it) }.filter { it.definition.faces.first().name == vaulter }
        assertEquals(listOf(5, 5), both.map { counters(it) })
        assertEquals(1, both.count { it.isToken })
    }

    // ---- 3. Returning a creature another part of the cost taps (CR 702.188a, 601.2h)

    private val rally = Cards.invent("Rooftop Rally C55", "{4}{G}{U}", "Sorcery",
        "As an additional cost to cast this spell, tap an untapped creature you control.\nWeb-slinging {G}{U} (You may cast this spell for {G}{U} if you also return a tapped creature you control to its owner's hand.)\nDraw three cards.")

    // CR 601.2h: the parts are paid in any order, so the Ogre is tapped for one and returned for the other
    @Test
    fun theCreatureTappedForTheAdditionalCostIsReturned() = scenario {
        libraries()
        alice.battlefield(ogre, "Forest", "Island")
        alice.hand(rally)
        val way = ownAlternative(rally)
        assertTrue(arcanum.engine.Engine.options(state, alice.id, prefs).any { it is Input.Cast && it.card == card(rally) && it.way == way })
        alice.casts(rally, way = way, choosing = listOf(ogre, ogre))
        playOut()
        expect {
            alice.hand has ogre
            alice.graveyard has rally
            alice.hand.size shouldBe 4
        }
    }

    // CR 601.2h, 118.3: with the Ogre tapped for the cost only it can be returned, not the untapped Bear
    @Test
    fun aCreatureLeftUntappedIsntReturned() = scenario {
        libraries()
        alice.battlefield(ogre, bear, "Forest", "Island")
        alice.hand(rally)
        alice.casts(rally, way = ownAlternative(rally), choosing = listOf(ogre))
        assertFalse((pending as? Decision.ChooseObjects)?.options.orEmpty().contains(card(bear)))
        playOut()
        expect {
            alice.hand has ogre
            alice.battlefield has bear
        }
    }

    // ---- 4. A creature type with an apostrophe (CR 205.3e, 205.3m)

    private val beacon = Cards.invent("Kindred Beacon C55", "{3}", "Artifact", "As this artifact enters, choose a creature type.\nCreatures you control of the chosen type get +1/+1.")
    private val shard = Cards.invent("Void Shard C55", "{4}", "Creature — C'tan", "", "4/4")

    // CR 205.3m: as the parser's list, which the app's picker offers, spells it
    @Test
    fun aTypeWithAnApostropheCanBeChosen() = scenario {
        alice.battlefield(shard, bear)
        alice.hand(beacon)
        alice.castsWithoutCosts(beacon)
        allPass()
        decision<Decision.ChooseSubtype>()
        answer(Answer.SubtypeChoice(Subtype(arcanum.parser.OracleParser.subtypes.single { it.startsWith("C") && it.endsWith("tan") })))
        expect {
            shard.power shouldBe 5
            bear.power shouldBe 2
        }
    }

    // ---- 5. The mana value of what a static ability makes a copy (CR 202.3b, 202.3c, 707.2)

    private val reshaping = Cards.invent("Mimicking Veil C55", "{1}{U}", "Enchantment — Aura", """
        Enchant creature
        As this Aura enters, choose a creature.
        Enchanted creature is a copy of the chosen creature.
    """)
    private val turned = Cards.inventFaces("Transform",
        face("Quiet Farmer C55", "{3}{G}{G}", "Creature — Human Werewolf", "", "3/3", null, null),
        face("Howling Farmer C55", null, "Creature — Werewolf", "", "6/6", null, "G"))
    private val other = Cards.inventFaces("Transform",
        face("Quiet Miller C55", "{2}{G}", "Creature — Human Werewolf", "", "2/3", null, null),
        face("Howling Miller C55", null, "Creature — Werewolf", "", "4/4", null, "G"))

    private fun Scenario.manaValue(of: arcanum.engine.state.ObjectId): Int =
        arcanum.engine.casting.Snapshot(state).evaluator(alice.id).property(arcanum.api.NumericProperty.ManaValue, of)

    /** The mana value of a transformed creature the Aura makes a copy of [chosen]. */
    private fun copied(chosen: String): Int {
        var value = -1
        scenario {
            alice.battlefield(turned, bear)
            bob.battlefield(other)
            for (name in listOf(turned, other)) state._objects[card(name)] = state.objOrThrow(card(name)).copy(face = 1)
            val id = card(turned)
            assertEquals(5, manaValue(id))
            alice.hand(reshaping)
            alice.castsWithoutCosts(reshaping, target = turned)
            allPass()
            alice.chooses(chosen)
            value = manaValue(id)
        }
        return value
    }

    // CR 707.2, 202.3b: the Bear's mana cost is copied; a copy of a back face has no mana cost
    @Test
    fun aTransformedPermanentMadeACopyHasTheCopiedManaValue() {
        assertEquals(2, copied(bear))
        assertEquals(0, copied(other))
    }

    // ---- 7, 8. Cards with different names (CR 201.2a, 201.2b, 709.4a)

    private val snare = Cards.invent("Snare C55", "{1}{U}", "Instant", "Tap target creature.")
    private val split = Cards.inventFaces("Split",
        face("Snare C55", "{1}{U}", "Instant", "Tap target creature.", null, null, null),
        face("Release C55", "{G}", "Instant", "Untap target creature.", null, null, null))
    private val prod = Cards.invent("Prod C55", "{R}", "Instant", "Tap target creature.")
    private val study = Cards.invent("Study of Many C55", "{3}{U}", "Sorcery",
        "Search your library for up to two instant cards with different names, reveal them, put them into your hand, then shuffle.")

    // CR 201.2a: the split card has the name Snare too
    @Test
    fun aSearchComparesEachNameOfASplitCard() = scenario(players = 3) {
        alice.library(snare, split, prod, "Island")
        alice.hand(study)
        alice.castsWithoutCosts(study)
        allPass()
        val found = decision<Decision.ChooseObjects>()
        assertEquals(3, found.options.size)
        val both = found.options.filter { id -> state.objOrThrow(id).definition.faces.any { it.name == snare } }
        assertEquals(2, both.size)
        val refused = assertFailsWith<IllegalArgumentException> { alice.answers(Answer.Objects(both)) }
        assertEquals("The cards must have different names", refused.message)
        alice.chooses(split, prod)
        playOut()
        assertEquals(2, alice.hand.size)
    }

    private val collector = Cards.invent("Lone Collector C55", "{2}{W}", "Legendary Creature — Human",
        "Companion — Each nonland card in your starting deck has a different name. (If this card is your chosen companion, you may put it into your hand from outside the game for {3} as a sorcery.)", "2/2")

    // CR 702.139a, 201.2a
    @Test
    fun aCompanionsDifferentNamesCompareEachNameOfASplitCard() {
        fun met(vararg deck: String) = Companions.met(Cards.definition(collector), deck.map(Cards::definition), 60)
        assertTrue(met("Island", "Island", snare, prod))
        assertTrue(met("Island", split, prod))
        assertFalse(met("Island", snare, split))
    }

    // ---- 9. "You may mill that many cards. If you do, …" (CR 701.17b)

    private val goyf = Cards.invent("Hollowgoyf C55", "{2}{B}", "Creature — Lhurgoyf",
        "Whenever this creature deals combat damage to a player, you may mill that many cards. If you do, you may put a creature card from among them into your hand.", "4/5")

    // CR 701.17b, 608.2d: with two cards in her library Alice can't choose to mill four; with four she is asked
    @Test
    fun millingThatManyCantBeChosenWithFewerCards() {
        for (cards in listOf(2, 4)) scenario {
            alice.library(bear, *Array(cards - 1) { "Island" })
            alice.battlefield(goyf)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(goyf)
            while (pending == null && state.turn.step != TurnStep.PostcombatMain) if (state.priority.holder != null) passPriority() else declareNone()
            assertEquals(16, bob.life)
            assertEquals(cards == 4, pending != null)
            if (cards == 2) assertEquals(2, alice.library.size)
        }
    }

    // ---- 10. "You" do it, for each opponent (CR 608.2c, 701.53a, 701.54a)

    private val hatchery = Cards.invent("Hatchery Bargain C55", "{2}{B}", "Sorcery", "Each opponent may discard a card. If they don't, you incubate 2.")
    private val whisper = Cards.invent("Whispered Bargain C55", "{2}{B}", "Sorcery", "Each opponent may discard a card. If they don't, the Ring tempts you.")
    private val delve = Cards.invent("Delver's Bargain C55", "{2}{B}", "Sorcery", "For each opponent, you incubate 2 unless that player sacrifices a creature of their choice.")

    private fun Scenario.bobDiscards(sorcery: String) {
        bob.hand("Island")
        carol.hand("Island")
        alice.hand(sorcery)
        alice.castsWithoutCosts(sorcery)
        allPass()
        while (pending != null) {
            val asked = pending!!
            answer(when (asked) {
                is Decision.May -> Answer.YesNo(asked.player == bob.id)
                is Decision.ChooseObjects -> Answer.Objects(asked.options.take(asked.min))
                else -> error("$asked")
            })
        }
    }

    // CR 701.53a: Carol doesn't discard, and Alice creates the Incubator
    @Test
    fun youIncubateForAnOpponentWhoDoesnt() = scenario(players = 3) {
        bobDiscards(hatchery)
        assertEquals(listOf(alice.id to 2), tokens().map { it.controller to counters(it) })
        assertEquals(alice.id, tokens().single().owner)
    }

    // CR 701.54a: the Ring tempts Alice, whose creature becomes the Ring-bearer
    @Test
    fun theRingTemptsYouForAnOpponentWhoDoesnt() = scenario(players = 3) {
        alice.battlefield(bear)
        carol.battlefield(ogre)
        bobDiscards(whisper)
        assertEquals(alice.id, state.objects.values.single { it.zone == arcanum.api.Zone.Command }.controller ?: state.objects.values.single { it.zone == arcanum.api.Zone.Command }.owner)
    }

    // CR 118.12a, 701.53a: nobody can pay, so Alice incubates for each of them
    @Test
    fun youIncubateUnlessEachPays() = scenario(players = 3) {
        alice.hand(delve)
        alice.castsWithoutCosts(delve)
        allPass()
        playOut()
        assertEquals(List(2) { alice.id to 2 }, tokens().map { it.controller to counters(it) })
    }
}
