package arcanum.engine.sets.m12

import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * "Spend only black mana on X": X is generic mana (CR 107.4b) that only black mana may be spent on (601.2h). What pays for generic mana without spending mana
 * pays for it, and another player's mana, if black; what pays for a black mana symbol doesn't.
 */
class M12FixesRestrictedXScenariosTest {
    private fun siphon(name: String, keyword: String) = Cards.invent(name, "{X}{1}{B}", "Sorcery", """
        $keyword
        Spend only black mana on X.
        $name deals X damage to any target and you gain X life.
    """.trimIndent().trim())

    private val convoked = siphon("Hollowtide Siphon", "Convoke (Your creatures can help cast this spell. Each creature you tap while casting this spell pays for {1} or one mana of that creature's color.)")
    private val improvised = siphon("Cinderbound Siphon", "Improvise (Your artifacts can help cast this spell. Each artifact you tap after you're done activating mana abilities pays for {1}.)")
    private val delved = siphon("Gravewake Siphon", "Delve (Each card you exile from your graveyard while casting this spell pays for {1}.)")
    private val shared = siphon("Shared Siphon of Orl", "Assist (Another player can pay up to {1} of this spell's cost.)")
    private val regent = Cards.invent("Oathblood Regent of Orl", "{4}", "Artifact", "For each {B} in a cost, you may pay 2 life rather than pay that mana.")
    private val swarm = Cards.invent("Cellar Swarm of Orl", "{2}{B}", "Creature — Rat", "{X}: This creature deals X damage to each creature and each player. Spend only black mana on X.", "1/9")
    private val font = Cards.invent("Duskwell Font of Orl", "{3}", "Artifact", "{T}: Add {B}{B}. This mana can't be spent to pay generic mana costs.")
    private val ox = Cards.invent("Glade Ox of Orl", "{2}{G}", "Creature — Ox", "", "3/3")
    private val lantern = Cards.invent("Tin Lantern of Orl", "{1}", "Artifact", "")

    private fun Scenario.cantPay() = assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    private fun Scenario.paysAsSuggested(player: ScenarioPlayer, cost: String) {
        val d = decision<Decision.ManaPayment>()
        assertEquals(player.id, d.player)
        assertEquals(cost, d.cost.shown().toString())
        answer(Answer.ManaPayment(d.suggestion))
    }

    // CR 702.51a, 107.4b: a creature of any colour is tapped rather than a generic mana of X paid: no mana is spent on it
    @Test
    fun creaturesConvokeForARestrictedX() {
        scenario {
            alice.battlefield("Swamp", "Mountain", ox, ox)
            alice.hand(convoked)
            alice.casts(convoked, target = "bob", x = 2)
            playOut()
            expect { bob.life shouldBe 18; alice.life shouldBe 22; ox.tapped shouldBe true }
        }
        // but not for {B}, which a green creature can't pay for
        scenario {
            alice.battlefield("Mountain", "Mountain", ox, ox)
            alice.hand(convoked)
            alice.casts(convoked, target = "bob", x = 2)
            cantPay()
        }
    }

    // CR 601.2h: mana spent on X is black, whatever else the creatures pay for
    @Test
    fun otherManaStillCantBeSpentOnXBesideConvoke() = scenario {
        alice.battlefield("Swamp", "Mountain", "Mountain", ox)
        alice.hand(convoked)
        assertFailsWith<IllegalArgumentException> { alice.casts(convoked, target = "bob", x = 2, paying = listOf("Swamp", "Mountain", "Mountain", ox)) }
    }

    // CR 702.126a, 107.4b: an artifact is tapped for each of X's mana
    @Test
    fun artifactsImproviseForARestrictedX() = scenario {
        alice.battlefield("Swamp", "Mountain", lantern, lantern)
        alice.hand(improvised)
        alice.casts(improvised, target = "bob", x = 2)
        playOut()
        expect { bob.life shouldBe 18; lantern.tapped shouldBe true }
    }

    // CR 702.66a, 107.4b: a card is exiled from the graveyard for each of X's mana
    @Test
    fun cardsAreDelvedForARestrictedX() = scenario {
        alice.battlefield("Swamp", "Mountain")
        alice.graveyard(ox, lantern)
        alice.hand(delved)
        alice.casts(delved, target = "bob", x = 2)
        playOut()
        expect { bob.life shouldBe 18; alice.exile has ox; alice.exile has lantern }
    }

    // CR 107.4b: X isn't {B}, so "for each {B} in a cost, you may pay 2 life" pays for the {B} only
    @Test
    fun lifeForBlackManaDoesntPayARestrictedX() {
        scenario {
            alice.battlefield(regent, "Swamp", "Swamp", "Mountain")
            alice.hand(convoked)
            alice.casts(convoked, target = "bob", x = 2)
            val pay = decision<Decision.ManaPayment>()
            assertEquals(1, pay.options.count { it is ManaUse.Life })
            answer(Answer.ManaPayment(pay.suggestion))
            playOut()
            expect { bob.life shouldBe 18; alice.life shouldBe 20 }
        }
        scenario {
            alice.battlefield(regent, "Swamp", "Mountain")
            alice.hand(convoked)
            alice.casts(convoked, target = "bob", x = 2)
            cantPay()
        }
        // an ability that says it in its text
        scenario {
            alice.battlefield(regent, swarm, "Swamp")
            alice.activates(swarm, x = 2)
            val pay = decision<Decision.ManaPayment>()
            assertTrue(pay.suggestion.isEmpty() && pay.options.none { it is ManaUse.Life })
        }
    }

    // CR 106.6, 107.4b: black mana that can't pay generic mana costs can't be spent on X, though it pays {B}
    @Test
    fun blackManaNotForGenericCostsDoesntPayARestrictedX() = scenario {
        alice.battlefield(font, "Mountain")
        alice.hand(convoked)
        alice.casts(convoked, target = "bob", x = 1)
        cantPay()
    }

    // CR 702.132a: X is part of the generic mana another player may pay; black mana they pay is spent on X first, which leaves the easiest to pay
    @Test
    fun anotherPlayerPaysForARestrictedX() = scenario(players = 3) {
        alice.battlefield("Swamp", "Mountain")
        alice.hand(shared)
        bob.battlefield("Swamp", "Swamp", "Swamp", "Mountain")
        alice.casts(shared, target = "carol", x = 3, option = "bob")
        assertEquals(4, decision<Decision.ChooseNumber>().max)
        bob.answers(Answer.Number(3))
        val pay = decision<Decision.ManaPayment>()
        assertEquals("{1}{B}{B}", pay.cost.shown().toString())
        answer(Answer.ManaPayment(pay.options.filter { u -> u is ManaUse.Ability && u.color == arcanum.api.Color.Black }))
        paysAsSuggested(alice, "{1}{B}")
        playOut()
        expect { carol.life shouldBe 17; alice.life shouldBe 23 }
    }

    // CR 702.132a, 601.2h: the restriction holds for the assisting player's mana: with one Swamp and two Mountains they pay for {1} and one of X
    @Test
    fun theAssistingPlayerSpendsOnlyBlackManaOnX() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(shared)
        bob.battlefield("Swamp", "Mountain", "Mountain")
        alice.casts(shared, target = "carol", x = 3, option = "bob")
        assertEquals(2, decision<Decision.ChooseNumber>().max)
        bob.answers(Answer.Number(2))
        paysAsSuggested(bob, "{1}{B}")
        paysAsSuggested(alice, "{B}{B}{B}")
        playOut()
        expect { carol.life shouldBe 17 }
    }
}
