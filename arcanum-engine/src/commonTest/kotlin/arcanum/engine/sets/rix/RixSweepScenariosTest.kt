package arcanum.engine.sets.rix

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.EventPattern
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * RIX sweep: siblings of the set's engine and parser fixes. X in a payment a trigger offers (CR 107.3f, 107.3m); an attachment leaving the
 * battlefield with its creature (CR 701.3d); "its" after a target (CR 608.2h); "the exiled cards" across faces and for each object (CR 607.1b,
 * 607.2a, 400.7); "lose all abilities except mana abilities" (CR 605.1a, 605.1b, 613.7, 614.12); "prevent all but N" for each source (CR 615.1a);
 * under whose control a token or card enters (CR 616.1b).
 */
class RixSweepScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val pup = Cards.invent("Mudbank Pup", "{1}{G}", "Creature — Dog", "", "2/2")
    private val ox = Cards.invent("Mudbank Ox", "{2}{G}", "Creature — Ox", "", "2/4")
    private val boar = Cards.invent("Mudbank Boar", "{3}{G}", "Creature — Boar", "", "5/5")
    private val wipe = Cards.invent("Mudslide of Ages", "{2}{W}{W}", "Sorcery", "Destroy all artifacts and creatures.")
    private val slay = Cards.invent("Sinkhole Ambush", "{1}{B}", "Instant", "Destroy target creature.")

    // ---- X in a payment

    private val hydra = Cards.invent("Tollroad Hydra", "{X}{G}", "Creature — Hydra", "When this creature enters, you may pay {X}. If you do, draw X cards.", "2/2")
    private val imp = Cards.invent("Tithing Imp", "{2}{B}", "Creature — Imp", "When this creature enters, you may pay X life. If you do, draw X cards.", "2/2")
    private val digger = Cards.invent("Tithing Digger", "{2}{G}", "Creature — Badger", "When this creature enters, you may sacrifice X lands. If you do, draw X cards.", "2/2")
    private val broker = Cards.invent("Hooded Broker", "{3}{U}", "Creature — Naga",
        "Morph {U}\nWhen this creature is turned face up, you may pay {X}. If you do, draw X cards.", "2/2")
    private val sprite = Cards.invent("Dickering Sprite", "{U}", "Creature — Faerie", """
        When this creature enters, choose one —
        • You may pay {X}. If you do, draw X cards.
        • You gain 3 life.
    """, "1/1")

    private fun Scenario.paysX(x: Int) {
        decision<Decision.May>()
        answer(Answer.YesNo(true))
        decision<Decision.ChooseNumber>()
        answer(Answer.Number(x))
        while (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
    }

    // CR 107.3m: cast with X = 1, its trigger's X is 1 whatever mana there is: {1} for one card
    @Test
    fun aHydraCastForOnePaysOneForOneCard() = scenario {
        alice.battlefield(*Array(5) { "Forest" })
        alice.library("Plains", "Plains", "Plains")
        alice.hand(hydra)
        alice.casts(hydra, x = 1)
        playOut()
        expect {
            alice.hand.size shouldBe 1
            state.battlefield.count { state.obj(it)?.tapped == true } shouldBe 3
        }
    }

    // CR 107.3f, 119.4
    @Test
    fun xLifeIsChosenAsItIsPaid() = scenario(players = 3) {
        alice.library("Plains", "Plains", "Plains")
        alice.hand(imp)
        alice.castsWithoutCosts(imp)
        resolveAll()
        paysX(2)
        resolveAll()
        expect {
            alice.life shouldBe 18
            alice.hand.size shouldBe 2
        }
    }

    // CR 107.3f, 701.21a
    @Test
    fun xLandsAreChosenAsTheyAreSacrificed() = scenario {
        alice.battlefield("Forest", "Swamp", "Island")
        alice.library("Plains", "Plains", "Plains")
        alice.hand(digger)
        alice.castsWithoutCosts(digger)
        resolveAll()
        paysX(2)
        if (pending is Decision.ChooseObjects) alice.chooses("Forest", "Swamp")
        resolveAll()
        expect {
            alice.graveyard.size shouldBe 2
            alice.hand.size shouldBe 2
        }
    }

    // CR 107.3f, 702.37e: no X in the morph cost
    @Test
    fun aCreatureTurnedFaceUpPaysTheXChosenThen() = scenario {
        alice.battlefield(*Array(4) { "Island" })
        alice.battlefield(broker, faceDown = true)
        alice.library("Plains", "Plains", "Plains")
        val id = card(broker)
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().single { it.source == id })
        while (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        resolveAll()
        paysX(3)
        resolveAll()
        expect { alice.hand.size shouldBe 3 }
    }

    // CR 107.3f, 700.2b
    @Test
    fun aModePaysTheXChosenThen() = scenario {
        alice.battlefield("Island", "Island")
        alice.library("Plains", "Plains", "Plains")
        alice.hand(sprite)
        alice.castsWithoutCosts(sprite)
        allPass()
        answer(Answer.Modes(listOf(0)))
        resolveAll()
        paysX(2)
        resolveAll()
        expect { alice.hand.size shouldBe 2 }
    }

    // ---- Becoming unattached

    private val harness = Cards.invent("Mudbank Harness", "{1}", "Artifact — Equipment", """
        Whenever this Equipment becomes unattached from a permanent, you gain 1 life.
        Equip {1}
    """)
    private val groom = Cards.invent("Mudbank Groom", "{1}{W}", "Creature — Human", "Whenever an Equipment becomes unattached from a creature, you gain 1 life.", "1/1")

    // CR 701.3d, 603.10c: Equipment, creature and a watcher leave together: each ability sees it once
    @Test
    fun anEquipmentLeavingWithItsCreatureBecomesUnattachedOnce() = scenario(players = 3) {
        alice.battlefield(harness)
        bob.battlefield(pup)
        carol.battlefield(groom)
        attach(harness, pup)
        alice.hand(wipe)
        alice.castsWithoutCosts(wipe)
        resolveAll()
        expect {
            alice.life shouldBe 21
            carol.life shouldBe 21
            bob.life shouldBe 20
        }
    }

    // ---- "its" after a target

    private val hook = Cards.invent("Bonesetter's Hook", "{2}", "Artifact", "{T}: Destroy target creature. You gain X life, where X is its toughness.")

    // CR 608.2h: the destroyed target's toughness as it last existed, not the artifact's
    @Test
    fun aTargetsNumberIsItsLastKnownOne() = scenario(players = 3) {
        alice.battlefield(hook)
        carol.battlefield(boar, counters = listOf(p1p1 to 1))
        alice.activates(hook, target = boar)
        resolveAll()
        expect { alice.life shouldBe 26 }
    }

    // ---- The exiled cards

    private val archivist = Cards.inventFaces("Transform",
        face("Archivist of Sealed Tides", "{2}{U}", "Creature — Merfolk", """
            When this creature enters, exile the top two cards of your library.
            {0}: Transform this creature.
        """.trimIndent(), "2/2", null, null),
        face("Unsealed Tidewraith", null, "Creature — Spirit", "When this creature dies, return the exiled cards to their owners' hands.", "3/3", null, "U"))

    // CR 607.1b, 607.2a, 712.8: exiled by the front face's ability, returned by the back face's; the other Archivist's cards stay exiled
    @Test
    fun theBackFaceReturnsTheCardsTheFrontFaceExiled() = scenario {
        alice.library("Island", "Forest")
        bob.library("Swamp", "Plains")
        alice.hand(archivist)
        bob.hand(archivist, slay)
        alice.castsWithoutCosts(archivist)
        resolveAll()
        bob.castsWithoutCosts(archivist)
        resolveAll()
        val mine = card(archivist, owner = alice)
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().first { it.source == mine })
        resolveAll()
        bob.castsWithoutCosts(slay, target = "Unsealed Tidewraith")
        resolveAll()
        expect {
            alice.hand has "Island"
            alice.hand has "Forest"
            bob.exile.size shouldBe 2
        }
    }

    // ---- Lose all abilities except mana abilities

    private val sun = Cards.invent("Umber Sun", "{2}{R}", "Enchantment", "All lands lose all abilities except mana abilities.")
    private val grove = Cards.invent("Hidden Umber Grove", null, "Land", """
        As this land enters, you may pay 2 life. If you don't, it enters tapped.
        {T}: Add {C}.
        {T}, Mill a card: Add {C}{C}.
        Whenever you tap this land for mana, add an additional {G}.
        Whenever this land becomes tapped, you lose 1 life.
        {1}, {T}: Draw a card.
    """)
    private val mirror = Cards.invent("Umber Mirage", "{1}{U}", "Sorcery", "Create a token that's a copy of target land.")
    private val blessing = Cards.invent("Umber Blessing", "{1}{G}", "Enchantment — Aura", """
        Enchant land
        Enchanted land has "{T}: You gain 1 life."
    """)

    // CR 605.1a (moving a card from the library isn't a mana ability), 605.1b (a triggered mana ability is one), 613.1f
    @Test
    fun aLandKeepsItsActivatedAndTriggeredManaAbilitiesOnly() = scenario {
        alice.battlefield(sun, grove)
        val kept = view()[card(grove)]!!.characteristics!!.abilities.map { it.ability }
        assertEquals(1, kept.filterIsInstance<Ability.Activated>().size)
        assertEquals(1, kept.filterIsInstance<Ability.Triggered>().size)
        assertEquals(2, kept.size)
        alice.activates(grove)
        resolveAll()
        expect {
            alice.pool.size shouldBe 2
            alice.life shouldBe 20
        }
    }

    // CR 614.12, 614.12a: a land and a token copy of one enter untapped, with no life to pay
    @Test
    fun aLandAndATokenCopyOfItEnterWithoutTheirOwnReplacement() = scenario {
        alice.battlefield(sun)
        alice.hand(grove, mirror)
        alice.plays(grove)
        expect {
            grove.tapped shouldBe false
            alice.life shouldBe 20
        }
        alice.castsWithoutCosts(mirror, target = grove)
        resolveAll()
        assertTrue(pending == null)
        assertEquals(listOf(false, false), state.battlefield.filter { state.obj(it)!!.definition.faces[0].name == grove }.map { state.obj(it)!!.tapped })
    }

    // CR 613.7: an ability granted by an effect with a later timestamp stays; one granted before is lost
    @Test
    fun anAbilityGrantedAfterwardsStays() = listOf(true, false).forEach { after -> scenario {
        alice.battlefield("Forest")
        if (after) alice.battlefield(sun)
        alice.battlefield(blessing)
        attach(blessing, "Forest")
        if (!after) alice.battlefield(sun)
        assertEquals(if (after) 2 else 1, view()[card("Forest")]!!.characteristics!!.abilities.size)
    } }

    // ---- Prevent all but N

    private val aegis = Cards.invent("Mudbrick Aegis", "{2}{W}", "Enchantment", "If a source would deal damage to you, prevent all but 1 of that damage.")
    private val quake = Cards.invent("Mudbank Quake", "{2}{R}", "Sorcery", "Mudbank Quake deals 3 damage to each player.")
    private val leech = Cards.invent("Mudbank Leech", "{2}{B}", "Creature — Leech", "Lifelink", "4/4")

    // CR 615.1a, 510.2, 702.15b: 1 from each attacker at once, and lifelink gains only what is dealt
    @Test
    fun eachSourceDealsOneAndLifelinkGainsOne() = scenario {
        alice.battlefield(leech, boar)
        bob.battlefield(aegis)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(leech, boar)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 18
            alice.life shouldBe 21
        }
    }

    // CR 616.1e, f, 615.1a: two of them: the second prevents all but 1 of the 1 left, nothing; the other players take it all (3 players)
    @Test
    fun aSecondShieldPreventsNothingMore() = scenario(players = 3) {
        bob.battlefield(aegis, aegis)
        alice.hand(quake)
        alice.castsWithoutCosts(quake)
        playOut()
        while (pending != null) { answer((pending as Decision.ChooseOption).let { Answer.Option(it.options.first()) }); playOut() }
        expect {
            alice.life shouldBe 17
            bob.life shouldBe 19
            carol.life shouldBe 17
        }
    }

    // ---- Under whose control

    private val cutter = Cards.invent("Sly Netcutter", "{3}{U}", "Creature — Human Pirate", """
        When this creature enters, each token that would be created under an opponent's control this turn is created under your control instead.
    """, "2/2")
    private val litter = Cards.invent("Mudbank Litter", "{1}{G}", "Sorcery", "Create two 1/1 green Frog creature tokens.")
    private val frogling = Cards.invent("Mudbank Frogling", "{G}", "Sorcery", "Create a 1/1 green Frog creature token.")
    private val hoard = Cards.invent("Mudbank Hoard", "{1}{R}", "Sorcery", "Create a Treasure token.")
    private val mentor = Cards.invent("Mudbank Mentor", "{2}{G}", "Enchantment", "Creatures you control enter with an additional +1/+1 counter on them.")
    private val tally = Cards.invent("Mudbank Tally", "{1}{W}", "Enchantment", "Whenever you create a token, you gain 1 life.")
    private val sampler = Cards.invent("Mudbank Sampler", "{2}", "Artifact", "If you would create a Clue, Food, or Treasure token, instead create one of each.")
    private val surplus = Cards.invent("Mudbank Surplus", "{1}{R}", "Enchantment",
        "If you would create one or more Treasure tokens, instead create those tokens plus an additional Treasure token.")

    // CR 616.1b, f, 614.12: the tokens enter under Alice's control, so her "creatures you control enter with" applies and Bob's doesn't; Bob creates
    // them (CR 111.2), so his "whenever you create a token" triggers for each
    @Test
    fun theControllersEntersWithAppliesAndTheCreatorCreates() = scenario(players = 3) {
        alice.battlefield(mentor, tally)
        bob.battlefield(mentor, mentor, tally)
        alice.hand(cutter)
        bob.hand(litter)
        alice.castsWithoutCosts(cutter)
        resolveAll()
        bob.castsWithoutCosts(litter)
        resolveAll()
        val frogs = tokens("Frog Token")
        assertEquals(2, frogs.size)
        assertTrue(frogs.all { view()[it]?.controller == alice.id && state.obj(it)!!.counters.single().count == 1 })
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 22
        }
    }

    // CR 111.2, 614.1a, 616.1b: Bob is still the one who would create the Treasure: his replacement adds one, and both are Alice's
    @Test
    fun theCreatorsYouWouldCreateStillApplies() = scenario(players = 3) {
        bob.battlefield(surplus)
        alice.hand(cutter)
        bob.hand(hoard)
        alice.castsWithoutCosts(cutter)
        resolveAll()
        bob.castsWithoutCosts(hoard)
        resolveAll()
        assertEquals(listOf(alice.id, alice.id), tokens("Treasure Token").map { view()[it]?.controller })
    }

    // CR 111.2, 614.1a, 616.1b: the same for one that creates other tokens instead: Bob's Treasure becomes one of each, all Alice's; her own "you
    // would create" doesn't apply to what Bob creates
    @Test
    fun theCreatorsCreateInsteadAppliesAndTheControllersDoesnt() = scenario(players = 3) {
        alice.battlefield(surplus)
        bob.battlefield(sampler)
        alice.hand(cutter)
        bob.hand(hoard)
        alice.castsWithoutCosts(cutter)
        resolveAll()
        bob.castsWithoutCosts(hoard)
        resolveAll()
        listOf("Clue Token", "Food Token", "Treasure Token").forEach { name -> assertEquals(listOf(alice.id), tokens(name).map { view()[it]?.controller }, name) }
    }

    // CR 616.1b, f, 614.5: Alice's and Carol's both apply to Bob's token, each once: whoever's is applied last controls it. Carol's own tokens
    // go to Alice, Alice's to Carol
    @Test
    fun twoControlReplacementsEachApplyOnce() = scenario(players = 3) {
        alice.hand(cutter)
        carol.hand(cutter, hoard)
        bob.hand(litter)
        alice.castsWithoutCosts(cutter)
        resolveAll()
        carol.castsWithoutCosts(cutter)
        resolveAll()
        carol.castsWithoutCosts(hoard)
        playOut()
        assertEquals(listOf(carol.id), tokens("Treasure Token").map { view()[it]?.controller }, "to Alice, then an opponent of Carol's: back to Carol")
        // Bob, under whose control they would be created, chooses which applies first: Alice's, so Carol's applies last
        bob.castsWithoutCosts(litter)
        playOut()
        bobAppliesFirst(alice)
        assertEquals(listOf(carol.id, carol.id), tokens("Frog Token").map { view()[it]?.controller })
    }

    private fun Scenario.bobAppliesFirst(player: ScenarioPlayer) {
        val d = decision<Decision.ChooseReplacement>()
        assertEquals(bob.id, d.player)
        assertEquals(2, d.options.size)
        answer(Answer.Replacement(d.options.single { state.effects.values.any { e -> e.source == it.source && e.controller == player.id } ||
            it.source?.let { s -> view()[s]?.controller } == player.id }.index))
        playOut()
    }

    private val creatures = ObjectFilter.Type(CardType.Creature)
    private fun entersUnderYours() = Mechanic.Replacement(
        EventPattern.ZoneChange(ObjectFilter.And(listOf(creatures, ObjectFilter.ControlledBy(PlayerFilter.Opponent))), to = Zone.Battlefield),
        modify = listOf(Modification.EntersUnderControlOf(Players.You)))

    // CR 616.1b, f, 614.12: the same for a creature card and a creature token entering ("If a creature would enter under an opponent's control this
    // turn, it enters under your control instead"): only its new controller's "creatures you control enter with" applies
    @Test
    fun aCreatureEnteringUnderAnothersControlGetsThatPlayersCounters() = scenario(players = 3) {
        alice.battlefield(mentor)
        bob.battlefield(mentor, mentor)
        effect(alice, entersUnderYours())
        bob.hand(pup, litter)
        bob.castsWithoutCosts(pup)
        resolveAll()
        bob.castsWithoutCosts(litter)
        resolveAll()
        val entered = tokens("Frog Token") + card(pup)
        assertEquals(3, entered.size)
        assertTrue(entered.all { view()[it]?.controller == alice.id && state.obj(it)!!.counters.single().count == 1 })
    }

    // CR 616.1b, f: two such effects of different players on a card and on a token: each applies once, so it ends with the same player either way
    @Test
    fun twoSuchEffectsTreatACardAndATokenAlike() = scenario(players = 3) {
        effect(alice, entersUnderYours())
        effect(carol, entersUnderYours())
        carol.hand(pup, litter)
        carol.castsWithoutCosts(pup)
        playOut()
        carol.castsWithoutCosts(litter)
        playOut()
        // Carol's own creature: Alice's applies, then it would enter under an opponent of Carol's, so Carol's does (CR 616.1f)
        val entered = tokens("Frog Token") + card(pup)
        assertEquals(listOf(carol.id, carol.id, carol.id), entered.map { view()[it]?.controller })
    }

    // CR 616.1b: a creature that would enter under Bob's control, a card's and a token's: Bob chooses whose effect applies first, the other's applies last
    @Test
    fun theAffectedPlayerChoosesWhichControlEffectAppliesFirst() = listOf(false, true).forEach { alicesFirst -> scenario(players = 3) {
        alice.battlefield(tally)
        carol.battlefield(mentor)
        effect(alice, entersUnderYours())
        effect(carol, entersUnderYours())
        bob.hand(pup, frogling)
        val last = if (alicesFirst) carol else alice
        listOf(pup, frogling).forEach { spell ->
            bob.castsWithoutCosts(spell)
            playOut()
            val d = decision<Decision.ChooseReplacement>()
            assertEquals(bob.id, d.player)
            // the effects in the order they were made: Alice's, then Carol's
            assertEquals(2, d.options.size)
            answer(Answer.Replacement(d.options[if (alicesFirst) 0 else 1].index))
            playOut()
        }
        assertEquals(listOf(last.id, last.id), (tokens("Frog Token") + card(pup)).map { view()[it]?.controller })
    } }
}
