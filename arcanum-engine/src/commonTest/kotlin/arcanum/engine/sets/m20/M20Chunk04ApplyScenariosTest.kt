package arcanum.engine.sets.m20

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test

/** M20 chunk 04, played: a keyword grant followed by a draw, a pump with lifelink in combat, and an attack trigger that grants flying to another attacker. */
class M20Chunk04ApplyScenariosTest {
    private val peek = Cards.invent("Fang Peek", "{1}{B}", "Instant", """
        Target creature gains deathtouch until end of turn.
        Draw a card.
    """)
    private val valor = Cards.invent("Hour of Valor", "{1}{W}", "Instant",
        "Target creature gets +2/+2 and gains lifelink until end of turn. (Damage dealt by the creature also causes its controller to gain that much life.)")
    private val skyhorse = Cards.invent("Faithful Skyhorse", "{2}{W}", "Creature — Pegasus", """
        Flying (This creature can't be blocked except by creatures with flying or reach.)
        Whenever this creature attacks, target attacking creature without flying gains flying until end of turn.
    """, "2/2")
    private val bear = Cards.invent("Mossback Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val drake = Cards.invent("Dusk Drake", "{2}{U}", "Creature — Drake", "Flying", "2/2")
    private val cat = Cards.invent("Hearth Cat", "{1}{W}", "Creature — Cat", "", "1/1")

    // CR 702.2 (deathtouch), 611.2a (until end of turn), 608.2c (the draw follows on the same resolution)
    @Test
    fun deathtouchGrantThenDraw() = scenario {
        alice.battlefield("Swamp", "Swamp", bear)
        alice.library(cat)
        alice.hand(peek)
        alice.casts(peek, target = bear)
        playOut()
        expect {
            bear hasKeyword Keyword.Deathtouch.kind
            alice.hand has cat
        }
    }

    // CR 702.15 (lifelink), 613.4c (+2/+2): the 4 damage dealt is gained as life
    @Test
    fun lifelinkPumpGainsLifeFromCombatDamage() = scenario {
        alice.battlefield("Plains", "Plains", bear)
        alice.hand(valor)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        alice.casts(valor, target = bear)
        playOut()
        advanceTo(TurnStep.End)
        playOut()
        expect {
            bear.power shouldBe 4
            alice.life shouldBe 24
            bob.life shouldBe 16
        }
    }

    // CR 508.1b: the Skyhorse has flying itself, so only the attacking creature without flying is a legal target
    @Test
    fun skyhorseGivesFlyingToTheOtherAttacker() = scenario {
        alice.battlefield(skyhorse, bear, drake)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(skyhorse, bear, drake)
        playOut()
        expect {
            bear hasKeyword Keyword.Flying.kind
        }
    }
}
