package arcanum.engine.sets.emn

import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb.bear
import arcanum.engine.sets.blb.Blb.boar
import arcanum.engine.sets.blb.Blb.giant
import arcanum.engine.sets.blb.Blb.mouse
import arcanum.engine.sets.blb.Blb.ogre
import arcanum.engine.sets.blb.Blb.otter
import arcanum.engine.sets.blb.Blb.p1p1
import arcanum.engine.sets.blb.Blb.rabbitCall
import arcanum.engine.sets.blb.Blb.shock
import arcanum.engine.sets.blb.Blb.unsummon
import arcanum.engine.sets.blb.chooseNone
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.setup.StartOptions
import arcanum.engine.setup.cards
import arcanum.engine.setup.inOrder
import arcanum.engine.setup.keep
import arcanum.engine.setup.startGame
import arcanum.engine.setup.table
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * EMN chunk 03 in play: a creature that becomes what it exiled or makes others copies of itself (CR 707.2), damage and counts read from what a cost took,
 * objects one cost names together sacrificed or exiled in one event (CR 118.1, 608.2f), and being sacrificed while a spell with emerge is cast (CR 601.2).
 * The invented names carry the oracle text of the real cards.
 */
class EmnChunk03EffectsScenariosTest {
    private val skulker = Cards.invent("Stolen-Face Skulker", "{2}{U}{U}", "Creature — Shapeshifter", """
        Whenever this creature attacks, you may exile another target nontoken creature. If you do, this creature becomes a copy of that creature until end of turn. Return the exiled card to the battlefield under its owner's control at the beginning of the next end step.
    """, "0/3")
    private val sameness = Cards.invent("Creeping Sameness", "{G}", "Creature — Spirit",
        "Whenever this creature deals combat damage to a creature, that creature becomes a copy of this creature.", "1/3")
    private val packleaders = Cards.invent("Gathered Packleaders", "{5}{R}", "Creature — Wolf",
        "Whenever this creature blocks or becomes blocked by a creature, this creature deals 3 damage to that creature and 3 damage to that creature's controller.", "5/5")
    private val gallop = Cards.invent("Gallop Over", "{R}{W}", "Instant",
        "Destroy target blocking creature. Creatures that were blocked by that creature this combat gain trample until end of turn.")
    private val driveBack = Cards.invent("Drive Back the Unnatural", "{1}{W}", "Instant",
        "Prevent all damage that would be dealt this turn by non-Human sources.")
    private val harbinger = Cards.invent("Harbinger of the Merging", "{2}{G}", "Creature — Human Horror",
        "{T}, Sacrifice this creature and any number of other non-Eldrazi creatures: Create a 3/2 colorless Eldrazi Horror creature token for each creature sacrificed this way.", "3/2")
    private val fury = Cards.invent("Stoneseer's Fury", "{2}{R}", "Sorcery", """
        As an additional cost to cast this spell, discard X cards.
        Stoneseer's Fury deals damage equal to the total mana value of the discarded cards to each of up to X target creatures and/or planeswalkers.
    """)
    private val disposal = Cards.invent("Cold-Hearted Disposal", "{4}{B}", "Sorcery", """
        As an additional cost to cast this spell, discard a card and sacrifice a creature.
        Two target creatures each get -13/-13 until end of turn.
    """)
    private val envoy = Cards.invent("Blighted Envoy", "{2}{G}", "Creature — Human Horror", """
        When this creature enters, look at the top four cards of your library. You may reveal a creature card from among them and put it into your hand. Put the rest on the bottom of your library in any order.
        When you sacrifice this creature while casting a spell with emerge, create a 3/2 colorless Eldrazi Horror creature token.
    """, "1/1")
    private val deliverance = Cards.invent("Grim Deliverance", "{X}{X}{B}", "Sorcery",
        "Target player creates X 2/2 black Zombie creature tokens, then up to one target creature gets -1/-1 until end of turn for each Zombie that player controls.")
    private val inquest = Cards.invent("Probing Inquest", "{2}{B}", "Sorcery",
        "Target opponent loses 3 life and puts a card from their hand on top of their library.")
    private val flicker = Cards.invent("Flicker Aside", "{2}{U}", "Instant",
        "Exile up to two target creatures you control, then return those cards to the battlefield under their owner's control.")
    private val grace = Cards.invent("Foreseen Grace", "{5}{W}{W}", "Sorcery", """
        You may reveal this card from your opening hand. If you do, at the beginning of the first upkeep, your life total becomes 26.
        Your life total becomes 26.
    """)
    private val taverner = Cards.invent("Crimson Valley Taverner", "{3}{R}", "Creature — Vampire",
        "When this creature enters, tap target land an opponent controls. That land doesn't untap during its controller's next untap step.", "3/3")

