package arcanum.engine.sets.ths

import arcanum.api.Ability
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.ths.ThsPlain.behemoth
import arcanum.engine.sets.ths.ThsPlain.calf
import arcanum.engine.sets.ths.ThsPlain.ogre
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * THS fixes 2: "Creatures don't untap during their controllers' next untap steps." is a rule about whatever is a creature then (CR 611.2c), a group the
 * text fixes ("those creatures", "each attacking creature") isn't; and a keyword's delayed trigger says what it does (CR 603.7a).
 */
class ThsFixes2ScenariosTest {
    private val winter = Cards.invent("Long Winter of Skola", "{2}{U}", "Sorcery", "Creatures don't untap during their controllers' next untap steps.")
    private val sleep = Cards.invent("Hour of Stone Sleep", "{3}{U}", "Sorcery", "Tap all creatures. Those creatures don't untap during their controllers' next untap steps.")
    private val undertow = Cards.invent("Grasping Undertow Ths", "{1}{G}", "Instant", "Each attacking creature doesn't untap during its controller's next untap step.")
    private val drought = Cards.invent("Dormant Season", "{2}{U}", "Sorcery", "Creatures and lands target opponent controls don't untap during their next untap step.")
    private val muster = Cards.invent("Dead-of-Winter Muster", "{1}{G}", "Instant", "You may put a creature card from your hand onto the battlefield tapped.")

    private fun Scenario.libraries() = players.forEach { it.library(*Array(12) { "Forest" }) }
    private fun Scenario.main(turn: Int) = advanceTo(TurnStep.PrecombatMain, turn = turn)
    private fun Scenario.tapped(vararg names: String) = names.map { state.objOrThrow(card(it)).tapped }

    // CR 611.2c, 502.3: it changes no characteristics, so a creature that enters after it resolved is kept tapped too, through each player's own next untap
    // step and no later one
    @Test
    fun creaturesThatArriveLaterDontUntapEither() = scenario(players = 3) {
        libraries()
        bob.battlefield(ogre, tapped = true)
        carol.battlefield(behemoth, tapped = true)
        alice.hand(winter)
        bob.hand(calf, muster)
        alice.castsWithoutCosts(winter)
        resolveAll()
        bob.castsWithoutCosts(muster)
        playOut(calf)
        assertEquals(listOf(true, true, true), tapped(ogre, calf, behemoth))
        main(2)
        assertEquals(bob.id, state.turn.active)
        assertEquals(listOf(true, true), tapped(ogre, calf))
        main(3)
        assertEquals(carol.id, state.turn.active)
        assertEquals(listOf(true), tapped(behemoth))
        main(5)
        assertEquals(listOf(false, false, true), tapped(ogre, calf, behemoth))
        main(6)
        assertEquals(listOf(false), tapped(behemoth))
    }

    // CR 611.2c, 502.3: nothing was a creature as it resolved: one that comes later is kept tapped all the same; a land isn't
    @Test
    fun aRuleAboutNoCreatureYetHoldsTheFirstOne() = scenario {
        libraries()
        bob.battlefield("Island", tapped = true)
        alice.hand(winter)
        bob.hand(calf, muster)
        alice.castsWithoutCosts(winter)
        resolveAll()
        bob.castsWithoutCosts(muster)
        playOut(calf)
        main(2)
        assertEquals(listOf(true, false), tapped(calf, "Island"))
        main(4)
        assertEquals(listOf(false), tapped(calf))
    }

    // CR 608.2c, 502.3: "those creatures" are the ones told to tap: one that enters tapped afterwards untaps
    @Test
    fun thoseCreaturesAreOnlyTheOnesTapped() = scenario(players = 3) {
        libraries()
        bob.battlefield(ogre)
        carol.battlefield(behemoth)
        alice.hand(sleep)
        bob.hand(calf, muster)
        alice.castsWithoutCosts(sleep)
        resolveAll()
        bob.castsWithoutCosts(muster)
        playOut(calf)
        main(2)
        assertEquals(listOf(true, false), tapped(ogre, calf))
        main(3)
        assertEquals(listOf(true), tapped(behemoth))
    }

