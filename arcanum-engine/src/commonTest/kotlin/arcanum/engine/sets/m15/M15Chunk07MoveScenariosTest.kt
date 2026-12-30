package arcanum.engine.sets.m15

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** M15 chunk 07, played: cards and permanents exiled, returned to hands or put onto the battlefield attacking. The cards are invented, with the real
 * cards' oracle text. */
class M15Chunk07MoveScenariosTest {
    private val brainblaze = Cards.invent("Sudden Brainblaze", "{2}{R}", "Sorcery", "Exile the top three cards of your library. Until end of turn, you may play those cards.")
    private val fog = Cards.invent("Swallowed by Fog", "{3}{U}", "Sorcery", "Return up to two target creatures to their owners' hands.")
    private val beetle = Cards.invent("Homing Thornbeetle", "{2}{G}", "Creature — Insect", "When this creature enters, return another permanent you control to its owner's hand.", "3/3")
    private val unravel = Cards.invent("Unravel the Real", "{1}{U}", "Instant", "Return target creature you control and target creature you don't control to their owners' hands.")
    private val strongbox = Cards.invent("Doomsday Strongbox", "{4}", "Artifact", "{5}, {T}, Exile this artifact: Exile all nonland permanents.")
    private val captain = Cards.invent("Vanguard Kithcaptain", "{2}{W}", "Creature — Kithkin Soldier",
        "First strike\nWhenever this creature attacks, you may put a Soldier creature card from your hand onto the battlefield tapped and attacking.", "2/2")
    private val rewind = Cards.invent("Rewind the Harvest", "{3}{G}{G}", "Sorcery", "Return two target cards from your graveyard to your hand. Exile Rewind the Harvest.")
    private val grub = Cards.invent("Gravegorger Grub", "{4}{B}", "Creature — Insect",
        "When this creature enters, exile target creature card from a graveyard. You gain life equal to that card's toughness.", "3/5")
    private val soul = Cards.invent("Soul of Nephalgrim", "{4}{B}{B}", "Creature — Avatar", """
        Deathtouch
        {3}{B}{B}: Return up to three target creature cards from your graveyard to your hand.
        {3}{B}{B}, Exile this card from your graveyard: Return up to three target creature cards from your graveyard to your hand.
    """.trimIndent(), "6/6")

    private val recruit = Cards.invent("Barley Recruit", "{W}", "Creature — Human Soldier", pt = "1/1")
    private val ox = Cards.invent("Barley Ox", "{3}{G}", "Creature — Ox", pt = "2/4")
    private val sprite = Cards.invent("Barley Sprite", "{G}", "Creature — Faerie", pt = "1/1")
    private val trinket = Cards.invent("Barley Trinket", "{1}", "Artifact")
    private val ruin = Cards.invent("Barley Ruin", "{0}", "Instant", "Destroy target creature.")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    // CR 305.1, 601.2: one of the three is played as the turn's land, one cast for its cost; CR 611.2a: the permission ends with the turn
    @Test
    fun theThreeExiledCardsArePlayableUntilEndOfTurn() = scenario {
        alice.battlefield("Forest")
        alice.hand(brainblaze)
        alice.library("Mountain", sprite, trinket, "Swamp", "Swamp")
        bob.library("Swamp", "Swamp")
        alice.castsWithoutCosts(brainblaze)
        resolveAll()
        expect {
            alice.exile has "Mountain"
            alice.exile has sprite
            alice.exile has trinket
        }
        alice.plays("Mountain")
        alice.casts(sprite, way = permitted(sprite), paying = listOf("Forest"))
        resolveAll()
        expect {
            alice.battlefield has "Mountain"
            alice.battlefield has sprite
        }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { alice.exile has trinket }
        assertTrue(arcanum.engine.Engine.options(state, alice.id).filterIsInstance<Input.Cast>().none { it.card == card(trinket) })
    }

    // CR 400.3: each to its owner's hand; CR 601.2c: no more than two, and no targets at all is allowed
    @Test
    fun theFogReturnsUpToTwoCreatures() = scenario {
        alice.battlefield(sprite, *lands("Island", 4))
        alice.hand(fog)
        bob.battlefield(ox)
        alice.casts(fog)
        val d = decision<Decision.Targets>()
        assertEquals(0 to 2, d.min to d.max)
        targets(sprite, ox)
        playOut()
        expect {
            alice.hand has sprite
            bob.hand has ox
        }
    }

