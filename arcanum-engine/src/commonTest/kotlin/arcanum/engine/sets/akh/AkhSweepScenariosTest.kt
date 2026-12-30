package arcanum.engine.sets.akh

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals

/** AKH sweep: siblings of the engine gaps the set's cards showed, on invented cards: a sacrifice that can't be made, a replaced cycling cost, a
 * search of the top cards only, what counts as cast, a populated clone, and groups and cards named again. */
class AkhSweepScenariosTest {
    private val golem = Cards.invent("Akh Sweep Golem", "{3}", "Artifact Creature — Golem", "This creature can't be sacrificed.", "2/2")
    private val wolf = Cards.invent("Akh Sweep Wolf", "{2}{G}", "Creature — Wolf", "", "3/3")
    private val cub = Cards.invent("Akh Sweep Cub", "{G}", "Creature — Bear", "", "1/1")
    private val relic = Cards.invent("Akh Sweep Relic", "{1}", "Artifact", "")

    // ---- "If the player can't": a permanent that can't be sacrificed is no answer (Cruel Reality)

    private val verdict = Cards.invent("Akh Sweep Verdict", "{B}", "Sorcery", """
        Choose one —
        • Target player sacrifices a creature of their choice. If the player can't, they lose 5 life.
        • Draw a card.
    """)
    private val tithe = Cards.invent("Akh Sweep Tithe", "{B}", "Sorcery", "Each player sacrifices a creature of their choice. Each player who can't discards a card.")
    private val taker = Cards.invent("Akh Sweep Taker", "{1}{B}", "Creature — Zombie", """
        When this creature enters, you may discard a card. When you do, target player sacrifices a creature of their choice. If the player can't, they lose 5 life.
    """, "2/2")
    private val fork = Cards.invent("Akh Sweep Fork", "{R}", "Instant", "Copy target instant or sorcery spell.")

    // CR 701.21a, 700.2: as a chosen mode
    @Test
    fun aModesSacrificeThatCantBeMade() = scenario(players = 3) {
        alice.hand(verdict)
        bob.battlefield(golem)
        alice.castsWithoutCosts(verdict, target = "bob", modes = listOf(0))
        resolveAll()
        expect {
            bob.life shouldBe 15
            bob.battlefield has golem
        }
    }

    // CR 701.21a, 101.4: in a loop over the players, each on their own (3 players)
    @Test
    fun eachPlayerWhoCantSacrificeDiscards() = scenario(players = 3) {
        alice.battlefield(wolf)
        alice.hand(tithe, "Swamp")
        bob.battlefield(golem)
        bob.hand("Island")
        carol.battlefield(golem, cub)
        carol.hand("Forest")
        alice.castsWithoutCosts(tithe)
        resolveAll()
        expect {
            alice.graveyard has wolf
            alice.hand has "Swamp"
            bob.battlefield has golem
            bob.graveyard has "Island"
            carol.graveyard has cub
            carol.battlefield has golem
            carol.hand has "Forest"
        }
    }

