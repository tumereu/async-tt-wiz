package arcanum.engine.sets.frf

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.RandomKind
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.modes
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** FRF chunk 09: a token copying a creature just returned to its owner's hand, a creature destroyed only if it was dealt damage, a card returned attacking
 * another player, blocking limits, an Equipment moving itself, sacrifices at upkeep or of colored permanents, and permanents kept tapped. */
class FrfChunk09ColorsModesAndMovesScenariosTest {
    private val beastcaller = Cards.invent("Oakhide Beastcaller", "{2}{G}", "Creature — Dog Shaman",
        "At the beginning of your upkeep, draw a card if you control the creature with the greatest toughness or tied for the greatest toughness.", "2/1")
    private val aurochs = Cards.invent("Vanguard Aurochs", "{4}{G}", "Creature — Beast", """
        This creature can't be blocked by more than one creature.
        Each creature you control with a +1/+1 counter on it can't be blocked by more than one creature.
    """.trimIndent(), "3/4")
    private val blade = Cards.invent("Blade of the Exalted Name", "{2}", "Artifact — Equipment", """
        Equipped creature gets +3/+2.
        Whenever a legendary creature you control enters, you may attach this Equipment to it.
        Equip {4} ({4}: Attach to target creature you control. Equip only as a sorcery.)
    """.trimIndent())
    private val anzha = Cards.invent("Anzha, Grinning at the Grave", "{2}{R}", "Legendary Creature — Human Warrior", """
        First strike
        Whenever Anzha attacks, you may pay {W/B}{W/B}. If you do, return target creature card with power 2 or less from your graveyard to the battlefield tapped and attacking.
    """.trimIndent(), "3/2")
    private val krotiq = Cards.invent("Burrow-Lurking Krotiq", "{5}{G}", "Creature — Insect", """
        Trample
        When this creature enters, return another creature you control to its owner's hand.
    """.trimIndent(), "5/5")
    private val rousing = Cards.invent("Dreadful Rousing", "{4}{B}", "Sorcery",
        "Return target creature card from your graveyard to the battlefield. If it's a Dragon, put two +1/+1 counters on it.")
    private val wyrmling = Cards.invent("Stormshriek Wyrmling", "{4}{R}", "Creature — Dragon", """
        Flying, trample, haste
        At the beginning of the end step, this creature's owner shuffles it into their library.
    """.trimIndent(), "5/5")
    private val usurp = Cards.invent("Usurp the Shape", "{4}{U}{U}", "Instant",
        "Return target creature to its owner's hand. You create a token that's a copy of that creature.")
    private val knifehand = Cards.invent("Cowled Knifehand", "{2}{B}", "Creature — Human Assassin", """
        When this creature enters, choose one —
        • Put a +1/+1 counter on this creature.
        • Destroy target creature that was dealt damage this turn.
    """.trimIndent(), "1/2")
    private val scroll = Cards.invent("Scroll of the Old Masters", "{2}", "Artifact", """
        Whenever you cast a noncreature spell, put a lore counter on this artifact.
        {3}, {T}: Target creature you control gets +1/+1 until end of turn for each lore counter on this artifact.
    """.trimIndent())
    private val cask = Cards.invent("Goblin Powder Cask", "{4}", "Artifact", """
        At the beginning of your upkeep, sacrifice this artifact.
        When this artifact is put into a graveyard from the battlefield, it deals 3 damage to any target.
    """.trimIndent())
    private val construct = Cards.invent("Construct of the Spirit Dragon", "{4}", "Artifact Creature — Construct",
        "When this creature enters, sacrifice a permanent that's one or more colors.", "4/5")
    private val orjutai = Cards.invent("Orjutai, Winter's Soul", "{5}{W}{U}", "Legendary Creature — Dragon", """
        Flying, vigilance
        Whenever a Dragon you control attacks, tap target nonland permanent an opponent controls. That permanent doesn't untap during its controller's next untap step.
    """.trimIndent(), "5/6")

