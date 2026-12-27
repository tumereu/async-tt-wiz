package arcanum.engine.sets.kld

import arcanum.api.CardType
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.eoe.pay
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Kaladesh chunk 11 in play: X/X Constructs, copies, and damage. The invented names carry the oracle text of the chunk's cards. */
class KldChunk11TokensDamageScenariosTest {
    private val callings = Cards.invent("Foundry Callings", "{3}{U}{U}", "Enchantment", """
        Whenever you cast an instant or sorcery spell, create an X/X colorless Construct artifact creature token, where X is that spell's mana value.
        {3}{U}{U}, Exile this enchantment: Return all instant and sorcery cards from your graveyard to your hand. Activate only if you control six or more artifacts.
    """)
    private val tavira = Cards.invent("Tavira Dreshan, Sage Tinkerer", "{G}", "Legendary Creature — Human Artificer", """
        {2}{G}, {T}: Create a 1/1 colorless Servo artifact creature token.
        {4}{G}, {T}: Create an X/X colorless Construct artifact creature token, where X is the number of creatures you control.
    """, "1/2")
    private val neria = Cards.invent("Neria Voss", "{2}{R}", "Legendary Creature — Human Artificer", """
        When Neria Voss enters, create a 1/1 colorless Thopter artifact creature token with flying.
        {1}{R}: Target artifact creature gets +1/+0 until end of turn.
        {1}, Sacrifice an artifact: Target creature can't block this turn.
    """, "2/2")
    private val masterwork = Cards.invent("Mirelle's Masterwork", "{4}{U}{U}", "Sorcery", """
        Choose one or both —
        • Create a token that's a copy of target artifact.
        • Create a token that's a copy of target creature, except it's an artifact in addition to its other types.
    """)
    private val pageant = Cards.invent("Servo Pageant", "{1}{W}", "Sorcery", "Create two 1/1 colorless Servo artifact creature tokens.")
    private val siphoning = Cards.invent("Vital Siphoning", "{1}{B}{B}", "Instant",
        "Vital Siphoning deals 3 damage to target creature and you gain 3 life.")
    private val reckoning = Cards.invent("Reckoning at Noon", "{2}{R}{R}", "Instant",
        "Reckoning at Noon deals damage to any target equal to the number of cards in your hand. Discard all the cards in your hand, then draw that many cards.")
    private val riddleknot = Cards.invent("Cinderwright's Riddleknot", "{2}", "Artifact", """
        When this artifact enters, it deals 1 damage to any target.
        {2}{R}, Sacrifice this artifact: It deals 1 damage to any target.
    """)
    private val sparkweaver = Cards.invent("Heedless Sparkweaver", "{1}{R}", "Creature — Human Artificer",
        "Whenever an artifact you control enters, this creature deals 1 damage to each opponent.", "1/3")
    private val prowler = Cards.invent("Gantry Prowler", "{2}{R}", "Creature — Human Rogue",
        "Whenever this creature becomes tapped, it deals 1 damage to each opponent.", "3/2")
    private val ground = Cards.invent("Bring to Ground", "{G}", "Sorcery", """
        Choose one —
        • Bring to Ground deals 4 damage to target creature with flying.
        • Bring to Ground deals 1 damage to each creature with flying.
    """)
    private val burst = Cards.invent("Solder Burst", "{2}{R}", "Instant",
        "Solder Burst deals X damage to target creature, where X is 3 plus the number of artifacts you control.")

    private val xBlast = Cards.invent("Kld11 Rising Blast", "{X}{R}", "Sorcery", "Kld11 Rising Blast deals X damage to any target.")
    private val free = Cards.invent("Kld11 Idle Notion", "{0}", "Instant", "You gain 1 life.")
    private val colossus = Cards.invent("Kld11 Colossus", "{8}", "Creature — Giant", "", "9/9")

