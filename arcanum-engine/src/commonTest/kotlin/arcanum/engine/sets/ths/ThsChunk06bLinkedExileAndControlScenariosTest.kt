package arcanum.engine.sets.ths

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Host
import arcanum.engine.Progress
import arcanum.engine.action.Act
import arcanum.engine.action.Actions
import arcanum.engine.action.Asker
import arcanum.engine.action.Cause
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.change.DamageDealt
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.ths.ThsPlain.behemoth
import arcanum.engine.sets.ths.ThsPlain.calf
import arcanum.engine.sets.ths.ThsPlain.ogre
import arcanum.engine.sets.ths.ThsPlain.salve
import arcanum.engine.sets.ths.ThsPlain.unmaking
import arcanum.engine.sets.ths.ThsPlain.votary
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Chunk 6b of THS: cards exiled with a permanent, a permanent given to an opponent, a card cast from another player's library, X targets. */
class ThsChunk06bLinkedExileAndControlScenariosTest {
    private val spear = Cards.invent("Spear of the Sunlit Host", "{1}{W}{W}", "Legendary Enchantment Artifact", """
        Creatures you control get +1/+1.
        {1}{W}{W}, {T}: Destroy target creature that dealt damage to you this turn.
    """.trimIndent())
    private val orrin = Cards.invent("Orrin, Weaver of Dread", "{1}{U}{B}", "Legendary Planeswalker — Ashiok", """
        [+2]: Exile the top three cards of target opponent's library.
        [−X]: Put a creature card with mana value X exiled with Orrin onto the battlefield under your control. That creature is a Nightmare in addition to its other types.
        [−10]: Exile all cards from all opponents' hands and graveyards.
    """.trimIndent(), loyalty = "3")
    private val cofferText = """
        {T}: Each player exiles the top card of their library face down.
        {7}, {T}, Sacrifice this artifact: Each player turns face up all cards they own exiled with this artifact, then puts all permanent cards among them onto the battlefield.
    """.trimIndent()
    private val coffer = Cards.invent("Coffer of Calamities", "{1}", "Artifact", cofferText)
    private val casket = Cards.invent("Casket of Calamities", "{1}", "Artifact", cofferText)
    private val hound = Cards.invent("Hound of the Nether Gate", "{3}{B}{R}", "Creature — Dog", """
        This creature can't be blocked except by three or more creatures.
        Cards in graveyards can't be the targets of spells or abilities.
        When this creature dies, exile it and each player returns all creature cards from their graveyard to their hand.
    """.trimIndent(), "6/6")
    private val gift = Cards.invent("Gift of the Long Siege", "{4}", "Artifact Creature — Horse", """
        Defender
        When this creature enters, an opponent gains control of it.
        At the beginning of your upkeep, each opponent creates a 1/1 white Soldier creature token.
    """.trimIndent(), "0/4")
    private val dorieus = Cards.invent("Dorieus of Meletis", "{1}{W}{U}", "Legendary Creature — Human Soldier", """
        Dorieus can't be blocked by creatures with power 3 or greater.
        Whenever Dorieus deals combat damage to a player, exile the top card of that player's library. You gain life equal to that card's mana value. Until end of turn, you may cast that card and you may spend mana as though it were mana of any color to cast that spell.
    """.trimIndent(), "2/2")
    private val marauder = Cards.invent("Marauder of the Red Sire", "{2}{B}", "Creature — Human Berserker",
        "When this creature enters, up to X target creatures each gain intimidate and haste until end of turn, where X is your devotion to black.", "2/2")

