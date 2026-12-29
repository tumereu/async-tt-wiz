package arcanum.engine.sets.frf

import arcanum.api.Keyword
import arcanum.api.KeywordKind
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals

/** FRF chunk 03: Auras that count your Auras, that give a keyword while you control a colour, that shrink, and that pay out as the creature dies. */
class FrfChunk03AurasScenariosTest {
    private val daydream = Cards.invent("Elder's Daydream", "{3}{W}", "Enchantment — Aura",
        "Enchant creature\nWhen this Aura enters, draw a card for each Aura you control that's attached to a creature.\n" +
            "Enchanted creature gets +1/+1 for each Aura you control that's attached to a creature.")
    private fun runemark(name: String, cost: String, keyword: String, colors: String) = Cards.invent(name, cost, "Enchantment — Aura",
        "Enchant creature\nEnchanted creature gets +2/+2.\nEnchanted creature has $keyword as long as you control a $colors permanent.")
    private val dunehold = runemark("Dunehold Runemark", "{2}{W}", "vigilance", "black or green")
    private val skytrail = runemark("Skytrail Runemark", "{2}{U}", "flying", "red or white")
    private val swiftblade = runemark("Swiftblade Runemark", "{2}{R}", "first strike", "white or black")
    private val gravemire = runemark("Gravemire Runemark", "{2}{B}", "deathtouch", "green or blue")
    private val frostclaw = runemark("Frostclaw Runemark", "{2}{G}", "trample", "blue or red")
    private val grudge = Cards.invent("Forebear's Grudge", "{B}{B}", "Enchantment — Aura",
        "Enchant creature\nWhen this Aura enters, put a +1/+1 counter on target creature you control.\nEnchanted creature gets -1/-1.")
    private val fruit = Cards.invent("Fruit of the Eldest Bough", "{3}{G}", "Enchantment — Aura",
        "Enchant creature\nWhen enchanted creature dies, you gain X life and draw X cards, where X is its toughness.")

    private val unbinding = Cards.invent("Frf03 Unbinding", "{0}", "Instant", "Destroy target enchantment.")
    private val quietWard = Cards.invent("Frf03 Quiet Ward", "{0}", "Enchantment — Aura", "Enchant creature\nEnchanted creature has reach.")
    private val fieldWard = Cards.invent("Frf03 Field Ward", "{0}", "Enchantment — Aura", "Enchant land\nEnchanted land has \"{T}: Draw a card.\"")
    private val curse = Cards.invent("Frf03 Curse of Whispers", "{0}", "Enchantment — Aura Curse", "Enchant player\nAt the beginning of enchanted player's upkeep, that player loses 1 life.")
    private val boots = Cards.invent("Frf03 Boots", "{0}", "Artifact — Equipment", "Equipped creature has haste.\nEquip {1}")
    private val waking = Cards.invent("Frf03 Waking Grove", "{0}", "Instant", "Target land you control becomes a 4/4 Elemental creature until end of turn. It's still a land.")
    private val rat = Cards.invent("Frf03 Dusk Rat", "{B}", "Creature — Rat", "", "1/1")

    // ---- Elder's Daydream

