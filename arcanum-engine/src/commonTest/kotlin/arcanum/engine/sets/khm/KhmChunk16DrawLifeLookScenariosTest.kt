package arcanum.engine.sets.khm

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertFails

/**
 * KHM chunk 16: what the engine hadn't played: an end-step draw-or-gain-life by comparing with the starting life total, a trigger on
 * casting from anywhere but the hand, looks at the top cards with a pick for the hand (also of a snow card, and a planeswalker type), the
 * second-spell trigger, an exile cost only the payer's own graveyard can pay, and lords with landfall.
 */
class KhmChunk16DrawLifeLookScenariosTest {
    private val elixir = Cards.invent("Khm16 Life Urn", "{4}", "Artifact",
        "At the beginning of your end step, draw a card if your life total is greater than your starting life total. Otherwise, you gain 2 life.")
    private val valkyrie = Cards.invent("Khm16 Angel Cleric", "{2}{W}", "Creature — Angel Cleric",
        "Flying\nWhenever another Angel or Cleric you control enters, you gain life equal to that creature's toughness.\nAs long as you have at least 7 life more than your starting life total, creatures you control get +2/+2.", "2/4")
    private val acolyte = Cards.invent("Khm16 Wall Cleric", "{1}{W}", "Creature — Human Cleric", "", "1/3")
    private val bear = Cards.invent("Khm16 Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val vega = Cards.invent("Khm16 Watcher Bird", "{1}{W}{U}", "Legendary Creature — Bird Spirit",
        "Flying\nWhenever you cast a spell from anywhere other than your hand, draw a card.", "2/2")
    private val echo = Cards.invent("Khm16 Echoing Bolt", "{R}", "Sorcery", "You gain 1 life.\nFlashback {1}{R}")
    private val plainSpell = Cards.invent("Khm16 Small Sip", "{W}", "Instant", "You gain 1 life.")
    private val firja = Cards.invent("Khm16 Judge Angel", "{2}{W}{B}{B}", "Legendary Creature — Angel Cleric",
        "Flying, lifelink\nWhenever you cast your second spell each turn, look at the top three cards of your library. Put one of them into your hand and the rest into your graveyard.", "2/4")
    private val seer = Cards.invent("Khm16 Frost Seer", "{U}", "Snow Creature — Human Wizard",
        "{S}, {T}: Look at the top card of your library. If it's a snow card, you may reveal it and put it into your hand. ({S} can be paid with one mana from a snow source.)", "1/2")
    private val snowLand = Cards.invent("Khm16 Rime Isle", null, "Snow Land", "{T}: Add {U}.")
    private val snowTop = Cards.invent("Khm16 Rime Ridge", null, "Snow Land", "{T}: Add {R}.")
    private val harald = Cards.invent("Khm16 Elf King", "{1}{B}{G}", "Legendary Creature — Elf Warrior",
        "Menace\nWhen this creature enters, look at the top five cards of your library. You may reveal an Elf, Warrior, or Tyvar card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.", "3/2")
    private val walker = Cards.invent("Khm16 Elf Walker", "{2}{G}{G}", "Legendary Planeswalker — Tyvar", "", null, "3")
    private val elfCard = Cards.invent("Khm16 Leaf Elf", "{G}", "Creature — Elf", "", "1/1")
    private val rider = Cards.invent("Khm16 Pale Rider", "{5}{B}", "Creature — Spirit Knight",
        "{1}{B}, {T}, Exile a creature card from your graveyard: Target opponent loses 3 life.", "3/7")
    private val captain = Cards.invent("Khm16 Elf Captain", "{3}{G}", "Creature — Elf Warrior", "Other Elves you control get +1/+1.\n{T}: Add {G}{G}{G}.", "3/3")
    private val banner = Cards.invent("Khm16 Banner Bearer", "{2}{G}{W}{W}", "Legendary Creature — Human Warrior",
        "Other creatures you control get +1/+1.\nLandfall — Whenever a land you control enters, create a 1/1 white Human Warrior creature token.", "2/3")

