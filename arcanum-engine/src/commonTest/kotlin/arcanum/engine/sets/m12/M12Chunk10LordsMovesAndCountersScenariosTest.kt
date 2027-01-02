package arcanum.engine.sets.m12

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/**
 * Magic 2012 chunk 10 in play: lords that feed their own tribe or give it haste or hexproof (Cemetery Reaper, Goblin Chieftain, Lord of the Unreal), a
 * permanent card returned and lands found on entering and on attacking (Sun Titan, Primeval Titan), damage prevented in one player's turn (Personal
 * Sanctuary), opponents' creatures tapped in any way (Gideon's Avenger) and cards drawn for counters that are gone (Mind Unbound).
 */
class M12Chunk10LordsMovesAndCountersScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val graves = Cards.invent("Warden of the Shallow Graves", "{1}{B}{B}", "Creature — Zombie", """
        Other Zombie creatures you control get +1/+1.
        {2}{B}, {T}: Exile target creature card from a graveyard. Create a 2/2 black Zombie creature token.
    """, "2/2")
    private val warboss = Cards.invent("Cinderhill Warboss", "{1}{R}{R}", "Creature — Goblin", """
        Haste (This creature can attack and {T} as soon as it comes under your control.)
        Other Goblin creatures you control get +1/+1 and have haste.
    """, "2/2")
    private val master = Cards.invent("Master of Pale Mirages", "{U}{U}", "Creature — Human Wizard",
        "Illusion creatures you control get +1/+1 and have hexproof. (They can't be the targets of spells or abilities your opponents control.)", "2/2")
    private val dawn = Cards.invent("Dawnforged Titan", "{4}{W}{W}", "Creature — Giant", """
        Vigilance
        Whenever this creature enters or attacks, you may return target permanent card with mana value 3 or less from your graveyard to the battlefield.
    """, "6/6")
    private val root = Cards.invent("Rootbound Titan", "{4}{G}{G}", "Creature — Giant", """
        Trample
        Whenever this creature enters or attacks, you may search your library for up to two land cards, put them onto the battlefield tapped, then shuffle.
    """, "6/6")
    private val refuge = Cards.invent("Hallowed Refuge Ward", "{2}{W}", "Enchantment", "During your turn, prevent all damage that would be dealt to you.")
    private val retaliator = Cards.invent("Vigil-Sworn Retaliator", "{1}{W}{W}", "Creature — Human Soldier",
        "Whenever a creature an opponent controls becomes tapped, put a +1/+1 counter on this creature.", "2/2")
    private val ledger = Cards.invent("Boundless Ledger", "{4}{U}{U}", "Enchantment",
        "At the beginning of your upkeep, put a lore counter on this enchantment, then draw a card for each lore counter on this enchantment.")

    private val runt = Cards.invent("Orrowind Runt", "{G}", "Creature — Elf", "", "1/1")
    private val ox = Cards.invent("Orrowind Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val sentinel = Cards.invent("Orrowind Sentinel", "{1}{W}", "Creature — Human Soldier", "Vigilance", "2/2")
    private val brawler = Cards.invent("Orrowind Brawler", "{R}", "Creature — Goblin", "", "1/1")
    private val priest = Cards.invent("Orrowind Priest", "{W}", "Creature — Human Cleric", "{T}: You gain 1 life.", "1/1")
    private val mirage = Cards.invent("Orrowind Mirage", "{1}{U}", "Creature — Illusion", "", "2/2")
    private val husk = Cards.invent("Orrowind Husk", "{2}{U}", "Creature — Illusion", "", "2/3")
    private val mammoth = Cards.invent("Orrowind Mammoth", "{3}{W}", "Creature — Elephant", "", "4/4")
    private val binding = Cards.invent("Orrowind Binding", "{1}{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +2/+2.")
    private val cart = Cards.invent("Orrowind Cart", "{3}", "Artifact", "")
    private val vale = Cards.invent("Orrowind Vale", null, "Land", "{T}: Add {C}.")
    private val reliquary = Cards.invent("Orrowind Reliquary", null, "Land", "{T}: Add {C}.")
    private val snare = Cards.invent("Orrowind Snare", "{0}", "Instant", "Exile target card from a graveyard.")
    private val spark = Cards.invent("Orrowind Spark", "{0}", "Instant", "Orrowind Spark deals 3 damage to any target.")
    private val unmaking = Cards.invent("Orrowind Unmaking", "{0}", "Instant", "Destroy target permanent.")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.libraries() = players.forEach { it.library(*lands("Swamp", 8)) }
    private fun Scenario.options(): Set<TargetRef> = decision<Decision.Targets>().options.toSet()
    private fun Scenario.inGraveyard(vararg names: String): Set<TargetRef> = names.map { TargetRef.Object(card(it)) }.toSet()

    // ---- Warden of the Shallow Graves (Cemetery Reaper)

    // CR 613.4c, 115.1: any player's graveyard, and the token is another Zombie; CR 608.2b: the card gone, no token
    @Test
    fun wardenRaisesAZombieItStrengthens() {
        for (gone in listOf(false, true)) scenario(players = 3) {
            alice.battlefield(graves, *lands("Swamp", 3))
            carol.graveyard(ox, "Forest")
            bob.hand(snare)
            alice.activates(graves, target = ox)
            if (gone) {
                alice.passes()
                bob.casts(snare, target = ox)
            }
            playOut()
            val zombies = tokens("Zombie Token")
            assertEquals(if (gone) 0 else 1, zombies.size)
            expect {
                carol.exile has ox
                graves.power shouldBe 2
                if (!gone) "Zombie Token".power shouldBe 3
            }
        }
    }

    // ---- Cinderhill Warboss (Goblin Chieftain)

    // CR 302.6, 702.10b: a Goblin that came this turn attacks beside it, an Ox doesn't
    @Test
    fun warbossLetsGoblinsAttackAtOnce() = scenario {
        alice.battlefield(warboss, brawler, ox, sick = true)
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { alice.attacks(ox) }
        alice.attacks(warboss, brawler)
        advanceTo(TurnStep.CombatDamage)
        expect {
            bob.life shouldBe 16
            brawler.toughness shouldBe 2
        }
    }

    // ---- Master of Pale Mirages (Lord of the Unreal)

    // CR 702.11b: opponents can't target your Illusions, you can; the Master isn't one, and with it gone so are the bonus and the hexproof
    @Test
    fun masterHidesYourIllusionsFromOpponents() = scenario {
        alice.battlefield(master, mirage)
        bob.battlefield(husk, runt)
        bob.hand(unmaking)
        turn(number = 2, active = bob)
        expect {
            mirage.power shouldBe 3
            mirage hasKeyword Keyword.Hexproof.kind
            master.power shouldBe 2
            husk.power shouldBe 2
        }
        bob.casts(unmaking)
        assertEquals(setOf(target(master), target(husk), target(runt)), options())
        targets(master)
        playOut()
        expect {
            alice.graveyard has master
            mirage.power shouldBe 2
            mirage lacksKeyword Keyword.Hexproof.kind
        }
    }

    @Test
    fun masterLetsYouTargetYourOwnIllusions() = scenario {
        alice.battlefield(master, mirage)
        alice.hand(unmaking)
        alice.casts(unmaking, target = mirage)
        playOut()
        expect { alice.graveyard has mirage }
    }

    // ---- Dawnforged Titan (Sun Titan)

    // CR 110.4a, 202.3b, 303.4f: a land, an artifact or an Aura card (put onto a creature you choose), your own, and mana value 4 is too much;
    // again as it attacks (CR 702.20b: untapped)
    @Test
    fun dawnforgedTitanReturnsAPermanentCardEachTime() = scenario {
        libraries()
        alice.battlefield(*lands("Plains", 6))
        alice.hand(dawn)
        alice.graveyard(binding, vale, cart, mammoth, snare)
        bob.graveyard(runt)
        bob.battlefield(ox)
        alice.casts(dawn)
        resolveAll()
        assertEquals(inGraveyard(binding, vale, cart), options())
        targets(binding)
        playOut(dawn)
        expect { dawn.power shouldBe 8 }
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        alice.attacks(dawn)
        assertEquals(inGraveyard(vale, cart), options())
        targets(vale)
        playOut()
        expect {
            alice.battlefield has vale
            vale.tapped shouldBe false
            dawn.tapped shouldBe false
            alice.graveyard.names.toSet() shouldBe setOf(cart, mammoth, snare)
        }
    }

    // ---- Rootbound Titan (Primeval Titan)

    // CR 701.23a, 701.23b: two nonbasic lands as it enters, and only one of the two allowed as it attacks
    @Test
    fun rootboundTitanFindsLandsEachTime() = scenario {
        libraries()
        alice.battlefield(*lands("Forest", 6))
        alice.hand(root)
        alice.library(vale, ox, reliquary)
        alice.casts(root)
        playOut(vale, reliquary)
        expect {
            vale.tapped shouldBe true
            reliquary.tapped shouldBe true
        }
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        alice.attacks(root)
        playOut("Swamp")
        expect {
            vale.tapped shouldBe false
            alice.battlefield.names.count { it == "Swamp" } shouldBe 1
        }
    }

    // ---- Hallowed Refuge Ward (Personal Sanctuary)

    // CR 615.1a, 611.3a: only in Alice's turn and only damage to Alice herself, not to her creature
    @Test
    fun refugeProtectsAliceInHerOwnTurn() {
        for ((aliceActive, aim) in listOf(true to "alice", false to "alice", true to ox)) scenario(players = 3) {
            alice.battlefield(refuge, ox)
            bob.hand(spark)
            turn(number = if (aliceActive) 4 else 3, active = if (aliceActive) alice else carol, priority = bob)
            bob.casts(spark, target = aim)
            playOut()
            expect {
                alice.life shouldBe if (aliceActive) 20 else 17
                if (aim == ox) alice.graveyard has ox
            }
        }
    }

    // ---- Vigil-Sworn Retaliator (Gideon's Avenger)

    // CR 603.2e, 508.1f: once for each attacker tapped, whoever it attacks, and not for one with vigilance; CR 602.2b: also a creature tapped for a
    // cost, but not Alice's own
    @Test
    fun retaliatorGrowsForEachOpponentsCreatureTapped() = scenario(players = 3) {
        alice.battlefield(retaliator, priest)
        bob.battlefield(runt, ox, sentinel)
        carol.battlefield(priest)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(runt, ox, sentinel, defender = "carol")
        playOut()
        expect { retaliator.counters(p1p1) shouldBe 2 }
        bob.passes()
        carol.activates(priest)
        playOut()
        expect {
            carol.life shouldBe 21
            retaliator.counters(p1p1) shouldBe 3
        }
        bob.passes()
        carol.passes()
        alice.activates(priest)
        playOut()
        expect {
            alice.life shouldBe 21
            retaliator.counters(p1p1) shouldBe 3
            retaliator.power shouldBe 5
        }
    }

    // ---- Boundless Ledger (Mind Unbound)

    // CR 122.1, 608.2c: one card the first time, two the next
    @Test
    fun ledgerDrawsOneMoreEachUpkeep() = scenario {
        libraries()
        alice.battlefield(ledger)
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut()
        expect { alice.hand.size shouldBe 1 }
        // and the draw of turn 3 (CR 504.1)
        advanceTo(TurnStep.Upkeep, turn = 5)
        playOut()
        expect {
            alice.hand.size shouldBe 4
            ledger.counters(CounterKind.Lore) shouldBe 2
        }
    }

    // CR 608.2h: destroyed in response, it gets no counter, but the two it had as it left the battlefield are still counted
    @Test
    fun ledgerGoneStillDrawsForTheCountersItHad() = scenario {
        libraries()
        alice.battlefield(ledger, counters = listOf(CounterKind.Lore to 2))
        bob.hand(unmaking)
        advanceTo(TurnStep.Upkeep, turn = 3)
        alice.passes()
        bob.casts(unmaking, target = ledger)
        playOut()
        expect {
            alice.graveyard has ledger
            alice.hand.size shouldBe 2
        }
    }
}
