package arcanum.engine.sets.ths

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ths.ThsPlain.behemoth
import arcanum.engine.sets.ths.ThsPlain.calf
import arcanum.engine.sets.ths.ThsPlain.ogre
import arcanum.engine.sets.ths.ThsPlain.seal
import arcanum.engine.sets.ths.ThsPlain.unmaking
import arcanum.engine.sets.ths.ThsPlain.votary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Chunk 11 of THS: fate counters, cards revealed from a library or a hand, a card stolen and cast with any mana, a power counted in the graveyard,
 * creatures tapped, four Gods with and without enough devotion, and permanents untapped at unusual times. */
class ThsChunk11GodsCountersRevealsAndUntapsScenariosTest {
    private val weavers = Cards.invent("Three Weavers of Doom", "{2}{W}{B}", "Legendary Creature — Human Wizard", """
        {1}, {T}: Put a fate counter on another target creature.
        {W}, {T}: Exile target creature that has a fate counter on it, then return it to the battlefield under its owner's control.
        {B}, {T}: Exile target creature that has a fate counter on it. Its controller draws two cards.
    """, "3/3")
    private val audience = Cards.invent("Audience with the Pantheon", "{1}{G}", "Sorcery",
        "Reveal the top five cards of your library. You may put a creature or enchantment card from among them into your hand. Put the rest into your graveyard.")
    private val whisperer = Cards.invent("Whisperer of the Grave God", "{2}{B}{B}", "Creature — Human Cleric",
        "When this creature enters, target player reveals a number of cards from their hand equal to your devotion to black. You choose one of them. That player discards that card.", "1/3")
    private val theft = Cards.invent("Theft of the Mind", "{3}{U}{B}", "Sorcery",
        "Target opponent reveals their hand. You choose a nonland card from that player's graveyard or hand and exile it. You may cast that card for as long as it remains exiled, and you may spend mana as though it were mana of any color to cast that spell.")
    private val chimera = Cards.invent("Runeheart Chimera", "{1}{U}{R}", "Creature — Chimera", """
        Flying, trample
        Runeheart Chimera's power is equal to the number of instant and sorcery cards in your graveyard.
    """, "*/3")
    private val warden = Cards.invent("Warden of the Shining City", "{3}{W}", "Creature — Human Cleric", "{T}: Tap target creature with power 3 or less.", "1/2")
    private val steed = Cards.invent("Carrion-Fed Steed", "{1}{B}", "Creature — Horse", "Whenever another creature dies, tap this creature.", "2/2")
    private val netcaster = Cards.invent("Leonin Netcaster", "{1}{W}", "Creature — Cat Soldier",
        "When this creature enters, you may tap target creature.", "2/1")
    private val skotaios = Cards.invent("Skotaios, God of the Grave", "{3}{B}", "Legendary Enchantment Creature — God", """
        Indestructible
        As long as your devotion to black is less than five, Skotaios isn't a creature.
        Your opponents can't gain life.
        {1}{B}, Pay 2 life: Draw a card.
    """, "5/7")
    private val phaidros = Cards.invent("Phaidros, God of the Noon", "{3}{W}", "Legendary Enchantment Creature — God", """
        Indestructible
        As long as your devotion to white is less than five, Phaidros isn't a creature.
        Other creatures you control have vigilance.
        {2}{W}{W}: Create a 2/1 white Cleric enchantment creature token.
    """, "5/6")
    private val agrotera = Cards.invent("Agrotera, God of the Chase", "{3}{G}", "Legendary Enchantment Creature — God", """
        Indestructible
        As long as your devotion to green is less than five, Agrotera isn't a creature.
        Other creatures you control have trample.
        {3}{G}: Target creature gets +2/+2 until end of turn.
    """, "6/6")
    private val kaminos = Cards.invent("Kaminos, God of the Anvil", "{3}{R}", "Legendary Enchantment Creature — God", """
        Indestructible
        As long as your devotion to red is less than five, Kaminos isn't a creature.
        Whenever another creature you control enters, Kaminos deals 2 damage to each opponent.
        {2}{R}: Creatures you control get +1/+0 until end of turn.
    """, "6/5")
    private val hippocamp = Cards.invent("Shoalbreaching Hippocamp", "{3}{U}", "Creature — Horse Fish", """
        Flash
        When this creature enters, untap another target creature you control.
    """, "3/2")
    private val satyr = Cards.invent("Wayfaring Satyr", "{1}{G}", "Creature — Satyr Druid", "{T}: Untap target land.", "1/2")
    private val prophet = Cards.invent("Prophet of the Tidegrove", "{3}{G}{U}", "Creature — Human Wizard", """
        Untap all creatures and lands you control during each other player's untap step.
        You may cast creature spells as though they had flash.
    """, "2/3")

