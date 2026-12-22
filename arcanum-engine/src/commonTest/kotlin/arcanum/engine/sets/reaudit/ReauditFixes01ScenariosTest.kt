package arcanum.engine.sets.reaudit

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.state.TargetRef
import arcanum.parser.OracleCard
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Re-audit fixes, batch 01 (push 2026-12-22), played: supported cards a re-audit flagged, each checked against its oracle text and the
 * Comprehensive Rules. The cards are invented, with the real cards' oracle text.
 */
class ReauditFixes01ScenariosTest {
    private val flamebrand = Cards.invent("Flamebrand of the Westmarch", "{3}", "Legendary Artifact — Equipment", """
        Equipped creature gets +3/+1.
        Whenever equipped creature attacks, create two tapped 1/1 white Spirit creature tokens with flying. If that creature is legendary, instead create two of those tokens that are tapped and attacking.
        Equip {2}
    """)
    private val lord = Cards.invent("Lord Ferrin of Westmarch", "{2}{W}", "Legendary Creature — Human Knight", "", "2/2")
    private val jolt = Cards.invent("Searing Jolt R01", "{R}", "Instant", "Searing Jolt R01 deals 5 damage to target creature.")
    private val guide = Cards.invent("Sly Cavern Guide", "{1}{B}", "Legendary Creature — Halfling Horror", """
        Whenever Sly Cavern Guide attacks, look at the top two cards of your library, put them back in any order, then choose land or nonland. An opponent guesses whether the top card of your library is the chosen kind. Reveal that card. If they guessed right, remove Sly Cavern Guide from combat. Otherwise, you draw a card and Sly Cavern Guide can't be blocked this turn.
    """, "2/1")
    private val titan = Cards.invent("Seer Titan of Ashes", "{4}{U}{R}", "Creature — Giant Wizard", """
        Delirium — When this creature enters, choose one. If there are four or more card types among cards in your graveyard, choose both instead.
        • This creature deals 4 damage to any target.
        • Look at the top four cards of your library. Put one of them into your hand and the rest on the bottom of your library in a random order.
    """, "4/4")
    private val recollection = Cards.invent("Ashen Recollection R01", "{1}{U}", "Sorcery", "Draw a card.")
    private val graveBear = Cards.invent("Grave Bear R01", "{1}{G}", "Creature — Bear", "", "2/2")
    private val tether = Cards.invent("Soul Tether R01", "{W}", "Enchantment", """
        {W}, Sacrifice this enchantment: Exile target creature that's attacking you or a planeswalker you control.
    """)
    private val siege = Cards.inventFaces("Transform",
        OracleCard("Siege of the Silent Gate R01", "{2}{R}", "Battle — Siege", "", defense = "5"),
        OracleCard("Silent Gate Warden R01", null, "Creature — Elemental", "", power = "4", toughness = "4", colorIndicator = "R"),
    )
    private val raider = Cards.invent("Gate Raider R01", "{1}{R}", "Creature — Human Warrior", "", "2/2")
    private val raiderTwin = Cards.invent("Gate Raider Twin R01", "{1}{R}", "Creature — Human Warrior", "", "2/2")
    private val conduit = Cards.invent("Galvanic Conduit R01", "{2}{R}", "Sorcery", """
        Exile the top card of your library. During your next turn, you may play that card.
        Storm (When you cast this spell, copy it for each spell cast before it this turn.)
    """)
    private val furnace = Cards.invent("Emberpeak Furnace R01", "{2}{R}", "Legendary Enchantment", """
        {2}{R}: Exile the top card of your library. You may play that card this turn. When you play a card this way, Emberpeak Furnace R01 deals 2 damage to each player.
    """)
    private val kindling = Cards.invent("Season of Kindling", "{3}{R}{R}", "Sorcery", """
        Choose up to five {P} worth of modes. You may choose the same mode more than once.
        {P} — Season of Kindling deals 1 damage to each opponent.
        {P}{P} — Draw a card.
        {P}{P}{P} — You gain 3 life.
    """)

    // Andúril: the legendary attacker dies with the trigger on the Stack: "that creature is legendary" reads it as it last existed
    // (CR 608.2h), so the Spirits still enter tapped and attacking, attacking whom their controller chooses (CR 508.4)
    @Test
    fun spiritsAttackAfterTheLegendDiesInResponse() = scenario(players = 3) {
        alice.battlefield(flamebrand, lord, "Mountain")
        attach(flamebrand, lord)
        alice.hand(jolt)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(lord, defender = "bob")
        assertTrue(state.stack.isNotEmpty())
        alice.casts(jolt, target = lord)
        resolveAll()
        expect { alice.graveyard has lord }
        playOut("carol")
        val spirits = tokens("Spirit Token")
        assertEquals(2, spirits.size)
        assertTrue(spirits.all { id -> state.obj(id)!!.tapped && state.combat?.attackers.orEmpty().any { it.id == id } })
    }

