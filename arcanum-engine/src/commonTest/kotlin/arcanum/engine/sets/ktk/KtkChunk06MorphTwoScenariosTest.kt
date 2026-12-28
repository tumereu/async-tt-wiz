package arcanum.engine.sets.ktk

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.sets.tdm.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** KTK chunk 06: creatures with morph for mana (CR 702.37) turned face up in and out of combat, and what triggers then (CR 708.8). */
class KtkChunk06MorphTwoScenariosTest {
    private val reminder = "(You may cast this card face down as a 2/2 creature for {3}. Turn it face up any time for its morph cost.)"
    private val kinslayer = Cards.invent("Fenrider Kinslayer", "{3}{B}{B}", "Creature — Orc Warrior", "Morph {4}{B} $reminder", "5/3")
    private val adept = Cards.invent("Pearlhand Adept", "{1}{W}", "Creature — Human Monk", """
        Morph {3}{W}{W} $reminder
        When this creature is turned face up, creatures you control get +2/+2 until end of turn.
    """.trimIndent(), "2/2")
    private val weaver = Cards.invent("Cloudveil Weaver", "{3}{U}", "Creature — Djinn Wizard", """
        Flying
        Morph {2}{U} $reminder
        When this creature is turned face up, target creature you control gains hexproof until end of turn.
    """.trimIndent(), "3/1")
    private val flock = Cards.invent("Cloister Flock", "{2}{U}", "Creature — Bird", """
        Defender, flying
        Morph {U} $reminder
    """.trimIndent(), "0/5")
    private val pathMystic = Cards.invent("Mystic of the Veiled Path", "{4}{U}", "Creature — Human Monk", """
        This creature can't be blocked.
        Morph {2}{U} $reminder
    """.trimIndent(), "3/2")
    private val walker = Cards.invent("Barkstride Walker", "{3}{G}{G}", "Creature — Elemental", """
        Morph {4}{G} $reminder
        Whenever this creature or another creature you control is turned face up, untap that creature.
    """.trimIndent(), "5/5")
    private val rabble = Cards.invent("Saddleback Rabble", "{3}{R}{W}{B}", "Creature — Goblin Warrior", """
        When this creature enters or is turned face up, create three 1/1 red Goblin creature tokens.
        Morph {2}{R}{W}{B} $reminder
    """.trimIndent(), "2/2")
    private val manaMystic = Cards.invent("Thornclaw Mystic", "{1}{G}", "Creature — Human Shaman", """
        {T}: Add {G}, {U}, or {R}.
        Morph {2} $reminder
        When this creature is turned face up, add {G}{U}{R}.
    """.trimIndent(), "2/1")
    private val harrier = Cards.invent("Keen-Eyed Harrier", "{4}{W}", "Creature — Bird Warrior", """
        Flying
        Morph {3}{W} $reminder
    """.trimIndent(), "1/5")
    private val archer = Cards.invent("Marshscale Archer", "{4}{G}", "Creature — Snake Archer", """
        Reach (This creature can block creatures with flying.)
        Morph {4}{G} $reminder
    """.trimIndent(), "2/5")
    private val mauler = Cards.invent("Marshland Mauler", "{4}{G}{U}", "Creature — Beast", """
        Trample, hexproof
        Morph {3}{G}{U} $reminder
    """.trimIndent(), "6/6")
    private val mongrel = Cards.invent("Necromancer's Mongrel", "{3}{B}", "Creature — Zombie Ape", """
        Lifelink (Damage dealt by this creature also causes you to gain that much life.)
        Morph {1}{B} $reminder
    """.trimIndent(), "1/4")
    private val rider = Cards.invent("Frosthorn Rider", "{3}{G}{U}{R}", "Creature — Human Warrior", """
        Trample
        Morph {2}{G}{U}{R} $reminder
    """.trimIndent(), "5/5")
    private val gales = Cards.invent("Hundredfold Gales", "{4}{U}{U}", "Creature — Elemental", """
        Flying
        Morph {5}{U}{U} $reminder
        When this creature is turned face up, return all other tapped creatures to their owners' hands.
    """.trimIndent(), "5/6")
    private val behemoth = Cards.invent("Bulwark Behemoth", "{5}{W}", "Creature — Beast", "Morph {4}{W} $reminder", "3/6")
    private val watcher = Cards.invent("Watcher of Forgotten Ages", "{6}", "Artifact Creature — Golem", "Morph {5} $reminder", "4/4")
    private val loxodon = Cards.invent("Bristlecoat Loxodon", "{5}{G}{G}", "Creature — Elephant Warrior", "Morph {5}{G} $reminder", "6/7")

