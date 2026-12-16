package arcanum.engine.sets.eld

import arcanum.api.CounterKind
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.fra.chooseIfOffered
import kotlin.test.Test
import kotlin.test.assertTrue

/** ELD chunk 01a: adamant, at least three mana of one colour spent to cast the spell (CR 106.1, 601.2h). */
class EldChunk01aAdamantScenariosTest {
    private val lancer = Cards.invent("Brightvale Lancer", "{3}{W}", "Creature — Human Knight",
        "Adamant — If at least three white mana was spent to cast this spell, this creature enters with a +1/+1 counter on it.", "2/5")
    private val strider = Cards.invent("Ringstone Strider", "{3}", "Artifact Creature — Golem",
        "Adamant — If at least three mana of the same color was spent to cast this spell, this creature enters with a +1/+1 counter on it.", "2/2")
    private val valet = Cards.invent("Gearwound Valet", "{3}", "Artifact Creature — Gnome",
        "Adamant — When this creature enters, if at least three mana of the same color was spent to cast it, draw a card.", "2/3")
    private val boon = Cards.invent("Kettle's Boon", "{4}{B}", "Sorcery", """
        Adamant — If at least three black mana was spent to cast this spell, mill four cards.
        You may choose a creature card in your graveyard. If you do, return it to the battlefield with an additional +1/+1 counter on it.
    """)
    private val hereafter = Cards.invent("Then and Hereafter", "{3}{G}", "Instant", """
        Return target card from your graveyard to your hand. Put up to one other target card from your graveyard on top of your library. Exile Then and Hereafter.
        Adamant — If at least three green mana was spent to cast this spell, instead return those cards to your hand and exile Then and Hereafter.
    """)
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    /** "You may choose a creature card in your graveyard": yes, then [name] when it's offered. */
    private fun Scenario.chooseCreature(name: String) {
        if (pending is Decision.May) answer(Answer.YesNo(true))
        chooseIfOffered(name)
    }

    // CR 601.2h, 614.1c: three white mana spent, the creature enters with a +1/+1 counter
    @Test
    fun lancerWithThreeWhiteEntersWithCounter() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Island")
        alice.hand(lancer)
        alice.casts(lancer)
        resolveAll()
        expect {
            lancer.counters(p1p1) shouldBe 1
            lancer.toughness shouldBe 6
        }
    }

    // CR 601.2h: two white mana only, no counter
    @Test
    fun lancerWithTwoWhiteEntersPlain() = scenario {
        alice.battlefield("Plains", "Plains", "Island", "Island")
        alice.hand(lancer)
        alice.casts(lancer)
        resolveAll()
        expect {
            alice.battlefield has lancer
            lancer.counters(p1p1) shouldBe 0
        }
    }

    // CR 601.2h: three blue mana for a generic cost is three of the same colour
    @Test
    fun striderWithThreeOfOneColorEntersWithCounter() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(strider)
        alice.casts(strider)
        resolveAll()
        expect { strider.counters(p1p1) shouldBe 1 }
    }

    // CR 601.2h: three mana of two colours is not three of the same colour
    @Test
    fun striderWithMixedColorsEntersPlain() = scenario {
        alice.battlefield("Island", "Island", "Swamp")
        alice.hand(strider)
        alice.casts(strider)
        resolveAll()
        expect {
            alice.battlefield has strider
            strider.counters(p1p1) shouldBe 0
        }
    }

    // CR 603.4, 400.7d: the entering creature keeps the mana spent on its spell; three black mana, so it draws
    @Test
    fun valetDrawsWithThreeOfOneColor() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(valet)
        alice.library("Island")
        alice.casts(valet)
        resolveAll()
        expect { alice.hand has "Island" }
    }

    // CR 603.4: the intervening if fails, so the ability doesn't trigger
    @Test
    fun valetDoesNotDrawWithMixedColors() = scenario {
        alice.battlefield("Swamp", "Swamp", "Plains")
        alice.hand(valet)
        alice.library("Island")
        alice.casts(valet)
        resolveAll()
        expect {
            alice.library has "Island"
            stack.isEmpty()
        }
    }

    // CR 701.17a, 608.2c: three black mana: four cards milled first, then a creature card just milled is chosen and returns with a counter
    @Test
    fun boonMillsThenReturnsAMilledCreature() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Forest", "Forest")
        alice.hand(boon)
        alice.library("Island", "Elvish Seer", "Island", "Island", "Forest")
        alice.casts(boon)
        resolveAll()
        chooseCreature("Elvish Seer")
        resolveAll()
        expect {
            alice.battlefield has "Elvish Seer"
            "Elvish Seer".counters(p1p1) shouldBe 1
            alice.library.names shouldBe listOf("Forest")
        }
    }

    // CR 601.2h: two black mana: nothing is milled
    @Test
    fun boonWithoutAdamantDoesNotMill() = scenario {
        alice.battlefield("Swamp", "Swamp", "Forest", "Forest", "Forest")
        alice.hand(boon)
        alice.library("Island", "Elvish Seer")
        alice.casts(boon)
        resolveAll()
        chooseCreature("Elvish Seer")
        resolveAll()
        expect {
            alice.library.size shouldBe 2
            alice.battlefield lacks "Elvish Seer"
        }
    }

    // CR 115.3, 401.4: one card to the hand, the other on top of the library, the spell exiled
    @Test
    fun hereafterWithoutAdamant() = scenario {
        alice.battlefield("Forest", "Forest", "Island", "Island")
        alice.graveyard("Elvish Seer", "Storm Spark")
        alice.library("Island")
        alice.hand(hereafter)
        alice.casts(hereafter, targets = listOf("Elvish Seer", "Storm Spark"))
        resolveAll()
        expect {
            alice.hand has "Elvish Seer"
            alice.library.names.first() shouldBe "Storm Spark"
            alice.exile has hereafter
        }
    }

    // CR 608.2c: three green mana: both targets return to the hand instead, and the spell is exiled
    @Test
    fun hereafterWithAdamantReturnsBoth() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Island")
        alice.graveyard("Elvish Seer", "Storm Spark")
        alice.library("Island")
        alice.hand(hereafter)
        alice.casts(hereafter, targets = listOf("Elvish Seer", "Storm Spark"))
        resolveAll()
        expect {
            alice.hand has "Elvish Seer"
            alice.hand has "Storm Spark"
            alice.library.names shouldBe listOf("Island")
            alice.exile has hereafter
        }
        assertTrue(pending == null)
    }
}