    private val alderman = Cards.invent("Gravetouched Alderman", "{2}{W}", "Creature — Human", "When this creature enters, you gain 2 life.", "1/3")
    private val laurel = Cards.invent("Laurel of the Victor", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val herald = Cards.inventFaces("Transform",
        face("Two-Faced Herald", "{1}{W}", "Creature — Human", "Vigilance", "2/2", null, null),
        face("Herald Unmasked", null, "Creature — Werewolf", "Trample", "4/4", null, null))
    private val pathVerdict = Cards.inventFaces("ModalDoubleFaced",
        face("Path-Blade Verdict", "{1}{W}", "Sorcery", "You gain 3 life.", null, null, null),
        face("Verdant Path", null, "Land", "{T}: Add {G}.", null, null, null))
    private val wayfarer = Cards.inventFaces("ModalDoubleFaced",
        face("Mesa Wayfarer", "{1}{G}", "Creature — Elf", "Reach", "1/3", null, null),
        face("Sunken Causeway", null, "Land", "{T}: Add {U}.", null, null, null))
    private val shrine = Cards.invent("Umbral Shrine of Erebos", "{B}{B}", "Enchantment", "You have no maximum hand size.")
    private val breaking = Cards.invent("Breaking of the Altar", "{W}", "Instant", "Destroy target enchantment.")
    private val sweeping = Cards.invent("Barrow Sweeping", "{B}", "Instant", "Exile target card from a graveyard.")

    private fun Scenario.libraries() = players.forEach { it.library(*Array(12) { "Forest" }) }
    private fun Scenario.damages(source: String, by: ScenarioPlayer, to: TargetRef) = drive { r ->
        Actions.damage(Act(r, Asker.NONE), Cause(by.id, card(source), key = "test"), listOf(DamageDealt(card(source), to, 1)))
        Progress.Done
    }
    private fun Scenario.subtypesOf(name: String) = view()[card(name)]!!.characteristics!!.subtypes.toSet()

    // ---- Spear of the Sunlit Host

    // CR 120.1, 109.5: only the sources of damage dealt to Alice herself, not to another player or to her creature
    @Test
    fun spearSeesOnlyDamageDealtToYou() = scenario(players = 3) {
        alice.battlefield(spear, "Plains", "Plains", "Plains", votary)
        bob.battlefield(calf, ogre)
        carol.battlefield(behemoth)
        damages(calf, bob, TargetRef.Player(alice.id))
        damages(ogre, bob, TargetRef.Player(carol.id))
        damages(behemoth, carol, TargetRef.Object(card(votary)))
        alice.activates(spear)
        assertEquals(listOf(target(calf)), decision<Decision.Targets>().options)
        playOut(calf)
        expect {
            bob.graveyard has calf
            bob.battlefield has ogre
            carol.battlefield has behemoth
            spear.tapped shouldBe true
        }
    }

    // CR 510.1: combat damage to her counts; the creature that stayed home didn't deal any, so it is no target
    @Test
    fun spearAnswersAnAttacker() = scenario {
        alice.battlefield(spear, "Plains", "Plains", "Plains")
        bob.battlefield(calf, ogre)
        turn(active = bob, step = TurnStep.DeclareAttackers, priority = null)
        bob.attacks(ogre)
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) alice.blocks()
        advanceTo(TurnStep.CombatDamage)
        bob.passes()
        alice.activates(spear)
        assertEquals(listOf(target(ogre)), decision<Decision.Targets>().options)
        playOut(ogre)
        expect {
            alice.life shouldBe 16
            bob.graveyard has ogre
            bob.battlefield has calf
        }
    }

    // ---- Orrin, Weaver of Dread

