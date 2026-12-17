package arcanum.engine.sets.m20

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.abilityIndex
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test

/**
 * M20 chunk 05, played: a life-gain replacement with a life threshold, entering with counters, entering tapped with a life gain,
 * "as it enters, choose a color / creature type", seven lands with different names, and a land that sacrifices two lands as it enters.
 * The cards are invented, with the real cards' oracle text.
 */
class M20Chunk05ReplacementScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val angel = Cards.invent("Radiant Vitalist", "{2}{W}", "Creature — Angel", """
        Flying
        If you would gain life, you gain that much life plus 1 instead.
        This creature gets +2/+2 as long as you have 25 or more life.
    """, "2/2")
    private val balm = Cards.invent("Tidy Balm", "{W}", "Instant", "You gain 2 life.")
    private val troll = Cards.invent("Barkscale Brute M20", "{G}{G}", "Creature — Troll", """
        This creature enters with a +1/+1 counter on it.
        {1}, Remove a +1/+1 counter from this creature: This creature gains hexproof until end of turn. (It can't be the target of spells or abilities your opponents control.)
    """, "2/2")
    private val knight = Cards.invent("Prism Sentry", "{3}", "Artifact Creature — Knight", """
        Vigilance (Attacking doesn't cause this creature to tap.)
        As this creature enters, choose a color.
        Whenever you cast a spell of the chosen color, put a +1/+1 counter on this creature.
    """, "1/1")
    private val greenSpell = Cards.invent("Verdant Whisper M20", "{G}", "Instant", "You gain 1 life.")
    private val redSpell = Cards.invent("Ember Whisper", "{R}", "Instant", "You gain 1 life.")
    private val icon = Cards.invent("Banner of Lineage", "{3}", "Artifact", """
        As this artifact enters, choose a creature type.
        Creatures you control of the chosen type get +1/+1.
        {3}, {T}: Look at the top three cards of your library. You may reveal a creature card of the chosen type from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
    """)
    private val bear = Cards.invent("Hollow Cub M20", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Hollow Ogre M20", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val captain = Cards.invent("Standard Marshal M20", "{4}{W}", "Creature — Human Soldier", """
        Vigilance (Attacking doesn't cause this creature to tap.)
        This creature enters with a +1/+1 counter on it for each other creature you control.
    """, "2/2")
    private val field = Cards.invent("Grave Meadow", null, "Land", """
        This land enters tapped.
        {T}: Add {C}.
        Whenever this land or another land you control enters, if you control seven or more lands with different names, create a 2/2 black Zombie creature token.
    """)
    private val oddLand = Cards.invent("Quiet Hollow", null, "Land", "{T}: Add {C}.")
    private val lotus = Cards.invent("Petal Garden", null, "Land", """
        Hexproof
        This land enters tapped.
        When this land enters, sacrifice two lands.
        {T}: Add three mana of any one color.
    """)
    private val bolt = Cards.invent("Triple Ember", "{R}{R}{R}", "Instant", "You gain 3 life.")

    private val gainPairs = listOf("B" to "R", "G" to "W", "U" to "B", "B" to "G", "R" to "G", "W" to "B", "U" to "R", "G" to "U", "W" to "U", "R" to "W")

    private fun Scenario.resolveAll() {
        var guard = 40
        while (state.stack.isNotEmpty() && pending == null && guard-- > 0) allPass()
    }

    // CR 614.1 (replacement), 119.1: 2 life becomes 3
    @Test
    fun lifeGainIsIncreasedByOne() = scenario {
        alice.battlefield("Plains", angel)
        alice.hand(balm)
        alice.casts(balm)
        resolveAll()
        expect { alice.life shouldBe 23 }
    }

    // CR 604.1, 613.4c: +2/+2 only while at 25 or more life; the gain from 24 (1 + 1 plus 1 more) is replaced first
    @Test
    fun angelGrowsAtTwentyFiveLife() = scenario {
        alice.battlefield("Plains", angel)
        alice.hand(balm)
        expect { angel.power shouldBe 2 }
        alice.life = 22
        alice.casts(balm)
        resolveAll()
        expect {
            alice.life shouldBe 25
            angel.power shouldBe 4
            angel.toughness shouldBe 4
        }
    }

    // CR 614.1c (enters with a counter), 122.1, 702.11 (hexproof), 118.12-like cost: removing the counter is a cost
    @Test
    fun trollEntersWithACounterAndGainsHexproofByRemovingIt() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(troll)
        alice.casts(troll)
        resolveAll()
        expect {
            troll.counters(p1p1) shouldBe 1
            troll.power shouldBe 3
            troll lacksKeyword Keyword.Hexproof.kind
        }
        alice.activates(troll, ability = abilityIndex(troll, "Remove a +1/+1 counter"))
        resolveAll()
        expect {
            troll.counters(p1p1) shouldBe 0
            troll.power shouldBe 2
            troll hasKeyword Keyword.Hexproof.kind
        }
    }

    // CR 614.1c, 603.6a (the life gain is a trigger of entering), 305.1: ten gain lands enter tapped and gain 1 life
    @Test
    fun gainLandsEnterTappedAndGainLife() {
        gainPairs.forEachIndexed { i, (a, b) ->
            val land = Cards.invent("Gain Hollow ${'A' + i}", null, "Land", """
                This land enters tapped.
                When this land enters, you gain 1 life.
                {T}: Add {$a} or {$b}.
            """)
            scenario {
                alice.hand(land)
                alice.plays(land)
                resolveAll()
                expect {
                    land.tapped shouldBe true
                    alice.life shouldBe 21
                }
            }
        }
    }

    // CR 614.12, 607.2d, 603.2: only a spell of the chosen color (green) grows it; a red one doesn't
    @Test
    fun knightGrowsForSpellsOfTheChosenColor() = scenario {
        alice.battlefield("Forest", "Mountain", "Plains", "Plains", "Plains")
        alice.hand(knight, greenSpell, redSpell)
        alice.casts(knight, paying = listOf("Plains", "Plains", "Plains"))
        resolveAll()
        answer(Answer.ColorChoice(Color.Green))
        resolveAll()
        alice.casts(redSpell)
        resolveAll()
        expect { knight.counters(p1p1) shouldBe 0 }
        alice.casts(greenSpell)
        resolveAll()
        expect {
            knight.counters(p1p1) shouldBe 1
            knight.power shouldBe 2
            knight hasKeyword Keyword.Vigilance.kind
        }
    }

    // CR 614.12, 607.2d, 205.3m: only Bears get +1/+1; the look finds the chosen type among the top three, the rest go to the bottom
    @Test
    fun iconPumpsAndFindsTheChosenType() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains", bear, ogre)
        alice.hand(icon)
        alice.library("Island", ogre, bear, "Swamp")
        alice.casts(icon)
        resolveAll()
        answer(Answer.SubtypeChoice(Subtype("Bear")))
        resolveAll()
        expect {
            bear.power shouldBe 3
            ogre.power shouldBe 3
        }
        alice.activates(icon, ability = 0)
        playOut(bear)
        expect {
            alice.hand has bear
            alice.library.size shouldBe 3
        }
    }

    // CR 614.1c, 122.1: one counter for each other creature (two), so 2/2 becomes 4/4
    @Test
    fun captainEntersWithACounterForEachOtherCreature() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", bear, ogre)
        bob.battlefield(ogre)
        alice.hand(captain)
        alice.casts(captain)
        resolveAll()
        expect {
            captain.counters(p1p1) shouldBe 2
            captain.power shouldBe 4
        }
    }

    private val sixDifferent = listOf("Plains", "Island", "Swamp", "Mountain", "Forest", oddLand)

    // CR 201.2, 603.4: the Field is the seventh land with a different name; a Zombie token is created as it enters
    @Test
    fun fieldCreatesAZombieAtSevenDifferentNames() = scenario {
        alice.battlefield(*sixDifferent.toTypedArray())
        alice.hand(field)
        alice.plays(field)
        playOut()
        expect {
            field.tapped shouldBe true
            state.battlefield.count { state.obj(it)?.token == true } shouldBe 1
        }
    }

    // CR 201.2, 603.4: six names only (a duplicate doesn't count twice): no Zombie
    @Test
    fun fieldCreatesNothingAtSixDifferentNames() = scenario {
        alice.battlefield("Plains", "Island", "Swamp", "Mountain", "Forest", "Forest")
        alice.hand(field)
        alice.plays(field)
        playOut()
        expect { state.battlefield.count { state.obj(it)?.token == true } shouldBe 0 }
    }

    // CR 603.4, 201.2: with the Field already in play, another land entering is the seventh name
    @Test
    fun anotherLandEnteringTriggersTheField() = scenario {
        alice.battlefield(field, "Plains", "Island", "Swamp", "Mountain", "Forest")
        alice.hand(oddLand)
        alice.plays(oddLand)
        playOut()
        expect { state.battlefield.count { state.obj(it)?.token == true } shouldBe 1 }
    }

    // CR 614.1c, 603.6a, 701.21 (sacrifice), 702.11: enters tapped, then two lands are sacrificed
    @Test
    fun lotusFieldEntersTappedAndSacrificesTwoLands() = scenario {
        alice.battlefield("Forest", "Island", "Plains")
        alice.hand(lotus)
        alice.plays(lotus)
        playOut("Forest", "Island")
        expect {
            lotus.tapped shouldBe true
            lotus hasKeyword Keyword.Hexproof.kind
            alice.graveyard has "Forest"
            alice.graveyard has "Island"
            alice.battlefield has "Plains"
        }
    }

    // CR 106.1, 605.1a: three mana of one color, which pays {R}{R}{R}
    @Test
    fun lotusFieldAddsThreeManaOfOneColor() = scenario {
        alice.battlefield(lotus)
        alice.hand(bolt)
        alice.activates(lotus, color = Color.Red)
        expect { alice.pool.size shouldBe 3 }
        alice.casts(bolt)
        resolveAll()
        expect { alice.life shouldBe 23 }
    }
}
