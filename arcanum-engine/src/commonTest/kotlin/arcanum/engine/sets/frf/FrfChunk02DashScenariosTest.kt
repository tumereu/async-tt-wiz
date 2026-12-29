package arcanum.engine.sets.frf

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** FRF chunk 02: the creatures with dash (CR 702.109) and what they do as they attack. */
class FrfChunk02DashScenariosTest {
    private val dashText = "(You may cast this spell for its dash cost. If you do, it gains haste, and it's returned from the battlefield to its owner's hand at the beginning of the next end step.)"
    private val rider = Cards.invent("Emberwake Rider", "{4}{R}", "Creature — Human Warrior",
        "Whenever this creature attacks, create a token that's a copy of another target attacking creature and that's tapped and attacking. Exile the token at end of combat.\n" +
            "Dash {2}{R}{R} $dashText", "3/3")
    private val vanguard = Cards.invent("Vanguard of the Dunes", "{3}{B}", "Creature — Orc Warrior", "Dash {2}{B} $dashText", "3/3")
    private val shinslicer = Cards.invent("Goblin Shinslicer", "{3}{R}", "Creature — Goblin Berserker",
        "Whenever this creature attacks, target creature can't block this turn.\nDash {2}{R} $dashText", "3/2")
    private val kolvaan = Cards.invent("Kolvaan, the Tempest's Rage", "{3}{B}{R}", "Legendary Creature — Dragon",
        "Flying\nWhenever a Dragon you control attacks, creatures you control get +1/+0 until end of turn.\nDash {3}{B}{R} $dashText", "4/5")
    private val scout = Cards.invent("Dustplain Scout", "{R}{R}", "Creature — Goblin Scout", "Dash {1}{R} $dashText", "3/1")
    private val shadowlance = Cards.invent("Dustplain Shadowlance", "{B}", "Creature — Human Warrior",
        "Whenever this creature attacks, each opponent loses 1 life.\nDash {1}{B} $dashText", "1/1")
    private val warleader = Cards.invent("Dustplain Warleader", "{2}{B}", "Creature — Human Warrior",
        "Whenever this creature attacks, create a 2/1 black Warrior creature token.\nDash {3}{B} $dashText", "3/2")
    private val gatebreaker = Cards.invent("Gatebreaker Orc", "{3}{R}", "Creature — Orc Rogue",
        "Whenever this creature attacks, you may discard a card. If you do, draw a card.\nDash {2}{R} $dashText", "4/2")

    /** Its own enters and attack triggers tell a token put onto the battlefield attacking from a creature declared as an attacker. */
    private val herald = Cards.invent("Frf02 Dune Herald", "{2}{W}", "Creature — Human Soldier",
        "When this creature enters, you gain 1 life.\nWhenever this creature attacks, you gain 10 life.", "2/2")

    /** Each dash creature with the lands its dash cost needs and those its mana cost needs. */
    private class Plan(val name: String, val dash: List<String>, val mana: List<String>)
    private fun lands(vararg counts: Pair<String, Int>): List<String> = counts.flatMap { (land, n) -> List(n) { land } }
    private val plans = listOf(
        Plan(rider, lands("Mountain" to 4), lands("Mountain" to 5)),
        Plan(vanguard, lands("Swamp" to 3), lands("Swamp" to 4)),
        Plan(shinslicer, lands("Mountain" to 3), lands("Mountain" to 4)),
        Plan(kolvaan, lands("Swamp" to 1, "Mountain" to 4), lands("Swamp" to 1, "Mountain" to 4)),
        Plan(scout, lands("Mountain" to 2), lands("Mountain" to 2)),
        Plan(shadowlance, lands("Swamp" to 2), lands("Swamp" to 1)),
        Plan(warleader, lands("Swamp" to 4), lands("Swamp" to 3)),
        Plan(gatebreaker, lands("Mountain" to 3), lands("Mountain" to 4)),
    )

