package arcanum.engine.sets.aer

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * AER chunk 09 in play: the invented names carry the oracle text of Spire of Industry, Night Market Guard, Audacious Infiltrator, Outland Boar,
 * Hinterland Drake, Cogwork Assembler, Filigree Crawler, Servo Schematic, Sram's Expertise, Embraal Gear-Smasher, Hungry Flames, Implement of
 * Combustion, Daring Demolition, Destructive Tampering and Release the Gremlins. The chunk's other cards (Cruel Finality, Lifecrafter's Bestiary,
 * Tezzeret's Betrayal) play as wordings other sets already play and are parser tests only.
 */
class AerChunk09CombatTokensDamageDestroyScenariosTest {
    private val pinnacle = Cards.invent("Pinnacle of Invention", null, "Land", """
        {T}: Add {C}.
        {T}, Pay 1 life: Add one mana of any color. Activate only if you control an artifact.
    """)
    private val watchbot = Cards.invent("Bazaar Watchbot", "{3}", "Artifact Creature — Construct",
        "This creature can block an additional creature each combat.", "3/1")
    private val vaultcreeper = Cards.invent("Brazen Vaultcreeper", "{1}{W}", "Creature — Dwarf Rogue",
        "This creature can't be blocked by artifact creatures.", "3/1")
    private val tusker = Cards.invent("Backcountry Tusker", "{2}{R}{G}", "Creature — Boar",
        "This creature can't be blocked by creatures with power 2 or less.", "4/4")
    private val drake = Cards.invent("Marshwind Drake", "{2}{U}", "Creature — Drake", """
        Flying
        This creature can't block artifact creatures.
    """, "2/3")
    private val duplicator = Cards.invent("Gearframe Duplicator", "{3}", "Artifact Creature — Assembly-Worker",
        "{7}: Create a token that's a copy of target artifact. That token gains haste. Exile it at the beginning of the next end step.", "2/3")
    private val scuttler = Cards.invent("Wirework Scuttler", "{4}", "Artifact Creature — Insect",
        "When this creature dies, create a 1/1 colorless Thopter artifact creature token with flying.", "2/2")
    private val blueprint = Cards.invent("Helperbot Blueprint", "{2}", "Artifact",
        "When this artifact enters or is put into a graveyard from the battlefield, create a 1/1 colorless Servo artifact creature token.")
    private val borin = Cards.invent("Captain Borin's Expertise", "{2}{W}{W}", "Sorcery", """
        Create three 1/1 colorless Servo artifact creature tokens.
        You may cast a spell with mana value 3 or less from your hand without paying its mana cost.
    """)
    private val gearbreaker = Cards.invent("Slagside Gearbreaker", "{2}{R}", "Creature — Human Warrior",
        "{T}, Sacrifice an artifact: This creature deals 2 damage to each opponent.", "2/3")
    private val cinders = Cards.invent("Ravenous Cinders", "{2}{R}", "Instant",
        "Ravenous Cinders deals 3 damage to target creature and 2 damage to target player or planeswalker.")
    private val contraption = Cards.invent("Contraption of Cinders", "{1}", "Artifact", """
        {R}, Sacrifice this artifact: It deals 1 damage to target player or planeswalker.
        When this artifact is put into a graveyard from the battlefield, draw a card.
    """)
    private val teardown = Cards.invent("Bold Teardown", "{2}{B}{B}", "Sorcery", "Destroy target creature or Vehicle.")
    private val meddling = Cards.invent("Reckless Meddling", "{2}{R}", "Sorcery", """
        Choose one —
        • Destroy target artifact.
        • Creatures without flying can't block this turn.
    """)
    private val pests = Cards.invent("Unleash the Pests", "{X}{X}{R}", "Sorcery",
        "Destroy X target artifacts. Create X 2/2 red Gremlin creature tokens.")

