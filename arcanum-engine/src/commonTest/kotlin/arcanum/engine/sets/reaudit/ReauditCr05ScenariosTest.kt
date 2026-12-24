package arcanum.engine.sets.reaudit

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.ManaCost
import arcanum.api.ManaSymbol
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.casting.Costs
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ecl.paySuggested
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 05 (push 2026-12-22), played: an emblem's activated ability (CR 114.4); changing a spell's targets
 * (CR 115.7a–f) and copying it with new ones (CR 707.10c); "targets only a single" (CR 115.9c); hybrid and Phyrexian symbols announced
 * before cost reductions (CR 601.2b, 601.2f, 118.7e); one alternative cost (CR 118.9a); "if you do" after a draw (CR 118.12); paying 0
 * life (CR 118.3b). The cards are invented, with real cards' oracle wording.
 */
class ReauditCr05ScenariosTest {
    private val elf = Cards.invent("Grove Scout C05", "{G}", "Creature — Elf Scout", "", "1/1")
    private val bear = Cards.invent("Moss Bear C05", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Hill Ogre C05", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val wolf = Cards.invent("Den Wolf C05", "{2}{G}", "Creature — Wolf", "", "4/4")

    // ---- 1. An emblem's activated ability

    private val vexis = Cards.invent("Vexis, Pact Keeper C05", "{3}{B}", "Legendary Planeswalker — Vexis", """
        [+1]: You gain 1 life.
        [−1]: You get an emblem with "Tap an untapped artifact you control: This emblem deals 1 damage to any target."
    """, loyalty = "3")
    private val trinket = Cards.invent("Brass Trinket C05", "{1}", "Artifact", "", null)

    // CR 114.4, 113.6p: the emblem's abilities function in the command zone, so its owner activates it there
    @Test
    fun anEmblemsActivatedAbilityIsActivated() = scenario(players = 3) {
        alice.battlefield(vexis, counters = listOf(CounterKind.Loyalty to 3))
        alice.battlefield(trinket)
        alice.activates(vexis, ability = 1)
        resolveStack()
        val emblem = state.command.single()
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().any { it.source == emblem }, "the emblem's ability is offered")
        assertFalse(Engine.options(state, bob.id).filterIsInstance<Input.Activate>().any { it.source == emblem }, "only its owner may activate it")
        perform(Input.Activate(alice.id, emblem, view()[emblem]!!.characteristics!!.abilities.single().origin))
        playOut(trinket, "carol")
        expect {
            carol.life shouldBe 19
            bob.life shouldBe 20
            trinket.tapped shouldBe true
        }
    }

    // ---- 2–4, 7, 8. Changing targets

    private val twinDoom = Cards.invent("Twin Doom C05", "{3}{B}{B}", "Sorcery", "Destroy two target creatures.", null)
    private val lureMite = Cards.invent("Lure Mite C05", "{2}", "Artifact Creature — Insect", "{U/P}: Change a target of target spell or ability to this creature.", "1/1")
    private val pitBrawl = Cards.invent("Pit Brawl C05", "{1}{G}", "Sorcery", "Target creature fights another target creature.", null)
    private val gustTwist = Cards.invent("Gust Twist C05", "{1}{U}", "Instant", "Change the target of target spell or ability with a single target.\nDraw a card.", null)
    private val stormSpark = Cards.invent("Storm Spark C05", "{1}{R}", "Instant", "Storm Spark C05 deals 3 damage to target creature.", null)
    private val forkedEmber = Cards.invent("Forked Ember C05", "{2}{R}", "Sorcery", "Forked Ember C05 deals 4 damage divided as you choose among one or two targets.", null)
    private val fangStrike = Cards.invent("Fang Strike C05", "{1}{G}", "Instant", "Target creature you control deals damage equal to its power to another target creature.", null)
    private val echoMind = Cards.invent("Echo Mind C05", "{3}{U}", "Creature — Human Wizard",
        "Whenever an opponent casts an instant or sorcery spell, you gain 1 life. You may choose new targets for that spell.", "2/2")
    private val stoneBrute = Cards.invent("Stone Brute C05", "{4}", "Artifact Creature — Golem", "", "4/6")
    private val echoFork = Cards.invent("Echo Fork C05", "{U}{R}", "Instant", "Copy target instant or sorcery spell. You may choose new targets for the copy.", null)

    /** Bob casts [spell] without its costs, targeting [targets], and Alice gets priority with it on the Stack. */
    private fun Scenario.bobCasts(spell: String, vararg targets: String, divided: List<Int> = emptyList()) {
        bob.hand(spell)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(spell, targets = targets.toList(), divided = divided)
        while (state.priority.holder != alice.id) passPriority()
    }

