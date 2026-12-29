package arcanum.engine.sets.ori

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.modes
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Magic Origins chunk 10: damage, destroying, discarding, untapping, drawing and gaining life, played. */
class OriChunk10DamageDestroyDrawLifeScenariosTest {
    private val volley = Cards.invent("Volley of Thornshot", "{G}", "Instant",
        "Volley of Thornshot deals 3 damage divided as you choose among one, two, or three target creatures with flying.")
    private val pact = Cards.invent("Pact of Four Debts", "{2}{B}{B}", "Enchantment", """
        At the beginning of your upkeep, choose one that hasn't been chosen —
        • This enchantment deals 4 damage to any target and you gain 4 life.
        • Target opponent discards two cards.
        • Draw two cards.
        • You lose the game.
    """)
    private val lattice = Cards.invent("Cogwork Aether Lattice", "{2}{R}", "Enchantment",
        "Tap two untapped artifacts you control: This enchantment deals 1 damage to any target.")
    private val gearwright = Cards.invent("Hermit Gearwright", "{2}{U}{R}", "Creature — Human Artificer",
        "Haste (This creature can attack and {T} as soon as it comes under your control.)\n" +
            "When this creature enters, you may have it deal damage to target creature equal to the number of artifacts you control.", "2/3")
    private val rambler = Cards.invent("Cinderback Rambler", "{5}{R}", "Creature — Elemental",
        "{2}{R}: This creature deals 1 damage to target player or planeswalker.", "6/4")
    private val reclaiming = Cards.invent("Grim Reclaiming", "{4}{B}", "Instant",
        "Destroy target non-Zombie creature. It can't be regenerated. Return up to one target Zombie card from your graveyard to your hand.")
    private val penitent = Cards.invent("Illumined Penitent", "{1}{W}", "Creature — Cat Monk",
        "When this creature enters, you may destroy target enchantment.", "1/1")
    private val mystic = Cards.invent("Bridgeshade Mystic", "{2}{B}", "Creature — Elf Shaman",
        "When this creature dies, target opponent discards a card.", "3/1")
    private val colossus = Cards.invent("Tollgate Colossus", "{7}", "Artifact Creature — Golem",
        "This creature doesn't untap during your untap step.\n{7}: Untap this creature.\n" +
            "Whenever this creature attacks, it deals 7 damage to target creature defending player controls.", "7/7")
    private val phial = Cards.invent("Stillwater Phial", "{2}", "Artifact",
        "When this artifact enters, draw a card.\n{1}, {T}, Sacrifice this artifact: Target creature can't attack or block this turn.")
    private val wyrm = Cards.invent("Grasping Wyrm", "{2}{R}{R}", "Creature — Dragon",
        "Flying\nAt the beginning of your draw step, draw an additional card.\nAt the beginning of your end step, discard your hand.", "4/4")
    private val sneak = Cards.invent("Gossamer Sneak", "{U}", "Creature — Faerie Rogue",
        "Flying\nWhen this creature enters, if you control another creature named Gossamer Sneak, draw a card.", "1/1")
    private val attendant = Cards.invent("Rune-Cut Attendant", "{2}", "Artifact Creature — Construct",
        "When this creature dies, each player draws a card.", "2/2")
    private val cleric = Cards.invent("Cleric of the Leading Order", "{1}{W}", "Creature — Human Cleric",
        "When this creature enters, you gain 2 life for each creature you control named Cleric of the Leading Order.", "2/2")
    private val palms = Cards.invent("Mending Palms", "{2}{W}", "Sorcery", "Target player gains 4 life.\nDraw a card.")

