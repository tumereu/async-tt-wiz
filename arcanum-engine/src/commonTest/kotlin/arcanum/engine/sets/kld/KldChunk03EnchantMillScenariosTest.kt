package arcanum.engine.sets.kld

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.option
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.dgm.payIfAsked
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Kaladesh chunk 03 in play: an Aura that turns an opponent's single target onto the creature it enchants, the Gearhulks' choices (an
 * opponent's offer, a destruction that may fail), a reveal paid for with X, a planeswalker's lock and emblem, a free cast of a lesser spell,
 * a counter of a chosen kind on a player, energy paid for -1/-1 each, and an exiled card played instead of dealing damage. */
class KldChunk03EnchantMillScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private fun crew(n: Int) =
        "Crew $n (Tap any number of untapped creatures you control with total power $n or more: This Vehicle becomes an artifact creature until end of turn.)"

    private val detained = Cards.invent("Detained by the Assembly", "{3}{W}", "Enchantment — Aura", """
        Enchant creature you don't control
        Enchanted creature can't attack.
        Whenever an opponent casts a spell, if it has a single target, change the target to enchanted creature if able.
    """.trimIndent())
    private val volatileGearhulk = Cards.invent("Volatile Gearhulk", "{4}{R}{R}", "Artifact Creature — Construct", """
        First strike
        When this creature enters, target opponent may have you draw three cards. If the player doesn't, you mill three cards, then this creature deals damage to that player equal to the total mana value of those cards.
    """.trimIndent(), "6/6")
    private val venomousGearhulk = Cards.invent("Venomous Gearhulk", "{4}{B}{B}", "Artifact Creature — Construct", """
        Menace
        When this creature enters, you may destroy another target creature. If a creature is destroyed this way, you gain life equal to its toughness.
    """.trimIndent(), "5/4")
    private val brakka = Cards.invent("Brakka, Pilot Paragon", "{1}{R}{W}", "Legendary Creature — Dwarf Pilot", """
        Other Dwarves you control get +1/+1.
        Each Vehicle you control gets +1/+1 as long as it's a creature.
        Whenever Brakka becomes tapped, you may pay {X}. If you do, reveal the top X cards of your library, put all Dwarf and Vehicle cards from among them into your hand, then put the rest on the bottom of your library in a random order.
    """.trimIndent(), "3/3")
    private val orvin = Cards.invent("Orvin Kast", "{2}{W}{U}", "Legendary Planeswalker — Dovin", """
        [+1]: Until your next turn, up to one target creature gets -3/-0 and its activated abilities can't be activated.
        [−1]: You gain 2 life and draw a card.
        [−7]: You get an emblem with "Your opponents can't untap more than two permanents during their untap steps."
    """.trimIndent(), loyalty = "3")
    private val tavek = Cards.invent("Tavek, Consul of Invention", "{3}{U}", "Legendary Creature — Vedalken Artificer", """
        Artifacts you control have hexproof. (They can't be the targets of spells or abilities your opponents control.)
        At the beginning of your upkeep, if you control the artifact with the greatest mana value or tied for the greatest mana value, draw a card.
    """.trimIndent(), "1/4")
    private val ishani = Cards.invent("Ishani, Eternal Artisan", "{2}{G}{U}", "Legendary Creature — Elf Druid",
        "Whenever you cast your first spell each turn, reveal the top card of your library. You may cast it without paying its mana cost if it's a spell with lesser mana value. If you don't cast it, put it into your hand.",
        "2/3")
    private val vivification = Cards.invent("Vivification Engine", "{1}", "Artifact", """
        Whenever one or more +1/+1 counters are put on a permanent you control, you may pay {1}. If you do, create a 1/1 colorless Servo artifact creature token.
        {3}, {T}: Choose a counter on target permanent or player. Give that permanent or player another counter of that kind.
    """.trimIndent())
    private val expire = Cards.invent("Expire Early", "{1}{B}", "Sorcery",
        "Choose target creature. You get {E}{E} (two energy counters), then you may pay any amount of {E}. The creature gets -1/-1 until end of turn for each {E} paid this way.")
    private val hall = Cards.invent("Kld Sheltered Hall", "{2}{W}", "Enchantment", "Prevent all damage that would be dealt to creatures you control.")
    private val flicker = Cards.invent("Flicker of Invention", "{R}", "Sorcery",
        "Choose target creature. Exile the top card of your library. You may have Flicker of Invention deal damage to that creature equal to the exiled card's mana value. If you don't, you may play that card until end of turn.")

    private val missive = Cards.invent("Gearyard Missive", "{U}", "Sorcery", "Target player draws two cards.")
    private val stalwart = Cards.invent("Gearyard Stalwart", "{2}{W}", "Creature — Golem", "Indestructible", "2/5")
    private val dwarf = Cards.invent("Gearyard Dwarf", "{R}", "Creature — Dwarf", "", "1/1")
    private val wagon = Cards.invent("Gearyard Wagon", "{2}", "Artifact — Vehicle", crew(1), "3/2")
    private val colossus = Cards.invent("Gearyard Colossus", "{4}", "Artifact — Vehicle", crew(3), "6/6")
    private val sprout = Cards.invent("Gearyard Sprout", "{G}", "Creature — Elf Druid", "{T}: Add {G}.", "1/1")
    private val trinket = Cards.invent("Gearyard Trinket", "{1}{U}", "Artifact", "")

    /** The free cast is offered even when the card can't be cast that way (the register's SNC reading); Alice tries it. */
    private fun Scenario.triesTheFreeCast() {
        may(true)
    }

    /** [owner]'s untapped permanents named [name]. */
    private fun Scenario.untapped(owner: ScenarioPlayer, name: String) =
        state.battlefield.count { id -> state.obj(id)?.let { !it.tapped && it.owner == owner.id && nameOf(it) == name } == true }

    // CR 603.4, 115.9a: Carol, an opponent, casts a spell with a single target, Alice; CR 115.7a: the target is changed to Bob's enchanted Bear, a
    // legal target of it, which takes the 2 damage and dies
    @Test
    fun detainedTurnsAnOpponentsSingleTargetOntoTheEnchantedCreature() = scenario(players = 3) {
        bob.battlefield(Plain.bear)
        alice.battlefield(detained)
        attach(detained, Plain.bear)
        carol.battlefield("Mountain")
        carol.hand(Plain.shock)
        turn(1, carol)
        carol.casts(Plain.shock, target = "alice")
        resolveAll()
        expect {
            alice.life shouldBe 20
            Plain.bear.zone shouldBe Zone.Graveyard
        }
    }

    // CR 115.7a: a target the enchanted creature can't replace (a player's) stays; CR 603.2: Bob, the enchanted Bear's controller, is an opponent
    // too: his Doom cast at Alice's Elf destroys his own Bear instead
    @Test
    fun detainedLeavesATargetItCantChange() = scenario(players = 3) {
        bob.battlefield(Plain.bear, "Swamp")
        bob.hand(Plain.doom)
        alice.battlefield(detained, Plain.elf)
        attach(detained, Plain.bear)
        carol.battlefield("Island")
        carol.hand(missive)
        carol.library("Forest", "Forest", "Forest")
        turn(1, carol)
        carol.casts(missive, target = "carol")
        resolveAll()
        expect { carol.hand.size shouldBe 2 }
        carol.passes()
        alice.passes()
        bob.casts(Plain.doom, target = Plain.elf)
        resolveAll()
        expect {
            Plain.elf.zone shouldBe Zone.Battlefield
            Plain.bear.zone shouldBe Zone.Graveyard
        }
    }

    // CR 115.1, 608.2d: Carol, the target opponent, chooses; she declines, so Alice mills an Ogre, a Forest and a Giant (CR 701.17a) and the
    // Gearhulk deals Carol their total mana value, 3 + 0 + 5 (CR 202.3, 701.17c); Bob, not targeted, isn't asked and takes nothing
    @Test
    fun volatileGearhulkDeclinedMillsAndDealsTheirTotalManaValue() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(volatileGearhulk)
        alice.library(Plain.ogre, "Forest", Plain.giant, Plain.bear)
        alice.casts(volatileGearhulk)
        resolveAll()
        targets("carol")
        resolveAll()
        assertEquals(carol.id, decision<Decision.May>().player)
        answer(Answer.YesNo(false))
        resolveAll()
        expect {
            carol.life shouldBe 12
            bob.life shouldBe 20
            alice.graveyard.names.toSet() shouldBe setOf("Steppe Ogre", "Forest", "Steppe Giant")
            alice.library.names shouldBe listOf("Steppe Bear")
            alice.hand.size shouldBe 0
        }
    }

    // CR 608.2c: Carol lets Alice draw three; nothing is milled and no damage dealt
    @Test
    fun volatileGearhulkAcceptedDraws() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(volatileGearhulk)
        alice.library(Plain.ogre, "Forest", Plain.giant, Plain.bear)
        alice.casts(volatileGearhulk)
        resolveAll()
        targets("carol")
        resolveAll()
        answer(Answer.YesNo(true))
        resolveAll()
        expect {
            carol.life shouldBe 20
            alice.hand.size shouldBe 3
            alice.graveyard.size shouldBe 0
        }
    }

    // CR 608.2h: the Turtle with two +1/+1 counters (3/6) is destroyed and Alice gains its toughness as it last existed on the battlefield, 6,
    // not the card's printed 4
    @Test
    fun venomousGearhulkGainsTheDestroyedCreaturesLastToughness() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(venomousGearhulk)
        bob.battlefield(Plain.turtle, counters = listOf(p1p1 to 2))
        alice.casts(venomousGearhulk)
        resolveAll()
        targetsIfAsked(Plain.turtle)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            Plain.turtle.zone shouldBe Zone.Graveyard
            alice.life shouldBe 26
        }
    }

    // CR 702.12b, 608.2c: an indestructible creature isn't destroyed, so no creature was "destroyed this way" and Alice gains nothing
    @Test
    fun venomousGearhulkGainsNothingWhenNothingIsDestroyed() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(venomousGearhulk)
        bob.battlefield(stalwart)
        alice.casts(venomousGearhulk)
        resolveAll()
        targetsIfAsked(stalwart)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            stalwart.zone shouldBe Zone.Battlefield
            alice.life shouldBe 20
        }
    }

    // CR 613.4c: another Dwarf gets +1/+1, Brakka itself doesn't; CR 208.3: a Vehicle not crewed isn't a creature and has no power or toughness;
    // crewed (CR 702.122a), it has its printed 3/2 (CR 301.7b) and gets +1/+1
    @Test
    fun brakkaPumpsAVehicleOnlyWhileItIsACreature() = scenario {
        alice.battlefield(brakka, dwarf, wagon)
        expect {
            dwarf.power shouldBe 2
            brakka.power shouldBe 3
            wagon.power shouldBe null
        }
        alice.activates(wagon, choosing = listOf(dwarf))
        resolveAll()
        expect {
            wagon.power shouldBe 4
            wagon.toughness shouldBe 3
        }
    }

    // CR 701.26a: tapped to crew, Brakka becomes tapped; CR 107.3f: X is chosen as it is paid, 3; CR 701.20a, 401.4: of the top three, the Dwarf
    // and the Vehicle go to Alice's hand and the Forest to the bottom, under the Bear that stayed on top
    @Test
    fun brakkaTappedRevealsXAndKeepsDwarvesAndVehicles() = scenario {
        alice.battlefield(brakka, wagon, "Mountain", "Mountain", "Mountain")
        alice.library(dwarf, colossus, "Forest", Plain.bear)
        alice.activates(wagon, choosing = listOf(brakka))
        resolveAll()
        may(true)
        answer(Answer.Number(3))
        payIfAsked()
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf("Gearyard Dwarf", "Gearyard Colossus")
            alice.library.names shouldBe listOf("Steppe Bear", "Forest")
            wagon.power shouldBe 4
        }
    }

    // CR 611.2b: until Alice's next turn, Bob's Sprout gets -3/-0 and its activated abilities can't be activated, its mana ability too (CR 602.5,
    // 605.1a), on Alice's turn and on Bob's; CR 514.2: on Alice's next turn both end
    @Test
    fun orvinsPlusOneLocksACreaturesAbilitiesUntilYourNextTurn() = scenario {
        alice.battlefield(orvin, counters = listOf(CounterKind.Loyalty to 3))
        alice.library("Plains", "Plains")
        bob.battlefield(sprout)
        bob.library("Forest", "Forest")
        alice.activates(orvin, ability = 0, target = sprout)
        resolveAll()
        expect {
            sprout.power shouldBe -2
            sprout.toughness shouldBe 1
            orvin.counters(CounterKind.Loyalty) shouldBe 4
        }
        alice.passes()
        assertFailsWith<IllegalArgumentException> { bob.activates(sprout) }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertFailsWith<IllegalArgumentException> { bob.activates(sprout) }
        expect { sprout.power shouldBe -2 }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { sprout.power shouldBe 1 }
        alice.passes()
        bob.activates(sprout)
        expect { sprout.tapped shouldBe true }
    }

    // CR 114.2, 502.3: with the emblem, each of Alice's opponents (Bob, then Carol) untaps only the two permanents he or she chooses; Alice, its
    // owner, untaps all hers
    @Test
    fun orvinsEmblemLimitsEachOpponentsUntapStep() = scenario(players = 3) {
        alice.battlefield(orvin, counters = listOf(CounterKind.Loyalty to 7))
        alice.battlefield("Plains", "Plains", "Plains", tapped = true)
        bob.battlefield("Forest", "Forest", "Forest", tapped = true)
        carol.battlefield("Island", "Island", "Island", tapped = true)
        alice.library(Plain.ogre)
        bob.library(Plain.bear)
        carol.library(Plain.elf)
        alice.activates(orvin, ability = 2)
        resolveAll()
        advanceTo(TurnStep.End)
        allPass()
        val d = decision<Decision.ChooseObjects>()
        assertEquals(bob.id, d.player)
        assertEquals(2, d.max)
        bob.chooses("Forest", "Forest")
        expect { untapped(bob, "Forest") shouldBe 2 }
        advanceTo(TurnStep.End, turn = 2)
        allPass()
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        carol.chooses("Island", "Island")
        expect { untapped(carol, "Island") shouldBe 2 }
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect { untapped(alice, "Plains") shouldBe 3 }
    }

    // CR 603.4, 202.3: Alice's Idol and Bob's Trinket tie for the greatest mana value (2), so Alice draws in her upkeep
    @Test
    fun tavekDrawsWhenTiedForTheGreatestManaValue() = scenario(players = 3) {
        alice.battlefield(tavek, Plain.idol)
        alice.library("Island", "Island")
        bob.battlefield(trinket)
        turn(3, carol, step = TurnStep.End)
        allPass()
        resolveAll()
        expect {
            state.turn.step shouldBe TurnStep.Upkeep
            alice.hand.size shouldBe 1
        }
    }

    // CR 603.4: Bob's Golem (3) has a greater mana value than Alice's Idol (2): no card
    @Test
    fun tavekDrawsNothingWhenAnotherArtifactIsGreater() = scenario {
        alice.battlefield(tavek, Plain.idol)
        alice.library("Island", "Island", "Island")
        bob.battlefield(Plain.golem)
        turn(2, bob, step = TurnStep.End)
        allPass()
        resolveAll()
        expect {
            state.turn.step shouldBe TurnStep.Upkeep
            alice.hand.size shouldBe 0
        }
    }

    // CR 603.4: with no artifact on the battlefield, Alice controls no artifact with the greatest mana value: no card (the greatest of none isn't
    // a tie of Alice's)
    @Test
    fun tavekDrawsNothingWithNoArtifacts() = scenario {
        alice.battlefield(tavek)
        alice.library("Island", "Island", "Island")
        turn(2, bob, step = TurnStep.End)
        allPass()
        resolveAll()
        expect {
            state.turn.step shouldBe TurnStep.Upkeep
            alice.hand.size shouldBe 0
        }
    }

    // CR 608.2g, 118.9: the revealed Bear (2) has a lesser mana value than the Ogre (3) whose casting triggered Ishani: cast free, it resolves first;
    // CR 603.2: casting it, Alice's second spell this turn, doesn't trigger Ishani again
    @Test
    fun ishaniCastsALesserRevealedSpellFree() = scenario {
        alice.battlefield(ishani, "Mountain", "Mountain", "Mountain")
        alice.hand(Plain.ogre)
        alice.library(Plain.bear, Plain.giant)
        alice.casts(Plain.ogre)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Battlefield
            Plain.ogre.zone shouldBe Zone.Battlefield
            alice.library.names shouldBe listOf("Steppe Giant")
            alice.hand.size shouldBe 0
        }
    }

    // CR 608.2c: the revealed Hawk's mana value (2) isn't less than the Bear's (2): even trying, Alice can't cast it, so it goes to her hand
    @Test
    fun ishaniPutsAnEqualManaValueCardIntoYourHand() = scenario {
        alice.battlefield(ishani, "Forest", "Forest")
        alice.hand(Plain.bear)
        alice.library(Plain.flyer, Plain.giant)
        alice.casts(Plain.bear)
        resolveAll()
        triesTheFreeCast()
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf("Steppe Hawk")
            Plain.bear.zone shouldBe Zone.Battlefield
        }
    }

    // CR 608.2c, 305.1: a land isn't a spell and can't be cast, so it goes to Alice's hand
    @Test
    fun ishaniPutsALandIntoYourHand() = scenario {
        alice.battlefield(ishani, "Forest", "Forest")
        alice.hand(Plain.bear)
        alice.library("Island", Plain.giant)
        alice.casts(Plain.bear)
        resolveAll()
        triesTheFreeCast()
        resolveAll()
        expect { alice.hand.names shouldBe listOf("Island") }
    }

    // CR 122.1, 608.2d: Bob has poison and energy counters; Alice chooses poison and he gets a third
    @Test
    fun vivificationEngineGivesAPlayerAnotherCounterOfTheChosenKind() = scenario {
        alice.battlefield(vivification, "Island", "Island", "Island")
        bob.counters(CounterKind.Poison, 2)
        bob.counters(CounterKind.Energy, 1)
        alice.activates(vivification, ability = 0, target = "bob")
        resolveAll()
        option("poison")
        resolveAll()
        expect {
            bob.counters(CounterKind.Poison) shouldBe 3
            bob.counters(CounterKind.Energy) shouldBe 1
        }
    }

    // CR 122.6: another +1/+1 counter given to Alice's Bear triggers the first ability; CR 118.12: {1} paid, a Servo is created
    @Test
    fun vivificationEngineCounterOnYourPermanentMakesAServo() = scenario {
        alice.battlefield(vivification, "Island", "Island", "Island", "Island")
        alice.battlefield(Plain.bear, counters = listOf(p1p1 to 1))
        alice.activates(vivification, ability = 0, target = Plain.bear)
        resolveAll()
        may(true)
        payIfAsked()
        resolveAll()
        expect {
            Plain.bear.counters(p1p1) shouldBe 2
            tokens("Servo Token").size shouldBe 1
        }
    }

    // CR 107.14, 107.1b: Alice has one energy and gets two; she pays all three and the Giant gets -3/-3 until end of turn (CR 613.4c)
    @Test
    fun expireEarlyShrinksByTheEnergyPaid() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(expire)
        alice.counters(CounterKind.Energy, 1)
        bob.battlefield(Plain.giant)
        alice.casts(expire, target = Plain.giant)
        resolveAll()
        val n = decision<Decision.ChooseNumber>()
        assertEquals(3, n.max)
        answer(Answer.Number(3))
        resolveAll()
        expect {
            Plain.giant.power shouldBe 2
            Plain.giant.toughness shouldBe 2
            alice.counters(CounterKind.Energy) shouldBe 0
        }
    }

    // CR 120.3: Alice has the Ogre exiled from her library deal its mana value, 3, to Bob's Bear; CR 608.2c: then she may not play the Ogre
    @Test
    fun flickerOfInventionDealsTheExiledCardsManaValue() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(flicker)
        alice.library(Plain.ogre, "Forest")
        bob.battlefield(Plain.bear)
        alice.casts(flicker, target = Plain.bear)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Graveyard
            Plain.ogre.zone shouldBe Zone.Exile
        }
        assertFailsWith<IllegalArgumentException> { alice.casts(Plain.ogre) }
    }

    // CR 608.2c, 611.2a: declining the damage, Alice may cast the exiled Ogre this turn, paying its mana cost (CR 601.2)
    @Test
    fun flickerOfInventionDeclinedLetsYouPlayTheExiledCard() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(flicker)
        alice.library(Plain.ogre, "Island")
        bob.battlefield(Plain.bear)
        alice.casts(flicker, target = Plain.bear)
        resolveAll()
        may(false)
        resolveAll()
        alice.casts(Plain.ogre)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Battlefield
            Plain.ogre.zone shouldBe Zone.Battlefield
        }
    }

    // aer fixes, CR 118.12, 615.1: Bob's enchantment prevents the damage; Alice still chose to have it dealt, so she may not play the Ogre
    @Test
    fun flickerOfInventionsPreventedDamageWasStillChosen() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(flicker)
        alice.library(Plain.ogre, "Forest")
        bob.battlefield(Plain.bear, hall)
        alice.casts(flicker, target = Plain.bear)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Battlefield
            Plain.ogre.zone shouldBe Zone.Exile
        }
        assertFailsWith<IllegalArgumentException> { alice.casts(Plain.ogre) }
    }

    // aer fixes, CR 118.12, 118.5, 120.8: a land's mana value is 0 and no damage is dealt, but Alice chose to have it dealt: she may not play the land
    @Test
    fun flickerOfInventionsZeroDamageWasStillChosen() = scenario {
        alice.battlefield("Mountain")
        alice.hand(flicker)
        alice.library("Forest", "Island")
        bob.battlefield(Plain.bear)
        alice.casts(flicker, target = Plain.bear)
        resolveAll()
        may(true)
        resolveAll()
        expect { "Forest".zone shouldBe Zone.Exile }
        assertFailsWith<IllegalArgumentException> { alice.plays("Forest") }
    }

    // CR 608.2c, 305.1: declining, she may play the exiled land this turn
    @Test
    fun flickerOfInventionDeclinedLetsYouPlayTheExiledLand() = scenario {
        alice.battlefield("Mountain")
        alice.hand(flicker)
        alice.library("Forest", "Island")
        bob.battlefield(Plain.bear)
        alice.casts(flicker, target = Plain.bear)
        resolveAll()
        may(false)
        resolveAll()
        alice.plays("Forest")
        expect { "Forest".zone shouldBe Zone.Battlefield }
    }
}