    // CR 607.2a, 107.3a, 110.2a, 205.1b: a card its +2 exiled turns ago, with exactly that mana value, under Alice's control
    @Test
    fun orrinPutsAnExiledCreatureOntoTheBattlefield() = scenario(players = 3) {
        libraries()
        alice.battlefield(orrin, counters = listOf(CounterKind.Loyalty to 3))
        bob.library(calf, "Island", ogre)
        alice.activates(orrin, ability = 0, target = "bob")
        playOut()
        expect {
            bob.exile.names.toSet() shouldBe setOf(calf, "Island", ogre)
            carol.exile.isEmpty()
            orrin.counters(CounterKind.Loyalty) shouldBe 5
        }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        alice.activates(orrin, ability = 1, x = 2)
        playOut(calf)
        expect {
            calf.controller shouldBe alice.id
            bob.exile.names.toSet() shouldBe setOf("Island", ogre)
            orrin.counters(CounterKind.Loyalty) shouldBe 3
        }
        assertEquals(setOf(Subtype("Ox"), Subtype("Nightmare")), subtypesOf(calf))
        assertEquals(bob.id, state.objOrThrow(card(calf)).owner)
    }

    // CR 102.3: every opponent's hand and graveyard, not Alice's; CR 607.2a: those cards too are exiled with it
    @Test
    fun orrinEmptiesHandsAndGraveyards() = scenario(players = 3) {
        libraries()
        alice.battlefield(orrin, counters = listOf(CounterKind.Loyalty to 11))
        alice.hand("Plains")
        alice.graveyard(ogre)
        bob.hand(calf, "Island")
        bob.graveyard(unmaking)
        carol.hand(votary)
        carol.graveyard(behemoth)
        alice.activates(orrin, ability = 2)
        playOut()
        expect {
            alice.hand has "Plains"
            alice.graveyard has ogre
            bob.exile.names.toSet() shouldBe setOf(calf, "Island", unmaking)
            carol.exile.names.toSet() shouldBe setOf(votary, behemoth)
            listOf(bob, carol).map { it.hand.size + it.graveyard.size } shouldBe listOf(0, 0)
            orrin.counters(CounterKind.Loyalty) shouldBe 1
        }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        alice.activates(orrin, ability = 1, x = 1)
        playOut(votary)
        expect {
            votary.controller shouldBe alice.id
            // CR 704.5i
            alice.graveyard has orrin
        }
    }

    // ---- Coffer of Calamities

    // CR 406.3, 406.3a: nobody may look at the cards, which have no types; CR 110.2a, 110.4: turned up, each permanent card enters under its owner's
    // control, a land too, and the instant stays in exile, face up
    @Test
    fun cofferGivesEachPlayerTheirPermanentCards() = scenario(players = 3) {
        libraries()
        alice.battlefield(coffer, *Array(7) { "Plains" })
        alice.library(calf)
        bob.library("Island")
        carol.library(salve)
        alice.activates(coffer, ability = 0)
        playOut()
        listOf(calf, "Island", salve).map { card(it, zone = Zone.Exile) }.forEach { id ->
            assertTrue(state.objOrThrow(id).faceDown)
            players.forEach { assertFalse(id in Host.visible(state, it.id), "${it.id} can't look at $id") }
            assertTrue(view()[id]?.characteristics?.types.isNullOrEmpty())
        }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        alice.activates(coffer, ability = 1)
        playOut()
        expect {
            alice.graveyard has coffer
            calf.controller shouldBe alice.id
            "Island".controller shouldBe bob.id
            carol.exile.names shouldBe listOf(salve)
            listOf(alice, bob).map { it.exile.size } shouldBe listOf(0, 0)
        }
        assertFalse(state.objOrThrow(card(calf)).faceDown)
        val left = card(salve)
        assertFalse(state.objOrThrow(left).faceDown)
        players.forEach { assertTrue(left in Host.visible(state, it.id)) }
    }