    private val boar = Cards.invent("Bramble Boar O10", "{1}{G}", "Creature — Boar", "", "2/2")
    private val ogre = Cards.invent("Quarry Ogre O10", "{3}{R}", "Creature — Ogre", "", "3/4")
    private val elf = Cards.invent("Glade Elf O10", "{G}", "Creature — Elf", "", "1/1")
    private val bat = Cards.invent("Cave Bat O10", "{B}", "Creature — Bat", "Flying", "1/1")
    private val hawk = Cards.invent("Ridge Hawk O10", "{1}{W}", "Creature — Bird", "Flying", "2/2")
    private val ghoul = Cards.invent("Ditch Ghoul O10", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val corpse = Cards.invent("Bog Corpse O10", "{2}{B}", "Creature — Zombie", "", "3/2")
    private val troll = Cards.invent("Mire Troll O10", "{2}{G}", "Creature — Troll", "{G}: Regenerate this creature.", "3/3")
    private val hound = Cards.invent("Tin Hound O10", "{1}", "Artifact Creature — Dog", "", "1/1")
    private val ram = Cards.invent("Tin Ram O10", "{1}", "Artifact Creature — Sheep", "", "1/1")
    private val locket = Cards.invent("Spare Locket O10", "{1}", "Artifact", "Sacrifice this artifact: You gain 1 life.")
    private val shrine = Cards.invent("Mossy Shrine O10", "{1}{G}", "Enchantment", "")
    private val altar = Cards.invent("Mossy Altar O10", "{1}{G}", "Enchantment", "")
    private val sage = Cards.invent("Orvane O10", "{3}{W}", "Legendary Planeswalker — Orvane", "[+1]: You gain 1 life.", loyalty = "4")
    private val spark = Cards.invent("Stray Spark O10", "{R}", "Instant", "Stray Spark O10 deals 2 damage to any target.")
    private val gust = Cards.invent("Low Gust O10", "{U}", "Instant", "Return target creature to its owner's hand.")
    private val seizure = Cards.invent("Writ of Seizure O10", "{2}{U}", "Sorcery", "Gain control of target enchantment.")

    private fun lands(name: String, count: Int) = Array(count) { name }
    private fun Scenario.canActivate(name: String) = Engine.options(state, alice.id).any { it is Input.Activate && it.source == card(name) }
    private fun Scenario.damageOn(name: String) = state.obj(card(name))!!.damage
    private fun Scenario.isTapped(name: String) = state.obj(card(name))!!.tapped

    // ---- Damage

    // CR 601.2d, 115.1: only creatures with flying, up to three of them
    @Test
    fun volleyIsDividedAmongFlyers() = scenario {
        alice.battlefield("Forest", bat)
        alice.hand(volley)
        bob.battlefield(hawk, wyrm, boar)
        alice.casts(volley)
        val decision = decision<Decision.Targets>()
        assertEquals(setOf(target(bat), target(hawk), target(wyrm)), decision.options.toSet())
        assertEquals(3, decision.max)
        targets(hawk, wyrm)
        answer(Answer.Division(listOf(Share(target(hawk), 2), Share(target(wyrm), 1))))
        playOut()
        assertEquals(1, damageOn(wyrm))
        expect {
            bob.graveyard has hawk
            alice.battlefield has bat
        }
    }

    // CR 700.2: whoever chose a mode, it has been chosen; the new controller is the one who loses the game (CR 104.3e), the others play on
    @Test
    fun pactRemembersItsModesUnderANewController() = scenario(players = 3) {
        alice.battlefield(pact)
        bob.battlefield(*lands("Island", 3))
        bob.hand(seizure)
        listOf(alice, bob, carol).forEach { it.library(*lands("Swamp", 10)) }
        advanceTo(TurnStep.Upkeep, turn = 4)
        modes(2)
        playOut()
        expect { alice.hand.size shouldBe 2 }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        bob.casts(seizure, target = pact)
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 7)
        assertTrue(state.stack.isEmpty() && pending == null, "no longer Alice's upkeep that counts")
        advanceTo(TurnStep.Upkeep, turn = 8)
        val decision = decision<Decision.Modes>()
        assertEquals(bob.id, decision.player)
        assertEquals(listOf(0, 1, 3), decision.options.filter { it.available }.map { it.index })
        modes(3)
        playOut()
        assertTrue(state.player(bob.id).lost)
        assertFalse(state.player(alice.id).lost)
        assertFalse(state.player(carol.id).lost)
    }