    // CR 701.21a, 603.12: in a reflexive trigger
    @Test
    fun aReflexiveTriggersSacrificeThatCantBeMade() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(taker, "Island")
        carol.battlefield(golem)
        alice.casts(taker)
        resolveAll()
        may(true)
        resolveAll()
        if (pending is Decision.ChooseObjects) alice.chooses("Island")
        targetsIfAsked("carol")
        resolveAll()
        expect {
            alice.graveyard has "Island"
            carol.life shouldBe 15
            carol.battlefield has golem
        }
    }

    // CR 701.21a, 707.10: in a copy of the spell, as in the spell: each finds nothing Bob can sacrifice
    @Test
    fun aCopysSacrificeThatCantBeMade() = scenario {
        alice.battlefield("Mountain")
        alice.hand(verdict, fork)
        bob.battlefield(golem)
        alice.castsWithoutCosts(verdict, target = "bob", modes = listOf(0))
        alice.casts(fork, target = verdict)
        resolveAll()
        expect {
            bob.life shouldBe 10
            bob.battlefield has golem
        }
    }

    // ---- A cost paid rather than cycling costs replaces that part only (New Perspectives)

    private val vantage = Cards.invent("Akh Sweep Vantage", "{5}{U}", "Enchantment", "You may pay {0} rather than pay cycling costs.")
    private val whale = Cards.invent("Akh Sweep Whale", "{6}{U}", "Creature — Whale", "Islandcycling {2} ({2}, Discard this card: Search your library for an Island card, reveal it, put it into your hand, then shuffle.)", "6/6")
    private val leech = Cards.invent("Akh Sweep Leech", "{3}{B}", "Creature — Leech", "Cycling—Pay 2 life. (Pay 2 life, Discard this card: Draw a card.)", "2/2")

    // CR 702.29a, 702.29e, 118.9: typecycling, with no mana to pay its own cost
    @Test
    fun typecyclingForZeroStillDiscardsTheCard() = scenario {
        alice.battlefield(vantage)
        alice.hand(whale)
        alice.library("Swamp", "Island")
        alice.activates(whale)
        resolveAll()
        alice.chooses("Island")
        resolveAll()
        expect {
            alice.graveyard has whale
            alice.hand has "Island"
        }
    }

    // CR 702.29a, 118.9: a cycling cost that isn't mana is replaced too, the discard isn't
    @Test
    fun cyclingForZeroRatherThanLife() = scenario {
        alice.battlefield(vantage)
        alice.hand(leech)
        alice.library("Swamp")
        // CR 118.9b: she may pay 2 life instead
        alice.activates(leech, option = "Pay {0}")
        resolveAll()
        expect {
            alice.life shouldBe 20
            alice.graveyard has leech
            alice.hand has "Swamp"
        }
    }

    // ---- Searching only the top cards (Aven Mindcensor)

    private val warden = Cards.invent("Akh Sweep Warden", "{2}{W}", "Creature — Bird", "If an opponent would search a library, that player searches the top four cards of that library instead.", "2/1")
    private val pathfind = Cards.invent("Akh Sweep Pathfinding", "{G}", "Sorcery", "Each player may search their library for a basic land card, put it onto the battlefield, then shuffle.")
    private val raid = Cards.invent("Akh Sweep Raid", "{B}", "Sorcery", "Search target opponent's library for a creature card and put that card onto the battlefield under your control. Then that player shuffles.")
    private val delve = Cards.invent("Akh Sweep Delving", "{B}", "Sorcery", "Search your library and/or graveyard for a creature card, reveal it, and put it into your hand. If you search your library this way, shuffle.")

    // CR 701.23f, 101.4: when every player searches, only the Warden's opponents are held to four cards (3 players)
    @Test
    fun eachPlayersSearchIsReplacedForOpponentsOnly() = scenario(players = 3) {
        alice.battlefield(warden)
        alice.library(relic, relic, relic, relic, "Plains")
        bob.library(relic, relic, relic, relic, "Forest")
        carol.library(relic, relic, relic, "Island", "Swamp")
        alice.hand(pathfind)
        alice.castsWithoutCosts(pathfind)
        resolveAll()
        while (pending != null) when (val d = pending) {
            is Decision.May -> answer(Answer.YesNo(true))
            is Decision.ChooseObjects -> answer(Answer.Objects(d.options.take(1)))
            else -> error("unexpected $d")
        }
        expect {
            alice.battlefield has "Plains"
            bob.battlefield lacks "Forest"
            carol.battlefield has "Island"
            carol.battlefield lacks "Swamp"
        }
    }

    // CR 701.23f: an opponent searching another player's library searches that library's top four (3 players)
    @Test
    fun anOpponentSearchesAnotherPlayersTopFour() = scenario(players = 3) {
        bob.battlefield(warden)
        carol.library(relic, relic, relic, cub, wolf)
        alice.hand(raid)
        alice.castsWithoutCosts(raid, target = "carol")
        resolveAll()
        assertEquals(setOf(card(cub, zone = Zone.Library)), decision<Decision.ChooseObjects>().options.toSet())
    }

    // CR 701.23f: only a library's search is replaced: the whole graveyard is searched with it
    @Test
    fun aGraveyardSearchedWithTheLibraryIsSearchedWhole() = scenario {
        bob.battlefield(warden)
        alice.library(relic, relic, relic, relic, wolf)
        alice.graveyard("Swamp", "Swamp", "Swamp", cub, golem)
        alice.hand(delve)
        alice.castsWithoutCosts(delve)
        resolveAll()
        val which = decision<Decision.ChooseOption>()
        answer(Answer.Option(which.options.single { "and" in it }))
        assertEquals(setOf(card(cub, zone = Zone.Graveyard), card(golem, zone = Zone.Graveyard)), decision<Decision.ChooseObjects>().options.toSet())
    }

    // ---- Another spell named … this game (Approach of the Second Sun)

    private val dawn = Cards.invent("Akh Sweep Dawn", "{W}", "Sorcery",
        "If this spell was cast from your hand and you've cast another spell named Akh Sweep Dawn this game, you win the game. Otherwise, put Akh Sweep Dawn into its owner's library seventh from the top and you gain 7 life.")
    private val negate = Cards.invent("Akh Sweep Negation", "{U}", "Instant", "Counter target spell.")

    // CR 707.10, 601.2i: a copy of the spell isn't cast, so it neither wins nor counts as another one
    @Test
    fun aCopyIsNotAnotherSpellCast() = scenario {
        alice.battlefield("Plains", "Mountain")
        alice.library(*Array(8) { "Island" })
        alice.hand(dawn, fork)
        alice.casts(dawn)
        alice.casts(fork, target = dawn)
        resolveAll()
        expect {
            alice.life shouldBe 34
            state.player(bob.id).lost shouldBe false
        }
    }

    // CR 601.2i, 701.6a: a countered one was cast
    @Test
    fun aCounteredSpellWasCast() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains")
        bob.battlefield("Island")
        alice.hand(dawn, dawn)
        bob.hand(negate)
        alice.casts(dawn)
        alice.passes()
        bob.casts(negate, target = dawn)
        resolveAll()
        expect { alice.life shouldBe 20 }
        alice.casts(dawn)
        resolveAll()
        expect {
            state.player(bob.id).lost shouldBe true
            state.player(carol.id).lost shouldBe true
        }
    }

    private val errand = Cards.inventFaces("Adventure",
        face("Akh Sweep Wanderer", "{W}", "Creature — Human", "", "1/1", null, null),
        face("Akh Sweep Errand", "{W}", "Sorcery — Adventure",
            "If this spell was cast from your hand and you've cast another spell named Akh Sweep Errand this game, you win the game. Otherwise, you gain 1 life.", null, null, null))

    // CR 715.3b, 201.2: an Adventure card's spell has only the name of the side cast: the creature isn't another spell of the Adventure's name, another
    // Adventure is
    @Test
    fun anAdventureCardCountsForTheSideCast() = scenario {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(errand, errand, errand)
        alice.casts(errand)
        resolveAll()
        alice.casts(errand, way = CastWay(face = 1))
        resolveAll()
        expect {
            alice.life shouldBe 21
            state.player(bob.id).lost shouldBe false
        }
        alice.casts(errand, way = CastWay(face = 1))
        resolveAll()
        expect { state.player(bob.id).lost shouldBe true }
    }

    // ---- A token copy of a clone (Vizier of Many Faces)

    private val mimic = Cards.invent("Akh Sweep Mimic", "{2}{U}{U}", "Creature — Shapeshifter", """
        You may have this creature enter as a copy of any creature on the battlefield, except if this creature was embalmed, the token has no mana cost, it's white, and it's a Zombie in addition to its other types.
        Embalm {U}
    """, "0/0")
    private val flourish = Cards.invent("Akh Sweep Flourish", "{G}", "Instant", "Populate. (Create a token that's a copy of a creature token you control.)")

    // CR 701.36a, 707.2, 707.9b: the populated token copies the embalmed one's copiable values, the exceptions included: a white Zombie Wolf; it has
    // no copy ability of its own, so nothing is asked
    @Test
    fun aPopulatedEmbalmedCloneKeepsItsExceptions() = scenario {
        alice.battlefield("Island", "Forest")
        alice.graveyard(mimic)
        alice.hand(flourish)
        bob.battlefield(wolf)
        alice.activates(mimic)
        resolveAll()
        alice.chooses(wolf)
        resolveAll()
        alice.casts(flourish)
        resolveAll()
        assertEquals(null, pending)
        val made = tokens(wolf)
        assertEquals(2, made.size)
        expect {
            made.forEach { id ->
                val token = CardRef(id, "token")
                token.colors shouldBe listOf(Color.White)
                token.subtypes.toSet() shouldBe setOf(Subtype("Wolf"), Subtype("Zombie"))
                token.view.characteristics!!.manaCost shouldBe null
                token.power shouldBe 3
            }
        }
    }

    // ---- Groups, targets and cards named again, played

    private val wake = Cards.invent("Akh Sweep Wake", "{G}", "Sorcery", "Untap all tapped creatures you control. Those creatures get +1/+1 until end of turn.")
    private val nurture = Cards.invent("Akh Sweep Nurture", "{G}", "Sorcery", "Put a +1/+1 counter on each creature you control with power 1 or less. Untap those creatures.")
    private val procession = Cards.invent("Akh Sweep Procession", "{2}{W}", "Enchantment",
        "{W}: Wolves you control get +2/+1 until end of turn. Other creatures you control get +1/+1 until end of turn.")
    private val trainer = Cards.invent("Akh Sweep Trainer", "{G}", "Creature — Human", "When this creature enters, another target creature you control gets +X/+0 until end of turn, where X is its power.", "1/1")
    private val keeper = Cards.invent("Akh Sweep Keeper", "{2}{W}", "Creature — Human", "Whenever another creature enters, you may exile target artifact. Return that card to its owner's hand at the beginning of the next end step.", "1/1")

    // CR 608.2c, 611.2c: only the creature that was tapped gets the bonus, untapped by then; another player's tapped one doesn't (3 players)
    @Test
    fun onlyTheCreaturesUntappedGetTheBonus() = scenario(players = 3) {
        alice.battlefield(wolf, tapped = true)
        alice.battlefield(cub)
        bob.battlefield(golem, tapped = true)
        alice.hand(wake)
        alice.castsWithoutCosts(wake)
        resolveAll()
        expect {
            wolf.tapped shouldBe false
            wolf.power shouldBe 4
            cub.power shouldBe 1
            golem.tapped shouldBe true
            golem.power shouldBe 2
        }
    }

    // CR 608.2c: the Cub, 2/2 with its counter, is still one of those creatures
    @Test
    fun theCreaturesThatGrewUntap() = scenario {
        alice.battlefield(wolf, cub, tapped = true)
        alice.hand(nurture)
        alice.castsWithoutCosts(nurture)
        resolveAll()
        expect {
            cub.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            cub.tapped shouldBe false
            wolf.tapped shouldBe true
        }
    }

    // CR 608.2c: the Wolf gets +2/+1 alone, the other creature +1/+1
    @Test
    fun otherCreaturesAreOtherThanTheGroupInAnEnchantmentsAbility() = scenario {
        alice.battlefield("Plains", procession, wolf, cub)
        alice.activates(procession)
        resolveAll()
        expect {
            wolf.power shouldBe 5
            wolf.toughness shouldBe 4
            cub.power shouldBe 2
        }
    }

    // CR 608.2h: the Wolf's own power is added, not the Trainer's
    @Test
    fun theTargetsOwnPowerIsAdded() = scenario {
        alice.battlefield("Forest", wolf)
        alice.hand(trainer)
        alice.casts(trainer)
        resolveAll()
        targetsIfAsked(wolf)
        resolveAll()
        expect { wolf.power shouldBe 6 }
    }

    // CR 603.7, 400.7: Bob's exiled artifact goes to his hand, the creature that entered stays (3 players)
    @Test
    fun theExiledArtifactReturnsNotTheCreature() = scenario(players = 3) {
        alice.battlefield("Forest", keeper)
        bob.battlefield(relic)
        alice.hand(cub)
        alice.casts(cub)
        resolveAll()
        targetsIfAsked(relic)
        resolveAll()
        may(true)
        resolveAll()
        expect { bob.exile has relic }
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            bob.hand has relic
            alice.battlefield has cub
        }
    }
}
