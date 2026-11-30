package arcanum.engine.sets.khm

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dft.hits
import arcanum.engine.sets.dft.libraries
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.spm.loreChapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * KHM chunk 10: statics, grants and type changes the engine hadn't played: creatures not of the chosen type shrunk, snow and Zombie creatures
 * pumped, counters and keywords on two targets, cards that can't enter or be cast from graveyards, life for each {S} spent, foretold cards counted
 * and foretell paid with restricted mana, an emblem casting a legendary card from the graveyard, Shapeshifters copying a bounced creature, base
 * power and toughness on any number of targets and damage by each big creature to up to one target, an intervening "enchanted or equipped", a
 * land creature until end of turn, a God subtype added, foretell given to cards in hand, and a granted combat damage trigger.
 */
class KhmChunk10StaticsGrantsTypesScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val bear = Cards.invent("Khm10 Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Khm10 Plain Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val zombie = Cards.invent("Khm10 Plain Zombie", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val snowFox = Cards.invent("Khm10 Snow Fox", "{1}{W}", "Snow Creature — Fox", "", "2/2")
    private val shifter = Cards.invent("Khm10 Plain Shifter", "{1}{U}", "Creature — Shapeshifter", "", "1/1")
    private val morph = Cards.invent("Khm10 Plain Morph", "{1}{U}", "Creature — Shapeshifter", "", "1/1")
    private val jarl = Cards.invent("Khm10 Plain Jarl", "{2}{W}", "Legendary Creature — Human Noble", "", "3/3")
    private val rimeGlade = Cards.invent("Khm10 Rime Glade", null, "Snow Land", "{T}: Add {W}.")
    private val rimeMarsh = Cards.invent("Khm10 Rime Marsh", null, "Snow Land", "{T}: Add {U}.")
    private val reanimate = Cards.invent("Khm10 Raise Dead", "{B}", "Sorcery", "Return target creature card from your graveyard to the battlefield.")
    private val echo = Cards.invent("Khm10 Echoing Insight", "{U}", "Sorcery", "Draw a card.\nFlashback {1}{U}")
    private val shock = Cards.invent("Khm10 Shock", "{R}", "Instant", "Khm10 Shock deals 2 damage to any target.")
    private val raven = Cards.invent("Khm10 Omen Raven", "{2}{U}", "Creature — Bird", "Flying\nForetell {U}", "2/2")
    private val tidings = Cards.invent("Khm10 Tidings", "{2}{U}{U}", "Sorcery", "Draw two cards.")
    private val omenJarl = Cards.invent("Khm10 Omen Jarl", "{3}{W}", "Legendary Creature — Human Noble", "Foretell {1}{W}", "4/4")
    private val omenBolt = Cards.invent("Khm10 Omen Bolt", "{1}{R}", "Instant", "Khm10 Omen Bolt deals 2 damage to any target.\nForetell {R}")
    private val torc = Cards.invent("Khm10 Battle Torc", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {1}")
    private val withering = Cards.invent("Withering Dread", "{2}{B}{B}", "Sorcery",
        "Choose a creature type. Creatures that aren't of the chosen type get -3/-3 until end of turn.")
    private val skuld = Cards.invent("Skuld, Oathbreaker Jarl", "{3}{U}{B}", "Legendary Snow Creature — Zombie Wizard", """
        Other snow and Zombie creatures you control get +1/+1.
        {S}{S}{S}: Return this card from your graveyard to the battlefield tapped. ({S} can be paid with one mana from a snow source.)
    """, "4/3")
    private val bastion = Cards.invent("Hrafnvik Bastion", null, "Land", """
        This land enters tapped.
        {T}: Add {G}.
        {G}{W}{W}, {T}, Sacrifice this land: Put a +1/+1 counter on each of up to two target creatures you control. They gain vigilance and lifelink until end of turn. Activate only as a sorcery.
    """)
    private val glyphstone = Cards.invent("Timeworn Glyphstone", "{2}", "Artifact", """
        Nonland permanent cards in graveyards and libraries can't enter the battlefield.
        Players can't cast spells from graveyards or libraries.
    """)
    private val renown = Cards.invent("Quest for Renown", "{2}{W}", "Snow Sorcery",
        "Search your library for a snow permanent card, a legendary card, or a Saga card, reveal it, put it into your hand, then shuffle. " +
            "You gain 1 life for each {S} spent to cast this spell. ({S} is mana from a snow source.)")
    private val torvi = Cards.invent("Torvi Spurns the Norns", "{1}{W}{U}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I — You gain 2 life for each foretold card you own in exile.
        II — Add {W}{U}. Spend this mana only to foretell cards or cast spells that have foretell.
        III — Return target card with foretell from your graveyard to your hand.
    """)
    private val ylva = Cards.invent("Ylva the Unyielding", "{3}{W}{B}", "Legendary Planeswalker — Kaya", """
        [+1]: Put a ghostform counter on up to one target nontoken creature. It gains "When this creature dies or is put into exile, return it to its owner's hand and create a 1/1 white Spirit creature token with flying."
        [−3]: Exile target nonland permanent.
        [−7]: You get an emblem with "At the beginning of your upkeep, you may cast a legendary spell from your hand, from your graveyard, or from among cards you own in exile without paying its mana cost."
    """)
    private val visage = Cards.invent("Steal Visage", "{1}{U}", "Instant",
        "Return target creature to its owner's hand. You may have Shapeshifters you control become copies of that creature until end of turn.")
    private val elks = Cards.invent("The Elks of Skemfjord", "{1}{G}{U}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I — Create a 2/2 blue Shapeshifter creature token with changeling.
        II — Any number of target Shapeshifter creatures you control have base power and toughness 4/4.
        III — Choose up to one target creature or planeswalker. Each creature with power 4 or greater you control deals damage equal to its power to that permanent.
    """)
    private val singer = Cards.invent("Battlehymn Singer", "{2}{W}", "Creature — Dwarf Cleric",
        "Whenever this creature becomes tapped, if it's enchanted or equipped, create a 2/1 red Dwarf Berserker creature token.", "2/3")
    private val hollow = Cards.invent("Nameless Hollow", null, "Snow Land", """
        {T}: Add {C}.
        {S}{S}{S}: This land becomes a 4/3 creature with vigilance and all creature types until end of turn. It's still a land. ({S} can be paid with one mana from a snow source.)
    """)
    private val shrine = Cards.invent("Godforge Shrine", null, "Land", """
        {T}: Add {C}.
        {2}, {T}: Target legendary creature becomes a God in addition to its other types. Put a +1/+1 counter on it.
        {4}, {T}, Sacrifice this land: Put an indestructible counter on target God.
    """)
    private val gorger = Cards.invent("Vision Gorger", "{1}{B}", "Creature — Demon Cleric", """
        Each nonland card in your hand without foretell has foretell. Its foretell cost is equal to its mana cost reduced by {2}. (During your turn, you may pay {2} and exile it from your hand face down. Cast it on a later turn for its foretell cost.)
        Whenever you foretell a card, this creature gets +2/+0 until end of turn.
    """, "0/3")
    private val angelWisp = Cards.invent("Rising Frost Angel", "{U}", "Snow Creature — Spirit Angel",
        "{S}{S}{S}{S}: If this creature is an Angel, put two +1/+1 counters on it and it gains \"Whenever this creature deals combat damage to a player, draw a card.\"",
        "1/1")

    private fun Scenario.castsOf(player: ScenarioPlayer, name: String) =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().filter { it.card == card(name) }

    // CR 205.3m, 608.2c: the type chosen as it resolves; CR 611.2c: every creature not of it, any player's, gets -3/-3
    @Test
    fun creaturesNotOfTheChosenTypeShrink() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", bear)
        bob.battlefield(ogre)
        carol.battlefield(zombie)
        alice.hand(withering)
        alice.casts(withering)
        allPass()
        answer(Answer.SubtypeChoice(Subtype("Bear")))
        expect {
            bear.zone shouldBe Zone.Battlefield
            bear.power shouldBe 2
            ogre.zone shouldBe Zone.Graveyard
            zombie.zone shouldBe Zone.Graveyard
        }
    }

    // CR 205.4a, 205.3m, 613.4c: a snow creature and a Zombie get +1/+1, a plain creature and another player's Zombie don't, nor Skuld itself
    @Test
    fun otherSnowAndZombieCreaturesGetPlusOne() = scenario {
        alice.battlefield(skuld, snowFox, zombie, bear)
        bob.battlefield(shifter)
        expect {
            snowFox.power shouldBe 3
            zombie.toughness shouldBe 3
            bear.power shouldBe 2
            skuld.power shouldBe 4
        }
    }

    // CR 115.1: both targets get a counter; CR 611.2a: both gain vigilance and lifelink until end of turn
    @Test
    fun countersAndKeywordsOnUpToTwoTargets() = scenario {
        alice.battlefield(bastion, "Forest", "Plains", "Plains", bear, ogre)
        alice.activates(bastion, ability = 1, targets = listOf(bear, ogre))
        playOut()
        expect {
            bear.counters(p1p1) shouldBe 1
            ogre.counters(p1p1) shouldBe 1
            bear hasKeyword Keyword.Vigilance.kind
            ogre hasKeyword Keyword.Lifelink.kind
            bastion.zone shouldBe Zone.Graveyard
        }
    }

    // CR 101.2: the creature card can't enter from the graveyard; CR 601.3: no player can cast a spell from a graveyard (flashback)
    @Test
    fun cardsCantEnterOrBeCastFromGraveyards() = scenario {
        alice.battlefield(glyphstone, "Swamp", "Island", "Island")
        alice.graveyard(bear, echo)
        alice.hand(reanimate)
        libraries()
        assertTrue(castsOf(alice, echo).isEmpty(), "no flashback from the graveyard")
        alice.casts(reanimate, target = bear)
        allPass()
        expect { bear.zone shouldBe Zone.Graveyard }
    }

    // CR 107.4h, 601.2h: two of the three mana spent came from snow sources
    @Test
    fun gainsOneLifeForEachSnowManaSpent() = scenario {
        alice.battlefield(rimeGlade, rimeGlade, "Plains")
        alice.library(jarl, "Island", "Island")
        bob.library("Island", "Island")
        alice.hand(renown)
        alice.casts(renown, paying = listOf(rimeGlade, "$rimeGlade#1", "Plains"))
        allPass()
        alice.chooses(jarl)
        playOut()
        expect {
            alice.life shouldBe 22
            jarl.zone shouldBe Zone.Hand
        }
    }

    // CR 702.143a: two cards foretold, each a foretold card you own in exile, counted as chapter I resolves (CR 714.2b)
    @Test
    fun gainsTwoLifeForEachForetoldCard() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Plains", "Island", "Island")
        alice.hand(raven, omenBolt, torvi)
        libraries()
        alice.takesSpecialAction(raven, "foretell", paying = listOf("Island", "Island#1"))
        alice.takesSpecialAction(omenBolt, "foretell", paying = listOf("Island#2", "Island#3"))
        alice.casts(torvi)
        playOut()
        expect { alice.life shouldBe 24 }
    }

    // CR 106.6, 702.143a: chapter II's mana pays for foretelling, a special action (CR 116.2h)
    @Test
    fun chapterTwoManaPaysForForetelling() = scenario {
        alice.hand(raven)
        loreChapter(torvi, 2)
        playOut()
        assertEquals(2, alice.pool.size)
        alice.takesSpecialAction(raven, "foretell")
        if (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        expect {
            raven.zone shouldBe Zone.Exile
            alice.pool.size shouldBe 0
        }
    }

    // CR 114.1, 608.2g: the emblem's upkeep trigger casts a legendary card from the graveyard free; a nonlegendary card isn't offered
    @Test
    fun emblemCastsALegendaryCardFromTheGraveyard() = scenario {
        alice.battlefield(ylva, counters = listOf(CounterKind.Loyalty to 8))
        alice.graveyard(jarl, bear)
        libraries()
        alice.activates(ylva, ability = 2)
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 3)
        while (pending !is Decision.ChooseObjects) resolve()
        assertEquals(listOf(card(jarl)), decision<Decision.ChooseObjects>().options)
        playOut(jarl)
        expect {
            jarl.zone shouldBe Zone.Battlefield
            bear.zone shouldBe Zone.Graveyard
        }
    }

    // CR 601.3, 702.143a: a foretold legendary card, face down in exile, is cast face up as the legendary spell it is (its owner may look at it)
    @Test
    fun emblemCastsAForetoldLegendaryCardFromExile() = scenario {
        alice.battlefield(ylva, "Plains", "Plains", counters = listOf(CounterKind.Loyalty to 8))
        alice.hand(omenJarl)
        libraries()
        alice.takesSpecialAction(omenJarl, "foretell", paying = listOf("Plains", "Plains#1"))
        alice.activates(ylva, ability = 2)
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 3)
        while (pending !is Decision.ChooseObjects) resolve()
        playOut(omenJarl)
        expect { omenJarl.zone shouldBe Zone.Battlefield }
    }

    // CR 707.2, 608.2h: the Shapeshifters copy the bounced creature as it last existed; CR 611.2a: until end of turn
    @Test
    fun shapeshiftersCopyTheBouncedCreature() = scenario {
        alice.battlefield("Island", "Island", shifter, morph)
        bob.battlefield(ogre)
        alice.hand(visage)
        libraries()
        alice.casts(visage, target = ogre)
        allPass()
        playOut(may = true)
        expect {
            ogre.zone shouldBe Zone.Hand
            shifter.power shouldBe 3
            morph.toughness shouldBe 3
            assertTrue(shifter.view.characteristics!!.hasSubtype(Subtype("Ogre")))
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { shifter.power shouldBe 1 }
    }

    // CR 613.4b, 611.2a: chapter II sets base 4/4 on both targets for good
    @Test
    fun anyNumberOfShapeshiftersBecomeFourFour() = scenario {
        alice.battlefield(shifter, morph)
        loreChapter(elks, 2)
        while (pending !is Decision.Targets) resolve()
        answer(Answer.Targets(listOf(arcanum.engine.state.TargetRef.Object(card(shifter)), arcanum.engine.state.TargetRef.Object(card(morph)))))
        playOut()
        expect {
            shifter.power shouldBe 4
            morph.toughness shouldBe 4
        }
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect { shifter.power shouldBe 4 }
    }

    // CR 120.3, 608.2c: each creature you control with power 4 or more deals damage equal to its power to the one target
    @Test
    fun eachBigCreatureDealsItsPowerToTheTarget() = scenario {
        alice.battlefield(skuld, ogre, bear)
        bob.battlefield(jarl)
        loreChapter(elks, 3)
        while (pending !is Decision.Targets) resolve()
        answer(Answer.Targets(listOf(arcanum.engine.state.TargetRef.Object(card(jarl)))))
        playOut()
        expect {
            jarl.zone shouldBe Zone.Graveyard
            bear.zone shouldBe Zone.Battlefield
        }
    }

    // CR 603.4: tapped while equipped (attacking taps it, CR 508.1f) makes a token; unequipped it doesn't
    @Test
    fun becomesTappedWhileEquippedMakesAToken() = scenario {
        alice.battlefield(singer, torc)
        attach(torc, singer)
        libraries()
        hits(singer)
        assertEquals(1, tokens("Dwarf Berserker Token").size)
    }

    @Test
    fun becomesTappedUnequippedMakesNoToken() = scenario {
        alice.battlefield(singer)
        libraries()
        hits(singer)
        assertEquals(0, tokens("Dwarf Berserker Token").size)
    }

    // CR 205.1b: still a land; CR 613.4b: 4/3 with vigilance and all creature types; CR 611.2a: until end of turn
    @Test
    fun landBecomesACreatureUntilEndOfTurn() = scenario {
        alice.battlefield(hollow, rimeGlade, rimeGlade, rimeMarsh)
        libraries()
        alice.activates(hollow, ability = 1, paying = listOf(rimeGlade, "$rimeGlade#1", rimeMarsh))
        playOut()
        expect {
            hollow.power shouldBe 4
            hollow.toughness shouldBe 3
            hollow hasKeyword Keyword.Vigilance.kind
            assertTrue(hollow.view.characteristics!!.hasSubtype(Subtype("Elf")))
            assertTrue(CardType.Land in hollow.view.characteristics!!.types)
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { assertTrue(CardType.Creature !in hollow.view.characteristics!!.types) }
    }

    // CR 205.1b: the legendary creature becomes a God too, with a counter; then it is a legal "target God" (CR 115.1)
    @Test
    fun legendaryCreatureBecomesAGod() = scenario {
        alice.battlefield(shrine, "Plains", "Plains", "Plains", "Plains", "Plains", "Plains", jarl)
        libraries()
        alice.activates(shrine, ability = 1, target = jarl)
        playOut()
        expect {
            jarl.counters(p1p1) shouldBe 1
            assertTrue(jarl.view.characteristics!!.hasSubtype(Subtype("God")))
            assertTrue(jarl.view.characteristics!!.hasSubtype(Subtype("Human")))
        }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        alice.activates(shrine, ability = 2, target = jarl)
        playOut()
        expect { jarl hasKeyword Keyword.Indestructible.kind }
    }

    // CR 702.143a: a card without foretell is foretold for {2}, the trigger pumps; CR 118.7: on a later turn it costs its mana cost less {2}
    @Test
    fun cardsInHandGainForetellForTheirCostLessTwo() = scenario {
        alice.battlefield(gorger, "Island", "Island", "Island", "Island")
        alice.hand(tidings)
        libraries()
        alice.takesSpecialAction(tidings, "foretell", paying = listOf("Island", "Island#1"))
        playOut()
        expect {
            tidings.zone shouldBe Zone.Exile
            gorger.power shouldBe 2
        }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        perform(castsOf(alice, tidings).single())
        assertEquals("{U}{U}", decision<Decision.ManaPayment>().cost.toString())
    }

    // CR 611.2a: the granted trigger stays; CR 603.2: combat damage to a player draws a card
    @Test
    fun angelGainsACombatDamageDrawTrigger() = scenario {
        alice.battlefield(angelWisp, rimeMarsh, rimeMarsh, rimeMarsh, rimeMarsh)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        alice.activates(angelWisp, ability = 0, paying = listOf(rimeMarsh, "$rimeMarsh#1", "$rimeMarsh#2", "$rimeMarsh#3"))
        playOut()
        expect { angelWisp.counters(p1p1) shouldBe 2 }
        hits(angelWisp)
        expect {
            bob.life shouldBe 17
            alice.hand.size shouldBe 1
        }
    }
}
