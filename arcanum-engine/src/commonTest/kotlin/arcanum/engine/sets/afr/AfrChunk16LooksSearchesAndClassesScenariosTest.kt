package arcanum.engine.sets.afr

import arcanum.api.Color
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test

/**
 * AFR chunk 16: a Class whose level 3 returns a creature and gains life equal to its toughness (under a life-gain replacement and
 * a life-gain trigger from the same Class), a creature that is returned to hand when it becomes blocked, a blink at the end step, and a
 * land that reveals a card as it enters. The cards are invented, with the real cards' oracle text.
 */
class AfrChunk16LooksSearchesAndClassesScenariosTest {
    private val healer = Cards.invent("Healer Class", "{W}", "Enchantment — Class", """
        (Gain the next level as a sorcery to add its ability.)
        If you would gain life, you gain that much life plus 1 instead.
        {3}{W}: Level 2
        Whenever you gain life, put a +1/+1 counter on target creature you control.
        {4}{W}: Level 3
        When this Class becomes level 3, return target creature card from your graveyard to the battlefield. You gain life equal to that creature's toughness.
    """)
    private val brute = Cards.invent("Ashen Brute Afr16", "{2}{R}", "Creature — Ogre", "", "5/3")
    private val savant = Cards.invent("Mindflayer Savant", "{1}{U}{U}", "Legendary Creature — Horror", """
        Whenever a creature you control becomes blocked, you may return it to its owner's hand.
        Whenever one or more creatures you control deal combat damage to a player, draw a card.
    """, "3/2")
    private val bear = Cards.invent("Plain Burrow Cub Afr16", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ring = Cards.invent("Blinking Ring", "{3}{W}", "Enchantment",
        "At the beginning of your end step, exile up to one target artifact or creature you control, then return that card to the battlefield under its owner's control.")
    private val cleric = Cards.invent("Hearthside Cleric Afr16", "{1}{W}", "Creature — Human Cleric",
        "When this creature enters, you gain 2 life.", "1/1")
    private val shrine = Cards.invent("Hoard Shrine", null, "Land", """
        As this land enters, you may reveal a Dragon card from your hand. This land enters tapped unless you revealed a Dragon card this way or you control a Dragon.
        As this land enters, choose a color.
        {T}: Add one mana of the chosen color.
    """)
    private val wyrm = Cards.invent("Ember Wyrm Afr16", "{3}{R}", "Creature — Dragon", "", "3/3")

    // CR 717.2a, 400.7, 614.1 (+1 life), 603.2: the life gained is the returned creature's toughness (3), plus 1 from the replacement,
    // not the Class's (it is not a creature)
    @Test
    fun levelThreeGainsLifeEqualToTheReturnedCreaturesToughness() = scenario {
        alice.battlefield(healer, "Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.graveyard(brute)
        alice.activates(healer, ability = 0)
        resolveAll()
        alice.activates(healer, ability = 1)
        playOut("Ashen Brute Afr16")
        expect {
            alice.battlefield has brute
            alice.life shouldBe 24
        }
    }

    // CR 509.3d (becomes blocked), 603.2
    @Test
    fun blockedCreatureGoesBackToHand() = scenario {
        alice.battlefield(savant, bear)
        bob.battlefield("Plains")
        bob.battlefield(Cards.invent("Wall of Afr16", "{1}{W}", "Creature — Wall", "", "0/4"))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks("Wall of Afr16" to "Plain Burrow Cub Afr16")
        playOut()
        expect { alice.hand has bear }
    }

    // CR 400.7: the blinked creature is a new object and enters again; CR 110.2: under its owner's control
    @Test
    fun endStepBlinkTriggersEntersAgain() = scenario {
        alice.battlefield(ring, cleric)
        advanceTo(TurnStep.End)
        playOut("Hearthside Cleric Afr16")
        expect { alice.life shouldBe 22; alice.battlefield has cleric }
    }

    // CR 115.1d (up to one): nothing needs to be chosen
    @Test
    fun endStepBlinkMayChooseNothing() = scenario {
        alice.battlefield(ring, cleric)
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.life shouldBe 20 }
    }

    // CR 614.12, 701.16: revealing a Dragon card from hand keeps the land untapped
    @Test
    fun revealingADragonKeepsTheLandUntapped() = scenario {
        alice.hand(shrine, wyrm)
        alice.plays(shrine)
        enterShrine("Ember Wyrm Afr16")
        expect { card(shrine).tapped shouldBe false }
    }

    // CR 614.12: no Dragon revealed and none controlled: tapped
    @Test
    fun withoutADragonTheLandEntersTapped() = scenario {
        alice.hand(shrine)
        alice.plays(shrine)
        enterShrine()
        expect { card(shrine).tapped shouldBe true }
    }

    // CR 614.12: controlling a Dragon is enough
    @Test
    fun controllingADragonKeepsTheLandUntapped() = scenario {
        alice.battlefield(wyrm)
        alice.hand(shrine)
        alice.plays(shrine)
        enterShrine()
        expect { card(shrine).tapped shouldBe false }
    }

    private fun arcanum.engine.scenario.Scenario.enterShrine(reveal: String? = null) {
        var guard = 10
        while (guard-- > 0) {
            when (val d = pending) {
                is Decision.ChooseObjects -> if (reveal != null) alice.chooses(reveal) else answer(Answer.Objects(emptyList()))
                is Decision.ChooseColor -> answer(Answer.ColorChoice(Color.Red))
                is Decision.OrderTriggers, is Decision.ChooseOption -> playOut()
                else -> return
            }
        }
    }
}
