package arcanum.engine.sets.khm

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ecl.Ecl.bolt
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertTrue

/** KHM fixes: "another" in a dies trigger never offers the dead card itself, ... */
class KhmFixesScenariosTest {
    private val marshal = Cards.invent("Khmfx Gleaming Marshal", "{1}{W}{W}", "Creature — Angel Warrior",
        "Flying\nWhen this creature enters or dies, you may exile another creature card from your graveyard. When you do, put a +1/+1 counter on each creature you control other than this creature that shares a creature type with the exiled card.", "3/3")
    private val devotee = Cards.invent("Khmfx Grove Devotee", "{1}{B}{G}", "Creature — Elf Warrior",
        "When this creature dies, return another target Elf card from your graveyard to your hand.", "3/2")
    private val warrior = Cards.invent("Khmfx Shield Warrior", "{1}{W}", "Creature — Human Warrior", "", "2/2")
    private val elf = Cards.invent("Khmfx Moss Elf", "{G}", "Creature — Elf", "", "1/1")

    // CR 400.7, 603.10a: the dies trigger's "another creature card from your graveyard" is any card but the one this creature became
    @Test
    fun marshalDyingCantExileItself() = scenario {
        alice.battlefield("Mountain", marshal, warrior)
        alice.graveyard(elf)
        alice.hand(bolt)
        alice.casts(bolt, target = marshal)
        resolveAll()
        answer(Answer.YesNo(true))
        // the Elf is the only other creature card, so nothing is left to choose
        assertTrue(pending !is Decision.ChooseObjects, "$pending")
        resolveAll()
        expect {
            alice.exile has elf
            alice.graveyard has marshal
        }
    }

    // CR 400.7, 603.10a, 115.1: "another target Elf card from your graveyard" can't target the card this creature became
    @Test
    fun devoteeDyingCantReturnItself() = scenario {
        alice.battlefield("Mountain", devotee)
        alice.hand(bolt)
        alice.casts(bolt, target = devotee)
        resolveAll()
        expect {
            alice.graveyard has devotee
            alice.hand.size shouldBe 0
        }
    }

    private val reflection = Cards.invent("Khmfx Glass Omen", "{1}{U}", "Instant", """
        Choose target nonlegendary creature. The next time one or more creatures or planeswalkers enter this turn, they enter as copies of the chosen creature.
        Foretell {U} (During your turn, you may pay {2} and exile this card from your hand face down. Cast it on a later turn for its foretell cost.)
    """)
    private val bear = Cards.invent("Khmfx Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Khmfx Plain Ogre", "{2}{G}", "Creature — Ogre", "", "4/4")

    // CR 608.2h, 707.2: the chosen creature has left the battlefield before the next creature enters: it still enters as a copy of the
    // chosen creature as it last existed
    @Test
    fun reflectionCopiesTheChosenCreatureAsItLastExisted() = scenario(players = 3) {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(bear, "Island", "Island", "Mountain")
        bob.battlefield("Forest", "Forest", "Forest")
        alice.hand(reflection, bolt)
        bob.hand(ogre)
        alice.casts(reflection, target = bear)
        allPass()
        bob.casts(ogre)
        bob.passes()
        carol.passes()
        alice.casts(bolt, target = bear)
        allPass()
        expect { alice.graveyard has bear }
        allPass()
        expect {
            ogre.power shouldBe 2
            ogre.subtypes shouldBe listOf(arcanum.api.Subtype("Bear"))
            ogre.controller shouldBe bob.id
        }
    }

    private val trickery = Cards.invent("Khmfx Trickster's Ruse", "{1}{R}", "Instant",
        "Counter target spell. Choose 1, 2, or 3 at random. Its controller mills that many cards, then exiles cards from the top of their library until they exile a nonland card with a different name than that spell. They may cast that card without paying its mana cost. Then they put the exiled cards on the bottom of their library in a random order.")
    private val diceLover = Cards.invent("Khmfx Dice Charm", "{1}", "Artifact", "Whenever you roll one or more dice, you gain 1 life.")
    private val millA = Cards.invent("Khmfx Mill Fodder", "{U}", "Sorcery", "Draw a card.")
    private val millB = Cards.invent("Khmfx Mill Chaff", "{U}", "Sorcery", "Draw a card.")
    private val bottom = Cards.invent("Khmfx Deep Card", "{U}", "Sorcery", "Draw a card.")

