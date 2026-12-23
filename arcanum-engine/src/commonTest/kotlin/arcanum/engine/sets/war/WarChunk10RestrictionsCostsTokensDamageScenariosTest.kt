package arcanum.engine.sets.war

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertTrue

/** War of the Spark chunk 10 in play: a planeswalker stopping the activated abilities (mana abilities too) of every opponent's artifacts but
 * not its controller's, an artifact taxing only opponents' spells and draining each opponent at its controller's end step, X tokens with
 * Angels added only at X 10 or more, a God making a token per creature spell and going third from the top as it dies, and a planeswalker
 * whose own −2 makes the creature's controller draw into its damage trigger. */
class WarChunk10RestrictionsCostsTokensDamageScenariosTest {
    private val varn = Cards.invent("Varn, the Grand Shaper", "{4}", "Legendary Planeswalker — Karn", """
        Activated abilities of artifacts your opponents control can't be activated.
        [+1]: Until your next turn, up to one target noncreature artifact becomes an artifact creature with power and toughness each equal to its mana value.
        [−2]: You may reveal an artifact card you own from outside the game or choose a face-up artifact card you own in exile. Put that card into your hand.
    """.trimIndent(), loyalty = "5")
    private val tally = Cards.invent("Brass Tally", "{1}", "Artifact", "{T}: You gain 1 life.")
    private val lens = Cards.invent("Copper Lens", "{1}", "Artifact", "{T}: Add {C}.")
    private val effigy = Cards.invent("Sun-Tyrant's Effigy", "{6}", "Legendary Artifact", """
        Spells your opponents cast cost {2} more to cast.
        At the beginning of your end step, each opponent loses 1 life.
    """.trimIndent())
    private val nick = Cards.invent("Cinder Nick", "{R}", "Instant", "Cinder Nick deals 1 damage to any target.")
    private val cub = Cards.invent("Thornback Cub", "{G}", "Creature — Bear", "", "1/1")
    private val crescendo = Cards.invent("Crescendo of Valor", "{X}{W}{W}", "Sorcery",
        "Create X 2/2 white Soldier creature tokens with vigilance. If X is 10 or more, also create X 4/4 white Angel creature tokens with flying and vigilance.")
    private val okhemet = Cards.invent("God-Eternal Okhemet", "{3}{W}{W}", "Legendary Creature — Zombie God", """
        Double strike
        Whenever you cast a creature spell, create a 4/4 black Zombie Warrior creature token with vigilance.
        When God-Eternal Okhemet dies or is put into exile from the battlefield, you may put it into its owner's library third from the top.
    """.trimIndent(), "3/6")
    private val rite = Cards.invent("Final Verdict Rite", "{B}", "Instant", "Destroy target creature.")
    private val vexilis = Cards.invent("Ob Vexilis, the Spite-Twisted", "{3}{B}{B}", "Legendary Planeswalker — Nixilis", """
        Whenever an opponent draws a card, Ob Vexilis deals 1 damage to that player.
        [−2]: Destroy target creature. Its controller draws two cards.
    """.trimIndent(), loyalty = "5")
    private val hound = Cards.invent("Riverbank Hound", "{1}{G}", "Creature — Dog", "", "2/2")

