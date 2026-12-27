package arcanum.engine.sets.emn

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb.bear
import arcanum.engine.sets.blb.Blb.giant
import arcanum.engine.sets.blb.Blb.idol
import arcanum.engine.sets.blb.Blb.ogre
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.state.ObjectId
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * EMN chunk 13 in play: the two cards whose models the audit questioned, a creature that returns itself from the graveyard and an artifact that
 * splits a creature card into a Spirit and a Zombie. Both models are right; the copy's creature type listed twice was the engine's.
 */
class EmnChunk13AuditFindingsScenariosTest {
    private val harrier = Cards.invent("Restitched Harrier", "{3}{U}{U}", "Creature — Zombie Horror", """
        Flying
        {2}{U}, Discard two cards: Return this card from your graveyard to the battlefield tapped.
    """, "3/4")
    private val reliquary = Cards.invent("Cleaving Reliquary", "{3}", "Artifact",
        "{5}, {T}, Sacrifice this artifact: Exile target creature card from your graveyard. Create a token that's a copy of that card, except it's 1/1, " +
            "it's a Spirit in addition to its other types, and it has flying. Create a black Zombie creature token with power equal to that card's power " +
            "and toughness equal to that card's toughness.")

    private val greeter = Cards.invent("Tomb Greeter", "{2}{W}", "Artifact Creature — Golem", """
        Vigilance
        When this creature enters, you gain 2 life.
    """, "3/5")
    private val census = Cards.invent("Grave Census Horror", "{2}{G}", "Creature — Horror",
        "Grave Census Horror's power and toughness are each equal to the number of creatures you control.", "*/*")
    private val shade = Cards.invent("Wayward Shade", "{1}{B}", "Creature — Spirit", "", "2/1")
    private val slay = Cards.invent("Sudden Slaying E13", "{B}", "Instant", "Destroy target creature.")
    private val banish = Cards.invent("Gravewipe Rite", "{W}", "Instant", "Exile target card from a graveyard.")

    private fun lands(player: ScenarioPlayer, name: String, count: Int) = player.battlefield(*Array(count) { name })

    /** The cards named [name] with an ability [player], who has priority, may activate now. */
    private fun Scenario.activatable(player: ScenarioPlayer, name: String): List<ObjectId> =
        Engine.options(state, player.id).filterIsInstance<Input.Activate>().map { it.source }.filter { id -> state.obj(id)?.let { nameOf(it) } == name }

    // ---- Returned from the graveyard (false alarm: the ability needn't say where it functions)

    // CR 113.6m: it functions neither on the battlefield nor in a hand or in exile; CR 602.2: in a graveyard only for the card's owner
    @Test
    fun theHarriersAbilityFunctionsOnlyInItsOwnersGraveyard() = scenario(players = 3) {
        lands(alice, "Island", 3)
        alice.battlefield(harrier)
        alice.hand(harrier, bear, ogre)
        alice.exile(harrier)
        lands(bob, "Island", 3)
        bob.hand(bear, ogre)
        bob.graveyard(harrier)
        assertEquals(emptyList<ObjectId>(), activatable(alice, harrier))
        alice.passes()
        assertEquals(listOf(card(harrier, owner = bob)), activatable(bob, harrier))
    }

    // CR 118.3: one card in hand doesn't pay "discard two cards"
    @Test
    fun oneCardDoesntBringTheHarrierBack() = scenario {
        lands(alice, "Island", 3)
        alice.hand(bear)
        alice.graveyard(harrier)
        assertEquals(emptyList<ObjectId>(), activatable(alice, harrier))
    }

    // CR 602.2b: the cards are discarded as it's activated; CR 110.5b: it enters tapped; CR 400.7: it's a new object each time, so once it has
    // returned and died the older ability on the Stack no longer finds it
    @Test
    fun theHarrierReturnsTappedButNotForAnOlderAbility() = scenario(players = 3) {
        lands(alice, "Island", 6)
        alice.hand(bear, giant, ogre, ogre, idol)
        alice.graveyard(harrier)
        bob.battlefield("Swamp")
        bob.hand(slay)
        alice.activates(harrier, choosing = listOf(bear, giant))
        expect {
            alice.graveyard has bear
            alice.graveyard has giant
            alice.graveyard has harrier
        }
        alice.activates(harrier, choosing = listOf(ogre, ogre))
        expect { alice.hand.names shouldBe listOf(idol) }
        allPass()
        expect {
            harrier.controller shouldBe alice.id
            harrier.tapped shouldBe true
            stack.size shouldBe 1
        }
        alice.passes()
        bob.casts(slay, target = harrier)
        allPass()
        expect {
            alice.graveyard has harrier
            stack.size shouldBe 1
        }
        allPass()
        expect {
            alice.graveyard has harrier
            alice.battlefield lacks harrier
            stack.isEmpty()
        }
    }

