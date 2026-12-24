package arcanum.engine.sets.emn

import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb.bear
import arcanum.engine.sets.blb.Blb.frog
import arcanum.engine.sets.blb.Blb.giant
import arcanum.engine.sets.blb.Blb.heal
import arcanum.engine.sets.blb.Blb.mouse
import arcanum.engine.sets.blb.Blb.ogre
import arcanum.engine.sets.blb.Blb.otter
import arcanum.engine.sets.blb.Blb.pump
import arcanum.engine.sets.blb.Blb.rat
import arcanum.engine.sets.blb.Blb.shock
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ecl.paySuggested
import arcanum.engine.sets.ecl.topOfStack
import arcanum.engine.sets.fin.backFaceUp
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * EMN chunk 05 in play: double-faced creatures that transform for mana, at an end step, at an upkeep or as a third Wizard arrives. A permanent's own
 * ability transforms it only if it hasn't transformed since that ability was put on the Stack (CR 701.27g). The invented names carry the oracle
 * text of the real cards.
 */
class EmnChunk05TransformScenariosTest {
    private val conduit = Cards.inventFaces("Transform",
        face("Stormcoil Conduit", "{2}{R}", "Creature — Werewolf Horror", """
            Whenever this creature attacks, add {R} at the beginning of your next main phase this turn.
            {3}{R}{R}: Transform this creature.
        """.trimIndent(), "2/3", null, null),
        face("Voidcoil Conduit", null, "Creature — Eldrazi Werewolf",
            "Whenever this creature attacks, add {C}{C} at the beginning of your next main phase this turn.", "5/4", null, null))
    private val fragment = Cards.inventFaces("Transform",
        face("Tidewrack Fragment", "{3}", "Artifact", """
            This artifact enters tapped.
            {T}: Add one mana of any color. Each player loses 1 life.
            At the beginning of your upkeep, if each player has 10 or less life, transform this artifact.
        """.trimIndent(), null, null, null),
        face("Radiance of the Drowned Moon", null, "Creature — Eldrazi Reflection", """
            Flying, deathtouch
            Whenever this creature attacks, each opponent loses 3 life.
        """.trimIndent(), "1/4", null, null))
    private val docent = Cards.inventFaces("Transform",
        face("Docent of Carapaces", "{3}{U}{U}", "Creature — Insect Horror", """
            Flying
            Whenever you cast an instant or sorcery spell, create a 1/1 blue Human Wizard creature token. Then if you control three or more Wizards, transform this creature.
        """.trimIndent(), "5/4", null, null),
        face("Closing Iteration", null, "Creature — Eldrazi Insect", """
            Flying
            Wizards you control get +2/+1 and have flying.
            Whenever you cast an instant or sorcery spell, create a 1/1 blue Human Wizard creature token.
        """.trimIndent(), "6/5", null, null))
    private val prowler = Cards.inventFaces("Transform",
        face("Fogbrake Prowler", "{G}", "Creature — Werewolf Horror", "{4}{G}: Transform this creature.", "2/1", null, null),
        face("Sinewed Stalker", null, "Creature — Eldrazi Werewolf", "This creature can't be blocked by more than one creature.", "4/4", null, null))
    private val outrider = Cards.inventFaces("Transform",
        face("Solitary Outrider", "{1}{W}", "Creature — Human Knight", """
            First strike, lifelink
            At the beginning of the end step, if you gained 3 or more life this turn, transform this creature.
        """.trimIndent(), "1/1", null, null),
        face("Those Who Ride as One", null, "Creature — Eldrazi Horror", "First strike, trample, lifelink", "4/4", null, null))
    private val howler = Cards.inventFaces("Transform",
        face("Keening Howler", "{2}{G}", "Creature — Werewolf Horror", """
            Creatures with power less than this creature's power can't block it.
            {5}{G}: Transform this creature.
        """.trimIndent(), "3/1", null, null),
        face("Keening Chorus", null, "Creature — Eldrazi Werewolf", """
            Creatures with power less than this creature's power can't block it.
            Whenever this creature deals combat damage to a player, create a 3/2 colorless Eldrazi Horror creature token.
        """.trimIndent(), "3/5", null, null))
    private val cinderpelt = Cards.inventFaces("Transform",
        face("Cinderpelt Werewolf", "{2}{R}{R}", "Creature — Werewolf Horror", """
            When this creature enters, it deals 1 damage to each of up to two target creatures.
            {4}{R}{R}: Transform this creature.
        """.trimIndent(), "3/2", null, null),
        face("Cinderburst Dreadwolf", null, "Creature — Eldrazi Werewolf",
            "Whenever this creature attacks, it deals 2 damage to any target.", "6/4", null, null))
    private val briarclaw = Cards.inventFaces("Transform",
        face("Briarclaw Werewolf", "{2}{G}{G}", "Creature — Werewolf Horror", """
            This creature can block an additional creature each combat.
            {6}{G}: Transform this creature.
        """.trimIndent(), "2/4", null, null),
        face("Strangling Entangler", null, "Creature — Eldrazi Werewolf", """
            Vigilance
            This creature must be blocked if able.
            This creature can block an additional creature each combat.
        """.trimIndent(), "4/6", null, null))
    private val thornwolf = Cards.inventFaces("Transform",
        face("Chained Thornwolf", "{1}{G}", "Creature — Werewolf Horror", """
            Defender
            {T}: Add {G}.
            {5}{G}{G}: Transform this creature.
        """.trimIndent(), "1/2", null, null),
        face("Thornwood Abomination", null, "Creature — Eldrazi Werewolf", "{T}: Add {C}{C}.", "4/6", null, null))
    private val outcast = Cards.inventFaces("Transform",
        face("Pack-Shunned Outcast", "{4}{R}", "Creature — Werewolf Horror", """
            Trample
            {R}: This creature gets +1/-1 until end of turn.
            {5}{R}{R}: Transform this creature.
        """.trimIndent(), "4/4", null, null),
        face("Throngpack Kindred", null, "Creature — Eldrazi Werewolf", """
            Trample
            {1}: This creature gets +1/+0 until end of turn.
        """.trimIndent(), "5/7", null, null))
    private val moon = Cards.invent("Swelling Moon", "{1}{G}", "Instant",
        "Transform up to one target Werewolf you control. Creatures you control gain trample until end of turn.")
    private val onslaught = Cards.invent("Fogbrake Onslaught", "{R}", "Enchantment",
        "When this enchantment enters, if it's your main phase, there is an additional combat phase after this phase followed by an additional main phase. When you next attack this turn, untap each creature you control.")
    private val harbinger = Cards.inventFaces("Transform",
        face("Fogbrake Harbinger", "{1}{W}", "Creature — Werewolf Horror",
            "When another creature you control dies, transform this creature at the beginning of the next upkeep.", "2/2", null, null),
        face("Fogbrake Unmaker", null, "Creature — Eldrazi Werewolf", "", "4/4", null, null))
    private val resonator = Cards.invent("Fogbrake Resonator", "{2}", "Artifact", "{0}: Copy target triggered ability you control.")
    private val pendulum = Cards.inventFaces("Transform",
        face("Pendulum Howler", "{1}{G}", "Creature — Werewolf Horror", """
            Whenever this creature attacks, choose one or both —
            • You may pay {1}. When you do, transform this creature.
            • Transform this creature.
        """.trimIndent(), "2/2", null, null),
        face("Pendulum Stalker", null, "Creature — Eldrazi Werewolf", "", "4/4", null, null))
    private val turncoat = Cards.inventFaces("Transform",
        face("Turncoat Howler", "{1}{G}", "Creature — Werewolf Horror",
            "Whenever this creature attacks, transform this creature. You may pay {1}. When you do, transform this creature.", "2/2", null, null),
        face("Turncoat Stalker", null, "Creature — Eldrazi Werewolf", "", "4/4", null, null))
    private val echoes = Cards.invent("Fogbrake Echoes", "{X}{U}{U}", "Sorcery", "Create X tokens that are copies of target creature.")
    private val vigil = Cards.invent("Fogbrake Vigil", "{2}{W}", "Enchantment", "Whenever a creature you control dies, you gain life equal to its power.")
    private val purge = Cards.invent("Fogbrake Purge", "{2}{W}{W}", "Sorcery", "Destroy all creatures.")
    private val apprentice = Cards.invent("Fogbrake Apprentice", "{U}", "Creature — Human Wizard", "", "1/1")
    private val bookkeeper = Cards.invent("Fogbrake Bookkeeper", "{U}", "Creature — Human Wizard", "", "1/1")
    private val prodigy = Cards.invent("Fogbrake Prodigy", "{U}", "Creature — Human Wizard", "", "1/1")
    private val wolfkin = Cards.invent("Fogbrake Wolfkin", "{1}{G}", "Creature — Werewolf", "", "2/2")
    private val wizardToken = "Human Wizard Token"
    private val horror = "Eldrazi Horror Token"

