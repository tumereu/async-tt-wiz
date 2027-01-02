package arcanum.engine.sets.zen

import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The ZEN card with an optional colour choice and the one that stops creatures without trample, played: invented names with the real cards' oracle text. */
class ZenChunk08ApplyScenariosTest {
    private val evangel = Cards.invent("Kethra Evangel", "{2}{W}", "Creature — Human Cleric Ally",
        "Whenever this creature or another Ally you control enters, you may choose a color. If you do, Allies you control gain protection from the chosen color until end of turn.", "2/3")
    private val brambletangle = Cards.invent("Brambletangle", "{1}{G}", "Instant",
        "Prevent all combat damage that would be dealt this turn by creatures without trample.")

    private val reckoning = Cards.invent("Sudden Reckoning of Hues", "{X}{3}{R}", "Sorcery",
        "Choose a color. Sudden Reckoning of Hues deals X damage to each creature of the chosen color.")

    private val novice = Cards.invent("Kethra Novice", "{W}", "Creature — Human Ally", "", "1/1")
    private val banner = Cards.invent("Kethra Oathbanner", "{2}", "Kindred Artifact — Ally", "")
    private val latecomer = Cards.invent("Kethra Latecomer", "{W}", "Creature — Human Ally", "", "1/2")
    private val turncoat = Cards.invent("Kethra Turncoat", "{W}", "Creature — Human Ally", "", "2/1")
    private val aurochs = Cards.invent("Hookhorn Aurochs", "{3}{G}", "Creature — Ox", "Trample", "4/4")
    private val surge = Cards.invent("Hookhorn Surge", "{G}", "Instant", "Target creature gains trample until end of turn.")

    /** What [player], given priority, may target with [name]; it is then cast at [at]. */
    private fun Scenario.targetsOf(player: ScenarioPlayer, name: String, at: String): Set<String> {
        while (state.priority.holder != player.id) passPriority()
        player.casts(name)
        val options = decision<Decision.Targets>().options
        val offered = listOf("alice", "bob", "carol", evangel, novice, latecomer, turncoat, Plain.bear).filter { target(it) in options }.toSet()
        answer(Answer.Targets(listOf(target(at))))
        playOut()
        return offered
    }

    // CR 608.2c, 608.2d: choosing a colour is the optional action, and "if you do" follows it; CR 702.16b: each choice protects the Allies you
    // control then (CR 611.2c) from its own colour, an earlier one still from the earlier colour; declined, nobody gains anything
    @Test
    fun evangelProtectsYourAlliesFromEachColorChosen() = scenario(players = 3) {
        alice.battlefield(evangel, Plain.bear)
        alice.hand(novice, banner, latecomer)
        bob.battlefield("Mountain", "Swamp", turncoat)
        bob.hand(Plain.shock, Plain.doom)
        for ((ally, color) in listOf(novice to Color.Red, banner to Color.Black)) {
            alice.castsWithoutCosts(ally)
            playOut()
            decision<Decision.ChooseColor>()
            answer(Answer.ColorChoice(color))
            playOut()
        }
        alice.castsWithoutCosts(latecomer)
        playOut(may = false)
        assertNull(pending)
        expect {
            evangel hasKeyword Keyword.Protection
            novice hasKeyword Keyword.Protection
            banner hasKeyword Keyword.Protection
            latecomer lacksKeyword Keyword.Protection
            turncoat lacksKeyword Keyword.Protection
            Plain.bear lacksKeyword Keyword.Protection
        }
        assertEquals(setOf("alice", "bob", "carol", latecomer, turncoat, Plain.bear), targetsOf(bob, Plain.shock, "carol"))
        assertEquals(setOf(latecomer, turncoat, Plain.bear), targetsOf(bob, Plain.doom, latecomer))
    }

    // CR 608.2c, 608.2d: the color chosen as it resolves, whoever's creatures have it
    @Test
    fun reckoningDamagesTheCreaturesOfTheColorChosen() = scenario(players = 3) {
        alice.battlefield(Plain.bear, Plain.ogre)
        alice.hand(reckoning)
        bob.battlefield(Plain.elf, Plain.turtle)
        carol.battlefield(Plain.giant)
        alice.castsWithoutCosts(reckoning, x = 2)
        allPass()
        answer(Answer.ColorChoice(Color.Green))
        expect {
            alice.graveyard has Plain.bear
            bob.graveyard has Plain.elf
            Plain.giant.view.obj?.damage shouldBe 2
            Plain.ogre.view.obj?.damage shouldBe 0
            Plain.turtle.view.obj?.damage shouldBe 0
        }
    }

    // CR 615.1a, 609.7b: damage to players and creatures alike, whoever's creature deals it, judged as it would be dealt (one given trample
    // later deals its damage); only combat damage
    @Test
    fun brambletangleStopsCombatDamageOfCreaturesWithoutTrample() = scenario {
        alice.battlefield(Plain.ogre, Plain.giant, aurochs, Plain.pinger)
        alice.hand(surge)
        bob.battlefield(Plain.bear)
        bob.hand(brambletangle)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.ogre, Plain.giant, aurochs)
        bob.castsWithoutCosts(brambletangle)
        playOut()
        alice.castsWithoutCosts(surge, target = Plain.giant)
        playOut()
        alice.activates(Plain.pinger, target = "bob")
        playOut()
        expect { bob.life shouldBe 19 }
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.bear to aurochs)
        allPass()
        answer(Answer.Division(listOf(Share(target(Plain.bear), 2), Share(target("bob"), 2))))
        expect {
            // 5 of the giant, 2 of the aurochs, none of the ogre
            bob.life shouldBe 12
            bob.graveyard has Plain.bear
            aurochs.view.obj?.damage shouldBe 0
        }
    }
}
