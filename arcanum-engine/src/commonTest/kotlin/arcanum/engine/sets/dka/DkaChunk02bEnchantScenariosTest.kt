package arcanum.engine.sets.dka

import arcanum.api.CardType
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** DKA chunk 02b: Auras on other players' creatures, who each part of them means (CR 109.5, 303.4e), and a creature that becomes an Aura. Invented
 * names carry the real cards' oracle text. */
class DkaChunk02bEnchantScenariosTest {
    private val brethren = Cards.invent("Hail the Brethren", "{3}{U}", "Enchantment — Aura", """
        Enchant creature
        At the beginning of your upkeep, you may look at the top five cards of your library. If you do, you may put a creature card that shares a creature type with enchanted creature from among them onto the battlefield, then you put the rest of those cards on the bottom of your library in any order.
    """)
    private val reflections = Cards.invent("Bitter Reflections", "{1}{B}", "Enchantment — Aura", """
        Enchant creature
        Whenever enchanted creature is dealt damage, it deals that much damage to its controller.
    """)
    private val remorse = Cards.invent("Weight of Remorse", "{W}", "Enchantment — Aura", """
        Enchant creature
        {1}: Tap enchanted creature.
    """)
    private val dirge = Cards.invent("Dirge of the Drowned Coast", "{2}{U}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets -13/-0.
    """)
    private val blessing = Cards.invent("Blessing of the Gray Grove", "{2}{G}", "Enchantment — Aura", """
        Enchant creature
        Whenever enchanted creature blocks, you gain 3 life.
    """)
    private val spurs = Cards.invent("Spurs of the Crimson Keep", "{1}{R}", "Enchantment — Aura", """
        Flash (You may cast this spell any time you could cast an instant.)
        Enchant creature
        Enchanted creature has "{1}{R}: This creature gets +2/+0 until end of turn."
    """)
    private val trespasser = Cards.inventFaces("Transform",
        face("Hollow Trespasser", "{3}{U}{U}", "Creature — Spirit", """
            Flying
            When this creature deals combat damage to a player, you may transform it. If you do, attach it to target creature that player controls.
        """, "1/3", loyalty = null, colorIndicator = null),
        face("Hollow Occupation", null, "Enchantment — Aura", """
            Enchant creature
            You control enchanted creature.
        """, pt = null, loyalty = null, colorIndicator = "U"))

    private val elf = Cards.invent("Dka02b Elf", "{G}", "Creature — Elf Druid", "", "1/1")
    private val archer = Cards.invent("Dka02b Archer", "{1}{G}", "Creature — Elf Archer", "", "2/1")
    private val shifter = Cards.invent("Dka02b Shifter", "{1}{U}", "Creature — Shapeshifter", "Changeling (This card is every creature type.)", "1/2")
    private val goblin = Cards.invent("Dka02b Goblin", "{R}", "Creature — Goblin", "", "1/1")
    private val study = Cards.invent("Dka02b Study", "{U}", "Sorcery", "Draw a card.")
    private val bear = Cards.invent("Dka02b Bear", "{G}", "Creature — Bear", "", "2/2")
    private val wolf = Cards.invent("Dka02b Wolf", "{G}", "Creature — Wolf", "", "2/2")
    private val ogre = Cards.invent("Dka02b Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val cleric = Cards.invent("Dka02b Cleric", "{2}{W}", "Creature — Cleric", "Lifelink", "3/5")
    private val sentinel = Cards.invent("Dka02b Sentinel", "{2}{W}", "Creature — Soldier", "This creature can block an additional creature each combat.", "1/6")
    private val jolt = Cards.invent("Dka02b Jolt", "{R}", "Instant", "Dka02b Jolt deals 2 damage to target creature.")
    private val blast = Cards.invent("Dka02b Blast", "{R}", "Instant", "Dka02b Blast deals 5 damage to target creature.")
    private val slay = Cards.invent("Dka02b Slay", "{B}", "Instant", "Destroy target creature.")
    private val unbind = Cards.invent("Dka02b Unbind", "{W}", "Instant", "Destroy target enchantment.")
    private val snatch = Cards.invent("Dka02b Snatch", "{U}", "Instant", "Gain control of target creature until end of turn.")
    private val mimicry = Cards.invent("Dka02b Mimicry", "{U}", "Instant", "Target creature you control becomes a copy of another target creature until end of turn.")

    private fun Scenario.offered() = decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }

    /** Players pass, without further attacks or blocks and dividing combat damage as suggested, until something is on the Stack or asked. */
    private fun Scenario.untilTrigger() {
        var guard = 60
        while (state.stack.isEmpty() && guard-- > 0) when {
            pending is Decision.Divide -> divideAsSuggested()
            pending != null -> return
            state.priority.holder == null -> declareNone()
            else -> passPriority()
        }
    }

    private fun Scenario.attack(player: ScenarioPlayer, vararg names: String, defender: ScenarioPlayer) {
        advanceTo(TurnStep.DeclareAttackers)
        player.attacks(*names, defender = defender.id.value)
        advanceTo(TurnStep.DeclareBlockers)
    }

    // ---- A creature card that shares a creature type with enchanted creature

    /** Alice's Aura is on Bob's Elf; her upkeep begins, its trigger on the Stack. */
    private fun Scenario.brethrenUpkeep(vararg library: String) {
        alice.battlefield(brethren)
        alice.library(*library)
        bob.battlefield(elf, "Swamp")
        bob.hand(slay)
        attach(brethren, elf)
        turn(number = 2, active = bob, step = TurnStep.End)
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals(1, state.stack.size)
    }
    private val sixCards = arrayOf(goblin, archer, study, shifter, "Forest", elf)

    // CR 702.73a: a changeling is every creature type; CR 110.2a: under Alice's control; CR 401.4: the rest in the order she chooses
    @Test
    fun brethrenPutsAKinOfAnotherPlayersCreature() = scenario {
        brethrenUpkeep(*sixCards)
        allPass()
        may(true)
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(0 to 1, choice.min to choice.max)
        assertEquals(setOf<String?>(archer, shifter), offered().toSet())
        assertFails { alice.chooses(goblin) }
        alice.chooses(archer)
        val rest = decision<Decision.ChooseObjects>()
        assertEquals(alice.id, rest.player)
        assertEquals(listOf<String?>(goblin, study, shifter, "Forest"), offered())
        answer(Answer.Objects(rest.options.reversed()))
        resolveAll()
        expect {
            alice.battlefield has archer
            alice.library.names shouldBe listOf(elf, "Forest", shifter, study, goblin)
        }
    }

    // CR 608.2c: the rest go to the bottom also when none is put; the sixth card was never looked at
    @Test
    fun brethrenMayPutNone() = scenario {
        brethrenUpkeep(*sixCards)
        allPass()
        may(true)
        alice.chooses()
        answer(Answer.Objects(decision<Decision.ChooseObjects>().options))
        resolveAll()
        expect { alice.library.names shouldBe listOf(elf, goblin, archer, study, shifter, "Forest") }
    }

    // CR 608.2d: no look, nothing moves
    @Test
    fun brethrenMayNotLook() = scenario {
        brethrenUpkeep(*sixCards)
        allPass()
        may(false)
        assertTrue(pending == null && state.stack.isEmpty())
        expect { alice.library.names shouldBe sixCards.toList() }
    }

    // CR 608.2h: the Elf died in response, the Aura after it (CR 704.5m): the types it last had count
    @Test
    fun brethrenRemembersTheCreatureThatDied() = scenario {
        brethrenUpkeep(*sixCards)
        alice.passes()
        bob.casts(slay, target = elf)
        allPass()
        expect {
            bob.graveyard has elf
            alice.graveyard has brethren
        }
        allPass()
        may(true)
        assertEquals(setOf<String?>(archer, shifter), offered().toSet())
    }

    // ---- It deals that much damage to its controller

    /** Alice's Aura is on Bob's [creature]; Carol, in her turn, casts [spell] at it, and the Aura's trigger is on the Stack. */
    private fun Scenario.carolHits(creature: String, spell: String) {
        alice.battlefield(reflections, "Island")
        alice.hand(snatch)
        bob.battlefield(creature)
        attach(reflections, creature)
        carol.battlefield("Mountain")
        carol.hand(spell)
        turn(number = 3, active = carol)
        carol.casts(spell, target = creature)
        allPass()
        assertEquals(1, state.stack.size)
    }

    // CR 608.2c: the creature's controller, not the Aura's nor the one who dealt the damage
    @Test
    fun reflectionsHurtTheCreaturesController() = scenario(players = 3) {
        carolHits(ogre, jolt)
        allPass()
        expect { listOf(alice, bob, carol).map { it.life } shouldBe listOf(20, 18, 20) }
    }

    // CR 120.4, 608.2h: all 5 damage counts, and the dead creature's last controller is dealt it
    @Test
    fun reflectionsCountLethalDamageInFull() = scenario(players = 3) {
        carolHits(ogre, blast)
        expect {
            bob.graveyard has ogre
            alice.graveyard has reflections
        }
        allPass()
        expect { listOf(alice, bob, carol).map { it.life } shouldBe listOf(20, 15, 20) }
    }

    // CR 608.2h: its controller as the ability resolves: Alice took it in response
    @Test
    fun reflectionsFollowAChangeOfControl() = scenario(players = 3) {
        carolHits(ogre, jolt)
        carol.passes()
        alice.casts(snatch, target = ogre)
        allPass()
        allPass()
        assertTrue(state.stack.isEmpty())
        expect { listOf(alice, bob, carol).map { it.life } shouldBe listOf(18, 20, 20) }
    }

    // CR 120.3f: the creature is the source, so its lifelink gives its controller the life the damage takes
    @Test
    fun reflectionsDamageIsTheCreatures() = scenario(players = 3) {
        carolHits(cleric, jolt)
        allPass()
        assertTrue(state.stack.isEmpty())
        expect {
            listOf(alice, bob, carol).map { it.life } shouldBe listOf(20, 20, 20)
            log mentions "${cleric} dealt 2 damage"
        }
    }

    // CR 510.2, 603.2c: two blockers' damage is dealt at once: one trigger for all 4
    @Test
    fun reflectionsTriggerOnceForTwoBlockers() = scenario {
        alice.battlefield(reflections, bear, wolf)
        bob.battlefield(sentinel)
        attach(reflections, sentinel)
        turn(number = 2, active = bob)
        attack(bob, sentinel, defender = alice)
        alice.blocks(bear to sentinel, wolf to sentinel)
        untilTrigger()
        assertEquals(1, state.stack.size)
        allPass()
        assertTrue(state.stack.isEmpty())
        expect { (alice.life to bob.life) shouldBe (20 to 16) }
    }

    // ---- Auras that hold, weaken or reward a creature

    // CR 602.2: only the Aura's controller activates it; CR 508.1a: a tapped creature can't be declared as an attacker
    @Test
    fun remorseTapsTheCreatureBeforeItAttacks() = scenario {
        alice.battlefield(remorse, "Plains")
        bob.battlefield(ogre, "Swamp")
        attach(remorse, ogre)
        turn(number = 2, active = bob)
        assertFails { bob.activates(remorse) }
        advanceTo(TurnStep.BeginningOfCombat)
        bob.passes()
        alice.activates(remorse)
        allPass()
        expect { ogre.tapped shouldBe true }
        advanceTo(TurnStep.PostcombatMain)
        expect { alice.life shouldBe 20 }
    }

    // CR 107.1b, 510.1a: a creature with power less than 0 deals no combat damage
    @Test
    fun dirgeLeavesACreatureHarmless() = scenario {
        alice.battlefield(dirge)
        bob.battlefield(ogre)
        attach(dirge, ogre)
        expect { (ogre.power to ogre.toughness) shouldBe (-10 to 3) }
        turn(number = 2, active = bob)
        attack(bob, ogre, defender = alice) // nobody to block it
        advanceTo(TurnStep.PostcombatMain)
        expect { (alice.life to bob.life) shouldBe (20 to 20) }
    }

    // CR 509.3a: once however many creatures it blocks; CR 109.5: the Aura's controller gains the life
    @Test
    fun blessingRewardsItsControllerOncePerBlock() = scenario(players = 3) {
        alice.battlefield(blessing)
        bob.battlefield(sentinel)
        attach(blessing, sentinel)
        carol.battlefield(bear, wolf)
        turn(number = 3, active = carol)
        attack(carol, bear, wolf, defender = bob)
        bob.blocks(sentinel to bear, sentinel to wolf)
        assertEquals(1, state.stack.size)
        allPass()
        expect { listOf(alice, bob, carol).map { it.life } shouldBe listOf(23, 20, 20) }
    }

    // CR 702.8a: cast in Bob's turn; CR 602.2, 113.7: the ability is the creature's, so Bob's to activate and not Alice's, and what it did stays when the
    // Aura is gone
    @Test
    fun spursGiveTheCreatureAnAbility() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Plains")
        alice.hand(spurs, unbind)
        bob.battlefield(bear, "Mountain", "Mountain", "Mountain", "Mountain")
        turn(number = 2, active = bob)
        bob.passes()
        alice.casts(spurs, target = bear)
        allPass()
        bob.activates(bear)
        bob.activates(bear)
        bob.passes()
        assertFails { alice.activates(bear) }
        alice.casts(unbind, target = spurs)
        allPass()
        expect { alice.graveyard has spurs }
        assertFails { bob.activates(bear) }
        resolveAll()
        expect { (bear.power to bear.toughness) shouldBe (6 to 2) }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { bear.power shouldBe 2 }
    }

    // ---- A creature that becomes an Aura

    /** Alice's Trespasser dealt Carol combat damage; its trigger targets Carol's Ogre and is on the Stack. */
    private fun Scenario.trespass(vararg aliceHas: String, attacker: String = trespasser, before: Scenario.() -> Unit = {}) {
        alice.battlefield(trespasser, *aliceHas)
        bob.battlefield(bear)
        carol.battlefield(ogre, wolf, "Swamp", "Island")
        carol.hand(slay)
        before()
        attack(alice, attacker, defender = carol)
        untilTrigger()
        // CR 608.2c: "that player" is Carol, so neither Bob's Bear nor Alice's own creatures
        val slot = decision<Decision.Targets>()
        assertEquals(alice.id, slot.player)
        assertFails { targets(bear) }
        assertFails { targets(trespasser) }
        targets(ogre)
        assertEquals(1, state.stack.size)
        expect { carol.life shouldBe 19 }
    }
    private fun Scenario.hostOf(name: String) = state.objOrThrow(card(name, zone = Zone.Battlefield)).attachedTo

    // CR 701.27a, 701.3a, 613.1b: it becomes an Aura attached to the Ogre, which Alice controls; the Aura destroyed, Carol has it back, and the card in the
    // graveyard is its front face (CR 712.6a)
    @Test
    fun trespasserTakesACreature() = scenario(players = 3) {
        trespass("Plains") { alice.hand(unbind) }
        allPass()
        may(true)
        assertEquals<TargetRef?>(target(ogre), hostOf(trespasser))
        expect {
            trespasser.types shouldBe listOf(CardType.Enchantment)
            trespasser.controller shouldBe alice.id
            ogre.controller shouldBe alice.id
            wolf.controller shouldBe carol.id
        }
        alice.casts(unbind, target = trespasser)
        allPass()
        expect {
            ogre.controller shouldBe carol.id
            alice.graveyard has trespasser
            trespasser.types shouldBe listOf(CardType.Creature)
        }
    }

    // CR 118.12: not transformed, not attached
    @Test
    fun trespasserMayStayACreature() = scenario(players = 3) {
        trespass()
        allPass()
        may(false)
        assertEquals(null, hostOf(trespasser))
        expect {
            trespasser.types shouldBe listOf(CardType.Creature)
            ogre.controller shouldBe carol.id
        }
    }

    // CR 608.2b: its only target gone, the ability doesn't resolve: nothing is asked and it stays a creature
    @Test
    fun trespasserStaysACreatureWithoutItsTarget() = scenario(players = 3) {
        trespass()
        alice.passes()
        bob.passes()
        carol.casts(slay, target = ogre)
        allPass()
        allPass()
        assertTrue(pending == null && state.stack.isEmpty())
        expect { trespasser.types shouldBe listOf(CardType.Creature) }
    }

    // CR 608.2d, 701.27a: its target still there, the ability resolves, but only a permanent can transform and the Trespasser is none any more: what is
    // impossible can't be chosen, so she isn't asked; nothing is attached and Carol keeps the Ogre
    @Test
    fun trespasserThatDiedTakesNothing() = scenario(players = 3) {
        trespass()
        alice.passes()
        bob.passes()
        carol.casts(slay, target = trespasser)
        allPass()
        allPass()
        assertTrue(pending == null && state.stack.isEmpty())
        expect {
            alice.graveyard has trespasser
            ogre.controller shouldBe carol.id
        }
    }

    // CR 608.2d, 701.27a, 701.27d: a copy that isn't a double-faced card can't transform, so she can't choose that it does and isn't asked; "if you do" isn't
    // met and it isn't attached
    @Test
    fun aSingleFacedCopyOfTheTrespasserTakesNothing() = scenario(players = 3) {
        trespass("Island", elf, attacker = elf) {
            alice.hand(mimicry)
            alice.casts(mimicry, targets = listOf(elf, trespasser))
            allPass()
        }
        allPass()
        assertTrue(pending == null && state.stack.isEmpty())
        assertEquals(null, hostOf(elf))
        expect {
            elf.types shouldBe listOf(CardType.Creature)
            ogre.controller shouldBe carol.id
        }
    }
}
