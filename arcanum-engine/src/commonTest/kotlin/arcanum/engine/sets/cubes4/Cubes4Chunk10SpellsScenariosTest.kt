package arcanum.engine.sets.cubes4

import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals

/** CUBES4 chunk 10 in play: what its spells give the engine that no scenario had played. */
class Cubes4Chunk10SpellsScenariosTest {
    private val entangle = Cards.invent("Entangle the Plot", "{2}{U}", "Instant", """
        Counter target spell unless its controller pays {3}.
        Cycling {2}{U} ({2}{U}, Discard this card: Draw a card.)
        When you cycle this card, you may counter target spell unless its controller pays {1}.
    """)
    private val brush = Cards.invent("Brush the Idea Aside", "{2}{U}{U}", "Instant", """
        Counter target spell.
        Draw a card.
    """)
    private val bombardment = Cards.invent("Ogrish Bombardment", "{1}{R}{R}", "Instant", """
        Ogrish Bombardment deals 2 damage to any target and 3 damage to you.
        Draw a card.
    """)
    private val outburst = Cards.invent("Furious Outburst", "{1}{R}{R}{R}", "Instant", """
        Furious Outburst deals 4 damage divided as you choose among any number of targets.
        Madness {1}{R}{R} (If you discard this card, discard it into exile. When you do, cast it for its madness cost or put it into your graveyard.)
    """)
    private val surge = Cards.invent("Oracular Surge", "{3}{U}{R}", "Instant",
        "Oracular Surge deals 4 damage to any target. Look at the top four cards of your library. Put one of those cards into your hand and the rest on the bottom of your library in any order.")
    private val ambush = Cards.invent("Bestial Ambush", "{2}{G}{G}{G}", "Instant", """
        Create a 4/4 green Beast creature token.
        Flashback {2}{G}{G}{G} (You may cast this card from your graveyard for its flashback cost. Then exile it.)
    """)
    private val ointment = Cards.invent("Gentle Ointment", "{W}", "Instant", """
        Choose one —
        • Target player gains 3 life.
        • Prevent the next 3 damage that would be dealt to any target this turn.
    """)

    private val calf = Cards.invent("Cubes4 Calf", "{1}{G}", "Creature — Ox", "", "2/3")
    private val squire = Cards.invent("Cubes4 Squire", "{W}", "Creature — Human Soldier", "", "1/1")
    private val torch = Cards.invent("Cubes4 Torch", "{R}", "Sorcery", "Cubes4 Torch deals 4 damage to any target.")
    private val demise = Cards.invent("Cubes4 Demise", "{B}", "Instant", "Destroy target creature.")
    private val lapse = Cards.invent("Cubes4 Lapse", "{B}", "Sorcery", "Target player discards a card.")

    // CR 702.29c, 118.12a: cycled at any spell: its controller may pay {1}; then the card is drawn. Unpaid, the spell is countered
    @Test
    fun cyclingCountersUnlessPaid() = listOf(true, false).forEach { paid ->
        scenario(players = 3) {
            bob.battlefield("Island", "Island", "Island")
            bob.hand(entangle)
            bob.library("Swamp", "Forest")
            alice.battlefield("Mountain")
            alice.hand(torch)
            alice.castsWithoutCosts(torch, target = "carol")
            alice.passes()
            bob.activates(entangle)
            // the trigger, its only target the Torch: "you may", then Alice's {1}
            resolve()
            may(true)
            assertEquals(alice.id, decision<Decision.May>().player)
            may(paid)
            playOut()
            expect {
                carol.life shouldBe if (paid) 16 else 20
                bob.hand.names shouldBe listOf("Swamp")
                bob.graveyard.names shouldBe listOf(entangle)
                card("Mountain").tapped shouldBe paid
            }
        }
    }

    // CR 608.2c: countered, then the card; CR 608.2b: with the spell gone nothing happens, no card either
    @Test
    fun counterAndDraw() = listOf(false, true).forEach { gone ->
        scenario {
            alice.hand(brush, brush)
            alice.library("Island", "Forest")
            bob.hand(torch)
            bob.castsWithoutCosts(torch, target = "alice")
            alice.castsWithoutCosts(brush, target = torch)
            if (gone) alice.castsWithoutCosts(brush, target = torch)
            resolveAll()
            expect {
                alice.life shouldBe 20
                bob.graveyard has torch
                alice.hand.names.count { it != brush } shouldBe 1
                alice.library.names shouldBe listOf("Forest")
            }
        }
    }

