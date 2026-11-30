package arcanum.engine.sets.khm

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dft.libraries
import arcanum.engine.sets.ltr.aliceUpkeep
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.spm.loreChapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * KHM chunk 07: scry, Treasure and "cast" conditions. What the engine hadn't played: a power counting the hand and the foretold cards in
 * exile, a chosen card type sorting two revealed cards, damage to each non-Giant creature and each planeswalker, scry X counting the snow
 * mana spent, a free cast from the hand with an exact mana value or a scry instead, damage per card drawn this turn, a reveal from the hand
 * as an optional cost of a chapter, a trigger on attacking or becoming the target of a spell with a granted two-mana Treasure ability, a
 * Treasure only when an artifact was destroyed, a search for a name or an Equipment card, an exile cost from the activator's own graveyard,
 * a "doesn't untap" kept only when snow mana was spent, and a graveyard cast exiled afterwards.
 */
class KhmChunk07ScryTreasureScenariosTest {
    private val bear = Cards.invent("Khm07 Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Khm07 Plain Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val giant = Cards.invent("Khm07 Hill Giant", "{3}{R}", "Creature — Giant", "", "5/5")
    private val bigGiant = Cards.invent("Khm07 Frost Giant", "{4}{U}", "Creature — Giant", "", "4/4")
    private val walker = Cards.invent("Khm07 Test Walker", "{3}{U}", "Legendary Planeswalker — Test", "[+1]: Draw a card.", loyalty = "5")
    private val idol = Cards.invent("Khm07 Iron Idol", "{1}", "Artifact", "")
    private val ward = Cards.invent("Khm07 Unbreakable Idol", "{1}", "Artifact", "Indestructible")
    private val rimeIsle = Cards.invent("Khm07 Rime Isle", null, "Snow Land", "{T}: Add {U}.")
    private val raven = Cards.invent("Khm07 Omen Raven", "{1}{U}", "Creature — Bird", "Foretell {1}{U}", "1/1")
    private val doubleDraw = Cards.invent("Khm07 Double Draw", "{0}", "Instant", "Draw two cards.")
    private val boon = Cards.invent("Khm07 Quick Boon", "{0}", "Instant", "Target creature gets +1/+1 until end of turn.")
    private val blade = Cards.invent("Khm07 Rune Blade", "{2}", "Artifact — Equipment", "Equip {2}")

    private val vorund = Cards.invent("Vorund, God of the Spheres", "{3}{U}{U}", "Legendary Creature — God", """
        Vorund gets +1/+1 for each card in your hand and each foretold card you own in exile.
        At the beginning of your end step, choose a card type, then reveal the top two cards of your library. Put all cards of the chosen type revealed this way into your hand and the rest on the bottom of your library in any order.
    """, "1/1")
    private val clash = Cards.invent("Clash of Rime and Flame", "{3}{U}{R}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I — This Saga deals 4 damage to each non-Giant creature and each planeswalker.
        II — Scry 3.
        III — Whenever you cast a spell with mana value 5 or greater this turn, draw two cards, then discard a card.
    """)
    private val wisdom = Cards.invent("Etched Wisdom", "{3}{U}{U}", "Snow Instant",
        "Scry X, where X is the amount of {S} spent to cast this spell, then draw three cards. ({S} is mana from a snow source.)")
    private val summit = Cards.invent("Seeking the Summit", "{G}{G}", "Enchantment",
        "At the beginning of your upkeep, you may cast a permanent spell from your hand with mana value equal to 1 plus the greatest mana value among other permanents you control without paying its mana cost. If you don't, scry 1.")
    private val tamo = Cards.invent("Tamo Veris", "{X}{W}{U}{U}", "Legendary Planeswalker — Niko", """
        When Tamo Veris enters, create X Shard tokens. (They're enchantments with "{2}, Sacrifice this token: Scry 1, then draw a card.")
        [+1]: Up to one target creature you control can't be blocked this turn. Whenever that creature deals damage this turn, return it to its owner's hand.
        [−1]: Tamo Veris deals 2 damage to target tapped creature for each card you've drawn this turn.
        [−1]: Create a Shard token.
    """, loyalty = "3")
    private val march = Cards.invent("March of the Jotuns", "{U}{R}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I — Scry 2.
        II — Draw a card. Then you may reveal a Giant card from your hand. When you do, this Saga deals 2 damage to target opponent or planeswalker.
        III — The next Giant spell you cast this turn costs {2} less to cast.
    """)
    private val drake = Cards.invent("Gildwing Drake", "{3}{R}{R}", "Creature — Dragon", """
        Flying, haste
        Whenever this creature attacks or becomes the target of a spell, create a Treasure token.
        Treasures you control have "{T}, Sacrifice this artifact: Add two mana of any one color."
    """, "4/4")
    private val windfall = Cards.invent("Shattering Windfall", "{3}{R}", "Instant",
        "Destroy target artifact or land. If an artifact is destroyed this way, create a Treasure token. (It's an artifact with \"{T}, Sacrifice this token: Add one mana of any color.\")")
    private val brodir = Cards.invent("Brodir, God of Strife", "{2}{W}", "Legendary Creature — God", "", "3/3")
    private val smelting = Cards.invent("Smelting the Rune Blade", "{1}{R}{W}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I, II — Create a Treasure token.
        III — Search your library for a card named Brodir, God of Strife or an Equipment card, reveal it, put it into your hand, then shuffle.
    """)
    private val thief = Cards.invent("Strongroom Thief", "{1}{R}", "Creature — Dwarf Rogue",
        "{1}, {T}, Exile a creature card from your graveyard: Create a Treasure token. (It's an artifact with \"{T}, Sacrifice this token: Add one mana of any color.\")", "1/3")
    private val wader = Cards.invent("Floe Wader", "{4}{U}", "Snow Creature — Giant Wizard",
        "When this creature enters, tap target artifact or creature an opponent controls. If {S} was spent to cast this spell, that permanent doesn't untap during its controller's next untap step. ({S} is mana from a snow source.)", "4/4")
    private val peek = Cards.invent("Peek at the Stars", "{1}{U}", "Sorcery", """
        Look at the top three cards of your library. Put one of them into your hand and the rest on the bottom of your library in any order.
        As long as you control a Giant, you may cast this card from your graveyard by paying {U} rather than paying its mana cost. If you cast this card this way and it would be put into your graveyard, exile it instead.
    """)

    // CR 402.1, 702.143a: two cards in hand and one foretold card in exile (a card merely exiled doesn't count): 1/1 + 3 = 4/4
    @Test
    fun vorundCountsTheHandAndTheForetoldCards() = scenario {
        alice.battlefield(vorund, "Island", "Island")
        alice.hand(raven, "Plains", "Swamp")
        alice.exile("Mountain")
        alice.takesSpecialAction(raven, "foretell", paying = listOf("Island", "Island"))
        expect {
            vorund.power shouldBe 4
            vorund.toughness shouldBe 4
        }
    }

    // CR 205.2a: artifact chosen: of the revealed artifact and land, the artifact goes to the hand and the land to the bottom (CR 401.4)
    @Test
    fun vorundSortsTheRevealedCardsByTheChosenType() = scenario {
        alice.battlefield(vorund)
        alice.library(idol, "Swamp", "Island", "Island")
        advanceTo(TurnStep.End)
        while (pending == null && state.stack.isNotEmpty()) resolve()
        answer(Answer.CardTypeChoice(arcanum.api.CardType.Artifact))
        playOut()
        expect {
            alice.hand has idol
            alice.library.names.last() shouldBe "Swamp"
            alice.library.size shouldBe 3
        }
    }

    // CR 120.3: 4 damage to the Bear and the planeswalker, none to the Giant: the Bear dies, the planeswalker keeps 1 loyalty (CR 306.8)
    @Test
    fun clashSparesGiantsAndHitsPlaneswalkers() = scenario {
        bob.battlefield(bear, giant)
        bob.battlefield(walker, counters = listOf(CounterKind.Loyalty to 5))
        loreChapter(clash, 1)
        playOut()
        expect {
            bear.zone shouldBe Zone.Graveyard
            giant.view.obj?.damage shouldBe 0
            walker.counters(CounterKind.Loyalty) shouldBe 1
        }
    }

    // CR 107.4h, 601.2h: two of the five mana came from snow lands: scry 2 (the scry looks at two cards), then draw three
    @Test
    fun wisdomScriesTheSnowManaSpent() = scenario {
        alice.battlefield(rimeIsle, rimeIsle, "Island", "Island", "Island")
        alice.hand(wisdom)
        alice.library("Swamp", "Mountain", "Plains", "Plains", "Plains", "Forest")
        alice.casts(wisdom, paying = listOf(rimeIsle, "$rimeIsle#1", "Island", "Island#1", "Island#2"))
        allPass()
        assertEquals(2, decision<Decision.ChooseObjects>().options.size)
        playOut("Swamp", "Mountain")
        expect {
            alice.hand.size shouldBe 3
            alice.hand lacks "Swamp"
            alice.library.names.takeLast(2).toSet() shouldBe setOf("Swamp", "Mountain")
        }
    }

    // CR 701.22a: no snow mana spent: scry 0 asks nothing, the three top cards are drawn
    @Test
    fun wisdomWithoutSnowManaOnlyDraws() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        alice.hand(wisdom)
        alice.library("Swamp", "Mountain", "Plains", "Forest")
        alice.casts(wisdom)
        allPass()
        expect {
            alice.hand has "Swamp"
            alice.hand has "Mountain"
            alice.hand has "Plains"
        }
    }

    // CR 608.2g, 202.3: the other permanents' greatest mana value is the Bear's 2: only a mana value 3 permanent card may be cast, for free
    @Test
    fun summitCastsAPermanentOfOneMoreManaValue() = scenario {
        alice.battlefield(summit, bear)
        alice.hand(ogre, giant, idol)
        aliceUpkeep("Swamp")
        resolve()
        assertEquals(listOf(card(ogre)), decision<Decision.ChooseObjects>().options)
        playOut(ogre)
        expect {
            ogre.zone shouldBe Zone.Battlefield
            alice.library.names.first() shouldBe "Swamp"
        }
    }

    // CR 608.2c: nothing cast, so scry 1: the top card goes to the bottom
    @Test
    fun summitScriesWhenNothingIsCast() = scenario {
        alice.battlefield(summit, bear)
        alice.hand(ogre)
        aliceUpkeep("Swamp")
        playOut("Swamp")
        expect {
            alice.hand has ogre
            alice.library.names.last() shouldBe "Swamp"
        }
    }

    // CR 120.3, 121.2: two cards drawn this turn: 4 damage to the tapped creature; an untapped one isn't a legal target (CR 115.1)
    @Test
    fun tamoDealsTwoPerCardDrawn() = scenario(players = 3) {
        alice.battlefield(tamo, counters = listOf(CounterKind.Loyalty to 3))
        alice.hand(doubleDraw)
        alice.library("Plains", "Plains", "Plains")
        bob.battlefield(giant, tapped = true)
        carol.battlefield(bigGiant)
        alice.casts(doubleDraw)
        allPass()
        perform(Input.Activate(alice.id, card(tamo), Engine.options(state, alice.id).filterIsInstance<Input.Activate>()
            .filter { it.source == card(tamo) }[1].ability))
        assertEquals(listOf(target(giant)), decision<Decision.Targets>().options)
        playOut(giant)
        expect {
            giant.view.obj?.damage shouldBe 4
            tamo.counters(CounterKind.Loyalty) shouldBe 2
        }
    }

    // CR 701.20a: a Giant card revealed from the hand: the reflexive trigger deals 2 damage to the target opponent (CR 603.12)
    @Test
    fun marchRevealsAGiantFromTheHand() = scenario {
        alice.hand(giant)
        loreChapter(march, 2, "Plains")
        playOut(giant, "bob")
        expect {
            alice.hand has "Plains"
            bob.life shouldBe 18
        }
    }

    // audit: the reveal is from the hand only: a Giant on the battlefield can't be revealed, so no damage
    @Test
    fun marchCantRevealAGiantOnTheBattlefield() = scenario {
        alice.battlefield(giant)
        loreChapter(march, 2, "Plains")
        playOut(giant, "bob")
        expect {
            alice.hand has "Plains"
            bob.life shouldBe 20
        }
    }

    // CR 603.2: attacking makes a Treasure, and so does becoming the target of a spell (CR 115.10)
    @Test
    fun drakeMakesTreasuresWhenAttackingOrTargeted() = scenario {
        alice.battlefield(drake)
        alice.hand(boon)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drake, defender = "bob")
        playOut()
        expect { tokens("Treasure Token").size shouldBe 1 }
        alice.casts(boon, target = drake)
        playOut()
        expect {
            tokens("Treasure Token").size shouldBe 2
            drake.power shouldBe 5
        }
    }

    // CR 613.1f: the granted "{T}, Sacrifice this artifact: Add two mana of any one color." (CR 106.1a)
    @Test
    fun drakeTreasuresAddTwoManaOfOneColor() = scenario {
        alice.battlefield(drake)
        alice.hand(boon)
        alice.casts(boon, target = drake)
        playOut()
        alice.activates("Treasure Token", ability = 1)
        while (pending is Decision.ChooseColor) answer(Answer.ColorChoice(Color.Red))
        expect { alice.pool.size shouldBe 2 }
    }

    // CR 701.8a: an artifact destroyed: a Treasure
    @Test
    fun windfallMakesATreasureForAnArtifact() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(windfall)
        bob.battlefield(idol)
        alice.casts(windfall, target = idol)
        playOut()
        expect {
            idol.zone shouldBe Zone.Graveyard
            tokens("Treasure Token").size shouldBe 1
        }
    }

    // CR 701.8a: a land destroyed: no Treasure; CR 702.12b: an indestructible artifact isn't destroyed, so no Treasure either
    @Test
    fun windfallMakesNoTreasureForALandOrAnIndestructibleArtifact() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(windfall, windfall)
        bob.battlefield("Forest", ward)
        alice.casts(windfall, target = "Forest")
        playOut()
        expect {
            bob.graveyard has "Forest"
            tokens("Treasure Token").size shouldBe 0
        }
        alice.casts(windfall, target = ward)
        playOut()
        expect {
            ward.zone shouldBe Zone.Battlefield
            tokens("Treasure Token").size shouldBe 0
        }
    }

    // CR 701.23a, 201.2: the search finds the card named Brodir or an Equipment card, nothing else
    @Test
    fun smeltingFindsTheNamedCardOrAnEquipment() = scenario {
        loreChapter(smelting, 3, bear, brodir, blade)
        while (pending == null && state.stack.isNotEmpty()) allPass()
        assertEquals(setOf(card(brodir), card(blade)), decision<Decision.ChooseObjects>().options.toSet())
        playOut(blade)
        expect { alice.hand has blade }
    }

    // CR 601.2h, 404.1 (audit): only a creature card of the activator's own graveyard pays the cost, not one of an opponent's
    @Test
    fun thiefExilesOnlyFromItsControllersGraveyard() = scenario {
        alice.battlefield(thief, "Mountain")
        alice.graveyard(bear)
        bob.graveyard(ogre)
        alice.activates(thief)
        playOut(bear)
        expect {
            bear.zone shouldBe Zone.Exile
            ogre.zone shouldBe Zone.Graveyard
            tokens("Treasure Token").size shouldBe 1
        }
    }

    // CR 107.4h, 400.7d: snow mana was spent: the tapped creature doesn't untap during its controller's next untap step (CR 502.3)
    @Test
    fun waderWithSnowManaKeepsItTapped() = scenario {
        alice.battlefield(rimeIsle, "Island", "Island", "Island", "Island")
        alice.hand(wader)
        bob.battlefield(ogre)
        libraries()
        alice.casts(wader, paying = listOf(rimeIsle, "Island", "Island#1", "Island#2", "Island#3"))
        playOut(ogre)
        expect { ogre.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect { ogre.tapped shouldBe true }
    }

    // CR 608.2c: no snow mana: the creature is tapped but untaps as usual (CR 502.3)
    @Test
    fun waderWithoutSnowManaOnlyTaps() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        alice.hand(wader)
        bob.battlefield(ogre)
        libraries()
        alice.casts(wader)
        playOut(ogre)
        expect { ogre.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect { ogre.tapped shouldBe false }
    }

    // CR 601.2b, 118.9: with a Giant, cast from the graveyard for {U}; CR 614.1a: it is exiled instead of going back to the graveyard
    @Test
    fun peekCastFromTheGraveyardIsExiled() = scenario {
        alice.battlefield(giant, "Island")
        alice.graveyard(peek)
        alice.library("Swamp", "Plains", "Forest", "Mountain")
        alice.casts(peek, way = permitted(peek))
        allPass()
        playOut("Swamp")
        expect {
            alice.hand has "Swamp"
            peek.zone shouldBe Zone.Exile
        }
    }

    // CR 604.2: without a Giant there's no permission to cast it from the graveyard
    @Test
    fun peekNeedsAGiantToBeCastFromTheGraveyard() = scenario {
        alice.battlefield(bear, "Island")
        alice.graveyard(peek)
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().none { it.card == card(peek) })
    }
}
