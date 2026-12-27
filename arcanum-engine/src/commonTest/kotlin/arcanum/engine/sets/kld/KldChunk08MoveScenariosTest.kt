package arcanum.engine.sets.kld

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.eoe.pay
import arcanum.engine.sets.fra.loyalty
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertFails
import kotlin.test.assertFalse

/**
 * Kaladesh chunk 08 in play: creatures exiled and returned as new objects (CR 400.7), cards coming back from the graveyard, the cards a
 * creature exiled over several attacks (CR 607.2a) and a planeswalker's card cast from exile, mana and emblem. The invented names carry
 * the oracle text of Acrobatic Maneuver, Bomat Courier, Chandra, Torch of Defiance, Dukhara Scavenger, Fortuitous Find, Ovalchase
 * Daredevil, Restoration Gearsmith, Wildest Dreams and Wispweaver Angel.
 */
class KldChunk08MoveScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val extraction = Cards.invent("Tumbling Extraction", "{2}{W}", "Instant", """
        Exile target creature you control, then return that card to the battlefield under its owner's control.
        Draw a card.
    """)
    private val courier = Cards.invent("Dovetail Courier", "{1}", "Artifact Creature — Construct", """
        Haste
        Whenever this creature attacks, exile the top card of your library face down. (You can't look at it.)
        {R}, Discard your hand, Sacrifice this creature: Put all cards exiled with this creature into their owners' hands.
    """, "1/1")
    private val velka = Cards.invent("Velka, Pyre of Refusal", "{2}{R}{R}", "Legendary Planeswalker — Chandra", """
        [+1]: Exile the top card of your library. You may cast that card. If you don't, Velka deals 2 damage to each opponent.
        [+1]: Add {R}{R}.
        [−3]: Velka deals 4 damage to target creature.
        [−7]: You get an emblem with "Whenever you cast a spell, this emblem deals 5 damage to any target."
    """, loyalty = "4")
    private val scavenger = Cards.invent("Mudbank Scavenger", "{5}{B}", "Creature — Crocodile",
        "When this creature enters, you may put target artifact or creature card from your graveyard on top of your library.", "4/6")
    private val salvage = Cards.invent("Lucky Salvage", "{2}{B}", "Sorcery", """
        Choose one or both —
        • Return target artifact card from your graveyard to your hand.
        • Return target creature card from your graveyard to your hand.
    """)
    private val rogue = Cards.invent("Scrapchase Rogue", "{3}{B}", "Creature — Human Pilot",
        "Whenever an artifact you control enters, you may return this card from your graveyard to your hand.", "4/2")
    private val gearwright = Cards.invent("Reclamation Gearwright", "{2}{W}{B}", "Creature — Human Artificer",
        "When this creature enters, return target artifact or creature card from your graveyard to your hand.", "3/3")
    private val reveries = Cards.invent("Farthest Reveries", "{X}{X}{G}", "Sorcery",
        "Return X target cards from your graveyard to your hand. Exile Farthest Reveries.")
    private val angel = Cards.invent("Filigree Weaver Angel", "{4}{W}{W}", "Creature — Angel", """
        Flying
        When this creature enters, you may exile another target creature you control, then return that card to the battlefield under its owner's control.
    """, "4/4")

    // Supporting cards
    private val commandeer = Cards.invent("Commandeered Goods", "{1}{R}{R}", "Sorcery",
        "Gain control of target artifact or creature until end of turn. Untap it. It gains haste until end of turn.")
    private val annex = Cards.invent("Kld08 Standing Annexation", "{U}", "Sorcery", "Gain control of target creature.")

    private fun Scenario.lands(land: String, count: Int) = alice.battlefield(*Array(count) { land })

    // ---- Exiled and returned at once

    // CR 400.7: a new object, without its counters and untapped; then a card is drawn
    @Test
    fun extractionReturnsANewObjectAndDraws() = scenario {
        lands("Plains", 3)
        alice.battlefield(Plain.bear, tapped = true, counters = listOf(p1p1 to 2))
        alice.library(Plain.shock)
        alice.hand(extraction)
        alice.casts(extraction, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Battlefield
            Plain.bear.power shouldBe 2
            Plain.bear.tapped shouldBe false
            alice.hand has Plain.shock
        }
    }

    // CR 608.2b: with its only target gone the spell doesn't resolve, so no card is drawn
    @Test
    fun extractionWithoutItsTargetDrawsNothing() = scenario {
        lands("Plains", 3)
        alice.battlefield(Plain.bear)
        bob.battlefield("Swamp")
        alice.library(Plain.shock)
        alice.hand(extraction)
        bob.hand(Plain.doom)
        alice.casts(extraction, target = Plain.bear)
        alice.passes()
        bob.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Graveyard
            alice.hand.isEmpty()
        }
    }

    // CR 110.2: a creature taken from its owner returns under its owner's control
    @Test
    fun extractionGivesATakenCreatureBack() = scenario {
        lands("Plains", 3)
        alice.battlefield("Island")
        bob.battlefield(Plain.bear)
        alice.library(Plain.shock)
        alice.hand(annex, extraction)
        alice.casts(annex, target = Plain.bear)
        resolveAll()
        expect { Plain.bear.controller shouldBe alice.id }
        alice.casts(extraction, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Battlefield
            Plain.bear.controller shouldBe bob.id
        }
    }

    /** Alice casts the angel with two other creatures of hers to choose from, the first one with a counter. */
    private fun Scenario.angelTargetsTheBear() {
        lands("Plains", 6)
        alice.battlefield(Plain.bear, counters = listOf(p1p1 to 1))
        alice.battlefield(Plain.elf)
        bob.battlefield(Plain.ogre)
        alice.hand(angel)
        alice.casts(angel)
        resolveAll()
    }

    // CR 115.1: only another creature its controller controls; CR 400.7
    @Test
    fun angelReturnsAnotherCreatureOfYours() = scenario {
        angelTargetsTheBear()
        assertFails { targets(Plain.ogre) }
        assertFails { targets(angel) }
        targets(Plain.bear)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Battlefield
            Plain.bear.power shouldBe 2
        }
    }

    // CR 608.2d: declined, the creature stays the same object
    @Test
    fun angelMayLeaveTheCreature() = scenario {
        angelTargetsTheBear()
        targets(Plain.bear)
        resolveAll()
        may(false)
        resolveAll()
        expect { Plain.bear.power shouldBe 3 }
    }

    // ---- Dovetail Courier

    // CR 607.2a: every card it exiled, over two attacks; CR 601.2h, 602.2b: the hand is discarded as a cost, before they come back
    @Test
    fun courierReturnsTheCardsOfEveryAttack() = scenario {
        alice.battlefield("Mountain")
        alice.battlefield(courier, sick = true)
        alice.library(Plain.bear, Plain.shock, Plain.elf, Plain.heal)
        bob.library(Plain.ogre, Plain.ogre)
        alice.hand(Plain.study)
        hits(courier)
        expect {
            alice.exile has Plain.bear
            bob.life shouldBe 19
        }
        // CR 406.3: face down, so not even its owner may look at it
        listOf(alice, bob).forEach { assertFalse(card(Plain.bear) in Host.visible(state, it.id), "${it.id} can't look at it") }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        hits(courier)
        expect {
            alice.exile.size shouldBe 2
            bob.life shouldBe 18
        }
        alice.activates(courier)
        expect {
            courier.zone shouldBe Zone.Graveyard
            alice.graveyard has Plain.study
            alice.hand.isEmpty()
        }
        resolveAll()
        expect {
            alice.exile.isEmpty()
            alice.hand has Plain.bear
            alice.hand has Plain.elf
            alice.hand.size shouldBe 2
        }
    }

    // CR 607.2a, 400.3: cards exiled while another player controlled it are among them, and each goes to its own owner's hand
    @Test
    fun takenCourierReturnsEachCardToItsOwner() = scenario(players = 3) {
        alice.battlefield(courier)
        alice.library(Plain.bear, Plain.ogre, Plain.ogre)
        bob.library(Plain.shock, Plain.elf, Plain.ogre)
        carol.library(Plain.ogre, Plain.ogre)
        bob.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        bob.hand(commandeer)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(courier, defender = "carol")
        resolveAll()
        expect { alice.exile has Plain.bear }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.casts(commandeer, target = courier)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(courier, defender = "carol")
        resolveAll()
        expect { bob.exile.size shouldBe 1 }
        bob.activates(courier)
        resolveAll()
        expect {
            alice.hand has Plain.bear
            bob.hand has Plain.elf
            bob.hand lacks Plain.bear
            // CR 400.3: a sacrificed card goes to its owner's graveyard; Bob discarded the card he drew for the turn
            alice.graveyard has courier
            bob.graveyard has Plain.shock
        }
    }

    // CR 400.7: a courier that left and came back is a new object, with no cards exiled with it
    @Test
    fun returnedCourierHasForgottenItsCards() = scenario {
        lands("Plains", 3)
        alice.battlefield("Mountain", courier)
        alice.library(Plain.bear, Plain.shock)
        alice.hand(extraction)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(courier)
        resolveAll()
        alice.casts(extraction, target = courier)
        resolveAll()
        alice.activates(courier)
        resolveAll()
        expect {
            alice.exile has Plain.bear
            alice.hand.isEmpty()
        }
    }

    // ---- Velka, Pyre of Refusal

    private fun Scenario.velkaExiles(card: String) {
        lands("Mountain", 1)
        alice.battlefield(velka, counters = listOf(CounterKind.Loyalty to 4))
        alice.library(card, Plain.ogre)
        alice.activates(velka, ability = 0)
        resolveAll()
    }

    // CR 608.2g: cast as the ability resolves, at sorcery speed or not, for its cost; then no damage
    @Test
    fun velkaCastsTheExiledCard() = scenario(players = 3) {
        velkaExiles(Plain.bolt)
        may(true)
        targets("bob")
        pay()
        expect {
            Plain.bolt.zone shouldBe Zone.Graveyard
            bob.life shouldBe 19
            carol.life shouldBe 20
        }
    }

    // CR 608.2g: not cast: 2 damage to each opponent, and the card stays in exile
    @Test
    fun velkaBurnsEachOpponentWhenItIsntCast() = scenario(players = 3) {
        velkaExiles(Plain.shock)
        may(false)
        resolveAll()
        expect {
            alice.exile has Plain.shock
            alice.life shouldBe 20
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // CR 305.1: a land is played, never cast, so the damage is dealt
    @Test
    fun velkaBurnsForALand() = scenario(players = 3) {
        velkaExiles("Forest")
        if (pending is Decision.May) may(true)
        resolveAll()
        expect {
            alice.exile has "Forest"
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // CR 605.1a: a loyalty ability isn't a mana ability, so it uses the Stack; CR 606.3: one loyalty ability of it each turn
    @Test
    fun velkaAddsTwoRedMana() = scenario {
        alice.battlefield(velka, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield(Plain.bear)
        alice.hand(commandeer, Plain.shock)
        alice.activates(velka, ability = 1)
        expect {
            stack.size shouldBe 1
            alice.pool.size shouldBe 0
        }
        resolveAll()
        expect {
            alice.pool.size shouldBe 2
            loyalty(velka) shouldBe 5
        }
        assertFails { alice.activates(velka, ability = 1) }
        alice.casts(Plain.shock, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 18
            alice.pool.size shouldBe 1
        }
    }

    // CR 114.4, 603.2: the emblem triggers on each spell cast and resolves before it
    @Test
    fun velkasEmblemBurnsForEachSpell() = scenario(players = 3) {
        lands("Plains", 1)
        alice.battlefield(velka, counters = listOf(CounterKind.Loyalty to 7))
        alice.hand(Plain.heal)
        alice.activates(velka, ability = 3)
        resolveAll()
        expect { velka.zone shouldBe Zone.Graveyard }
        alice.casts(Plain.heal)
        targets("carol")
        allPass()
        expect {
            carol.life shouldBe 15
            alice.life shouldBe 20
        }
        resolveAll()
        expect {
            alice.life shouldBe 22
            bob.life shouldBe 20
        }
    }

    // ---- From the graveyard

    private fun Scenario.scavengerTargetsTheIdol() {
        lands("Swamp", 6)
        alice.graveyard(Plain.idol, Plain.bear, Plain.shock)
        alice.library(Plain.heal)
        alice.hand(scavenger)
        alice.casts(scavenger)
        resolveAll()
        assertFails { targets(Plain.shock) }
        targets(Plain.idol)
        resolveAll()
    }

    // CR 608.2c: on top of the library, over the card that was there
    @Test
    fun scavengerPutsAnArtifactCardOnTop() = scenario {
        scavengerTargetsTheIdol()
        may(true)
        resolveAll()
        expect {
            alice.library.names shouldBe listOf(Plain.idol, Plain.heal)
            alice.graveyard has Plain.bear
        }
    }

    // CR 608.2d
    @Test
    fun scavengerMayLeaveTheCard() = scenario {
        scavengerTargetsTheIdol()
        may(false)
        resolveAll()
        expect {
            alice.library.names shouldBe listOf(Plain.heal)
            alice.graveyard has Plain.idol
        }
    }

    // CR 700.2d: both modes, a target each
    @Test
    fun salvageReturnsOneOfEach() = scenario {
        lands("Swamp", 3)
        alice.graveyard(Plain.idol, Plain.bear, Plain.shock)
        alice.hand(salvage)
        alice.casts(salvage, modes = listOf(0, 1), targets = listOf(Plain.idol, Plain.bear))
        resolveAll()
        expect {
            alice.hand has Plain.idol
            alice.hand has Plain.bear
            alice.graveyard has Plain.shock
        }
    }

    // CR 700.2a, 115.1: one mode alone, whose target must be of its own kind
    @Test
    fun salvageReturnsACreatureCardOnly() = scenario {
        lands("Swamp", 3)
        alice.graveyard(Plain.idol, Plain.bear, Plain.elf)
        alice.hand(salvage)
        assertFails { alice.casts(salvage, modes = listOf(1), target = Plain.idol) }
        targets(Plain.bear)
        pay()
        expect {
            alice.hand.names shouldBe listOf(Plain.bear)
            alice.graveyard has Plain.idol
        }
    }

    // CR 115.3: "target" twice, so one artifact creature card may be both targets; it returns once
    @Test
    fun salvageMayTargetOneArtifactCreatureTwice() = scenario {
        lands("Swamp", 3)
        alice.graveyard(Plain.golem)
        alice.hand(salvage)
        alice.casts(salvage, modes = listOf(0, 1), targets = listOf(Plain.golem, Plain.golem))
        resolveAll()
        expect {
            alice.hand has Plain.golem
            alice.hand.size shouldBe 1
        }
    }

    // CR 113.6m: it triggers from the graveyard, on an artifact of its owner's only
    @Test
    fun rogueReturnsForAnArtifactOfYours() = scenario {
        lands("Swamp", 5)
        alice.graveyard(rogue)
        alice.hand(Plain.idol, Plain.golem)
        alice.casts(Plain.idol)
        resolveAll()
        may(false)
        resolveAll()
        expect { alice.graveyard has rogue }
        alice.casts(Plain.golem)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            alice.hand has rogue
            alice.graveyard lacks rogue
        }
    }

    // CR 113.6m: nothing for another player's artifact
    @Test
    fun rogueStaysForAnothersArtifact() = scenario {
        turn(number = 2, active = bob)
        bob.battlefield("Swamp", "Swamp")
        alice.graveyard(rogue)
        bob.hand(Plain.idol)
        bob.casts(Plain.idol)
        resolveAll()
        expect {
            Plain.idol.zone shouldBe Zone.Battlefield
            alice.graveyard has rogue
            stack.isEmpty()
        }
    }

    // CR 113.6: on the battlefield it doesn't trigger
    @Test
    fun rogueOnTheBattlefieldDoesntTrigger() = scenario {
        lands("Swamp", 2)
        alice.battlefield(rogue)
        alice.hand(Plain.idol)
        alice.casts(Plain.idol)
        resolveAll()
        expect {
            Plain.idol.zone shouldBe Zone.Battlefield
            rogue.zone shouldBe Zone.Battlefield
            stack.isEmpty()
        }
    }

    // CR 603.6a, 115.1: an artifact or creature card in your own graveyard
    @Test
    fun gearwrightReturnsAnArtifactCard() = scenario {
        alice.battlefield("Plains", "Plains", "Swamp", "Swamp")
        alice.graveyard(Plain.idol, Plain.bear, Plain.shock)
        bob.graveyard(Plain.golem)
        alice.hand(gearwright)
        alice.casts(gearwright)
        resolveAll()
        assertFails { targets(Plain.shock) }
        assertFails { targets(Plain.golem) }
        targets(Plain.idol)
        resolveAll()
        expect {
            alice.hand has Plain.idol
            alice.graveyard has Plain.bear
        }
    }

    // CR 107.3a, 601.2c: exactly X targets for {X}{X}{G}; the spell exiles itself
    @Test
    fun reveriesReturnExactlyXCards() = scenario {
        lands("Forest", 5)
        alice.graveyard(Plain.idol, Plain.bear, Plain.shock)
        alice.hand(reveries)
        assertFails { alice.casts(reveries, x = 2, targets = listOf(Plain.idol)) }
        targets(Plain.idol, Plain.shock)
        pay()
        expect {
            alice.hand has Plain.idol
            alice.hand has Plain.shock
            alice.graveyard.names shouldBe listOf(Plain.bear)
            alice.exile has reveries
        }
    }
}
