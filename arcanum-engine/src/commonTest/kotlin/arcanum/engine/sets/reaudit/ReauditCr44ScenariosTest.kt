package arcanum.engine.sets.reaudit

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.casting.Legality
import arcanum.engine.casting.Snapshot
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.protector
import arcanum.parser.OracleCard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Re-audit CR fixes, batch 44 (from an independent review of the week's fixes), played: a battle changing controller while attacked (CR 506.4), the
 * extra turn of a player who left (CR 800.4m), flash that belongs to one permission (CR 601.3b), morph and disguise in a cast by an effect (CR 702.37c,
 * 702.168b), bestow, copies and hosts that leave the game (CR 707.2, 702.103), who puts tribute's counters (CR 122.6a, 702.104b) and meld cards that
 * are only two cards by now (CR 713.8e). The cards are invented, with real cards' oracle wording.
 */
class ReauditCr44ScenariosTest {
    private val plusOne = CounterKind.PowerToughness(1, 1)
    private val brute = Cards.invent("Ridgeback Brute C44", "{3}{G}", "Creature — Beast", "", "4/4")
    private val bear = Cards.invent("Meadow Bear C44", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Furrow Ox C44", "{2}{G}", "Creature — Ox", "", "2/5")

    private fun Scenario.libraries(count: Int = 12) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun lands(player: ScenarioPlayer, name: String, count: Int) = player.battlefield(*Array(count) { name })
    private fun Scenario.castsOf(name: String, player: ScenarioPlayer): List<CastWay> =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().filter { it.card == card(name) }.map { it.way }
    private fun Scenario.permanent(name: String) = state.battlefield.mapNotNull { state.obj(it) }.single { o -> o.definition.faces.first().name == name }
    private fun Scenario.tappedLands(player: ScenarioPlayer) = state.battlefield.mapNotNull { state.obj(it) }
        .count { it.controller == player.id && it.tapped && CardType.Land in it.definition.faces[it.face].types }

    // ---- 1. A battle changing controller while attacked

    private val siege = Cards.inventFaces("Normal", OracleCard("Siege of the Amber Pass C44", "{2}{R}", "Battle — Siege", "", defense = "6"))
    private val seize = Cards.invent("Sudden Coup C44", "{2}{R}", "Instant", "Gain control of target permanent until end of turn. Untap it.")

    // CR 506.4, 506.4c: Carol gains control of the Siege Alice attacks; Bob, still an opponent of its controller, goes on protecting it. It is removed
    // from combat all the same, and the unblocked attacker deals no damage
    @Test
    fun aBattleChangingControllerIsRemovedFromCombat() = scenario(players = 3) {
        libraries()
        alice.battlefield(brute)
        alice.hand(siege)
        carol.hand(seize)
        alice.castsWithoutCosts(siege)
        playOut()
        if (pending is Decision.ChoosePlayer) alice.answers(Answer.Player(bob.id))
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(brute, defender = siege)
        carol.castsWithoutCosts(seize, target = siege)
        playOut()
        expect { siege.controller shouldBe carol.id }
        assertEquals(bob.id, state.objOrThrow(card(siege)).protector)
        assertTrue(state.combat!!.attackers.single().targetRemoved)
        advanceTo(TurnStep.PostcombatMain)
        expect { siege.counters(CounterKind.Defense) shouldBe 6 }
    }

    // CR 508.5, 310.9d: while nobody takes it, the attack on it goes on (right before the fix too)
    @Test
    fun anAttackedBattleTakesItsDamage() = scenario(players = 3) {
        libraries()
        alice.battlefield(brute)
        alice.hand(siege)
        alice.castsWithoutCosts(siege)
        playOut()
        if (pending is Decision.ChoosePlayer) alice.answers(Answer.Player(bob.id))
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(brute, defender = siege)
        advanceTo(TurnStep.PostcombatMain)
        expect { siege.counters(CounterKind.Defense) shouldBe 2 }
    }

    // ---- 2. The extra turn of a player who left

    private val gloom = Cards.invent("Lingering Gloom C44", "{2}{B}", "Sorcery", "Until your next turn, creatures your opponents control get -2/-0.")
    private val moment = Cards.invent("Borrowed Moment C44", "{1}{U}", "Instant", "Take an extra turn after this one.")

    // CR 800.4m, 500.7: Bob's extra turn would have begun right after Carol's: his effect "until your next turn" ends then, though his seat comes
    // only after Alice's turn
    @Test
    fun effectsEndAsTheExtraTurnOfAPlayerWhoLeftWouldHaveBegun() = scenario(players = 3) {
        libraries()
        alice.battlefield(brute)
        bob.hand(gloom, moment)
        turn(2, active = bob)
        bob.castsWithoutCosts(gloom)
        playOut()
        expect { brute.power shouldBe 2 }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertEquals(carol.id, state.turn.active)
        bob.castsWithoutCosts(moment)
        playOut()
        perform(Input.Concede(bob.id))
        expect { brute.power shouldBe 2 }
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertEquals(alice.id, state.turn.active)
        expect { brute.power shouldBe 4 }
    }

    // CR 800.4m: without the extra turn it lasts until the turn order passes his seat (right before the fix too)
    @Test
    fun effectsOfAPlayerWhoLeftLastUntilTheirTurnWouldHaveBegun() = scenario(players = 3) {
        libraries()
        alice.battlefield(brute)
        bob.hand(gloom)
        turn(2, active = bob)
        bob.castsWithoutCosts(gloom)
        playOut()
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        perform(Input.Concede(bob.id))
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect { brute.power shouldBe 2 }
        advanceTo(TurnStep.Upkeep, turn = 5)
        assertEquals(carol.id, state.turn.active)
        expect { brute.power shouldBe 4 }
    }

    // ---- 3. Flash that belongs to the free cast

    private val glade = Cards.invent("Verdant Glade C44", "{2}{G}{G}", "Enchantment",
        "Any player may cast creature spells with mana value 3 or less without paying their mana costs and as though they had flash.")
    private val scout = Cards.invent("Cowled Scout C44", "{2}{G}", "Creature — Elf Scout", "Morph {G}", "3/2")
    private val stalker = Cards.invent("Cowled Stalker C44", "{3}{B}{B}", "Creature — Horror", "Morph {2}{B}", "5/4")

    // CR 601.3b, 118.9a: in Alice's end step Bob may cast the Scout for nothing, not for its mana cost nor face down for {3}; and the Stalker, which the
    // Glade doesn't let him cast, not at all
    @Test
    fun onlyTheFreeCastIsAsThoughItHadFlash() = scenario(players = 3) {
        alice.battlefield(glade)
        lands(bob, "Forest", 6)
        bob.hand(scout, stalker)
        turn(2, active = alice, step = TurnStep.End, priority = bob)
        val ways = castsOf(scout, bob)
        assertTrue(ways.isNotEmpty() && ways.all { it.permission != null && it.alternative == null }, "$ways")
        assertEquals(emptyList(), castsOf(stalker, bob))
        bob.casts(scout, way = ways.single())
        playOut()
        expect { scout.zone shouldBe Zone.Battlefield }
        assertEquals(0, tappedLands(bob))
    }

    // CR 307.1, 702.37c: in his own main phase the paid casts are there too (right before the fix too)
    @Test
    fun thePaidCastsKeepTheirOwnTiming() = scenario(players = 3) {
        alice.battlefield(glade)
        lands(bob, "Forest", 6)
        bob.hand(scout)
        turn(2, active = bob)
        val ways = castsOf(scout, bob)
        assertTrue(ways.any { it.permission == null && it.alternative == null } && ways.any { it.alternative != null } && ways.any { it.permission != null }, "$ways")
    }

    // ---- 4. Morph and disguise in a cast by an effect

    private val prophet = Cards.invent("Ember Prophet C44", "{2}{R}{R}", "Creature — Human Shaman",
        "Whenever this creature attacks, exile the top card of your library. You may cast that card.", "3/3")
    private val sentry = Cards.invent("Cowled Sentry C44", "{4}{G}", "Creature — Elf Detective", "Disguise {2}{G}", "5/5")
    private val cavern = Cards.invent("Shrouded Cavern C44", null, "Land", "{T}: Add {C}.\nMorph {2}")
    private val hush = Cards.invent("Hush of the Wilds C44", "{2}{W}", "Enchantment", "Your opponents can't cast creature spells.")

    private fun Scenario.prophetAttacks(top: String, count: Int = 3, options: List<String> = listOf("Morph", "Disguise")) {
        alice.battlefield(prophet)
        lands(alice, "Mountain", count)
        alice.library(top, "Island", "Island", "Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(prophet, defender = "bob")
        playOut(options = options)
    }

    // CR 702.37c, 608.2g, 601.2b: with three lands the Stalker can't be cast for {3}{B}{B}, but face down for {3}
    @Test
    fun aMorphCardAnEffectLetsYouCastMayBeCastFaceDown() = scenario(players = 3) {
        prophetAttacks(stalker)
        val o = permanent(stalker)
        assertTrue(o.faceDown)
        assertEquals(2, view()[o.id]?.power)
        assertEquals(3, tappedLands(alice))
        assertFalse(o.id in arcanum.engine.Host.visible(state, bob.id), "Bob may not look at it (CR 708.5)")
    }

    // CR 702.168b: disguise alike, with ward {2}
    @Test
    fun aDisguiseCardAnEffectLetsYouCastMayBeCastFaceDown() = scenario(players = 3) {
        prophetAttacks(sentry)
        val o = permanent(sentry)
        assertTrue(o.faceDown)
        assertTrue(view()[o.id]?.characteristics?.hasKeyword(Keyword.Ward.Kind) == true || view()[o.id]?.characteristics?.abilities.orEmpty().any { it.ability is Keyword.Ward })
        assertEquals(3, tappedLands(alice))
    }

    // CR 702.37c, 305.9: a land card with morph is cast face down too, though it can't be cast as a land
    @Test
    fun aLandWithMorphIsCastFaceDown() = scenario {
        prophetAttacks(cavern)
        assertTrue(permanent(cavern).faceDown)
    }

    // CR 601.2b: when both can be paid the caster says which
    @Test
    fun theCasterChoosesBetweenTheManaCostAndMorph() = scenario {
        alice.battlefield("Swamp", "Swamp")
        prophetAttacks(stalker, count = 3, options = emptyList())
        val asked = pending as? Decision.ChooseOption ?: fail("Alice says what she pays: $pending")
        assertEquals(alice.id, asked.player)
        assertEquals(listOf("Pay its mana cost {3}{B}{B}", "Morph {3}, face down"), asked.options)
        alice.answers(Answer.Option(asked.options.first()))
        playOut()
        assertFalse(permanent(stalker).faceDown)
    }

    // CR 702.37c, 101.2: cast face down it is a creature spell, which Bob's enchantment prohibits
    @Test
    fun aProhibitionOfCreatureSpellsStopsTheFaceDownCast() = scenario {
        bob.battlefield(hush)
        prophetAttacks(cavern)
        expect { alice.exile has cavern }
    }

    // ---- 5 and 6. Bestow

    private val courser = Cards.invent("Dawnmane Courser C44", "{2}{W}", "Enchantment Creature — Horse", """
        Bestow {3}{W} (If you cast this card for its bestow cost, it's an Aura spell with enchant creature. It becomes a creature again if it's not attached to a creature.)
        Enchanted creature gets +3/+3.
    """, "3/3")
    private val mimic = Cards.invent("Glass Mimic C44", "{2}{U}", "Enchantment", "You may have this enchantment enter as a copy of any enchantment on the battlefield.")
    private val wardedBear = Cards.invent("Tide-Warded Bear C44", "{1}{G}", "Creature — Bear", "Protection from blue", "2/2")
    private val verdict = Cards.invent("Final Verdict C44", "{4}{B}{B}", "Sorcery", "Target player loses the game. Then each opponent sacrifices a creature.")
    private val fold = Cards.invent("Fold Aside C44", "{1}{U}", "Instant", "Target nonland permanent phases out.")
    private val pasture = Cards.invent("Quiet Pasture C44", "{1}{W}", "Enchantment", "At the beginning of your upkeep, if you control a creature, you gain 1 life.")

    private fun Scenario.keyworded(name: String, kind: arcanum.api.KeywordKind): CastWay = CastWay(alternative = view()[card(name)]!!.characteristics!!.abilities.first { inst ->
        (inst.ability as? Ability.Static)?.mechanics?.any { it is Mechanic.AlternativeCost && it.keyword == kind } == true
    }.origin)

    // CR 707.2, 702.103b, 303.4f: the bestow change isn't copied: the copy is no Aura as it enters, so nothing is chosen for it to enchant
    @Test
    fun aCopyOfABestowedAuraEntersUnattached() = scenario {
        alice.battlefield(bear, ox, "Plains", "Plains", "Plains", "Plains")
        alice.hand(courser, mimic)
        alice.casts(courser, target = bear, way = keyworded(courser, Keyword.Bestow.Kind))
        playOut()
        alice.castsWithoutCosts(mimic)
        val from = state.log.size
        playOut(courser)
        assertEquals(null, pending)
        val copy = permanent(mimic)
        assertEquals(null, copy.attachedTo)
        assertEquals(3, view()[copy.id]?.power)
        assertTrue(state.log.drop(from).none { it.change is arcanum.engine.change.Change.Attached }, "it was never attached")
    }

    // CR 303.4g doesn't apply either: with no creature a blue Aura could enchant, the Mimic enters as a 3/3 creature
    @Test
    fun aCopyOfABestowedAuraEntersWithNothingToEnchant() = scenario {
        alice.battlefield(wardedBear, "Plains", "Plains", "Plains", "Plains")
        alice.hand(courser, mimic)
        alice.casts(courser, target = wardedBear, way = keyworded(courser, Keyword.Bestow.Kind))
        playOut()
        alice.castsWithoutCosts(mimic)
        playOut(courser)
        assertEquals(3, view()[permanent(mimic).id]?.power)
    }

    private fun Scenario.bobBestowsOn(host: String) {
        turn(1, active = bob)
        lands(bob, "Plains", 4)
        bob.hand(courser)
        bob.casts(courser, target = host, way = keyworded(courser, Keyword.Bestow.Kind))
        playOut()
    }

    // CR 702.103f, 701.3d, 800.4a: Carol loses, and her Ox leaves the game: the Courser on it is a creature at once, the one Bob sacrifices
    @Test
    fun aBestowedAuraIsACreatureAsItsHostLeavesTheGame() = scenario(players = 3) {
        libraries()
        carol.battlefield(ox)
        alice.hand(verdict)
        bobBestowsOn(ox)
        alice.castsWithoutCosts(verdict, target = "carol")
        playOut(courser)
        expect { bob.graveyard has courser }
    }

    // CR 702.103g, 702.26i: phased out by itself as the Ox leaves the game, it phases in unattached and is a creature before the upkeep begins
    @Test
    fun aBestowedAuraThatPhasesInUnattachedIsACreature() = scenario(players = 3) {
        libraries()
        carol.battlefield(ox)
        bob.battlefield(pasture)
        alice.hand(fold)
        bobBestowsOn(ox)
        alice.castsWithoutCosts(fold, target = courser)
        playOut()
        perform(Input.Concede(carol.id))
        advanceTo(TurnStep.Draw, turn = 3)
        assertEquals(bob.id, state.turn.active)
        expect { bob.life shouldBe 21 }
    }

    // ---- 7. "You may cast them as though they had flash", bestowed or prototyped

    private val regent = Cards.invent("Vexa, Ember Regent C44", "{2}{U}{B}{B}", "Legendary Creature — Human Noble", """
        When Vexa enters, target opponent exiles a nontoken creature they control, then they exile a nonland card from their graveyard.
        During your turn, you may cast cards exiled with Vexa and you may cast them as though they had flash. Mana of any type can be spent to cast those spells.
    """, "4/4")
    private val hulk = Cards.invent("Clockwork Hulk C44", "{7}", "Artifact Creature — Construct", "Prototype {1}{B}{B} — 3/3\nTrample", "6/6")

    private fun Scenario.regentExiles(name: String) {
        libraries()
        alice.battlefield(bear)
        lands(alice, "Island", 4)
        alice.hand(regent)
        bob.battlefield(name)
        alice.castsWithoutCosts(regent)
        playOut("bob", name)
        expect { bob.exile has name }
        advanceTo(TurnStep.BeginningOfCombat)
    }

    // CR 702.103d, 601.3b: the effect names the card, whatever spell is made of it: bestowed in combat
    @Test
    fun aCardGivenFlashIsCastBestowed() = scenario(players = 3) {
        regentExiles(courser)
        val way = castsOf(courser, alice).firstOrNull { it.alternative != null } ?: fail("not bestowed: ${castsOf(courser, alice)}")
        alice.casts(courser, target = bear, way = way)
        playOut()
        expect { bear.power shouldBe 5 }
    }

    // CR 719.3, 601.3b: and prototyped, with four lands
    @Test
    fun aCardGivenFlashIsCastPrototyped() = scenario(players = 3) {
        regentExiles(hulk)
        val way = castsOf(hulk, alice).firstOrNull { it.alternative != null } ?: fail("not prototyped: ${castsOf(hulk, alice)}")
        alice.casts(hulk, way = way)
        playOut()
        assertEquals(3, view()[permanent(hulk).id]?.power)
        assertEquals(3, tappedLands(alice))
    }

    // ---- 8 and 9. Tribute's counters

    private val giant = Cards.invent("Thornmaw Giant C44", "{4}{R}", "Creature — Giant", """
        Tribute 2 (As this creature enters, an opponent of your choice may put two +1/+1 counters on it.)
        When this creature enters, if tribute wasn't paid, it deals 4 damage to target creature an opponent controls.
    """, "4/4")
    private val chronicler = Cards.invent("Growth Chronicler C44", "{2}{G}", "Creature — Elf Druid",
        "Whenever you put one or more +1/+1 counters on a creature you control, draw a card.", "2/2")
    private val spring = Cards.invent("Wellspring Rite C44", "{1}{W}", "Enchantment", "Whenever you put one or more +1/+1 counters on a creature, you gain 1 life.")
    private val stillness = Cards.invent("Grave Stillness C44", "{3}{W}", "Enchantment", "Counters can't be put on artifacts, creatures, enchantments, or lands.")
    private val twinning = Cards.invent("Twinning Rite C44", "{2}{U}", "Instant", "Create a token that's a copy of target creature you control.")

    private fun Scenario.bobPaysTribute(vararg picks: String) {
        playOut(*picks)
        alice.answers(Answer.Player(bob.id))
        assertEquals(bob.id, (pending as? Decision.May ?: fail("Bob may pay tribute: $pending")).player)
        bob.answers(Answer.YesNo(true))
        playOut(*picks)
    }

    // CR 122.6a, 702.104a: Bob puts the counters: his "whenever you put" triggers, Alice's and Carol's don't
    @Test
    fun theOpponentWhoPaysTributePutsTheCounters() = scenario(players = 3) {
        libraries()
        alice.battlefield(chronicler, spring)
        bob.battlefield(spring)
        carol.battlefield(spring)
        alice.hand(giant)
        alice.castsWithoutCosts(giant)
        bobPaysTribute()
        expect {
            giant.counters(plusOne) shouldBe 2
            alice.hand.size shouldBe 0
            alice.life shouldBe 20
            bob.life shouldBe 21
            carol.life shouldBe 20
        }
    }

    // CR 122.6a, 111.2: on a token too
    @Test
    fun theOpponentPutsTributesCountersOnAToken() = scenario(players = 3) {
        libraries()
        alice.battlefield(giant, spring)
        bob.battlefield(spring)
        alice.hand(twinning)
        alice.castsWithoutCosts(twinning, target = giant)
        bobPaysTribute()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 21
        }
    }

    // CR 702.104b: Bob says yes, but no counters can be put: tribute wasn't paid
    @Test
    fun tributeIsntPaidWhenNoCountersCanBePut() = scenario(players = 3) {
        libraries()
        carol.battlefield(stillness)
        bob.battlefield(ox)
        alice.hand(giant)
        alice.castsWithoutCosts(giant)
        bobPaysTribute(ox)
        expect { giant.counters(plusOne) shouldBe 0 }
        assertEquals(4, state.objOrThrow(card(ox)).damage)
    }

    // CR 702.104b: nor on a token
    @Test
    fun tributeIsntPaidForATokenWhenNoCountersCanBePut() = scenario(players = 3) {
        libraries()
        alice.battlefield(giant)
        carol.battlefield(stillness)
        bob.battlefield(ox)
        alice.hand(twinning)
        alice.castsWithoutCosts(twinning, target = giant)
        bobPaysTribute(giant, ox)
        assertEquals(4, state.objOrThrow(card(ox)).damage)
    }

    // ---- 10. Two meld cards that merely lie together

    private val forge = Cards.inventFaces("Meld:Brass Heart C44",
        face("Brass Hall C44", null, "Artifact Land", """
            {T}: Add {C}.
            {3}{R}{R}, {T}: If you both own and control this land and a creature named Brass Heart C44, exile them, then meld them into Brasswork Colossus C44.
        """.trimIndent(), null, null, null),
        face("Brasswork Colossus C44", null, "Legendary Artifact Creature — Construct", "Trample", "7/4", null, "R"))
    private val heart = Cards.inventFaces("Meld:Brass Hall C44",
        face("Brass Heart C44", "{2}{R}", "Artifact Creature — Construct", "Haste\n(Melds with Brass Hall C44.)", "3/3", null, null),
        face("Brasswork Colossus C44", null, "Legendary Artifact Creature — Construct", "Trample", "7/4", null, "R"))
    private val worker = Cards.invent("Brass Laborer C44", "{3}", "Artifact Creature — Construct",
        "{T}: Reveal any number of artifact cards in your hand. Add {C}{C} for each card revealed this way.", "1/2")
    private val unsummon = Cards.invent("Tidal Recall C44", "{U}", "Instant", "Return target creature to its owner's hand.")
    private val submerge = Cards.invent("Sink Below C44", "{2}{U}", "Instant", "Put target creature on top of its owner's library.")
    private val sift = Cards.invent("Costly Sifting C44", "{3}{U}", "Sorcery",
        "Reveal the top three cards of your library. For each of those cards, put that card into your hand unless any opponent pays 3 life. Then exile the rest.")
    private val tally = Cards.invent("Brass Tally C44", "{3}{W}{W}", "Sorcery", "Destroy all creatures. You gain 1 life for each creature destroyed this way.")

    private fun Scenario.melds() {
        alice.activatesWithoutCosts(forge, ability = 1)
        playOut()
        assertEquals("Brasswork Colossus C44", view()[card(forge)]?.characteristics?.name)
    }

    // CR 713.8e, 713.8: revealed from the hand they are two cards, though they went there as one permanent
    @Test
    fun meldCardsRevealedFromTheHandAreTwoCards() = scenario {
        alice.battlefield(forge, heart, worker)
        bob.hand(unsummon)
        melds()
        bob.castsWithoutCosts(unsummon, target = forge)
        playOut()
        expect { alice.hand.size shouldBe 2 }
        alice.activates(worker)
        val d = pending as? Decision.ChooseObjects ?: fail("Alice chooses what to reveal: $pending")
        alice.answers(Answer.Objects(d.options))
        assertEquals(4, state.player(alice.id).manaPool.size)
    }

    // CR 713.8e, 608.2c: and among the top cards of the library each is paid for by itself
    @Test
    fun meldCardsRevealedFromTheLibraryAreTwoCards() = scenario {
        alice.library("Island", "Island", "Island")
        alice.battlefield(forge, heart)
        alice.hand(sift)
        bob.hand(submerge)
        melds()
        bob.castsWithoutCosts(submerge, target = forge)
        playOut(forge, heart)
        expect { alice.library.size shouldBe 5 }
        alice.castsWithoutCosts(sift)
        playOut(may = true)
        expect {
            bob.life shouldBe 11
            alice.hand.size shouldBe 0
        }
    }

    // CR 713.8e: destroyed together they were one creature (right before the fix too)
    @Test
    fun aMeldedPermanentDestroyedIsOneCreature() = scenario {
        alice.battlefield(forge, heart)
        bob.battlefield(bear)
        alice.hand(tally)
        melds()
        alice.castsWithoutCosts(tally)
        playOut()
        expect { alice.life shouldBe 22 }
    }
}
