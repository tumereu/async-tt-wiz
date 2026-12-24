package arcanum.engine.sets.grn

import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** GRN chunk 03, played: jump-start (CR 702.133a) casts an instant or sorcery from its owner's graveyard by discarding a card as an
 * additional cost, at the timing its type allows (CR 117.1a), and exiles it whenever it would leave the stack (resolved, countered, or
 * removed with its targets gone, CR 608.2b); a creature you control dealing its power to a target player, a punisher whose target
 * opponent decides, damage counting the instant and sorcery cards you own in exile and in your graveyard, a tap with damage to the creature's
 * controller. The cards are invented, with the real cards' oracle text. */
class GrnChunk03JumpStartScenariosTest {
    private val jumpStart = "Jump-start (You may cast this card from your graveyard by discarding a card in addition to paying its other costs. Then exile this card.)"
    private val haymaker = Cards.invent("Gravity Haymaker", "{3}{R}", "Sorcery", """
        Target creature you control deals damage equal to its power to target player.
        $jumpStart
    """)
    private val wager = Cards.invent("Hazard Wager", "{2}{R}", "Instant", """
        Target opponent may have Hazard Wager deal 4 damage to them. If that player doesn't, you draw three cards.
        $jumpStart
    """)
    private val pharos = Cards.invent("Pharos Bolt", "{1}{U}{R}", "Sorcery", """
        Pharos Bolt deals damage to target creature equal to the total number of instant and sorcery cards you own in exile and in your graveyard.
        $jumpStart
    """)
    private val hunch = Cards.invent("Chemist's Hunch", "{3}{U}", "Instant", """
        Draw two cards.
        $jumpStart
    """)
    private val jolt = Cards.invent("Live Wire Jolt", "{1}{R}{R}", "Sorcery", """
        Live Wire Jolt deals 2 damage to any target.
        $jumpStart
    """)
    private val notion = Cards.invent("Wild Notion", "{1}{U}", "Instant", """
        Draw a card.
        $jumpStart
    """)
    private val momentum = Cards.invent("Optimize Momentum", "{R}", "Sorcery", """
        Target creature gets +1/+1 and gains haste until end of turn.
        $jumpStart
    """)
    private val shove = Cards.invent("Sonic Shove", "{1}{U}{R}", "Instant", """
        Tap target creature. Sonic Shove deals 2 damage to that creature's controller.
        $jumpStart
    """)
    private val hush = Cards.invent("Hushing Counter", "{U}{U}", "Instant", "Counter target spell.")
    private val snuff = Cards.invent("Grim Snuff", "{B}", "Instant", "Destroy target creature.")
    private val brawler = Cards.invent("Plated Brawler", "{2}{R}", "Creature — Human Warrior", "", "3/2")
    private val cub = Cards.invent("Ember Cub", "{1}{R}", "Creature — Elemental Cat", "", "2/1")
    private val rampart = Cards.invent("Mossback Rampart", "{3}{G}", "Creature — Plant Wall", "Defender", "0/6")
    private val bulwark = Cards.invent("Hazard Bulwark", "{2}{W}", "Enchantment", "Prevent all damage that would be dealt to you.")
    private val imp = Cards.invent("Goading Imp", "{R}", "Creature — Devil",
        "When this creature enters, any opponent may have it deal 4 damage to them. If a player does, sacrifice this creature.", "4/3")

    private fun Scenario.castable(name: String) = Engine.options(state, alice.id).filterIsInstance<Input.Cast>().any { it.card == card(name) }