    // Enchantments of four and three symbols of a God's colour (CR 700.5): with the God's own symbol, five and four
    private val whiteSeal = Cards.invent("Dawnlit Seal", "{W}{W}{W}{W}", "Enchantment", "You have no maximum hand size.")
    private val blackSeal = Cards.invent("Nightfall Seal", "{B}{B}{B}", "Enchantment", "You have no maximum hand size.")
    private val greenSeal = Cards.invent("Wildwood Seal", "{G}{G}{G}", "Enchantment", "You have no maximum hand size.")
    private val redSeal = Cards.invent("Emberforge Seal", "{R}{R}{R}", "Enchantment", "You have no maximum hand size.")
    /** One black mana symbol. */
    private val mourner = Cards.invent("Gravetide Acolyte", "{B}", "Creature — Human Cleric", "", "1/1")
    /** One red mana symbol. */
    private val stoker = Cards.invent("Cinder Acolyte Ths", "{R}", "Creature — Human Cleric", "", "1/1")
    private val nymph = Cards.invent("Shoreline Nymph Ths", "{1}{U}", "Enchantment Creature — Nymph", "", "1/3")
    private val idol = Cards.invent("Votive Idol Ths", "{2}", "Artifact", "")
    private val muster = Cards.invent("Plain Muster", "{G}", "Sorcery", "Create a 1/1 white Soldier creature token.")
    private val growth = Cards.invent("Plain Growth", "{G}", "Instant", "Put a +1/+1 counter on target creature.")
    private val study = Cards.invent("Plain Study", "{1}{U}", "Instant", "Draw two cards.")
    private val cinderfall = Cards.invent("Plain Cinderfall", "{1}{R}", "Sorcery", "Plain Cinderfall deals 2 damage to each creature.")
    private val draught = Cards.invent("Kindly Draught", "{W}", "Instant", "You gain 3 life.")

    private val fate = CounterKind.Named("fate")