    private fun Scenario.dash(name: String) = alternativeOf(name, Keyword.Dash.Kind)
    private fun Scenario.ref(id: arcanum.engine.state.ObjectId) = CardRef(id, "token")

    // ---- Dash

    // CR 702.109a, 702.10b, 603.7b: it attacks the turn it was dashed, and goes back to its owner's hand at the beginning of that turn's end step
    @Test
    fun aDashedCreatureAttacksAtOnceAndReturnsToHand() {
        for (plan in plans) scenario {
            alice.battlefield(*plan.dash.toTypedArray())
            alice.hand(plan.name)
            alice.casts(plan.name, way = dash(plan.name))
            resolveAll()
            expect { plan.name hasKeyword Keyword.Haste.kind }
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(plan.name)
            playOut(plan.name)
            advanceTo(TurnStep.EndOfCombat)
            playOut()
            expect { assertTrue(bob.life < 20, plan.name) }
            advanceTo(TurnStep.End)
            resolveAll()
            expect { plan.name.zone shouldBe Zone.Hand }
        }
    }

    // CR 702.109a: cast for its mana cost it has no haste and stays
    @Test
    fun castForItsManaCostItStaysWithoutHaste() {
        for (plan in plans) scenario {
            alice.battlefield(*plan.mana.toTypedArray())
            alice.hand(plan.name)
            alice.casts(plan.name)
            resolveAll()
            expect { plan.name lacksKeyword Keyword.Haste.kind }
            advanceTo(TurnStep.End)
            resolveAll()
            expect { plan.name.zone shouldBe Zone.Battlefield }
        }
    }

    // ---- Emberwake Rider