    // CR 607.2a: the cards of each of its activations, not those exiled with another Casket; a player with no library exiles nothing; CR 603.6a: a
    // permanent's enters ability is its owner's here
    @Test
    fun cofferRemembersEveryRoundOfItsOwn() = scenario(players = 3) {
        alice.battlefield(coffer, casket)
        alice.library(calf, ogre, behemoth)
        bob.library(alderman, "Island", votary)
        repeat(2) {
            alice.activatesWithoutCosts(coffer, ability = 0)
            playOut()
        }
        alice.activatesWithoutCosts(casket, ability = 0)
        playOut()
        expect {
            listOf(alice, bob, carol).map { it.exile.size } shouldBe listOf(3, 3, 0)
        }
        alice.activatesWithoutCosts(coffer, ability = 1)
        playOut()
        expect {
            listOf(calf, ogre).map { it.controller } shouldBe listOf(alice.id, alice.id)
            listOf(alderman, "Island").map { it.controller } shouldBe listOf(bob.id, bob.id)
            behemoth.zone shouldBe Zone.Exile
            votary.zone shouldBe Zone.Exile
            alice.life shouldBe 20
            bob.life shouldBe 22
        }
        listOf(behemoth, votary).forEach { assertTrue(state.objOrThrow(card(it)).faceDown) }
    }

    // CR 712.8a, 712.11, 712.14: a double-faced card is what its front face says once it is turned up, and enters with that face up; with a sorcery on
    // the front it is no permanent card, whatever its back is
    @Test
    fun cofferAndDoubleFacedCards() = scenario(players = 3) {
        alice.battlefield(coffer)
        alice.library(herald)
        bob.library(pathVerdict)
        carol.library(wayfarer)
        alice.activatesWithoutCosts(coffer, ability = 0)
        playOut()
        listOf(herald, pathVerdict, wayfarer).forEach { assertTrue(view()[card(it)]?.characteristics?.types.isNullOrEmpty()) }
        alice.activatesWithoutCosts(coffer, ability = 1)
        playOut()
        expect {
            card(herald).zone shouldBe Zone.Battlefield
            card(herald).power shouldBe 2
            card(herald).controller shouldBe alice.id
            card(pathVerdict).zone shouldBe Zone.Exile
            card(wayfarer).types shouldBe listOf(CardType.Creature)
            card(wayfarer).controller shouldBe carol.id
        }
        assertFalse(state.objOrThrow(card(pathVerdict)).faceDown)
    }

    // CR 303.4f: the Aura's owner, who puts it onto the battlefield, chooses what it enchants: a creature already there, not the one entering with it
    @Test
    fun cofferLetsTheAurasOwnerChoose() = scenario(players = 3) {
        alice.battlefield(coffer)
        bob.battlefield(ogre)
        carol.battlefield(votary)
        alice.library(calf)
        carol.library(laurel)
        alice.activatesWithoutCosts(coffer, ability = 0)
        playOut()
        alice.activatesWithoutCosts(coffer, ability = 1)
        resolve()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(carol.id, choice.player)
        assertEquals(setOf(card(ogre), card(votary)), choice.options.toSet())
        carol.chooses(ogre)
        playOut()
        expect {
            laurel.controller shouldBe carol.id
            ogre.power shouldBe 5
            calf.controller shouldBe alice.id
        }
    }

    // CR 303.4g: with nothing it could enchant yet, the Aura stays in exile, turned face up
    @Test
    fun cofferLeavesAnAuraWithNothingToEnchant() = scenario(players = 3) {
        alice.battlefield(coffer)
        alice.library(calf)
        carol.library(laurel)
        alice.activatesWithoutCosts(coffer, ability = 0)
        playOut()
        alice.activatesWithoutCosts(coffer, ability = 1)
        playOut()
        expect {
            calf.zone shouldBe Zone.Battlefield
            laurel.zone shouldBe Zone.Exile
        }
        assertFalse(state.objOrThrow(card(laurel)).faceDown)
    }

    // CR 400.7: a Coffer that left and came back is a new object: the cards exiled with the old one stay exiled face down
    @Test
    fun cofferThatReturnedKnowsNoCards() = scenario(players = 3) {
        alice.battlefield(coffer)
        alice.library(calf)
        bob.library(ogre)
        alice.activatesWithoutCosts(coffer, ability = 0)
        playOut()
        move(coffer, Zone.Hand)
        move(coffer, Zone.Battlefield)
        alice.activatesWithoutCosts(coffer, ability = 1)
        playOut()
        listOf(calf, ogre).forEach {
            assertEquals(Zone.Exile, state.objOrThrow(card(it)).zone)
            assertTrue(state.objOrThrow(card(it)).faceDown)
        }
    }

