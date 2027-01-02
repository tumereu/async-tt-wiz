package arcanum.engine.sets.ala

import arcanum.api.Color
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.chooseNone
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.castable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** ALA chunk 03, second half: exiled lands that return tapped, one card of each of two kinds among the top four, creature cards revealed for mana, two lists
 * of verbs with one subject each, no searching of libraries, a pile of exiled cards played free. */
class AlaChunk03bUltimatumsAndLibrariesScenariosTest {
    private val bear = Cards.invent("Steppemist Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Steppemist Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val brute = Cards.invent("Steppemist Brute", "{3}{G}", "Creature — Beast", "", "4/4")
    private val titan = Cards.invent("Steppemist Titan", "{4}{G}", "Creature — Giant", "", "5/5")
    private val colossus = Cards.invent("Steppemist Wurm", "{6}{G}", "Creature — Wurm", "", "6/6")
    private val lurker = Cards.invent("Steppemist Lurker", "{3}{G}", "Creature — Elemental", "This creature's power and toughness are each equal to the number of lands you control.", "*/*")
    private val thicket = Cards.invent("Steppemist Thicket", null, "Land Creature — Forest Dryad", "", "1/1")
    private val relic = Cards.invent("Steppemist Relic", "{2}", "Artifact", "")
    private val notes = Cards.invent("Steppemist Notes", "{1}{U}", "Sorcery", "Draw two cards.")
    private val shock = Cards.invent("Steppemist Shock", "{R}", "Instant", "Steppemist Shock deals 2 damage to any target.")
    private val blaze = Cards.invent("Steppemist Blaze", "{X}{R}", "Sorcery", "Steppemist Blaze deals X damage to any target.")
    private val doom = Cards.invent("Steppemist Doom", "{B}", "Instant", "Destroy target creature.")
    private val rust = Cards.invent("Steppemist Rust", "{R}", "Instant", "Destroy target artifact.")
    private val seizing = Cards.invent("Steppemist Seizing", "{3}{U}{U}", "Sorcery", "Gain control of target permanent.")
    private val tutor = Cards.invent("Steppemist Tutor", "{1}{G}", "Sorcery", "Search your library for a basic land card, reveal it, put it into your hand, then shuffle.")
    private val seeker = Cards.invent("Steppemist Seeker", "{1}{G}", "Creature — Elf", "When this creature enters, you may search your library for a basic land card, reveal it, put it into your hand, then shuffle.", "1/1")
    private val raid = Cards.invent("Steppemist Raid", "{3}{U}{U}", "Sorcery", "Search target opponent's library for a creature card and put that card onto the battlefield under your control. Then that player shuffles.")
    private val finder = Cards.invent("Steppemist Finder", "{2}{B}", "Sorcery", "Search your library and/or graveyard for a creature card, reveal it, and put it into your hand. If you search your library this way, shuffle.")

    private val razer = Cards.invent("Steppeshear Colossus", "{3}{R}{G}{W}", "Creature — Beast",
        "When this creature enters, exile all lands.\nWhen this creature leaves the battlefield, return the exiled cards to the battlefield tapped under their owners' control.", "4/2")
    private val bounty = Cards.invent("Bounty of the Old Grove", "{2}{G}", "Sorcery",
        "Look at the top four cards of your library. You may reveal a creature card and/or a land card from among them and put the revealed cards into your hand. Put the rest on the bottom of your library in any order.")
    private val invoker = Cards.invent("Tuskhall Invoker", "{2}{G}", "Creature — Elf Druid",
        "{T}: Reveal any number of creature cards with power 5 or greater from your hand. Add {G} for each card revealed this way.", "2/2")
    private val merciless = Cards.invent("Merciless Decree", "{U}{U}{B}{B}{B}{R}{R}", "Sorcery",
        "Target opponent sacrifices a creature of their choice, discards three cards, then loses 5 life. You return a creature card from your graveyard to your hand, draw three cards, then gain 5 life.")
    private val sphere = Cards.invent("Veilglass Sphere", "{3}{U}", "Artifact", "Players can't search libraries.")
    private val chokehold = Cards.invent("Warden's Chokehold", "{3}{R}", "Enchantment", "Your opponents can't search libraries.")
    private val radiant = Cards.invent("Radiant Decree", "{W}{W}{U}{U}{U}{B}{B}", "Sorcery",
        "Exile the top five cards of your library. An opponent separates those cards into two piles. You may play lands and cast spells from one of those piles. If you cast a spell this way, you cast it without paying its mana cost.")

    // ---- Steppeshear Colossus (Realm Razer)

    // CR 607.2a, 110.2a, 110.5b: every player's lands are exiled and come back tapped, each under its owner's control, one Alice had taken from Bob too
    @Test
    fun colossusExilesAllLandsAndReturnsThemTappedToTheirOwners() = scenario(players = 3) {
        alice.battlefield("Forest", bear)
        bob.battlefield("Island", relic)
        carol.battlefield("Swamp", "Plains")
        alice.hand(seizing, razer, doom)
        alice.castsWithoutCosts(seizing, target = "Island")
        resolveAll()
        expect { "Island".controller shouldBe alice.id }
        alice.castsWithoutCosts(razer)
        resolveAll()
        expect {
            alice.battlefield.names.toSet() shouldBe setOf(bear, razer)
            bob.battlefield.names shouldBe listOf(relic)
            carol.battlefield.size shouldBe 0
            alice.exile.names shouldBe listOf("Forest")
            bob.exile.names shouldBe listOf("Island")
            carol.exile.size shouldBe 2
        }
        alice.castsWithoutCosts(doom, target = razer)
        resolveAll()
        expect {
            "Forest".controller shouldBe alice.id
            "Island".controller shouldBe bob.id
            "Swamp".controller shouldBe carol.id
            "Plains".controller shouldBe carol.id
            for (land in listOf("Forest", "Island", "Swamp", "Plains")) land.tapped shouldBe true
            bear.tapped shouldBe false
            alice.exile.size + bob.exile.size + carol.exile.size shouldBe 0
        }
    }

    // CR 603.6c, 607.2a: it left before its first ability resolved: the second finds no exiled card, then the lands are exiled for good (not a duration, so
    // CR 610.3b doesn't apply)
    @Test
    fun landsStayExiledWhenTheColossusLeftFirst() = scenario {
        alice.battlefield("Forest")
        bob.battlefield("Island")
        alice.hand(razer, doom)
        alice.castsWithoutCosts(razer)
        resolve()
        expect { stack has "ability of $razer" }
        alice.castsWithoutCosts(doom, target = razer)
        resolveAll()
        expect {
            alice.graveyard has razer
            alice.exile has "Forest"
            bob.exile has "Island"
            stack.isEmpty()
        }
    }

    // ---- Bounty of the Old Grove (Gift of the Gargantuan)

    // CR 608.2c, 401.4: one of the two creatures and the land; the other two at the bottom, the first named on top
    @Test
    fun bountyTakesACreatureAndALand() = scenario {
        alice.hand(bounty)
        alice.library(bear, "Forest", ogre, relic, "Island")
        alice.castsWithoutCosts(bounty)
        resolve()
        assertEquals(2, decision<Decision.ChooseObjects>().options.size)
        alice.chooses(ogre)
        alice.chooses("Forest")
        alice.chooses(relic, bear)
        expect {
            alice.hand.names.toSet() shouldBe setOf(ogre, "Forest")
            alice.library.names shouldBe listOf("Island", relic, bear)
        }
    }

    // CR 608.2c: no land among them: one creature at most
    @Test
    fun bountyTakesOnlyOneOfTwoCreatures() = scenario {
        alice.hand(bounty)
        alice.library(bear, relic, ogre, notes, "Island")
        alice.castsWithoutCosts(bounty)
        resolve()
        assertEquals(1, decision<Decision.ChooseObjects>().max)
        alice.chooses(bear)
        playOut(ogre)
        expect {
            alice.hand.names shouldBe listOf(bear)
            alice.library.size shouldBe 4
            alice.library.names.first() shouldBe "Island"
        }
    }

    // CR 608.2d: "you may": nothing is taken though both kinds are there
    @Test
    fun bountyMayTakeNothing() = scenario {
        alice.hand(bounty)
        alice.library(bear, "Forest", ogre, relic, "Island")
        alice.castsWithoutCosts(bounty)
        playOut()
        expect {
            alice.hand.size shouldBe 0
            alice.library.size shouldBe 5
            alice.library.names.first() shouldBe "Island"
        }
    }

    // CR 300.2, 608.2c: a land creature card is either kind: here the land, beside another creature card
    @Test
    fun aLandCreatureCountsAsEitherKind() = scenario {
        alice.hand(bounty)
        alice.library(thicket, bear, relic, notes)
        alice.castsWithoutCosts(bounty)
        resolve()
        assertEquals(2, decision<Decision.ChooseObjects>().options.size)
        alice.chooses(bear)
        alice.chooses(thicket)
        playOut()
        expect { alice.hand.names.toSet() shouldBe setOf(bear, thicket) }
    }

    // ---- Tuskhall Invoker (Sacellum Godspeaker)

    // CR 605.3b (no Stack), 701.20a, 604.3 (a power set by its own ability counts in the hand: 5 with five lands)
    @Test
    fun invokerAddsOneGreenForEachCardRevealed() = scenario {
        alice.battlefield(invoker, "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(titan, colossus, brute, relic, lurker)
        alice.activates(invoker)
        assertEquals(3, decision<Decision.ChooseObjects>().options.size)
        alice.chooses(titan, lurker)
        assertEquals(listOf<Color?>(Color.Green, Color.Green), alice.pool.map { it.color })
        expect {
            stack.isEmpty()
            alice.hand.size shouldBe 5
        }
    }

    // CR 107.1c: none revealed: no mana, the cost paid
    @Test
    fun invokerMayRevealNothing() = scenario {
        alice.battlefield(invoker)
        alice.hand(titan)
        alice.activates(invoker)
        chooseNone()
        assertEquals(0, alice.pool.size)
        expect { invoker.tapped shouldBe true }
    }

    // CR 601.2a, 605.3a: the card being cast has left the hand: another card pays for it, it can't pay for itself
    @Test
    fun invokerCantRevealTheCardBeingCast() {
        scenario {
            alice.battlefield(invoker, "Forest", "Forest", "Forest", "Forest")
            alice.hand(titan, colossus)
            alice.casts(titan)
            playOut()
            expect { alice.battlefield has titan; invoker.tapped shouldBe true }
        }
        scenario {
            alice.battlefield(invoker, "Forest", "Forest", "Forest", "Forest")
            alice.hand(titan)
            alice.casts(titan)
            assertEquals(emptyList(), decision<Decision.ManaPayment>().suggestion)
        }
    }

    // ---- Merciless Decree (Cruel Ultimatum)

    // CR 608.2c, 701.21a, 701.9b: Bob chooses his creature and his three cards, then Alice the creature card; Carol has no part in it
    @Test
    fun decreeTakesFromTheTargetAndGivesToYou() = scenario(players = 3) {
        alice.hand(merciless)
        alice.graveyard(bear, brute, relic)
        alice.library("Forest", "Forest", "Forest", "Island")
        bob.battlefield(ogre, titan)
        bob.hand(relic, notes, shock, doom)
        carol.battlefield(bear)
        carol.hand(relic)
        alice.castsWithoutCosts(merciless, target = "bob")
        resolve()
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        bob.chooses(ogre)
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        bob.chooses(relic, notes, shock)
        assertEquals(alice.id, decision<Decision.ChooseObjects>().player)
        alice.chooses(brute)
        expect {
            bob.battlefield.names shouldBe listOf(titan)
            bob.hand.names shouldBe listOf(doom)
            bob.graveyard.names.toSet() shouldBe setOf(ogre, relic, notes, shock)
            bob.life shouldBe 15
            alice.hand.names.sortedBy { it } shouldBe listOf("Forest", "Forest", "Forest", brute).sorted()
            alice.life shouldBe 25
            carol.battlefield has bear
            carol.hand.size shouldBe 1
            carol.life shouldBe 20
        }
    }

    // CR 609.3: as much as possible: no creature and one card in hand; nothing to return
    @Test
    fun decreeDoesWhatItCan() = scenario {
        alice.hand(merciless)
        alice.graveyard(relic)
        alice.library("Forest", "Forest", "Forest", "Island")
        bob.hand(notes)
        alice.castsWithoutCosts(merciless, target = "bob")
        playOut(relic)
        expect {
            bob.hand.size shouldBe 0
            bob.life shouldBe 15
            alice.graveyard has relic
            alice.hand.names shouldBe listOf("Forest", "Forest", "Forest")
            alice.life shouldBe 25
        }
    }

    // CR 404.1, 608.2c: the creature Bob sacrifices is Alice's card, in her graveyard by the time she returns one
    @Test
    fun decreeReturnsTheCreatureJustSacrificed() = scenario {
        alice.battlefield(bear)
        alice.hand(merciless)
        alice.library("Forest", "Forest", "Forest")
        bob.hand(seizing)
        bob.castsWithoutCosts(seizing, target = bear)
        resolveAll()
        expect { bear.controller shouldBe bob.id }
        alice.castsWithoutCosts(merciless, target = "bob")
        playOut(bear)
        expect {
            alice.hand has bear
            alice.hand.size shouldBe 4
            bob.graveyard lacks bear
        }
    }

    // ---- Veilglass Sphere (Mindlock Orb), Warden's Chokehold (the same for your opponents)

    // CR 101.2, 701.23a, 609.3: its own controller can't search either, and a search they may make isn't asked about (CR 608.2d)
    @Test
    fun sphereStopsItsController() = scenario {
        alice.battlefield(sphere)
        alice.hand(tutor, seeker)
        alice.library("Forest", "Island")
        alice.castsWithoutCosts(tutor)
        resolveAll()
        assertNull(pending)
        alice.castsWithoutCosts(seeker)
        resolveAll()
        assertNull(pending)
        expect {
            alice.hand.size shouldBe 0
            alice.library.size shouldBe 2
            alice.battlefield has seeker
        }
    }

    // CR 101.2, 611.3a: nobody searches another player's library; once the Sphere is gone they do
    @Test
    fun sphereStopsSearchingAnotherPlayersLibraryWhileItIsThere() = scenario(players = 3) {
        alice.battlefield(sphere)
        bob.hand(raid, raid, rust)
        carol.library(bear, "Forest")
        bob.castsWithoutCosts(raid, target = "carol")
        resolveAll()
        assertNull(pending)
        expect { carol.library.size shouldBe 2 }
        bob.castsWithoutCosts(rust, target = sphere)
        resolveAll()
        bob.castsWithoutCosts(raid, target = "carol")
        resolveAll()
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        bob.chooses(bear)
        resolveAll()
        expect { bear.controller shouldBe bob.id }
    }

    // CR 101.2, 609.3: only the library is closed; the graveyard is still searched
    @Test
    fun sphereLeavesTheGraveyardToSearch() = scenario {
        alice.battlefield(sphere)
        alice.hand(finder)
        alice.graveyard(bear)
        alice.library(ogre, "Forest")
        alice.castsWithoutCosts(finder)
        playOut(ogre, bear, options = listOf("graveyard"))
        expect {
            alice.hand.names shouldBe listOf(bear)
            alice.library.size shouldBe 2
        }
    }

    // CR 101.2: "your opponents": Alice searches, Bob and Carol don't
    @Test
    fun chokeholdStopsOnlyTheOpponents() = scenario(players = 3) {
        alice.battlefield(chokehold)
        alice.hand(tutor)
        alice.library("Forest", "Forest")
        bob.hand(tutor)
        bob.library("Island", "Island")
        carol.hand(raid)
        bob.castsWithoutCosts(tutor)
        resolveAll()
        carol.castsWithoutCosts(raid, target = "alice")
        resolveAll()
        assertNull(pending)
        expect { bob.hand.size shouldBe 0 }
        alice.castsWithoutCosts(tutor)
        playOut("Forest")
        expect { alice.hand has "Forest" }
    }

    // ---- Radiant Decree (Brilliant Ultimatum)

    /** The Decree resolves up to the pile Alice takes: [by] separates the five exiled cards, [first] the pile named first, and Alice [takes] one. */
    private fun Scenario.separates(by: ScenarioPlayer, vararg first: String, takes: String) {
        alice.castsWithoutCosts(radiant)
        resolve()
        if (pending is Decision.ChoosePlayer) answer(Answer.Player(by.id))
        decision<Decision.ChooseObjects>().let {
            assertEquals(by.id, it.player)
            assertEquals(5, it.options.size)
        }
        if (first.isEmpty()) chooseNone() else by.chooses(*first)
        assertEquals(alice.id, decision<Decision.ChooseOption>().player)
        answer(Answer.Option(takes))
    }

    // CR 700.3, 608.2g, 305.2a: Carol, whom Alice picked, separates; Alice plays the land and casts both spells free in her order, the last one cast
    // resolving first (CR 405.5); the other pile stays in exile
    @Test
    fun radiantPlaysOnePileInTheOrderYouChoose() = scenario(players = 3) {
        alice.hand(radiant)
        alice.library("Forest", bear, shock, ogre, "Island", "Plains")
        separates(carol, "Forest", bear, shock, takes = "first")
        assertEquals(3, decision<Decision.ChooseObjects>().options.size)
        alice.chooses("Forest")
        may(true)
        alice.chooses(bear)
        may(true)
        may(true)
        targetsIfAsked("bob")
        expect {
            stack has bear
            stack has shock
            "Forest".controller shouldBe alice.id
            "Forest".tapped shouldBe false
        }
        resolve()
        expect {
            bob.life shouldBe 18
            stack has bear
        }
        resolveAll()
        expect {
            alice.battlefield has bear
            alice.exile.names.toSet() shouldBe setOf(ogre, "Island")
            alice.library.names shouldBe listOf("Plains")
        }
    }

    // CR 305.2b, 305.3: the turn's land play is used: the land stays in exile, the spell is cast
    @Test
    fun radiantCantPlayALandWithoutALandPlayLeft() = scenario {
        alice.hand(radiant, "Swamp")
        alice.library("Forest", bear, ogre, "Island", relic)
        alice.plays("Swamp")
        separates(bob, "Forest", bear, takes = "first")
        playOut("Forest", bear)
        expect {
            alice.battlefield has bear
            alice.exile.names.toSet() shouldBe setOf("Forest", ogre, "Island", relic)
        }
    }

    // CR 700.3d: a pile may be empty, and Alice may take it: nothing is played and every card stays in exile, for good (the permission ends with the
    // resolution)
    @Test
    fun radiantWithAnEmptyPile() = scenario {
        alice.battlefield("Plains", "Swamp", "Mountain")
        alice.hand(radiant, shock)
        alice.library("Forest", bear, ogre, "Island", relic)
        separates(bob, takes = "first")
        assertNull(pending)
        expect { alice.exile.size shouldBe 5 }
        assertEquals(listOf<String?>(shock), castable(alice))
    }

    // CR 608.2g, 107.3b: a card declined stays in exile and can't be cast later; X is 0 in a cost that isn't paid
    @Test
    fun radiantMayLeaveACardAndCastsWithXZero() = scenario {
        alice.battlefield("Forest", "Forest", "Mountain")
        alice.hand(radiant, tutor)
        alice.library(bear, blaze, ogre, "Island", relic)
        separates(bob, ogre, "Island", relic, takes = "second")
        alice.chooses(bear)
        may(false)
        may(true)
        targetsIfAsked("bob")
        playOut("bob")
        expect {
            alice.graveyard has blaze
            bob.life shouldBe 20
            alice.exile has bear
        }
        assertEquals(listOf<String?>(tutor), castable(alice))
    }
}