    private val behemoth = Cards.invent("Moonwarped Behemoth", "{7}", "Creature — Eldrazi",
        "Emerge {5}{G} (You may cast this spell by sacrificing a creature and paying the emerge cost reduced by that creature's mana value.)", "6/6")
    private val mawling = Cards.invent("Drifting Mawling", "{3}", "Creature — Eldrazi", "", "2/2")
    private val pikeman = Cards.invent("Candlewick Pikeman", "{1}{W}", "Creature — Human Soldier", "", "2/2")
    private val shambler = Cards.invent("Cellar Shambler", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val bell = Cards.invent("Bell of the Drowned", "{1}", "Artifact", "Whenever one or more creatures die, you gain 1 life.")
    private val chimes = Cards.invent("Chimes of the Emptied Crypt", "{1}", "Artifact", "Whenever one or more cards leave your graveyard, you gain 1 life.")
    private val whisper = Cards.invent("Threefold Whisper", "{G}", "Sorcery", """
        You gain 1 life.
        Exile this card and two other cards named Threefold Whisper from your graveyard: Draw a card.
    """)
    private val horror = "Eldrazi Horror Token"

    /** Alice attacks [defender] with [attackers]; their triggers are on the Stack, or ask for their targets. */
    private fun Scenario.attack(vararg attackers: String, defender: String = "bob") {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(*attackers, defender = defender)
    }

    /** The triggers that triggered together go on the Stack in the order offered (CR 603.3b). */
    private fun Scenario.stackTriggers() {
        (pending as? Decision.OrderTriggers)?.let { d -> answer(Answer.Order(d.triggers.map { it.index })) }
    }

    // ---- Copies

    // CR 707.2, 608.2h: a copy of the creature as it last existed, without its counters; 611.2a, 514.2: until the cleanup step, so still one when the card
    // returns at the beginning of the end step (CR 603.7c), a new object (CR 400.7) under its owner's control
    @Test
    fun theSkulkerIsWhatItExiledUntilTheTurnEnds() = scenario(players = 3) {
        alice.battlefield(skulker)
        bob.battlefield(giant, counters = listOf(p1p1 to 1))
        carol.battlefield(bear)
        alice.hand(rabbitCall)
        alice.castsWithoutCosts(rabbitCall)
        resolveAll()
        attack(skulker, defender = "carol")
        // CR 115.1: another nontoken creature: neither itself nor the Rabbit token
        assertEquals(setOf(target(giant), target(bear)), decision<Decision.Targets>().options.toSet())
        targets(giant)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            bob.exile has giant
            skulker.view.characteristics?.name shouldBe giant
            skulker.power shouldBe 5
            skulker.toughness shouldBe 5
        }
        advanceTo(TurnStep.End)
        expect {
            carol.life shouldBe 15
            stack.size shouldBe 1
        }
        allPass()
        expect {
            giant.controller shouldBe bob.id
            giant.power shouldBe 5
            skulker.power shouldBe 5
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            skulker.view.characteristics?.name shouldBe skulker
            skulker.power shouldBe 0
            skulker.toughness shouldBe 3
        }
    }

