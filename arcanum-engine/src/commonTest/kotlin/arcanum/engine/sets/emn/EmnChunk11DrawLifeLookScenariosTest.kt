package arcanum.engine.sets.emn

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb.bear
import arcanum.engine.sets.blb.Blb.boar
import arcanum.engine.sets.blb.Blb.giant
import arcanum.engine.sets.blb.Blb.idol
import arcanum.engine.sets.blb.Blb.mouse
import arcanum.engine.sets.blb.Blb.ogre
import arcanum.engine.sets.blb.Blb.otter
import arcanum.engine.sets.blb.Blb.p1p1
import arcanum.engine.sets.blb.Blb.ponder
import arcanum.engine.sets.blb.Blb.pump
import arcanum.engine.sets.blb.Blb.shock
import arcanum.engine.sets.blb.Blb.unsummon
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.eoe.permissionWay
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.setup.GameResult
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * EMN chunk 11 in play: permanents of two players that stay tapped, a life total exchanged with a toughness, cards counted by name, creatures watched
 * by toughness as they die, discards that pay a cost and trigger, planeswalkers put onto the battlefield from the library, and a creature cast from
 * exile again and again. The invented names carry the oracle text of the real cards.
 */
class EmnChunk11DrawLifeLookScenariosTest {
    private val selwyn = Cards.invent("Selwyn, Moonlit Scholar", "{1}{G}{W}{U}", "Legendary Planeswalker — Selwyn", """
        [+1]: Choose up to two target creatures. Until your next turn, whenever either of those creatures deals combat damage, you draw a card.
        [−2]: Tap up to two target nonland permanents. They don't untap during their controller's next untap step.
        [−7]: Draw three cards. You get an emblem with "You may cast spells from your hand without paying their mana costs."
    """, loyalty = "4")
    private val demise = Cards.invent("Foregone Demise", "{5}{B}", "Sorcery", "Destroy target creature. Its controller loses 2 life and you gain 2 life.")
    private val call = Cards.invent("Call of the Unmade", "{2}{G}{G}", "Enchantment",
        "Whenever you cast an Eldrazi creature spell with mana value 7 or greater, draw two cards.")
    private val season = Cards.invent("Stocktaking Season", "{1}{U}", "Sorcery",
        "Draw a card, then draw cards equal to the number of cards named Stocktaking Season in your graveyard.")
    private val watcher = Cards.invent("Hollowbough Watcher", "{4}{G}{G}", "Creature — Treefolk",
        "Whenever a creature you control with toughness 4 or greater dies, draw a card.", "6/6")
    private val lurker = Cards.invent("Quayside Lurker", "{1}{U}", "Creature — Human Horror", """
        Skulk (This creature can't be blocked by creatures with greater power.)
        Whenever this creature deals combat damage to a player, you may draw a card. If you do, discard a card.
        Whenever you discard a creature card, you may pay {2}. If you do, create a 3/2 colorless Eldrazi Horror creature token.
    """, "1/1")
    private val oak = Cards.invent("Oak of Damnation", "{3}{B}", "Creature — Plant", """
        Defender
        {T}: Exchange target opponent's life total with this creature's toughness.
    """, "0/13")
    private val graveYield = Cards.invent("Gravesown Yield", "{B}", "Enchantment", """
        Zombies you control have menace. (They can't be blocked except by two or more creatures.)
        {3}{B}, Exile a creature card from your graveyard: Create a 2/2 black Zombie creature token.
    """)
    private val quiet = Cards.invent("Quiet the Mind", "{1}{W}", "Enchantment", "{W}, Discard a card: You gain 3 life.")
    private val rally = Cards.invent("Rally the Oathsworn", "{4}{W}{W}", "Sorcery",
        "Look at the top seven cards of your library. Put up to two planeswalker cards from among them onto the battlefield. Put the rest on the bottom of " +
            "your library in a random order.")
    private val crusade = Cards.invent("Crusade of Reprisal", "{3}{W}{B}", "Enchantment",
        "Whenever a creature you control attacks, defending player loses 1 life and you gain 1 life.")
    private val penitent = Cards.invent("Chapel Penitent", "{2}{B}", "Creature — Human Cleric", "{B}, {T}, Discard a card: Each player loses 2 life.", "2/3")
    private val affliction = Cards.invent("Undying Affliction", "{3}", "Creature — Eldrazi Horror", """
        You may cast this card from exile.
        When this creature becomes the target of a spell or ability an opponent controls, exile this creature.
    """, "3/3")

