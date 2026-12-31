package arcanum.engine.sets.m14

import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ogw.activatable
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Magic 2014 chunk 09 in play: the invented names carry the oracle text of Archangel of Thune, Oath of the Ancient Wood, Ratchet Bomb,
 * Witchstalker, Clone, Door of Destinies, Imposing Sovereign, Kalonian Hydra, Pyromancer's Gauntlet, Ring of Three Wishes, Garruk, Caller
 * of Beasts, Lifebane Zombie, Celestial Flare, Bogbrew Witch, Nightmare, Air Servant, Devout Invocation and Tidebinder Mage.
 */
class M14Chunk09CountersReplacementRevealSearchTapScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val charge = CounterKind.Named("charge")
    private val wish = CounterKind.Named("wish")

    private val farmer = Cards.invent("Hedge Farmer", "{W}", "Creature — Human Peasant", "", "1/1")
    private val hob = Cards.invent("Quarry Hob", "{2}{U}", "Creature — Goblin", "", "2/2")
    private val whelp = Cards.invent("Pyre Whelp", "{R}", "Creature — Dragon", "Lifelink", "1/1")
    private val bear = Cards.invent("Bramble Whelp", "{G}", "Creature — Bear", "", "2/2")
    private val heron = Cards.invent("Drifting Heron", "{2}{U}", "Creature — Bird", "Flying", "2/2")
    private val gear = Cards.invent("Idle Gearwork M14", "{1}", "Artifact")
    private val wards = Cards.invent("Hearthlight Wards", "{W}", "Enchantment", "Creatures you control have lifelink.")
    private val strike = Cards.invent("Rotting Strike", "{B}", "Instant", "Destroy target creature.")
    private val lance = Cards.invent("Emberlance", "{R}", "Instant", "Emberlance deals 3 damage to any target.")
    private val sapphire = Cards.invent("Sapphire Lash", "{U}", "Instant", "Sapphire Lash deals 2 damage to any target.")
    private val glimpse = Cards.invent("Passing Glimpse M14", "{G}", "Instant", "Draw a card.")
    private val peek = Cards.invent("Peek at Tomorrow", "{U}", "Instant", "Draw a card.")
    private val recruits = Cards.invent("Recruit the Pair", "{W}", "Instant", "Create two 1/1 white Soldier creature tokens.")
    private val vesna = Cards.invent("Ashcaller Vesna", "{2}{R}", "Legendary Planeswalker — Chandra", "[+1]: Ashcaller Vesna deals 1 damage to any target.", loyalty = "4")
    private val sorceress = Cards.invent("Cinderlight Sorceress", "{R}", "Creature — Human Wizard", "{0}: This creature deals 1 damage to any target.", "1/1")
    private val eft = Cards.invent("Pustulent Eft", "{B}", "Creature — Salamander",
        "When this creature dies, target creature an opponent controls gets -1/-1 until end of turn. " +
            "That creature gets -4/-4 instead if you control a creature named Fenbrew Hag.", "1/1")
    private val cauldron = Cards.invent("Seething Cauldron", "{2}", "Artifact", """
        {1}, {T}, Sacrifice a creature: You gain 4 life.
        {1}, {T}, Sacrifice a creature named Pustulent Eft: Each opponent loses 4 life. You gain life equal to the life lost this way.
    """)

    private val archangel = Cards.invent("Archangel of Dawnmere", "{3}{W}{W}", "Creature — Angel", """
        Flying
        Lifelink (Damage dealt by this creature also causes you to gain that much life.)
        Whenever you gain life, put a +1/+1 counter on each creature you control.
    """, "3/4")
    private val vow = Cards.invent("Vow of the Elder Grove", "{2}{G}", "Enchantment",
        "Whenever this enchantment or another enchantment you control enters, you may put a +1/+1 counter on target creature.")
    private val bomb = Cards.invent("Notched Bomb", "{2}", "Artifact", """
        {T}: Put a charge counter on this artifact.
        {T}, Sacrifice this artifact: Destroy each nonland permanent with mana value equal to the number of charge counters on this artifact.
    """)
    private val wolf = Cards.invent("Hexhide Wolf", "{1}{G}{G}", "Creature — Wolf", """
        Hexproof (This creature can't be the target of spells or abilities your opponents control.)
        Whenever an opponent casts a blue or black spell during your turn, put a +1/+1 counter on this creature.
    """, "3/3")
    private val mimic = Cards.invent("Mimic of Many Faces", "{3}{U}", "Creature — Shapeshifter",
        "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val gate = Cards.invent("Gate of Fates", "{4}", "Artifact", """
        As this artifact enters, choose a creature type.
        Whenever you cast a spell of the chosen type, put a charge counter on this artifact.
        Creatures you control of the chosen type get +1/+1 for each charge counter on this artifact.
    """)
    private val regent = Cards.invent("Commanding Regent", "{1}{W}", "Creature — Human Noble", "Creatures your opponents control enter tapped.", "2/1")
    private val hydra = Cards.invent("Verdant Hydra", "{3}{G}{G}", "Creature — Hydra", """
        Trample
        This creature enters with four +1/+1 counters on it.
        Whenever this creature attacks, double the number of +1/+1 counters on each creature you control.
    """, "0/0")
    private val gauntlet = Cards.invent("Emberfist Gauntlet", "{5}", "Artifact",
        "If a red instant or sorcery spell you control or a red planeswalker you control would deal damage to a permanent or player, " +
            "it deals that much damage plus 2 to that permanent or player instead.")
    private val ring = Cards.invent("Ring of Thrice Wishing", "{5}", "Artifact", """
        This artifact enters with three wish counters on it.
        {5}, {T}, Remove a wish counter from this artifact: Search your library for a card, put that card into your hand, then shuffle.
    """)
    private val sorrel = Cards.invent("Sorrel, Voice of Beasts", "{4}{G}{G}", "Legendary Planeswalker — Garruk", """
        [+1]: Reveal the top five cards of your library. Put all creature cards revealed this way into your hand and the rest on the bottom of your library in any order.
        [−3]: You may put a green creature card from your hand onto the battlefield.
        [−7]: You get an emblem with "Whenever you cast a creature spell, you may search your library for a creature card, put it onto the battlefield, then shuffle."
    """, loyalty = "4")
    private val ghoul = Cards.invent("Gravebane Ghoul", "{1}{B}{B}", "Creature — Zombie Warrior", """
        Intimidate (This creature can't be blocked except by artifact creatures and/or creatures that share a color with it.)
        When this creature enters, target opponent reveals their hand. You choose a green or white creature card from it and exile that card.
    """, "3/1")
    private val flare = Cards.invent("Heavenly Flare", "{W}{W}", "Instant", "Target player sacrifices an attacking or blocking creature of their choice.")
    private val hag = Cards.invent("Fenbrew Hag", "{3}{B}", "Creature — Human Warlock",
        "{2}, {T}: Search your library for a card named Pustulent Eft or Seething Cauldron, put it onto the battlefield tapped, then shuffle.", "1/3")
    private val courser = Cards.invent("Dread Courser", "{5}{B}", "Creature — Nightmare Horse", """
        Flying (This creature can't be blocked except by creatures with flying or reach.)
        Dread Courser's power and toughness are each equal to the number of Swamps you control.
    """, "*/*")
    private val attendant = Cards.invent("Zephyr Attendant", "{4}{U}", "Creature — Elemental", """
        Flying
        {2}{U}: Tap target creature with flying.
    """, "4/3")
    private val summons = Cards.invent("Pious Summons", "{6}{W}", "Sorcery",
        "Tap any number of untapped creatures you control. Create a 4/4 white Angel creature token with flying for each creature tapped this way.")
    private val mage = Cards.invent("Tideshackle Mage", "{U}{U}", "Creature — Merfolk Wizard",
        "When this creature enters, tap target red or green creature an opponent controls. " +
            "That creature doesn't untap during its controller's untap step for as long as you control this creature.", "2/2")

    // CR 119.9, 702.15b, 510.2: each lifelink creature's damage is a life gain of its own, so two of them put two counters on each creature
    @Test
    fun archangelGrowsYourCreaturesForEachLifeGain() {
        for (second in listOf(whelp, hob)) scenario {
            alice.battlefield(archangel, second, farmer)
            bob.battlefield(bear)
            hits(archangel, second)
            val each = if (second == whelp) 2 else 1
            expect {
                alice.life shouldBe if (second == whelp) 24 else 23
                for (name in listOf(archangel, second, farmer)) name.counters(p1p1) shouldBe each
                bear.counters(p1p1) shouldBe 0
            }
        }
    }

    // CR 603.6a, 603.5: itself, another of yours, never an opponent's
    @Test
    fun vowSeesItselfAndYourOtherEnchantments() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Plains", hob, farmer)
        alice.hand(vow, wards)
        alice.casts(vow, paying = listOf("Forest", "Forest#1", "Forest#2"))
        resolveAll()
        targets(hob)
        resolveAll()
        may(true)
        expect { hob.counters(p1p1) shouldBe 1 }
        alice.casts(wards)
        resolveAll()
        targets(farmer)
        resolveAll()
        may(false)
        expect { farmer.counters(p1p1) shouldBe 0 }
    }

    // CR 603.6a
    @Test
    fun vowIgnoresAnOpponentsEnchantment() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(vow, hob)
        bob.battlefield("Plains")
        bob.hand(wards)
        bob.casts(wards)
        resolveAll()
        expect {
            wards.zone shouldBe Zone.Battlefield
            stack.isEmpty()
        }
        assertEquals(null, pending)
    }

    // CR 608.2h, 202.3a: the counters as it left count; without any, permanents of mana value 0 but no land
    @Test
    fun bombDestroysByItsCounters() {
        for (n in listOf(0, 1, 3)) scenario(players = 3) {
            alice.battlefield(bomb, counters = if (n == 0) emptyList() else listOf(charge to n))
            alice.battlefield(gear, "Island")
            alice.hand(recruits)
            bob.battlefield(hob, farmer)
            carol.battlefield(heron, vow, bomb, "Island")
            alice.castsWithoutCosts(recruits)
            resolveAll()
            alice.activates(bomb, ability = 1)
            resolveAll()
            assertEquals(if (n == 0) 0 else 2, tokens("Soldier Token").size)
            expect {
                alice.battlefield.names.filter { it != "Soldier Token" } shouldBe if (n == 1) listOf("Island") else listOf(gear, "Island")
                bob.battlefield.names shouldBe when (n) { 1 -> listOf(hob); 3 -> listOf(farmer); else -> listOf(hob, farmer) }
                carol.battlefield.names shouldBe if (n == 3) listOf(bomb, "Island") else listOf(heron, vow, bomb, "Island")
            }
        }
    }

    // CR 601.2i, 603.2: an opponent's blue or black spell, and only in your turn
    @Test
    fun wolfGrowsOnlyInItsControllersTurn() {
        for ((turn, spell, grows) in listOf(Triple(1, peek, 1), Triple(1, glimpse, 0), Triple(2, peek, 0))) scenario(players = 3) {
            if (turn == 2) turn(number = 2, active = bob)
            alice.battlefield(wolf, "Island")
            alice.hand(peek)
            carol.battlefield("Island", "Forest")
            carol.hand(spell)
            for (p in listOf(alice, bob, carol)) p.library("Swamp", "Swamp")
            if (turn == 1) alice.casts(peek, paying = listOf("Island"))
            while (state.priority.holder != carol.id) passPriority()
            carol.casts(spell, paying = listOf(if (spell == peek) "Island#1" else "Forest"))
            resolveAll()
            expect {
                carol.graveyard has spell
                wolf.counters(p1p1) shouldBe grows
            }
        }
    }

    // CR 707.2, 707.5, 614.12: it enters with the counters the copied creature would enter with, not the four that creature has now
    @Test
    fun mimicOfAHydraEntersWithItsCounters() = scenario(players = 3) {
        repeat(4) { alice.battlefield("Island") }
        alice.hand(mimic)
        bob.battlefield(hydra, counters = listOf(p1p1 to 7))
        carol.battlefield(farmer)
        alice.casts(mimic)
        resolveAll()
        playOut(hydra)
        if (pending is Decision.ChooseObjects) alice.chooses(hydra)
        expect {
            mimic.controller shouldBe alice.id
            mimic.view.characteristics!!.hasSubtype(Subtype("Hydra")) shouldBe true
            mimic.counters(p1p1) shouldBe 4
            mimic.power shouldBe 4
        }
    }

    // CR 614.1c, 704.5f: declined, it is a 0/0 and dies
    @Test
    fun mimicMayCopyNothing() = scenario {
        repeat(4) { alice.battlefield("Island") }
        alice.hand(mimic)
        bob.battlefield(farmer)
        alice.casts(mimic)
        resolveAll()
        playOut(may = false)
        expect {
            stack.isEmpty()
            alice.graveyard has mimic
        }
    }

    // CR 607.2d, 601.2i: the trigger resolves first, so the Goblin enters to a bonus; other types and other players' Goblins get nothing
    @Test
    fun gateRewardsTheChosenType() = scenario(players = 3) {
        repeat(8) { alice.battlefield("Island") }
        alice.battlefield(farmer)
        alice.hand(gate, hob, heron)
        carol.battlefield(hob)
        alice.casts(gate)
        resolveAll()
        assertEquals(alice.id, decision<Decision.ChooseSubtype>().player)
        answer(Answer.SubtypeChoice(Subtype("Goblin")))
        alice.casts(hob, paying = listOf("Island#4", "Island#5", "Island#6"))
        expect { stack.names.toSet() shouldBe setOf(hob, "ability of $gate") }
        resolveAll()
        expect {
            gate.counters(charge) shouldBe 1
            card(hob, 0).power shouldBe 3
            card(hob, 0).toughness shouldBe 3
            card(hob, 1).power shouldBe 2
            farmer.power shouldBe 1
        }
    }

    // CR 603.2: a spell of another type, or another player's of the type, puts no counter
    @Test
    fun gateIgnoresOtherSpells() = scenario {
        repeat(8) { alice.battlefield("Island") }
        alice.hand(gate, heron)
        alice.casts(gate)
        resolveAll()
        answer(Answer.SubtypeChoice(Subtype("Goblin")))
        alice.casts(heron, paying = listOf("Island#4", "Island#5", "Island#6"))
        resolveAll()
        expect {
            heron.zone shouldBe Zone.Battlefield
            gate.counters(charge) shouldBe 0
        }
    }

    // CR 614.1d, 111.1: each opponent's creatures, tokens too; their other permanents and your creatures enter untapped
    @Test
    fun regentTapsOpponentsCreatures() = scenario(players = 3) {
        alice.battlefield(regent)
        alice.hand(farmer)
        bob.hand(recruits, gear)
        carol.hand(hob)
        alice.castsWithoutCosts(farmer)
        bob.castsWithoutCosts(recruits)
        bob.castsWithoutCosts(gear)
        carol.castsWithoutCosts(hob)
        resolveAll()
        expect {
            hob.tapped shouldBe true
            gear.tapped shouldBe false
            farmer.tapped shouldBe false
        }
        assertEquals(listOf(true, true), tokens("Soldier Token").map { state.obj(it)!!.tapped })
    }

    // CR 614.1c, 704.5f: a 0/0 that enters with four counters lives
    @Test
    fun hydraEntersWithFourCounters() = scenario {
        repeat(5) { alice.battlefield("Forest") }
        alice.hand(hydra)
        alice.casts(hydra)
        resolveAll()
        expect {
            hydra.counters(p1p1) shouldBe 4
            hydra.power shouldBe 4
        }
    }

    // CR 701.10e: its own and each other creature of yours with counters
    @Test
    fun hydraDoublesOnAllYourCreatures() = scenario {
        alice.battlefield(hydra, counters = listOf(p1p1 to 4))
        alice.battlefield(hob, counters = listOf(p1p1 to 1))
        alice.battlefield(farmer)
        bob.battlefield(bear, counters = listOf(p1p1 to 1))
        hits(hydra)
        expect {
            hydra.counters(p1p1) shouldBe 8
            hob.counters(p1p1) shouldBe 2
            farmer.counters(p1p1) shouldBe 0
            bear.counters(p1p1) shouldBe 1
            bob.life shouldBe 12
        }
    }

    // CR 614.1a, 109.5: a red spell, a red planeswalker; not a blue spell, a red creature or an opponent's red spell
    @Test
    fun gauntletAddsTwo() {
        for ((source, dealt) in listOf(lance to 5, sapphire to 2, vesna to 3, sorceress to 1, "bob" to 3)) scenario {
            alice.battlefield(gauntlet, sorceress)
            alice.battlefield(vesna, counters = listOf(CounterKind.Loyalty to 4))
            (if (source == "bob") bob else alice).hand(lance, sapphire)
            when (source) {
                vesna, sorceress -> alice.activates(source, target = "bob")
                "bob" -> bob.castsWithoutCosts(lance, target = "bob")
                else -> alice.castsWithoutCosts(source, target = "bob")
            }
            resolveAll()
            expect { bob.life shouldBe 20 - dealt }
        }
    }

    // CR 614.1c, 602.2b, 118.3: three wishes, one each time; without a counter left it can't be activated
    @Test
    fun ringGrantsAWish() = scenario {
        repeat(10) { alice.battlefield("Island") }
        alice.hand(ring)
        alice.library(farmer, hob, gear)
        alice.casts(ring)
        resolveAll()
        expect { ring.counters(wish) shouldBe 3 }
        alice.activates(ring)
        expect { ring.counters(wish) shouldBe 2 }
        resolveAll()
        assertEquals(3, decision<Decision.ChooseObjects>().options.size)
        alice.chooses(gear)
        expect {
            alice.hand.names shouldBe listOf(gear)
            alice.library.size shouldBe 2
            ring.tapped shouldBe true
        }
    }

    // CR 118.3
    @Test
    fun ringWithoutWishesIsSpent() {
        for (left in listOf(0, 1)) scenario {
            repeat(5) { alice.battlefield("Island") }
            alice.battlefield(ring, counters = if (left == 0) emptyList() else listOf(wish to left))
            assertEquals(left == 1, ring in activatable())
        }
    }

    // CR 701.20a, 401.4: exactly the creature cards among the five; the rest go under the sixth card in an order of your choice
    @Test
    fun sorrelGathersCreatures() = scenario {
        alice.battlefield(sorrel, counters = listOf(CounterKind.Loyalty to 4))
        alice.library(farmer, "Island", hob, gear, "Forest", heron)
        alice.activates(sorrel, ability = 0)
        resolveAll()
        if (pending is Decision.ChooseObjects) alice.chooses("Forest", gear, "Island")
        expect {
            alice.hand.names.toSet() shouldBe setOf(farmer, hob)
            alice.library.names shouldBe listOf(heron, "Forest", gear, "Island")
            sorrel.counters(CounterKind.Loyalty) shouldBe 5
        }
    }

    // CR 608.2d: a green creature card, or none
    @Test
    fun sorrelPutsAGreenCreatureOntoTheBattlefield() {
        for (yes in listOf(true, false)) scenario {
            alice.battlefield(sorrel, counters = listOf(CounterKind.Loyalty to 4))
            alice.hand(hob, bear, wolf, glimpse)
            alice.activates(sorrel, ability = 1)
            resolveAll()
            decision<Decision.ChooseObjects>().let {
                assertEquals(setOf(card(bear), card(wolf)), it.options.toSet())
                assertEquals(0, it.min)
            }
            if (yes) alice.chooses(wolf) else alice.chooses()
            expect {
                wolf.zone shouldBe if (yes) Zone.Battlefield else Zone.Hand
                bear.zone shouldBe Zone.Hand
                sorrel.counters(CounterKind.Loyalty) shouldBe 1
            }
        }
    }

    // CR 114.4, 601.2i: as you cast it, before that creature resolves; the library is searched for any creature card
    @Test
    fun sorrelsEmblemFetchesCreatures() = scenario {
        alice.battlefield(sorrel, counters = listOf(CounterKind.Loyalty to 7))
        alice.battlefield("Plains", "Island")
        alice.hand(farmer, peek)
        alice.library(gear, hob, heron, "Island")
        alice.activates(sorrel, ability = 2)
        resolveAll()
        expect { alice.graveyard has sorrel }
        alice.casts(farmer)
        allPass()
        may(true)
        assertEquals(setOf(card(hob), card(heron)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(hob)
        expect {
            hob.zone shouldBe Zone.Battlefield
            stack.names shouldBe listOf(farmer)
        }
        resolveAll()
        expect { farmer.zone shouldBe Zone.Battlefield }
        assertEquals(null, pending)
    }

    // CR 701.20a, 608.2d: a green or white creature card, chosen by the Ghoul's controller, who must take one if there is any
    @Test
    fun ghoulExilesAGreenOrWhiteCreature() {
        for (hand in listOf(listOf(bear, farmer, hob, glimpse), listOf(hob, glimpse))) scenario(players = 3) {
            alice.hand(ghoul)
            bob.hand(gear)
            carol.hand(*hand.toTypedArray())
            alice.castsWithoutCosts(ghoul)
            resolveAll()
            assertEquals(setOf(target("bob"), target("carol")), decision<Decision.Targets>().options.toSet())
            targets("carol")
            resolveAll()
            if (bear in hand) {
                decision<Decision.ChooseObjects>().let {
                    assertEquals(alice.id, it.player)
                    assertEquals(setOf(card(bear), card(farmer)), it.options.toSet())
                    assertEquals(1, it.min)
                }
                alice.chooses(farmer)
            }
            expect {
                stack.isEmpty()
                carol.hand.names shouldBe hand - farmer
                carol.exile.names shouldBe if (bear in hand) listOf(farmer) else emptyList()
            }
        }
    }

    // CR 701.21a, 115.1: the targeted player chooses among their attackers; a hexproof one, never a target, isn't safe
    @Test
    fun flareTakesAnAttackerOfTheirChoice() = scenario {
        alice.battlefield(wolf, hob, farmer)
        bob.battlefield(bear)
        bob.hand(flare)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wolf, hob)
        bob.castsWithoutCosts(flare, target = "alice")
        resolveAll()
        decision<Decision.ChooseObjects>().let {
            assertEquals(alice.id, it.player)
            assertEquals(setOf(card(wolf), card(hob)), it.options.toSet())
        }
        alice.chooses(wolf)
        expect {
            alice.graveyard.names shouldBe listOf(wolf)
            hob.zone shouldBe Zone.Battlefield
        }
    }

    // CR 509.1g, 609.3: a blocking creature; a player with neither sacrifices nothing
    @Test
    fun flareTakesABlockerOrNothing() {
        for (blocks in listOf(true, false)) scenario {
            alice.battlefield(hob)
            alice.hand(flare)
            bob.battlefield(bear, farmer)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(hob)
            advanceTo(TurnStep.DeclareBlockers)
            if (blocks) bob.blocks(bear to hob) else bob.blocks()
            alice.castsWithoutCosts(flare, target = "bob")
            resolveAll()
            expect {
                stack.isEmpty()
                bob.graveyard.names shouldBe if (blocks) listOf(bear) else emptyList()
                farmer.zone shouldBe Zone.Battlefield
            }
        }
    }

    // CR 701.23a, 201.2: a card with either name, one of them
    @Test
    fun hagFetchesEitherCard() {
        for (wanted in listOf(eft, cauldron)) scenario {
            alice.battlefield(hag, "Swamp", "Swamp")
            alice.library(eft, farmer, cauldron, hag)
            alice.activates(hag)
            resolveAll()
            assertEquals(setOf(card(eft), card(cauldron)), decision<Decision.ChooseObjects>().options.toSet())
            alice.chooses(wanted)
            expect {
                wanted.zone shouldBe Zone.Battlefield
                wanted.tapped shouldBe true
                alice.library.size shouldBe 3
            }
        }
    }

    // CR 604.3, 205.3i: in every zone, of its controller's (or owner's) Swamps; with none it dies (CR 704.5f)
    @Test
    fun courserCountsSwampsEverywhere() = scenario {
        alice.battlefield("Swamp", "Swamp", "Island", courser)
        alice.hand(courser)
        bob.battlefield("Swamp")
        expect {
            card(courser, 0).power shouldBe 2
            card(courser, 0).toughness shouldBe 2
            card(courser, 1).power shouldBe 2
        }
        move("Swamp", Zone.Graveyard)
        expect { card(courser, 0).power shouldBe 1 }
    }

    // CR 601.2c: only creatures with flying, its own controller's too
    @Test
    fun attendantTapsFlyers() = scenario {
        alice.battlefield(attendant, "Island", "Island", "Island")
        bob.battlefield(heron, hob)
        alice.activates(attendant)
        assertEquals(setOf(target(attendant), target(heron)), decision<Decision.Targets>().options.toSet())
        targets(heron)
        playOut()
        expect {
            heron.tapped shouldBe true
            hob.tapped shouldBe false
        }
    }

    // CR 608.2d, 302.6: no {T} cost, so creatures that just came may be tapped; one tapped already isn't offered and doesn't count
    @Test
    fun summonsCountsOnlyWhatItTaps() {
        for (chosen in listOf(listOf(hob, farmer), emptyList())) scenario {
            alice.battlefield(hob, bear)
            alice.battlefield(farmer, sick = true)
            alice.battlefield(heron, tapped = true)
            bob.battlefield(whelp)
            alice.hand(summons)
            alice.castsWithoutCosts(summons)
            resolveAll()
            assertEquals(setOf(card(hob), card(bear), card(farmer)), decision<Decision.ChooseObjects>().options.toSet())
            alice.chooses(*chosen.toTypedArray())
            val angels = tokens("Angel Token")
            assertEquals(chosen.size, angels.size)
            expect {
                hob.tapped shouldBe (hob in chosen)
                bear.tapped shouldBe false
                for (angel in angels) {
                    CardRef(angel, "Angel").power shouldBe 4
                    CardRef(angel, "Angel").tapped shouldBe false
                    CardRef(angel, "Angel") hasKeyword arcanum.api.Keyword.Flying.kind
                }
            }
        }
    }

    // CR 502.3, 611.2b: held through its controller's untap steps while the Mage is yours, and no longer once it isn't
    @Test
    fun mageHoldsARedOrGreenCreature() = scenario(players = 3) {
        for (p in listOf(alice, bob, carol)) p.library(*Array(8) { "Swamp" })
        alice.battlefield("Island", "Island", whelp)
        alice.hand(mage)
        bob.battlefield(bear, farmer)
        bob.hand(strike)
        carol.battlefield(sorceress)
        alice.casts(mage)
        resolveAll()
        assertEquals(setOf(target(bear), target(sorceress)), decision<Decision.Targets>().options.toSet())
        targets(bear)
        resolveAll()
        expect { bear.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { bear.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 5)
        expect { bear.tapped shouldBe true }
        bob.castsWithoutCosts(strike, target = mage)
        resolveAll()
        expect {
            alice.graveyard has mage
            bear.tapped shouldBe true
        }
        advanceTo(TurnStep.Upkeep, turn = 8)
        expect { bear.tapped shouldBe false }
    }

    // CR 611.2b: the Mage gone before its trigger resolves, the creature is tapped, but untaps as usual
    @Test
    fun mageGoneInResponseOnlyTaps() = scenario {
        for (p in listOf(alice, bob)) p.library("Swamp", "Swamp", "Swamp")
        alice.battlefield("Island", "Island")
        alice.hand(mage)
        bob.battlefield(bear, whelp)
        bob.hand(strike)
        alice.casts(mage)
        resolveAll()
        targets(bear)
        bob.castsWithoutCosts(strike, target = mage)
        resolveAll()
        expect {
            alice.graveyard has mage
            bear.tapped shouldBe true
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { bear.tapped shouldBe false }
    }
}
