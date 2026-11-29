package arcanum.engine.sets.mid

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.query.Evaluator
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.fin.backFaceUp
import arcanum.engine.state.GameStatus
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals

/** MID chunk 02: Daybound cards whose abilities need the engine: a planeswalker's flash-and-counters until your next turn, blockers
 * shrinking, a Curse face attached as day transforms it, a drain for each creature card exiled, the night-making upkeep trigger that
 * transforms chosen Human Werewolves, and a "transforms into" trigger when day returns. */
class MidChunk02DayboundScenariosTest {
    private val day = "Daybound (If a player casts no spells during their own turn, it becomes night next turn.)"
    private val night = "Nightbound (If a player casts at least two spells during their own turn, it becomes day next turn.)"
    private val vessa = Cards.inventFaces("Transform",
        face("Vessa, the Pack's Promise", "{2}{R}{G}", "Legendary Planeswalker — Vessa", """
            $day
            [+1]: Until your next turn, you may cast creature spells as though they had flash, and each creature you control enters with an additional +1/+1 counter on it.
            [−3]: Create two 2/2 green Wolf creature tokens.
        """.trimIndent(), null, "4", null),
        face("Vessa, the Moon's Wrath", null, "Legendary Planeswalker — Vessa", """
            $night
            [+2]: Add {R}{G}.
            [0]: Until end of turn, Vessa becomes a 5/5 Werewolf creature with trample, indestructible, and haste.
        """.trimIndent(), null, "4", "RG"))
    private val cutpurse = Cards.inventFaces("Transform",
        face("Duskblade Cutpurse", "{3}{B}", "Creature — Human Rogue Werewolf", """
            Whenever this creature becomes blocked, each creature blocking it gets -1/-1 until end of turn.
            $day
        """.trimIndent(), "4/3", null, null),
        face("Duskclaw Ravager", null, "Creature — Werewolf", """
            Whenever this creature becomes blocked, each creature blocking it gets -1/-1 until end of turn.
            Whenever a creature blocking this creature dies, that creature's controller loses 1 life.
            $night
        """.trimIndent(), "5/4", null, "B"))
    private val curse = Cards.inventFaces("Transform",
        face("Curse of Bloodworms", "{2}{B}", "Enchantment — Aura Curse", """
            Enchant player
            As this permanent transforms into Curse of Bloodworms, attach it to a player.
            At the beginning of enchanted player's upkeep, they lose 1 life and you gain 1 life.
            $day
        """.trimIndent(), null, null, null),
        face("Bloodworm Lurker", null, "Creature — Leech Horror", """
            Lifelink
            $night
        """.trimIndent(), "4/4", null, "B"))
    private val glutton = Cards.inventFaces("Transform",
        face("Cairn Trespasser", "{2}{B}", "Creature — Human Werewolf", """
            Ward—Discard a card.
            Whenever this creature enters or attacks, exile up to one target card from a graveyard. If a creature card was exiled this way, each opponent loses 1 life and you gain 1 life.
            $day
        """.trimIndent(), "3/3", null, null),
        face("Cairn Glutton", null, "Creature — Werewolf", """
            Ward—Discard a card.
            Whenever this creature enters or attacks, exile up to two target cards from graveyards. For each creature card exiled this way, each opponent loses 1 life and you gain 1 life.
            $night
        """.trimIndent(), "4/4", null, "B"))
    private val korvash = Cards.inventFaces("Transform",
        face("Korvash, Dire Overlord", "{1}{R}{G}", "Legendary Creature — Human Werewolf", """
            Whenever a Wolf or Werewolf you control deals combat damage to a player, draw a card.
            At the beginning of your upkeep, if you control three or more Wolves and/or Werewolves, it becomes night. Then transform any number of Human Werewolves you control.
            Daybound
        """.trimIndent(), "3/3", null, null),
        face("Korvash, the Midnight Scourge", null, "Legendary Creature — Werewolf", """
            Whenever a Wolf or Werewolf you control deals combat damage to a player, draw a card.
            {X}{R}{G}: Target Wolf or Werewolf you control gets +X/+0 and gains trample until end of turn.
            Nightbound
        """.trimIndent(), "4/4", null, "RG"))
    private val cathar = Cards.inventFaces("Transform",
        face("Grim Cathar", "{2}{W}", "Creature — Human Soldier Werewolf", """
            Whenever this creature enters or transforms into Grim Cathar, exile target creature an opponent controls until this creature leaves the battlefield.
            $day
        """.trimIndent(), "2/2", null, null),
        face("Moonrage Bruiser", null, "Creature — Werewolf", """
            First strike
            Ward—Pay 3 life.
            $night
        """.trimIndent(), "3/3", null, "W"))
    /** A Human Werewolf without daybound: it transforms only when told to. */
    private val lad = Cards.inventFaces("Transform",
        face("Hamlet Lad", "{1}{G}", "Creature — Human Werewolf", "", "2/2", null, null),
        face("Hamlet Howler", null, "Creature — Werewolf", "", "3/3", null, "G"))
    private val pup = Cards.invent("Midhunt Pup", "{G}", "Creature — Dog", "", "1/1")
    private val wolf = Cards.invent("Midhunt Wolf", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val bear = Cards.invent("Midhunt Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Midhunt Ox", "{3}{G}", "Creature — Ox", "", "2/4")

    private fun Scenario.dayNight() = arcanum.engine.turn.DayNight.of(state)
    private fun Scenario.face(name: String) = state.objOrThrow(card(name)).face
    private fun Scenario.becomesDay() = change(Change.GameStatusChanged(GameStatus.DayNight(night = true), GameStatus.DayNight(night = false)))

    // CR 702.8a, 611.2b: in the opponent's turn the creature is cast as though it had flash; CR 614.1c: it enters with a +1/+1 counter
    @Test
    fun plusOneLetsCreaturesComeAtFlashSpeedWithACounter() = scenario {
        alice.battlefield(vessa, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield("Forest")
        alice.hand(pup)
        players.forEach { it.library("Forest", "Forest", "Forest") }
        alice.activates(vessa, ability = 0)
        allPass()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.passes()
        alice.casts(pup)
        allPass()
        expect {
            pup.zone shouldBe Zone.Battlefield
            pup.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
        }
    }

    // CR 509.1h, 611.2c: the blocker gets -1/-1 and dies before damage; CR 603.10a: it was blocking this creature as it died, so its
    // controller loses 1 life
    @Test
    fun blockerShrinksAndItsControllerLosesLife() = scenario {
        alice.battlefield(cutpurse)
        backFaceUp(cutpurse)
        bob.battlefield(pup)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cutpurse)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(pup to cutpurse)
        resolveAll()
        expect {
            pup.zone shouldBe Zone.Graveyard
            bob.life shouldBe 19
        }
    }

    // CR 701.27i: as day transforms the night face into the Curse, its controller attaches it to a player of their choice (CR 702.145f);
    // CR 603.2: the chosen player's upkeep then drains them
    @Test
    fun curseAttachesToTheChosenPlayerAsDayComes() = scenario(players = 3) {
        alice.battlefield(curse)
        backFaceUp(curse)
        alice.battlefield("Forest")
        alice.hand(pup)
        players.forEach { it.library("Forest", "Forest", "Forest") }
        settle()
        assertEquals(Evaluator.NIGHT, dayNight())
        becomesDay()
        settle()
        decision<Decision.ChoosePlayer>()
        answer(Answer.Player(bob.id))
        assertEquals(0, face(curse))
        assertEquals(TargetRef.Player(bob.id), state.objOrThrow(card(curse)).attachedTo)
        // one spell this turn keeps it day (CR 732.2a), so the Curse is still a Curse in Bob's upkeep
        alice.casts(pup)
        allPass()
        advanceTo(TurnStep.Draw, turn = 2)
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 20
            alice.life shouldBe 21
        }
    }