    // CR 508.4 (Alice chooses whom the token attacks, not necessarily whom the creature it copies attacks), 508.3a (the token wasn't declared as an attacker: its
    // attack trigger doesn't trigger), 707.5 (its enters trigger does), 707.2 (no counters), 511.2, 603.7b
    @Test
    fun theCopyAttacksAnotherPlayerAndIsExiledAtEndOfCombat() = scenario(players = 3) {
        alice.battlefield(rider)
        alice.battlefield(herald, counters = listOf(Plain.p1p1 to 1))
        alice.battlefield(Plain.bear)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(rider), TargetRef.Player(bob.id)), Attack(card(herald), TargetRef.Player(bob.id)))))
        playOut(herald) // CR 603.3b: the Herald's own trigger too
        val asked = decision<Decision.Targets>()
        assertEquals(alice.id, asked.player)
        assertEquals(setOf<TargetRef>(TargetRef.Player(bob.id), TargetRef.Player(carol.id)), asked.options.toSet())
        targets("carol")
        resolveAll()
        val token = tokens(herald).single()
        expect {
            ref(token).tapped shouldBe true
            ref(token).power shouldBe 2
            alice.life shouldBe 31
        }
        advanceTo(TurnStep.EndOfCombat)
        resolveAll()
        assertEquals(emptyList(), tokens(herald))
        expect {
            bob.life shouldBe 14
            carol.life shouldBe 18
            rider.zone shouldBe Zone.Battlefield
        }
    }

    // CR 603.3d: with no other attacking creature the ability has no target and does nothing
    @Test
    fun attackingAloneItMakesNothing() = scenario {
        alice.battlefield(rider, Plain.bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(rider)
        assertTrue(state.stack.isEmpty() && pending == null)
        assertEquals(emptyList(), tokens(Plain.bear))
    }

    // CR 608.2b: the creature it would copy is gone, so no token
    @Test
    fun theTargetGoneNoTokenIsMade() = scenario {
        alice.battlefield(rider, Plain.bear)
        bob.battlefield("Mountain")
        bob.hand(Plain.shock)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(rider, Plain.bear)
        if (pending is Decision.Targets) targets(Plain.bear)
        alice.passes()
        bob.casts(Plain.shock, target = Plain.bear)
        resolveAll()
        expect { Plain.bear.zone shouldBe Zone.Graveyard }
        assertEquals(emptyList(), tokens(Plain.bear))
    }

    // CR 603.7d: the delayed trigger doesn't need the Rider any more; CR 702.109a, 707.2: that the copied creature's dash cost was paid isn't copied, so
    // the token has no haste
    @Test
    fun aCopyOfADashedCreatureIsExiledThoughTheRiderDied() = scenario {
        alice.battlefield(rider, "Mountain", "Mountain")
        bob.battlefield("Swamp")
        alice.hand(scout)
        bob.hand(Plain.doom)
        alice.casts(scout, way = dash(scout))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(rider, scout)
        if (pending is Decision.Targets) targets(scout)
        resolve()
        val token = tokens(scout).single()
        expect {
            card(scout) hasKeyword Keyword.Haste.kind
            ref(token) lacksKeyword Keyword.Haste.kind
        }
        alice.passes()
        bob.casts(Plain.doom, target = rider)
        resolveAll()
        expect { rider.zone shouldBe Zone.Graveyard }
        assertEquals(listOf(token), tokens(scout))
        advanceTo(TurnStep.EndOfCombat)
        resolveAll()
        assertEquals(emptyList(), tokens(scout))
        expect { bob.life shouldBe 14 }
    }

    // ---- The others

    // CR 509.1b, 514.2: the target can't block, another creature can
    @Test
    fun theShinslicersTargetCantBlock() = scenario(players = 3) {
        alice.battlefield(shinslicer)
        bob.battlefield(Plain.bear, Plain.turtle)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(shinslicer, defender = "bob")
        targets(Plain.turtle)
        resolveAll()
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(Plain.turtle to shinslicer) }
        bob.blocks(Plain.bear to shinslicer)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 20 }
    }

    // CR 508.3a: each Dragon of yours that attacks triggers it; CR 611.2c: every creature you control gets +1/+0, one that isn't attacking too, only yours
    @Test
    fun eachAttackingDragonOfYoursPumpsYourCreatures() = scenario(players = 3) {
        alice.battlefield(kolvaan, Plain.dragon, Plain.bear)
        bob.battlefield(Plain.ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(kolvaan, Plain.dragon, defender = "carol")
        playOut()
        expect {
            kolvaan.power shouldBe 6
            Plain.dragon.power shouldBe 6
            Plain.bear.power shouldBe 4
            Plain.bear.toughness shouldBe 2
            Plain.ogre.power shouldBe 3
        }
    }

    // CR 109.5: another creature of yours or another player's Dragon attacking does nothing
    @Test
    fun otherAttackersDontPump() = scenario(players = 3) {
        alice.battlefield(kolvaan, Plain.bear)
        bob.battlefield(Plain.dragon)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(Plain.dragon, defender = "carol")
        assertTrue(state.stack.isEmpty())
        expect { Plain.bear.power shouldBe 2 }
    }

    // CR 102.3: each opponent, not only the one attacked
    @Test
    fun theShadowlanceDrainsEachOpponent() = scenario(players = 3) {
        alice.battlefield(shadowlance)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(shadowlance, defender = "bob")
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
    }

    // CR 111.3, 508.4: the Warrior enters untapped and isn't attacking; it stays when the Warleader goes back to hand
    @Test
    fun theWarleadersWarriorStays() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(warleader)
        alice.casts(warleader, way = dash(warleader))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(warleader)
        resolveAll()
        val warrior = tokens("Warrior Token").single()
        expect {
            ref(warrior).tapped shouldBe false
            ref(warrior).power shouldBe 2
            ref(warrior).toughness shouldBe 1
        }
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            bob.life shouldBe 17
            warleader.zone shouldBe Zone.Hand
        }
        assertEquals(listOf(warrior), tokens("Warrior Token"))
    }
}