    // ---- Hound of the Nether Gate

    // CR 608.2c, 400.3: it is exiled first, so it doesn't return; every player's creature cards go to their owners' hands, other cards stay
    @Test
    fun houndReturnsEveryPlayersCreatures() = scenario(players = 3) {
        alice.battlefield(hound)
        alice.hand(unmaking)
        alice.graveyard(calf, salve)
        bob.graveyard(ogre, behemoth)
        carol.graveyard(votary, "Island")
        alice.castsWithoutCosts(unmaking, target = hound)
        playOut()
        expect {
            alice.exile has hound
            alice.hand.names shouldBe listOf(calf)
            alice.graveyard.names.toSet() shouldBe setOf(salve, unmaking)
            bob.hand.names.toSet() shouldBe setOf(ogre, behemoth)
            carol.hand.names shouldBe listOf(votary)
            carol.graveyard.names shouldBe listOf("Island")
        }
    }

    // CR 113.6, 608.2c: once it is dead, graveyard cards can be targeted again; exiled in response, it can't be exiled by its trigger, and the
    // creature cards return all the same
    @Test
    fun houndGoneInResponse() = scenario(players = 3) {
        alice.battlefield(hound)
        alice.hand(unmaking)
        bob.hand(sweeping)
        carol.graveyard(votary)
        alice.castsWithoutCosts(unmaking, target = hound)
        allPass()
        assertEquals(1, state.stack.size)
        bob.castsWithoutCosts(sweeping, target = hound)
        playOut()
        expect {
            alice.exile has hound
            carol.hand has votary
            stack.isEmpty()
        }
    }

    // ---- Gift of the Long Siege

    // CR 608.2d, 613.1b: Alice picks Carol; from then on "your upkeep" is Carol's and her opponents get the Soldiers
    @Test
    fun giftWorksForTheOpponentsOfItsNewController() = scenario(players = 3) {
        libraries()
        alice.hand(gift)
        alice.castsWithoutCosts(gift)
        playOut()
        val choice = decision<Decision.ChoosePlayer>()
        assertEquals(alice.id, choice.player)
        assertFalse(alice.id in choice.options)
        answer(Answer.Player(carol.id))
        expect { gift.controller shouldBe carol.id }
        advanceTo(TurnStep.Draw, turn = 2)
        assertEquals(0, tokens(SOLDIER).size)
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut()
        fun soldiers() = players.map { p -> tokens(SOLDIER).count { state.objOrThrow(it).controller == p.id } }
        assertEquals(listOf(1, 1, 0), soldiers())
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        assertEquals(listOf(1, 1, 0), soldiers())
    }

    // CR 603.6a, 400.7: it died before its enters ability resolves: nobody gets it
    @Test
    fun giftThatDiedInResponse() = scenario(players = 3) {
        alice.hand(gift, unmaking)
        alice.castsWithoutCosts(gift)
        allPass()
        alice.castsWithoutCosts(unmaking, target = gift)
        allPass()
        playOut()
        if (pending is Decision.ChoosePlayer) answer(Answer.Player(bob.id))
        expect {
            alice.graveyard has gift
            stack.isEmpty()
        }
    }

    // ---- Dorieus of Meletis