    /** Which face of [name] is up: 0 the front, 1 the back. */
    private fun Scenario.face(name: String): Int? = state.obj(card(name))?.face

    /** Enough cards for every player to draw through several turns. */
    private fun Scenario.libraries() = state.players.forEach { player(it.id).library(*Array(6) { "Swamp" }) }

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    /** The names of the objects the open target decision offers. */
    private fun Scenario.offeredTargets(vararg among: String): Set<String> {
        val options = decision<Decision.Targets>().options
        val named = among.filter { target(it) in options }.toSet()
        assertEquals(named.size, options.size, "Other targets offered as well: $options")
        return named
    }

    /** The blocks [player] is offered: each declaration as its "blocker > attacker" pairs. */
    private fun Scenario.offeredBlocks(player: ScenarioPlayer): Set<Set<String>> =
        Engine.options(state, player.id).filterIsInstance<Input.DeclareBlockers>().map { d ->
            d.blocks.map { "${nameOf(state.objOrThrow(it.blocker))} > ${nameOf(state.objOrThrow(it.attacker))}" }.toSet()
        }.toSet()

    /** Alice attacks Bob with [attackers]; triggers resolve, and the game waits for his blockers. */
    private fun Scenario.attackBob(vararg attackers: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(*attackers, defender = "bob")
        resolveAll()
        allPass()
    }

