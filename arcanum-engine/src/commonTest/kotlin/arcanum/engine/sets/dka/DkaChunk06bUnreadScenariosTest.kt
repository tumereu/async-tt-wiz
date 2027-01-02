package arcanum.engine.sets.dka

import arcanum.api.Ability
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ogw.castable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DKA chunk 06, second half, in play: activated abilities lent by a card cast from any graveyard, kept whatever becomes of it, a brawl of one creature against
 * the rest of its side, a board away until the end step, a look as deep as the counters removed, and destroyed cards returned under another player's control.
 * Invented names carry the real cards' oracle text. */
class DkaChunk06bUnreadScenariosTest {
    private val lich = Cards.invent("Gravemarsh Lich", "{3}{U}{B}", "Creature — Zombie Wizard",
        "{1}: You may cast target creature card in a graveyard this turn. When you cast it this turn, this creature gains all activated abilities of that card until end of turn.", "4/4")
    private val melee = Cards.invent("Kinsfolk Melee", "{0}", "Sorcery",
        "Target creature an opponent controls deals damage equal to its power to each other creature that player controls, then each of those creatures deals damage equal to its power to that creature.")
    private val vanishing = Cards.invent("Abrupt Vanishing", "{0}", "Sorcery",
        "Exile all nonland permanents target player controls. Return the exiled cards to the battlefield under their owner's control at the beginning of the next end step.")
    private val jar = Cards.invent("Jar of Watchful Eyes", "{3}", "Artifact", """
        Whenever a creature you control dies, put two eyeball counters on this artifact.
        {3}, {T}, Remove all eyeball counters from this artifact: Look at the top X cards of your library, where X is the number of eyeball counters removed this way. Put one of them into your hand and the rest on the bottom of your library in any order.
    """)
    private val varek = Cards.invent("Varek, Lord of the Moor", "{2}{W}{B}", "Legendary Planeswalker — Sorin", """
        [+1]: Create a 1/1 black Vampire creature token with lifelink.
        [−2]: You get an emblem with "Creatures you control get +1/+0."
        [−6]: Destroy up to three target creatures and/or other planeswalkers. Return each card put into a graveyard this way to the battlefield under your control.
    """, loyalty = "3")

    private val mender = Cards.invent("Dka06b Mender", "{1}{G}", "Creature — Druid", "{1}: You gain 3 life.", "2/2")
    private val hoarder = Cards.invent("Dka06b Hoarder", "{G}", "Creature — Goblin", "{1}: Draw a card.", "1/1")
    private val errander = Cards.inventFaces("Adventure",
        face("Dka06b Errander", "{1}{G}", "Creature — Scout", "{1}: You gain 3 life.", "2/2", null, null),
        face("Dka06b Errand", "{0}", "Sorcery — Adventure", "You gain 1 life.", null, null, null))
    private val rat = Cards.invent("Dka06b Rat", "{B}", "Creature — Rat", "", "1/1")
    private val bear = Cards.invent("Dka06b Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Dka06b Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val giant = Cards.invent("Dka06b Giant", "{4}{R}", "Creature — Giant", "", "5/5")
    private val hawk = Cards.invent("Dka06b Hawk", "{1}{W}", "Creature — Bird", "Flying", "2/2")
    private val wall = Cards.invent("Dka06b Wall", "{W}", "Creature — Wall", "Defender", "0/4")
    private val blight = Cards.invent("Dka06b Blight", "{3}{B}", "Creature — Elemental", "Wither", "2/5")
    private val golem = Cards.invent("Dka06b Golem", "{4}", "Artifact Creature — Golem", "Indestructible", "3/3")
    private val idol = Cards.invent("Dka06b Idol", "{2}", "Artifact")
    private val walker = Cards.invent("Dka06b Walker", "{2}{W}", "Legendary Planeswalker — Ajani", "[+1]: You gain 1 life.", loyalty = "3")
    private val slay = Cards.invent("Dka06b Slay", "{0}", "Instant", "Destroy target creature.")
    private val deny = Cards.invent("Dka06b Deny", "{0}", "Instant", "Counter target spell.")
    private val muster = Cards.invent("Dka06b Muster", "{0}", "Sorcery", "Create a 1/1 white Soldier creature token.")

    private val eyeball = CounterKind.Named("eyeball")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.libraries() = players.forEach { it.library("Island", "Island", "Island", "Island") }
    private fun Scenario.offered(): Set<String?> = decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }.toSet()
    /** How many activated abilities [name], a permanent, has now. */
    private fun Scenario.activatedAbilities(name: String): Int = view()[card(name)]?.characteristics?.abilities.orEmpty().count { it.ability is Ability.Activated }