    // CR 118.12: "if you do": not exiled, nothing is copied and nothing returns at the end step
    @Test
    fun theSkulkerLeavesTheCreatureAloneWhenDeclined() = scenario {
        alice.battlefield(skulker)
        bob.battlefield(giant)
        attack(skulker)
        targetsIfAsked(giant)
        resolveAll()
        may(false)
        resolveAll()
        advanceTo(TurnStep.End)
        expect {
            stack.isEmpty()
            bob.battlefield has giant
            skulker.power shouldBe 0
        }
    }

    // CR 707.2, 611.2a: it becomes a copy with no duration: also on later turns, and with the ability of the creature it copies
    @Test
    fun aCreatureTheSamenessDealsDamageToBecomesACopyOfIt() = scenario(players = 3) {
        alice.battlefield(sameness)
        bob.battlefield(bear)
        carol.battlefield(ogre)
        bob.library("Swamp")
        attack(sameness)
        allPass()
        bob.blocks(bear to sameness)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            bear.view.characteristics?.name shouldBe sameness
            bear.power shouldBe 1
            bear.toughness shouldBe 3
            bear.subtypes shouldBe listOf(Subtype("Spirit"))
            bear.controller shouldBe bob.id
            ogre.power shouldBe 3
        }
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(bear, defender = "carol")
        allPass()
        carol.blocks(ogre to bear)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            bob.graveyard has bear
            ogre.view.characteristics?.name shouldBe sameness
            ogre.toughness shouldBe 3
        }
    }

    // CR 608.2h, 707.2: the ability's source died in the same combat damage: the survivor becomes a copy of it as it last existed on the battlefield
    @Test
    fun theSurvivorBecomesACopyOfADeadSameness() = scenario {
        alice.battlefield(sameness)
        bob.battlefield(boar)
        attack(sameness)
        allPass()
        bob.blocks(boar to sameness)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            alice.graveyard has sameness
            boar.power shouldBe 1
            boar.toughness shouldBe 3
        }
    }

    // ---- Combat

    // CR 509.3d: once for each creature blocking it; 608.2h: a creature that has left is dealt nothing, its last controller still is dealt damage
    @Test
    fun thePackleadersStrikeEachBlockerAndItsController() = scenario(players = 3) {
        alice.battlefield(packleaders)
        bob.battlefield(bear, boar)
        bob.hand(unsummon)
        attack(packleaders)
        allPass()
        bob.blocks(bear to packleaders, boar to packleaders)
        stackTriggers()
        expect { stack.size shouldBe 2 }
        bob.castsWithoutCosts(unsummon, target = bear)
        resolveAll()
        expect {
            bob.life shouldBe 14
            carol.life shouldBe 20
            bob.hand has bear
            boar.view.obj?.damage shouldBe 3
        }
    }

    // CR 509.3b: once for the creature it blocks
    @Test
    fun thePackleadersStrikeWhatTheyBlock() = scenario(players = 3) {
        alice.battlefield(packleaders)
        carol.battlefield(ogre)
        turn(number = 3, active = carol)
        advanceTo(TurnStep.DeclareAttackers)
        carol.attacks(ogre, defender = "alice")
        allPass()
        alice.blocks(packleaders to ogre)
        resolveAll()
        expect {
            carol.graveyard has ogre
            carol.life shouldBe 17
            bob.life shouldBe 20
        }
    }

    // CR 509.1g, 608.2h: the attackers the destroyed creature was blocking, not the others; 702.19d: with no creature blocking it any more, an attacker with
    // trample assigns all its damage to the player
    @Test
    fun onlyWhatTheDestroyedCreatureBlockedGainsTrample() = scenario {
        alice.battlefield(ogre, giant, "Mountain", "Plains")
        alice.hand(gallop)
        bob.battlefield(otter, mouse)
        attack(ogre, giant)
        allPass()
        bob.blocks(otter to ogre, mouse to giant)
        alice.casts(gallop, target = otter)
        resolveAll()
        expect {
            bob.graveyard has otter
            ogre hasKeyword Keyword.Trample.kind
            giant lacksKeyword Keyword.Trample.kind
        }
        advanceTo(TurnStep.CombatDamage)
        expect {
            bob.life shouldBe 17
            bob.graveyard has mouse
        }
    }

    // CR 615.1a, 609.7: damage by any source that isn't a Human, to anyone; an instant has no creature types, so it isn't one
    @Test
    fun onlyHumansDealDamageForTheTurn() = scenario(players = 3) {
        alice.hand(driveBack, shock)
        bob.battlefield(giant, pikeman)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(giant, pikeman, defender = "alice")
        alice.castsWithoutCosts(driveBack)
        resolveAll()
        alice.castsWithoutCosts(shock, target = "carol")
        resolveAll()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.life shouldBe 18
            carol.life shouldBe 20
        }
    }

    // ---- What a cost took

    // CR 118.1, 608.2f, 603.2c: one instruction, so all of them die at once: "whenever one or more creatures die" triggers once; 608.2h: counted as they
    // last existed, the source too
    @Test
    fun theHarbingerAndItsCompanionsAreSacrificedAtOnce() = scenario {
        alice.battlefield(harbinger, bear, ogre, mawling, bell)
        bob.battlefield(boar)
        alice.activates(harbinger)
        assertEquals(setOf(card(bear), card(ogre)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(bear, ogre)
        expect {
            alice.graveyard has harbinger
            alice.graveyard has bear
            alice.graveyard has ogre
            stack.size shouldBe 2
        }
        resolveAll()
        assertEquals(3, tokens(horror).size)
        expect {
            alice.life shouldBe 21
            horror.power shouldBe 3
            horror.toughness shouldBe 2
        }
    }

    // CR 601.2b: any number: none
    @Test
    fun theHarbingerMayGoAlone() = scenario {
        alice.battlefield(harbinger, mawling)
        alice.activates(harbinger)
        chooseNone()
        resolveAll()
        assertEquals(1, tokens(horror).size)
        expect { alice.battlefield has mawling }
    }

    // CR 118.1, 608.2f, 603.2c: the card and the others a cost exiles with it leave the graveyard at once
    @Test
    fun cardsExiledForOneCostLeaveTheGraveyardAtOnce() = scenario {
        alice.battlefield(chimes)
        alice.graveyard(whisper, whisper, whisper)
        alice.library("Forest")
        alice.activates(whisper, choosing = listOf(whisper, whisper))
        resolveAll()
        expect {
            alice.exile.size shouldBe 3
            alice.hand has "Forest"
            alice.life shouldBe 21
        }
    }

    // CR 107.3a, 601.2c: X cards and up to X targets; 202.3a: a land card counts 0; each target is dealt the whole total, it isn't divided
    @Test
    fun theFuryDealsTheDiscardedTotalToEachTarget() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(fury, giant, "Island", otter)
        bob.battlefield(boar)
        carol.battlefield(giant)
        alice.casts(fury, x = 2, targets = listOf(boar, giant), choosing = listOf(giant, "Island"))
        expect { alice.hand.names shouldBe listOf(otter) }
        resolveAll()
        expect {
            bob.graveyard has boar
            carol.graveyard has giant
        }
    }

    // CR 601.2b, 107.3a: X may be 0: nothing is discarded and nothing is targeted
    @Test
    fun theFuryForZero() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(fury, otter)
        bob.battlefield(boar)
        alice.casts(fury, x = 0)
        targets() // up to 0 targets
        chooseNone() // 0 cards
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf(otter)
            alice.graveyard has fury
            bob.battlefield has boar
        }
    }

    // CR 601.2c: exactly two targets; 608.2b: with one of them gone the other still gets -13/-13
    @Test
    fun theDisposalStillHitsTheOtherTarget() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", otter, mouse)
        alice.hand(disposal, "Island", "Forest")
        bob.battlefield(giant)
        bob.hand(unsummon)
        carol.battlefield(boar)
        alice.casts(disposal, targets = listOf(giant, boar), choosing = listOf("Island", otter))
        expect {
            alice.graveyard has "Island"
            alice.graveyard has otter
        }
        bob.castsWithoutCosts(unsummon, target = giant)
        resolveAll()
        expect {
            bob.hand has giant
            carol.graveyard has boar
        }
    }

    // ---- Sacrificed while a spell with emerge is cast (CR 601.2a-h)

    // CR 702.119a, 603.3b: sacrificed for the emerge cost; the token comes before the spell resolves
    @Test
    fun theEnvoySacrificedForTheEmergeCost() = scenario {
        alice.battlefield(envoy, "Forest", "Forest", "Forest")
        alice.hand(behemoth)
        alice.casts(behemoth, way = alternativeOf(behemoth, Keyword.Emerge.Kind), choosing = listOf(envoy))
        expect { stack.size shouldBe 2 }
        allPass()
        assertEquals(1, tokens(horror).size)
        expect { stack.names shouldBe listOf(behemoth) }
        resolveAll()
        expect { alice.battlefield has behemoth }
    }

    // CR 601.2g: sacrificed for a mana ability while a spell with emerge is cast for its mana cost: "while casting a spell with emerge", not "for its cost"
    @Test
    fun theEnvoySacrificedForManaWhileCastingASpellWithEmerge() = scenario {
        alice.battlefield(envoy, "Renderer's Altar", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(behemoth)
        alice.casts(behemoth, paying = List(5) { "Forest" } + "Renderer's Altar")
        expect {
            alice.graveyard has envoy
            stack.size shouldBe 2
        }
        allPass()
        assertEquals(1, tokens(horror).size)
    }

    // CR 601.2: not for the cost of a spell without emerge, of an ability, or before the spell with emerge is cast
    @Test
    fun theEnvoySacrificedOtherwiseMakesNothing() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", envoy, envoy, harbinger, "Renderer's Altar", "Forest", "Forest", "Forest")
        alice.hand(disposal, "Island", "Forest", behemoth)
        bob.battlefield(giant, boar)
        alice.casts(disposal, targets = listOf(giant, boar), choosing = listOf("Island", envoy), paying = List(5) { "Swamp" })
        expect { stack.names shouldBe listOf(disposal) }
        resolveAll()
        assertEquals(0, tokens(horror).size)
        alice.activates("Renderer's Altar", choosing = listOf(envoy))
        expect { stack.isEmpty() }
        alice.casts(behemoth, way = alternativeOf(behemoth, Keyword.Emerge.Kind), choosing = listOf(harbinger))
        expect { stack.names shouldBe listOf(behemoth) }
    }

    // ---- Players, libraries and life

    // CR 608.2c, 608.2h: the tokens come first and count, with that player's other Zombies, not other players'
    @Test
    fun theDeliveranceCountsTheZombiesItMade() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", shambler)
        alice.hand(deliverance)
        bob.battlefield(shambler)
        carol.battlefield(giant)
        alice.casts(deliverance, x = 2, targets = listOf("bob", giant))
        resolveAll()
        assertEquals(2, tokens("Zombie Token").size)
        expect {
            "Zombie Token".controller shouldBe bob.id
            giant.power shouldBe 2
            giant.toughness shouldBe 2
        }
    }

    // CR 608.2b: the creature is gone, the player is still a legal target
    @Test
    fun theDeliveranceMakesZombiesWithoutItsCreature() = scenario(players = 3) {
        alice.hand(deliverance, unsummon)
        bob.battlefield(bear)
        alice.castsWithoutCosts(deliverance, targets = listOf("carol", bear), x = 1)
        alice.castsWithoutCosts(unsummon, target = bear)
        resolveAll()
        assertEquals(1, tokens("Zombie Token").size)
        expect {
            "Zombie Token".controller shouldBe carol.id
            bob.hand has bear
        }
    }

    // CR 608.2d: the opponent who loses the life chooses the card; an empty hand puts nothing
    @Test
    fun theInquestedOpponentChoosesTheCard() = scenario(players = 3) {
        alice.hand(inquest, inquest)
        bob.hand("Island", "Forest")
        bob.library("Plains")
        carol.library("Plains")
        alice.castsWithoutCosts(inquest, target = "bob")
        resolveAll()
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        bob.chooses("Forest")
        alice.castsWithoutCosts(inquest, target = "carol")
        resolveAll()
        expect {
            bob.life shouldBe 17
            bob.library.names shouldBe listOf("Forest", "Plains")
            bob.hand.names shouldBe listOf("Island")
            carol.life shouldBe 17
            carol.library.names shouldBe listOf("Plains")
        }
    }

    // CR 400.7, 110.2a: new objects, each under its owner's control
    @Test
    fun flickeredCreaturesReturnToTheirOwners() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        alice.battlefield(bear, counters = listOf(p1p1 to 1))
        bob.battlefield(ogre)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(ogre), duration = Duration.Indefinitely)
        alice.hand(flicker)
        alice.casts(flicker, targets = listOf(bear, ogre))
        resolveAll()
        expect {
            bear.controller shouldBe alice.id
            bear.power shouldBe 2
            ogre.controller shouldBe bob.id
        }
    }

    // CR 111.7: an exiled token is no card and doesn't return
    @Test
    fun aFlickeredTokenIsGone() = scenario {
        alice.battlefield(bear)
        alice.hand(rabbitCall, flicker)
        alice.castsWithoutCosts(rabbitCall)
        resolveAll()
        assertEquals(1, tokens("Rabbit Token").size)
        alice.castsWithoutCosts(flicker, targets = listOf("Rabbit Token", bear))
        resolveAll()
        assertEquals(0, tokens("Rabbit Token").size)
        expect { alice.battlefield has bear }
    }

    // CR 103.6b, 103.8, 119.5: revealed by a player who doesn't start, it happens at the game's first upkeep, the starting player's
    @Test
    fun revealedGraceHappensAtTheGamesFirstUpkeep() = scenario(players = 3, start = table(cards(emptyList(), "Swamp", "Elvish Seer"),
        cards(listOf(grace), "Mountain", "Elvish Seer"), cards(emptyList(), "Forest", "Elvish Seer"))) {
        random(inOrder, inOrder, inOrder)
        startGame(StartOptions(startingPlayer = alice.id))
        listOf(alice, bob, carol).forEach { keep(it) }
        val offer = decision<Decision.ChooseObjects>()
        assertEquals(bob.id, offer.player)
        assertEquals(listOf(card(grace)), offer.options)
        answer(Answer.Objects(offer.options))
        assertEquals(alice.id, state.turn.active)
        assertEquals(TurnStep.Upkeep, state.turn.step)
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 26
            carol.life shouldBe 20
            bob.hand has grace
        }
    }

    // CR 119.5: above 26, the difference is lost
    @Test
    fun graceLowersAHigherLifeTotal() = scenario {
        alice.life = 30
        alice.hand(grace)
        alice.castsWithoutCosts(grace)
        resolveAll()
        expect { alice.life shouldBe 26 }
    }

    // CR 502.3, 611.2a: tapped, and still tapped after its controller's next untap step, not after the one that follows
    @Test
    fun theTavernersLandStaysTappedOnce() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(taverner)
        bob.battlefield("Island", "Forest")
        carol.battlefield("Plains")
        listOf(alice, bob, carol).forEach { it.library("Swamp", "Swamp", "Swamp", "Swamp") }
        alice.casts(taverner)
        resolveAll()
        targets("Island")
        resolveAll()
        expect {
            "Island".tapped shouldBe true
            "Forest".tapped shouldBe false
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { "Island".tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 5)
        expect { "Island".tapped shouldBe false }
    }
}