    /** Combat damage is dealt, divided as suggested. */
    private fun Scenario.advanceToDamage() {
        allPass()
        if (pending is Decision.Divide) divideAsSuggested()
        advanceTo(TurnStep.PostcombatMain)
    }

    // ---- Mana at the next main phase

    // CR 603.7b, 505.1a: "your next main phase this turn" is one phase; the turn's third main phase adds nothing more
    @Test
    fun theConduitAddsManaInTheNextMainPhaseAlone() = scenario {
        alice.battlefield(conduit, "Mountain")
        alice.hand(onslaught)
        attackBob(conduit)
        advanceTo(TurnStep.PostcombatMain)
        resolveAll()
        expect { alice.pool.map { it.color } shouldBe listOf(Color.Red) }
        alice.casts(onslaught)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        advanceTo(TurnStep.PostcombatMain)
        assertTrue(state.stack.isEmpty())
        expect {
            alice.battlefield has onslaught
            alice.pool.size shouldBe 0
            bob.life shouldBe 18
        }
    }

    // CR 106.1b, 701.27a: the transformed Conduit adds two colorless
    @Test
    fun theVoidcoilConduitAddsTwoColorless() = scenario {
        alice.battlefield(conduit, *lands("Mountain", 5))
        alice.activates(conduit)
        resolveAll()
        attackBob(conduit)
        advanceTo(TurnStep.PostcombatMain)
        resolveAll()
        expect {
            alice.pool.map { it.color } shouldBe listOf(null, null)
            bob.life shouldBe 15
        }
    }

    // ---- The Fragment

