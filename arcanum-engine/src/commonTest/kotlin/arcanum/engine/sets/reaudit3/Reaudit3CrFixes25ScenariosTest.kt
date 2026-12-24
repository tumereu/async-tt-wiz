package arcanum.engine.sets.reaudit3

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 3 batch 25 (push 2026-12-22): who puts the counters of a blight and when a player can blight (CR 701.68),
 * healing and damage from a source with deathtouch (701.69a, 704.5h), another creature's deathtouch damage counted for trample (702.2c), an Aura with
 * several enchant abilities (702.5c) and a land with flash (702.8a), played; each scenario fails before its fix unless its comment says otherwise.
 * The cards are invented, with real cards' wordings.
 */
class Reaudit3CrFixes25ScenariosTest {
    private val m1m1 = CounterKind.PowerToughness(-1, -1)
    private val bear = Cards.invent("Hollow Bear C25", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Gravel Ogre C25", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val elf = Cards.invent("Glade Elf C25", "{G}", "Creature — Elf", "", "1/1")

    // ---- 1. The player who blights puts the counters (CR 701.68a)

    private val exalter = Cards.invent("Grovewatch Exalter C25", "{2}{B}{G}", "Creature — Elf Noble",
        "Whenever this creature or another Elf you control enters, each opponent blights 1. (They each put a -1/-1 counter on a creature they control.)", "4/4")
    private val ledger = Cards.invent("Twofold Ledger C25", "{2}{G}", "Enchantment",
        "If you would put one or more counters on a permanent or player, put twice that many of each of those kinds of counters on that permanent or player instead.")
    private val miser = Cards.invent("Counting Miser C25", "{2}{B}", "Enchantment",
        "If an opponent would put one or more counters on a permanent or player, they put half that many of each of those kinds of counters on that permanent or player instead, rounded down.")

    // CR 701.68a: Alice's "if you would put" doesn't double what Bob puts by blighting, and Carol's doubles what Carol puts
    @Test
    fun aBlightingOpponentPutsTheCounters() = scenario(players = 3) {
        alice.battlefield(exalter, ledger)
        alice.hand(elf)
        bob.battlefield(bear)
        carol.battlefield(ogre, ledger)
        alice.castsWithoutCosts(elf)
        playOut()
        expect {
            bear.counters(m1m1) shouldBe 1
            ogre.counters(m1m1) shouldBe 2
        }
    }

    // CR 701.68a: "if an opponent would put" is about the opponent who blights: half of one, rounded down, is none
    @Test
    fun anOpponentsBlightIsHalved() = scenario(players = 3) {
        alice.battlefield(exalter, miser)
        alice.hand(elf)
        bob.battlefield(bear)
        carol.battlefield(ogre)
        alice.castsWithoutCosts(elf)
        playOut()
        expect {
            bear.counters(m1m1) shouldBe 0
            ogre.counters(m1m1) shouldBe 0
        }
    }

    // ---- 2. A creature the counters can't be put on can't be blighted (CR 701.68b, 614.17b)

    private val sylph = Cards.invent("Thornwarden Sylph C25", "{1}{G}", "Creature — Faerie", "Creatures you control can't have -1/-1 counters put on them.", "1/2")
    private val shackle = Cards.invent("Hoarfrost Shackle C25", "{1}{U}", "Enchantment — Aura",
        "Enchant creature\nEnchanted creature can't become untapped and can't have counters put on it.")
    private val jab = Cards.invent("Cinder Jab C25", "{R}", "Sorcery", """
        As an additional cost to cast this spell, you may blight 1. (You may put a -1/-1 counter on a creature you control.)
        Cinder Jab C25 deals 2 damage to target creature. It deals 4 damage to that creature instead if this spell's additional cost was paid.
    """)
    private val granny = Cards.invent("Mudcrust Granny C25", "{2}{R}{R}", "Creature — Goblin Warrior",
        "When this creature enters, you may blight 2. If you do, create two 1/1 black and red Goblin creature tokens. (To blight 2, put two -1/-1 counters on a creature you control.)",
        "4/3")
    private val hurler = Cards.invent("Bramble Hurler C25", "{2}{R}", "Creature — Goblin Warrior",
        "{1}{R}, {T}, Blight 1: This creature deals 2 damage to each opponent. (To blight 1, put a -1/-1 counter on a creature you control.)", "3/3")
    private val brewer = Cards.invent("Bitter Brewer C25", "{2}{B}", "Creature — Human Warlock", "Put a -1/-1 counter on this creature: You gain 1 life.", "2/2")

    private fun Scenario.activations(source: String) = Engine.options(state, alice.id).count { it is Input.Activate && it.source == card(source) }

    // CR 701.68b, 118.3: the optional additional cost can't be paid
    @Test
    fun aProtectedCreatureCantPayForTheSpell() = scenario {
        alice.battlefield("Mountain", sylph)
        alice.hand(jab)
        bob.battlefield(ogre)
        alice.casts(jab, target = ogre)
        assertFalse(decision<Decision.May>().payable)
    }

    // CR 701.68b, 118.12: the choice can't be made on resolution: no tokens
    @Test
    fun aProtectedCreatureCantBeBlightedOnResolution() = scenario(players = 3) {
        alice.battlefield(sylph)
        alice.hand(granny)
        alice.castsWithoutCosts(granny)
        playOut(granny)
        assertEquals(null, pending)
        expect { granny.counters(m1m1) shouldBe 0 }
        assertTrue(state.battlefield.none { state.objOrThrow(it).isToken }, "no tokens")
    }

    // CR 701.68b, 602.2b, 118.3: nor for an activated ability; without the Sylph it can be activated
    @Test
    fun aProtectedCreatureCantPayForAnAbility() {
        scenario {
            alice.battlefield("Mountain", "Mountain", hurler, sylph, brewer)
            assertEquals(0, activations(hurler))
            assertEquals(0, activations(brewer))
        }
        scenario {
            alice.battlefield("Mountain", "Mountain", hurler, brewer)
            assertEquals(1, activations(hurler))
            assertEquals(1, activations(brewer))
        }
    }

    // CR 701.68a, 608.2d: only the creature that can get the counters is chosen among, by each player for their own creatures
    @Test
    fun onlyCreaturesThatCanGetTheCountersAreBlighted() = scenario(players = 3) {
        alice.battlefield(exalter)
        alice.hand(elf)
        bob.battlefield(ogre, shackle, bear)
        attach(shackle, to = ogre)
        carol.battlefield(sylph)
        alice.castsWithoutCosts(elf)
        playOut()
        expect {
            bear.counters(m1m1) shouldBe 1
            ogre.counters(m1m1) shouldBe 0
            sylph.counters(m1m1) shouldBe 0
        }
    }

    // ---- 4. Healing removes marked damage only (CR 701.69a, 704.5h)

    private val wanderer = Cards.invent("Mending Wanderer C25", "{2}{G}", "Creature — Badger",
        "If damage would be dealt to this creature, instead that damage is dealt, but all other damage already dealt to it is healed.", "3/4")
    private val adder = Cards.invent("Venom Adder C25", "{B}", "Creature — Snake", "Deathtouch", "1/1")
    private val asp = Cards.invent("Harmless Asp C25", "{B}", "Creature — Snake", "", "1/1")
    private val flame = Cards.invent("Fang and Flame C25", "{1}{B}{R}", "Sorcery", """
        Choose one or both —
        • Target creature you control deals damage equal to its power to target creature you don't control.
        • Fang and Flame C25 deals 2 damage to target creature.
    """.trimIndent())

    // CR 704.5h: dealt damage by a source with deathtouch since the last check, healed or not
    @Test
    fun healingDoesntUndoDeathtouch() = scenario {
        alice.battlefield(wanderer)
        bob.battlefield(adder, "Swamp", "Mountain", "Mountain")
        bob.hand(flame)
        turn(active = bob)
        bob.casts(flame, modes = listOf(0, 1), targets = listOf(adder, wanderer, wanderer))
        playOut()
        expect { alice.graveyard has wanderer }
    }

    // CR 701.69a: without deathtouch the first damage is healed and the second marked (it was before too)
    @Test
    fun healingRemovesTheEarlierDamage() = scenario {
        alice.battlefield(wanderer)
        bob.battlefield(asp, "Swamp", "Mountain", "Mountain")
        bob.hand(flame)
        turn(active = bob)
        bob.casts(flame, modes = listOf(0, 1), targets = listOf(asp, wanderer, wanderer))
        playOut()
        expect { alice.battlefield has wanderer }
        assertEquals(2, state.objOrThrow(card(wanderer)).damage)
    }

    // ---- 7. Another creature's deathtouch damage is lethal for trample (CR 702.2c, 702.19b, 510.1e)

    private val warden = Cards.invent("Gate Warden C25", "{3}{W}", "Creature — Giant Soldier", "This creature can block any number of creatures.", "1/6")
    private val rat = Cards.invent("Fen Rat C25", "{B}", "Creature — Rat", "Deathtouch", "2/2")
    private val rhino = Cards.invent("Rampaging Rhino C25", "{3}{G}{G}", "Creature — Rhino", "Trample", "5/5")

    /** Alice attacks with [attackers]; Bob makes [blocks]; to the first damage decision. */
    private fun Scenario.fight(attackers: List<String>, blocks: List<Pair<String, String>>) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(*attackers.toTypedArray())
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(*blocks.toTypedArray())
        allPass()
    }