    private fun ScenarioPlayer.lands(land: String, count: Int) = battlefield(*Array(count) { land })
    private fun Scenario.construct() = CardRef(tokens("Construct Token").single(), "construct")
    private fun Scenario.activatable(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    // ---- Foundry Callings

    // CR 202.3e, 603.2: X counts as chosen while the spell is on the Stack, and the Construct is there before the spell resolves
    @Test
    fun callingsCountsTheXOfTheSpell() = scenario {
        alice.battlefield(callings)
        alice.lands("Mountain", 5)
        alice.hand(xBlast)
        alice.casts(xBlast, target = "bob", x = 4)
        resolve()
        expect {
            construct().power shouldBe 5
            construct().toughness shouldBe 5
            assertEquals(setOf<CardType>(CardType.Artifact, CardType.Creature), construct().types.toSet())
            bob.life shouldBe 20
        }
        resolveAll()
        expect { bob.life shouldBe 16 }
    }

    // CR 608.2h: the spell countered before the trigger resolves: its mana value as it last was on the Stack, the X chosen included
    @Test
    fun callingsUsesACounteredSpellsLastManaValue() = scenario {
        alice.battlefield(callings)
        alice.lands("Mountain", 5)
        alice.hand(xBlast)
        bob.lands("Island", 2)
        bob.hand(Plain.counterspell)
        alice.casts(xBlast, target = "bob", x = 4)
        alice.passes()
        bob.casts(Plain.counterspell, target = xBlast)
        resolveAll()
        expect {
            bob.life shouldBe 20
            alice.graveyard has xBlast
            construct().power shouldBe 5
        }
    }

    // CR 704.5f: a 0/0 Construct dies; 3 players: another player's spell makes nothing
    @Test
    fun callingsMakesAZeroZeroForAFreeSpellAndNothingForOthers() = scenario(players = 3) {
        alice.battlefield(callings)
        alice.hand(free)
        carol.lands("Mountain", 1)
        carol.hand(Plain.shock)
        alice.casts(free)
        resolveAll()
        expect {
            alice.life shouldBe 21
            tokens("Construct Token").size shouldBe 0
        }
        alice.passes()
        bob.passes()
        carol.casts(Plain.shock, target = "alice")
        resolveAll()
        expect {
            alice.life shouldBe 19
            tokens("Construct Token").size shouldBe 0
        }
    }

    // CR 602.5b, 602.2b: with six artifacts the instants and sorceries come back, the other cards and the other graveyards stay
    @Test
    fun callingsReturnsEveryInstantAndSorcery() = scenario(players = 3) {
        alice.battlefield(callings, *Array(6) { Plain.idol })
        alice.lands("Island", 5)
        alice.graveyard(Plain.shock, Plain.study, Plain.bear)
        bob.graveyard(Plain.heal)
        alice.activates(callings)
        resolveAll()
        expect {
            alice.exile has callings
            alice.hand.names.toSet() shouldBe setOf<String?>(Plain.shock, Plain.study)
            alice.graveyard has Plain.bear
            bob.graveyard has Plain.heal
        }
    }

    // CR 602.5b: five of yours and one of an opponent's aren't six
    @Test
    fun callingsNeedsSixArtifactsOfYourOwn() = scenario {
        alice.battlefield(callings, *Array(5) { Plain.idol })
        alice.lands("Island", 7)
        alice.hand(Plain.idol)
        bob.battlefield(Plain.idol)
        assertFalse(activatable(alice, callings), "five artifacts")
        alice.casts(Plain.idol)
        resolveAll()
        assertTrue(activatable(alice, callings), "six artifacts")
    }

    // ---- Tavira Dreshan

    // CR 608.2h: counted once, before the Construct is there; it doesn't grow or shrink later
    @Test
    fun taviraCountsHerCreaturesOnce() = scenario(players = 3) {
        alice.battlefield(tavira, Plain.bear)
        alice.lands("Forest", 5)
        alice.lands("Swamp", 1)
        alice.hand(Plain.doom)
        bob.battlefield(Plain.ogre)
        carol.battlefield(Plain.ogre)
        alice.activates(tavira, ability = 1, paying = listOf("Forest", "Forest#1", "Forest#2", "Forest#3", "Forest#4"))
        resolveAll()
        expect { construct().power shouldBe 2; construct().toughness shouldBe 2 }
        alice.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect { construct().power shouldBe 2; construct().toughness shouldBe 2 }
    }

    // ---- Neria Voss

    // CR 603.6a, 602.2b, 509.1b: the Thopter is pumped, then sacrificed to stop a blocker
    @Test
    fun neriaPumpsAndSacrificesHerThopter() = scenario {
        alice.battlefield(Plain.ogre)
        alice.lands("Mountain", 6)
        alice.hand(neria)
        bob.battlefield(Plain.bear)
        alice.casts(neria)
        resolveAll()
        val thopter = CardRef(tokens("Thopter Token").single(), "thopter")
        expect { thopter hasKeyword Keyword.Flying.kind }
        alice.activates(neria, ability = 0)
        assertEquals(1, decision<Decision.Targets>().options.size, "only the Thopter is an artifact creature")
        targets("Thopter Token")
        pay()
        resolveAll()
        expect { thopter.power shouldBe 2; thopter.toughness shouldBe 1 }
        alice.activates(neria, ability = 1, target = Plain.bear)
        resolveAll()
        expect { tokens("Thopter Token").size shouldBe 0 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.ogre)
        allPass()
        assertFails { bob.blocks(Plain.bear to Plain.ogre) }
    }

    // ---- Mirelle's Masterwork

    // CR 700.2d, 707.2, 707.9b: both modes; the creature's copy stays a creature and is an artifact too
    @Test
    fun masterworkCopiesAnArtifactAndACreature() = scenario {
        alice.battlefield(Plain.idol)
        alice.lands("Island", 6)
        alice.hand(masterwork)
        bob.battlefield(Plain.bear)
        alice.casts(masterwork, targets = listOf(Plain.idol, Plain.bear), modes = listOf(0, 1))
        resolveAll()
        expect {
            assertEquals(listOf<CardType>(CardType.Artifact), CardRef(tokens(Plain.idol).single(), "idol").types)
            val bear = CardRef(tokens(Plain.bear).single(), "bear")
            assertEquals(setOf<CardType>(CardType.Artifact, CardType.Creature), bear.types.toSet())
            bear.power shouldBe 2
            bear.controller shouldBe alice.id
            card(Plain.bear).let { assertEquals(listOf<CardType>(CardType.Creature), it.types, "the original is unchanged") }
        }
    }

    // CR 608.2b: one of the two targets gone: the other mode still happens
    @Test
    fun masterworkStillCopiesTheTargetThatIsLeft() = scenario {
        alice.battlefield(Plain.idol)
        alice.lands("Island", 6)
        alice.hand(masterwork)
        bob.battlefield(Plain.bear)
        bob.lands("Swamp", 1)
        bob.hand(Plain.doom)
        alice.casts(masterwork, targets = listOf(Plain.idol, Plain.bear), modes = listOf(0, 1))
        alice.passes()
        bob.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect {
            tokens(Plain.idol).size shouldBe 1
            tokens(Plain.bear).size shouldBe 0
        }
    }

    // ---- Damage

    @Test
    fun siphoningDamagesAndGains() = scenario {
        alice.lands("Swamp", 3)
        alice.hand(siphoning)
        bob.battlefield(Plain.ogre)
        alice.casts(siphoning, target = Plain.ogre)
        resolveAll()
        expect {
            bob.graveyard has Plain.ogre
            alice.life shouldBe 23
        }
    }

    // CR 608.2b: its only target gone, the spell doesn't resolve and no life is gained
    @Test
    fun siphoningWithoutItsTargetGainsNothing() = scenario {
        alice.lands("Swamp", 3)
        alice.hand(siphoning)
        bob.battlefield(Plain.ogre)
        bob.lands("Swamp", 1)
        bob.hand(Plain.doom)
        alice.casts(siphoning, target = Plain.ogre)
        alice.passes()
        bob.casts(Plain.doom, target = Plain.ogre)
        resolveAll()
        expect { alice.life shouldBe 20 }
    }

    // CR 608.2c, 701.9a: the damage counts the hand before the discard (the spell itself is on the Stack), all of it is discarded, as many drawn
    @Test
    fun reckoningDiscardsTheWholeHandAndDrawsAsMany() = scenario {
        alice.lands("Mountain", 4)
        alice.hand(reckoning, Plain.bear, Plain.ogre, Plain.elf)
        alice.library("Plains", "Island", "Swamp", "Forest")
        alice.casts(reckoning, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 17
            alice.hand.names shouldBe listOf<String?>("Plains", "Island", "Swamp")
            alice.graveyard.size shouldBe 4
        }
    }

    // CR 120.8: with an empty hand no damage, no discard and no draw
    @Test
    fun reckoningWithAnEmptyHandDoesNothing() = scenario {
        alice.lands("Mountain", 4)
        alice.hand(reckoning)
        alice.library("Plains")
        alice.casts(reckoning, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 20
            alice.hand.size shouldBe 0
        }
    }

    // CR 608.2h, 113.7a: the sacrificed artifact still deals the damage; 3 players: any of them may be the target
    @Test
    fun riddleknotDealsDamageAfterItsSacrifice() = scenario(players = 3) {
        alice.battlefield(riddleknot)
        alice.lands("Mountain", 3)
        val artifact = card(riddleknot)
        alice.activates(riddleknot, target = "carol")
        expect { alice.graveyard has riddleknot }
        resolveAll()
        expect {
            carol.life shouldBe 19
            bob.life shouldBe 20
            log mentions "$artifact dealt 1 damage" // the artifact as it was on the battlefield, not the card in the graveyard
        }
    }

    // CR 603.2c: two Servos entering together are two triggers, each for every opponent
    @Test
    fun sparkweaverSeesEachServo() = scenario(players = 3) {
        alice.battlefield(sparkweaver)
        alice.lands("Plains", 2)
        alice.hand(pageant)
        alice.casts(pageant)
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // CR 508.1f, 603.2e: attacking taps it; both opponents are dealt damage, whoever is attacked
    @Test
    fun prowlerPingsEachOpponentAsItAttacks() = scenario(players = 3) {
        alice.battlefield(prowler)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(prowler, defender = "bob")
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
    }

    // CR 700.2a: the second mode has no target and hits every flyer, yours too; creatures without flying aren't damaged
    @Test
    fun bringToGroundHitsEachFlyer() = scenario(players = 3) {
        alice.battlefield(Plain.flyer)
        alice.lands("Forest", 1)
        alice.hand(ground)
        bob.battlefield(Plain.dragon)
        carol.battlefield(Plain.flyer, Plain.bear)
        alice.casts(ground, modes = listOf(1))
        resolveAll()
        expect {
            card(Plain.flyer, 0).view.obj?.damage shouldBe 1
            card(Plain.flyer, 1).view.obj?.damage shouldBe 1
            Plain.dragon.view.obj?.damage shouldBe 1
            Plain.bear.view.obj?.damage shouldBe 0
        }
    }

    // CR 608.2h: only your artifacts count, as it resolves: 3 + 2 (one of three is gone by then)
    @Test
    fun burstCountsYourArtifactsAsItResolves() = scenario {
        alice.battlefield(Plain.idol, Plain.idol, Plain.golem)
        alice.lands("Mountain", 3)
        alice.hand(burst)
        bob.battlefield(colossus, Plain.idol)
        bob.lands("Swamp", 1)
        bob.hand(Plain.doom)
        alice.casts(burst, target = colossus)
        alice.passes()
        bob.casts(Plain.doom, target = Plain.golem)
        resolveAll()
        expect { colossus.view.obj?.damage shouldBe 5 }
    }
}