    // CR 614.1c, 605.3b: it enters tapped; its mana ability doesn't use the Stack, and every player loses the life at once
    @Test
    fun theFragmentsManaCostsEveryPlayerALife() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 3))
        alice.hand(fragment)
        libraries()
        alice.casts(fragment)
        resolveAll()
        expect { fragment.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        expect { fragment.tapped shouldBe false }
        alice.activates(fragment, color = Color.Green)
        assertTrue(state.stack.isEmpty())
        expect {
            alice.pool.map { it.color } shouldBe listOf(Color.Green)
            alice.life shouldBe 19
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
    }

    // CR 603.4, 701.27c, 302.6: the same permanent, so the creature it became may attack at once; each opponent loses 3, attacked or not
    @Test
    fun theRadianceAttacksTheTurnItTransforms() = scenario(players = 3) {
        alice.battlefield(fragment)
        libraries()
        alice.life = 10
        bob.life = 10
        carol.life = 10
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        assertEquals(1, face(fragment))
        attackBob(fragment)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            alice.life shouldBe 10
            bob.life shouldBe 6
            carol.life shouldBe 7
        }
    }

    // ---- The Docent

    // CR 608.2c, 613.4c: the token counts, another player's Wizard doesn't; the back face helps your Wizards only
    @Test
    fun theDocentTransformsWithItsThirdWizard() = scenario(players = 3) {
        alice.battlefield(docent, apprentice, "Plains", "Plains")
        alice.hand(heal, heal)
        bob.battlefield(otter)
        carol.battlefield(prodigy)
        alice.casts(heal)
        resolveAll()
        assertEquals(0, face(docent))
        alice.casts(heal)
        resolveAll()
        assertEquals(1, face(docent))
        expect {
            apprentice.power shouldBe 3
            apprentice.toughness shouldBe 2
            apprentice hasKeyword Keyword.Flying.kind
            card(wizardToken, 0).power shouldBe 3
            card(wizardToken, 1).power shouldBe 3
            prodigy.power shouldBe 1
            prodigy lacksKeyword Keyword.Flying.kind
            docent.power shouldBe 6
        }
    }

    // CR 701.27g: two of its abilities on the Stack: the first to resolve transforms it, the second only makes a token
    @Test
    fun twoSpellsAtOnceTransformTheDocentOnce() = scenario {
        alice.battlefield(docent, apprentice, bookkeeper, "Plains", "Plains")
        alice.hand(heal, heal)
        alice.casts(heal)
        alice.casts(heal)
        resolveAll()
        assertEquals(1, face(docent))
        expect {
            alice.battlefield.names.count { it == wizardToken } shouldBe 2
            alice.life shouldBe 24
        }
    }

    // ---- The Prowler

    // CR 509.1b: one blocker at most
    @Test
    fun theStalkerIsBlockedByOneCreatureAtMost() = scenario {
        alice.battlefield(prowler, *lands("Forest", 5))
        bob.battlefield(bear, ogre)
        alice.activates(prowler)
        resolveAll()
        expect { prowler.power shouldBe 4; prowler.toughness shouldBe 4 }
        attackBob(prowler)
        assertEquals(setOf(emptySet(), setOf("$bear > $prowler"), setOf("$ogre > $prowler")), offeredBlocks(bob))
        assertFailsWith<IllegalArgumentException> { bob.blocks(bear to prowler, ogre to prowler) }
    }

    // CR 509.1b, 701.27c: transforming after blocks changes no block; it fights both as the 4/4 it is now
    @Test
    fun aProwlerBlockedByTwoStaysBlockedByBoth() = scenario {
        alice.battlefield(prowler, *lands("Forest", 5))
        bob.battlefield(bear, frog)
        attackBob(prowler)
        bob.blocks(bear to prowler, frog to prowler)
        alice.activates(prowler)
        resolveAll()
        advanceToDamage()
        expect {
            bob.graveyard has bear
            bob.graveyard has frog
            alice.battlefield has prowler
            prowler.view.obj?.damage shouldBe 3
            bob.life shouldBe 20
        }
    }

    // CR 701.27g: activated again in response, it transforms once
    @Test
    fun theProwlerActivatedTwiceTransformsOnce() = scenario {
        alice.battlefield(prowler, *lands("Forest", 10))
        alice.activates(prowler)
        alice.activates(prowler)
        resolveAll()
        assertEquals(1, face(prowler))
    }

    // ---- The Outrider

    // CR 603.2b, 603.4: every player's end step; the life gained is added up, whatever was lost meanwhile
    @Test
    fun theOutriderTransformsAtAnotherPlayersEndStep() = scenario(players = 3) {
        alice.battlefield(outrider, "Plains", "Plains", "Mountain")
        alice.hand(heal, heal, shock)
        libraries()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.passes()
        carol.passes()
        alice.casts(heal)
        alice.casts(heal)
        alice.casts(shock, target = "alice")
        resolveAll()
        assertEquals(0, face(outrider))
        advanceTo(TurnStep.End, turn = 2)
        resolveAll()
        assertEquals(1, face(outrider))
        expect { alice.life shouldBe 22 }
    }

    // CR 603.4: without 3 life gained as the end step begins nothing triggers, and life gained during that step is too late
    @Test
    fun lifeGainedDuringTheEndStepIsTooLate() = scenario(players = 3) {
        alice.battlefield(outrider, "Plains", "Plains", "Plains")
        alice.hand(heal, heal, heal)
        libraries()
        alice.casts(heal)
        resolveAll()
        advanceTo(TurnStep.End)
        assertTrue(state.stack.isEmpty())
        alice.casts(heal)
        alice.casts(heal)
        resolveAll()
        advanceTo(TurnStep.End, turn = 2)
        assertTrue(state.stack.isEmpty())
        assertEquals(0, face(outrider))
        expect { alice.life shouldBe 26 }
    }

    // ---- The Howler

    // CR 509.1b
    @Test
    fun weakerCreaturesCantBlockTheHowler() = scenario {
        alice.battlefield(howler)
        bob.battlefield(bear, ogre, giant)
        attackBob(howler)
        assertEquals(setOf(emptySet(), setOf("$ogre > $howler"), setOf("$giant > $howler")), offeredBlocks(bob))
        assertFailsWith<IllegalArgumentException> { bob.blocks(bear to howler, ogre to howler) }
        bob.blocks(ogre to howler, giant to howler)
    }

    // CR 509.1b, 613.4c: its power as blockers are declared
    @Test
    fun aPumpedHowlerIsHarderToBlock() = scenario {
        alice.battlefield(howler, "Forest")
        alice.hand(pump)
        bob.battlefield(ogre, giant)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(howler, defender = "bob")
        alice.casts(pump, target = howler)
        resolveAll()
        allPass()
        assertEquals(setOf(emptySet(), setOf("$giant > $howler")), offeredBlocks(bob))
    }

    // CR 510.2, 701.27c: transformed after no blocks, it deals its damage as the Chorus and makes the token
    @Test
    fun theHowlerTransformedInCombatMakesAHorror() = scenario(players = 3) {
        alice.battlefield(howler, *lands("Forest", 6))
        bob.battlefield(giant)
        attackBob(howler)
        bob.blocks()
        alice.activates(howler)
        resolveAll()
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 17
            alice.battlefield has horror
            horror.power shouldBe 3
            horror.toughness shouldBe 2
            horror.colors shouldBe emptyList()
        }
    }

    // ---- The Cinderpelt

    // CR 115.1d, 608.2b: two creatures of any players; with one gone in response, the other still takes its damage
    @Test
    fun theCinderpeltHurtsTheTargetThatIsLeft() = scenario(players = 3) {
        alice.battlefield(*lands("Mountain", 5))
        alice.hand(cinderpelt, shock)
        bob.battlefield(mouse)
        carol.battlefield(rat)
        alice.casts(cinderpelt)
        resolveAll()
        assertEquals(setOf(cinderpelt, mouse, rat), offeredTargets(cinderpelt, mouse, rat))
        assertEquals(0, decision<Decision.Targets>().min)
        targets(mouse, rat)
        alice.casts(shock, target = mouse)
        resolveAll()
        expect {
            bob.graveyard has mouse
            carol.graveyard has rat
            alice.battlefield has cinderpelt
        }
    }

    // CR 601.2c: no target at all
    @Test
    fun theCinderpeltMayHurtNothing() = scenario {
        alice.battlefield(*lands("Mountain", 4))
        alice.hand(cinderpelt)
        bob.battlefield(mouse)
        alice.casts(cinderpelt)
        resolveAll()
        targets()
        resolveAll()
        expect {
            bob.battlefield has mouse
            alice.battlefield has cinderpelt
        }
    }

    // CR 115.4: any target, another player than the one it attacks too
    @Test
    fun theDreadwolfBurnsAnyTargetAsItAttacks() = scenario(players = 3) {
        alice.battlefield(cinderpelt, *lands("Mountain", 6))
        alice.activates(cinderpelt)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cinderpelt, defender = "bob")
        targets("carol")
        resolveAll()
        advanceTo(TurnStep.PostcombatMain)
        expect {
            carol.life shouldBe 18
            bob.life shouldBe 14
        }
    }

    // ---- The Briarclaw

    // CR 509.1a: two attackers at most
    @Test
    fun theBriarclawBlocksTwo() = scenario {
        alice.battlefield(bear, ogre, otter)
        bob.battlefield(briarclaw)
        attackBob(bear, ogre, otter)
        assertFailsWith<IllegalArgumentException> { bob.blocks(briarclaw to bear, briarclaw to ogre, briarclaw to otter) }
        bob.blocks(briarclaw to bear, briarclaw to ogre)
        advanceToDamage()
        expect { bob.life shouldBe 19 }
    }

    // CR 509.1c, 702.20b: a creature that can block it must, not the other attacker; attacking didn't tap it
    @Test
    fun theEntanglerDemandsABlock() = scenario {
        alice.battlefield(briarclaw, otter)
        backFaceUp(briarclaw)
        bob.battlefield(giant)
        attackBob(briarclaw, otter)
        expect { briarclaw.tapped shouldBe false }
        assertEquals(setOf(setOf("$giant > $briarclaw")), offeredBlocks(bob))
        bob.blocks(giant to briarclaw)
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 19 }
    }

    // CR 509.1a: the back face blocks two as well
    @Test
    fun theEntanglerBlocksTwo() = scenario {
        alice.battlefield(bear, otter)
        bob.battlefield(briarclaw)
        backFaceUp(briarclaw)
        attackBob(bear, otter)
        bob.blocks(briarclaw to bear, briarclaw to otter)
        advanceToDamage()
        expect {
            bob.life shouldBe 20
            alice.graveyard has bear
            alice.graveyard has otter
        }
    }

    // ---- The Thornwolf

    // CR 702.3b
    @Test
    fun theChainedThornwolfCantAttack() = scenario {
        alice.battlefield(thornwolf, bear)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks(thornwolf, defender = "bob") }
    }

    // CR 702.3b, 701.27c: defender goes with the front face; not a new object, it can attack at once
    @Test
    fun theThornwolfAttacksOnceItIsTransformed() = scenario {
        alice.battlefield(thornwolf, *lands("Forest", 7))
        alice.activates(thornwolf, ability = 1, paying = lands("Forest", 7).toList())
        resolveAll()
        attackBob(thornwolf)
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 16 }
    }

    // CR 605.1a, 701.27c: tapped for mana to pay for its own ability, it transforms and stays tapped; untapped, it makes two colorless
    @Test
    fun theThornwolfPaysForItsOwnTransformation() = scenario {
        alice.battlefield(thornwolf, *lands("Forest", 6))
        libraries()
        alice.activates(thornwolf, ability = 1)
        resolveAll()
        assertEquals(1, face(thornwolf))
        expect { thornwolf.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        alice.activates(thornwolf)
        assertTrue(state.stack.isEmpty())
        expect { alice.pool.map { it.color } shouldBe listOf(null, null) }
    }

    // ---- The Outcast

    // CR 701.27c, 611.2a, 514.2: what changed its power and toughness this turn goes on applying to the other face, and ends with the turn
    @Test
    fun theOutcastKeepsItsPumpsAsItTransforms() = scenario {
        alice.battlefield(outcast, *lands("Mountain", 10))
        libraries()
        alice.activates(outcast)
        alice.activates(outcast)
        resolveAll()
        expect { outcast.power shouldBe 6; outcast.toughness shouldBe 2 }
        alice.activates(outcast, ability = 1)
        resolveAll()
        expect { outcast.power shouldBe 7; outcast.toughness shouldBe 5 }
        alice.activates(outcast)
        resolveAll()
        expect { outcast.power shouldBe 8; outcast.toughness shouldBe 5 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { outcast.power shouldBe 5; outcast.toughness shouldBe 7 }
    }

    // CR 704.5f
    @Test
    fun theOutcastCanBurnItselfOut() = scenario {
        alice.battlefield(outcast, *lands("Mountain", 4))
        repeat(4) { alice.activates(outcast) }
        resolveAll()
        expect { alice.graveyard has outcast }
    }

    // ---- The Moon

    // CR 115.1d, 611.2c: a Werewolf you control, either face up; your creatures gain trample, nobody else's
    @Test
    fun theMoonTransformsAWerewolfYouControl() = scenario(players = 3) {
        alice.battlefield(prowler, wolfkin, bear, "Forest", "Forest")
        bob.battlefield(howler, ogre)
        alice.hand(moon)
        alice.casts(moon)
        assertEquals(setOf(prowler, wolfkin), offeredTargets(prowler, wolfkin, bear, howler, ogre))
        targets(prowler)
        paySuggested()
        resolveAll()
        assertEquals(1, face(prowler))
        expect {
            prowler hasKeyword Keyword.Trample.kind
            bear hasKeyword Keyword.Trample.kind
            ogre lacksKeyword Keyword.Trample.kind
        }
    }

    // CR 701.27d, 608.2c: a one-faced Werewolf doesn't transform; the rest of the spell still happens
    @Test
    fun aOneFacedWerewolfOnlyGainsTrample() = scenario {
        alice.battlefield(wolfkin, "Forest", "Forest")
        alice.hand(moon)
        alice.casts(moon, target = wolfkin)
        resolveAll()
        assertEquals(0, face(wolfkin))
        expect { wolfkin.power shouldBe 2; wolfkin hasKeyword Keyword.Trample.kind }
    }

    // CR 601.2c: without a target the creatures gain trample
    @Test
    fun theMoonNeedsNoTarget() = scenario {
        alice.battlefield(prowler, bear, "Forest", "Forest")
        alice.hand(moon)
        alice.casts(moon)
        targets()
        paySuggested()
        resolveAll()
        assertEquals(0, face(prowler))
        expect { bear hasKeyword Keyword.Trample.kind }
    }

    // CR 608.2b: its only target gone, the spell doesn't resolve and nothing gains trample
    @Test
    fun theMoonFailsWithItsTarget() = scenario {
        alice.battlefield(prowler, bear, "Forest", "Forest")
        alice.hand(moon)
        bob.battlefield("Mountain")
        bob.hand(shock)
        alice.casts(moon, target = prowler)
        alice.passes()
        bob.casts(shock, target = prowler)
        resolveAll()
        expect {
            alice.graveyard has prowler
            bear lacksKeyword Keyword.Trample.kind
        }
    }

    // CR 701.27g: only a permanent's own ability is held to one transformation: two Moons turn it over twice
    @Test
    fun twoMoonsTurnTheProwlerOverTwice() = scenario {
        alice.battlefield(prowler, *lands("Forest", 4))
        alice.hand(moon, moon)
        alice.casts(moon, target = prowler)
        alice.casts(moon, target = prowler)
        resolve()
        assertEquals(1, face(prowler))
        resolve()
        assertEquals(0, face(prowler))
    }

    /** Alice attacks Bob with [name]; its ability (both its modes) and what that makes trigger resolve, what she may pay paid. */
    private fun Scenario.attackPaying(name: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(name, defender = "bob")
        var guard = 20
        while (guard-- > 0) {
            when (val d = pending) {
                is Decision.Modes -> answer(Answer.Modes(listOf(0, 1)))
                is Decision.May -> answer(Answer.YesNo(true))
                is Decision.ManaPayment -> answer(Answer.ManaPayment(d.suggestion))
                null -> if (state.stack.isEmpty()) return else allPass()
                else -> return
            }
        }
    }

    // CR 701.27g, 603.12: "when you do" counts from when it was created, as the payment was made: the second mode transformed the Howler after that, so
    // the reflexive ability doesn't turn it back
    @Test
    fun aReflexiveAbilityOlderThanTheTransformationDoesNothing() = scenario {
        alice.battlefield(pendulum, "Forest")
        attackPaying(pendulum)
        assertEquals(1, face(pendulum))
        expect { "Forest".tapped shouldBe true }
    }

    // CR 701.27g, 603.12: created after the Howler transformed, it turns it back
    @Test
    fun aReflexiveAbilityYoungerThanTheTransformationTurnsItBack() = scenario {
        alice.battlefield(turncoat, "Forest")
        attackPaying(turncoat)
        assertEquals(0, face(turncoat))
        expect { "Forest".tapped shouldBe true }
    }

    // CR 701.27g, 707.10: a copy of a delayed triggered ability is created as it is copied: the Harbinger hasn't transformed since, so the copy turns it
    // back; the ability it copies is older than the Moon's transformation and does nothing
    @Test
    fun aCopiedDelayedAbilityCountsFromTheCopying() = scenario {
        alice.battlefield(harbinger, bear, resonator, "Mountain", "Forest", "Forest")
        alice.hand(shock, moon)
        libraries()
        alice.casts(shock, target = bear)
        resolveAll()
        alice.casts(moon, target = harbinger)
        resolveAll()
        assertEquals(1, face(harbinger))
        advanceTo(TurnStep.Upkeep, turn = 2)
        bob.passes()
        alice.activates(resonator)
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(topOfStack())))
        paySuggested()
        assertEquals(2, state.stack.size)
        resolveAll()
        assertEquals(0, face(harbinger))
    }

    // CR 603.3b: when each of two tokens transformed is nothing an ability about them reads once they died together: the order of their
    // triggers isn't asked. (Their back face has no abilities: a printed ability carries its token's own timestamp, which still tells two apart.)
    @Test
    fun whenATokenTransformedDoesntTellItApartOnceItDied() = scenario {
        alice.battlefield(vigil, *lands("Forest", 4))
        alice.hand(echoes, moon, moon, purge)
        bob.battlefield(harbinger)
        alice.castsWithoutCosts(echoes, target = harbinger, x = 2)
        resolve()
        val tokens = state.battlefield.filter { state.objOrThrow(it).token }
        assertEquals(2, tokens.size)
        tokens.forEach { token ->
            alice.casts(moon)
            answer(Answer.Targets(listOf(TargetRef.Object(token))))
            paySuggested()
            resolveAll()
            assertEquals(1, state.objOrThrow(token).face)
        }
        alice.castsWithoutCosts(purge)
        resolve()
        assertNull(pending)
        assertEquals(2, state.stack.size)
        resolveStack()
        expect { alice.life shouldBe 28 }
    }

    // CR 701.27g: transformed by a spell since its ability was activated, the ability doesn't turn it back
    @Test
    fun theProwlersAbilityDoesNothingAfterAMoon() = scenario {
        alice.battlefield(prowler, *lands("Forest", 7))
        alice.hand(moon)
        alice.activates(prowler)
        alice.casts(moon, target = prowler)
        resolveAll()
        assertEquals(1, face(prowler))
    }
}
