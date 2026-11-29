package arcanum.engine.sets.mid

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.GameStatus
import kotlin.test.Test

/** MID chunk 12: conditional pumps the engine hadn't played: a night "instead" and a turn-owner choice of keyword. Invented names, the real
 * cards' oracle text. */
class MidChunk12ApplyScenariosTest {
    private val snare = Cards.invent("Witching Hour Snare", "{1}{B}", "Instant",
        "Target creature gets -2/-2 until end of turn. If it's night, that creature gets -13/-13 until end of turn instead.")
    private val vigor = Cards.invent("Thief of Vigor", "{1}{R}", "Instant",
        "Target creature gets +3/+1 until end of turn. If it's your turn, that creature gains trample until end of turn. Otherwise, it gains first strike until end of turn.")
    private val giant = Cards.invent("Mid12 Giant", "{4}{G}", "Creature — Giant", "", "5/5")

    private fun Scenario.startAs(night: Boolean) = change(Change.GameStatusChanged(null, GameStatus.DayNight(night = night)))

    // CR 726.2 (day and night), 608.2c: by day only -2/-2 applies, so the creature survives
    @Test
    fun snareShrinksByDay() = scenario {
        alice.battlefield("Swamp", "Swamp")
        bob.battlefield(giant)
        alice.hand(snare)
        startAs(night = false)
        alice.casts(snare, target = giant)
        resolveAll()
        expect {
            giant.zone shouldBe Zone.Battlefield
            giant.power shouldBe 3
        }
    }

    // CR 726.2, 608.2c: at night -13/-13 applies instead of -2/-2, so the creature dies
    @Test
    fun snareKillsAtNight() = scenario {
        alice.battlefield("Swamp", "Swamp")
        bob.battlefield(giant)
        alice.hand(snare)
        startAs(night = true)
        alice.casts(snare, target = giant)
        resolveAll()
        expect { giant.zone shouldBe Zone.Graveyard }
    }

    // CR 608.2c: in the caster's own turn the creature gains trample, not first strike
    @Test
    fun vigorGivesTrampleInYourTurn() = scenario {
        alice.battlefield(giant, "Mountain", "Mountain")
        alice.hand(vigor)
        alice.casts(vigor, target = giant)
        resolveAll()
        expect {
            giant.power shouldBe 8
            giant hasKeyword Keyword.Trample.kind
        }
    }

    // CR 608.2c: in the opponent's turn it gains first strike instead
    @Test
    fun vigorGivesFirstStrikeInTheOpponentsTurn() = scenario {
        alice.battlefield(giant, "Mountain", "Mountain")
        alice.hand(vigor)
        advanceTo(TurnStep.Upkeep, turn = 2)
        bob.passes()
        alice.casts(vigor, target = giant)
        resolveAll()
        expect {
            giant.power shouldBe 8
            giant hasKeyword Keyword.FirstStrike.kind
        }
    }
}
