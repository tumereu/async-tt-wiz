package arcanum.engine.sets.ktk

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** KTK chunk 07: lands that enter tapped, counters a permanent enters with, one more counter than would be put, and a copy of any nonland permanent (CR 614.1). */
class KtkChunk07ReplacementsScenariosTest {
    private class DualOrTri(val name: String, val gains: Boolean, vararg val colors: Color)

    private fun gainLand(name: String, a: Color, b: Color) = DualOrTri(Cards.invent(name, null, "Land",
        "This land enters tapped.\nWhen this land enters, you gain 1 life.\n{T}: Add {${a.letter}} or {${b.letter}}."), true, a, b)
    private fun triLand(name: String, a: Color, b: Color, c: Color) = DualOrTri(Cards.invent(name, null, "Land",
        "This land enters tapped.\n{T}: Add {${a.letter}}, {${b.letter}}, or {${c.letter}}."), false, a, b, c)
    private val Color.letter: String get() = when (this) {
        Color.White -> "W"; Color.Blue -> "U"; Color.Black -> "B"; Color.Red -> "R"; Color.Green -> "G"
    }

    private val lands = listOf(
        gainLand("Cinderfell Grotto", Color.Black, Color.Red),
        gainLand("Petal-Strewn Sands", Color.Green, Color.White),
        gainLand("Bleakwater Inlet", Color.Blue, Color.Black),
        gainLand("Fernshade Hollow", Color.Black, Color.Green),
        gainLand("Craghorn Heights", Color.Red, Color.Green),
        gainLand("Ashswept Barrens", Color.White, Color.Black),
        gainLand("Rushwater Bluffs", Color.Blue, Color.Red),
        gainLand("Brambleroot Falls", Color.Green, Color.Blue),
        gainLand("Stillwater Cove", Color.White, Color.Blue),
        gainLand("Galecut Crag", Color.Red, Color.White),
        triLand("Borderland Camp", Color.Green, Color.Blue, Color.Red),
        triLand("Cloudpeak Abbey", Color.Blue, Color.Red, Color.White),
        triLand("Wanderer's Outpost", Color.Red, Color.White, Color.Black),
        triLand("Lotus-Crowned Palace", Color.Black, Color.Green, Color.Blue),
        triLand("Dustplain Citadel", Color.White, Color.Black, Color.Green),
    )
    private val pouch = Cards.invent("Suborner's Pouch", "{X}", "Artifact", """
        This artifact enters with X gem counters on it.
        {1}, {T}, Remove a gem counter from this artifact: Target creature can't attack or block this turn.
    """.trimIndent())
    private val pretender = Cards.invent("Cunning Pretender", "{2}{U}{U}", "Creature — Shapeshifter",
        "You may have this creature enter as a copy of any nonland permanent on the battlefield.", "0/0")
    private val hide = Cards.invent("Toughened Hide", "{G}", "Enchantment",
        "If one or more +1/+1 counters would be put on a creature you control, that many plus one +1/+1 counters are put on it instead.")
    private val swarm = Cards.invent("Carrion Fly Swarm", "{4}{B}", "Creature — Insect", """
        Flying
        This creature enters with two +1/+1 counters on it.
        Whenever another creature dies, put a +1/+1 counter on this creature.
    """.trimIndent(), "0/0")

    private val salvage = Cards.invent("Ktk07 Salvage", "{W}", "Sorcery", "Return target artifact card from your graveyard to the battlefield.")
    private val grove = Cards.invent("Ktk07 Walking Grove", null, "Land Creature — Forest Dryad", "", "1/1")
    private val mantle = Cards.invent("Ktk07 Mantle", "{1}{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +2/+2.")
    private val ownMantle = Cards.invent("Ktk07 Kin Mantle", "{1}{W}", "Enchantment — Aura", "Enchant creature you control\nEnchanted creature gets +2/+2.")
    private val veiled = Cards.invent("Ktk07 Veiled Boar", "{2}{G}", "Creature — Boar", "Hexproof", "3/2")
    private val masked = Cards.invent("Ktk07 Masked Ox", "{4}{G}", "Creature — Ox", "Morph {G}", "5/4")
    private val rainOfAsh = Cards.invent("Ktk07 Rain of Ash", "{1}{R}", "Sorcery", "Ktk07 Rain of Ash deals 2 damage to each creature.")
    private val rally = Cards.invent("Ktk07 Rally", "{1}{G}", "Sorcery", "Put a +1/+1 counter on each creature you control.")
    private val tinker = Cards.invent("Ktk07 Tinkering", "{G}", "Sorcery", "Put a +1/+1 counter on target artifact.")
    private val surge = Cards.invent("Ktk07 Surge", "{X}{G}", "Instant", "Put X +1/+1 counters on target creature.")
    private val wither = Cards.invent("Ktk07 Wither", "{B}", "Instant", "Put a -1/-1 counter on target creature.")

    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val gem = CounterKind.Named("gem")