    // CR 608.2d: any other permanent of yours, a land too, chosen on resolution and never the creature itself or an opponent's
    @Test
    fun theThornbeetleReturnsAnotherPermanentOfYours() = scenario {
        alice.battlefield("Forest", trinket)
        alice.hand(beetle)
        bob.battlefield(ox)
        alice.castsWithoutCosts(beetle)
        resolveAll()
        assertEquals(setOf(card("Forest"), card(trinket)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses("Forest")
        resolveAll()
        expect {
            alice.hand has "Forest"
            alice.battlefield has trinket
            alice.battlefield has beetle
        }
    }

    // CR 609.3: alone on your side it does as much as possible, which is nothing
    @Test
    fun theThornbeetleAloneStays() = scenario {
        alice.hand(beetle)
        bob.battlefield(ox)
        alice.castsWithoutCosts(beetle)
        resolveAll()
        expect {
            alice.battlefield has beetle
            bob.battlefield has ox
        }
    }

    // CR 608.2b: with one target gone the other is still returned
    @Test
    fun unravelReturnsTheTargetThatIsLeft() = scenario {
        alice.battlefield(sprite, "Island", "Island")
        alice.hand(unravel)
        bob.battlefield(ox)
        bob.hand(ruin)
        alice.casts(unravel, targets = listOf(sprite, ox))
        alice.passes()
        bob.castsWithoutCosts(ruin, target = sprite)
        resolveAll()
        expect {
            alice.graveyard has sprite
            bob.hand has ox
        }
    }

    // CR 115.1, 601.2c: without a creature of your own there is no legal first target
    @Test
    fun unravelNeedsACreatureOnEachSide() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(unravel)
        bob.battlefield(ox)
        assertFails { alice.casts(unravel, targets = listOf(ox)) }
    }

    // CR 602.2b: the Strongbox is exiled as a cost, before the ability resolves; every player's nonland permanents go, lands stay
    @Test
    fun theStrongboxExilesEveryNonlandPermanent() = scenario(players = 3) {
        alice.battlefield(strongbox, sprite, *lands("Swamp", 5))
        bob.battlefield(ox, "Forest")
        carol.battlefield(trinket)
        alice.activates(strongbox)
        expect {
            strongbox.zone shouldBe Zone.Exile
            bob.battlefield has ox
        }
        resolveAll()
        expect {
            alice.exile has sprite
            bob.exile has ox
            carol.exile has trinket
            bob.battlefield has "Forest"
            alice.battlefield.size shouldBe 5
        }
    }

    // CR 508.4: only a Soldier creature card is offered; it enters tapped, attacking the player you choose, and was never declared as an attacker, so
    // its own attack trigger stays quiet
    @Test
    fun theKithcaptainBringsAnotherSoldier() = scenario(players = 3) {
        val second = Cards.invent("Barley Marshal", "{2}{W}", "Creature — Human Soldier", "Whenever this creature attacks, you gain 3 life.", "2/2")
        alice.battlefield(captain)
        alice.hand(second, recruit, sprite)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(captain, defender = "bob")
        resolveAll()
        assertEquals(setOf(card(second), card(recruit)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(second)
        targets("carol")
        resolveAll()
        assertEquals(TargetRef.Player(carol.id), state.combat!!.attackers.single { it.id == card(second) }.target)
        expect {
            second.tapped shouldBe true
            alice.life shouldBe 20
            alice.hand has recruit
        }
    }

    // CR 608.2d: "you may": none is put
    @Test
    fun theKithcaptainMayComeAlone() = scenario {
        alice.battlefield(captain)
        alice.hand(recruit)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(captain)
        resolveAll()
        answer(Answer.Objects(emptyList()))
        resolveAll()
        expect { alice.hand has recruit }
        assertEquals(1, state.combat!!.attackers.size)
    }

    // CR 608.2n: exiled by its own instruction, it never reaches the graveyard
    @Test
    fun rewindReturnsTwoCardsAndIsExiled() = scenario {
        alice.battlefield(*lands("Forest", 5))
        alice.hand(rewind)
        alice.graveyard(ox, "Island", trinket)
        alice.casts(rewind, targets = listOf(ox, "Island"))
        resolveAll()
        expect {
            alice.hand has ox
            alice.hand has "Island"
            alice.graveyard has trinket
            alice.exile has rewind
        }
    }

    // CR 601.2c: exactly two targets; one card in the graveyard isn't enough
    @Test
    fun rewindNeedsTwoCards() = scenario {
        alice.battlefield(*lands("Forest", 5))
        alice.hand(rewind)
        alice.graveyard(ox)
        assertFails { alice.casts(rewind, targets = listOf(ox)) }
    }

    // CR 115.1, 400.7j: a creature card in any graveyard; you gain its toughness, not its power
    @Test
    fun theGrubEatsFromAnyGraveyard() = scenario(players = 3) {
        alice.hand(grub)
        bob.graveyard(sprite, trinket)
        carol.graveyard(ox)
        alice.castsWithoutCosts(grub)
        playOut(ox)
        expect {
            carol.exile has ox
            bob.graveyard has sprite
            alice.life shouldBe 24
        }
    }

    // CR 602.1a: from the battlefield the Soul stays; three of your creature cards come back
    @Test
    fun theSoulReturnsThreeFromTheBattlefield() = scenario {
        alice.battlefield(soul, *lands("Swamp", 5))
        alice.graveyard(ox, sprite, recruit, trinket)
        alice.activates(soul, targets = listOf(ox, sprite, recruit))
        resolveAll()
        expect {
            alice.battlefield has soul
            alice.hand.size shouldBe 3
            alice.graveyard has trinket
        }
    }

    // CR 113.6m: in the graveyard only the second ability works; CR 601.2c, 601.2h, 602.2b: the Soul can be chosen as a target before the cost exiles
    // it, but then it isn't returned (CR 608.2b)
    @Test
    fun theSoulExilesItselfFromTheGraveyard() = scenario {
        alice.battlefield(*lands("Swamp", 5))
        alice.graveyard(soul, ox, sprite)
        val offered = arcanum.engine.Engine.options(state, alice.id).filterIsInstance<Input.Activate>().filter { it.source == card(soul) }
        assertEquals(1, offered.size)
        perform(offered.single())
        assertTrue(target(soul) in decision<Decision.Targets>().options)
        targets(soul, ox, sprite)
        playOut()
        expect {
            soul.zone shouldBe Zone.Exile
            alice.hand has ox
            alice.hand has sprite
        }
    }
}
