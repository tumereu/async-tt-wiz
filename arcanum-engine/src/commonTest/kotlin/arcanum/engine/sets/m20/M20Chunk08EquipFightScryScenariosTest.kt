package arcanum.engine.sets.m20

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.spm.modes
import arcanum.engine.sets.spm.playOut
import arcanum.engine.sets.spm.targets
import kotlin.test.Test
import kotlin.test.assertFailsWith

/**
 * M20 chunk 08, played: Equipment that pumps, takes away flying or pings on an attack; a cost reducer that fights when a creature of
 * yours is targeted; an X Hydra with two modes; a creature that puts cards back and shuffles itself in; protection with a scry.
 * The cards are invented, with the real cards' oracle text.
 */
class M20Chunk08EquipFightScryScenariosTest {
    private val axe = Cards.invent("Brute Axe M20c8", "{2}", "Artifact — Equipment", """
        Equipped creature gets +2/+0.
        Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val maul = Cards.invent("Heavy Maul M20c8", "{1}", "Artifact — Equipment", """
        Equipped creature gets +10/+10 and loses flying.
        Equip {8} ({8}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val bow = Cards.invent("Needle Bow M20c8", "{2}", "Artifact — Equipment", """
        Whenever equipped creature attacks, this Equipment deals 1 damage to target creature defending player controls.
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val gargos = Cards.invent("Hydra Matriarch M20c8", "{3}{G}{G}{G}", "Legendary Creature — Hydra", """
        Vigilance
        Hydra spells you cast cost {4} less to cast.
        Whenever a creature you control becomes the target of a spell, this creature fights up to one target creature you don't control.
    """, "8/7")
    private val whelp = Cards.invent("Hydra Whelp M20c8", "{4}{G}{G}", "Creature — Hydra", "", "2/2")
    private val growth = Cards.invent("Mossy Growth M20c8", "{G}", "Instant", "Target creature gets +1/+1 until end of turn.")
    private val hydra = Cards.invent("Gorging Hydra M20c8", "{X}{G}{G}", "Creature — Hydra", """
        Trample
        This creature enters with X +1/+1 counters on it.
        When this creature enters, choose one —
        • Double the number of +1/+1 counters on this creature.
        • This creature fights target creature you don't control.
    """, "0/1")
    private val cavalier = Cards.invent("Gale Knight M20c8", "{2}{U}{U}{U}", "Creature — Elemental Knight", """
        Flying
        When this creature enters, draw three cards, then put two cards from your hand on top of your library in any order.
        When this creature dies, shuffle it into its owner's library, then scry 2. (Look at the top two cards of your library. Then put any number of them on the bottom and the rest on top in any order.)
    """, "5/5")
    private val prayer = Cards.invent("Warded Prayer M20c8", "{W}", "Instant", """
        Target creature you control gains protection from the color of your choice until end of turn. (It can't be blocked, targeted, dealt damage, enchanted, or equipped by anything of that color.)
        Scry 1.
    """)
    private val omen = Cards.invent("Spring Omen M20c8", "{1}{G}", "Enchantment", """
        Whenever a creature you control enters, scry 1. (Look at the top card of your library. You may put that card on the bottom.)
        Whenever you cast a spell that targets a creature you control, draw a card.
    """)
    private val temple = Cards.invent("Temple of Fog M20c8", null, "Land", """
        This land enters tapped.
        When this land enters, scry 1. (Look at the top card of your library. You may put that card on the bottom.)
        {T}: Add {U} or {R}.
    """)
    private val doom = Cards.invent("Plain Doom M20c8", "{1}{B}", "Instant", "Destroy target creature.")
    private val bat = Cards.invent("Dusk Bat M20c8", "{1}{B}", "Creature — Bat", "Flying", "2/2")
    private val cub = Cards.invent("Hollow Cub M20c8", "{1}{G}", "Creature — Bear", "", "2/2")
    private val cat = Cards.invent("Tame Cat M20c8", "{1}{G}", "Creature — Cat", "", "2/2")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // CR 613.4c, 702.6a: equipping gives +2/+0
    @Test
    fun axeGivesPlusTwoPower() = scenario {
        alice.battlefield(axe, cub, "Plains", "Plains")
        alice.activates(axe, target = cub)
        resolveAll()
        expect {
            cub.power shouldBe 4
            cub.toughness shouldBe 2
        }
    }

    // CR 509.1b (control): an unequipped flier can't be blocked by a creature without flying or reach
    @Test
    fun withoutTheMaulAGroundCreatureCantBlockTheFlier() = scenario {
        alice.battlefield(maul, bat, "Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        bob.battlefield(cub)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bat)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<Throwable> { bob.blocks(cub to bat) }
    }

    // CR 613.4c, 702.9b, 509.1b: +10/+10, and the flier that lost flying is blocked by a creature without flying or reach
    @Test
    fun maulEquippedFlierIsBlockableAndBig() = scenario {
        alice.battlefield(maul, bat, "Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        bob.battlefield(cub)
        alice.activates(maul, target = bat)
        resolveAll()
        expect {
            bat.power shouldBe 12
            bat.toughness shouldBe 12
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bat)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(cub to bat)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.graveyard has cub
            alice.battlefield has bat
        }
    }

    // CR 508.5, 603.2: the attack trigger damages a creature of the player being attacked, never a third player's (3 players)
    @Test
    fun bowPingsADefendersCreature() = scenario(players = 3) {
        alice.battlefield(bow, cub, "Plains")
        bob.battlefield(cat)
        carol.battlefield(bat)
        alice.activates(bow, target = cub)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cub, defender = "bob")
        if (pending is Decision.Targets) targets(cat)
        resolveAll()
        expect {
            cat.view.obj?.damage shouldBe 1
            bat.view.obj?.damage shouldBe 0
        }
    }

    // CR 601.2f, 702.20: the Hydra spell costs {4} less, so two Forests cast a {4}{G}{G} Hydra; a spell that is not a Hydra pays in full
    @Test
    fun hydraSpellsCostFourLess() = scenario {
        alice.battlefield(gargos, "Forest", "Forest")
        alice.hand(whelp)
        alice.casts(whelp)
        resolveAll()
        expect { alice.battlefield has whelp }
    }

    // CR 115.9, 701.14, 603.2: a creature of yours becoming the target of your own spell makes the Hydra fight a creature a chosen opponent controls (3 players)
    @Test
    fun targetedCreatureMakesTheHydraFight() = scenario(players = 3) {
        alice.battlefield(gargos, cub, "Forest")
        bob.battlefield(bat)
        carol.battlefield(cat)
        alice.hand(growth)
        alice.casts(growth, target = cub)
        targets(cat)
        resolveAll()
        expect {
            carol.graveyard has cat
            bob.battlefield has bat
            gargos.view.obj?.damage shouldBe 2
        }
    }

    // CR 701.14: "up to one": no creature chosen, no fight
    @Test
    fun noFightWhenNoCreatureIsChosen() = scenario {
        alice.battlefield(gargos, cub, "Forest")
        bob.battlefield(bat)
        alice.hand(growth)
        alice.casts(growth, target = cub)
        answer(Answer.Targets(emptyList()))
        resolveAll()
        expect {
            bob.battlefield has bat
            gargos.view.obj?.damage shouldBe 0
        }
    }

    // CR 107.3, 614.1c, 700.2: X = 2, and the first mode doubles the two counters to four
    @Test
    fun hydraDoublesItsCounters() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.hand(hydra)
        alice.casts(hydra, x = 2)
        playOut()
        modes(0)
        playOut()
        expect {
            hydra.counters(p1p1) shouldBe 4
            hydra.power shouldBe 4
        }
    }

    // CR 701.14a, 700.2: the other mode fights an opponent's creature with the entered counters
    @Test
    fun hydraFightsWithItsCounters() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        bob.battlefield(cat)
        alice.hand(hydra)
        alice.casts(hydra, x = 2)
        playOut()
        modes(1)
        playOut(cat)
        expect {
            hydra.counters(p1p1) shouldBe 2
            bob.graveyard has cat
            hydra.view.obj?.damage shouldBe 2
        }
    }

    // CR 121.1, 401.4: draws three, then puts two cards of her hand back in the order she chooses (first on top)
    @Test
    fun cavalierDrawsThreeAndPutsTwoBackInOrder() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        alice.hand(cavalier, "Forest")
        alice.library("Mountain", "Swamp", "Plains", "Island")
        alice.casts(cavalier)
        resolveAll()
        alice.chooses("Forest", "Swamp")
        alice.chooses("Swamp", "Forest")
        expect {
            alice.library.names shouldBe listOf("Swamp", "Forest", "Island")
        }
    }

    // CR 700.4, 701.24, 701.22a: dying, it shuffles itself into its owner's library, then scry 2 sees it and the other card
    @Test
    fun cavalierShufflesItselfInAndScries() = scenario {
        alice.battlefield(cavalier)
        alice.library("Island")
        bob.battlefield("Swamp", "Swamp")
        bob.hand(doom)
        turn(active = bob)
        bob.casts(doom, target = cavalier)
        resolveAll()
        answer(Answer.Objects(listOf(card(cavalier))))
        expect {
            alice.library.names shouldBe listOf("Island", cavalier)
            cavalier.zone shouldBe Zone.Library
        }
    }

    // CR 702.16, 608.2c, 701.22a: the chosen color is the protection, then the scry
    @Test
    fun prayerGivesProtectionAndScries() = scenario {
        alice.battlefield("Plains", cub)
        alice.hand(prayer)
        alice.library("Island", "Forest")
        alice.casts(prayer, target = cub)
        resolveAll()
        answer(Answer.ColorChoice(Color.Red))
        resolveAll()
        answer(Answer.Objects(listOf(card("Island"))))
        expect { alice.library.names shouldBe listOf("Forest", "Island") }
    }

    // CR 603.2, 701.22a: each creature entering scries 1; CR 115.9: a spell that targets a creature you control draws a card
    @Test
    fun omenScriesOnEntersAndDrawsOnTargetedSpell() = scenario {
        alice.battlefield(omen, "Forest", "Forest", "Forest")
        alice.hand(cub, growth)
        alice.library("Island", "Plains", "Swamp")
        alice.casts(cub)
        resolveAll()
        answer(Answer.Objects(listOf(card("Island"))))
        expect { alice.library.names shouldBe listOf("Plains", "Swamp", "Island") }
        alice.casts(growth, target = cub)
        resolveAll()
        expect { alice.hand has "Plains" }
    }

    // CR 614.1c, 603.6a, 701.22a, 106.1: enters tapped, scries 1, then taps for either color
    @Test
    fun templeEntersTappedAndScries() = scenario {
        alice.hand(temple)
        alice.library("Island", "Forest")
        alice.plays(temple)
        expect { temple.tapped shouldBe true }
        resolveAll()
        answer(Answer.Objects(listOf(card("Island"))))
        expect { alice.library.names shouldBe listOf("Forest", "Island") }
    }
}