    // CR 103.4, 603.2: at the starting life total of 20 the "otherwise" gain applies
    @Test
    fun elixirGainsTwoAtTheStartingLife() = scenario {
        alice.battlefield(elixir)
        alice.library("Forest", "Forest")
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.life shouldBe 22; alice.hand.size shouldBe 0 }
    }

    // CR 103.4: above the starting life total (21) the card is drawn instead
    @Test
    fun elixirDrawsAboveTheStartingLife() = scenario {
        alice.battlefield(elixir)
        alice.life = 21
        alice.library("Forest", "Forest")
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.life shouldBe 21; alice.hand.size shouldBe 1 }
    }

    // CR 119.3: life equal to the entering creature's toughness (3 for the 1/3 Cleric, not Angel's own); the Valkyrie doesn't gain for itself
    @Test
    fun valkyrieGainsTheToughnessOfAnotherCleric() = scenario {
        alice.battlefield(valkyrie, "Plains", "Plains")
        alice.hand(acolyte, bear)
        alice.casts(acolyte)
        resolveAll()
        expect { alice.life shouldBe 23 }
    }

    // CR 603.2: no life for a creature that is neither an Angel nor a Cleric
    @Test
    fun valkyrieIgnoresOtherCreatureTypes() = scenario {
        alice.battlefield(valkyrie, "Forest", "Forest")
        alice.hand(bear)
        alice.casts(bear)
        resolveAll()
        expect { alice.life shouldBe 20 }
    }

    // CR 601.2: a spell cast from the hand doesn't draw, one cast from the graveyard (flashback) does
    @Test
    fun vegaDoesNotDrawForASpellFromTheHand() = scenario {
        alice.battlefield(vega, "Mountain", "Mountain")
        alice.hand(echo)
        alice.library("Forest", "Forest")
        alice.casts(echo)
        resolveAll()
        expect { alice.hand.size shouldBe 0; alice.life shouldBe 21 }
    }

    @Test
    fun vegaDrawsForAFlashbackSpell() = scenario {
        alice.battlefield(vega, "Mountain", "Mountain")
        alice.graveyard(echo)
        alice.library("Forest", "Forest")
        alice.casts(echo)
        resolveAll()
        expect { alice.hand.size shouldBe 1; alice.life shouldBe 21 }
    }

    // CR 603.2: the second spell each turn looks at three, one goes to the hand and the other two to the graveyard
    @Test
    fun firjaLooksAtThreeOnTheSecondSpell() = scenario {
        alice.battlefield(firja, "Plains", "Plains", "Plains")
        alice.hand(plainSpell, "Plains")
        alice.library("Swamp", "Mountain", "Island", "Forest")
        alice.casts(plainSpell)
        resolveAll()
        expect { alice.hand.size shouldBe 1; alice.graveyard.size shouldBe 1 }
    }

    @Test
    fun firjaSecondSpellPicksOneOfTheTopThree() = scenario {
        alice.battlefield(firja, "Plains", "Plains", "Plains")
        alice.hand(plainSpell, plainSpell)
        alice.library("Swamp", "Mountain", "Island", "Forest")
        alice.casts(plainSpell)
        resolveAll()
        alice.casts(plainSpell)
        playOut("Mountain")
        expect {
            alice.hand has "Mountain"
            alice.graveyard has "Swamp"
            alice.graveyard has "Island"
            alice.library.names shouldBe listOf("Forest")
        }
    }

    // CR 107.4h: the {S} is paid by a snow source; a snow card on top may be revealed into the hand
    @Test
    fun frostSeerTakesASnowCardFromTheTop() = scenario {
        alice.battlefield(seer, snowLand)
        alice.library(snowTop, "Forest")
        alice.activates(seer, paying = listOf(snowLand))
        playOut(may = true)
        expect { alice.hand has snowTop; alice.library.names shouldBe listOf("Forest") }
    }

    // a non-snow card on top stays there
    @Test
    fun frostSeerLeavesANonSnowCard() = scenario {
        alice.battlefield(seer, snowLand)
        alice.library("Forest", snowTop)
        alice.activates(seer, paying = listOf(snowLand))
        playOut(may = true)
        expect { alice.hand.size shouldBe 0; alice.library.names shouldBe listOf("Forest", snowTop) }
    }

    // CR 205.3: Tyvar is a planeswalker type: the Tyvar card is taken, the Bear stays; the rest go to the bottom (CR 401.4)
    @Test
    fun haraldTakesAnElfOrATyvarCard() = scenario {
        alice.hand(harald)
        alice.battlefield("Swamp", "Forest", "Plains")
        alice.library("Mountain", bear, walker, "Island", "Forest", "Plains")
        alice.casts(harald)
        resolveAll()
        playOut(walker)
        expect {
            alice.hand has walker
            alice.hand lacks bear
            alice.library.size shouldBe 5
            alice.library.names.first() shouldBe "Plains"
        }
    }

    // CR 602.2b: the exile cost takes a creature card from the payer's own graveyard: bob's alone doesn't pay it
    @Test
    fun riderCostNeedsYourOwnGraveyard() = scenario(players = 3) {
        alice.battlefield(rider, "Swamp", "Swamp")
        bob.graveyard(bear)
        assertFails { alice.activates(rider, target = "bob") }
    }

    @Test
    fun riderExilesYourOwnCreatureCardAndDrainsOneOpponent() = scenario(players = 3) {
        alice.battlefield(rider, "Swamp", "Swamp")
        alice.graveyard(elfCard)
        bob.graveyard(bear)
        alice.activates(rider, target = "carol", choosing = listOf(elfCard))
        resolveAll()
        expect { carol.life shouldBe 17; bob.life shouldBe 20; alice.graveyard lacks elfCard; bob.graveyard has bear }
    }

    // CR 613.4c: "other Elves" doesn't pump itself nor a Bear; "other creatures" pumps all but itself; landfall makes a token which is pumped too
    @Test
    fun lordsPumpAndLandfallMakesAToken() = scenario {
        alice.battlefield(captain, banner, elfCard, bear)
        alice.hand("Forest")
        expect { captain.power shouldBe 4; banner.power shouldBe 2; elfCard.power shouldBe 3; bear.power shouldBe 3 }
        alice.plays("Forest")
        resolveAll()
        expect { alice.battlefield.names.count { it == "Human Warrior Token" } shouldBe 1 }
    }
}
