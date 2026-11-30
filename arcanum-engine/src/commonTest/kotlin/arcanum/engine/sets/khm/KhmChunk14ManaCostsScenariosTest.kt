package arcanum.engine.sets.khm

import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dgm.ownAlternative
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * KHM chunk 14: costs that name the caster's own objects. What the engine hadn't played: a sacrifice cost that offers only the caster's own
 * creatures, an exile cost (additional or alternative) that offers only the caster's own graveyard, a revealed Giant or {2} as an additional
 * cost, and a snow-land count and snow mana as a cost.
 */
class KhmChunk14ManaCostsScenariosTest {
    private val rites = Cards.invent("Khm14 Last Rites", "{B}", "Instant", "As an additional cost to cast this spell, sacrifice a creature.\nDraw two cards.")
    private val fall = Cards.invent("Khm14 Heavy Fall", "{B}", "Sorcery",
        "As an additional cost to cast this spell, exile a creature card from your graveyard.\nTarget creature gets -3/-3 until end of turn.")
    private val maiden = Cards.invent("Khm14 Shield Maiden", "{3}{W}", "Creature — Angel Warrior",
        "You may pay {1}{W} and exile a creature card from your graveyard rather than pay this spell's mana cost.\nFlying", "3/2")
    private val elementalist = Cards.invent("Khm14 Frost Elementalist", "{5}{U}{U}", "Creature — Giant Wizard",
        "As an additional cost to cast this spell, reveal a Giant card from your hand or pay {2}.\nWhenever this creature attacks, you may cast an instant or sorcery spell from your hand without paying its mana cost.", "8/8")
    private val bear = Cards.invent("Khm14 Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Khm14 Plain Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val giant = Cards.invent("Khm14 Hill Giant", "{3}{R}", "Creature — Giant", "", "5/5")
    private val priest = Cards.invent("Khm14 Grave Priest", "{1}{B}", "Snow Creature — Zombie Cleric",
        "{T}, Sacrifice this creature: Target creature gets -X/-X until end of turn, where X is the number of snow lands you control. Activate only as a sorcery.", "0/4")
    private val isle = Cards.invent("Khm14 Rime Isle", null, "Snow Land", "{T}: Add {U}.")
    private val troll = Cards.invent("Khm14 Ice Troll", "{2}{G}", "Snow Creature — Troll Warrior",
        "{S}{S}: This creature gets +2/+0 and gains indestructible until end of turn. Tap it.", "2/3")

    private fun arcanum.engine.scenario.Scenario.payTheSuggestion() {
        answer(arcanum.engine.decision.Answer.ManaPayment((pending as Decision.ManaPayment).suggestion))
    }

    private fun Decision.ChooseObjects.has(id: arcanum.engine.state.ObjectId) = id in options

    // CR 701.21a: only a permanent its controller controls can be sacrificed, so the opponents' creatures aren't offered
    @Test
    fun sacrificeCostOffersOnlyYourOwnCreatures() = scenario(players = 3) {
        alice.battlefield("Swamp", bear, ogre)
        alice.hand(rites)
        alice.library("Island", "Island", "Island")
        bob.battlefield(giant)
        carol.battlefield(giant)
        alice.casts(rites)
        val d = pending as Decision.ChooseObjects
        assertTrue(d.has(card(bear)) && d.has(card(ogre)))
        assertFalse(d.options.any { it == card(giant) || it == card(giant, 1) })
        alice.chooses(bear)
        payTheSuggestion()
        resolveAll()
        expect {
            alice.graveyard has bear
            alice.battlefield has ogre
            alice.graveyard has rites
        }
        assertEquals(2, alice.hand.names.size)
    }

    // CR 118.8, 406.3: "from your graveyard": an opponent's graveyard isn't offered; -3/-3 kills the target
    @Test
    fun exileAdditionalCostOffersOnlyYourOwnGraveyard() = scenario(players = 3) {
        alice.battlefield("Swamp")
        alice.hand(fall)
        alice.graveyard(bear, ogre)
        bob.graveyard(giant)
        carol.battlefield(bear)
        alice.casts(fall, target = "Khm14 Plain Bear")
        val d = pending as Decision.ChooseObjects
        assertFalse(d.options.any { it == card(giant) })
        assertEquals(2, d.options.size)
        alice.chooses(ogre)
        payTheSuggestion()
        resolveAll()
        expect {
            alice.exile has ogre
            alice.graveyard has bear
        }
    }

    // CR 118.9, 118.8: {1}{W} and an exiled creature card of your own graveyard instead of {3}{W}
    @Test
    fun alternativeCostExilesYourOwnCreatureCard() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains")
        alice.hand(maiden)
        alice.graveyard(bear)
        bob.graveyard(giant)
        alice.casts(maiden, way = ownAlternative(maiden))
        resolveAll()
        expect {
            alice.battlefield has maiden
            alice.exile has bear
            bob.graveyard has giant
        }
    }

    // CR 118.9: the alternative cost can't be used with no creature card in your own graveyard (only an opponent's)
    @Test
    fun alternativeCostNeedsYourOwnGraveyard() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.hand(maiden)
        bob.graveyard(giant)
        val ways = arcanum.engine.Engine.options(state, alice.id).filterIsInstance<arcanum.engine.input.Input.Cast>().filter { it.card == card(maiden) }
        assertTrue(ways.all { it.way.alternative == null })
    }

    // CR 701.20a, 118.8: reveal a Giant card from the hand instead of paying {2}; the revealed card stays in the hand
    @Test
    fun revealAGiantInsteadOfPayingTwo() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(elementalist, giant)
        alice.casts(elementalist, option = "Reveal", choosing = listOf(giant))
        resolveAll()
        expect {
            alice.battlefield has elementalist
            alice.hand has giant
        }
    }

    // CR 118.8: or pay {2} more (nine mana in all)
    @Test
    fun payTwoMoreInsteadOfRevealing() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(elementalist)
        alice.casts(elementalist, option = "{2}")
        resolveAll()
        expect { alice.battlefield has elementalist }
    }

    // CR 701.21a, 107.3: -X/-X where X is the number of snow lands you control (not the opponent's)
    @Test
    fun priestCountsYourSnowLands() = scenario(players = 3) {
        alice.battlefield(priest, isle, isle, "Island")
        bob.battlefield(ogre, isle, isle, isle)
        alice.activates(priest, target = "Khm14 Plain Ogre")
        resolveAll()
        expect {
            alice.graveyard has priest
            bob.battlefield has ogre
            "Khm14 Plain Ogre".power shouldBe 1
            "Khm14 Plain Ogre".toughness shouldBe 1
        }
    }

    // CR 106.1 ({S} paid only with snow sources): two snow lands pay {S}{S}; the creature gets +2/+0, indestructible and taps
    @Test
    fun icehideTrollPaidWithSnowMana() = scenario {
        alice.battlefield(troll, isle, isle)
        alice.activates(troll)
        resolveAll()
        expect {
            "Khm14 Ice Troll".power shouldBe 4
            "Khm14 Ice Troll".toughness shouldBe 3
            "Khm14 Ice Troll".tapped shouldBe true
        }
    }
}