    private fun Scenario.rhinoTramplesOver() {
        val d = decision<Decision.Divide>()
        assertEquals(card(rhino), d.source)
        assertEquals(listOf(Share(target(warden), 0)), d.lethal)
        answer(Answer.Division(listOf(Share(TargetRef.Player(bob.id), 5))))
        while (pending is Decision.Divide) divideAsSuggested()
        expect {
            bob.life shouldBe 15
            bob.graveyard has warden
        }
    }

    // CR 702.2c, 702.19b: the Adder's 1 damage is lethal, so all the Rhino's may go to Bob, in whichever order they were declared
    @Test
    fun anotherAttackersDeathtouchDamageIsLethal() {
        listOf(listOf(adder, rhino), listOf(rhino, adder)).forEach { attackers ->
            scenario {
                alice.battlefield(adder, rhino)
                bob.battlefield(warden)
                fight(attackers, listOf(warden to adder, warden to rhino))
                rhinoTramplesOver()
            }
        }
    }

    // CR 510.1e: the creature with trample is asked after the one whose division its lethal damage depends on
    @Test
    fun theTramplerIsAskedAfterADividedAssignment() = scenario {
        alice.battlefield(rat, rhino)
        bob.battlefield(warden, bear)
        fight(listOf(rhino, rat), listOf(warden to rhino, warden to rat, bear to rat))
        val first = decision<Decision.Divide>()
        assertEquals(card(rat), first.source)
        answer(Answer.Division(listOf(Share(target(warden), 1), Share(target(bear), 1))))
        rhinoTramplesOver()
    }