    /** Resolves everything; the order of several replacements makes no difference here (CR 616.1). */
    private fun Scenario.finish(vararg picks: String) {
        var guard = 20
        do {
            while (pending is Decision.ChooseReplacement) answer(Answer.Replacement(0))
            playOut(*picks)
        } while (pending is Decision.ChooseReplacement && guard-- > 0)
        assertEquals(null, pending)
    }

    /** The names a copy may be made of, once the choice is open. */
    private fun Scenario.offered(): List<String?> {
        while (pending == null) allPass()
        return decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }
    }

    // ---- Lands

    // CR 614.1d, 110.5b, 603.6a: tapped as it enters, so no mana that turn; CR 502.3, 605.1a, 106.1: untapped in its controller's next untap
    // step, then one mana of a colour it names
    @Test
    fun landsEnterTappedAndTapForEachOfTheirColorsAfterUntapping() {
        for (land in lands) for (color in land.colors) scenario {
            alice.library("Island", "Island")
            bob.library("Island", "Island")
            alice.hand(land.name)
            alice.plays(land.name)
            expect { land.name.tapped shouldBe true }
            assertFalse(land.name in activatable())
            assertEquals(if (land.gains) 1 else 0, state.stack.size, "${land.name}: its trigger uses the Stack, entering tapped doesn't")
            resolveAll()
            expect {
                alice.life shouldBe if (land.gains) 21 else 20
                bob.life shouldBe 20
            }
            advanceTo(TurnStep.PrecombatMain, turn = 3)
            expect { land.name.tapped shouldBe false }
            alice.activates(land.name)
            assertEquals(land.colors.toSet(), decision<Decision.ChooseColor>().among.toSet())
            alice.answers(Answer.ColorChoice(color))
            assertTrue(state.stack.isEmpty())
            assertEquals(listOf<Color?>(color), alice.pool.map { it.color })
            expect { land.name.tapped shouldBe true }
        }
    }

    // ---- Suborner's Pouch

    // CR 107.3m, 122.6: as many counters as the X paid; CR 602.5a: an artifact that isn't a creature may tap at once; CR 509.1b: the target
    // can't block, another creature can
    @Test
    fun pouchEntersWithXCountersAndStopsABlocker() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", Plain.bear)
        alice.hand(pouch)
        bob.battlefield(Plain.turtle, Plain.wall)
        alice.casts(pouch, x = 2)
        resolveAll()
        expect { pouch.counters(gem) shouldBe 2 }
        alice.activates(pouch, target = Plain.turtle)
        expect {
            pouch.counters(gem) shouldBe 1
            pouch.tapped shouldBe true
        }
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(Plain.turtle to Plain.bear) }
        bob.blocks(Plain.wall to Plain.bear)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 20 }
    }

    // CR 508.1c: in another player's turn the target can't attack; CR 514.2: the next turn it can block again
    @Test
    fun pouchStopsAnAttackerForThatTurnOnly() = scenario(players = 3) {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield("Plains")
        alice.battlefield(pouch, counters = listOf(gem to 1))
        bob.battlefield(Plain.ogre, Plain.bear)
        carol.battlefield(Plain.elf)
        carol.library("Island", "Island")
        alice.activates(pouch, target = Plain.ogre)
        expect { pouch.counters(gem) shouldBe 0 }
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { bob.attacks(Plain.ogre, defender = "carol") }
        bob.attacks(Plain.bear, defender = "carol")
        advanceTo(TurnStep.EndOfCombat)
        expect { carol.life shouldBe 18 }
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        carol.attacks(Plain.elf, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.ogre to Plain.elf)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 20
            carol.graveyard has Plain.elf
        }
    }

    // CR 107.3m: X is 0 for a permanent that wasn't a spell; CR 118.3, 602.2b: without a counter to remove the cost can't be paid
    @Test
    fun pouchReturnedFromTheGraveyardHasNoCounters() = scenario {
        alice.battlefield("Plains", "Plains", Plain.bear)
        alice.graveyard(pouch)
        alice.hand(salvage)
        alice.casts(salvage, target = pouch)
        finish(pouch)
        expect {
            alice.battlefield has pouch
            pouch.counters(gem) shouldBe 0
            pouch.tapped shouldBe false
        }
        assertFalse(pouch in activatable())
        assertFails { alice.activates(pouch, target = Plain.bear) }
    }

    // ---- Cunning Pretender

    // CR 614.1c, 614.12a: chosen as it enters among every player's permanents that aren't lands, a land creature is a land; CR 707.2: it is
    // the enchantment it copies, no creature, and both replacements apply to its controller's creatures only
    @Test
    fun pretenderCopiesAnEnchantmentButNoLand() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Forest", Plain.bear)
        alice.hand(pretender, Plain.growth)
        bob.battlefield(hide, grove, "Swamp")
        carol.battlefield(Plain.idol, "Plains")
        carol.battlefield(Plain.walker, counters = listOf(CounterKind.Loyalty to 3))
        alice.casts(pretender)
        assertEquals(setOf<String?>(Plain.bear, hide, Plain.idol, Plain.walker), offered().toSet())
        alice.chooses(hide)
        finish()
        expect {
            card(pretender).view.name shouldBe hide
            pretender.types shouldBe listOf(CardType.Enchantment)
            pretender.colors shouldBe listOf(Color.Green)
        }
        alice.casts(Plain.growth, target = Plain.bear)
        finish()
        expect { Plain.bear.counters(p1p1) shouldBe 2 }
    }

    // CR 614.1c, 704.5f: "you may": copying nothing, it is a 0/0 and dies
    @Test
    fun pretenderCopyingNothingDies() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(pretender)
        bob.battlefield(Plain.ogre)
        alice.casts(pretender)
        assertEquals(listOf<String?>(Plain.ogre), offered())
        alice.chooses()
        finish()
        expect { alice.graveyard has pretender }
    }

    // CR 306.5b, 707.2: a copy of a planeswalker enters with its printed loyalty, whatever the original has left; CR 606.3: used at once
    @Test
    fun pretenderAsAPlaneswalkerEntersWithItsPrintedLoyalty() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(pretender)
        bob.battlefield(Plain.walker, counters = listOf(CounterKind.Loyalty to 1))
        alice.casts(pretender)
        finish(Plain.walker)
        expect {
            pretender.types shouldBe listOf(CardType.Planeswalker)
            pretender.counters(CounterKind.Loyalty) shouldBe 3
            Plain.walker.counters(CounterKind.Loyalty) shouldBe 1
        }
        alice.activates(pretender)
        finish()
        expect {
            pretender.counters(CounterKind.Loyalty) shouldBe 4
            alice.life shouldBe 21
        }
    }

    // CR 303.4f: it doesn't resolve as an Aura spell, so its controller chooses what it enchants; no target: an opponent's hexproof creature too
    @Test
    fun pretenderAsAnAuraEnchantsAChosenCreature() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", Plain.bear)
        alice.hand(pretender)
        bob.battlefield(Plain.ogre, mantle)
        attach(mantle, Plain.ogre)
        carol.battlefield(veiled)
        alice.casts(pretender)
        assertTrue(mantle in offered())
        alice.chooses(mantle)
        assertEquals(setOf<String?>(Plain.bear, Plain.ogre, veiled), offered().toSet())
        alice.chooses(veiled)
        finish()
        expect {
            alice.battlefield has pretender
            pretender.types shouldBe listOf(CardType.Enchantment)
            veiled.power shouldBe 5
            veiled.toughness shouldBe 4
            Plain.ogre.power shouldBe 5
            Plain.bear.power shouldBe 2
        }
        assertEquals<TargetRef?>(target(veiled), state.objOrThrow(card(pretender)).attachedTo)
    }

    // CR 303.4g: with nothing the copied Aura could enchant, it goes from the Stack to its owner's graveyard and never enters
    @Test
    fun pretenderAsAnAuraWithNothingToEnchantGoesToTheGraveyard() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(pretender)
        bob.battlefield(Plain.ogre, ownMantle)
        attach(ownMantle, Plain.ogre)
        alice.casts(pretender)
        finish(ownMantle)
        expect {
            alice.graveyard has pretender
            alice.battlefield lacks pretender
            Plain.ogre.power shouldBe 5
        }
    }

    // CR 107.3m, 707.2: counters aren't copied, and no X was chosen for the Pretender: the copied Pouch enters with none
    @Test
    fun pretenderAsAPouchHasNoCounters() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(pretender)
        bob.battlefield(pouch, counters = listOf(gem to 3))
        alice.casts(pretender)
        finish(pouch)
        expect {
            pretender.types shouldBe listOf(CardType.Artifact)
            pretender.counters(gem) shouldBe 0
            pouch.counters(gem) shouldBe 3
        }
    }

    // CR 616.1c, 707.5, 614.12: first the copy, then what the copied card enters with, one more for its controller's Hide
    @Test
    fun pretenderAsASwarmEntersWithItsCounters() {
        for (withHide in listOf(true, false)) scenario {
            alice.battlefield("Island", "Island", "Island", "Island")
            if (withHide) alice.battlefield(hide) else bob.battlefield(hide)
            alice.hand(pretender)
            bob.battlefield(swarm, counters = listOf(p1p1 to 6))
            alice.casts(pretender)
            finish(swarm)
            expect {
                pretender.counters(p1p1) shouldBe if (withHide) 3 else 2
                pretender.power shouldBe if (withHide) 3 else 2
                pretender.subtypes shouldBe listOf(Subtype("Insect"))
                pretender hasKeyword Keyword.Flying
            }
        }
    }

    // CR 708.2, 707.2: a face-down permanent's copiable values are a nameless colorless 2/2 creature: the copy is that, face up, without morph
    @Test
    fun pretenderAsAFaceDownCreatureIsAPlainTwoTwo() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Forest")
        alice.hand(pretender)
        bob.battlefield(masked, faceDown = true)
        alice.casts(pretender)
        finish(masked)
        expect {
            card(pretender).view.name shouldBe null
            pretender.types shouldBe listOf(CardType.Creature)
            pretender.subtypes shouldBe emptyList()
            pretender.colors shouldBe emptyList()
            pretender.power shouldBe 2
            pretender.toughness shouldBe 2
        }
        assertFalse(state.objOrThrow(card(pretender)).faceDown)
        assertFalse(pretender in activatable())
    }

    // ---- Toughened Hide

    // CR 614.5, 616.1: each of two applies once: 1 + 1 + 1; CR 109.5: whoever puts them, on its controller's creatures only
    @Test
    fun hidesAddOneEachWhoeverPutsTheCounters() = scenario(players = 3) {
        turn(number = 1, active = bob)
        alice.battlefield(hide, hide, Plain.bear)
        bob.battlefield("Forest", "Forest", Plain.ogre)
        bob.hand(Plain.growth, Plain.growth)
        bob.casts(Plain.growth, target = Plain.bear)
        finish()
        bob.casts(Plain.growth, target = Plain.ogre)
        finish()
        expect {
            Plain.bear.counters(p1p1) shouldBe 3
            Plain.ogre.counters(p1p1) shouldBe 1
        }
    }

    // CR 614.1a, 122.6: each creature's counters are one event of their own; a noncreature artifact's and other counters stay as they are
    @Test
    fun hideAddsToEachCreatureOnlyAndOnlyPlusCounters() = scenario {
        alice.battlefield(hide, Plain.bear, Plain.giant, Plain.idol, Plain.golem)
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Swamp")
        alice.hand(rally, tinker, tinker, wither)
        alice.casts(rally)
        finish()
        expect {
            Plain.bear.counters(p1p1) shouldBe 2
            Plain.giant.counters(p1p1) shouldBe 2
            Plain.golem.counters(p1p1) shouldBe 2
            Plain.idol.counters(p1p1) shouldBe 0
        }
        alice.casts(tinker, target = Plain.idol)
        finish()
        alice.casts(tinker, target = Plain.golem)
        finish()
        alice.casts(wither, target = Plain.giant)
        finish()
        expect {
            Plain.idol.counters(p1p1) shouldBe 1
            Plain.golem.counters(p1p1) shouldBe 4
        }
        // CR 122.3: the -1/-1 counter goes with one +1/+1 counter; two of them would have taken both
        expect {
            Plain.giant.counters(p1p1) shouldBe 1
            Plain.giant.counters(CounterKind.PowerToughness(-1, -1)) shouldBe 0
        }
    }

    // CR 614.7: "one or more": no counters would be put, so there is nothing to replace
    @Test
    fun hideAddsNothingToNoCounters() {
        for ((x, counters) in listOf(0 to 0, 2 to 3)) scenario {
            alice.battlefield(hide, Plain.bear, "Forest", "Forest", "Forest")
            alice.hand(surge)
            alice.casts(surge, target = Plain.bear, x = x)
            finish()
            expect { Plain.bear.counters(p1p1) shouldBe counters }
        }
    }

    // ---- Carrion Fly Swarm

    // CR 603.10a, 704.7: creatures dying at once each trigger it, any player's; alone it dies with them and gets nothing (CR 400.7), with a Hide
    // it entered with a third counter, survives and gets two for each of them
    @Test
    fun swarmGrowsForEachOtherCreatureThatDies() {
        for (withHide in listOf(true, false)) scenario(players = 3) {
            alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Mountain", "Mountain")
            if (withHide) alice.battlefield(hide)
            alice.battlefield(Plain.idol)
            alice.hand(swarm, rainOfAsh)
            bob.battlefield(Plain.bear, Plain.giant)
            carol.battlefield(Plain.elf)
            alice.casts(swarm, paying = List(5) { "Swamp#$it" })
            finish()
            expect {
                swarm.counters(p1p1) shouldBe if (withHide) 3 else 2
                swarm hasKeyword Keyword.Flying
            }
            alice.casts(rainOfAsh)
            finish()
            expect {
                bob.graveyard has Plain.bear
                carol.graveyard has Plain.elf
                bob.battlefield has Plain.giant
                if (withHide) swarm.counters(p1p1) shouldBe 7 else alice.graveyard has swarm
            }
        }
    }
}