    // ---- Gravemarsh Lich

    // CR 109.2a, 601.3, 603.3, 400.7h, 608.2h, 611.2c, 514.2: a card of Bob's graveyard is cast for its cost; the trigger resolves before it, and the ability lent is
    // kept when the creature has come and gone, until the turn ends
    @Test
    fun theLichKeepsTheAbilitiesOfTheCardAliceCast() = scenario(players = 3) {
        libraries()
        alice.battlefield(lich, *lands("Forest", 6))
        alice.hand(slay)
        bob.graveyard(mender)
        alice.activates(lich, target = mender)
        resolveAll()
        assertEquals(1, activatedAbilities(lich))
        alice.casts(mender)
        resolve()
        expect { mender.zone shouldBe Zone.Stack }
        assertEquals(2, activatedAbilities(lich))
        alice.activates(lich, ability = 1)
        resolveAll()
        expect {
            alice.life shouldBe 23
            mender.zone shouldBe Zone.Battlefield
            mender.controller shouldBe alice.id
        }
        alice.casts(slay, target = mender)
        resolveAll()
        expect { bob.graveyard has mender }
        alice.activates(lich, ability = 1)
        resolveAll()
        expect { alice.life shouldBe 26 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(1, activatedAbilities(lich))
    }

    // CR 608.2h: the spell countered before the trigger resolves is read as it last existed on the Stack
    @Test
    fun aCounteredSpellStillLendsItsAbilities() = scenario {
        alice.battlefield(lich, *lands("Forest", 4))
        alice.graveyard(mender)
        bob.hand(deny)
        alice.activates(lich, target = mender)
        resolveAll()
        alice.casts(mender)
        alice.passes()
        bob.casts(deny, target = mender)
        resolve()
        expect { alice.graveyard has mender }
        resolveAll()
        assertEquals(2, activatedAbilities(lich))
        alice.activates(lich, ability = 1)
        resolveAll()
        expect { alice.life shouldBe 23 }
    }

    // CR 113.2c, 603.7c: activated for two cards, each cast lends its own card's abilities
    @Test
    fun twoCardsLendTheirAbilitiesSideBySide() = scenario(players = 3) {
        alice.battlefield(lich, *lands("Forest", 7))
        alice.library("Swamp", "Plains")
        bob.graveyard(mender)
        carol.graveyard(hoarder)
        alice.activates(lich, target = mender)
        resolveAll()
        alice.activates(lich, target = hoarder)
        resolveAll()
        alice.casts(hoarder)
        resolveAll()
        assertEquals(2, activatedAbilities(lich))
        alice.activates(lich, ability = 1)
        resolveAll()
        expect { alice.hand has "Swamp" }
        alice.casts(mender)
        resolveAll()
        assertEquals(3, activatedAbilities(lich))
        alice.activates(lich, ability = 2)
        resolveAll()
        expect { alice.life shouldBe 23 }
    }

    // CR 607.5: the abilities gained from one card are linked to each other, not to the same abilities of another card
    @Test
    fun abilitiesLentTogetherAreLinkedOnlyToEachOther() {
        val text = "{0}: Exile target card from a graveyard.\n{0}: Each opponent loses X life and you gain X life, where X is the number of creature cards exiled with this creature."
        val first = Cards.invent("Dka06b First Ghoul", "{0}", "Creature — Zombie", text, "1/1")
        val second = Cards.invent("Dka06b Second Ghoul", "{0}", "Creature — Zombie", text, "1/1")
        scenario {
            alice.battlefield(lich, "Forest", "Forest")
            alice.graveyard(first, second)
            bob.graveyard(bear)
            listOf(first, second).forEach {
                alice.activates(lich, target = it)
                resolveAll()
                alice.casts(it)
                resolveAll()
            }
            assertEquals(5, activatedAbilities(lich))
            alice.activates(lich, ability = 1, target = bear)
            resolveAll()
            expect { bob.exile has bear }
            alice.activates(lich, ability = 4)
            resolveAll()
            expect { alice.life shouldBe 20 }
            alice.activates(lich, ability = 2)
            resolveAll()
            expect { alice.life shouldBe 21 }
        }
    }

    // CR 611.2a, 603.7b: the permission and the trigger are for this turn only
    @Test
    fun aCardNotCastThisTurnCantBeCastLater() = scenario {
        libraries()
        alice.battlefield(lich, *lands("Forest", 4))
        alice.graveyard(mender)
        alice.activates(lich, target = mender)
        resolveAll()
        assertTrue(mender in castable())
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertFalse(mender in castable())
        assertEquals(1, activatedAbilities(lich))
    }

    // CR 716.3b, 400.7h: cast as its Adventure the spell has only the Adventure's characteristics, so there is no activated ability to gain; CR 716.3d, 400.7: cast from
    // exile afterwards it is another object, which the trigger isn't about
    @Test
    fun aCardCastAsAnAdventureLendsNothing() = scenario {
        alice.battlefield(lich, *lands("Forest", 4))
        alice.graveyard(errander)
        alice.activates(lich, target = errander)
        resolveAll()
        alice.casts(errander, way = CastWay(face = 1))
        resolveAll()
        expect {
            alice.life shouldBe 21
            alice.exile has errander
        }
        assertEquals(1, activatedAbilities(lich))
        alice.casts(errander)
        resolveAll()
        expect { alice.battlefield has errander }
        assertEquals(1, activatedAbilities(lich))
    }

    // ---- Kinsfolk Melee

    // CR 608.2c, 704.3: the creatures dealt lethal damage still deal theirs before any of them dies; only the creatures of the target's controller take part
    @Test
    fun theOthersStrikeBackBeforeAnyoneDies() = scenario(players = 3) {
        alice.battlefield(giant)
        alice.hand(melee)
        bob.battlefield(ogre, bear, rat)
        carol.battlefield(hawk)
        alice.casts(melee, target = ogre)
        resolveAll()
        expect {
            bob.graveyard.names.toSet() shouldBe setOf(ogre, bear, rat)
            alice.battlefield has giant
            carol.battlefield has hawk
        }
    }

    // CR 120.8: a creature with power 0 deals no damage; the others still deal theirs
    @Test
    fun aTargetWithoutPowerIsStillStruck() = scenario {
        alice.hand(melee)
        bob.battlefield(wall, bear, rat)
        alice.casts(melee, target = wall)
        resolveAll()
        expect {
            bob.battlefield has bear
            bob.battlefield has rat
            wall.view.obj?.damage shouldBe 3
        }
    }

    // CR 608.2h, 120.3d: the -1/-1 counters of the first half lower the power the second half reads
    @Test
    fun witherWeakensTheAnswer() = scenario {
        alice.hand(melee)
        bob.battlefield(blight, ogre)
        alice.casts(melee, target = blight)
        resolveAll()
        expect {
            ogre.power shouldBe 1
            blight.view.obj?.damage shouldBe 1
        }
    }

    // CR 609.3: with no other creature there nothing is dealt
    @Test
    fun aLoneCreatureHasNobodyToFight() = scenario {
        alice.hand(melee)
        bob.battlefield(ogre)
        alice.casts(melee, target = ogre)
        resolveAll()
        expect {
            bob.battlefield has ogre
            ogre.view.obj?.damage shouldBe 0
        }
    }

    // ---- Abrupt Vanishing

    // CR 603.7, 400.7, 110.2a: Bob's nonland permanents leave, Carol's creature he controls too; at the end step each returns to its owner, untapped
    @Test
    fun theVanishedReturnToTheirOwnersAtTheEndStep() = scenario(players = 3) {
        alice.battlefield(ogre)
        alice.hand(vanishing)
        bob.battlefield("Forest", idol)
        bob.battlefield(bear, tapped = true)
        carol.battlefield(hawk, rat)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(hawk), duration = Duration.Indefinitely)
        alice.casts(vanishing, target = "bob")
        resolveAll()
        expect {
            bob.battlefield.names shouldBe listOf("Forest")
            bob.exile.names.toSet() shouldBe setOf(idol, bear)
            carol.exile has hawk
            carol.battlefield has rat
            alice.battlefield has ogre
        }
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            bear.controller shouldBe bob.id
            bear.tapped shouldBe false
            idol.controller shouldBe bob.id
            hawk.controller shouldBe carol.id
        }
    }

    // ---- Jar of Watchful Eyes

    // CR 602.2b, 107.3c, 401.4: only Alice's creatures count; X is what the cost removed, so the counters put there in response stay and change nothing
    @Test
    fun theJarLooksAsDeepAsTheCountersRemoved() = scenario {
        alice.battlefield(jar, bear, hawk, *lands("Island", 3))
        alice.hand(slay, slay, slay)
        alice.library("Forest", "Swamp", "Mountain", "Plains")
        bob.battlefield(ogre)
        alice.casts(slay, target = bear)
        resolveAll()
        alice.casts(slay, target = ogre)
        resolveAll()
        expect { jar.counters(eyeball) shouldBe 2 }
        alice.activates(jar)
        expect { jar.counters(eyeball) shouldBe 0 }
        alice.casts(slay, target = hawk)
        resolve()
        resolve()
        expect { jar.counters(eyeball) shouldBe 2 }
        resolveAll()
        assertEquals(setOf<String?>("Forest", "Swamp"), offered())
        alice.chooses("Swamp")
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf("Swamp")
            alice.library.names shouldBe listOf("Mountain", "Plains", "Forest")
            jar.counters(eyeball) shouldBe 2
        }
    }

    // CR 118.5, 609.3: removing all of no counters is a cost that can be paid; nothing is looked at and nothing asked
    @Test
    fun anEmptyJarSeesNothing() = scenario {
        alice.battlefield(jar, *lands("Island", 3))
        alice.library("Forest", "Swamp")
        alice.activates(jar)
        resolveAll()
        assertNull(pending)
        expect {
            jar.tapped shouldBe true
            alice.hand.size shouldBe 0
            alice.library.names shouldBe listOf("Forest", "Swamp")
        }
    }

    // ---- Varek, Lord of the Moor

    // CR 110.2a, 400.7, 113.7a, 704.5i: whoever's they were, the destroyed cards return under Alice's control, the planeswalker with its printed loyalty; Varek, at
    // no loyalty, is already in the graveyard and stays there
    @Test
    fun theDestroyedServeAlice() = scenario(players = 3) {
        alice.battlefield(varek, counters = listOf(CounterKind.Loyalty to 6))
        alice.battlefield(hawk)
        bob.battlefield(bear)
        carol.battlefield(walker, counters = listOf(CounterKind.Loyalty to 1))
        alice.activates(varek, ability = 2, targets = listOf(hawk, bear, walker))
        resolveAll()
        expect {
            alice.graveyard.names shouldBe listOf(varek)
            hawk.controller shouldBe alice.id
            bear.controller shouldBe alice.id
            walker.controller shouldBe alice.id
            walker.counters(CounterKind.Loyalty) shouldBe 3
        }
    }

    // CR 702.12b, 111.8: an indestructible creature stays where it is, and a token is no card that could return
    @Test
    fun onlyCardsInAGraveyardReturn() = scenario {
        alice.battlefield(varek, counters = listOf(CounterKind.Loyalty to 7))
        alice.hand(muster)
        bob.battlefield(golem, bear)
        alice.casts(muster)
        resolveAll()
        alice.activates(varek, ability = 2, targets = listOf(golem, "Soldier Token", bear))
        resolveAll()
        expect {
            golem.controller shouldBe bob.id
            bear.controller shouldBe alice.id
            alice.battlefield.names.toSet() shouldBe setOf(varek, bear)
        }
    }

    // CR 114.1, 114.4: the emblem's +1/+0 is for Alice's creatures only
    @Test
    fun theEmblemSharpensAlicesCreatures() = scenario {
        alice.battlefield(varek, counters = listOf(CounterKind.Loyalty to 3))
        alice.battlefield(bear)
        bob.battlefield(ogre)
        alice.activates(varek, ability = 1)
        resolveAll()
        expect {
            bear.power shouldBe 3
            bear.toughness shouldBe 2
            ogre.power shouldBe 3
        }
    }
}