    // CR 611.2c, 511.3, 502.3: no creature is attacking in an untap step, so the words name the creatures attacking as it resolves
    @Test
    fun theAttackingCreaturesAreTheOnesAttackingNow() = scenario(players = 3) {
        libraries()
        alice.battlefield(ogre)
        alice.battlefield(calf, tapped = true)
        bob.hand(undertow)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre, defender = "bob")
        bob.castsWithoutCosts(undertow)
        resolveAll()
        main(4)
        assertEquals(alice.id, state.turn.active)
        assertEquals(listOf(true, false), tapped(ogre, calf))
        main(7)
        assertEquals(listOf(false), tapped(ogre))
    }

    // CR 611.2c, 502.3: what the target opponent controls as their next untap step comes, another player's untap as usual
    @Test
    fun whatThatOpponentControlsThen() = scenario(players = 3) {
        libraries()
        bob.battlefield("Island", tapped = true)
        carol.battlefield(behemoth, tapped = true)
        alice.hand(drought)
        bob.hand(calf, muster)
        alice.castsWithoutCosts(drought, target = "bob")
        resolveAll()
        bob.castsWithoutCosts(muster)
        playOut(calf)
        main(2)
        assertEquals(listOf(true, true), tapped("Island", calf))
        main(3)
        assertEquals(listOf(false), tapped(behemoth))
        main(5)
        assertEquals(listOf(false, false), tapped("Island", calf))
    }

    // ---- a keyword's delayed trigger says what it does (CR 603.7a)

    private val marcher = Cards.invent("Brine-Rotted Marcher", "{1}{B}", "Creature — Zombie", "Decayed", "2/2")
    private val caller = Cards.invent("Warband Caller of Akros", "{1}{R}", "Creature — Human Soldier", "Mobilize 2", "2/2")
    private val lancer = Cards.invent("Thousandfold Lancer", "{3}{R}", "Creature — Human Soldier", "Myriad", "3/3")
    private val hoplite = Cards.invent("Tomb-Risen Hoplite", "{1}{B}", "Creature — Zombie Soldier", "Unearth {B}", "2/2")
    private val corsair = Cards.invent("Echoing Corsair of Nyx", "{3}{R}", "Creature — Human Pirate", "Encore {4}{R}", "3/3")
    private val skirmisher = Cards.invent("Quickstep Skirmisher", "{2}{R}", "Creature — Human Warrior", "Dash {1}{R}", "3/1")
    private val brute = Cards.invent("Reckless Tavern Brute", "{2}{R}", "Creature — Human Warrior", "Blitz {1}{R}", "3/3")
    private val pilgrim = Cards.invent("Voidward Pilgrim", "{4}{R}", "Creature — Human Pilot", "Warp {1}{R}", "3/2")
    private val echo = Cards.invent("Rekindled Dawn", "{1}{W}", "Sorcery", "You gain 2 life.\nRebound")
    private val hymn = Cards.invent("Unending Hymn of Dawn", "{3}{W}{W}", "Sorcery", "You gain 2 life.\nEpic")
    private val lesson = Cards.invent("Lesson of the Agora", "{3}{W}", "Sorcery — Lesson", "You gain 2 life.\nParadigm")
    private val call = Cards.invent("Stoneshaper's Call", "{2}{G}", "Sorcery", "You gain 2 life. Earthbend 2.")
    private val gift = Cards.invent("Stoneshaper's Gift", "{2}{G}", "Creature — Human Druid", "When this creature enters, earthbend 2. (Target land you control becomes a " +
        "0/0 creature with haste that's still a land. Put two +1/+1 counters on it. When it dies or is exiled, return it to the battlefield tapped.)", "2/2")
    private val ambusher = Cards.invent("Ambush Hoplite of Akros", "{1}{R}", "Creature — Human Soldier", "You may cast this spell as though it had flash. If you cast it any time a sorcery " +
        "couldn't have been cast, the controller of the permanent it becomes sacrifices it at the beginning of the next cleanup step.", "2/2")

    private fun Scenario.delayedWords(): List<String?> = state.delayedTriggers.values.map { it.text }
    /** The words of each triggered ability on the Stack. */
    private fun Scenario.stackWords(): List<String?> = state.stack.map { (state.stackItems[it]?.ability as? Ability.Triggered)?.text }

    /** Alice's [attacker] attacks Bob; [words] say its keyword's delayed trigger, then and on the Stack as [step] begins. */
    private fun attacking(attacker: String, words: String, step: TurnStep, players: Int = 3) = scenario(players = players) {
        libraries()
        alice.battlefield(attacker)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(attacker, defender = "bob")
        playOut()
        assertEquals(listOf<String?>(words), delayedWords())
        advanceTo(step)
        assertEquals(listOf<String?>(words), stackWords())
    }

    // CR 702.147a, 702.181a, 702.116a
    @Test
    fun attackKeywordsSayWhatHappensLater() {
        attacking(marcher, "Sacrifice this creature at end of combat.", TurnStep.EndOfCombat)
        attacking(caller, "Sacrifice those tokens at the beginning of the next end step.", TurnStep.End, players = 2)
        attacking(lancer, "Exile the tokens at end of combat.", TurnStep.EndOfCombat)
    }

    // CR 702.84a, 702.141a
    @Test
    fun graveyardKeywordsSayWhatHappensLater() {
        for ((name, words) in listOf(hoplite to "Exile this permanent at the beginning of the next end step.",
            corsair to "Sacrifice those tokens at the beginning of the next end step.")) scenario(players = 3) {
            libraries()
            alice.graveyard(name)
            alice.activatesWithoutCosts(name)
            playOut()
            assertEquals(listOf<String?>(words), delayedWords())
            advanceTo(TurnStep.End)
            assertEquals(listOf<String?>(words), stackWords())
        }
    }

    // CR 702.109a, 702.152a, 702.185a, 608.3g
    @Test
    fun alternativeCostsSayWhatHappensLater() {
        for ((name, kind, words) in listOf(
            Triple(skirmisher, Keyword.Dash.Kind, "Return this permanent to its owner's hand at the beginning of the next end step."),
            Triple(brute, Keyword.Blitz.Kind, "Sacrifice this permanent at the beginning of the next end step."),
            Triple(pilgrim, Keyword.Warp.Kind, "Exile this permanent at the beginning of the next end step. Its owner may cast this card after the current turn has ended " +
                "for as long as it remains exiled."),
        )) scenario {
            libraries()
            alice.battlefield("Mountain", "Mountain")
            alice.hand(name)
            alice.casts(name, way = alternativeOf(name, kind))
            playOut()
            assertEquals(listOf<String?>(words), delayedWords())
            advanceTo(TurnStep.End)
            assertEquals(listOf<String?>(words), stackWords())
        }
    }

    // CR 608.3g, 603.7a: the sentence of the static ability, not the permission before it
    @Test
    fun aFlashSpellsSacrificeSaysItsSentence() = scenario {
        libraries()
        alice.battlefield("Mountain", "Mountain")
        alice.hand(ambusher)
        advanceTo(TurnStep.End)
        alice.casts(ambusher)
        resolveAll()
        assertEquals(listOf<String?>("If you cast it any time a sorcery couldn't have been cast, the controller of the permanent it becomes sacrifices it at the beginning of the " +
            "next cleanup step."), delayedWords())
    }

    // CR 702.88a, 702.50a, 702.192a: not the spell's other instructions
    @Test
    fun spellsThatComeBackSayHow() {
        for ((name, step, words) in listOf(
            Triple(echo, TurnStep.Upkeep, "At the beginning of your next upkeep, you may cast this card from exile without paying its mana cost."),
            Triple(hymn, TurnStep.Upkeep, "At the beginning of each of your upkeeps for the rest of the game, copy this spell except for its epic ability. If the spell has any targets, " +
                "you may choose new targets for the copy."),
            Triple(lesson, TurnStep.PrecombatMain, "At the beginning of each of your precombat main phases for the rest of the game, create a copy of this spell in exile. You may cast the " +
                "copy without paying its mana cost."),
        )) scenario(players = 3) {
            libraries()
            alice.hand(name)
            alice.castsWithoutCosts(name)
            playOut()
            assertEquals(22, alice.life)
            assertEquals(listOf<String?>(words), delayedWords())
            advanceTo(step, turn = 4)
            assertEquals(listOf<String?>(words), stackWords())
        }
    }

    // CR 701.66a: with and without its reminder text, alone or after another instruction
    @Test
    fun earthbendSaysWhenTheLandReturns() {
        for (name in listOf(call, gift)) scenario {
            libraries()
            alice.battlefield("Forest")
            alice.hand(name)
            alice.castsWithoutCosts(name, target = "Forest".takeIf { name == call })
            playOut("Forest")
            expect { "Forest".zone shouldBe Zone.Battlefield }
            assertEquals(listOf<String?>("When that land dies or is put into exile, return it to the battlefield tapped under your control."), delayedWords())
        }
    }
}