    private val pup = Cards.invent("Aer09 Cinder Pup", "{1}{R}", "Creature — Dog", "", "2/2")
    private val raider = Cards.invent("Aer09 Dust Raider", "{1}{R}", "Creature — Human Warrior", "", "2/2")
    private val ox = Cards.invent("Aer09 Harbor Ox", "{3}{G}", "Creature — Ox", "", "4/4")
    private val hawk = Cards.invent("Aer09 Cliff Hawk", "{1}{W}", "Creature — Bird", "Flying", "1/1")
    private val golem = Cards.invent("Aer09 Brass Golem", "{3}", "Artifact Creature — Golem", "", "3/3")
    private val lantern = Cards.invent("Aer09 Tin Lantern", "{1}", "Artifact")
    private val wafer = Cards.invent("Aer09 Oat Wafer", "{1}", "Artifact", "Sacrifice this artifact: You gain 1 life.")
    private val wain = Cards.invent("Aer09 Hay Wain", "{2}", "Artifact — Vehicle",
        "Crew 1 (Tap any number of creatures you control with total power 1 or more: This Vehicle becomes an artifact creature until end of turn.)", "4/4")
    private val warden = Cards.invent("Aer09 Hearth Warden", "{2}{W}", "Legendary Planeswalker — Gideon", "[+1]: You gain 1 life.", loyalty = "4")
    private val jab = Cards.invent("Aer09 Spark Jab", "{R}", "Instant", "Aer09 Spark Jab deals 1 damage to any target.")
    private val breakdown = Cards.invent("Aer09 Clean Breakdown", "{R}", "Instant", "Destroy target artifact.")
    private val cut = Cards.invent("Aer09 Clean Cut", "{B}", "Instant", "Destroy target creature.")
    private val scrapBlast = Cards.invent("Aer09 Scrap Blast", "{2}{R}", "Sorcery", """
        As an additional cost to cast this spell, sacrifice an artifact.
        Aer09 Scrap Blast deals 3 damage to any target.
    """)
    private val tithe = Cards.invent("Aer09 Spell Tithe", "{1}{W}", "Enchantment", "Instant and sorcery spells you control have lifelink.")
    private val choir = Cards.invent("Aer09 Glad Choir", "{1}{W}", "Creature — Human Cleric", "Whenever you gain life, put a +1/+1 counter on this creature.", "1/1")

    private val servoToken = "Servo Token"
    private fun Scenario.quiet() { assertNull(pending); assertTrue(state.stack.isEmpty()) }

    // ---- Pinnacle of Invention (Spire of Industry)

    // CR 602.5b, 119.4, 605.3b: with an artifact it adds a mana of the colour chosen for 1 life, without using the Stack
    @Test
    fun pinnacleAddsAnyColorForALifeWithAnArtifact() = scenario {
        alice.battlefield(pinnacle, lantern)
        alice.activates(pinnacle, ability = 1, color = Color.Blue)
        assertEquals(listOf<Color?>(Color.Blue), alice.pool.map { it.color })
        quiet()
        expect {
            alice.life shouldBe 19
            pinnacle.tapped shouldBe true
        }
    }

    // CR 601.2g: the ability pays for a spell while it is cast
    @Test
    fun pinnaclePaysForAColoredSpell() = scenario {
        alice.battlefield(pinnacle, lantern)
        alice.hand(jab)
        alice.casts(jab, target = "bob", paying = listOf("$pinnacle:R"))
        playOut()
        expect {
            alice.life shouldBe 19
            bob.life shouldBe 19
        }
    }

    // CR 602.5b, 109.5: "you control": an opponent's artifact doesn't help
    @Test
    fun pinnacleIgnoresAnOpponentsArtifact() = scenario {
        alice.battlefield(pinnacle)
        bob.battlefield(lantern)
        assertFailsWith<IllegalArgumentException> { alice.activates(pinnacle, ability = 1, color = Color.Blue) }
    }

    // ---- Blocking: Bazaar Watchbot (Night Market Guard), Brazen Vaultcreeper (Audacious Infiltrator), Backcountry Tusker (Outland Boar)

