package arcanum.engine.sets.mid

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertTrue

/** MID chunk 16: what the engine hadn't played among its power, counter, enters-tapped, reveal and name cards: a typal lord, a mana
 * ability of any colour, a dies trigger on itself or another creature, the unless-two-other-lands land, enters-with-counters from life
 * lost with three players, a named card's activated abilities, and a planeswalker that reveals, puts lands, makes a token and returns
 * permanents. Invented names carry the oracle text of the real cards. */
class MidChunk16ModifyPtMovePutCountersReplacementRevealSetPtTapScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val skaab = Cards.invent("Mid16 Needleknit Reaver", "{U}{B}", "Creature — Zombie Soldier", "Other Zombies you control get +1/+0.", "2/3")
    private val zombie = Cards.invent("Mid16 Zombie", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val human = Cards.invent("Mid16 Human", "{1}{W}", "Creature — Human", "", "2/2")
    private val scarecrow = Cards.invent("Mid16 Waymarker Scarecrow", "{4}", "Artifact Creature — Scarecrow", """
        When this creature enters, exile up to one target card from a graveyard.
        {2}: Add one mana of any color.
    """, "3/4")
    private val outrider = Cards.invent("Mid16 Marshal's Scout", "{3}{W}", "Creature — Human Knight",
        "Whenever this creature or another creature you control dies, put a +1/+1 counter on target creature you control.", "2/4")
    private val doom = Cards.invent("Mid16 Doom", "{B}", "Instant", "Destroy target creature.")
    private val shock = Cards.invent("Mid16 Shock", "{R}", "Instant", "Mid16 Shock deals 2 damage to any target.")
    private val dunes = Cards.invent("Mid16 Hollow Dunes", null, "Land", """
        This land enters tapped unless you control two or more other lands.
        {T}: Add {W} or {U}.
    """)
    private val brute = Cards.invent("Mid16 Carrion Brute", "{2}{B}{G}", "Creature — Zombie Bear", """
        Trample
        This creature enters with a +1/+1 counter on it for each creature that died this turn.
    """, "4/3")
    private val warlord = Cards.invent("Mid16 Nightrider Warlord", "{4}{R}", "Creature — Vampire Knight", """
        Trample
        This creature enters with a +1/+1 counter on it if an opponent lost life this turn.
    """, "5/4")
    private val pin = Cards.invent("Mid16 Naming Pin", "{1}", "Artifact", """
        As this artifact enters, choose a card name.
        Activated abilities of sources with the chosen name can't be activated unless they're mana abilities.
    """)
    private val tinker = Cards.invent("Mid16 Tinker", "{1}", "Artifact", "{1}, {T}: You gain 1 life.")
    private val rock = Cards.invent("Mid16 Mana Rock", "{1}", "Artifact", "{T}: Add {C}.")
    private val wrenn = Cards.invent("Mid16 Thorn and Eight", "{3}{G}{G}", "Legendary Planeswalker — Bramble", """
        [+1]: Reveal the top four cards of your library. Put all land cards revealed this way into your hand and the rest into your graveyard.
        [0]: Put any number of land cards from your hand onto the battlefield tapped.
        [−3]: Create a green Treefolk creature token with reach and "This token's power and toughness are each equal to the number of lands you control."
        [−8]: Return all permanent cards from your graveyard to your hand. You get an emblem with "You have no maximum hand size."
    """, loyalty = "5")
    private val relic = Cards.invent("Mid16 Relic", "{1}", "Artifact", "")

    // CR 613.4c: only the other Zombies get +1/+0; the lord itself and a Human don't
    @Test
    fun skaabPumpsOtherZombiesOnly() = scenario {
        alice.battlefield(skaab, zombie, human)
        expect {
            zombie.power shouldBe 3
            human.power shouldBe 2
            skaab.power shouldBe 2
        }
    }

    // CR 613.4c: the opponent's Zombie isn't "you control"
    @Test
    fun skaabDoesNotPumpOpponentsZombies() = scenario {
        alice.battlefield(skaab)
        bob.battlefield(zombie)
        expect { zombie.power shouldBe 2 }
    }

    // CR 106.1b, 605.1a: {2} adds one mana of the chosen colour
    @Test
    fun scarecrowAddsOneManaOfAnyColor() = scenario {
        alice.battlefield(scarecrow, "Plains", "Plains")
        alice.activates(scarecrow, ability = 0, color = Color.Blue)
        if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(Color.Blue))
        expect { alice.pool.size shouldBe 1 }
    }

    // CR 700.4, 603.10a: another creature dying puts a counter on the target creature
    @Test
    fun outriderGrowsWhenAnotherCreatureDies() = scenario {
        alice.battlefield(outrider, zombie, "Swamp")
        alice.hand(doom)
        alice.casts(doom, target = zombie)
        resolveAll()
        expect {
            alice.graveyard has zombie
            outrider.counters(p1p1) shouldBe 1
        }
    }

    // CR 603.10a: it also triggers when it dies itself, and the counter goes on another creature
    @Test
    fun outriderTriggersWhenItselfDies() = scenario {
        alice.battlefield(outrider, zombie, "Swamp")
        alice.hand(doom)
        alice.casts(doom, target = outrider)
        resolveAll()
        expect {
            alice.graveyard has outrider
            zombie.counters(p1p1) shouldBe 1
        }
    }

    // CR 614.1c: with fewer than two other lands the land enters tapped
    @Test
    fun landEntersTappedWithOneOtherLand() = scenario {
        alice.battlefield("Plains")
        alice.hand(dunes)
        alice.plays(dunes)
        expect { dunes.tapped shouldBe true }
    }

    // CR 614.1c: with two other lands it enters untapped
    @Test
    fun landEntersUntappedWithTwoOtherLands() = scenario {
        alice.battlefield("Plains", "Island")
        alice.hand(dunes)
        alice.plays(dunes)
        expect { dunes.tapped shouldBe false }
    }

    // CR 614.1c, 700.4: one counter for each creature that died this turn
    @Test
    fun bruteEntersWithACounterForEachCreatureThatDied() = scenario {
        alice.battlefield(zombie, human, "Swamp", "Swamp", "Swamp", "Forest", "Forest", "Forest")
        alice.hand(doom, doom, brute)
        alice.casts(doom, target = zombie)
        resolveAll()
        alice.casts(doom, target = human)
        resolveAll()
        alice.casts(brute)
        resolveAll()
        expect { brute.counters(p1p1) shouldBe 2 }
    }

    // CR 614.1c, 119.3: it enters with a counter once an opponent lost life this turn, and with none otherwise
    @Test
    fun warlordEntersBiggerAfterAnOpponentLostLife() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(shock, warlord)
        alice.casts(shock, target = "carol")
        resolveAll()
        alice.casts(warlord)
        resolveAll()
        expect { warlord.counters(p1p1) shouldBe 1 }
    }

    @Test
    fun warlordEntersPlainWhenNoOpponentLostLife() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(warlord)
        alice.casts(warlord)
        resolveAll()
        expect { warlord.counters(p1p1) shouldBe 0 }
    }

    // CR 201.3, 602.5, 605.1a: the named card can't be activated, but its mana ability can
    @Test
    fun pinStopsTheNamedCardsActivatedAbilitiesButNotManaAbilities() = scenario {
        alice.hand(pin)
        alice.battlefield(tinker, rock, "Plains")
        alice.castsWithoutCosts(pin)
        resolve()
        answer(Answer.CardName(tinker))
        val options = Engine.options(state, alice.id)
        assertTrue(options.any { it is Input.Activate && it.source == card(rock) }, "the mana ability stays: $options")
        assertTrue(options.none { it is Input.Activate && it.source == card(tinker) }, "the named card is stopped: $options")
    }

    // CR 606.3, 701.20a: the lands revealed go to the hand, the rest to the graveyard
    @Test
    fun wrennPlusOneRevealsFourAndSplitsLandsFromTheRest() = scenario {
        alice.battlefield(wrenn, counters = listOf(CounterKind.Loyalty to 5))
        alice.library("Forest", zombie, "Island", relic, human)
        alice.activates(wrenn, ability = 0)
        resolveAll()
        expect {
            alice.hand has "Forest"
            alice.hand has "Island"
            alice.graveyard has zombie
            alice.graveyard has relic
            alice.library.names.first() shouldBe human
            wrenn.counters(CounterKind.Loyalty) shouldBe 6
        }
    }

    // CR 606.3: any number of lands from the hand enter tapped
    @Test
    fun wrennZeroPutsChosenLandsOntoTheBattlefieldTapped() = scenario {
        alice.battlefield(wrenn, counters = listOf(CounterKind.Loyalty to 5))
        alice.hand("Forest", "Island", zombie)
        alice.activates(wrenn, ability = 1)
        resolveAll()
        alice.chooses("Forest", "Island")
        resolveAll()
        expect {
            alice.battlefield has "Forest"
            alice.battlefield has "Island"
            alice.hand has zombie
        }
    }

    // CR 606.3, 604.3: the Treefolk token's size is the number of lands its controller controls
    @Test
    fun wrennMinusThreeMakesATreefolkAsBigAsYourLands() = scenario {
        alice.battlefield(wrenn, "Forest", "Forest", "Island", counters = listOf(CounterKind.Loyalty to 5))
        alice.activates(wrenn, ability = 2)
        resolveAll()
        expect {
            "Treefolk Token".power shouldBe 3
            "Treefolk Token".toughness shouldBe 3
            wrenn.counters(CounterKind.Loyalty) shouldBe 2
        }
    }

    // CR 606.3, 114.1: permanent cards return from the graveyard (an instant doesn't)
    @Test
    fun wrennMinusEightReturnsPermanentCardsOnly() = scenario {
        alice.battlefield(wrenn, counters = listOf(CounterKind.Loyalty to 8))
        alice.graveyard(zombie, relic, doom)
        alice.activates(wrenn, ability = 3)
        resolveAll()
        expect {
            alice.hand has zombie
            alice.hand has relic
            alice.graveyard has doom
        }
    }
}