    private fun Scenario.libraries() = players.forEach { it.library(*Array(8) { "Forest" }) }
    private fun Scenario.canActivate(player: ScenarioPlayer, name: String) =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }
    private fun Scenario.canCast(player: ScenarioPlayer, name: String) =
        Engine.options(state, player.id).any { it is Input.Cast && it.card == card(name) }
    private fun Scenario.targets(vararg names: String) = assertEquals(names.map { target(it) }.toSet(), decision<Decision.Targets>().options.toSet())
    /** The open choice is [player]'s, among exactly [names]. */
    private fun Scenario.choice(player: ScenarioPlayer, vararg names: String) {
        val d = decision<Decision.ChooseObjects>()
        assertEquals(player.id, d.player)
        assertEquals(names.sorted(), d.options.map { nameOf(state.objOrThrow(it))!! }.sorted())
    }
    /** Players pass until [player] has priority in this step. */
    private fun Scenario.priorityTo(player: ScenarioPlayer) {
        val step = state.turn.step
        while (state.priority.holder != player.id) passPriority()
        assertEquals(step, state.turn.step)
    }
    private fun Scenario.stolen(thief: ScenarioPlayer, creature: String) =
        effect(thief, Mechanic.ControlledBy(Players.You), on = listOf(creature), duration = Duration.Indefinitely)

    // ---- Three Weavers of Doom

    // CR 122.1: any creature but the Weavers themselves
    @Test
    fun theWeaversMarkAnotherCreature() = scenario {
        alice.battlefield(weavers, calf, "Forest")
        bob.battlefield(ogre)
        alice.activates(weavers)
        targets(calf, ogre)
        answer(Answer.Targets(listOf(target(ogre))))
        playOut()
        expect {
            ogre.counters(fate) shouldBe 1
            weavers.tapped shouldBe true
        }
    }

    // CR 122.2, 400.7: only a marked creature; Carol's Ogre leaves Bob for her, a new object without its counter
    @Test
    fun theWeaversReturnTheMarkedOgreToItsOwner() = scenario(players = 3) {
        alice.battlefield(weavers, calf, "Plains")
        carol.battlefield(ogre, counters = listOf(fate to 1))
        stolen(bob, ogre)
        alice.activates(weavers, ability = 1)
        targets(ogre)
        answer(Answer.Targets(listOf(target(ogre))))
        playOut()
        expect {
            ogre.controller shouldBe carol.id
            ogre.counters(fate) shouldBe 0
        }
    }

    // CR 608.2h: Bob controlled the Ogre as it was exiled, so he draws, not its owner Carol
    @Test
    fun theExiledOgresControllerDraws() = scenario(players = 3) {
        libraries()
        alice.battlefield(weavers, calf, "Swamp")
        carol.battlefield(ogre, counters = listOf(fate to 1))
        stolen(bob, ogre)
        alice.activates(weavers, ability = 2)
        targets(ogre)
        answer(Answer.Targets(listOf(target(ogre))))
        playOut()
        expect {
            carol.exile has ogre
            alice.hand.size shouldBe 0
            bob.hand.size shouldBe 2
            carol.hand.size shouldBe 0
        }
    }

    // CR 111.8: an exiled token doesn't return
    @Test
    fun aTokenTheWeaversExileStaysAway() = scenario {
        alice.battlefield(weavers)
        alice.hand(muster)
        alice.castsWithoutCosts(muster)
        resolveAll()
        alice.activatesWithoutCosts(weavers, target = "Soldier Token")
        resolveAll()
        alice.activatesWithoutCosts(weavers, ability = 1, target = "Soldier Token")
        resolveAll()
        assertEquals(0, tokens("Soldier Token").size)
    }

    // ---- Audience with the Pantheon

    // CR 701.20a, 608.2c: one creature or enchantment card of the five, or none; the sixth card stays
    @Test
    fun theAudienceTakesOneCreatureOrEnchantmentOrNone() {
        for (taken in listOf(seal, nymph, null)) scenario {
            alice.hand(audience)
            alice.library(calf, seal, "Forest", study, nymph, votary)
            alice.castsWithoutCosts(audience)
            resolve()
            choice(alice, calf, seal, nymph)
            assertEquals(0 to 1, decision<Decision.ChooseObjects>().let { it.min to it.max })
            alice.chooses(*listOfNotNull(taken).toTypedArray())
            resolveAll()
            expect {
                alice.hand.names shouldBe listOfNotNull(taken)
                alice.graveyard.names.toSet() shouldBe setOf(calf, seal, "Forest", study, nymph, audience) - setOfNotNull(taken)
                alice.library.names shouldBe listOf(votary)
            }
        }
    }

    // ---- Whisperer of the Grave God

    // CR 700.5, 701.9b: Bob picks the two cards (the Whisperer's own two symbols), Alice the one of them he discards
    @Test
    fun theTargetPicksWhatIsRevealedAndAliceWhatIsDiscarded() = scenario(players = 3) {
        alice.hand(whisperer)
        bob.hand("Forest", study, calf)
        carol.hand(ogre)
        alice.castsWithoutCosts(whisperer)
        resolve()
        targets("alice", "bob", "carol")
        answer(Answer.Targets(listOf(target("bob"))))
        resolve()
        choice(bob, "Forest", study, calf)
        assertEquals(2 to 2, decision<Decision.ChooseObjects>().let { it.min to it.max })
        bob.chooses("Forest", study)
        choice(alice, "Forest", study)
        alice.chooses(study)
        expect {
            bob.graveyard.names shouldBe listOf(study)
            bob.hand.names.toSet() shouldBe setOf<String?>("Forest", calf)
            carol.hand.size shouldBe 1
        }
    }

    // CR 609.3: with devotion five and two cards in hand, Bob shows both without a choice
    @Test
    fun aSmallHandIsRevealedWhole() = scenario {
        alice.battlefield(blackSeal)
        alice.hand(whisperer)
        bob.hand("Forest", study)
        alice.castsWithoutCosts(whisperer)
        resolve()
        answer(Answer.Targets(listOf(target("bob"))))
        resolve()
        choice(alice, "Forest", study)
        alice.chooses("Forest")
        expect {
            bob.graveyard.names shouldBe listOf("Forest")
            bob.hand.names shouldBe listOf(study)
        }
    }

    // CR 608.2h, 700.5: with the Whisperer gone the devotion is zero as the ability resolves, so nothing is revealed or discarded
    @Test
    fun withoutDevotionNothingIsRevealed() = scenario {
        alice.hand(whisperer)
        bob.hand("Forest", study, unmaking)
        alice.castsWithoutCosts(whisperer)
        resolve()
        answer(Answer.Targets(listOf(target("bob"))))
        bob.castsWithoutCosts(unmaking, target = whisperer)
        resolve()
        expect { alice.graveyard has whisperer }
        resolve()
        assertEquals(null, pending)
        expect {
            stack.isEmpty()
            bob.hand.names.toSet() shouldBe setOf<String?>("Forest", study)
            bob.graveyard.names shouldBe listOf(unmaking)
        }
    }

    // ---- Theft of the Mind

    // CR 609.4b, 601.2a: a nonland card of Bob's hand or graveyard, not Carol's; Plains pay for the green Calf, but not for Alice's own blue Votary
    @Test
    fun theThiefCastsTheCalfWithAnyMana() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains")
        alice.hand(theft, votary)
        bob.hand(calf, "Forest")
        bob.graveyard(ogre, "Swamp")
        carol.graveyard(behemoth)
        alice.castsWithoutCosts(theft, target = "bob")
        resolve()
        choice(alice, calf, ogre)
        alice.chooses(calf)
        expect { bob.exile has calf }
        assertTrue(canCast(alice, calf))
        assertFalse(canCast(alice, votary))
        alice.casts(calf)
        resolveAll()
        expect {
            calf.controller shouldBe alice.id
            "Plains".tapped shouldBe true
            card("Plains", 1).tapped shouldBe true
        }
        assertEquals(bob.id, state.objOrThrow(card(calf)).owner)
    }

    // CR 601.3, 400.7: turns later, at the card's own speed; Bob, its owner, may not; once cast it is an ordinary card in his graveyard
    @Test
    fun theStolenInstantIsCastOnceInBobsTurn() = scenario {
        libraries()
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(theft)
        bob.battlefield("Island", "Island")
        bob.graveyard(study)
        alice.castsWithoutCosts(theft, target = "bob")
        resolve()
        if (pending != null) alice.chooses(study)
        expect { bob.exile has study }
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertFalse(canCast(bob, study))
        priorityTo(alice)
        assertTrue(canCast(alice, study))
        alice.casts(study)
        resolveAll()
        expect {
            alice.hand.size shouldBe 2
            bob.graveyard has study
        }
        priorityTo(alice)
        assertFalse(canCast(alice, study))
    }

    // CR 609.3: only land cards there: nothing is exiled
    @Test
    fun theThiefFindsNothingAmongLands() = scenario {
        alice.hand(theft)
        bob.hand("Forest")
        bob.graveyard("Swamp")
        alice.castsWithoutCosts(theft, target = "bob")
        resolve()
        assertEquals(null, pending)
        expect {
            bob.exile.isEmpty()
            bob.hand has "Forest"
        }
    }

    // ---- Runeheart Chimera

    // CR 604.3, 613.4a, 613.4c: instants and sorceries of Alice's graveyard only; the counter adds to it, and the spell that put it there counts too
    @Test
    fun theChimeraCountsTheSpellsInItsControllersGraveyard() = scenario {
        alice.battlefield(chimera)
        alice.hand(growth)
        alice.graveyard(study, muster, calf, "Forest")
        bob.graveyard(unmaking)
        expect {
            chimera.power shouldBe 2
            chimera.toughness shouldBe 3
        }
        alice.castsWithoutCosts(growth, target = chimera)
        resolveAll()
        expect {
            chimera.power shouldBe 4
            chimera.toughness shouldBe 4
        }
    }

    // ---- Warden of the Shining City, Carrion-Fed Steed, Leonin Netcaster

    @Test
    fun theWardenTapsACreatureOfPowerThreeOrLess() = scenario {
        alice.battlefield(warden, hippocamp)
        bob.battlefield(calf, ogre)
        alice.activates(warden)
        targets(warden, hippocamp, calf)
        answer(Answer.Targets(listOf(target(calf))))
        playOut()
        expect {
            calf.tapped shouldBe true
            warden.tapped shouldBe true
            hippocamp.tapped shouldBe false
        }
    }

    // CR 700.4, 603.10a: anyone's creature taps it, its own death doesn't; dying beside another, it sees it but there is nothing left to tap
    @Test
    fun theSteedIsTappedByEachOtherDeath() {
        scenario {
            alice.battlefield(steed)
            bob.battlefield(ogre)
            alice.hand(unmaking)
            alice.castsWithoutCosts(unmaking, target = ogre)
            resolve()
            expect { steed.tapped shouldBe false }
            resolveAll()
            expect { steed.tapped shouldBe true }
        }
        scenario {
            alice.battlefield(steed)
            bob.battlefield(ogre)
            alice.hand(unmaking)
            alice.castsWithoutCosts(unmaking, target = steed)
            resolve()
            expect {
                alice.graveyard has steed
                stack.isEmpty()
            }
        }
        scenario {
            alice.battlefield(steed)
            bob.battlefield(calf)
            alice.hand(cinderfall)
            alice.castsWithoutCosts(cinderfall)
            resolve()
            assertEquals(1, state.stack.size)
            resolveAll()
            expect {
                alice.graveyard has steed
                bob.graveyard has calf
                stack.isEmpty()
            }
        }
    }

    // CR 603.5: any creature, the Netcaster too; tapped only if Alice still wants it
    @Test
    fun theNetcasterMayTapACreature() {
        for (may in listOf(true, false)) scenario {
            alice.hand(netcaster)
            bob.battlefield(ogre)
            alice.castsWithoutCosts(netcaster)
            resolve()
            targets(netcaster, ogre)
            playOut(ogre, may = may)
            expect { ogre.tapped shouldBe may }
        }
    }

    // ---- Skotaios, God of the Grave

    // CR 700.5, 613.1d, 208.3: four symbols don't make a creature, five do, and when the Acolyte dies it stops being one
    @Test
    fun skotaiosIsACreatureOnlyWithDevotionFive() = scenario {
        alice.battlefield(skotaios, blackSeal)
        alice.hand(mourner)
        bob.battlefield(blackSeal)
        bob.hand(unmaking)
        expect {
            skotaios.types shouldBe listOf(CardType.Enchantment)
            skotaios.power shouldBe null
            skotaios hasKeyword Keyword.Indestructible.kind
        }
        alice.castsWithoutCosts(mourner)
        resolveAll()
        expect {
            skotaios.types.toSet() shouldBe setOf(CardType.Enchantment, CardType.Creature)
            skotaios.power shouldBe 5
            skotaios.toughness shouldBe 7
        }
        bob.castsWithoutCosts(unmaking, target = mourner)
        resolveAll()
        expect { skotaios.types shouldBe listOf(CardType.Enchantment) }
    }

    // CR 119.7, 608.2c: no opponent gains life, though Skotaios isn't a creature; Alice does
    @Test
    fun onlySkotaiossControllerGainsLife() = scenario(players = 3) {
        alice.battlefield(skotaios)
        for (p in players) p.hand(draught)
        for (p in players) {
            p.castsWithoutCosts(draught)
            resolveAll()
        }
        expect {
            alice.life shouldBe 23
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // CR 119.4: two life must be there to pay
    @Test
    fun skotaiosSellsCardsForLife() {
        for ((life, able) in listOf(20 to true, 1 to false)) scenario {
            libraries()
            alice.battlefield(skotaios, "Swamp", "Swamp")
            alice.life = life
            assertEquals(able, canActivate(alice, skotaios))
            if (able) {
                alice.activates(skotaios)
                expect { alice.life shouldBe 18 }
                resolveAll()
                expect { alice.hand.size shouldBe 1 }
            }
        }
    }

    // ---- Phaidros, God of the Noon

    // CR 702.20b: the others stay untapped as they attack, Phaidros, a creature with devotion five, doesn't; CR 111.4: the token
    @Test
    fun phaidrosKeepsTheOthersVigilant() = scenario {
        alice.battlefield(phaidros, whiteSeal, calf, "Plains", "Plains", "Plains", "Plains")
        bob.battlefield(ogre)
        alice.activates(phaidros)
        resolveAll()
        expect {
            "Cleric Token".types.toSet() shouldBe setOf(CardType.Enchantment, CardType.Creature)
            "Cleric Token".power shouldBe 2
            "Cleric Token".toughness shouldBe 1
            "Cleric Token".colors shouldBe listOf(Color.White)
            "Cleric Token" hasKeyword Keyword.Vigilance.kind
            ogre lacksKeyword Keyword.Vigilance.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(phaidros, calf)
        expect {
            phaidros.tapped shouldBe true
            calf.tapped shouldBe false
        }
        fightOut()
        expect { bob.life shouldBe 13 }
    }

    // ---- Agrotera, God of the Chase

    // CR 506.4, 700.5: she deals no combat damage when the Calf's symbol is gone and she stops being a creature
    @Test
    fun agroteraLeavesCombatWithoutDevotion() {
        for ((killed, life) in listOf(false to 14, true to 20)) scenario {
            alice.battlefield(agrotera, greenSeal, calf)
            bob.hand(unmaking)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(agrotera)
            if (killed) bob.castsWithoutCosts(unmaking, target = calf)
            resolveAll()
            fightOut()
            expect {
                bob.life shouldBe life
                alice.battlefield has agrotera
                (CardType.Creature in agrotera.types) shouldBe !killed
            }
        }
    }

    // CR 702.19b, 115.1c: the Calf tramples; Agrotera, no creature with devotion two, is no target for her own ability
    @Test
    fun agroterasCalfTramples() = scenario {
        alice.battlefield(agrotera, calf, "Forest", "Forest", "Forest", "Forest")
        bob.battlefield(ogre, votary)
        alice.activates(agrotera)
        targets(calf, ogre, votary)
        answer(Answer.Targets(listOf(target(calf))))
        playOut()
        expect {
            calf.power shouldBe 4
            calf.toughness shouldBe 4
            ogre lacksKeyword Keyword.Trample.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(calf)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(votary to calf)
        fightOut()
        expect { bob.life shouldBe 17 }
    }

    // ---- Kaminos, God of the Anvil

    // CR 603.6a: Alice's creatures and creature tokens, not Bob's nor an enchantment; each opponent, though Kaminos isn't a creature
    @Test
    fun kaminosBurnsForEachCreatureAliceGets() = scenario(players = 3) {
        alice.battlefield(kaminos)
        alice.hand(calf, muster, greenSeal)
        bob.hand(ogre)
        for ((player, name, life) in listOf(Triple(alice, calf, 18), Triple(alice, muster, 16), Triple(alice, greenSeal, 16), Triple(bob, ogre, 16))) {
            player.castsWithoutCosts(name)
            resolveAll()
            expect {
                alice.life shouldBe 20
                bob.life shouldBe life
                carol.life shouldBe life
            }
        }
        expect { log mentions "Kaminos, God of the Anvil dealt 2 damage" }
    }

    // CR 603.6a, 700.5: Phaidros counts as a creature entering only if the devotion to white, his own symbol included, is five at once;
    // Kaminos itself isn't "another creature"
    @Test
    fun aGodEntersAsACreatureOnlyWithItsDevotion() {
        for ((devoted, life) in listOf(false to 20, true to 18)) scenario {
            alice.battlefield(kaminos)
            if (devoted) alice.battlefield(whiteSeal)
            alice.hand(phaidros)
            alice.castsWithoutCosts(phaidros)
            resolveAll()
            expect {
                (CardType.Creature in phaidros.types) shouldBe devoted
                bob.life shouldBe life
            }
        }
        scenario {
            alice.battlefield(redSeal, stoker)
            alice.hand(kaminos)
            alice.castsWithoutCosts(kaminos)
            resolve()
            expect {
                stack.isEmpty()
                kaminos.types.toSet() shouldBe setOf(CardType.Enchantment, CardType.Creature)
                bob.life shouldBe 20
            }
        }
    }

    // CR 611.2c: only what was a creature as the ability resolved; not the Acolyte that came later, nor Kaminos, who became one with it
    @Test
    fun kaminosPumpsTheCreaturesOfThatMoment() = scenario {
        alice.battlefield(kaminos, redSeal, calf, "Mountain", "Mountain", "Mountain")
        alice.hand(stoker)
        alice.activates(kaminos)
        resolveAll()
        alice.castsWithoutCosts(stoker)
        resolveAll()
        expect {
            calf.power shouldBe 3
            calf.toughness shouldBe 2
            stoker.power shouldBe 1
            kaminos.power shouldBe 6
        }
    }

    // ---- Shoalbreaching Hippocamp

    // CR 702.8a, 509.1a: in Bob's attack it untaps one of Alice's own other creatures, which then blocks
    @Test
    fun theHippocampReadiesABlocker() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(ogre, votary, tapped = true)
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(hippocamp)
        bob.battlefield(calf)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(calf)
        priorityTo(alice)
        alice.casts(hippocamp)
        resolveAll()
        targets(ogre, votary)
        playOut(ogre)
        expect {
            ogre.tapped shouldBe false
            votary.tapped shouldBe true
        }
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(ogre to calf)
        fightOut()
        expect {
            alice.life shouldBe 20
            bob.graveyard has calf
        }
    }

    // ---- Wayfaring Satyr

    // CR 701.26b: any land, an opponent's too, and no creature
    @Test
    fun theSatyrUntapsALand() = scenario {
        alice.battlefield(satyr, calf)
        alice.battlefield("Forest", tapped = true)
        bob.battlefield("Swamp", tapped = true)
        alice.activates(satyr)
        targets("Forest", "Swamp")
        answer(Answer.Targets(listOf(target("Forest"))))
        playOut()
        expect {
            "Forest".tapped shouldBe false
            "Swamp".tapped shouldBe true
            satyr.tapped shouldBe true
        }
    }

    // ---- Prophet of the Tidegrove

    // CR 502.3, 702.8a: Alice's creatures and lands untap in Bob's and in Carol's untap step, not her artifact nor Carol's Behemoth in Bob's; in
    // between she casts a creature, but no sorcery, in Bob's upkeep
    @Test
    fun theProphetWorksInEveryOtherTurn() = scenario(players = 3) {
        libraries()
        alice.battlefield(prophet, ogre, idol, tapped = true)
        alice.battlefield("Plains", "Forest", "Island", "Mountain", tapped = true)
        alice.hand(nymph, muster)
        carol.battlefield(behemoth, tapped = true)
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            for (name in listOf(prophet, ogre, "Plains", "Forest", "Island", "Mountain")) name.tapped shouldBe false
            idol.tapped shouldBe true
            behemoth.tapped shouldBe true
        }
        priorityTo(alice)
        assertTrue(canCast(alice, nymph))
        assertFalse(canCast(alice, muster))
        alice.casts(nymph, paying = listOf("Island", "Mountain"))
        resolveAll()
        expect {
            alice.battlefield has nymph
            "Island".tapped shouldBe true
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect {
            for (name in listOf("Island", "Mountain")) name.tapped shouldBe false
            behemoth.tapped shouldBe false
            idol.tapped shouldBe true
        }
    }
}