    private val hatchling = Cards.invent("Voidmarsh Hatchling", "{X}{2}", "Creature — Eldrazi", "", "2/2")
    private val unmaker = Cards.invent("Voidmarsh Unmaker", "{7}", "Creature — Eldrazi", "", "7/7")
    private val steadingGolem = Cards.invent("Steading Hill Golem", "{7}", "Artifact Creature — Golem", "", "7/7")
    private val voidWhisper = Cards.invent("Voidmarsh Whisper", "{7}", "Kindred Sorcery — Eldrazi", "You gain 1 life.")
    private val denial = Cards.invent("Millpond Denial", "{U}", "Instant", "Counter target spell.")
    private val burial = Cards.invent("Millpond Burial", "{B}", "Instant", "Destroy target creature.")
    private val wilting = Cards.invent("Millpond Wilting", "{B}", "Instant", "Target creature gets -5/-5 until end of turn.")
    private val flood = Cards.invent("Millpond Flood", "{2}{B}{B}", "Sorcery", "Destroy all creatures.")
    private val cairn = Cards.invent("Everstanding Cairn", "{4}", "Artifact Creature — Golem", "Indestructible", "3/3")
    private val griefLock = Cards.invent("Lock of Long Grief", "{1}{B}", "Enchantment", "Your opponents can't gain life.")
    private val shambler = Cards.invent("Barrow Lane Shambler", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val aurel = Cards.invent("Aurel, Oathsworn Shield", "{2}{W}", "Legendary Planeswalker — Aurel", "[+1]: You gain 1 life.", loyalty = "3")
    private val brisa = Cards.invent("Brisa, Oathsworn Flame", "{3}{R}", "Legendary Planeswalker — Brisa", "[+1]: You gain 1 life.", loyalty = "4")
    private val corvin = Cards.invent("Corvin, Oathsworn Tide", "{3}{U}", "Legendary Planeswalker — Corvin", "[+1]: You gain 1 life.", loyalty = "5")
    private val horror = "Eldrazi Horror Token"

    /** Enough cards for every player to draw through several turns. */
    private fun Scenario.libraries() = state.players.map { player(it.id) }.forEach { it.library(*Array(8) { "Swamp" }) }

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    /** The names of the objects and players the open target decision offers, all of them [among] these. */
    private fun Scenario.offeredTargets(vararg among: String): Set<String> {
        val options = decision<Decision.Targets>().options
        val named = among.filter { target(it) in options }.toSet()
        assertEquals(named.size, options.size, "Other targets offered as well: $options")
        return named
    }

    private fun Scenario.canCast(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().any { it.card == card(name) }

    private fun Scenario.canActivate(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    // ---- Selwyn

    // CR 611.2c, 502.3: "their controller's next untap step" is each permanent's own controller's: Bob's comes first, Carol's a turn later
    @Test
    fun eachTappedPermanentWaitsForItsOwnControllersUntapStep() = scenario(players = 3) {
        alice.battlefield(selwyn, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield("Island", otter)
        bob.battlefield(bear, "Plains")
        carol.battlefield(idol)
        libraries()
        alice.activates(selwyn, ability = 1)
        assertEquals(setOf(selwyn, otter, bear, idol), offeredTargets(selwyn, otter, bear, idol))
        targets(bear, idol)
        resolveAll()
        expect {
            selwyn.counters(CounterKind.Loyalty) shouldBe 2
            bear.tapped shouldBe true
            idol.tapped shouldBe true
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect {
            bear.tapped shouldBe true
            idol.tapped shouldBe true
        }
        advanceTo(TurnStep.Upkeep, turn = 5)
        expect {
            bear.tapped shouldBe false
            idol.tapped shouldBe true
        }
        advanceTo(TurnStep.Upkeep, turn = 6)
        expect { idol.tapped shouldBe false }
    }

    // CR 603.7c, 611.2a: any player's creature, on any turn until Alice's next one begins; damage to anyone counts
    @Test
    fun theChosenCreaturesDrawUntilAlicesNextTurn() = scenario(players = 3) {
        alice.battlefield(selwyn, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield(bear, mouse)
        bob.battlefield(ogre)
        libraries()
        alice.activates(selwyn, ability = 0, targets = listOf(bear, ogre))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, mouse, defender = "bob")
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 17
            alice.hand.size shouldBe 1
        }
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks(ogre, defender = "carol")
        advanceTo(TurnStep.PostcombatMain, turn = 2)
        expect {
            carol.life shouldBe 17
            alice.hand.size shouldBe 2
        }
        advanceTo(TurnStep.DeclareAttackers, turn = 4)
        alice.attacks(bear, defender = "carol")
        advanceTo(TurnStep.PostcombatMain, turn = 4)
        expect {
            carol.life shouldBe 15
            alice.hand.size shouldBe 3 // the turn's own draw alone
        }
    }

    // CR 114.4, 118.9: the emblem outlasts the planeswalker (CR 704.5i); from the hand alone
    @Test
    fun theEmblemCastsSpellsFromTheHandForNothing() = scenario {
        alice.battlefield(selwyn, counters = listOf(CounterKind.Loyalty to 7))
        alice.hand(giant)
        alice.graveyard(boar)
        libraries()
        assertEquals(false, canCast(alice, giant))
        alice.activates(selwyn, ability = 2)
        resolveAll()
        expect {
            alice.hand.size shouldBe 4
            alice.graveyard has selwyn
        }
        assertEquals(false, canCast(alice, boar))
        alice.casts(giant, way = permissionWay(alice, giant))
        resolveAll()
        expect { alice.battlefield has giant }
    }

    // ---- Foregone Demise

    // CR 608.2h: the player who controlled it last, not its owner
    @Test
    fun theDestroyedCreaturesControllerLosesTheLife() = scenario(players = 3) {
        alice.battlefield(*lands("Swamp", 6))
        alice.hand(demise)
        bob.battlefield(bear)
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(bear), duration = Duration.Indefinitely)
        alice.casts(demise, target = bear)
        resolveAll()
        expect {
            bob.graveyard has bear
            alice.life shouldBe 22
            bob.life shouldBe 20
            carol.life shouldBe 18
        }
    }

    // CR 702.12b, 608.2c: the life changes don't depend on the destruction
    @Test
    fun anIndestructibleCreatureStillCostsItsControllerLife() = scenario {
        alice.battlefield(*lands("Swamp", 6))
        alice.hand(demise)
        bob.battlefield(cairn)
        alice.casts(demise, target = cairn)
        resolveAll()
        expect {
            bob.battlefield has cairn
            alice.life shouldBe 22
            bob.life shouldBe 18
        }
    }

    // CR 608.2b: with its only target gone the spell doesn't resolve, so nobody's life changes
    @Test
    fun nobodysLifeChangesWhenTheTargetIsGone() = scenario {
        alice.battlefield(*lands("Swamp", 6))
        alice.hand(demise)
        bob.battlefield(bear, "Island")
        bob.hand(unsummon)
        alice.casts(demise, target = bear)
        alice.passes()
        bob.casts(unsummon, target = bear)
        resolveAll()
        expect {
            bob.hand has bear
            alice.graveyard has demise
            alice.life shouldBe 20
            bob.life shouldBe 20
        }
    }

    // ---- Call of the Unmade

    // CR 202.3e: the chosen X counts on the Stack; 603.3b, 701.6a: the cards are drawn before the spell resolves, and stay drawn when it's countered
    @Test
    fun theCallCountsXAndDrawsBeforeTheSpellResolves() = scenario {
        alice.battlefield(call, *lands("Swamp", 14))
        alice.hand(hatchling, unmaker)
        bob.battlefield("Island")
        bob.hand(denial)
        libraries()
        alice.casts(hatchling, x = 5)
        expect { stack.size shouldBe 2 }
        allPass()
        expect {
            stack.names shouldBe listOf(hatchling)
            alice.hand.size shouldBe 3
        }
        alice.passes()
        bob.casts(denial, target = hatchling)
        resolveAll()
        expect { alice.graveyard has hatchling }
        alice.casts(unmaker)
        resolveAll()
        expect {
            alice.battlefield has unmaker
            alice.hand.size shouldBe 4
        }
    }

    // CR 202.3e, 308.1, 603.2: mana value 6, not an Eldrazi, an Eldrazi card that's no creature, an opponent's spell: none of them
    @Test
    fun theCallIgnoresEveryOtherSpell() = scenario {
        alice.battlefield(call, *lands("Swamp", 20))
        alice.hand(hatchling, steadingGolem, voidWhisper)
        bob.battlefield(*lands("Swamp", 7))
        bob.hand(unmaker)
        libraries()
        alice.casts(hatchling, x = 4)
        expect { stack.names shouldBe listOf(hatchling) }
        resolveAll()
        alice.casts(steadingGolem)
        expect { stack.names shouldBe listOf(steadingGolem) }
        resolveAll()
        alice.casts(voidWhisper)
        expect { stack.names shouldBe listOf(voidWhisper) }
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.casts(unmaker)
        expect {
            stack.names shouldBe listOf(unmaker)
            alice.hand.isEmpty()
        }
    }

    // ---- Stocktaking Season

    // CR 608.2n, 201.2: the resolving spell isn't in the graveyard yet; other names and other graveyards don't count
    @Test
    fun theSeasonCountsItsNamesakesInYourGraveyard() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(season)
        alice.graveyard(season, ponder, season)
        bob.graveyard(season)
        libraries()
        alice.casts(season)
        resolveAll()
        expect {
            alice.hand.size shouldBe 3
            alice.graveyard.size shouldBe 4
        }
    }

    // ---- Hollowbough Watcher

    // CR 603.10a: it sees itself and everything that dies with it, by toughness and controller
    @Test
    fun theWatcherSeesEveryoneWhoDiesWithIt() = scenario {
        alice.battlefield(watcher, boar, giant, mouse, *lands("Swamp", 4))
        alice.hand(flood)
        bob.battlefield(boar)
        libraries()
        alice.casts(flood)
        resolveAll()
        expect {
            alice.graveyard has watcher
            alice.hand.size shouldBe 3
        }
    }

    // CR 120.3e: damage doesn't lower toughness; CR 603.10a: a creature shrunk to no toughness had none as it died
    @Test
    fun theWatcherReadsToughnessAsTheCreatureLastHadIt() = scenario {
        alice.battlefield(watcher, boar, giant, "Mountain", "Mountain", "Swamp")
        alice.hand(shock, shock, wilting)
        libraries()
        alice.casts(shock, target = boar)
        resolveAll()
        alice.casts(shock, target = boar)
        resolveAll()
        expect {
            alice.graveyard has boar
            alice.hand.size shouldBe 2
        }
        alice.casts(wilting, target = giant)
        resolveAll()
        expect {
            alice.graveyard has giant
            alice.hand.size shouldBe 1
        }
    }

    // ---- Quayside Lurker, Quiet the Mind, Chapel Penitent

    // CR 702.118b, 118.12, 608.2c: a creature with power 2 can't block it; draw, then discard any card in hand, then pay for the token
    @Test
    fun theLurkersHitTurnsACreatureCardIntoAToken() = scenario {
        alice.battlefield(lurker, "Swamp", "Swamp")
        alice.hand(bear)
        bob.battlefield(ogre, otter)
        libraries()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(lurker, defender = "bob")
        allPass()
        assertFailsWith<IllegalArgumentException> { bob.blocks(ogre to lurker) }
        bob.blocks()
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        may(true)
        alice.chooses(bear)
        resolveAll()
        may(true)
        playOut()
        expect {
            bob.life shouldBe 19
            alice.graveyard has bear
            alice.hand.names shouldBe listOf("Swamp")
        }
        assertEquals(1, tokens(horror).size)
        expect {
            horror.power shouldBe 3
            horror.toughness shouldBe 2
        }
    }

    // CR 118.12: no draw, no discard
    @Test
    fun theLurkersDrawMayBeDeclined() = scenario {
        alice.battlefield(lurker, "Swamp", "Swamp")
        alice.hand(bear)
        libraries()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(lurker, defender = "bob")
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        may(false)
        resolveAll()
        expect { alice.hand.names shouldBe listOf(bear) }
        assertEquals(0, tokens(horror).size)
    }

    // CR 603.3b, 602.2b: a card discarded to pay a cost triggers it too, above the ability it paid for; a noncreature card doesn't; "each player" is all three
    @Test
    fun cardsDiscardedToPayACostCount() = scenario(players = 3) {
        alice.battlefield(lurker, quiet, penitent, *lands("Plains", 4), *lands("Swamp", 3)) // enough {W} left at the end, whichever pay {2}
        alice.hand(bear, shock)
        alice.activates(quiet, choosing = listOf(bear), paying = listOf("Plains"))
        expect { stack.names shouldBe listOf("ability of $quiet", "ability of $lurker") }
        allPass()
        may(true)
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        assertEquals(1, tokens(horror).size)
        expect {
            alice.life shouldBe 20
            stack.names shouldBe listOf("ability of $quiet")
        }
        resolveAll()
        expect { alice.life shouldBe 23 }
        assertEquals(true, canActivate(alice, quiet))
        alice.activates(penitent, choosing = listOf(shock))
        expect { stack.names shouldBe listOf("ability of $penitent") }
        resolveAll()
        expect {
            alice.hand.isEmpty()
            alice.life shouldBe 21
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
        assertEquals(false, canActivate(alice, quiet)) // no card left to discard (CR 118.3)
    }

    // CR 119.3, 104.4a: everyone loses the life at once
    @Test
    fun thePenitentCanEndTheGameInADraw() = scenario(players = 3) {
        alice.battlefield(penitent, "Swamp")
        alice.hand(ponder)
        alice.life = 2
        bob.life = 1
        carol.life = 2
        alice.activates(penitent)
        allPass()
        assertEquals(GameResult.Draw, Engine.result(state))
    }

    // ---- Oak of Damnation

    // CR 701.12g, 613.4b-c: the toughness with its counter is what's exchanged; the old life total becomes the toughness the counter adds to
    @Test
    fun theOaksCounterCountsOnBothSidesOfTheExchange() = scenario(players = 3) {
        alice.battlefield(oak, counters = listOf(p1p1 to 1))
        bob.life = 4
        alice.activates(oak)
        assertEquals(setOf("bob", "carol"), offeredTargets("alice", "bob", "carol"))
        targets("bob")
        resolveAll()
        expect {
            bob.life shouldBe 14
            carol.life shouldBe 20
            oak.toughness shouldBe 5
            oak.power shouldBe 1
        }
    }

    // CR 701.12g, 613.7: exchanged again two turns later, the later setting counts
    @Test
    fun theOakExchangesBackOnTheNextTurn() = scenario {
        alice.battlefield(oak)
        libraries()
        alice.activates(oak, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 13
            oak.toughness shouldBe 20
        }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        alice.activates(oak, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 20
            oak.toughness shouldBe 13
        }
    }

    // CR 701.12a: without the creature there's nothing to exchange
    @Test
    fun nothingIsExchangedWhenTheOakIsGone() = scenario {
        alice.battlefield(oak)
        bob.battlefield("Swamp")
        bob.hand(burial)
        alice.activates(oak, target = "bob")
        alice.passes()
        bob.casts(burial, target = oak)
        resolveAll()
        expect {
            alice.graveyard has oak
            bob.life shouldBe 20
        }
    }

    // CR 119.7, 701.12a: a player who can't gain life can't be given a higher total, and the toughness stays too
    @Test
    fun nothingIsExchangedWhenBobCantGainLife() = scenario {
        alice.battlefield(oak, griefLock)
        bob.life = 5
        alice.activates(oak, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 5
            oak.toughness shouldBe 13
            oak.tapped shouldBe true
        }
    }

    // CR 704.5g: damage already marked on it is lethal to the smaller toughness
    @Test
    fun aDamagedOakDiesOfASmallLifeTotal() = scenario {
        alice.battlefield(oak, "Mountain")
        alice.hand(shock)
        bob.life = 2
        alice.casts(shock, target = oak)
        resolveAll()
        alice.activates(oak, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 13
            alice.graveyard has oak
        }
    }

    // CR 702.3b
    @Test
    fun theOakCantAttack() = scenario {
        alice.battlefield(oak, bear)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks(oak, defender = "bob") }
        alice.attacks(bear, defender = "bob")
    }

    // ---- Gravesown Yield

    // CR 109.5, 118.3: a creature card of your own graveyard only; the token is a Zombie you control like the others
    @Test
    fun theYieldTakesACreatureCardFromYourOwnGraveyard() = scenario {
        alice.battlefield(graveYield, shambler, bear, "Mountain", *lands("Swamp", 4))
        alice.hand(shock)
        alice.graveyard(ponder)
        bob.graveyard(boar)
        expect {
            shambler hasKeyword Keyword.Menace.kind
            bear lacksKeyword Keyword.Menace.kind
        }
        assertEquals(false, canActivate(alice, graveYield))
        alice.casts(shock, target = bear, paying = listOf("Mountain"))
        resolveAll()
        assertEquals(true, canActivate(alice, graveYield))
        alice.activates(graveYield)
        resolveAll()
        expect {
            alice.exile has bear
            bob.graveyard has boar
            "Zombie Token" hasKeyword Keyword.Menace.kind
            "Zombie Token".power shouldBe 2
        }
    }

    // CR 109.5: an opponent's Zombies aren't yours
    @Test
    fun theYieldLeavesOtherPlayersZombiesAlone() = scenario {
        alice.battlefield(graveYield)
        bob.battlefield(shambler)
        expect { shambler lacksKeyword Keyword.Menace.kind }
    }

    // ---- Rally the Oathsworn

    // CR 306.5b: each enters with its printed loyalty; 401.4: the rest go under the cards that weren't looked at
    @Test
    fun theRallyPutsTwoPlaneswalkersOntoTheBattlefield() = scenario {
        alice.battlefield(*lands("Plains", 6))
        alice.hand(rally)
        alice.library(ponder, aurel, bear, brisa, corvin, otter, shock, "Island", "Forest")
        alice.casts(rally)
        resolveAll()
        val open = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card(aurel), card(brisa), card(corvin)), open.options.toSet())
        assertEquals(0 to 2, open.min to open.max)
        alice.chooses(aurel, brisa)
        resolveAll()
        expect {
            alice.battlefield has aurel
            alice.battlefield has brisa
            aurel.counters(CounterKind.Loyalty) shouldBe 3
            brisa.counters(CounterKind.Loyalty) shouldBe 4
            alice.library.names.take(2) shouldBe listOf("Island", "Forest")
            alice.library.names.drop(2).toSet() shouldBe setOf(ponder, bear, corvin, otter, shock)
            alice.library.size shouldBe 7
        }
    }

