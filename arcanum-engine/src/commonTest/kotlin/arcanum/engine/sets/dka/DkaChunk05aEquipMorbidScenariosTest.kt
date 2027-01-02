package arcanum.engine.sets.dka

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.fin.backFaceUp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DKA chunk 05a: an Equipment that unattaches and becomes a creature, a trigger on a player losing the game (CR 104.3), and morbid in each of its
 * shapes ("a creature died this turn", CR 700.4). Invented names carry the real cards' oracle text. */
class DkaChunk05aEquipMorbidScenariosTest {
    private val blade = Cards.inventFaces("Transform",
        face("Malgrath, the Fettered Edge", "{7}", "Legendary Artifact — Equipment",
            "Equipped creature gets +1/+0.\nWhen equipped creature deals combat damage to a player, unattach Malgrath, then transform it.\nEquip {1}", null, null, null),
        face("Malgrath Unchained", null, "Legendary Creature — Demon",
            "Flying, intimidate, trample (A creature with intimidate can't be blocked except by artifact creatures and/or creatures that share a color with it.)\n" +
                "Whenever a player loses the game, put thirteen +1/+1 counters on Malgrath Unchained.", "13/13", null, "B"))
    private val torc = Cards.invent("Pilgrim's Torc", "{1}", "Artifact — Equipment", """
        Equipped creature gets +1/+0 and has vigilance.
        Whenever equipped creature dies, if it was a Human, create a 1/1 white Spirit creature token with flying.
        Equip {2}
    """)
    private val cowl = Cards.invent("Hangman's Cowl", "{2}", "Artifact — Equipment", """
        Equipped creature has intimidate. (This creature can't be blocked except by artifact creatures and/or creatures that share a color with it.)
        Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val maul = Cards.invent("Ironbound Maul", "{3}", "Artifact — Equipment", """
        Equipped creature gets +1/+1.
        As long as equipped creature is a Human, it gets an additional +1/+1.
        Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val quiver = Cards.invent("Moonstalker's Quiver", "{1}", "Artifact — Equipment", """
        Equipped creature has "{T}: This creature deals 1 damage to any target" and "{T}: This creature deals 3 damage to target Werewolf creature."
        Equip {5}
    """)
    private val inquest = Cards.invent("Ghastly Inquest", "{2}{B}{B}", "Sorcery", """
        Target player discards two cards.
        Morbid — If a creature died this turn, instead that player reveals their hand, you choose two cards from it, then that player discards those cards.
    """)
    private val wurm = Cards.invent("Gravegorge Wurm", "{5}{G}", "Creature — Wurm", """
        Trample
        Morbid — This creature enters with four +1/+1 counters on it if a creature died this turn.
    """, "4/4")
    private val hunger = Cards.invent("Hunger of the Den", "{G}", "Instant", """
        Put a +1/+1 counter on target creature.
        Morbid — Put three +1/+1 counters on that creature instead if a creature died this turn.
    """)
    private val misstep = Cards.invent("Fatal Misstep", "{B}", "Instant", """
        Target creature gets -1/-1 until end of turn.
        Morbid — That creature gets -13/-13 until end of turn instead if a creature died this turn.
    """)
    private val briar = Cards.invent("Briarwood Bear", "{2}{G}", "Creature — Bear",
        "Morbid — When this creature enters, if a creature died this turn, put two +1/+1 counters on target creature.", "2/2")
    private val piper = Cards.invent("Gravesong Piper", "{2}{B}", "Creature — Human Shaman",
        "Morbid — When this creature enters, if a creature died this turn, create a 2/2 black Zombie creature token.", "2/2")

    private val villager = Cards.inventFaces("Transform",
        face("Dka05a Villager", "{G}", "Creature — Human Werewolf", "{1}: Transform this creature.", "2/2", null, null),
        face("Dka05a Howler", null, "Creature — Werewolf", "", "5/5", null, "G"))
    private val bear = Cards.invent("Dka05a Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Dka05a Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val lupine = Cards.invent("Dka05a Lupine", "{2}{R}", "Creature — Werewolf", "", "3/3")
    private val golem = Cards.invent("Dka05a Golem", "{3}", "Artifact Creature — Golem", "", "1/4")
    private val rat = Cards.invent("Dka05a Rat", "{B}", "Creature — Rat", "", "1/1")
    private val lantern = Cards.invent("Dka05a Lantern", "{2}", "Artifact")
    private val slay = Cards.invent("Dka05a Slay", "{0}", "Instant", "Destroy target creature.")
    private val smash = Cards.invent("Dka05a Smash", "{0}", "Instant", "Destroy target artifact.")
    private val bolt = Cards.invent("Dka05a Bolt", "{0}", "Instant", "Dka05a Bolt deals 3 damage to any target.")
    private val drain = Cards.invent("Dka05a Drain", "{0}", "Sorcery", "Each opponent loses 3 life.")

    private val plus = CounterKind.PowerToughness(1, 1)

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    /** The face up of the card [name]: 0 the front, 1 the back. */
    private fun Scenario.faceUp(name: String): Int? = state.obj(card(name))?.face

    /** [player]'s creatures attack [defender], who doesn't block, up to the combat damage and its triggers on the Stack. */
    private fun Scenario.strikes(player: ScenarioPlayer, vararg names: String, defender: ScenarioPlayer) {
        advanceTo(TurnStep.DeclareAttackers)
        player.attacks(*names, defender = defender.id.value)
        advanceTo(TurnStep.CombatDamage)
    }

    /** Alice destroys [name], so a creature died this turn. */
    private fun Scenario.kill(name: String) {
        alice.casts(slay, target = name)
        resolveAll()
    }

    // ---- Malgrath, the Fettered Edge // Malgrath Unchained

    // CR 701.3d, 608.2c, 701.27a: the Equipment is unattached and transforms, not the double-faced creature that dealt the damage
    @Test
    fun theBladeUnattachesAndTransformsNotItsBearer() = scenario {
        alice.battlefield(blade, villager)
        attach(blade, villager)
        expect { villager.power shouldBe 3 }
        strikes(alice, villager, defender = bob)
        assertEquals(1, state.stack.size)
        resolveAll()
        assertEquals(1, faceUp(blade))
        assertEquals(0, faceUp(villager))
        assertNull(state.obj(card(blade))?.attachedTo)
        expect {
            bob.life shouldBe 17
            villager.power shouldBe 2
            blade.types shouldBe listOf(CardType.Creature)
            blade.power shouldBe 13
            blade.toughness shouldBe 13
            blade hasKeyword Keyword.Flying.kind
            blade hasKeyword Keyword.Intimidate.kind
            blade hasKeyword Keyword.Trample.kind
        }
    }

    // CR 704.5a, 603.2: Bob's loss triggers it in a game that goes on
    @Test
    fun aPlayerLosingGivesTheDemonThirteenCounters() = scenario(players = 3) {
        alice.battlefield(blade)
        backFaceUp(blade)
        alice.hand(bolt)
        bob.life = 3
        alice.casts(bolt, target = "bob")
        resolveAll()
        assertTrue(state.player(bob.id).lost)
        expect {
            blade.counters(plus) shouldBe 13
            blade.power shouldBe 26
            blade.toughness shouldBe 26
        }
    }

    // CR 603.2c, 704.3: two players who lose at the same time are two losses, each triggering it
    @Test
    fun twoPlayersLosingAtOnceGiveTwentySix() = scenario(players = 4) {
        alice.battlefield(blade)
        backFaceUp(blade)
        alice.hand(drain)
        bob.life = 3
        carol.life = 2
        alice.casts(drain)
        resolveAll()
        assertEquals(listOf(false, true, true, false), state.players.map { it.lost })
        expect {
            blade.counters(plus) shouldBe 26
            dave.life shouldBe 17
        }
    }

    // CR 104.3a: conceding is losing the game
    @Test
    fun aPlayerConcedingCountsToo() = scenario(players = 3) {
        alice.battlefield(blade)
        backFaceUp(blade)
        perform(Input.Concede(bob.id))
        resolveAll()
        expect { blade.counters(plus) shouldBe 13 }
    }

    // CR 510.3a, 704.3: Bob loses before the trigger that transforms the Equipment is even on the Stack, so no Demon sees it
    @Test
    fun theBlowThatKillsAPlayerGivesNoCounters() = scenario(players = 3) {
        alice.battlefield(blade, villager)
        attach(blade, villager)
        bob.life = 3
        strikes(alice, villager, defender = bob)
        assertTrue(state.player(bob.id).lost)
        resolveAll()
        assertEquals(1, faceUp(blade))
        expect {
            blade.counters(plus) shouldBe 0
            blade.power shouldBe 13
        }
    }

    // ---- Other Equipment

    // CR 702.20b: attacking doesn't tap it; CR 603.10a: it was a Human as it died; the Torc stays (CR 704.5n)
    @Test
    fun theTorcsHumanAttacksUntappedAndLeavesASpirit() = scenario {
        alice.battlefield(torc, villager)
        attach(torc, villager)
        alice.hand(slay)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(villager)
        expect {
            villager.tapped shouldBe false
            villager.power shouldBe 3
        }
        kill(villager)
        expect {
            alice.graveyard has villager
            alice.battlefield has "Spirit Token"
            torc.zone shouldBe Zone.Battlefield
        }
    }

    // CR 702.13b: a red creature can't block a green one with intimidate; an artifact creature and a green creature can
    @Test
    fun theCowlLetsOnlyArtifactsAndItsColoursBlock() = scenario {
        alice.battlefield(cowl, bear)
        attach(cowl, bear)
        bob.battlefield(ogre, golem, villager)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(ogre to bear) }
        bob.blocks(golem to bear, villager to bear)
    }

    // CR 611.3a: the additional +1/+1 only while it is a Human: gone as it transforms into a Werewolf that isn't one
    @Test
    fun theMaulGivesMoreWhileItsBearerIsAHuman() = scenario {
        alice.battlefield(maul, villager, "Forest")
        attach(maul, villager)
        expect {
            villager.power shouldBe 4
            villager.toughness shouldBe 4
        }
        alice.activates(villager)
        resolveAll()
        assertEquals(1, faceUp(villager))
        expect {
            villager.power shouldBe 6
            villager.toughness shouldBe 6
        }
    }

    // CR 301.5d: the creature's controller activates the ability it was given, not the Equipment's; the creature deals the damage
    @Test
    fun theQuiversAbilitiesBelongToTheCreaturesController() = scenario {
        alice.battlefield(quiver)
        bob.battlefield(bear)
        attach(quiver, bear)
        assertFails { alice.activates(bear, target = "bob") }
        alice.passes()
        bob.activates(bear, target = "alice")
        resolveAll()
        expect {
            alice.life shouldBe 19
            bear.tapped shouldBe true
        }
    }

    // CR 115.1: the second ability takes only a Werewolf creature; its 3 damage destroys the 3/3
    @Test
    fun theQuiversSecondAbilityKillsAWerewolf() = scenario {
        alice.battlefield(quiver, bear)
        attach(quiver, bear)
        bob.battlefield(lupine, ogre)
        alice.activates(bear, ability = 1, target = lupine)
        resolveAll()
        expect {
            bob.graveyard has lupine
            bob.battlefield has ogre
        }
    }

    // ---- Morbid

    private fun Scenario.revealed() = applied.any { (it as? Change.Happened)?.event is GameEvent.Revealed }

    // CR 700.4: another player's creature died; CR 701.9b: Alice chooses two of the revealed cards, a land too, and Bob discards both
    @Test
    fun theInquestAfterADeathLetsAliceChooseBoth() = scenario(players = 3) {
        alice.battlefield(*lands("Swamp", 4))
        alice.hand(slay, inquest)
        bob.hand(bear, "Forest", lantern, ogre)
        carol.battlefield(rat)
        kill(rat)
        alice.casts(inquest, target = "bob")
        resolveAll()
        val choice = decision<Decision.ChooseObjects>()
        // CR 701.20a: the whole hand is revealed while Alice chooses (kept with the open choice, recorded once it is answered)
        val shown = state.pending!!.revealedIds
        assertEquals(state.objects.values.filter { it.zone == Zone.Hand && it.owner == bob.id }.map { it.id }.toSet(), shown.toSet())
        assertEquals(4, shown.size)
        listOf(alice, carol).forEach { p -> assertTrue(Host.visible(state, p.id).containsAll(shown)) }
        assertEquals(alice.id, choice.player)
        assertEquals(2 to 2, choice.min to choice.max)
        assertEquals(4, choice.options.size)
        alice.chooses("Forest", ogre)
        resolveAll()
        assertTrue(revealed())
        expect {
            bob.graveyard has "Forest"
            bob.graveyard has ogre
            bob.hand.names.toSet() shouldBe setOf<String?>(bear, lantern)
        }
    }

    // CR 701.9b: no creature died: Bob chooses his own two and his hand isn't revealed
    @Test
    fun theInquestWithoutADeathLetsBobChoose() = scenario {
        alice.battlefield(*lands("Swamp", 4))
        alice.hand(inquest)
        bob.hand(bear, "Forest", lantern, ogre)
        alice.casts(inquest, target = "bob")
        resolveAll()
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        bob.chooses(bear, lantern)
        resolveAll()
        assertEquals(false, revealed())
        expect {
            bob.graveyard has bear
            bob.graveyard has lantern
            bob.hand.size shouldBe 2
        }
    }

    // CR 609.3: the one card there is, with nothing to choose
    @Test
    fun theInquestTakesTheOnlyCard() = scenario {
        alice.battlefield(*lands("Swamp", 4), rat)
        alice.hand(slay, inquest)
        bob.hand("Forest")
        kill(rat)
        alice.casts(inquest, target = "bob")
        resolveAll()
        assertNull(pending)
        expect {
            bob.graveyard has "Forest"
            bob.hand.isEmpty()
        }
    }

    // CR 614.1c, 700.4: an 8/8 after a creature died
    @Test
    fun theWurmEntersWithFourCountersAfterADeath() = scenario {
        alice.battlefield(*lands("Forest", 6), rat)
        alice.hand(slay, wurm)
        kill(rat)
        alice.casts(wurm)
        resolveAll()
        expect {
            wurm.counters(plus) shouldBe 4
            wurm.power shouldBe 8
        }
    }

    // CR 700.4: only a creature dies in the sense of morbid: an artifact destroyed is none
    @Test
    fun theWurmIgnoresAnArtifactsDestruction() = scenario {
        alice.battlefield(*lands("Forest", 6), lantern)
        alice.hand(smash, wurm)
        alice.casts(smash, target = lantern)
        resolveAll()
        alice.casts(wurm)
        resolveAll()
        expect {
            alice.graveyard has lantern
            wurm.counters(plus) shouldBe 0
            wurm.power shouldBe 4
        }
    }

    // CR 608.2c: one counter before a death, three instead of it (not four) after
    @Test
    fun theHungerPutsThreeInsteadOfOne() = scenario {
        alice.battlefield(*lands("Forest", 2), bear, rat)
        alice.hand(hunger, hunger, slay)
        alice.casts(hunger, target = bear)
        resolveAll()
        expect { bear.counters(plus) shouldBe 1 }
        kill(rat)
        alice.casts(hunger, target = bear)
        resolveAll()
        expect { bear.counters(plus) shouldBe 4 }
    }

    // CR 608.2c: the condition is checked as the spell resolves, so a death in response counts
    @Test
    fun theMisstepCountsADeathInResponse() = scenario {
        alice.battlefield("Swamp", rat)
        alice.hand(misstep, slay)
        bob.battlefield(wurm)
        alice.casts(misstep, target = wurm)
        kill(rat)
        expect { bob.graveyard has wurm }
    }

    @Test
    fun theMisstepWithoutADeathIsMinusOne() = scenario {
        alice.battlefield("Swamp")
        alice.hand(misstep)
        bob.battlefield(ogre)
        alice.casts(misstep, target = ogre)
        resolveAll()
        expect {
            ogre.power shouldBe 2
            ogre.toughness shouldBe 2
        }
    }

    // CR 603.4, 115.1: after a death it may target any creature, here another
    @Test
    fun theBriarBearStrengthensAnother() = scenario {
        alice.battlefield(*lands("Forest", 3), bear, rat)
        alice.hand(slay, briar)
        kill(rat)
        alice.casts(briar)
        resolveAll()
        targets(bear)
        resolveAll()
        expect {
            bear.counters(plus) shouldBe 2
            briar.counters(plus) shouldBe 0
        }
    }

    // CR 603.4: no death by the time it enters: it doesn't trigger, and a later death doesn't change that
    @Test
    fun theBriarBearNeedsTheDeathFirst() = scenario {
        alice.battlefield(*lands("Forest", 3), rat)
        alice.hand(slay, briar)
        alice.casts(briar)
        allPass()
        assertNull(pending)
        expect {
            alice.battlefield has briar
            stack.isEmpty()
        }
        kill(rat)
        expect { briar.counters(plus) shouldBe 0 }
    }

    // CR 700.4, 111.2: an opponent's creature counts too, and the token is under the Piper's controller's control
    @Test
    fun thePiperMakesAZombieAfterAnOpponentsCreatureDied() = scenario {
        alice.battlefield(*lands("Swamp", 3))
        alice.hand(slay, piper)
        bob.battlefield(bear)
        kill(bear)
        alice.casts(piper)
        resolveAll()
        expect {
            alice.battlefield.names.count { it == "Zombie Token" } shouldBe 1
            "Zombie Token".power shouldBe 2
            bob.battlefield lacks "Zombie Token"
        }
    }
}
