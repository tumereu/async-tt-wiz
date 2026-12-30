package arcanum.engine.sets.reaudit

import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 49 (from an independent review of the week's fixes), played: a player who leaves while something is being decided (CR 800.4),
 * "for as long as" durations and a phased-out source (CR 702.26f), an Aura's controller phasing a creature out (CR 702.26a), several blitz abilities
 * (CR 702.152b) and a mana ability's reduced hybrid cost (CR 601.2f). The cards are invented, with real cards' oracle wording.
 */
class ReauditCr49ScenariosTest {
    private val bear = Cards.invent("Bramble Bear C49", "{1}{G}", "Creature — Bear", "", "3/3")
    private val ogre = Cards.invent("Cragside Ogre C49", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val drake = Cards.invent("Ridge Drake C49", "{3}{R}", "Creature — Drake", "", "4/4")
    private val wall = Cards.invent("Palisade Wall C49", "{1}{W}", "Creature — Wall", "Defender", "0/4")

    private fun Scenario.libraries(count: Int = 12) = players.forEach { p -> p.library(*Array(count) { "Swamp" }) }
    private fun Scenario.controllerOf(name: String): PlayerId? = view()[card(name, zone = Zone.Battlefield)]?.controller
    private fun Scenario.concedes(player: ScenarioPlayer) = perform(Input.Concede(player.id))
    private fun Scenario.phasedOut(name: String) = state.objOrThrow(card(name)).phasedOut

    // ---- 1. A player who has declared blocks leaves before the next one declares

    private val fox = Cards.invent("Slipaway Fox C49", "{1}{W}", "Creature — Fox", "Whenever this creature attacks a player and isn't blocked, you gain 2 life.", "1/1")
    private val boar = Cards.invent("Thorn Boar C49", "{1}{G}", "Creature — Boar", "Whenever this creature becomes blocked, it gets +2/+2 until end of turn.", "2/2")

    // CR 509.1h, 802.4: the Fox and the Boar were blocked by Bob's declaration, and stay blocked without his creatures
    @Test
    fun attackersStayBlockedAsTheirBlockersPlayerLeaves() = scenario(players = 3) {
        libraries()
        alice.battlefield(fox, boar, ogre)
        bob.battlefield(wall, bear)
        carol.battlefield(drake)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(fox), TargetRef.Player(bob.id)), Attack(card(boar), TargetRef.Player(bob.id)),
            Attack(card(ogre), TargetRef.Player(carol.id)))))
        allPass()
        bob.blocks(wall to fox, bear to boar)
        concedes(bob)
        carol.blocks()
        assertEquals(setOf(card(fox), card(boar)), assertNotNull(state.combat).attackers.filter { it.blocked }.map { it.id }.toSet())
        playOut()
        expect {
            alice.life shouldBe 20
            boar.power shouldBe 4
        }
    }

    // ---- 2. "Until … leaves the battlefield" returns happen at once, a decision open or not

    private val priest = Cards.invent("Gatekeeping Priest C49", "{1}{W}", "Creature — Human Cleric",
        "When this creature enters, exile target creature an opponent controls until this creature leaves the battlefield.", "2/2")
    private val verdict = Cards.invent("Kindred Verdict C49", "{5}{W}{W}", "Sorcery", "Choose a creature type. Destroy all creatures that aren't of the chosen type.")

    // CR 610.3, 800.4a: Bob's Bear is back before Carol chooses the type, so it is destroyed with the rest
    @Test
    fun whatALeavingPlayerExiledReturnsBeforeTheOpenDecisionIsAnswered() = scenario(players = 3) {
        alice.hand(priest)
        bob.battlefield(bear)
        carol.hand(verdict)
        alice.castsWithoutCosts(priest)
        playOut(bear)
        expect { bob.exile has bear }
        carol.castsWithoutCosts(verdict)
        allPass()
        decision<Decision.ChooseSubtype>()
        concedes(alice)
        expect { bob.battlefield has bear }
        assertEquals(carol.id, decision<Decision.ChooseSubtype>().player)
        carol.answers(Answer.SubtypeChoice(Subtype("Elf")))
        expect { bob.graveyard has bear }
    }

    // ---- 3. A player who leaves while each opponent chooses

    private val tithe = Cards.invent("Grim Tithe C49", "{1}{B}", "Sorcery", "Each opponent sacrifices a creature of their choice.")

    // CR 800.4a, 800.4g: Bob's creatures left with him: Carol chooses among her own
    @Test
    fun theNextPlayerChoosesTheirOwnAsTheChooserLeaves() = scenario(players = 3) {
        alice.hand(tithe)
        bob.battlefield(bear, wall, ogre)
        carol.battlefield(drake, fox)
        alice.castsWithoutCosts(tithe)
        allPass()
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        concedes(bob)
        val open = decision<Decision.ChooseObjects>()
        assertEquals(carol.id to setOf(card(drake), card(fox)), open.player to open.options.toSet())
        carol.chooses(fox)
        assertNull(pending)
        expect {
            carol.graveyard has fox
            carol.battlefield has drake
        }
    }

    // CR 800.4a: Bob's own answer goes with him, and Carol's stands, while Dave is still asked for his
    @Test
    fun theOthersAnswersStandAsAPlayerWhoAnsweredLeaves() = scenario(players = 4) {
        val dave = players[3]
        alice.hand(tithe)
        bob.battlefield(bear, wall)
        carol.battlefield(drake, fox)
        dave.battlefield(ogre, boar)
        alice.castsWithoutCosts(tithe)
        allPass()
        bob.chooses(bear)
        carol.chooses(fox)
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(dave.id, asked.player)
        concedes(bob)
        assertEquals(asked, decision<Decision.ChooseObjects>())
        dave.chooses(ogre)
        assertNull(pending)
        expect {
            carol.graveyard has fox
            carol.battlefield has drake
            dave.graveyard has ogre
            dave.battlefield has boar
        }
    }

    // ---- 4. A player who leaves while triggers are put on the Stack

    private val husk = Cards.invent("Spiteful Husk C49", "{2}{B}", "Creature — Zombie", "When this creature dies, destroy target creature.", "2/2")
    private val heat = Cards.invent("Scouring Heat C49", "{1}{R}{R}", "Sorcery", "Scouring Heat C49 deals 2 damage to each creature.")

    private fun Scenario.bothHusksDie() {
        libraries()
        alice.battlefield(husk)
        bob.battlefield(husk)
        carol.battlefield(bear, drake)
        carol.hand(heat)
        carol.castsWithoutCosts(heat)
        allPass()
        assertEquals(alice.id, decision<Decision.Targets>().player)
    }

    private fun Scenario.bobsHuskDestroysTheDrake() {
        assertEquals(bob.id, decision<Decision.Targets>().player)
        bob.answers(Answer.Targets(listOf(target(drake))))
        assertNull(pending)
        assertEquals(1, state.stack.size)
        playOut()
        expect {
            carol.graveyard has drake
            carol.battlefield has bear
        }
    }

    // CR 603.3d, 800.4d: Alice's trigger and the target she chose for it are gone; Bob's trigger gets the target he chooses
    @Test
    fun aLeavingPlayersTargetIsntUsedForAnothersTrigger() = scenario(players = 3) {
        bothHusksDie()
        alice.answers(Answer.Targets(listOf(target(bear))))
        concedes(alice)
        bobsHuskDestroysTheDrake()
    }

    @Test
    fun aPlayerWhoLeavesWhileChoosingATargetLeavesTheOthersTheirOwn() = scenario(players = 3) {
        bothHusksDie()
        concedes(alice)
        bobsHuskDestroysTheDrake()
    }

    // ---- 5. A player who leaves while combat damage is divided

    private val tusker = Cards.invent("Charging Tusker C49", "{3}{G}", "Creature — Boar", "Trample", "5/5")
    private val mammoth = Cards.invent("Trail Mammoth C49", "{4}{G}", "Creature — Elephant", "Trample", "6/6")

    private fun Scenario.divides(vararg shares: Pair<TargetRef, Int>) = answer(Answer.Division(shares.map { (t, n) -> Share(t, n) }))

    // CR 800.4e, 510.1c: nothing is left to divide, and the game goes on
    @Test
    fun theDefendingPlayerLeavesWhileTheAttackerDivides() = scenario(players = 3) {
        libraries()
        alice.battlefield(tusker)
        carol.battlefield(fox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(tusker, defender = "carol")
        allPass()
        carol.blocks(fox to tusker)
        allPass()
        assertEquals(alice.id, decision<Decision.Divide>().player)
        concedes(carol)
        assertNull(pending)
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 20 }
    }

    @Test
    fun theAttackingPlayerLeavesWhileDividing() = scenario(players = 3) {
        libraries()
        alice.battlefield(tusker)
        carol.battlefield(fox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(tusker, defender = "carol")
        allPass()
        carol.blocks(fox to tusker)
        allPass()
        decision<Decision.Divide>()
        concedes(alice)
        assertNull(pending)
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect {
            carol.life shouldBe 20
            carol.battlefield has fox
        }
    }

    // CR 510.1c: the division at another player's creatures is still Alice's to make
    @Test
    fun theOtherDivisionsAreStillMade() = scenario(players = 3) {
        libraries()
        alice.battlefield(tusker, mammoth)
        bob.battlefield(wall)
        carol.battlefield(fox)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(tusker), TargetRef.Player(carol.id)), Attack(card(mammoth), TargetRef.Player(bob.id)))))
        allPass()
        bob.blocks(wall to mammoth)
        carol.blocks(fox to tusker)
        allPass()
        decision<Decision.Divide>()
        concedes(carol)
        assertEquals(card(mammoth), decision<Decision.Divide>().source)
        divides(target(wall) to 4, TargetRef.Player(bob.id) to 2)
        assertNull(pending)
        expect {
            bob.life shouldBe 18
            bob.graveyard has wall
        }
    }

    // ---- 6. What falls to a player who left is exiled in the cleanup step

    private val theft = Cards.invent("Barrow Theft C49", "{2}{B}", "Sorcery", "Put target creature card from a graveyard onto the battlefield under your control.")
    private val borrow = Cards.invent("Borrowed Fury C49", "{2}{R}", "Sorcery", "Gain control of target creature until end of turn.")

    // CR 514.3a, 800.4c: that exile is no state-based action: nobody gets priority, and the turn ends
    @Test
    fun theExileOfALeftPlayersCreatureGivesNoPriorityInTheCleanupStep() = scenario(players = 3) {
        libraries()
        bob.graveyard(bear)
        alice.hand(theft)
        carol.hand(borrow)
        alice.castsWithoutCosts(theft, targets = listOf(bear))
        playOut()
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        carol.castsWithoutCosts(borrow, targets = listOf(bear))
        playOut()
        assertEquals(carol.id, controllerOf(bear))
        concedes(alice)
        assertEquals(carol.id, controllerOf(bear))
        advanceTo(TurnStep.End, turn = 3)
        allPass()
        expect { bob.exile has bear }
        assertEquals(4 to TurnStep.Upkeep, state.turn.number to state.turn.step)
    }

    // ---- 7. A creature stolen with an Aura phases out (this one passed before too)

    private val leash = Cards.invent("Mind Leash C49", "{3}{U}{U}", "Enchantment — Aura", "Enchant creature\nYou control enchanted creature.")
    private val fade = Cards.invent("Shared Vanishing C49", "{1}{W}", "Instant", "All permanents you control phase out.")

    // CR 702.26a, 702.26g, 502.1: it phased out under Alice, so it phases in during her untap step
    @Test
    fun aCreatureStolenWithAnAuraPhasesInDuringTheThiefsUntapStep() = scenario(players = 3) {
        libraries()
        bob.battlefield(ogre)
        alice.hand(leash, fade)
        alice.castsWithoutCosts(leash, targets = listOf(ogre))
        playOut()
        assertEquals(alice.id, controllerOf(ogre))
        alice.castsWithoutCosts(fade)
        playOut()
        assertTrue(phasedOut(ogre))
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertTrue(phasedOut(ogre))
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        assertTrue(!phasedOut(ogre) && !phasedOut(leash))
        assertEquals(alice.id, controllerOf(ogre))
    }

    // ---- 8. "For as long as this creature remains on the battlefield" and phasing

    private val adept = Cards.invent("Tidecaller Adept C49", "{1}{U}", "Creature — Merfolk",
        "When this creature enters, target land becomes an Island for as long as this creature remains on the battlefield.", "2/1")
    private val stride = Cards.invent("Vanishing Stride C49", "{U}", "Instant", "Target creature phases out.")

    private fun Scenario.isIsland() = view()[card("Mountain")]!!.characteristics!!.subtypes.any { it.name == "Island" }

    // CR 702.26f, 611.2b: it ends as the Adept phases out, and doesn't start again as it phases in
    @Test
    fun forAsLongAsItRemainsEndsAsItPhasesOut() = scenario(players = 3) {
        libraries()
        alice.hand(adept)
        bob.battlefield("Mountain")
        bob.hand(stride)
        alice.castsWithoutCosts(adept)
        playOut("Mountain")
        assertTrue(isIsland())
        bob.castsWithoutCosts(stride, targets = listOf(adept))
        playOut()
        assertTrue(!isIsland())
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        assertTrue(!phasedOut(adept))
        assertTrue(!isIsland())
    }

    // CR 611.2b: and as it leaves the battlefield
    @Test
    fun forAsLongAsItRemainsEndsAsItLeaves() = scenario(players = 3) {
        alice.hand(adept)
        bob.battlefield("Mountain")
        alice.castsWithoutCosts(adept)
        playOut("Mountain")
        assertTrue(isIsland())
        move(adept, Zone.Graveyard)
        settle()
        assertTrue(!isIsland())
    }

    // ---- 9. "It can't phase in for as long as you control this Saga"

    private val isle = Cards.invent("The Hidden Isle C49", "{2}{U}{U}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I, II — Another target nonland permanent phases out. It can't phase in for as long as you control this Saga.
        III — You gain 2 life.
    """)
    private val thread = Cards.invent("Lose the Thread C49", "{U}", "Instant", "Target enchantment phases out.")

    private fun Scenario.theIsleHides(ogre: String, turnTwo: Scenario.() -> Unit) {
        libraries()
        alice.hand(isle)
        alice.battlefield(wall)
        bob.battlefield(ogre)
        bob.hand(thread)
        alice.castsWithoutCosts(isle)
        playOut(ogre)
        assertTrue(phasedOut(ogre))
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertTrue(phasedOut(ogre))
        turnTwo()
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        assertTrue(!phasedOut(isle))
        playOut(wall)
        advanceTo(TurnStep.PrecombatMain, turn = 5)
    }

    // CR 702.26f: the hold ended as the Saga phased out, so the Ogre phases in though the Saga is back under Alice
    @Test
    fun aHoldEndsForGoodAsItsSagaPhasesOut() = scenario(players = 3) {
        theIsleHides(ogre) {
            bob.castsWithoutCosts(thread, targets = listOf(isle))
            playOut()
        }
        assertTrue(!phasedOut(ogre))
    }

    // Not a fix: with the Saga left alone the Ogre stays away
    @Test
    fun aHoldGoesOnWhileItsSagaStays() = scenario(players = 3) {
        theIsleHides(ogre) {}
        assertTrue(phasedOut(ogre))
    }

    // ---- 10. Several blitz abilities

    private val bruiser = Cards.invent("Alley Bruiser C49", "{3}{R}", "Creature — Human Warrior", """
        Blitz {1}{R} (If you cast this spell for its blitz cost, it gains haste and "When this creature dies, draw a card." Sacrifice it at the beginning of the next end step.)
        Blitz {4}
    """, "3/3")

    // CR 702.152b: only the blitz ability paid for gives its draw
    @Test
    fun onlyTheBlitzPaidForDrawsACard() = scenario(players = 3) {
        libraries()
        alice.battlefield("Mountain", "Mountain")
        alice.hand(bruiser)
        alice.casts(bruiser, way = alternativeOf(bruiser, Keyword.Blitz.Kind), paying = listOf("Mountain", "Mountain"))
        playOut()
        expect { bruiser hasKeyword Keyword.Haste }
        val hand = state.player(alice.id).hand.size
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.graveyard has bruiser }
        assertEquals(hand + 1, state.player(alice.id).hand.size)
    }

    // ---- Extra: a mana ability's reduced hybrid cost

    private val loom = Cards.invent("Twofold Loom C49", "{3}", "Artifact Creature — Golem", "{2/W}{2/U}, {T}: Add {G}{G}.", "1/1")
    private val tender = Cards.invent("Kiln Tender C49", "{1}{G}", "Creature — Human Artificer",
        "Activated abilities of creatures you control cost {2} less to activate. This effect can't reduce the mana in that cost to less than one mana.", "2/2")
    private val sprout = Cards.invent("Twin Sprout C49", "{G}{G}", "Sorcery", "You gain 4 life.")

    // CR 601.2b, 601.2f, 602.2b: whichever symbol is announced as {2} is what the reduction takes off, so a Plains or an Island pays the rest
    @Test
    fun aManaAbilitysReducedCostLeavesEitherHybridSymbol() = listOf("Plains", "Island").forEach { land ->
        scenario {
            alice.battlefield(loom, tender, land)
            alice.hand(sprout)
            alice.casts(sprout)
            playOut()
            expect { alice.life shouldBe 24 }
        }
    }

    // Activated by itself, before anything is cast (CR 605.3a)
    @Test
    fun aManaAbilitysReducedCostIsPaidFromThePoolEitherWay() = listOf("Plains", "Island").forEach { land ->
        scenario {
            alice.battlefield(loom, tender, land)
            alice.activates(loom, paying = listOf(land))
            assertNull(pending)
            assertEquals(2, state.player(alice.id).manaPool.size)
        }
    }

    // CR 118.3: one black mana pays neither {2/W} nor {2/U}
    @Test
    fun aManaAbilitysReducedCostIsntPaidWithTheWrongColour() = scenario {
        alice.battlefield(loom, tender, "Swamp")
        assertFails { alice.activates(loom, paying = listOf("Swamp")) }
    }
}