    // CR 400.7, 609.3: exiled in response, it isn't in the graveyard to return
    @Test
    fun aHarrierExiledInResponseStaysExiled() = scenario(players = 3) {
        lands(alice, "Island", 3)
        alice.hand(bear, ogre)
        alice.graveyard(harrier)
        carol.battlefield("Plains")
        carol.hand(banish)
        alice.activates(harrier, choosing = listOf(bear, ogre))
        alice.passes()
        bob.passes()
        carol.casts(banish, target = harrier)
        resolveAll()
        expect {
            alice.exile has harrier
            alice.battlefield lacks harrier
        }
    }

    // ---- Split into a Spirit and a Zombie (false alarm: "in addition to its other types" takes nothing away)

    // CR 115.1: a creature card in your graveyard, artifact creatures included; CR 205.1b, 707.9b: the copy keeps the card's types, color and
    // abilities, and its enters ability triggers (603.6a); the Zombie has the size of the card in exile
    @Test
    fun theCopyKeepsTheCardsTypesAndAbilities() = scenario(players = 3) {
        lands(alice, "Plains", 5)
        alice.battlefield(reliquary)
        alice.graveyard(bear, idol, "Island", greeter)
        bob.graveyard(ogre)
        alice.activates(reliquary)
        assertEquals(setOf(target(bear), target(greeter)), decision<Decision.Targets>().options.toSet())
        targets(greeter)
        playOut()
        expect {
            alice.exile has greeter
            alice.graveyard has reliquary
            greeter.types shouldBe listOf(CardType.Artifact, CardType.Creature)
            greeter.subtypes shouldBe listOf(Subtype("Golem"), Subtype("Spirit"))
            greeter.colors shouldBe listOf(Color.White)
            greeter.power shouldBe 1
            greeter.toughness shouldBe 1
            greeter hasKeyword Keyword.Vigilance.kind
            greeter hasKeyword Keyword.Flying.kind
            alice.life shouldBe 22
            "Zombie Token".power shouldBe 3
            "Zombie Token".toughness shouldBe 5
            "Zombie Token".colors shouldBe listOf(Color.Black)
        }
    }

    // CR 707.9d: given 1/1, the copy doesn't copy the ability that defines its power and toughness; CR 604.3: in exile that ability still works
    // for the card, counting its owner's creatures; CR 608.2c, 608.2h: read once, as the Zombie is created, after the Spirit: the Bear and the Spirit
    @Test
    fun theZombieCountsTheSpiritMadeBeforeIt() = scenario {
        lands(alice, "Plains", 5)
        alice.battlefield(reliquary, bear)
        alice.graveyard(census)
        bob.battlefield(ogre, giant)
        alice.activates(reliquary, target = census)
        resolveAll()
        expect {
            census.power shouldBe 1
            census.toughness shouldBe 1
            "Zombie Token".power shouldBe 2
            "Zombie Token".toughness shouldBe 2
        }
    }

    // CR 205.1b, 707.9b (fails before the fix): a Spirit card already has the type, so the token's own values list it once, as its type line shows it
    @Test
    fun aCopiedSpiritIsASpiritOnce() = scenario {
        lands(alice, "Plains", 5)
        alice.battlefield(reliquary)
        alice.graveyard(shade)
        alice.activates(reliquary, target = shade)
        resolveAll()
        val copy = tokens(shade).single()
        assertEquals(listOf(Subtype("Spirit")), state.objOrThrow(copy).definition.faces.single().subtypes)
        expect { shade.subtypes shouldBe listOf(Subtype("Spirit")) }
    }

    // CR 608.2b: its only target gone, the ability doesn't resolve and makes neither token; the Reliquary was a cost (602.2b) and stays sacrificed
    @Test
    fun withoutItsCardTheReliquaryMakesNothing() = scenario(players = 3) {
        lands(alice, "Plains", 5)
        alice.battlefield(reliquary)
        alice.graveyard(bear)
        bob.battlefield("Plains")
        bob.hand(banish)
        alice.activates(reliquary, target = bear)
        alice.passes()
        bob.casts(banish, target = bear)
        resolveAll()
        expect {
            alice.exile has bear
            alice.graveyard has reliquary
            alice.battlefield.names shouldBe List(5) { "Plains" }
        }
    }
}