    // CR 115.7b: "change a target" changes one target only: the Mite and the one target Alice keeps targeted are destroyed, the other lives
    @Test
    fun changeATargetChangesOnlyOne() = scenario(players = 3) {
        alice.battlefield(elf, bear, lureMite, "Island")
        bobCasts(twinDoom, elf, bear)
        alice.activates(lureMite, target = twinDoom)
        playOut()
        val asked = decision<Decision.Targets>()
        assertEquals(setOf(target(elf), target(bear)), asked.options.toSet())
        answer(Answer.Targets(listOf(target(bear))))
        playOut()
        expect {
            alice.graveyard has lureMite
            alice.graveyard has elf
            alice.battlefield has bear
        }
    }

    // CR 115.7b: the choice of which target changes is the slot a host knows it by (Decision.Targets.CHANGED_TARGET), asked about the
    // spell whose target changes while the Mite's ability resolves, so a host names what the target changes to (STK-264)
    @Test
    fun theChoiceOfWhichTargetChangesSaysWhatItChangesTo() = scenario(players = 3) {
        alice.battlefield(elf, bear, lureMite, "Island")
        bobCasts(twinDoom, elf, bear)
        alice.activates(lureMite, target = twinDoom)
        playOut()
        val asked = decision<Decision.Targets>()
        assertEquals(Decision.Targets.CHANGED_TARGET, asked.slot)
        assertEquals((target(twinDoom) as arcanum.engine.state.TargetRef.Object).id, asked.source, "asked about the spell whose target changes")
        val resolving = (state.pending?.continuation as? arcanum.engine.decision.Continuation.Resolving)?.let { state.stackItems[it.item] ?: it.left }
        assertEquals((target(lureMite) as arcanum.engine.state.TargetRef.Object).id, resolving?.source, "while the Mite's ability resolves")
    }

    // CR 115.7b: of a fight's two targets only the one Alice chooses becomes the Mite: the Ogre fights the Mite, the Wolf is left out
    @Test
    fun changeATargetOfAFightChangesOneSlot() = scenario {
        alice.battlefield(wolf, lureMite, "Island")
        bob.battlefield(ogre)
        bobCasts(pitBrawl, ogre, wolf)
        alice.activates(lureMite, target = pitBrawl)
        playOut()
        answer(Answer.Targets(listOf(target(wolf))))
        playOut()
        expect {
            alice.graveyard has lureMite
            ogre.view.obj?.damage shouldBe 1
            wolf.view.obj?.damage shouldBe 0
        }
    }

    // CR 115.7e, 115.3: the Mite already is the first target, and "another target creature" can't be it too: nothing changes, the Mite
    // fights the Ogre rather than itself
    @Test
    fun changeATargetKeepsAnotherTargetDifferent() = scenario {
        alice.battlefield(lureMite, "Island")
        bob.battlefield(ogre)
        bobCasts(pitBrawl, lureMite, ogre)
        alice.activates(lureMite, target = pitBrawl)
        playOut()
        expect {
            alice.graveyard has lureMite
            ogre.view.obj?.damage shouldBe 1
        }
    }

    // CR 115.7a: "change the target" must pick another legal target: the Ogre isn't offered, the Elf takes the 3 damage
    @Test
    fun changeTheTargetPicksAnotherOne() = scenario(players = 3) {
        alice.battlefield(elf, "Island", "Island")
        alice.hand(gustTwist)
        alice.library("Island")
        bob.battlefield(ogre)
        bobCasts(stormSpark, ogre)
        alice.casts(gustTwist, target = stormSpark)
        playOut()
        assertEquals(listOf(target(elf)), decision<Decision.Targets>().options, "the Ogre isn't offered again")
        playOut(elf)
        expect {
            alice.graveyard has elf
            ogre.view.obj?.damage shouldBe 0
            alice.hand.size shouldBe 1
        }
    }

