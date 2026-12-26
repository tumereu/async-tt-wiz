package arcanum.engine.sets.rna

import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.option
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** RNA sweep: siblings of the set's engine fixes, probed with invented cards. */
class RnaSweepScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // ---- Clone-like copies of a card whose enters trigger or replacement asks about its spell (fixes 2, chunk 04: as-cast conditions)

    private val shifter = Cards.invent("Rnasweep Mirror Mimic", "{3}{U}", "Creature — Shapeshifter",
        "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val flashShifter = Cards.invent("Rnasweep Sudden Mimic", "{3}{U}", "Creature — Shapeshifter", """
        Flash
        You may have this creature enter as a copy of any creature on the battlefield.
    """, "0/0")
    private val sage = Cards.invent("Rnasweep Hall Sage", "{1}{W}", "Creature — Human Advisor",
        "When this creature enters, if you cast it during your main phase, draw a card.", "2/2")
    private val homebody = Cards.invent("Rnasweep Hearth Keeper", "{1}{G}", "Creature — Elf",
        "When this creature enters, if you cast it from your hand, draw a card.", "2/2")
    private val rioter = Cards.invent("Rnasweep Brawl Rioter", "{1}{R}", "Creature — Goblin",
        "Riot (This creature enters with your choice of a +1/+1 counter or haste.)", "2/2")
    private val herald = Cards.invent("Rnasweep Hued Herald", "{2}", "Artifact Creature — Golem", """
        As this creature enters, choose a color.
        This creature has protection from the chosen color.
    """, "2/2")
    private val swell = Cards.invent("Rnasweep Swelling Ooze", "{2}{G}", "Creature — Ooze", "This creature enters with two +1/+1 counters on it.", "0/0")

    private fun Scenario.copies(original: String) {
        while (pending is Decision.ChooseReplacement) answer(Answer.Replacement(0))
        playOut(original)
    }

    // CR 707.2, 400.7d, 601.2i, 603.4: a Clone entering as a copy of a creature with "if you cast it during your main phase" has that
    // trigger, and the permanent was cast during its controller's main phase (the spell it was): it draws (ruling: rulings.tsv 400.7d)
    @Test
    fun aCloneOfAnAsCastTriggerCreatureCastInYourMainPhaseDraws() = scenario(players = 3) {
        alice.battlefield(sage)
        bob.battlefield("Island", "Island", "Island", "Island")
        bob.hand(flashShifter)
        bob.library("Island", "Island")
        turn(number = 2, active = bob, step = TurnStep.PrecombatMain, priority = bob)
        bob.casts(flashShifter)
        copies(sage)
        resolveAll()
        playOut()
        expect {
            bob.battlefield has flashShifter
            bob.hand.size shouldBe 1
        }
    }

    // CR 505.1, 603.4: flashed in on another player's turn, the Clone wasn't cast during its controller's main phase: no card
    @Test
    fun aCloneOfAnAsCastTriggerCreatureCastOnAnotherTurnDrawsNothing() = scenario(players = 3) {
        alice.battlefield(sage)
        bob.battlefield("Island", "Island", "Island", "Island")
        bob.hand(flashShifter)
        bob.library("Island", "Island")
        turn(number = 1, active = alice, step = TurnStep.PrecombatMain, priority = bob)
        bob.casts(flashShifter)
        copies(sage)
        resolveAll()
        playOut()
        expect {
            bob.battlefield has flashShifter
            bob.hand.size shouldBe 0
        }
    }

    // CR 707.2, 400.7d, 603.4: a Clone cast from its controller's hand copying "if you cast it from your hand" draws
    @Test
    fun aCloneCastFromHandOfACastFromHandCreatureDraws() = scenario(players = 3) {
        alice.battlefield(homebody)
        bob.battlefield("Island", "Island", "Island", "Island")
        bob.hand(flashShifter)
        bob.library("Island", "Island")
        turn(number = 2, active = bob, step = TurnStep.PrecombatMain, priority = bob)
        bob.casts(flashShifter)
        copies(homebody)
        resolveAll()
        playOut()
        expect { bob.hand.size shouldBe 1 }
    }

    private val twin = Cards.invent("Rnasweep Twinned Summons", "{1}{U}", "Instant", "Copy target creature spell.")

    // CR 707.10, 707.10f, 603.4: a copy of a creature spell isn't cast: the token it becomes doesn't draw for "if you cast it during your
    // main phase"; the creature whose spell was cast does (one card)
    @Test
    fun aTokenFromACopiedCreatureSpellWasntCast() = scenario(players = 3) {
        alice.hand(sage, twin)
        alice.battlefield("Plains", "Forest", "Forest", "Island", "Island")
        alice.library("Island", "Island", "Island")
        alice.casts(sage)
        alice.casts(twin, target = sage)
        resolveAll()
        playOut()
        expect {
            alice.battlefield has sage
            alice.hand.size shouldBe 1
        }
        assertEquals(1, state.battlefield.count { state.objOrThrow(it).token })
    }

    // CR 707.10, 603.4: likewise "if you cast it from your hand": only the cast creature draws
    @Test
    fun aTokenFromACopiedCreatureSpellWasntCastFromHand() = scenario(players = 3) {
        alice.hand(homebody, twin)
        alice.battlefield("Plains", "Forest", "Forest", "Island", "Island")
        alice.library("Island", "Island", "Island")
        alice.casts(homebody)
        alice.casts(twin, target = homebody)
        resolveAll()
        playOut()
        expect { alice.hand.size shouldBe 1 }
    }

    // CR 707.2, 614.12, 702.136a: a Clone entering as a copy of a riot creature has riot as it enters: its controller chooses
    @Test
    fun aCloneOfARiotCreatureGetsRiotsChoice() = scenario {
        alice.battlefield(rioter)
        alice.hand(shifter)
        alice.castsWithoutCosts(shifter)
        copies(rioter)
        while (pending is Decision.ChooseReplacement) answer(Answer.Replacement(0))
        option("+1/+1")
        resolveAll()
        assertEquals(1, view()[card(shifter)]?.obj?.counters(p1p1))
    }

    // CR 707.2, 614.12, 614.1c: a Clone of an "As this creature enters, choose a color" creature makes that choice
    @Test
    fun aCloneOfAnAsEntersChoiceCreatureChooses() = scenario {
        alice.battlefield(herald)
        alice.hand(shifter)
        alice.castsWithoutCosts(shifter)
        copies(herald)
        while (pending is Decision.ChooseReplacement) answer(Answer.Replacement(0))
        decision<Decision.ChooseColor>()
        answer(Answer.ColorChoice(Color.Red))
        resolveAll()
        expect { alice.battlefield has shifter }
    }

    // CR 707.2, 614.12, 614.1c: a Clone of "This creature enters with two +1/+1 counters on it" enters with them
    @Test
    fun aCloneOfAnEntersWithCountersCreatureGetsThem() = scenario {
        alice.battlefield(swell, counters = listOf(p1p1 to 2))
        alice.hand(shifter)
        alice.castsWithoutCosts(shifter)
        copies(swell)
        while (pending is Decision.ChooseReplacement) answer(Answer.Replacement(0))
        resolveAll()
        assertEquals(2, view()[card(shifter)]?.obj?.counters(p1p1))
    }

    // ---- a paid alternative cost read from a copy (chunk 03 / fix 1: the paid keyword recorded where the spell is cast)

    private val spark = Cards.invent("Rnasweep Spark", "{R}", "Sorcery", "Rnasweep Spark deals 1 damage to any target.")
    private val volley = Cards.invent("Rnasweep Rowdy Volley", "{3}{R}", "Instant", """
        Spectacle {R} (You may cast this spell for its spectacle cost rather than its mana cost if an opponent lost life this turn.)
        Draw a card. If this spell's spectacle cost was paid, draw another card.
    """)
    private val echo = Cards.invent("Rnasweep Echo Rite", "{U}{U}", "Instant", "Copy target instant or sorcery spell you control.")

    // CR 707.10: a copy copies the alternative cost the spell was cast for: the copy of a spell cast for its spectacle cost draws two too
    // (CR 702.137a, 601.2b): four cards in all
    @Test
    fun aCopyOfASpectacleSpellHasItsCostPaid() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(spark, volley, echo)
        alice.library("Island", "Island", "Island", "Island", "Island", "Island")
        alice.casts(spark, target = "carol")
        resolve()
        alice.casts(volley, way = alternativeOf(volley, Keyword.Spectacle.Kind))
        alice.castsWithoutCosts(echo, target = volley)
        resolveAll()
        playOut()
        expect { alice.hand.size shouldBe 4 }
    }

    // CR 707.10: cast for its mana cost, neither the spell nor its copy draws the extra card
    @Test
    fun aCopyOfASpellNotCastForSpectacleDrawsOne() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(volley, echo)
        alice.library("Island", "Island", "Island", "Island", "Island", "Island")
        alice.casts(volley)
        alice.castsWithoutCosts(echo, target = volley)
        resolveAll()
        playOut()
        expect { alice.hand.size shouldBe 2 }
    }

    // ---- "its" after a player's choice in a spell (chunk 09's Consume, the plain edict and a chosen exile)

    private val tithe = Cards.invent("Rnasweep Tithe of Flesh", "{2}{B}", "Sorcery", "Target player sacrifices a creature. You gain life equal to its power.")
    private val brute = Cards.invent("Rnasweep Hulking Brute", "{3}{G}", "Creature — Beast", "", "4/4")

    // CR 608.2c, 608.2h: the life gained is the sacrificed creature's power as it last existed (4), not the spell's; Bob, not Carol, sacrifices
    @Test
    fun aPlainEdictGainsTheSacrificedCreaturesPower() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(tithe)
        bob.battlefield(brute)
        carol.battlefield(brute)
        alice.casts(tithe, target = "bob")
        resolveAll()
        playOut(brute)
        expect {
            alice.life shouldBe 24
            bob.graveyard has brute
            carol.battlefield has brute
        }
    }

    // ---- "could produce" read through each player's lands (chunk 04: the chain read others' lands as yours)

    private val orchard = Cards.invent("Rnasweep Foreign Orchard", null, "Land",
        "{T}: Add one mana of any type that a land an opponent controls could produce.")

    // CR 106.7: with two opponents, the colours either opponent's lands could produce; not the controller's own Mountain's red
    @Test
    fun anyColorAnOpponentsLandCouldProduceCountsEveryOpponent() = scenario(players = 3) {
        alice.battlefield(orchard, "Mountain")
        bob.battlefield("Forest")
        carol.battlefield("Island")
        alice.activates(orchard)
        val d = decision<Decision.ChooseColor>()
        assertEquals(setOf(Color.Green, Color.Blue), d.among.toSet())
        assertFalse(d.colorless)
        answer(Answer.ColorChoice(Color.Blue))
        assertEquals(listOf<Color?>(Color.Blue), alice.pool.map { it.color })
    }

    // CR 106.7: an opponent's such land is read as that player's: Bob's could produce what Bob's opponents' lands could (Alice's own
    // Mountain's red, Carol's Island's blue); Carol's Island adds blue
    @Test
    fun anOpponentsOrchardReadsItsControllersOpponents() = scenario(players = 3) {
        alice.battlefield(orchard, "Mountain")
        bob.battlefield(orchard)
        carol.battlefield("Island")
        alice.activates(orchard)
        assertEquals(setOf(Color.Red, Color.Blue), decision<Decision.ChooseColor>().among.toSet())
    }

    // ---- enters replacements judged as the permanent would exist on the battlefield (chunk 02 granted riot, fix 8edbe056c)

    private val humbling = Cards.invent("Rnasweep Humbling Hush", "{2}{W}{W}", "Enchantment", "Creatures lose all abilities.")
    private val warcamp = Cards.invent("Rnasweep Riot Warcamp", "{2}{R}", "Enchantment", "Nontoken creatures you control have riot.")
    private val turncoat = Cards.invent("Rnasweep Fickle Brute", "{2}{R}", "Creature — Ogre",
        "This creature enters under the control of an opponent of your choice.", "3/3")

    // CR 614.12, 613.1f: an "As this enters, choose a color" creature entering while creatures lose all abilities makes no choice
    @Test
    fun anAsEntersChoiceDoesntApplyWhenTheCreatureWouldLoseIt() = scenario {
        alice.battlefield(humbling)
        alice.hand(herald)
        alice.castsWithoutCosts(herald)
        allPass()
        assertFalse(pending is Decision.ChooseColor, "no colour choice: $pending")
        expect { herald.zone shouldBe Zone.Battlefield }
    }

    // CR 614.12, 613.1f: "enters with two +1/+1 counters" doesn't apply while creatures lose all abilities: a 0/0 with no counters dies
    @Test
    fun entersWithCountersDoesntApplyWhenTheCreatureWouldLoseIt() = scenario {
        alice.battlefield(humbling)
        alice.hand(swell)
        alice.castsWithoutCosts(swell)
        allPass()
        playOut()
        expect { alice.graveyard has swell }
    }

    // CR 614.12, 616.1, 702.136b: entering under the chosen opponent's control, it has the riot that player's permanent grants (and
    // not the caster's): Bob chooses
    @Test
    fun aCreatureEnteringUnderAnOpponentsControlGetsThatPlayersGrantedRiot() = scenario(players = 3) {
        alice.battlefield(warcamp)
        bob.battlefield(warcamp)
        alice.hand(turncoat)
        alice.castsWithoutCosts(turncoat)
        allPass()
        answer(Answer.Player(bob.id))
        while (pending is Decision.ChooseReplacement) answer(Answer.Replacement(0))
        assertEquals(bob.id, (pending as? Decision.ChooseOption)?.player, "Bob's riot choice: $pending")
        option("+1/+1")
        resolveAll()
        expect {
            turncoat.controller shouldBe bob.id
            turncoat.counters(p1p1) shouldBe 1
        }
    }

    // CR 614.12, 702.136b: entering under Carol's control, who grants nothing, it has no riot though its caster grants it
    @Test
    fun aCreatureEnteringUnderAnOpponentsControlDoesntGetTheCastersGrant() = scenario(players = 3) {
        alice.battlefield(warcamp)
        alice.hand(turncoat)
        alice.castsWithoutCosts(turncoat)
        allPass()
        answer(Answer.Player(carol.id))
        while (pending is Decision.ChooseReplacement) answer(Answer.Replacement(0))
        assertFalse(pending is Decision.ChooseOption, "no riot choice: $pending")
        resolveAll()
        expect {
            turncoat.controller shouldBe carol.id
            turncoat.counters(p1p1) shouldBe 0
        }
    }
}