    // CR 510.3a, 202.3, 609.4b: 4 life for the Ogre, a creature spell cast at its normal timing with Islands for its red mana
    @Test
    fun dorieusCastsTheCardAfterCombat() = scenario {
        alice.battlefield(dorieus, "Island", "Island", "Island", "Island")
        bob.library(ogre, "Island")
        hits(dorieus)
        expect {
            bob.exile has ogre
            bob.life shouldBe 18
            alice.life shouldBe 24
        }
        assertFalse(ogre in castable(), "a creature spell isn't cast during combat")
        advanceTo(TurnStep.PostcombatMain)
        alice.casts(ogre, way = permitted(ogre))
        playOut()
        expect { ogre.controller shouldBe alice.id }
        assertEquals(bob.id, state.objOrThrow(card(ogre)).owner)
    }

    // CR 611.2a, 514.2: only this turn
    @Test
    fun dorieusPermissionEndsWithTheTurn() = scenario {
        libraries()
        alice.battlefield(dorieus, "Island", "Island", "Island", "Island")
        bob.library(ogre)
        hits(dorieus)
        advanceTo(TurnStep.PostcombatMain)
        assertTrue(ogre in castable())
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertFalse(ogre in castable())
        expect { bob.exile has ogre }
    }

    // CR 603.2, 120.1: the library of the player it damaged; CR 202.3, 305.9: a land's mana value is 0, and a land is never cast
    @Test
    fun dorieusExilesALandOfThePlayerItHit() = scenario(players = 3) {
        libraries()
        alice.battlefield(dorieus)
        carol.library("Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(dorieus, defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) declareNone()
        advanceTo(TurnStep.CombatDamage)
        playOut()
        expect {
            carol.exile has "Island"
            bob.exile.isEmpty()
            alice.life shouldBe 20
            carol.life shouldBe 18
        }
        advanceTo(TurnStep.PostcombatMain)
        assertFalse("Island" in castable())
        assertFails { alice.plays("Island") }
    }

    // ---- Marauder of the Red Sire

    // CR 700.5, 601.2c, 603.3d: alone, its own {B} makes X 1: one creature at most, any player's, itself too
    @Test
    fun marauderAloneTargetsAtMostOne() = scenario {
        alice.hand(marauder)
        bob.battlefield(calf)
        alice.castsWithoutCosts(marauder)
        allPass()
        val d = decision<Decision.Targets>()
        assertEquals(0, d.min)
        assertEquals(1, d.max)
        assertEquals(setOf(target(marauder), target(calf)), d.options.toSet())
        playOut(marauder)
        // CR 702.10b: it can attack this turn
        hits(marauder)
        expect { bob.life shouldBe 18 }
    }

    // CR 601.2c, 603.3d: X counts as the targets are chosen, not again as it resolves; CR 702.13b: a creature sharing no color, not an artifact, can't block
    @Test
    fun marauderCountsDevotionAsItIsPutOnTheStack() = scenario {
        alice.battlefield(shrine, calf, votary)
        alice.hand(marauder)
        bob.battlefield(ogre)
        bob.hand(breaking)
        alice.castsWithoutCosts(marauder)
        allPass()
        assertEquals(3, decision<Decision.Targets>().max)
        answer(Answer.Targets(listOf(target(marauder), target(calf))))
        bob.castsWithoutCosts(breaking, target = shrine)
        playOut()
        expect {
            bob.life shouldBe 20
            alice.graveyard has shrine
            marauder hasKeyword Keyword.Haste
            calf hasKeyword Keyword.Haste
            calf hasKeyword Keyword.Intimidate
            votary lacksKeyword Keyword.Intimidate
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(calf)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(ogre to calf) }
    }

    // CR 115.6: no targets chosen
    @Test
    fun marauderWithNoTargets() = scenario {
        alice.battlefield(calf)
        alice.hand(marauder)
        alice.castsWithoutCosts(marauder)
        allPass()
        answer(Answer.Targets(emptyList()))
        playOut()
        expect {
            stack.isEmpty()
            marauder lacksKeyword Keyword.Haste
            calf lacksKeyword Keyword.Haste
        }
    }

    private companion object {
        const val SOLDIER = "Soldier Token"
    }
}