    // CR 603.3d, 701.9a: the chosen opponent alone discards two cards
    @Test
    fun pactMakesOneOpponentDiscardTwo() = scenario(players = 3) {
        alice.battlefield(pact)
        listOf(alice, bob, carol).forEach { it.library(*lands("Swamp", 6)) }
        carol.hand(boar, ogre)
        advanceTo(TurnStep.Upkeep, turn = 4)
        val bobsHand = state.cardsIn(arcanum.api.Zone.Hand, bob.id).size
        modes(1)
        assertEquals(setOf(target("bob"), target("carol")), decision<Decision.Targets>().options.toSet())
        playOut("carol", boar, ogre)
        expect {
            carol.graveyard has boar
            carol.graveyard has ogre
            carol.hand.size shouldBe 1
            bob.hand.size shouldBe bobsHand
        }
    }

    // CR 302.6: summoning sickness stops only {T} costs, so artifact creatures that just came tap for it
    @Test
    fun latticeTapsTwoArtifactsEvenSickOnes() = scenario {
        alice.battlefield(lattice, locket)
        alice.battlefield(hound, sick = true)
        assertTrue(canActivate(lattice))
        alice.activates(lattice, target = "bob")
        playOut(hound, locket)
        assertTrue(isTapped(hound) && isTapped(locket))
        assertFalse(canActivate(lattice), "both artifacts are tapped")
        expect { bob.life shouldBe 19 }
    }

    // CR 118.3: a tapped artifact and an opponent's don't pay
    @Test
    fun latticeNeedsTwoUntappedArtifactsOfYourOwn() = scenario {
        alice.battlefield(lattice, locket)
        alice.battlefield(hound, tapped = true)
        bob.battlefield(ram)
        assertFalse(canActivate(lattice))
    }

    // CR 608.2h: the artifacts are counted as the trigger resolves, only your own; CR 702.10b (haste)
    @Test
    fun gearwrightCountsYourArtifactsAsItResolves() = scenario {
        alice.battlefield("Island", "Island", "Mountain", "Mountain", hound, locket, colossus)
        alice.hand(gearwright)
        bob.battlefield(ogre, ram)
        alice.casts(gearwright)
        resolve()
        targets(ogre)
        alice.activates(locket)
        playOut()
        assertEquals(2, damageOn(ogre))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(gearwright)
        assertTrue(isTapped(gearwright))
    }

    // CR 608.2d
    @Test
    fun gearwrightMayDealNoDamage() = scenario {
        alice.battlefield("Island", "Island", "Mountain", "Mountain", hound)
        alice.hand(gearwright)
        bob.battlefield(ogre)
        alice.casts(gearwright)
        playOut(ogre, may = false)
        assertEquals(0, damageOn(ogre))
        expect { alice.battlefield has gearwright }
    }

    // CR 115.1, 120.3c: players and planeswalkers, no creature
    @Test
    fun ramblerBurnsAPlaneswalker() = scenario {
        alice.battlefield(rambler, *lands("Mountain", 3))
        bob.battlefield(sage, counters = listOf(CounterKind.Loyalty to 4))
        bob.battlefield(boar)
        alice.activates(rambler)
        assertEquals(setOf(target("alice"), target("bob"), target(sage)), decision<Decision.Targets>().options.toSet())
        targets(sage)
        playOut()
        expect {
            sage.counters(CounterKind.Loyalty) shouldBe 3
            bob.life shouldBe 20
        }
    }

    // ---- Destroying