    // ---- Crusade of Reprisal

    // CR 508.5, 508.5a: for each attacker the player it attacks, or the controller of the planeswalker it attacks
    @Test
    fun theCrusadeDrainsTheDefenderOfEachAttacker() = scenario(players = 3) {
        alice.battlefield(crusade, bear, ogre, giant)
        carol.battlefield(aurel, counters = listOf(CounterKind.Loyalty to 3))
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(bear), TargetRef.Player(bob.id)), Attack(card(ogre), TargetRef.Player(carol.id)),
            Attack(card(giant), TargetRef.Object(card(aurel))))))
        resolveAll()
        expect {
            alice.life shouldBe 23
            bob.life shouldBe 19
            carol.life shouldBe 18
        }
    }

    // ---- Undying Affliction

    // CR 603.3b, 608.2b, 113.6f, 601.2a: exiled before the opponent's spell resolves, then cast from exile; its controller's own spells don't exile it
    @Test
    fun theAfflictionEscapesIntoExileAndIsCastAgain() = scenario {
        alice.battlefield(affliction, "Forest", *lands("Swamp", 3))
        alice.hand(pump)
        bob.battlefield("Mountain")
        bob.hand(shock)
        alice.casts(pump, target = affliction, paying = listOf("Forest"))
        expect { stack.names shouldBe listOf(pump) }
        resolveAll()
        expect { affliction.power shouldBe 4 }
        alice.passes()
        bob.casts(shock, target = affliction)
        expect { stack.names shouldBe listOf(shock, "ability of $affliction") }
        allPass()
        expect {
            alice.exile has affliction
            stack.names shouldBe listOf(shock)
        }
        resolveAll()
        expect { bob.graveyard has shock }
        alice.casts(affliction)
        resolveAll()
        expect {
            alice.battlefield has affliction
            affliction.power shouldBe 3
        }
    }

    // CR 109.5, 108.4a: while Bob controls it, Alice's spell is an opponent's; in exile it has no controller, so "you" is its owner
    @Test
    fun onlyTheOwnerCastsTheAfflictionFromExile() = scenario {
        alice.battlefield(affliction, "Island", *lands("Swamp", 3))
        alice.hand(unsummon)
        bob.battlefield(*lands("Swamp", 3))
        libraries()
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(affliction), duration = Duration.Indefinitely)
        alice.casts(unsummon, target = affliction, paying = listOf("Island"))
        resolveAll()
        expect { alice.exile has affliction }
        assertEquals(true, canCast(alice, affliction))
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertEquals(false, canCast(bob, affliction))
    }

    // CR 113.6f: from exile, not from a graveyard
    @Test
    fun theAfflictionIsntCastFromTheGraveyard() = scenario {
        alice.battlefield(*lands("Swamp", 3))
        alice.graveyard(affliction)
        assertEquals(false, canCast(alice, affliction))
    }
}