    // CR 701.6a, 701.17a, 608.2g, 608.2h: the number is chosen at random (here 2), not rolled (CR 706: "whenever you roll" doesn't see it); the
    // countered spell's controller mills that many, exiles past a land and a card with the spell's name to a nonland card, casts it free, and
    // the other exiled cards go to the bottom of their library; the third player is untouched
    @Test
    fun trickeryMillsARandomNumberAndCastsTheFirstDifferentNonlandCard() = scenario(players = 3) {
        turn(number = 2, active = bob, priority = bob)
        alice.battlefield("Mountain", "Mountain", diceLover)
        bob.battlefield("Forest", "Forest", "Forest")
        bob.hand(ogre)
        bob.library(millA, millB, "Forest", ogre, elf, bottom)
        carol.library(millA)
        alice.hand(trickery)
        bob.casts(ogre)
        bob.passes()
        carol.passes()
        random(Answer.DieRolls(listOf(2)))
        alice.casts(trickery, target = ogre)
        allPass()
        if (pending is Decision.May) answer(Answer.YesNo(true))
        resolveAll()
        expect {
            bob.graveyard has millA
            bob.graveyard has millB
            bob.graveyard has ogre
            bob.battlefield has elf
            elf.controller shouldBe bob.id
            bob.library.size shouldBe 3
            bob.library.names.first() shouldBe bottom
            carol.library has millA
            alice.life shouldBe 20
        }
    }

    private val cosima = Cards.inventFaces("ModalDoubleFaced",
        face("Khmfx Voyager, God of Tides", "{2}{U}", "Legendary Creature — God", """
            At the beginning of your upkeep, you may exile Khmfx Voyager. If you do, it gains "Whenever a land you control enters, if Khmfx Voyager is exiled, you may put a voyage counter on it. If you don't, return Khmfx Voyager to the battlefield with X +1/+1 counters on it and draw X cards, where X is the number of voyage counters on it."
        """, "2/4", null, null),
        face("Khmfx Omen Keel", "{1}{U}", "Legendary Artifact — Vehicle", """
            Whenever a Vehicle you control deals combat damage to a player, that player exiles that many cards from the top of their library. You may play lands from among those cards for as long as they remain exiled.
            Crew 1
        """, "3/3", null, null),
    )
    private val landCall = Cards.invent("Khmfx Land Call", "{G}", "Sorcery", "You may put a land card from your hand onto the battlefield.")
    private val drawn = Cards.invent("Khmfx Drawn Card", "{U}", "Sorcery", "Draw a card.")

    // CR 113.6k, 603.4, 400.7: the exiled card has the gained ability and it triggers from exile; a counter the first time, then declined: it
    // returns with X +1/+1 counters and its owner draws X, X counted on it in exile (CR 608.2h); the counter goes on the card in exile (CR 122.1)
    @Test
    fun voyagerSailsAndReturnsWithItsVoyageCounters() = scenario(players = 3) {
        alice.battlefield(cosima, "Forest")
        alice.hand("Island", "Plains", landCall)
        alice.library(drawn, drawn, drawn)
        beginStep(TurnStep.Upkeep)
        resolveAll()
        answer(Answer.YesNo(true))
        resolveAll()
        expect { alice.exile has cosima }
        advanceTo(TurnStep.PrecombatMain)
        val library = state.player(alice.id).library.size
        alice.plays("Island")
        resolveAll()
        answer(Answer.YesNo(true))
        resolveAll()
        expect { alice.exile has cosima }
        alice.casts(landCall)
        resolveAll()
        if (pending is Decision.ChooseObjects) alice.chooses("Plains")
        resolveAll()
        answer(Answer.YesNo(false))
        resolveAll()
        expect {
            alice.battlefield has cosima
            cosima.power shouldBe 3
            cosima.toughness shouldBe 5
        }
        kotlin.test.assertEquals(library - 1, state.player(alice.id).library.size)
    }

    private val omenShip = Cards.invent("Khmfx Omen Ship", "{1}{U}", "Legendary Artifact — Vehicle", """
        Whenever a Vehicle you control deals combat damage to a player, that player exiles that many cards from the top of their library. You may play lands from among those cards for as long as they remain exiled.
        Crew 1
    """, "3/3")
    private val raft = Cards.invent("Khmfx Raider Raft", "{2}", "Artifact Creature — Vehicle", "", "2/2")
    private val sorcery = Cards.invent("Khmfx Plain Sorcery", "{U}", "Sorcery", "Draw a card.")

