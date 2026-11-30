package arcanum.engine.sets.khm

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.aliceUpkeep
import arcanum.engine.sets.spm.loreChapter
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test

/**
 * KHM chunk 06: Crew, fight and mill. What the engine hadn't played: a token copy of a target token made by a crewed Vehicle's attack, a
 * fight after an indestructible pump settled by a snow count, an upkeep exile of two cards that sacrifices its creature when fewer could be
 * exiled, an untargeted choice in each graveyard (exiled and then cast with any colour of mana, shuffled into the owners' libraries), a card
 * put from the graveyard onto the battlefield after a mill, and a mill then return that draws when nothing can be returned.
 */
class KhmChunk06CrewFightMillScenariosTest {
    private val bear = Cards.invent("Khm06 Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Khm06 Plain Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val hauler = Cards.invent("Khm06 Big Hauler", "{3}{G}", "Creature — Giant", "", "4/4")
    private val idol = Cards.invent("Khm06 Rime Idol", "{1}", "Snow Artifact", "")
    private val catCall = Cards.invent("Khm06 Cat Call", "{0}", "Instant", "Create a 2/2 green Cat creature token.")
    private val brute = Cards.invent("Khm06 Ember Brute", "{1}{R}", "Creature — Ogre", "", "2/2")
    private val sprite = Cards.invent("Khm06 Reef Sprite", "{U}", "Creature — Faerie", "", "1/1")
    private val elf = Cards.invent("Khm06 Glade Elf", "{G}", "Creature — Elf", "", "1/1")

    private val chariot = Cards.invent("Hrefna's Chariot", "{3}{G}", "Legendary Artifact — Vehicle", """
        When Hrefna's Chariot enters, create two 2/2 green Cat creature tokens.
        Whenever Hrefna's Chariot attacks, create a token that's a copy of target token you control.
        Crew 4
    """, "4/4")
    private val scuffle = Cards.invent("Snowdrift Scuffle", "{G}", "Snow Sorcery",
        "Choose target creature you control and target creature you don't control. If you control three or more snow permanents, the creature you control gets +1/+0 and gains indestructible until end of turn. Then those creatures fight each other. (Each deals damage equal to its power to the other.)")
    private val vethra = Cards.invent("Vethra, God of Endings", "{2}{B}", "Legendary Creature — God", """
        Deathtouch
        At the beginning of your upkeep, exile two cards from your graveyard. If you can't, sacrifice Vethra and draw a card.
    """, "6/6")
    private val treachery = Cards.invent("King Orrin's Treachery", "{1}{U}{B}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I — Each player mills four cards. Then you may exile a creature or planeswalker card from each graveyard.
        II, III — Until end of turn, you may cast spells from among cards exiled with this Saga, and you may spend mana as though it were mana of any color to cast those spells.
    """)
    private val seasons = Cards.invent("The Turning Seasons", "{G}{U}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I — Mill three cards.
        II — Return up to two target snow permanent cards from your graveyard to your hand.
        III — Choose three cards in each graveyard. Their owners shuffle those cards into their libraries.
    """)
    private val halvar = Cards.invent("Halvar Gathers the Elves", "{2}{B}{G}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I — Mill three cards. You may put an Elf or Tyvar card from your graveyard onto the battlefield.
        II — Put a +1/+1 counter on each Elf you control.
        III — Whenever an Elf you control attacks this turn, target creature an opponent controls gets -1/-1 until end of turn.
    """)
    private val harbor = Cards.invent("Harbor of Skjold", null, "Land", """
        This land enters tapped.
        {T}: Add {U}.
        {3}{U}{B}{B}, {T}, Sacrifice this land: Mill four cards, then return a creature card from your graveyard to the battlefield tapped. (To mill a card, put the top card of your library into your graveyard.)
    """)
    private val insight = Cards.invent("Taproot Insight", "{1}{G}", "Sorcery",
        "Mill three cards, then return a land card or Elf card from your graveyard to your hand. If you can't, draw a card. (To mill a card, put the top card of your library into your graveyard.)")

    // CR 702.122a: crewed by a 4-power creature; CR 707.2, 111.1: the attack trigger copies the target Cat token
    @Test
    fun chariotCopiesATargetTokenWhenItAttacks() = scenario {
        alice.battlefield(chariot, hauler)
        alice.hand(catCall)
        alice.casts(catCall)
        playOut()
        alice.activates(chariot, ability = 0, choosing = listOf(hauler))
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(chariot, defender = "bob")
        playOut("Cat Token")
        expect { tokens("Cat Token").size shouldBe 2 }
    }

    // CR 608.2c: three snow permanents, so the creature gets +1/+0 and indestructible before the fight (CR 701.14a, 702.12b)
    @Test
    fun scuffleWithThreeSnowPermanentsKeepsTheCreature() = scenario {
        alice.battlefield("Forest", bear, idol, idol, idol)
        bob.battlefield(ogre)
        alice.hand(scuffle)
        alice.casts(scuffle, targets = listOf(bear, ogre))
        allPass()
        expect {
            bear.zone shouldBe Zone.Battlefield
            ogre.zone shouldBe Zone.Graveyard
        }
    }

    // CR 701.14a: with two snow permanents there's no pump: the 2/2 dies and the 3/3 survives its 2 damage
    @Test
    fun scuffleWithTwoSnowPermanentsIsAPlainFight() = scenario {
        alice.battlefield("Forest", bear, idol, idol)
        bob.battlefield(ogre)
        alice.hand(scuffle)
        alice.casts(scuffle, targets = listOf(bear, ogre))
        allPass()
        expect {
            bear.zone shouldBe Zone.Graveyard
            ogre.zone shouldBe Zone.Battlefield
        }
    }

    // CR 609.3: with one card in the graveyard it is exiled, but two can't be, so Vethra is sacrificed and a card drawn
    @Test
    fun vethraWithOneCardExilesItAndIsSacrificed() = scenario {
        alice.battlefield(vethra)
        alice.graveyard("Plains")
        aliceUpkeep("Island")
        playOut()
        expect {
            alice.exile has "Plains"
            vethra.zone shouldBe Zone.Graveyard
            alice.hand has "Island"
        }
    }

    // CR 608.2d: with three cards Alice chooses two to exile and Vethra stays
    @Test
    fun vethraWithThreeCardsExilesTwoAndStays() = scenario {
        alice.battlefield(vethra)
        alice.graveyard("Plains", "Swamp", "Mountain")
        aliceUpkeep("Island")
        playOut("Plains", "Swamp")
        expect {
            alice.exile has "Plains"
            alice.exile has "Swamp"
            alice.graveyard has "Mountain"
            vethra.zone shouldBe Zone.Battlefield
            alice.hand lacks "Island"
        }
    }

    // CR 404.1, 607.2a: Alice exiles a creature card from each opponent's graveyard (none of hers); CR 609.4b: on chapter II she casts the
    // red one with Islands, under her control (CR 108.4a)
    @Test
    fun treacheryExilesFromEachGraveyardThenCastsWithAnyColor() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        alice.battlefield(treachery, counters = listOf(CounterKind.Lore to 0))
        bob.graveyard(brute)
        carol.graveyard(sprite)
        listOf(alice, bob, carol).forEach { it.library("Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains") }
        turn(number = 3, step = TurnStep.Draw)
        allPass()
        playOut(brute, sprite)
        expect {
            brute.zone shouldBe Zone.Exile
            sprite.zone shouldBe Zone.Exile
            alice.graveyard.size shouldBe 4
        }
        advanceTo(TurnStep.PrecombatMain, turn = 6)
        playOut()
        alice.casts(brute)
        allPass()
        expect {
            brute.zone shouldBe Zone.Battlefield
            brute.controller shouldBe alice.id
        }
    }

    // CR 609.3: three of Alice's four cards and both of Bob's go back; CR 701.24a: each owner's library, shuffled
    @Test
    fun seasonsShufflesThreeCardsOfEachGraveyard() = scenario(players = 3) {
        alice.graveyard("Plains", "Island", "Swamp", "Mountain")
        bob.graveyard("Forest", "Forest")
        loreChapter(seasons, 3)
        playOut("Plains", "Island", "Swamp", "Forest", "Forest")
        expect {
            alice.graveyard has "Mountain"
            alice.graveyard lacks "Plains"
            bob.graveyard.size shouldBe 0
            bob.library.size shouldBe 4
        }
    }

    // CR 701.17a, 608.2d: the milled Elf is put onto the battlefield
    @Test
    fun halvarPutsAMilledElfOntoTheBattlefield() = scenario {
        loreChapter(halvar, 1, elf, "Plains", "Plains")
        playOut(elf)
        expect { elf.zone shouldBe Zone.Battlefield }
    }

    // CR 614.1c: the land enters tapped
    @Test
    fun harborEntersTapped() = scenario {
        alice.hand(harbor)
        alice.plays(harbor)
        expect { harbor.tapped shouldBe true }
    }

    // CR 701.17a: mill four, then the milled creature card returns tapped (CR 110.5b)
    @Test
    fun harborReturnsAMilledCreatureTapped() = scenario {
        alice.battlefield(harbor, "Island", "Island", "Island", "Island", "Swamp", "Swamp")
        alice.library("Plains", bear, "Plains", "Plains", "Island")
        alice.activates(harbor, ability = 1)
        playOut()
        expect {
            bear.zone shouldBe Zone.Battlefield
            bear.tapped shouldBe true
            harbor.zone shouldBe Zone.Graveyard
        }
    }

    // CR 609.3: no land or Elf card to return, so a card is drawn
    @Test
    fun insightDrawsWhenNothingCanBeReturned() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(insight)
        alice.library(bear, bear, bear, "Plains")
        alice.casts(insight)
        playOut()
        expect {
            alice.hand has "Plains"
            alice.graveyard.size shouldBe 4
        }
    }

    // CR 608.2d: a milled land card is returned instead, and nothing is drawn
    @Test
    fun insightReturnsAMilledLand() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(insight)
        alice.library(bear, "Island", bear, "Plains")
        alice.casts(insight)
        playOut("Island")
        expect {
            alice.hand has "Island"
            alice.hand lacks "Plains"
        }
    }
}