    private val mimic = Cards.invent("Frf09 Mimic", "{0}", "Creature — Shapeshifter", "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val champion = Cards.invent("Frf09 Champion", "{0}", "Legendary Creature — Human Soldier", "", "1/1")

    private fun ref(id: ObjectId) = CardRef(id, "token")
    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.names(ids: List<ObjectId>): Set<String?> = ids.map { nameOf(state.objOrThrow(it)) }.toSet()

    // ---- Usurp the Shape

    // CR 608.2h, 707.2: "that creature" went to a hidden zone, so the token copies it as it last existed on the battlefield: a copy of the Giant, not the
    // Mimic card now in hand
    @Test
    fun theTokenCopiesACopyAsItLastExisted() = scenario {
        alice.battlefield(*lands("Island", 6))
        bob.battlefield(Plain.giant)
        alice.hand(mimic, usurp)
        alice.casts(mimic)
        playOut(Plain.giant)
        alice.casts(usurp, target = mimic)
        allPass()
        val token = tokens(Plain.giant).single()
        expect {
            alice.hand has mimic
            ref(token).power shouldBe 5
            ref(token).toughness shouldBe 5
            ref(token).controller shouldBe alice.id
        }
    }

    // CR 707.2: neither counters nor the effect of another spell are copied; CR 111.2: the caster's token, the card in its owner's hand.
    // Then CR 111.7, 608.2h: a token returned to hand ceases to exist and is copied all the same
    @Test
    fun theTokenIsYoursWithoutCountersAndCanItselfBeUsurped() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 12), "Forest")
        carol.battlefield(Plain.bear, counters = listOf(Plain.p1p1 to 2))
        alice.hand(usurp, usurp, Plain.pump)
        alice.casts(Plain.pump, target = Plain.bear)
        allPass()
        expect { Plain.bear.power shouldBe 5 }
        alice.casts(usurp, target = Plain.bear)
        allPass()
        val first = tokens(Plain.bear).single()
        expect {
            carol.hand has Plain.bear
            ref(first).controller shouldBe alice.id
            ref(first).power shouldBe 2
            ref(first).counters(Plain.p1p1) shouldBe 0
        }
        alice.casts(usurp, target = Plain.bear)
        allPass()
        val second = tokens(Plain.bear).single()
        assertNotEquals(first, second)
        expect {
            ref(second).power shouldBe 2
            alice.hand.isEmpty()
        }
    }

    // CR 608.2b: with its only target gone the spell does nothing, so no token
    @Test
    fun noTokenWhenTheTargetIsGone() = scenario {
        alice.battlefield(*lands("Island", 6))
        bob.battlefield(Plain.bear, "Swamp")
        alice.hand(usurp)
        bob.hand(Plain.doom)
        alice.casts(usurp, target = Plain.bear)
        alice.passes()
        bob.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        assertEquals(emptyList(), tokens(Plain.bear))
        expect { bob.graveyard has Plain.bear; alice.graveyard has usurp }
    }

    // ---- Cowled Knifehand

    // CR 120.3, 608.2i: only the creature that was dealt damage this turn can be the target
    @Test
    fun knifehandDestroysOnlyADamagedCreature() = scenario(players = 3) {
        alice.battlefield("Mountain", *lands("Swamp", 3))
        bob.battlefield(Plain.ogre)
        carol.battlefield(Plain.giant)
        alice.hand(Plain.shock, knifehand)
        alice.casts(Plain.shock, target = Plain.ogre)
        allPass()
        alice.casts(knifehand)
        allPass()
        modes(1)
        (pending as? Decision.Targets)?.let {
            assertEquals(listOf(target(Plain.ogre)), it.options)
            targets(Plain.ogre)
        }
        resolveAll()
        expect {
            bob.graveyard has Plain.ogre
            carol.battlefield has Plain.giant
            knifehand.power shouldBe 1
        }
    }

    // CR 700.2b: damage dealt to a player, or by a creature, doesn't make that creature one that was dealt damage: the mode has no target and can't be chosen
    @Test
    fun knifehandCannotDestroyACreatureThatOnlyDealtDamage() = scenario {
        alice.battlefield(Plain.pinger, *lands("Swamp", 3))
        bob.battlefield(Plain.ogre)
        alice.hand(knifehand)
        alice.activates(Plain.pinger, target = "bob")
        allPass()
        expect { bob.life shouldBe 19 }
        alice.casts(knifehand)
        allPass()
        val options = decision<Decision.Modes>().options
        assertTrue(options[0].available)
        assertFalse(options[1].available)
        modes(0)
        resolveAll()
        expect { knifehand.power shouldBe 2; knifehand.toughness shouldBe 3 }
    }

    // ---- Attacking and blocking

    // CR 118.12 (paid on resolution, hybrid mana with either color), 508.4 (Alice chooses whom it attacks), 508.3a (it was never declared as an attacker)
    @Test
    fun anzhaReturnsASmallCreatureAttackingAnotherPlayer() = scenario(players = 3) {
        alice.battlefield(anzha, "Swamp", "Plains")
        alice.graveyard(Plain.elf, Plain.giant)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(anzha, defender = "bob")
        playOut(Plain.elf)
        val asked = decision<Decision.Targets>()
        assertEquals(alice.id, asked.player)
        assertEquals(setOf<TargetRef>(TargetRef.Player(bob.id), TargetRef.Player(carol.id)), asked.options.toSet())
        targets("carol")
        resolveAll()
        expect {
            alice.battlefield has Plain.elf
            Plain.elf.tapped shouldBe true
            "Swamp".tapped shouldBe true
            "Plains".tapped shouldBe true
            alice.graveyard has Plain.giant
        }
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 17; carol.life shouldBe 19 }
    }

    // CR 118.12: without paying, the card stays in the graveyard
    @Test
    fun anzhaReturnsNothingUnpaid() = scenario {
        alice.battlefield(anzha, "Swamp", "Plains")
        alice.graveyard(Plain.elf)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(anzha)
        playOut(Plain.elf, may = false)
        assertEquals(null, pending)
        expect { alice.graveyard has Plain.elf; "Swamp".tapped shouldBe false }
    }

    // CR 509.1b: one blocker at most for the Aurochs itself and for a creature with a +1/+1 counter; a creature without one can be blocked by two
    @Test
    fun aurochsAndCreaturesWithCountersTakeOneBlocker() {
        fun attack(block: Scenario.() -> Unit) = scenario {
            alice.battlefield(aurochs, Plain.giant)
            alice.battlefield(Plain.turtle, counters = listOf(Plain.p1p1 to 1))
            bob.battlefield(Plain.bear, Plain.ogre, Plain.elf)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(aurochs, Plain.giant, Plain.turtle)
            advanceTo(TurnStep.DeclareBlockers)
            block()
        }
        attack { assertFailsWith<IllegalArgumentException> { bob.blocks(Plain.bear to aurochs, Plain.ogre to aurochs) } }
        attack { assertFailsWith<IllegalArgumentException> { bob.blocks(Plain.bear to Plain.turtle, Plain.ogre to Plain.turtle) } }
        attack { bob.blocks(Plain.bear to Plain.giant, Plain.ogre to Plain.giant, Plain.elf to aurochs) }
    }

    // CR 508.3a (one trigger for each attacking Dragon), 502.3: each permanent stays tapped through its own controller's next untap step only
    @Test
    fun eachAttackingDragonKeepsAPermanentTapped() = scenario(players = 3) {
        listOf(alice, bob, carol).forEach { it.library(*lands("Plains", 6)) }
        alice.battlefield(orjutai, Plain.dragon, Plain.bear)
        bob.battlefield(Plain.ogre, "Island")
        carol.battlefield(Plain.golem)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(orjutai, Plain.dragon, Plain.bear, defender = "bob")
        (pending as? Decision.OrderTriggers)?.let { d -> answer(Answer.Order(d.triggers.map { it.index })) }
        assertEquals(setOf(target(Plain.ogre), target(Plain.golem)), decision<Decision.Targets>().options.toSet())
        targets(Plain.ogre)
        targets(Plain.golem)
        assertEquals(2, state.stack.size)
        resolveAll()
        expect {
            Plain.ogre.tapped shouldBe true
            Plain.golem.tapped shouldBe true
            orjutai.tapped shouldBe false
            Plain.dragon.tapped shouldBe true
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { Plain.ogre.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { Plain.golem.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 5)
        expect { Plain.ogre.tapped shouldBe false; Plain.golem.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 6)
        expect { Plain.golem.tapped shouldBe false }
    }

    // ---- Beginning of upkeep

    // CR 603.4: not an intervening "if": the ability triggers whatever the toughnesses are, and the tie or the greatest is judged only as it resolves
    @Test
    fun beastcallerJudgesTheGreatestToughnessAsItResolves() {
        // tied with Carol's Turtle
        scenario(players = 3) {
            alice.battlefield(beastcaller, Plain.wall)
            carol.battlefield(Plain.turtle)
            alice.library("Plains")
            beginStep(TurnStep.Upkeep, active = alice)
            resolveStack()
            expect { alice.hand has "Plains" }
        }
        // Bob's Giant is tougher
        scenario(players = 3) {
            alice.battlefield(beastcaller, Plain.wall)
            bob.battlefield(Plain.giant)
            alice.library("Plains")
            beginStep(TurnStep.Upkeep, active = alice)
            assertEquals(1, state.stack.size)
            resolveStack()
            expect { alice.hand.isEmpty() }
        }
        // the Giant leaves before the ability resolves
        scenario(players = 3) {
            alice.battlefield(beastcaller, Plain.wall)
            bob.battlefield(Plain.giant)
            alice.library("Plains")
            beginStep(TurnStep.Upkeep, active = alice)
            move(Plain.giant, Zone.Graveyard)
            resolveStack()
            expect { alice.hand has "Plains" }
        }
    }

    // CR 701.21a, 603.6c: sacrificed in its controller's upkeep, the artifact deals its damage from the graveyard
    @Test
    fun caskIsSacrificedAndGoesOff() = scenario(players = 3) {
        alice.battlefield(cask)
        beginStep(TurnStep.Upkeep, active = bob)
        assertTrue(state.stack.isEmpty(), "not in Bob's upkeep")
        beginStep(TurnStep.Upkeep, active = alice)
        playOut("carol")
        expect {
            alice.graveyard has cask
            carol.life shouldBe 17
            bob.life shouldBe 20
        }
    }

    // ---- Permanents entering

    // CR 603.6a, 701.3a: the Blade leaves the creature it's on for a legendary one that enters, not for others
    @Test
    fun bladeMovesToALegendaryCreature() = scenario {
        alice.battlefield(blade, Plain.bear, "Forest")
        attach(blade, Plain.bear)
        alice.hand(champion, Plain.elf)
        alice.casts(Plain.elf)
        allPass()
        assertTrue(state.stack.isEmpty() && pending == null, "the Elf isn't legendary")
        alice.casts(champion)
        resolveAll()
        assertEquals(alice.id, decision<Decision.May>().player)
        answer(Answer.YesNo(true))
        resolveAll()
        expect {
            champion.power shouldBe 4
            champion.toughness shouldBe 3
            Plain.bear.power shouldBe 2
        }
    }

    // CR 701.3b: with the legendary creature gone the Blade can't be attached to it, and stays where it is
    @Test
    fun bladeStaysWhenTheLegendaryCreatureIsGone() = scenario {
        alice.battlefield(blade, Plain.bear, "Swamp")
        attach(blade, Plain.bear)
        alice.hand(champion, Plain.doom)
        alice.casts(champion)
        allPass()
        assertEquals(1, state.stack.size)
        alice.casts(Plain.doom, target = champion)
        playOut()
        expect {
            alice.graveyard has champion
            Plain.bear.power shouldBe 5
            Plain.bear.toughness shouldBe 4
        }
    }

    // CR 608.2d: another creature you control, chosen on resolution, to its owner's hand; with no other creature nothing happens
    @Test
    fun krotiqReturnsAnotherCreatureToItsOwner() {
        scenario {
            alice.battlefield(*lands("Forest", 6), Plain.elf)
            bob.battlefield(Plain.bear, Plain.ogre)
            effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(Plain.bear), duration = Duration.Indefinitely)
            alice.hand(krotiq)
            alice.casts(krotiq)
            resolveAll()
            assertEquals(setOf<String?>(Plain.elf, Plain.bear), names(decision<Decision.ChooseObjects>().options))
            alice.chooses(Plain.bear)
            expect { bob.hand has Plain.bear; alice.battlefield has krotiq; alice.battlefield has Plain.elf }
        }
        scenario {
            alice.battlefield(*lands("Forest", 6))
            bob.battlefield(Plain.ogre)
            alice.hand(krotiq)
            alice.casts(krotiq)
            resolveAll()
            expect { alice.battlefield has krotiq; bob.battlefield has Plain.ogre }
        }
    }

    // CR 105.2, 205.2a: only colored permanents you control, of any type; the Construct, itself colorless, isn't one, so with no other nothing is sacrificed
    @Test
    fun constructTakesAColoredPermanent() {
        scenario {
            alice.battlefield(*lands("Plains", 4), Plain.golem, Plain.bear, Plain.charm)
            bob.battlefield(Plain.ogre)
            alice.hand(construct)
            alice.casts(construct)
            resolveAll()
            assertEquals(setOf<String?>(Plain.bear, Plain.charm), names(decision<Decision.ChooseObjects>().options))
            alice.chooses(Plain.charm)
            expect { alice.graveyard has Plain.charm; alice.battlefield has Plain.bear }
        }
        scenario {
            alice.battlefield(*lands("Plains", 4), Plain.golem)
            alice.hand(construct)
            alice.casts(construct)
            resolveAll()
            assertEquals(null, pending)
            expect { alice.graveyard.isEmpty(); alice.battlefield has construct; alice.battlefield has Plain.golem }
        }
    }

    // CR 400.7j, 122.1: the counters go on the permanent the card became, only if it's a Dragon
    @Test
    fun rousingGivesCountersToADragonOnly() {
        for ((creature, expected) in listOf(Plain.dragon to 2, Plain.ogre to 0)) scenario {
            alice.battlefield(*lands("Swamp", 5))
            alice.graveyard(creature)
            alice.hand(rousing)
            alice.casts(rousing, target = creature)
            allPass()
            expect {
                creature.zone shouldBe Zone.Battlefield
                creature.counters(Plain.p1p1) shouldBe expected
            }
        }
    }

    // ---- End step and counters

    // CR 513.1, 701.24a: in any player's end step, into the library of its owner, not of the player controlling it
    @Test
    fun wyrmlingGoesToItsOwnersLibrary() = scenario(players = 3) {
        turn(active = carol)
        bob.battlefield(wyrmling)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(wyrmling), duration = Duration.Indefinitely)
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            bob.library has wyrmling
            alice.library lacks wyrmling
        }
    }

    // CR 701.24c: the library is shuffled even if the creature is no longer there to go into it (608.2h: its last owner's)
    @Test
    fun theLibraryIsShuffledWithoutTheWyrmling() = scenario {
        var shuffled = 0
        random({ kind: RandomKind -> shuffled++; Answer.RandomObjects((kind as RandomKind.Objects).among.reversed()) })
        alice.battlefield(wyrmling, "Swamp")
        alice.library("Island", "Forest")
        alice.hand(Plain.doom)
        advanceTo(TurnStep.End)
        assertEquals(1, state.stack.size)
        alice.casts(Plain.doom, target = wyrmling)
        resolveAll()
        assertEquals(1, shuffled)
        expect { alice.graveyard has wyrmling; alice.library lacks wyrmling }
        assertEquals(listOf<String?>("Forest", "Island"), alice.library.names)
    }

    // CR 608.2h, 611.2d: X is counted as the ability resolves and doesn't grow with a later counter; a creature spell adds none
    @Test
    fun scrollCountsItsLoreAsItResolves() = scenario {
        alice.battlefield(scroll, Plain.bear, *lands("Plains", 6), "Forest")
        alice.hand(Plain.heal, Plain.heal, Plain.heal, Plain.elf)
        repeat(2) { alice.casts(Plain.heal); resolveAll() }
        alice.casts(Plain.elf)
        resolveAll()
        expect { scroll.counters(CounterKind.Lore) shouldBe 2 }
        alice.activates(scroll, target = Plain.bear)
        resolveAll()
        expect { Plain.bear.power shouldBe 4; Plain.bear.toughness shouldBe 4 }
        alice.casts(Plain.heal)
        resolveAll()
        expect {
            scroll.counters(CounterKind.Lore) shouldBe 3
            Plain.bear.power shouldBe 4
            scroll.zone shouldBe Zone.Battlefield
        }
    }
}
