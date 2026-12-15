package arcanum.engine.sets.m21

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test

/** Chunk 13 of M21 played: an "instead" life gain, a gain-and-draw spell, an anthem, an opponents-only penalty, an attackers-only bonus and a drawn-two-cards condition. */
class M21Chunk13LifeAndPowerToughnessScenariosTest {
    private val recovery = Cards.invent("Hardy Recovery", "{G}", "Instant", "You gain 4 life. If a creature died this turn, you gain 8 life instead.")
    private val restoration = Cards.invent("Bright Restoration", "{1}{W}", "Instant", "You gain 3 life.\nDraw a card.")
    private val anthem = Cards.invent("Gilded Anthem", "{1}{W}{W}", "Enchantment", "Creatures you control get +1/+1.")
    private val leviathan = Cards.invent("Tide Leviathan", "{5}{U}{U}", "Creature — Whale", """
        Creatures your opponents control get -1/-0.
        {1}{U}, Discard this card: Look at the top two cards of your library. Put one of them into your hand and the other into your graveyard.
    """, "7/7")
    private val wall = Cards.invent("Bannered Wall", "{2}{W}", "Creature — Wall", "Defender (This creature can't attack.)\nAttacking creatures you control get +1/+0.", "0/3")
    private val treant = Cards.invent("Learned Treant", "{3}{G}{G}", "Creature — Treefolk Druid", """
        Reach (This creature can block creatures with flying.)
        As long as you've drawn two or more cards this turn, this creature gets +0/+2 and has vigilance. (Attacking doesn't cause it to tap.)
    """, "4/4")
    private val study = Cards.invent("Patient Study", "{U}", "Sorcery", "Draw two cards.")

    // CR 608.2c, 700.4: with no creature dead the spell gains 4
    @Test
    fun recoveryGainsFourWhenNothingDied() = scenario {
        alice.battlefield("Forest")
        alice.hand(recovery)
        alice.casts(recovery)
        playOut()
        expect { alice.life shouldBe 24 }
    }

    // CR 608.2c, 700.4: a creature that died earlier this turn makes it 8, not 4 + 8
    @Test
    fun recoveryGainsEightWhenACreatureDied() = scenario {
        alice.battlefield("Forest", "Swamp")
        alice.hand(recovery, Plain.doom)
        bob.battlefield(Plain.bear)
        alice.casts(Plain.doom, target = Plain.bear)
        playOut()
        alice.casts(recovery)
        playOut()
        expect {
            bob.graveyard has Plain.bear
            alice.life shouldBe 28
        }
    }

    // CR 119.1, 121.1: both halves happen
    @Test
    fun restorationGainsLifeAndDraws() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.hand(restoration)
        alice.library("Island")
        alice.casts(restoration)
        playOut()
        expect {
            alice.life shouldBe 23
            alice.hand has "Island"
        }
    }

    // CR 613.4c: your creatures only
    @Test
    fun anthemPumpsOnlyYourCreatures() = scenario {
        alice.battlefield(anthem, Plain.bear)
        bob.battlefield(Plain.ogre)
        expect {
            Plain.bear.power shouldBe 3
            Plain.bear.toughness shouldBe 3
            Plain.ogre.power shouldBe 3
        }
    }

    // CR 613.4c, 102.2: every opponent's creatures shrink in a three-player game, yours does not
    @Test
    fun leviathanShrinksEveryOpponentsCreatures() = scenario(players = 3) {
        alice.battlefield(leviathan, Plain.bear)
        bob.battlefield(Plain.ogre)
        carol.battlefield(Plain.giant)
        expect {
            Plain.bear.power shouldBe 2
            Plain.ogre.power shouldBe 2
            Plain.giant.power shouldBe 4
            Plain.ogre.toughness shouldBe 3
        }
    }

    // CR 613.4c, 506.4: only attackers get +1/+0
    @Test
    fun wallPumpsAttackersOnly() = scenario {
        alice.battlefield(wall, Plain.ogre, Plain.bear)
        expect { Plain.ogre.power shouldBe 3 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.ogre)
        expect {
            Plain.ogre.power shouldBe 4
            Plain.bear.power shouldBe 2
            wall.power shouldBe 0
        }
    }

    // CR 611.3a, 121.1: one drawn card is not enough; two drawn cards make 4/6 with vigilance (audit: one event per card)
    @Test
    fun treantGrowsAfterDrawingTwoCards() = scenario {
        alice.battlefield(treant, "Island")
        alice.hand(study)
        alice.library("Forest", "Plains", "Swamp")
        expect {
            treant.toughness shouldBe 4
            treant lacksKeyword Keyword.Vigilance
        }
        alice.casts(study)
        playOut()
        expect {
            treant.toughness shouldBe 6
            treant hasKeyword Keyword.Vigilance
        }
    }
}