    // Gollum, Scheming Guide (false alarm): "An opponent guesses" is one opponent, the one the controller picks (CR 608.2d, as CR 700.2e
    // for a mode; rulings register, THB/MID/STX): only carol guesses, bob is never asked
    @Test
    fun oneChosenOpponentGuesses() = scenario(players = 3) {
        alice.battlefield(guide)
        alice.library("Swamp", "Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(guide, defender = "bob")
        playOut("Swamp", "Island", options = listOf("land"))
        val which = decision<Decision.ChoosePlayer>()
        assertEquals(alice.id, which.player)
        answer(Answer.Player(carol.id))
        val guess = decision<Decision.ChooseOption>()
        assertEquals(carol.id, guess.player)
        answer(Answer.Option("yes"))
        playOut()
        assertTrue(pending == null || (pending as? Decision.ChooseOption)?.player != bob.id)
        expect { alice.hand.size shouldBe 0 }
        assertTrue(state.combat?.attackers.orEmpty().none { it.id == card(guide) })
    }

    // Prophetic Titan (false alarm): "choose both instead" with delirium is exactly both modes (CR 700.2a): nothing is asked, the trigger
    // takes both, deals 4 damage and puts a card into the hand
    @Test
    fun deliriumChoosesBothModes() = scenario {
        alice.battlefield("Island", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.graveyard("Swamp", graveBear, recollection, jolt)
        alice.library("Island", "Island", "Island", "Island", "Island")
        alice.hand(titan)
        alice.casts(titan)
        resolveAll()
        assertTrue(pending !is Decision.Modes)
        playOut("bob", "Island")
        expect {
            bob.life shouldBe 16
            alice.hand.size shouldBe 1
        }
    }

    // Season of Gathering, Season of Loss: "up to five {P} worth of modes" lets the caster choose none (CR 700.2i, 107.1c): the spell is
    // cast and resolves doing nothing
    @Test
    fun aSeasonCastWithNoModes() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(kindling)
        alice.casts(kindling)
        if (pending is Decision.Modes) answer(Answer.Modes(emptyList()))
        playOut()
        expect {
            alice.graveyard has kindling
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // Soul Snare: a creature attacking a battle Alice protects is attacking neither her nor a planeswalker she controls (CR 506.3, 508.1b),
    // though she is its defending player (CR 508.5): only the creature attacking Alice herself can be exiled
    @Test
    fun tetherLeavesOutACreatureAttackingYourBattle() = scenario(players = 3) {
        alice.battlefield(tether, "Plains")
        bob.battlefield(raider, raiderTwin)
        carol.battlefield(siege, counters = listOf(CounterKind.Defense to 5))
        turn(number = 2, active = bob)
        players.forEach { p -> p.library(*Array(10) { "Island" }) }
        passPriority()
        // carol's Siege: Alice, an opponent of carol's, protects it (CR 310.9a, 310.12)
        assertTrue(alice.id in decision<Decision.ChoosePlayer>().options)
        answer(Answer.Player(alice.id))
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(bob.id, listOf(Attack(card(raider), TargetRef.Object(card(siege))), Attack(card(raiderTwin), TargetRef.Player(alice.id)))))
        while (state.priority.holder != alice.id) perform(Input.PassPriority(state.priority.holder!!))
        alice.activates(tether)
        assertEquals(listOf(target(raiderTwin)), decision<Decision.Targets>().options)
    }

    // Galvanic Relay: the permission is an effect lasting all of Alice's next turn (CR 611.2a): nothing triggers at her upkeep, and she may
    // cast the exiled instant there already; not in the turn she cast the spell
    @Test
    fun conduitLetsAliceCastTheCardInHerNextUpkeep() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        bob.battlefield(graveBear)
        alice.hand(conduit)
        alice.library(jolt, "Island", "Island", "Island")
        bob.library("Island", "Island", "Island")
        alice.casts(conduit)
        resolveAll()
        expect { alice.exile has jolt }
        assertFailsWith<IllegalArgumentException> { alice.casts(jolt, target = graveBear) }
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertTrue(state.stack.isEmpty())
        alice.casts(jolt, target = graveBear)
        resolveAll()
        expect { bob.graveyard has graveBear }
    }

    // Fires of Mount Doom: playing the exiled land from exile this turn is playing it "this way" (CR glossary "Play"): 2 damage to each player
    @Test
    fun furnaceDealsDamageWhenTheLandIsPlayed() = scenario(players = 3) {
        alice.battlefield(furnace, "Mountain", "Mountain", "Mountain")
        alice.library("Forest", "Island")
        alice.activates(furnace)
        resolveAll()
        expect { alice.exile has "Forest" }
        alice.plays("Forest")
        resolveAll()
        expect {
            alice.battlefield has "Forest"
            alice.life shouldBe 18
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }
}