    // CR 608.2c, 400.7: two creature cards exiled from two graveyards: each opponent loses 1 life and you gain 1 life twice
    @Test
    fun gluttonDrainsOnceForEachCreatureCardExiled() = scenario(players = 3) {
        alice.battlefield(glutton)
        backFaceUp(glutton)
        bob.graveyard(bear)
        carol.graveyard(ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(glutton, defender = "bob")
        decision<Decision.Targets>()
        answer(Answer.Targets(listOf(target(bear), target(ox))))
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Exile
            ox.zone shouldBe Zone.Exile
            bob.life shouldBe 18
            carol.life shouldBe 18
            alice.life shouldBe 22
        }
    }

    // CR 400.7: a land card exiled with a creature card counts only the creature card
    @Test
    fun gluttonCountsOnlyCreatureCards() = scenario(players = 3) {
        alice.battlefield(glutton)
        backFaceUp(glutton)
        bob.graveyard(bear, "Forest")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(glutton, defender = "bob")
        decision<Decision.Targets>()
        answer(Answer.Targets(listOf(target(bear), target("Forest"))))
        resolveAll()
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 19
            alice.life shouldBe 21
        }
    }

    // CR 603.4, 732.1: with three Wolves and/or Werewolves it becomes night, then the chosen Human Werewolf without daybound
    // transforms (CR 701.27a); the daybound one transforms with the night anyway (CR 702.145c)
    @Test
    fun upkeepMakesNightAndTransformsTheChosenHumanWerewolves() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(korvash, wolf, lad)
        alice.battlefield(wolf)
        bob.battlefield("Mountain")
        bob.hand("Storm Spark")
        players.forEach { it.library("Forest", "Forest", "Forest") }
        // one spell in Bob's turn keeps it day for Alice's upkeep (CR 732.2a)
        bob.casts("Storm Spark", target = "bob")
        allPass()
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals(Evaluator.DAY, dayNight())
        resolve()
        if (pending !is Decision.ChooseObjects) resolveAll()
        alice.chooses(lad)
        resolveAll()
        assertEquals(Evaluator.NIGHT, dayNight())
        assertEquals(1, face(lad))
        assertEquals(1, face(korvash))
    }

    // CR 701.27, 603.2: day transforms the night face back into the front, which triggers its "transforms into" ability (CR 610.3)
    @Test
    fun catharExilesAgainWhenDayReturns() = scenario {
        alice.battlefield(cathar)
        backFaceUp(cathar)
        bob.battlefield(bear, ox)
        settle()
        becomesDay()
        settle()
        decision<Decision.Targets>()
        answer(Answer.Targets(listOf(target(ox))))
        resolveAll()
        expect {
            ox.zone shouldBe Zone.Exile
            bear.zone shouldBe Zone.Battlefield
        }
        assertEquals(0, face(cathar))
    }
}