    // CR 510.2, 120.3, 305.1: a Vehicle you control deals 2 combat damage to bob: bob exiles his top two cards; you may play the land among them
    // (your land drop), not the sorcery; carol's library is untouched
    @Test
    fun omenShipExilesThatManyAndLetsYouPlayTheLands() = scenario(players = 3) {
        alice.battlefield(raft)
        alice.battlefield(omenShip)
        bob.library("Swamp", sorcery, "Island")
        carol.library("Mountain")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(raft, defender = "bob")
        playOut()
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.exile has "Swamp"
            bob.exile has sorcery
            bob.library.size shouldBe 1
            carol.library.size shouldBe 1
        }
        alice.plays("Swamp")
        expect { alice.battlefield has "Swamp" }
        kotlin.test.assertFails { alice.casts(sorcery) }
    }

    private val velka = Cards.inventFaces("ModalDoubleFaced",
        face("Khmfx Velka, God of Deceit", "{1}{B}", "Legendary Creature — God", """
            When Khmfx Velka enters, each opponent reveals their hand. For each opponent, exile a creature card they revealed this way until Khmfx Velka leaves the battlefield.
            {X}: Choose a creature card exiled with Khmfx Velka with mana value X. Khmfx Velka becomes a copy of that card.
        """, "2/1", null, null),
        face("Khmfx Tobalt, Starry Impostor", "{5}{B}{R}", "Legendary Planeswalker — Tibalt", """
            As Khmfx Tobalt enters, you get an emblem with "You may play cards exiled with Khmfx Tobalt, Starry Impostor, and you may spend mana as though it were mana of any color to cast those spells."
            [+2]: Exile the top card of each player's library.
            [−3]: Exile target artifact or creature.
            [−8]: Exile all graveyards. Add {R}{R}{R}.
        """, null, "5", null),
    )
    private val wolf = Cards.invent("Khmfx Tall Wolf", "{2}{G}", "Creature — Wolf", "", "3/3")
    private val sprite = Cards.invent("Khmfx Small Sprite", "{U}", "Creature — Faerie", "", "1/1")
    private val walkerBane = Cards.invent("Khmfx Walker Bane", "{B}", "Instant", "Destroy target planeswalker.")

    // CR 701.20a, 101.4, 610.3: both opponents' hands are revealed; Alice chooses a creature card of each (of two each), and they are exiled
    // together. CR 107.3a, 707.2, 611.2a: {X} with X = 3 chooses the 3-mana card exiled with it and it becomes a copy of that card for good.
    // CR 610.3c: when it leaves the battlefield, the cards return to their owners' hands
    @Test
    fun velkaExilesACreatureCardOfEachOpponentAndBecomesACopyOfOne() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Mountain")
        alice.hand(velka, bolt)
        bob.hand(bear, ogre, walkerBane)
        carol.hand(wolf, sprite)
        alice.casts(velka)
        resolveAll()
        alice.chooses(bear)
        alice.chooses(wolf)
        resolveAll()
        expect {
            bob.exile has bear
            bob.hand has ogre
            bob.hand has walkerBane
            carol.exile has wolf
            carol.hand has sprite
        }
        alice.activates("Khmfx Velka, God of Deceit", x = 3)
        resolveAll()
        if (pending is Decision.ChooseObjects) alice.chooses(wolf)
        resolveAll()
        expect {
            velka.power shouldBe 3
            velka.subtypes shouldBe listOf(arcanum.api.Subtype("Wolf"))
            bob.exile has bear
            carol.exile has wolf
        }
        alice.casts(bolt, target = velka)
        resolveAll()
        expect {
            alice.graveyard has velka
            bob.hand has bear
            carol.hand has wolf
            carol.hand has sprite
        }
    }

    // CR 614.1c, 114.2: as the back face enters, Alice gets the emblem; CR 607.1d, 607.2a: it lets her play only the cards that permanent's
    // abilities exiled (the +2 took each player's top card), not a card exiled otherwise; CR 609.4b: her red and black mana casts Bob's green
    // card; CR 608.2h: after the planeswalker has left the battlefield, the cards it exiled stay playable
    @Test
    fun tobaltsEmblemPlaysTheCardsItExiledWithAnyColour() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Swamp")
        alice.hand(velka, walkerBane)
        alice.library("Plains")
        bob.library(bear)
        carol.library(wolf)
        bob.exile(sprite)
        alice.casts(velka, way = arcanum.engine.input.CastWay(face = 1))
        resolveAll()
        alice.activates("Khmfx Tobalt, Starry Impostor")
        resolveAll()
        expect {
            alice.exile has "Plains"
            bob.exile has bear
            carol.exile has wolf
        }
        kotlin.test.assertFails { alice.casts(sprite) }
        alice.casts(walkerBane, target = "Khmfx Tobalt, Starry Impostor")
        resolveAll()
        expect { alice.graveyard has velka }
        alice.casts(bear)
        resolveAll()
        alice.plays("Plains")
        expect {
            alice.battlefield has bear
            alice.battlefield has "Plains"
            carol.exile has wolf
        }
    }
}