    // CR 608.2h, 613.4c: alone it counts itself; CR 611.3a: another Aura of yours, on an opponent's creature too, counts while it is there
    @Test
    fun theDaydreamCountsItselfAndTheAurasThatComeAndGo() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", Plain.bear)
        bob.battlefield(Plain.ogre)
        alice.hand(daydream, quietWard, unbinding)
        alice.library("Island", "Island", "Island")
        alice.casts(daydream, target = Plain.bear)
        playOut()
        expect {
            alice.library.size shouldBe 2
            Plain.bear.power shouldBe 3
            Plain.bear.toughness shouldBe 3
        }
        alice.casts(quietWard, target = Plain.ogre)
        playOut()
        expect { Plain.bear.power shouldBe 4; Plain.ogre.power shouldBe 3 }
        alice.casts(unbinding, target = quietWard)
        playOut()
        expect { Plain.bear.power shouldBe 3; alice.library.size shouldBe 2 }
    }

    // CR 109.5, 303.4b, 303.4e: only Auras, only yours, only those on a creature: not one on a land or a player, not Equipment, not an opponent's Aura on
    // your creature; CR 611.3a: a land that becomes a creature makes its Aura count
    @Test
    fun whatTheDaydreamDoesntCount() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Mountain", Plain.bear, dunehold, fieldWard, curse, boots)
        bob.battlefield(quietWard)
        carol.battlefield(Plain.ogre)
        attach(dunehold, Plain.ogre)
        attach(fieldWard, "Mountain")
        attach(curse, "carol")
        attach(boots, Plain.bear)
        attach(quietWard, Plain.bear)
        alice.hand(daydream, waking)
        alice.library("Island", "Island", "Island", "Island")
        alice.casts(daydream, target = Plain.bear)
        playOut()
        expect {
            alice.library.size shouldBe 2
            Plain.bear.power shouldBe 4
            Plain.ogre.power shouldBe 5
        }
        alice.casts(waking, target = "Mountain")
        playOut()
        expect { Plain.bear.power shouldBe 5; alice.library.size shouldBe 2 }
    }

    // CR 608.2h: destroyed before its trigger resolves, it no longer counts; the other Aura still does
    @Test
    fun aDaydreamDestroyedInResponseCountsOnlyTheOthers() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", Plain.bear, quietWard)
        attach(quietWard, Plain.bear)
        alice.hand(daydream, unbinding)
        alice.library("Island", "Island", "Island")
        alice.casts(daydream, target = Plain.bear)
        resolve()
        expect { Plain.bear.power shouldBe 4; stack.size shouldBe 1 }
        alice.casts(unbinding, target = daydream)
        playOut()
        expect { alice.library.size shouldBe 2; Plain.bear.power shouldBe 2 }
    }

    // ---- Runemarks

    private class Mark(val name: String, val keyword: KeywordKind, val either: List<String>, val neither: List<String>)
    private val marks = listOf(
        Mark(dunehold, Keyword.Vigilance.kind, listOf(rat, Plain.elf), listOf(Plain.flyer, Plain.turtle, Plain.ogre)),
        Mark(skytrail, Keyword.Flying.kind, listOf(Plain.ogre, Plain.flyer), listOf(Plain.turtle, rat, Plain.elf)),
        Mark(swiftblade, Keyword.FirstStrike.kind, listOf(Plain.flyer, rat), listOf(Plain.turtle, Plain.ogre, Plain.elf)),
        Mark(gravemire, Keyword.Deathtouch.kind, listOf(Plain.elf, Plain.turtle), listOf(Plain.flyer, rat, Plain.ogre)),
        Mark(frostclaw, Keyword.Trample.kind, listOf(Plain.turtle, Plain.ogre), listOf(Plain.flyer, rat, Plain.elf)),
    )

    // CR 611.3a: the keyword while you control a permanent of either colour, gone with it; +2/+2 all the while
    @Test
    fun aRunemarkGivesItsKeywordWhileYouControlEitherColor() {
        for (mark in marks) for (colored in mark.either) scenario {
            alice.battlefield("Swamp", Plain.golem, mark.name, colored)
            attach(mark.name, Plain.golem)
            alice.hand(Plain.doom)
            expect { Plain.golem.power shouldBe 5; Plain.golem.toughness shouldBe 5; Plain.golem hasKeyword mark.keyword }
            alice.casts(Plain.doom, target = colored)
            playOut()
            expect { Plain.golem.power shouldBe 5; Plain.golem lacksKeyword mark.keyword }
        }
    }

    // CR 109.5: the other colours don't count, nor do an opponent's permanents ("you" is the Aura's controller, also on an opponent's creature)
    @Test
    fun aRunemarkIgnoresOtherColorsAndOpponentsPermanents() {
        for (mark in marks) scenario {
            alice.battlefield(mark.name, *mark.neither.toTypedArray())
            bob.battlefield(Plain.golem, *mark.either.toTypedArray())
            attach(mark.name, Plain.golem)
            expect { Plain.golem.power shouldBe 5; Plain.golem lacksKeyword mark.keyword }
        }
    }

    // ---- Forebear's Grudge

    // CR 704.5f, 704.5m: the 1/1 it enchants dies at once and the Aura with it; CR 603.3d, 113.7a: its trigger still targets a creature of yours
    @Test
    fun theGrudgeKillsASmallCreatureAndStillGivesItsCounter() = scenario {
        alice.battlefield("Swamp", "Swamp", Plain.bear, Plain.turtle)
        bob.battlefield(Plain.elf, Plain.ogre)
        alice.hand(grudge)
        alice.casts(grudge, target = Plain.elf)
        resolve()
        assertEquals(setOf(target(Plain.bear), target(Plain.turtle)), decision<Decision.Targets>().options.toSet())
        targets(Plain.bear)
        playOut()
        expect {
            Plain.elf.zone shouldBe Zone.Graveyard
            grudge.zone shouldBe Zone.Graveyard
            Plain.bear.counters(Plain.p1p1) shouldBe 1
            Plain.bear.power shouldBe 3
        }
    }

    // CR 613.4c: on a larger creature it stays
    @Test
    fun theGrudgeShrinksALargerCreature() = scenario {
        alice.battlefield("Swamp", "Swamp", Plain.bear)
        bob.battlefield(Plain.ogre)
        alice.hand(grudge)
        alice.casts(grudge, target = Plain.ogre)
        playOut(Plain.bear)
        expect { Plain.ogre.power shouldBe 2; Plain.ogre.toughness shouldBe 2; Plain.bear.power shouldBe 3; grudge.zone shouldBe Zone.Battlefield }
    }

    // ---- Fruit of the Eldest Bough

    // CR 603.10a, 109.5: the toughness it last had, its counter included; the Aura's controller gains and draws, not the creature's
    @Test
    fun theFruitPaysItsControllerForAnOpponentsCreature() = scenario {
        alice.battlefield("Swamp", fruit)
        bob.battlefield(Plain.elf, counters = listOf(Plain.p1p1 to 1))
        attach(fruit, Plain.elf)
        alice.hand(Plain.doom)
        alice.library("Island", "Island", "Island")
        alice.casts(Plain.doom, target = Plain.elf)
        playOut()
        expect { alice.life shouldBe 22; bob.life shouldBe 20; alice.library.size shouldBe 1; fruit.zone shouldBe Zone.Graveyard }
    }

    // CR 603.10a, 704.5f: a creature that died of toughness 0 had toughness 0
    @Test
    fun theFruitPaysNothingForToughnessZero() = scenario {
        alice.battlefield("Swamp", "Swamp", Plain.bear, fruit)
        bob.battlefield(Plain.elf)
        attach(fruit, Plain.elf)
        alice.hand(grudge)
        alice.library("Island", "Island")
        alice.casts(grudge, target = Plain.elf)
        playOut(Plain.bear)
        expect { Plain.elf.zone shouldBe Zone.Graveyard; alice.life shouldBe 20; alice.library.size shouldBe 2 }
    }
}