    // CR 702.133a: cast from the graveyard, a card discarded as the additional cost, the spell exiled as it leaves the stack; CR 120.3a,
    // 608.2h: the creature deals damage equal to its power to the one target player, not to the other opponent (CR 115.1)
    @Test
    fun haymakerJumpStartedHitsTheTargetPlayer() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", brawler)
        alice.graveyard(haymaker)
        alice.hand("Forest")
        alice.casts(haymaker, targets = listOf(brawler, "carol"), choosing = listOf("Forest"))
        resolveAll()
        expect {
            carol.life shouldBe 17
            bob.life shouldBe 20
            alice.exile has haymaker
            alice.graveyard has "Forest"
            alice.graveyard lacks haymaker
            brawler.zone shouldBe Zone.Battlefield
        }
    }

    // CR 608.2b: the creature target destroyed in response is illegal; the spell still resolves for its legal player target, but the
    // illegal creature deals no damage (no information about it, and illegal targets do nothing)
    @Test
    fun haymakerDealsNoDamageOnceItsCreatureIsGone() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Swamp", brawler)
        alice.hand(haymaker, snuff)
        alice.casts(haymaker, targets = listOf(brawler, "bob"), paying = listOf("Mountain", "Mountain#1", "Mountain#2", "Mountain#3"))
        alice.casts(snuff, target = brawler, paying = listOf("Swamp"))
        resolveAll()
        expect {
            bob.life shouldBe 20
            alice.life shouldBe 20
            alice.graveyard has brawler
            alice.graveyard has haymaker
        }
    }

    // CR 702.133a, 117.1a: an instant cast with jump-start during an opponent's turn; CR 608.2d: the target opponent (carol), not the other
    // one, decides, and declining has the caster draw three cards
    @Test
    fun wagerJumpStartedOnAnOpponentsTurnTheTargetDeclinesAndYouDrawThree() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.graveyard(wager)
        alice.hand("Forest")
        alice.library("Island", "Island", "Island", "Island")
        turn(number = 2, active = bob, priority = alice)
        alice.casts(wager, target = "carol", choosing = listOf("Forest"))
        resolveAll()
        assertEquals(carol.id, decision<Decision.May>().player)
        answer(Answer.YesNo(false))
        resolveAll()
        expect {
            carol.life shouldBe 20
            bob.life shouldBe 20
            alice.hand.size shouldBe 3
            alice.library.size shouldBe 1
            alice.exile has wager
            alice.graveyard has "Forest"
        }
    }

    // CR 608.2d, 120.3a: the target opponent takes the 4 damage; having chosen it, the caster draws nothing
    @Test
    fun wagerTheTargetTakesFourAndYouDrawNothing() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(wager)
        alice.library("Island", "Island", "Island")
        alice.casts(wager, target = "bob")
        resolveAll()
        assertEquals(bob.id, decision<Decision.May>().player)
        answer(Answer.YesNo(true))
        resolveAll()
        expect {
            bob.life shouldBe 16
            carol.life shouldBe 20
            alice.hand.size shouldBe 0
            alice.library.size shouldBe 3
            alice.graveyard has wager
        }
    }

    // CR 118.12, 118.11: "If that player doesn't" checks the target opponent's choice, regardless of what events occurred: bob chose to
    // have it deal him 4 damage, which his enchantment prevents (CR 615.1), so he still did and the caster draws nothing
    @Test
    fun wagerTheTargetChoosesDamageThatIsPreventedAndYouStillDrawNothing() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(wager)
        alice.library("Island", "Island", "Island")
        bob.battlefield(bulwark)
        alice.casts(wager, target = "bob")
        resolveAll()
        assertEquals(bob.id, decision<Decision.May>().player)
        answer(Answer.YesNo(true))
        resolveAll()
        expect {
            bob.life shouldBe 20
            carol.life shouldBe 20
            alice.hand.size shouldBe 0
            alice.library.size shouldBe 3
            alice.graveyard has wager
        }
    }

    // CR 118.12, 101.4: "any opponent may have it deal 4 damage to them": bob accepts and the damage is prevented (CR 615.1); a player
    // did, so carol isn't asked and the creature is sacrificed
    @Test
    fun anyOpponentMayHaveItDealDamagePreventedStillCountsAsDone() = scenario(players = 3) {
        alice.battlefield("Mountain")
        alice.library("Island", "Island")
        bob.battlefield(bulwark)
        alice.hand(imp)
        alice.casts(imp)
        resolveAll()
        assertEquals(bob.id, decision<Decision.May>().player)
        answer(Answer.YesNo(true))
        resolveAll()
        expect {
            bob.life shouldBe 20
            carol.life shouldBe 20
            alice.graveyard has imp
        }
    }

    // CR 608.2h: counted as it resolves: alice's instant and sorcery cards in her graveyard (the instant discarded to cast it among them) and
    // those she owns in exile, three; not her creature card, not her face-down exiled instant (no characteristics, CR 406.3a), not bob's
    // cards in his graveyard or exile (CR 404.1, 406.1), not the spell itself on the stack; CR 120.3e: 3 damage marked on the wall
    @Test
    fun pharosBoltCountsTheInstantsAndSorceriesYouOwnInExileAndInYourGraveyard() = scenario(players = 3) {
        alice.battlefield("Island", "Mountain", "Island")
        alice.graveyard(pharos, notion, cub)
        alice.exile(momentum)
        put(alice, listOf(hush), Zone.Exile, faceDown = true)
        alice.hand(hunch)
        bob.graveyard(snuff)
        bob.exile(jolt)
        carol.battlefield(rampart)
        alice.casts(pharos, target = rampart, choosing = listOf(hunch))
        resolveAll()
        expect {
            rampart.view.obj?.damage shouldBe 3
            alice.exile has pharos
            alice.graveyard has hunch
        }
    }

    // CR 701.26a, 120.3a: an already tapped creature stays tapped, and its controller (carol, who controls bob's creature) is still dealt 2
    // damage, not its owner (CR 108.4) or the other players
    @Test
    fun shoveDealsTwoToTheTappedCreaturesController() = scenario(players = 3) {
        alice.battlefield("Island", "Mountain", "Island")
        alice.hand(shove)
        bob.battlefield(cub, tapped = true)
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(cub), duration = Duration.Indefinitely)
        alice.casts(shove, target = cub)
        resolveAll()
        expect {
            carol.life shouldBe 18
            bob.life shouldBe 20
            alice.life shouldBe 20
            cub.tapped shouldBe true
            cub.controller shouldBe carol.id
        }
    }

    // CR 702.133a, 701.6a: a jump-started spell that is countered is exiled instead of going to its owner's graveyard; it drew nothing
    @Test
    fun hunchJumpStartedAndCounteredIsExiled() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.graveyard(hunch)
        alice.hand("Forest")
        alice.library("Plains", "Plains")
        bob.battlefield("Island", "Island")
        bob.hand(hush)
        turn(number = 2, active = bob, priority = alice)
        alice.casts(hunch, choosing = listOf("Forest"))
        alice.passes()
        bob.casts(hush, target = hunch)
        resolveAll()
        expect {
            alice.exile has hunch
            alice.graveyard lacks hunch
            alice.graveyard has "Forest"
            alice.hand.size shouldBe 0
            bob.graveyard has hush
        }
    }

    // CR 608.2b, 702.133a: its only target destroyed in response, the jump-started spell doesn't resolve; leaving the stack, it is exiled
    @Test
    fun joltJumpStartedWithItsTargetGoneIsExiled() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Swamp")
        alice.graveyard(jolt)
        alice.hand("Forest", snuff)
        bob.battlefield(cub)
        alice.casts(jolt, target = cub, choosing = listOf("Forest"), paying = listOf("Mountain", "Mountain#1", "Mountain#2"))
        alice.casts(snuff, target = cub, paying = listOf("Swamp"))
        resolveAll()
        expect {
            bob.graveyard has cub
            bob.life shouldBe 20
            alice.exile has jolt
            alice.graveyard lacks jolt
        }
    }

    // CR 702.133a, 117.1a, 307.1: a sorcery cast with jump-start keeps its timing: not during an opponent's turn, then in its owner's main
    // phase with the stack empty
    @Test
    fun joltFromTheGraveyardOnlyAtSorceryTiming() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.graveyard(jolt)
        alice.hand("Forest")
        alice.library("Plains", "Plains")
        bob.library("Island", "Island")
        turn(number = 2, active = bob, priority = alice)
        assertFalse(castable(jolt))
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertTrue(castable(jolt))
        alice.casts(jolt, target = "bob", choosing = listOf("Forest"))
        resolveAll()
        expect {
            bob.life shouldBe 18
            alice.exile has jolt
        }
    }

    // CR 601.2f-h, 702.133a: with no card in hand to discard, the additional cost can't be paid, so it can't be cast from the graveyard
    @Test
    fun joltCantBeJumpStartedWithAnEmptyHand() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.graveyard(jolt)
        assertFalse(castable(jolt))
        alice.hand("Forest")
        assertTrue(castable(jolt))
    }
}