    // CR 120.1, 608.2b: 3 damage to its controller with the 2; with its only target gone none of it happens
    @Test
    fun damageToBothAndACard() = listOf(false, true).forEach { gone ->
        scenario {
            alice.hand(bombardment)
            alice.library("Island")
            bob.battlefield(squire)
            bob.hand(demise)
            alice.castsWithoutCosts(bombardment, target = squire)
            if (gone) bob.castsWithoutCosts(demise, target = squire)
            resolveAll()
            expect {
                bob.graveyard has squire
                alice.life shouldBe if (gone) 20 else 17
                alice.hand.size shouldBe if (gone) 0 else 1
            }
        }
    }

    // CR 702.35a, 601.2d: discarded to a sorcery it is cast on the spot for {1}{R}{R}, its damage divided as it is cast
    @Test
    fun madnessWithDividedDamage() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(outburst)
        bob.battlefield(calf, squire)
        bob.hand(lapse)
        bob.castsWithoutCosts(lapse, target = "alice")
        resolveAll()
        expect { outburst.zone shouldBe arcanum.api.Zone.Exile }
        may(true)
        answer(Answer.Targets(listOf(target(calf), target(squire))))
        answer(Answer.Division(listOf(Share(target(calf), 3), Share(target(squire), 1))))
        playOut()
        expect {
            bob.battlefield.isEmpty()
            alice.graveyard.names shouldBe listOf(outburst)
            card("Mountain", 2).tapped shouldBe true
        }
    }

    // CR 608.2c, 401.4, 701.20e: the damage, then one of the four to the hand and the others to the bottom in the order chosen
    @Test
    fun damageThenTheBestOfFour() = scenario(players = 3) {
        alice.hand(surge)
        alice.library("Forest", "Island", "Swamp", "Mountain", "Plains")
        alice.castsWithoutCosts(surge, target = "carol")
        resolveAll()
        alice.chooses("Swamp")
        alice.chooses("Mountain", "Forest", "Island")
        expect {
            carol.life shouldBe 16
            alice.hand.names shouldBe listOf("Swamp")
            alice.library.names shouldBe listOf("Plains", "Mountain", "Forest", "Island")
        }
    }

    // CR 608.2b: its only target gone, no look either. CR 609.3: with two cards in the library one goes to the hand, the other back
    @Test
    fun noLookWithoutATargetAndASmallLibrary() {
        scenario {
            alice.hand(surge)
            alice.library("Forest", "Island")
            bob.battlefield(calf)
            bob.hand(demise)
            alice.castsWithoutCosts(surge, target = calf)
            bob.castsWithoutCosts(demise, target = calf)
            resolveAll()
            assertEquals(null, pending)
            expect { alice.library.names shouldBe listOf("Forest", "Island"); alice.hand.isEmpty() }
        }
        scenario {
            alice.hand(surge)
            alice.library("Forest", "Island")
            alice.castsWithoutCosts(surge, target = "bob")
            resolveAll()
            alice.chooses("Island")
            expect { alice.hand.names shouldBe listOf("Island"); alice.library.names shouldBe listOf("Forest"); bob.life shouldBe 16 }
        }
    }

    // CR 702.34a: cast again from the graveyard, then exiled
    @Test
    fun theBeastComesTwice() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(ambush)
        alice.castsWithoutCosts(ambush)
        resolveAll()
        expect { alice.graveyard has ambush }
        alice.casts(ambush)
        resolveAll()
        expect {
            alice.battlefield.names.count { it == "Beast Token" } shouldBe 2
            alice.exile has ambush
        }
    }

    // CR 700.2, 615.7: 3 of the next 4 damage to a creature are prevented; or a player gains 3 life
    @Test
    fun healOrPrevent() = scenario {
        alice.battlefield(calf)
        alice.hand(ointment, ointment)
        bob.hand(torch)
        alice.castsWithoutCosts(ointment, modes = listOf(1), target = calf)
        alice.castsWithoutCosts(ointment, modes = listOf(0), target = "bob")
        resolveAll()
        bob.castsWithoutCosts(torch, target = calf)
        resolveAll()
        expect {
            bob.life shouldBe 23
            alice.battlefield has calf
            calf.view.obj?.damage shouldBe 1
        }
    }
}