    // CR 702.19b: the other attacker without deathtouch leaves 5 of the Warden's 6 toughness, all the Rhino has (it did before too)
    @Test
    fun withoutDeathtouchTheAmountCounts() = scenario {
        alice.battlefield(asp, rhino)
        bob.battlefield(warden)
        fight(listOf(rhino, asp), listOf(warden to asp, warden to rhino))
        while (pending is Decision.Divide) divideAsSuggested()
        expect {
            bob.life shouldBe 20
            bob.graveyard has warden
        }
    }

    // ---- 8. An Aura with several enchant abilities (CR 702.5c)

    private val fetters = Cards.invent("Twin Fetters C25", "{W}", "Enchantment — Aura", """
        Enchant creature
        Enchant artifact
        Enchanted creature can't attack or block.
    """)
    private val golem = Cards.invent("Clay Golem C25", "{3}", "Artifact Creature — Golem", "", "3/3")
    private val trinket = Cards.invent("Clay Trinket C25", "{1}", "Artifact", "")

    // CR 702.5c, 303.4a: the target must meet all of them
    @Test
    fun theTargetMeetsEveryEnchantAbility() = scenario(players = 3) {
        alice.battlefield("Plains")
        alice.hand(fetters)
        bob.battlefield(bear, trinket)
        carol.battlefield(golem)
        perform(Input.Cast(alice.id, card(fetters)))
        assertEquals(listOf(target(golem)), decision<Decision.Targets>().options)
        answer(Answer.Targets(listOf(target(golem))))
        if (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        playOut()
        assertEquals<TargetRef?>(target(golem), state.objOrThrow(card(fetters)).attachedTo)
    }

    // ---- 12. A land with flash (CR 702.8a, 305.2, 305.3)

    private val sage = Cards.invent("Grovewarden Sage C25", "{2}{G}{U}", "Creature — Human Wizard", "Each creature card in your hand has flash.", "3/4")
    private val dryad = Cards.invent("Thicket Dryad C25", null, "Land Creature — Forest Dryad", "", "1/1")
    private val glen = Cards.invent("Sudden Glen C25", null, "Land", "Flash\n{T}: Add {G}.")
    private val jolt = Cards.invent("Crackling Jolt C25", "{R}", "Instant", "Crackling Jolt C25 deals 2 damage to any target.")
    private val climber = Cards.inventFaces("ModalDoubleFaced",
        face("Canopy Climber C25", "{1}{G}", "Creature — Elf Scout", "", "2/2", null, null),
        face("Canopy Clearing C25", null, "Land", "{T}: Add {G}.", null, null, null))
    private val scout = Cards.inventFaces("ModalDoubleFaced",
        face("Ravine Scout C25", "{1}{G}", "Creature — Elf Scout", "", "2/2", null, null),
        face("Ravine Hideout C25", null, "Land", "Flash\n{T}: Add {G}.", null, null, null))

    private fun Scenario.landsPlayable(player: ScenarioPlayer): Set<Pair<String?, Int>> =
        Engine.options(state, player.id).filterIsInstance<Input.PlayLand>().map { state.objOrThrow(it.card).definition.faces[0].name to it.face }.toSet()

    // CR 702.8a: any time its owner could cast an instant: in their upkeep, one land a turn (305.2)
    @Test
    fun aLandWithFlashIsPlayedInYourUpkeep() = scenario {
        alice.battlefield(sage)
        alice.hand(dryad, glen, "Forest")
        turn(step = TurnStep.Upkeep)
        assertEquals(setOf<Pair<String?, Int>>(dryad to 0, glen to 0), landsPlayable(alice))
        assertFailsWith<IllegalArgumentException> { alice.plays("Forest") }
        alice.plays(dryad)
        expect { alice.battlefield has dryad }
        assertEquals(emptySet(), landsPlayable(alice))
        assertFailsWith<IllegalArgumentException> { alice.plays(glen) }
    }

    // CR 702.8a: with a spell on the Stack, which stays there
    @Test
    fun aLandWithFlashIsPlayedOverASpell() = scenario {
        alice.battlefield("Mountain")
        alice.hand(glen, jolt)
        alice.casts(jolt, target = "bob")
        alice.plays(glen)
        expect { alice.battlefield has glen }
        assertEquals(1, state.stack.size)
        playOut()
        expect { bob.life shouldBe 18 }
    }

    // CR 305.3: never in another player's turn (it couldn't before either)
    @Test
    fun aLandWithFlashIsntPlayedInAnotherTurn() = scenario(players = 3) {
        alice.battlefield(sage)
        alice.hand(dryad, glen)
        turn(number = 2, active = bob, step = TurnStep.Upkeep, priority = alice)
        assertEquals(emptySet(), landsPlayable(alice))
        assertFailsWith<IllegalArgumentException> { alice.plays(glen) }
    }

    // CR 712.8c: the face played has the flash or not: a creature card's land back isn't a creature card
    @Test
    fun aLandFaceHasItsOwnFlash() = scenario {
        alice.battlefield(sage)
        alice.hand(climber, scout)
        turn(step = TurnStep.Upkeep)
        assertEquals(setOf<Pair<String?, Int>>("Ravine Scout C25" to 1), landsPlayable(alice))
        alice.plays(scout, face = 1)
        assertEquals(1, state.battlefield.count { id -> view()[id]?.characteristics?.name == "Ravine Hideout C25" })
    }
}