    // CR 115.7a: with no other legal target, the target stays; the card is still drawn
    @Test
    fun changeTheTargetWithNoOtherKeepsIt() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(gustTwist)
        alice.library("Island")
        bob.battlefield(ogre)
        bobCasts(stormSpark, ogre)
        alice.casts(gustTwist, target = stormSpark)
        playOut()
        expect {
            bob.graveyard has ogre
            alice.hand.size shouldBe 1
        }
    }

    // CR 115.7f: the division stays: the new target is dealt the 4 the old one was to be dealt
    @Test
    fun aDividedAmountMovesWithTheTarget() = scenario {
        alice.battlefield(elf, "Island", "Island")
        alice.hand(gustTwist)
        alice.library("Island")
        bob.battlefield(ogre, stoneBrute)
        bobCasts(forkedEmber, stoneBrute, divided = listOf(4))
        alice.casts(gustTwist, target = forkedEmber)
        playOut(ogre)
        expect {
            bob.graveyard has ogre
            stoneBrute.view.obj?.damage shouldBe 0
        }
    }

    // CR 115.7d, 115.7e: choosing new targets for "another target creature" can't take the creature the first target is
    @Test
    fun newTargetsKeepAnotherTargetDifferent() = scenario(players = 3) {
        bob.battlefield(echoMind)
        alice.battlefield(wolf, "Forest", "Forest")
        alice.hand(fangStrike)
        carol.battlefield(ogre)
        alice.casts(fangStrike, targets = listOf(wolf, ogre))
        playOut()
        val other = decision<Decision.Targets>()
        assertFalse(target(wolf) in other.options, "the Wolf isn't offered as the other target: ${other.options}")
        answer(Answer.Targets(listOf(target(ogre))))
        playOut()
        expect { carol.graveyard has ogre }
    }

    // CR 707.10c, 115.7d: a copy keeps a target that has gone and changes the other; a copy whose targets have all gone, with one other
    // creature, still gets its targets (no decision that can't be answered)
    @Test
    fun aCopyKeepsAGoneTargetAndChangesTheOther() = scenario(players = 3) {
        alice.battlefield(elf, bear, "Island", "Mountain")
        alice.hand(echoFork)
        bob.battlefield(ogre)
        bobCasts(twinDoom, elf, bear)
        val (gone, alsoGone) = target(elf) to target(bear)
        move(elf, Zone.Hand)
        move(bear, Zone.Hand)
        alice.casts(echoFork, target = twinDoom)
        playOut()
        val asked = decision<Decision.Targets>()
        assertTrue(asked.options.containsAll(listOf(gone, alsoGone, target(ogre))) && asked.min == 2, "$asked")
        answer(Answer.Targets(listOf(gone, target(ogre))))
        playOut()
        expect {
            bob.graveyard has ogre
            alice.hand has elf
            alice.hand has bear
        }
    }

    // ---- 9. "Targets only a single"

    private val lensAdept = Cards.invent("Lens Adept C05", "{1}{U}", "Creature — Human Wizard",
        "Whenever you cast an instant or sorcery spell that targets only a single creature you control, draw a card.", "1/2")
    private val twinBlessing = Cards.invent("Twin Blessing C05", "{1}{W}", "Instant",
        "Target creature gets +2/+2 until end of turn. Target creature gains lifelink until end of turn.", null)

    // CR 115.9c: a spell targeting the Bear twice targets only the Bear; "with a single target" still counts both (CR 115.9a)
    @Test
    fun aSpellTargetingOneCreatureTwiceTargetsOnlyIt() = scenario(players = 3) {
        alice.battlefield(lensAdept, bear, "Plains", "Plains")
        alice.hand(twinBlessing)
        alice.library("Island")
        bob.battlefield("Island", "Island")
        bob.hand(gustTwist)
        alice.casts(twinBlessing, targets = listOf(bear, bear))
        passPriority()
        assertTrue(Engine.options(state, bob.id).filterIsInstance<Input.Cast>().none { it.card == card(gustTwist) },
            "Twin Blessing has two targets for \"with a single target\", so Gust Twist has nothing to target")
        playOut()
        expect { alice.hand.size shouldBe 1 }
    }

    // ---- 5, 11. Hybrid and Phyrexian symbols before reductions

    private val bannerClerk = Cards.invent("Banner Clerk C05", "{1}{R}", "Creature — Human Advisor", "Sorcery spells you cast cost {1} less to cast.", "1/1")
    private val tripleBanner = Cards.invent("Triple Banner C05", "{2/W}{2/W}{2/W}", "Sorcery", "Draw a card.", null)
    private val hybridAdept = Cards.invent("Hybrid Adept C05", "{1}{U}", "Creature — Human Wizard", "Spells you cast cost {W/U} less to cast.", "1/1")
    private val skyWard = Cards.invent("Sky Ward C05", "{W}{U}", "Instant", "Draw a card.", null)

    // CR 601.2b, 601.2f, 118.7a: the {2/W} symbols are announced as {2}{2}{2} before the {1} reduction: five Mountains cast it
    @Test
    fun aGenericReductionTakesAnAnnouncedGenericHalf() = scenario {
        alice.battlefield(bannerClerk, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(tripleBanner)
        alice.library("Island")
        alice.casts(tripleBanner)
        playOut()
        expect {
            alice.graveyard has tripleBanner
            alice.hand.size shouldBe 1
        }
    }

    // CR 118.7e: the payer chooses the {U} half, so {W}{U} costs {W}: a Plains pays it
    @Test
    fun aHybridReductionsHalfIsThePayers() = scenario {
        alice.battlefield(hybridAdept, "Plains")
        alice.hand(skyWard)
        alice.library("Island")
        alice.casts(skyWard)
        playOut()
        expect { alice.hand.size shouldBe 1 }
    }

    // CR 118.7e, 601.2b: a {2/W} reduction takes 2 generic off {4}; {1}{W/B}{W/B} less {W}{B} is {1}; {W}{U} less {W/U} leaves either colour
    @Test
    fun reductionsTakeAnnouncedSymbols() {
        assertEquals(ManaCost.parse("{2}"), Costs.reduce(ManaCost.parse("{4}")!!, ManaCost.parse("{2/W}")!!))
        assertEquals(ManaCost.parse("{1}"), Costs.reduce(ManaCost.parse("{1}{W/B}{W/B}")!!, ManaCost.parse("{W}{B}")!!))
        assertEquals(ManaCost.parse("{W/U}"), Costs.reduce(ManaCost.parse("{W}{U}")!!, ManaCost.parse("{W/U}")!!))
        assertEquals(ManaCost(listOf(ManaSymbol.GenericHybrid(1, Color.White), ManaSymbol.GenericHybrid(2, Color.White), ManaSymbol.GenericHybrid(2, Color.White))),
            Costs.reduce(ManaCost.parse("{2/W}{2/W}{2/W}")!!, ManaCost.parse("{1}")!!))
        assertEquals(ManaCost.parse("{1}{G}"), Costs.reduce(ManaCost.parse("{2}{G}")!!, ManaCost.parse("{1}")!!))
    }

    // ---- 6. One alternative cost

    private val dustRaider = Cards.invent("Dust Raider C05", "{3}{R}{R}", "Creature — Human Rogue", """
        Dash {2}{R} (You may cast this spell for its dash cost. If you do, it gains haste, and it's returned from the battlefield to its owner's hand at the beginning of the next end step.)
        Plot {3}{R} (You may pay {3}{R} and exile this card from your hand. Cast it as a sorcery on a later turn without paying its mana cost. Plot only as a sorcery.)
    """, "5/4")

    // CR 118.9a, 601.2b: a plotted card is cast without paying its mana cost, which is its one alternative cost: it can't be dashed too
    @Test
    fun aPlottedCardIsntDashed() = scenario {
        players.forEach { it.library("Island", "Island", "Island") }
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(dustRaider)
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().single { it.source == card(dustRaider) })
        paySuggested()
        assertEquals(Zone.Exile, state.objOrThrow(card(dustRaider)).zone)
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        val ways = Engine.options(state, alice.id).filterIsInstance<Input.Cast>().filter { it.card == card(dustRaider) }.map { it.way }
        assertTrue(ways.isNotEmpty(), "it may be cast for free")
        assertTrue(ways.none { it.alternative != null }, "$ways")
    }

    // ---- 10. "If you do" after a draw

    private val archiveOracle = Cards.invent("Archive Oracle C05", "{2}{U}", "Creature — Human Wizard",
        "At the beginning of your upkeep, you may draw a card. If you do, each opponent loses 2 life.", "1/3")

    // CR 118.12, 121.3: Alice may choose to draw from an empty library; she did, so each opponent loses 2; she and Bob lose the game
    @Test
    fun drawingFromAnEmptyLibraryIsStillDone() = scenario(players = 3) {
        alice.battlefield(archiveOracle)
        bob.life = 2
        beginStep(TurnStep.Upkeep)
        playOut()
        expect {
            bob.life shouldBe 0
            carol.life shouldBe 18
        }
        assertTrue(state.player(alice.id).lost)
        assertTrue(state.player(bob.id).lost)
        assertFalse(state.player(carol.id).lost)
    }

    // ---- 12. Paying 0 life

    private val unlife = Cards.invent("Unlife Ward C05", "{2}{B}", "Enchantment", "You don't lose the game for having 0 or less life.", null)
    private val culling = Cards.invent("Tide of Culling C05", "{X}{B}", "Sorcery", "For each creature, its controller sacrifices it unless they pay X life.", null)

    // CR 118.3b, 119.4b: a player at −3 life can pay 0 life, so the Elf stays
    @Test
    fun zeroLifeIsPaidAtNegativeLife() = scenario {
        alice.battlefield(unlife, elf)
        alice.life = -3
        bob.hand(culling)
        bob.castsWithoutCosts(culling, x = 0)
        playOut()
        expect {
            alice.battlefield has elf
            alice.life shouldBe -3
        }
    }
}
