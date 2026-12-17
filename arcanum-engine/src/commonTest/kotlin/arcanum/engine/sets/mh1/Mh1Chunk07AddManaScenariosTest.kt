package arcanum.engine.sets.mh1

import arcanum.api.Color
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import kotlin.test.Test

/** MH1 chunk 07, played: a Talisman's coloured mana ability deals 1 damage to its controller only (three players); the colourless one is free. */
class Mh1Chunk07AddManaScenariosTest {
    private val charm = Cards.invent("Charm of Valor", "{2}", "Artifact", """
        {T}: Add {C}.
        {T}: Add {R} or {W}. This artifact deals 1 damage to you.
    """.trimIndent())

    // CR 605.3b, 120.3: the coloured ability resolves at once and hurts only its controller
    @Test
    fun talismanColouredDamagesOnlyItsController() = scenario(players = 3) {
        alice.battlefield(charm)
        alice.activates(charm, ability = 1, color = Color.White)
        if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(Color.White))
        expect {
            alice.pool.size shouldBe 1
            alice.life shouldBe 19
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // CR 605.1a: the colourless ability costs nothing (and uses the same tap)
    @Test
    fun talismanColourlessIsFree() = scenario(players = 3) {
        alice.battlefield(charm)
        alice.activates(charm, ability = 0)
        expect {
            alice.pool.size shouldBe 1
            alice.life shouldBe 20
        }
    }
}