    private fun turnUps(s: Scenario, name: String, player: ScenarioPlayer): List<Input.Activate> =
        Engine.options(s.state, player.id).filterIsInstance<Input.Activate>().filter { it.source == s.card(name) }

    /** [player] turns [name] face up for its morph cost (CR 702.37e, 116.2b). */
    private fun Scenario.turnUp(name: String, player: ScenarioPlayer = alice) {
        perform(turnUps(this, name, player).single())
        while (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
    }

    private fun Scenario.faceDown(name: String): Boolean = state.objOrThrow(card(name)).faceDown
    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.goblins(): Int = tokens("Goblin Token").size

    /** Alice attacks Bob with [attackers]; she has priority in the declare attackers step. */
    private fun Scenario.attackBob(vararg attackers: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(*attackers, defender = "bob")
    }

    // CR 702.37c, e, 708.2a: for {3} a nameless colorless 2/2 creature and nothing else; its morph cost, all the mana left, turns it face up
    // without the Stack, with its own characteristics again
    @Test
    fun castFaceDownAndTurnedUpForItsMorphCost() {
        class Plan(val name: String, val land: String, val morph: Int, val power: Int, val toughness: Int, val colors: List<Color>,
                   val types: List<CardType> = listOf(CardType.Creature))
        for (plan in listOf(
            Plan(kinslayer, "Swamp", 5, 5, 3, listOf(Color.Black)),
            Plan(behemoth, "Plains", 5, 3, 6, listOf(Color.White)),
            Plan(watcher, "Island", 5, 4, 4, emptyList(), listOf(CardType.Artifact, CardType.Creature)),
            Plan(loxodon, "Forest", 6, 6, 7, listOf(Color.Green)),
        )) scenario {
            alice.battlefield(*lands(plan.land, 3 + plan.morph))
            alice.hand(plan.name)
            alice.casts(plan.name, way = alternativeOf(plan.name, Keyword.Morph))
            resolveAll()
            assertTrue(faceDown(plan.name))
            expect {
                plan.name.power shouldBe 2
                plan.name.toughness shouldBe 2
                plan.name.colors shouldBe emptyList()
                plan.name.types shouldBe listOf(CardType.Creature)
                plan.name.subtypes shouldBe emptyList()
            }
            turnUp(plan.name)
            assertFalse(faceDown(plan.name))
            assertTrue(state.stack.isEmpty())
            assertEquals(3 + plan.morph, state.battlefield.count { state.objOrThrow(it).tapped })
            expect {
                plan.name.power shouldBe plan.power
                plan.name.toughness shouldBe plan.toughness
                plan.name.colors shouldBe plan.colors
                plan.name.types shouldBe plan.types
            }
        }
    }

    // CR 611.2c, 514.2: its controller's creatures as the ability resolves, itself too, until end of turn; a later creature isn't pumped
    @Test
    fun adeptPumpsTheCreaturesThereAsItResolves() = scenario {
        alice.battlefield(*lands("Plains", 5))
        alice.battlefield("Forest", Plain.bear)
        alice.battlefield(adept, faceDown = true)
        alice.hand(Plain.elf)
        bob.battlefield(Plain.ogre)
        turnUp(adept)
        expect { adept.power shouldBe 2 }
        resolveAll()
        alice.casts(Plain.elf)
        resolveAll()
        expect {
            adept.power shouldBe 4
            adept.toughness shouldBe 4
            Plain.bear.power shouldBe 4
            Plain.elf.power shouldBe 1
            Plain.ogre.power shouldBe 3
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            adept.power shouldBe 2
            Plain.bear.power shouldBe 2
        }
    }

    // CR 702.11b, 608.2b: hexproof given in response makes an opponent's spell's only target illegal, so it doesn't resolve
    @Test
    fun weaverSavesACreatureInResponse() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 3))
        alice.battlefield(Plain.bear)
        alice.battlefield(weaver, faceDown = true)
        carol.battlefield("Swamp", Plain.ogre)
        carol.hand(Plain.doom)
        while (state.priority.holder != carol.id) passPriority()
        carol.casts(Plain.doom, target = Plain.bear)
        while (state.priority.holder != alice.id) passPriority()
        turnUp(weaver)
        assertEquals(setOf(target(Plain.bear), target(weaver)), decision<Decision.Targets>().options.toSet())
        playOut(Plain.bear)
        expect {
            alice.battlefield has Plain.bear
            carol.graveyard has Plain.doom
            Plain.bear hasKeyword Keyword.Hexproof.kind
            weaver lacksKeyword Keyword.Hexproof.kind
            weaver hasKeyword Keyword.Flying.kind
        }
    }

    // CR 708.2a, 702.3b: face down it has no defender, so it can attack; turned up it goes on attacking (CR 508.1c is checked only as attackers
    // are declared) and flies
    @Test
    fun flockAttacksFaceDownAndGoesOnFaceUp() = scenario {
        alice.battlefield("Island", Plain.ogre)
        alice.battlefield(flock, faceDown = true)
        bob.battlefield(Plain.bear)
        attackBob(flock, Plain.ogre)
        turnUp(flock)
        expect { flock hasKeyword Keyword.Defender.kind }
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(Plain.bear to flock) }
        bob.blocks(Plain.bear to Plain.ogre)
        assertTrue(card(flock) in state.combat!!.attackers.map { it.id })
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 20 }
    }

    // CR 702.3b
    @Test
    fun flockCantAttackFaceUp() = scenario {
        alice.battlefield(flock, Plain.ogre)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks(flock) }
    }

    // CR 509.1b, 509.1h: turned up before blocks it can't be blocked; turned up after it was blocked it stays blocked
    @Test
    fun pathMysticTurnedUpBeforeOrAfterBlocks() {
        for (before in listOf(true, false)) scenario {
            alice.battlefield(*lands("Island", 3))
            alice.battlefield(Plain.elf)
            alice.battlefield(pathMystic, faceDown = true)
            bob.battlefield(Plain.turtle)
            attackBob(pathMystic, Plain.elf)
            if (before) turnUp(pathMystic)
            advanceTo(TurnStep.DeclareBlockers)
            if (before) {
                assertFailsWith<IllegalArgumentException> { bob.blocks(Plain.turtle to pathMystic) }
                bob.blocks(Plain.turtle to Plain.elf)
            } else {
                bob.blocks(Plain.turtle to pathMystic)
                turnUp(pathMystic)
            }
            advanceTo(TurnStep.EndOfCombat)
            // the Mystic's 3, or only the unblocked Elf's 1
            expect { bob.life shouldBe if (before) 17 else 19 }
        }
    }

    // CR 603.2, 608.2c: it untaps itself, then another creature its controller turns up, never another player's
    @Test
    fun walkerUntapsWhatItsControllerTurnsUp() = scenario(players = 3) {
        alice.battlefield(*lands("Forest", 5))
        alice.battlefield(*lands("Swamp", 5))
        alice.battlefield(walker, kinslayer, faceDown = true)
        carol.battlefield(*lands("Plains", 5))
        carol.battlefield(behemoth, tapped = true, faceDown = true)
        attackBob(walker, kinslayer)
        turnUp(walker)
        resolveAll()
        expect {
            walker.tapped shouldBe false
            kinslayer.tapped shouldBe true
        }
        turnUp(kinslayer)
        resolveAll()
        expect { kinslayer.tapped shouldBe false }
        while (state.priority.holder != carol.id) passPriority()
        turnUp(behemoth, carol)
        assertTrue(state.stack.isEmpty())
        expect { behemoth.tapped shouldBe true }
        // CR 506.4b: untapped attackers go on attacking
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 10 }
    }

    // CR 708.3, 708.8, 603.6a: entering face down triggers nothing, turning up isn't entering but its own event; face up it triggers as it enters
    @Test
    fun rabbleBringsGoblinsEnteringOrTurnedUp() {
        scenario {
            alice.battlefield(*lands("Mountain", 3))
            alice.battlefield("Mountain", "Mountain", "Mountain", "Plains", "Swamp")
            alice.hand(rabble)
            alice.casts(rabble, way = alternativeOf(rabble, Keyword.Morph), paying = lands("Mountain", 3).toList())
            resolveAll()
            assertEquals(0, goblins())
            turnUp(rabble)
            resolveAll()
            assertEquals(3, goblins())
        }
        scenario {
            alice.battlefield(*lands("Mountain", 4))
            alice.battlefield("Plains", "Swamp")
            alice.hand(rabble)
            alice.casts(rabble)
            resolveAll()
            assertEquals(3, goblins())
        }
    }

    // CR 605.1b, 605.5a: turning face up isn't adding mana, so the ability isn't a mana ability: it uses the Stack, then adds one mana of each color
    @Test
    fun manaMysticsTriggerUsesTheStack() = scenario {
        alice.battlefield(*lands("Swamp", 2))
        alice.battlefield(manaMystic, faceDown = true)
        // CR 708.2a: face down it has no mana ability; turning it up is all there is
        assertEquals(1, turnUps(this, manaMystic, alice).size)
        turnUp(manaMystic)
        assertEquals(1, state.stack.size)
        assertEquals(emptyList(), alice.pool)
        resolveAll()
        assertEquals(setOf<Color?>(Color.Green, Color.Blue, Color.Red), alice.pool.map { it.color }.toSet())
        assertEquals(3, alice.pool.size)
    }

    // CR 106.1, 605.3b: green, blue or red, whichever the spell needs
    @Test
    fun manaMysticPaysForEachOfItsColors() {
        for ((spell, target) in listOf(Plain.elf to null, Plain.study to null, Plain.shock to "bob")) scenario {
            alice.battlefield(manaMystic)
            alice.hand(spell)
            alice.library("Swamp")
            alice.casts(spell, target = target)
            expect { manaMystic.tapped shouldBe true }
            resolveAll()
            expect { alice.hand lacks spell }
        }
    }

    // CR 509.1b, 702.9b: turned up before blocks, only a creature with flying or reach can block it
    @Test
    fun harrierTakesOffBeforeBlocks() = scenario {
        alice.battlefield(*lands("Plains", 4))
        alice.battlefield(harrier, faceDown = true)
        bob.battlefield(Plain.bear, Plain.flyer)
        attackBob(harrier)
        turnUp(harrier)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(Plain.bear to harrier) }
        bob.blocks(Plain.flyer to harrier)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.battlefield has harrier
            bob.life shouldBe 20
        }
    }

    // CR 708.2a, 702.17b: face down it has no reach; turned up as the attack is declared it blocks a creature with flying
    @Test
    fun archerBlocksAFlyerOnlyFaceUp() {
        for (up in listOf(true, false)) scenario {
            alice.battlefield(*lands("Forest", 5))
            alice.battlefield(archer, faceDown = true)
            bob.battlefield(Plain.dragon, Plain.ogre)
            turn(number = 2, active = bob)
            advanceTo(TurnStep.DeclareAttackers)
            bob.attacks(Plain.dragon, Plain.ogre)
            while (state.priority.holder != alice.id) passPriority()
            if (up) turnUp(archer)
            advanceTo(TurnStep.DeclareBlockers)
            if (up) alice.blocks(archer to Plain.dragon)
            else assertFailsWith<IllegalArgumentException> { alice.blocks(archer to Plain.dragon) }
            advanceTo(TurnStep.EndOfCombat)
            expect {
                alice.battlefield has archer
                alice.life shouldBe if (up) 17 else 13
            }
        }
    }

    // CR 702.11b, 608.2b: turned up in response, its hexproof makes the spell aimed at the face-down creature do nothing
    @Test
    fun maulerTurnedUpInResponse() = scenario {
        alice.battlefield(*lands("Forest", 4))
        alice.battlefield("Island")
        alice.battlefield(mauler, faceDown = true)
        bob.battlefield("Swamp")
        bob.hand(Plain.doom)
        alice.passes()
        bob.casts(Plain.doom, target = mauler)
        bob.passes()
        turnUp(mauler)
        resolveAll()
        expect {
            alice.battlefield has mauler
            bob.graveyard has Plain.doom
        }
    }

    // CR 702.19b, 510.1c: turned up after blocks, what isn't lethal to the blocker may be assigned to the player
    @Test
    fun tramplersTurnedUpAfterBlocks() {
        for ((trampler, through) in listOf(mauler to 2, rider to 1)) scenario {
            alice.battlefield(*lands("Mountain", 3))
            alice.battlefield("Forest", "Island")
            alice.battlefield(trampler, faceDown = true)
            bob.battlefield(Plain.turtle)
            attackBob(trampler)
            advanceTo(TurnStep.DeclareBlockers)
            bob.blocks(Plain.turtle to trampler)
            turnUp(trampler)
            while (pending == null) passPriority()
            assertEquals(4 + through, decision<Decision.Divide>().amount)
            answer(Answer.Division(listOf(Share(target(Plain.turtle), 4), Share(TargetRef.Player(bob.id), through))))
            expect {
                bob.graveyard has Plain.turtle
                bob.life shouldBe 20 - through
            }
        }
    }

    // CR 702.15b, 708.2a: its damage gains life only once it is face up
    @Test
    fun mongrelsLifelinkOnlyFaceUp() {
        for (up in listOf(true, false)) scenario {
            alice.battlefield(*lands("Swamp", 2))
            alice.battlefield(mongrel, faceDown = true)
            attackBob(mongrel)
            if (up) turnUp(mongrel)
            advanceTo(TurnStep.EndOfCombat)
            expect {
                bob.life shouldBe if (up) 19 else 18
                alice.life shouldBe if (up) 21 else 20
            }
        }
    }

    // CR 400.3, 108.3: every player's tapped creatures, a stolen one to its owner; untapped creatures, tapped noncreatures and itself stay
    @Test
    fun galesReturnTheOtherTappedCreatures() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 7))
        alice.battlefield(gales, faceDown = true)
        alice.battlefield(Plain.bear, tapped = true)
        bob.battlefield(Plain.ogre, Plain.idol, tapped = true)
        bob.battlefield(Plain.giant)
        carol.battlefield(Plain.turtle, tapped = true)
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(Plain.ogre))
        attackBob(gales)
        turnUp(gales)
        resolveAll()
        expect {
            alice.hand has Plain.bear
            bob.hand has Plain.ogre
            carol.hand has Plain.turtle
            carol.hand lacks Plain.ogre
            bob.battlefield has Plain.giant
            bob.battlefield has Plain.idol
            alice.battlefield has gales
            gales.tapped shouldBe true
        }
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 15 }
    }
}