    private fun activatable(player: arcanum.engine.scenario.ScenarioPlayer, source: arcanum.engine.state.ObjectId, state: arcanum.engine.state.GameState) =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == source }

    /** Bob's and Carol's artifacts can't use their abilities, the mana one included; Alice's own still can, on Bob's turn too. */
    // CR 602.5, 605.3a: a mana ability is an activated ability too; CR 102.3: each opponent of Varn's controller
    @Test
    fun varnStopsOnlyOpponentsArtifacts() = scenario(players = 3) {
        alice.battlefield(varn, counters = listOf(CounterKind.Loyalty to 5))
        alice.battlefield(tally, lens)
        bob.battlefield(tally, lens)
        carol.battlefield(tally)
        turn(number = 2, active = bob)
        assertTrue(!activatable(bob, card(tally, owner = bob), state), "Bob's life ability")
        assertTrue(!activatable(bob, card(lens, owner = bob), state), "Bob's mana ability")
        bob.passes()
        assertTrue(!activatable(carol, card(tally, owner = carol), state), "Carol's life ability")
        carol.passes()
        assertTrue(activatable(alice, card(tally, owner = alice), state), "Alice's own artifact")
        assertTrue(activatable(alice, card(lens, owner = alice), state), "Alice's own mana ability")
        alice.activates(tally)
        resolveAll()
        expect { alice.life shouldBe 21 }
    }

    /** On Bob's turn his {R} instant takes all three of his Mountains. */
    // CR 601.2f: the increase applies to spells an opponent of the Effigy's controller casts
    @Test
    fun effigyTaxesAnOpponentsSpell() = scenario(players = 3) {
        alice.battlefield(effigy)
        bob.battlefield("Mountain", "Mountain", "Mountain")
        bob.hand(nick)
        turn(number = 2, active = bob)
        bob.casts(nick, target = "carol")
        resolveAll()
        expect {
            carol.life shouldBe 19
            (0..2).all { card("Mountain", it).tapped } shouldBe true
        }
    }

    /** Alice's own {G} creature costs only {G}; at her end step Bob and Carol each lose 1 life and she doesn't. */
    // CR 601.2f; CR 603.2, 513.1a: at the beginning of the end step; CR 119.3
    @Test
    fun effigySparesItsControllerAndDrainsEachOpponent() = scenario(players = 3) {
        alice.battlefield(effigy, "Forest", "Forest")
        alice.hand(cub)
        alice.casts(cub)
        resolveAll()
        expect {
            alice.battlefield has cub
            listOf(card("Forest", 0).tapped, card("Forest", 1).tapped).count { it } shouldBe 1
        }
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 19
            alice.life shouldBe 20
        }
    }

    /** X = 10: ten 2/2 vigilant Soldiers and ten 4/4 flying, vigilant Angels. */
    // CR 107.3a; CR 608.2c: the Angels since X is 10
    @Test
    fun crescendoAtTenAddsAngels() = scenario {
        alice.battlefield(*Array(12) { "Plains" })
        alice.hand(crescendo)
        alice.casts(crescendo, x = 10)
        resolveAll()
        val angel = CardRef(tokens("Angel Token").first(), "Angel")
        val soldier = CardRef(tokens("Soldier Token").first(), "Soldier")
        expect {
            tokens("Soldier Token").size shouldBe 10
            tokens("Angel Token").size shouldBe 10
            soldier.power shouldBe 2
            soldier hasKeyword Keyword.Vigilance.kind
            angel.power shouldBe 4
            angel hasKeyword Keyword.Flying.kind
            angel hasKeyword Keyword.Vigilance.kind
        }
    }

    /** X = 9: nine Soldiers and no Angels. */
    // CR 608.2c
    @Test
    fun crescendoAtNineMakesOnlySoldiers() = scenario {
        alice.battlefield(*Array(11) { "Plains" })
        alice.hand(crescendo)
        alice.casts(crescendo, x = 9)
        resolveAll()
        expect {
            tokens("Soldier Token").size shouldBe 9
            tokens("Angel Token").size shouldBe 0
        }
    }

    /** A creature spell makes a 4/4 vigilant Zombie Warrior; destroyed, the God goes third from the top of Alice's library. */
    // CR 601.2i, 603.2: the cast trigger; CR 603.6c, 603.10a: the dies trigger; CR 401.1: third from the top (audit: position 2 is right)
    @Test
    fun okhemetMakesAZombieAndGoesThirdFromTheTop() = scenario {
        alice.battlefield(okhemet, "Forest", "Swamp")
        alice.hand(cub, rite)
        alice.library("Island", "Plains", "Mountain")
        alice.casts(cub)
        resolveAll()
        expect {
            alice.battlefield has cub
            alice.battlefield has "Zombie Warrior Token"
            "Zombie Warrior Token".power shouldBe 4
            "Zombie Warrior Token".toughness shouldBe 4
            "Zombie Warrior Token" hasKeyword Keyword.Vigilance.kind
        }
        alice.casts(rite, target = okhemet)
        resolveAll()
        may(true)
        resolveAll()
        expect { alice.library.names shouldBe listOf("Island", "Plains", okhemet, "Mountain") }
    }

    /** The −2 destroys Carol's Hound; Carol draws two and Ob Vexilis deals her 1 damage for each card; Bob is untouched. */
    // CR 121.2: each card drawn is a draw event; CR 608.2h: "its controller" is the destroyed creature's last controller; CR 606.4
    @Test
    fun vexilisMinusTwoMakesItsVictimDrawIntoDamage() = scenario(players = 3) {
        alice.battlefield(vexilis, counters = listOf(CounterKind.Loyalty to 5))
        carol.battlefield(hound)
        carol.library("Island", "Island", "Island")
        alice.activates(vexilis, ability = 0, target = hound)
        resolveAll()
        expect {
            carol.graveyard has hound
            carol.hand.size shouldBe 2
            carol.life shouldBe 18
            bob.life shouldBe 20
            vexilis.counters(CounterKind.Loyalty) shouldBe 3
        }
    }
}