    /** The Watchbot, an artifact creature with power 3, can't block the Vaultcreeper but blocks both others; the Pup with power 2 can't block the
     * Tusker but blocks the Vaultcreeper. */
    // CR 509.1a (one additional creature), 509.1b (each restriction judged for its own attacker), 510.1d
    @Test
    fun watchbotBlocksTwoButNotTheVaultcreeper() = scenario {
        alice.battlefield(vaultcreeper, tusker, raider)
        bob.battlefield(watchbot, pup)
        turn(step = TurnStep.DeclareAttackers)
        alice.attacks(vaultcreeper, tusker, raider)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(watchbot to vaultcreeper) }
        assertFailsWith<IllegalArgumentException> { bob.blocks(pup to tusker) }
        bob.blocks(watchbot to tusker, watchbot to raider, pup to vaultcreeper)
        advanceTo(TurnStep.CombatDamage)
        divideAsSuggested()
        resolveAll()
        expect {
            bob.life shouldBe 20
            bob.graveyard has watchbot
            bob.graveyard has pup
            alice.graveyard has vaultcreeper
            alice.battlefield has tusker
        }
    }

    // ---- Marshwind Drake (Hinterland Drake)

    /** The Drake can block neither the Golem nor the crewed Wain, an artifact creature this turn; the Raider it can. */
    // CR 509.1b, 301.7b
    @Test
    fun drakeCantBlockArtifactCreatures() = scenario {
        alice.battlefield(golem, wain, raider, pup)
        bob.battlefield(drake)
        alice.activates(wain, choosing = listOf(pup))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(golem, wain, raider)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(drake to golem) }
        assertFailsWith<IllegalArgumentException> { bob.blocks(drake to wain) }
        bob.blocks(drake to raider)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 13
            alice.graveyard has raider
            bob.battlefield has drake
        }
    }

    // ---- Gearframe Duplicator (Cogwork Assembler)

    /** Alice copies Carol's Golem: her token attacks Carol at once and is exiled at the end step; Carol's own stays. */
    // CR 707.2, 111.2 (its creator controls it), 702.10b, 603.7b, 111.7
    @Test
    fun duplicatorCopiesAnOpponentsArtifactForATurn() = scenario(players = 3) {
        alice.battlefield(duplicator, *Array(7) { "Island" })
        carol.battlefield(golem)
        alice.activates(duplicator, target = golem)
        resolveAll()
        val copy = tokens(golem).single()
        expect {
            val token = CardRef(copy, "the copy")
            token.controller shouldBe alice.id
            token.power shouldBe 3
            token.toughness shouldBe 3
            token.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            token hasKeyword Keyword.Haste.kind
            golem lacksKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(copy, TargetRef.Player(carol.id)))))
        advanceTo(TurnStep.End)
        resolveAll()
        assertTrue(tokens(golem).isEmpty(), "the copy is exiled")
        expect {
            carol.life shouldBe 17
            carol.battlefield has golem
            alice.exile.isEmpty()
        }
    }

    /** Made during the end step, the copy stays until the end step of Bob's turn. */
    // CR 513.2, 603.7b
    @Test
    fun duplicatorDuringTheEndStepKeepsTheCopyUntilTheNextOne() = scenario {
        alice.battlefield(duplicator, lantern, *Array(7) { "Island" })
        bob.library("Forest", "Forest")
        advanceTo(TurnStep.End)
        alice.activates(duplicator, target = lantern)
        resolveAll()
        assertEquals(1, tokens(lantern).size)
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(1, tokens(lantern).size)
        advanceTo(TurnStep.End, turn = 2)
        resolveAll()
        assertEquals(0, tokens(lantern).size)
        expect { alice.battlefield has lantern }
    }

    // ---- Helperbot Blueprint (Servo Schematic)

    // CR 603.6a, 603.6c, 603.10a: once as it enters, once more as it goes to the graveyard
    @Test
    fun blueprintMakesAServoEnteringAndDestroyed() = scenario {
        alice.battlefield("Island", "Island", "Mountain")
        alice.hand(blueprint, breakdown)
        alice.casts(blueprint, paying = listOf("Island", "Island"))
        resolveAll()
        assertEquals(1, tokens(servoToken).size)
        expect {
            servoToken.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            servoToken.colors shouldBe emptyList()
            servoToken.power shouldBe 1
        }
        alice.casts(breakdown, target = blueprint)
        resolveAll()
        assertEquals(2, tokens(servoToken).size)
        expect { alice.graveyard has blueprint }
    }

    /** The Duplicator's copy of the Blueprint makes a Servo as it enters but none as it is exiled. */
    // CR 603.6c (a graveyard, not exile), 707.2
    @Test
    fun blueprintsExiledCopyMakesOnlyOneServo() = scenario {
        alice.battlefield(duplicator, blueprint, *Array(7) { "Island" })
        alice.activates(duplicator, target = blueprint)
        resolveAll()
        assertEquals(1, tokens(blueprint).size)
        assertEquals(1, tokens(servoToken).size)
        advanceTo(TurnStep.End)
        resolveAll()
        assertEquals(0, tokens(blueprint).size)
        assertEquals(1, tokens(servoToken).size)
        expect { alice.battlefield has blueprint }
    }

    // ---- Captain Borin's Expertise (Sram's Expertise)

    /** The Servos are there before the free spell is cast, so one of them pays its additional cost; the Ox costs too much. */
    // CR 608.2c (in the order written), 608.2g, 118.9d (additional costs are still paid)
    @Test
    fun borinsServoPaysTheFreeSpellsAdditionalCost() = scenario {
        alice.battlefield(*Array(4) { "Plains" })
        alice.hand(borin, scrapBlast, ox)
        alice.casts(borin)
        resolveAll()
        assertEquals(listOf<String?>(scrapBlast), decision<Decision.ChooseObjects>().options.map { id -> state.obj(id)?.let { nameOf(it) } })
        assertEquals(3, tokens(servoToken).size)
        alice.chooses(scrapBlast)
        playOut("bob", servoToken)
        quiet()
        assertEquals(2, tokens(servoToken).size)
        expect {
            bob.life shouldBe 17
            alice.graveyard has scrapBlast
            alice.graveyard has borin
            alice.hand.names shouldBe listOf(ox)
        }
    }

    // ---- Slagside Gearbreaker (Embraal Gear-Smasher) and Contraption of Cinders (Implement of Combustion)

    /** The Contraption sacrificed to the Gearbreaker draws its card first; then each opponent is dealt 2 damage. */
    // CR 603.3 (the trigger goes above the ability whose cost caused it), 102.3
    @Test
    fun gearbreakerSacrificesTheContraptionAndBurnsEachOpponent() = scenario(players = 3) {
        alice.battlefield(gearbreaker, contraption, lantern)
        alice.library("Forest", "Island")
        alice.activates(gearbreaker, choosing = listOf(contraption))
        expect { stack.names shouldBe listOf("ability of $gearbreaker", "ability of $contraption") }
        allPass()
        expect {
            alice.hand.names shouldBe listOf("Forest")
            bob.life shouldBe 20
        }
        allPass()
        quiet()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 18
            carol.life shouldBe 18
            alice.battlefield has lantern
        }
    }

    /** Sacrificed for its own cost, the Contraption still deals the damage, after the card is drawn. */
    // CR 113.7a (its last known information), 603.3, 120.3c (loyalty)
    @Test
    fun contraptionBurnsAPlaneswalkerAfterDrawing() = scenario {
        alice.battlefield(contraption, "Mountain")
        alice.library("Forest", "Island")
        bob.battlefield(warden, counters = listOf(CounterKind.Loyalty to 4))
        alice.activates(contraption, target = warden)
        allPass()
        expect {
            alice.hand.names shouldBe listOf("Forest")
            warden.counters(CounterKind.Loyalty) shouldBe 4
        }
        allPass()
        quiet()
        expect {
            warden.counters(CounterKind.Loyalty) shouldBe 3
            bob.life shouldBe 20
            alice.graveyard has contraption
        }
    }

    // ---- Ravenous Cinders (Hungry Flames)

    /** Bob destroys the targeted Pup in response: his Warden is still dealt its 2 damage. */
    // CR 608.2b, 120.3c
    @Test
    fun cindersStillBurnThePlaneswalkerWithoutTheCreature() = scenario {
        alice.battlefield(*Array(3) { "Mountain" })
        alice.hand(cinders)
        bob.battlefield(pup, "Swamp")
        bob.battlefield(warden, counters = listOf(CounterKind.Loyalty to 4))
        bob.hand(cut)
        alice.casts(cinders, targets = listOf(pup, warden))
        alice.passes()
        bob.casts(cut, target = pup)
        resolveAll()
        quiet()
        expect {
            bob.graveyard has pup
            warden.counters(CounterKind.Loyalty) shouldBe 2
            bob.life shouldBe 20
        }
    }

    /** One instruction deals damage to both at once: a Cinders with lifelink makes Alice gain 5 life in one event, not 3 and then 2. */
    // CR 608.2f (one action on several objects and players is simultaneous), 702.15b, 119.9
    @Test
    fun cindersGainLifeOnce() = scenario {
        alice.battlefield(tithe, choir, *Array(3) { "Mountain" })
        alice.hand(cinders)
        bob.battlefield(ox)
        alice.casts(cinders, targets = listOf(ox, "bob"))
        resolveAll()
        expect {
            alice.life shouldBe 25
            bob.life shouldBe 18
            ox.view.obj?.damage shouldBe 3
            choir.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
        }
    }

    // ---- Bold Teardown (Daring Demolition)

    /** A Vehicle nobody has crewed can be destroyed, an artifact that is neither can't. */
    // CR 301.7, 115.1, 701.8a
    @Test
    fun teardownDestroysAnUncrewedVehicle() = scenario {
        alice.battlefield(*Array(4) { "Swamp" })
        alice.hand(teardown)
        bob.battlefield(wain, raider, lantern)
        alice.casts(teardown)
        assertEquals(setOf(target(wain), target(raider)), decision<Decision.Targets>().options.toSet())
        targets(wain)
        playOut()
        expect {
            bob.graveyard has wain
            bob.battlefield has raider
            bob.battlefield has lantern
        }
    }

    // ---- Reckless Meddling (Destructive Tampering)

    // CR 700.2, 509.1b: only the chosen mode happens; a flier still blocks
    @Test
    fun meddlingKeepsNonfliersFromBlocking() = scenario {
        alice.battlefield(raider, *Array(3) { "Mountain" })
        alice.hand(meddling)
        bob.battlefield(pup, hawk, lantern)
        alice.casts(meddling, modes = listOf(1))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(raider)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(pup to raider) }
        bob.blocks(hawk to raider)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 20
            bob.graveyard has hawk
            bob.battlefield has lantern
        }
    }

    // CR 700.2, 701.8a
    @Test
    fun meddlingDestroysAnArtifactInstead() = scenario {
        alice.battlefield(raider, *Array(3) { "Mountain" })
        alice.hand(meddling)
        bob.battlefield(pup, lantern)
        alice.casts(meddling, modes = listOf(0), target = lantern)
        resolveAll()
        expect { bob.graveyard has lantern }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(raider)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(pup to raider)
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 20 }
    }

    // ---- Unleash the Pests (Release the Gremlins) and Wirework Scuttler (Filigree Crawler)

    /** X is 2, paid twice. Bob eats the targeted Wafer in response; the Scuttler is destroyed and Alice still gets two Gremlins. */
    // CR 107.3a, 601.2f ({X}{X}), 608.2b (the legal target is still affected, the rest happens), 603.6c
    @Test
    fun pestsCreateXGremlinsEvenWithATargetGone() = scenario(players = 3) {
        alice.battlefield(*Array(6) { "Mountain" })
        alice.hand(pests)
        bob.battlefield(scuttler, wafer)
        carol.battlefield(lantern)
        alice.casts(pests, targets = listOf(scuttler, wafer), x = 2)
        assertEquals(5, state.battlefield.count { state.obj(it)?.tapped == true })
        alice.passes()
        bob.activates(wafer)
        resolveAll()
        quiet()
        assertEquals(2, tokens("Gremlin Token").size)
        expect {
            bob.life shouldBe 21
            bob.graveyard has scuttler
            carol.battlefield has lantern
            "Gremlin Token".controller shouldBe alice.id
            "Gremlin Token".power shouldBe 2
            "Gremlin Token".toughness shouldBe 2
            "Gremlin Token".colors shouldBe listOf(Color.Red)
            "Thopter Token".controller shouldBe bob.id
            "Thopter Token".colors shouldBe emptyList()
            "Thopter Token" hasKeyword Keyword.Flying.kind
        }
    }

    // CR 608.2b: with its only target gone the spell doesn't resolve, so there is no Gremlin either
    @Test
    fun pestsWithNoTargetLeftCreateNothing() = scenario {
        alice.battlefield(*Array(3) { "Mountain" })
        alice.hand(pests)
        bob.battlefield(wafer, lantern)
        alice.casts(pests, targets = listOf(wafer), x = 1)
        alice.passes()
        bob.activates(wafer)
        resolveAll()
        quiet()
        assertEquals(0, tokens("Gremlin Token").size)
        expect {
            alice.graveyard has pests
            bob.battlefield has lantern
        }
    }
}