    // CR 701.19c: the regeneration shield doesn't save it
    @Test
    fun reclaimingDestroysDespiteRegeneration() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(*lands("Swamp", 5))
        alice.hand(reclaiming)
        alice.graveyard(ghoul, elf)
        bob.battlefield(troll, "Forest")
        bob.activates(troll)
        playOut()
        bob.passes()
        alice.casts(reclaiming, targets = listOf(troll, ghoul))
        playOut()
        expect {
            bob.graveyard has troll
            alice.hand has ghoul
            alice.graveyard has elf
        }
    }

    // CR 115.6: no Zombie card of your own, no second target
    @Test
    fun reclaimingNeedsNoZombieCard() = scenario {
        alice.battlefield(*lands("Swamp", 5))
        alice.hand(reclaiming)
        alice.graveyard(elf)
        bob.battlefield(ogre)
        bob.graveyard(ghoul)
        alice.casts(reclaiming, target = ogre)
        playOut()
        expect {
            bob.graveyard has ogre
            bob.graveyard has ghoul
            alice.hand.size shouldBe 0
        }
    }

    // CR 115.1
    @Test
    fun reclaimingCantTargetAZombie() = scenario {
        alice.battlefield(*lands("Swamp", 5))
        alice.hand(reclaiming)
        bob.battlefield(corpse, ogre)
        assertFails { alice.casts(reclaiming, target = corpse) }
    }

    // CR 608.2b: with the creature gone the other target is still acted on
    @Test
    fun reclaimingStillReturnsTheZombieCard() = scenario {
        alice.battlefield(*lands("Swamp", 5))
        alice.hand(reclaiming)
        alice.graveyard(ghoul)
        bob.battlefield(ogre, "Island")
        bob.hand(gust)
        alice.casts(reclaiming, targets = listOf(ogre, ghoul))
        alice.passes()
        bob.casts(gust, target = ogre)
        playOut()
        expect {
            bob.hand has ogre
            alice.hand has ghoul
        }
    }

    // CR 603.6a, 701.8a: any enchantment, its controller's own included; it's optional
    @Test
    fun penitentDestroysAnEnchantment() = scenario {
        alice.battlefield("Plains", "Plains", shrine)
        alice.hand(penitent)
        bob.battlefield(altar, locket)
        alice.casts(penitent)
        resolve()
        assertEquals(setOf(target(shrine), target(altar)), decision<Decision.Targets>().options.toSet())
        playOut(altar)
        expect {
            bob.graveyard has altar
            alice.battlefield has shrine
        }
    }

    @Test
    fun penitentMaySpareTheEnchantment() = scenario {
        alice.battlefield("Plains", "Plains", shrine)
        alice.hand(penitent)
        alice.casts(penitent)
        playOut(shrine, may = false)
        expect { alice.battlefield has shrine }
    }

    // ---- Discarding, untapping, attacking and blocking

    // CR 700.4, 701.9a: the chosen opponent picks the card
    @Test
    fun mysticsDeathCostsOneOpponentACard() = scenario(players = 3) {
        alice.battlefield(mystic, "Mountain")
        alice.hand(spark)
        bob.hand(elf)
        carol.hand(boar, ogre)
        alice.casts(spark, target = mystic)
        playOut("carol", boar)
        expect {
            carol.graveyard has boar
            carol.hand has ogre
            bob.hand has elf
        }
    }

    // CR 508.5a: only the attacked player's creatures; CR 502.3: it stays tapped in the untap step until {7} is paid
    @Test
    fun colossusCrushesADefenderAndStaysTapped() = scenario(players = 3) {
        alice.battlefield(colossus, *lands("Plains", 7))
        bob.battlefield(ogre, boar)
        carol.battlefield(elf)
        listOf(alice, bob, carol).forEach { it.library(*lands("Swamp", 6)) }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(colossus, defender = "bob")
        assertEquals(setOf(target(ogre), target(boar)), decision<Decision.Targets>().options.toSet())
        targets(ogre)
        playOut()
        expect { bob.graveyard has ogre }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        assertTrue(isTapped(colossus))
        alice.activates(colossus)
        playOut()
        assertFalse(isTapped(colossus))
    }

    // CR 508.1c; the creature beside it may attack
    @Test
    fun phialKeepsACreatureFromAttacking() = scenario {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(phial, "Island")
        bob.battlefield(ogre, boar)
        alice.activates(phial, target = ogre)
        playOut()
        expect { alice.graveyard has phial }
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { bob.attacks(ogre) }
    }

    // CR 302.6: an artifact that isn't a creature taps the turn it comes; CR 509.1b
    @Test
    fun phialDrawsThenKeepsACreatureFromBlocking() = scenario {
        alice.battlefield(elf, *lands("Island", 3))
        alice.hand(phial)
        alice.library("Plains")
        bob.battlefield(ogre, boar)
        alice.casts(phial)
        playOut()
        expect { alice.hand has "Plains" }
        alice.activates(phial, target = ogre)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(elf)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(ogre to elf) }
    }

    // ---- Drawing and gaining life

    // CR 504.1, 504.2, 701.9a: two cards in your own draw step; the whole hand goes, only at your own end step and only yours
    @Test
    fun wyrmDrawsTwiceAndDiscardsTheWholeHand() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(wyrm)
        alice.hand(boar, ogre)
        alice.library(*lands("Mountain", 4))
        bob.hand(elf)
        advanceTo(TurnStep.Draw, turn = 3)
        expect { alice.hand.size shouldBe 3 }
        playOut()
        expect { alice.hand.size shouldBe 4 }
        advanceTo(TurnStep.End, turn = 3)
        playOut()
        expect {
            alice.hand.size shouldBe 0
            alice.graveyard.size shouldBe 4
            bob.hand has elf
        }
    }

    // CR 603.4, 201.2
    @Test
    fun sneakDrawsBesideItsTwin() = scenario {
        alice.battlefield("Island", sneak)
        alice.hand(sneak)
        alice.library("Plains", "Swamp")
        alice.casts(sneak)
        playOut()
        expect { alice.hand.names shouldBe listOf<String?>("Plains") }
    }

    // CR 603.4: it isn't another of itself, and an opponent's doesn't count: the ability doesn't trigger
    @Test
    fun sneakAloneDrawsNothing() = scenario {
        alice.battlefield("Island", bat)
        alice.hand(sneak)
        alice.library("Plains", "Swamp")
        bob.battlefield(sneak)
        alice.casts(sneak)
        resolve()
        assertTrue(state.stack.isEmpty())
        expect { alice.hand.size shouldBe 0 }
    }

    // CR 700.4, 121.1
    @Test
    fun attendantsDeathDrawsForEveryPlayer() = scenario(players = 3) {
        alice.battlefield(attendant, "Mountain")
        alice.hand(spark)
        listOf(alice, bob, carol).forEach { it.library("Plains", "Plains") }
        alice.casts(spark, target = attendant)
        playOut()
        expect {
            alice.hand.size shouldBe 1
            bob.hand.size shouldBe 1
            carol.hand.size shouldBe 1
        }
    }

    // CR 201.2, 119.3: itself and your other one, not Bob's
    @Test
    fun clericCountsItselfAndItsNamesakes() = scenario {
        alice.battlefield("Plains", "Plains", cleric, boar)
        alice.hand(cleric)
        bob.battlefield(cleric)
        alice.casts(cleric)
        playOut()
        expect { alice.life shouldBe 24 }
    }

    // CR 608.2c: the target gains the life, the caster draws
    @Test
    fun palmsHealAnotherAndDrawForYou() = scenario {
        alice.battlefield(*lands("Plains", 3))
        alice.hand(palms)
        alice.library("Swamp", "Island")
        bob.library("Forest")
        alice.casts(palms, target = "bob")
        playOut()
        expect {
            bob.life shouldBe 24
            alice.life shouldBe 20
            alice.hand has "Swamp"
            bob.hand.size shouldBe 0
        }
    }
}
