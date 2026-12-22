package arcanum.engine.sets.m19

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * M19 chunk 01, played: a token entering attacking and untapped, a graveyard permission for Zombie spells, an "unless that player sacrifices",
 * casting from among exiled cards, a creature losing all abilities but staying unblockable, ignoring the hexproof of a player and of a
 * creature, and lands losing their types and abilities for a granted mana ability. The cards are invented, with the real cards' oracle text.
 */
class M19Chunk01EquipMillAndWordingsScenariosTest {
    private val sword = Cards.invent("Sigil Sword", "{3}", "Artifact — Equipment", """
        Equipped creature gets +2/+0, has vigilance, and is a Knight in addition to its other types.
        Whenever equipped creature attacks, create a 2/2 white Knight creature token with vigilance that's attacking.
        Equip {3}
    """)
    private val velka = Cards.invent("Velka, Grave Matron", "{2}{B}{B}", "Legendary Planeswalker — Liliana", """
        [+1]: Mill three cards. If at least one Zombie card is milled this way, each opponent loses 2 life and you gain 2 life.
        [−2]: Target creature gets -X/-X until end of turn, where X is the number of Zombies you control.
        [−3]: You may cast Zombie spells from your graveyard this turn.
    """, loyalty = "4")
    private val drake = Cards.invent("Tyrant Drake", "{3}{R}{R}", "Creature — Dragon", """
        Flying
        When this creature enters, it deals 5 damage to target opponent unless that player sacrifices a creature of their choice.
    """, "5/5")
    private val summit = Cards.invent("Summit of Might", "{7}{R}{R}{R}", "Sorcery", """
        Exile the top seven cards of your library. Until end of turn, you may cast spells from among them.
        If this spell was cast from your hand, add ten mana of any one color.
    """)
    private val mercurion = Cards.invent("Mercurion, the Fluid", "{4}{W}{U}{B}", "Legendary Creature — Elder Dragon", """
        Flash
        This spell can't be countered.
        Flying
        Discard a card: Until end of turn, Mercurion becomes a Human with base power and toughness 1/1, loses all abilities, and gains hexproof. It can't be blocked this turn.
    """, "7/7")
    private val spire = Cards.invent("Scrying Spire", null, "Land", """
        {T}: Add {C}.
        {1}, {T}: Until end of turn, your opponents and creatures your opponents control with hexproof can be the targets of spells and abilities you control as though they didn't have hexproof.
    """)
    private val moon = Cards.invent("Highland Moon", "{R}", "Enchantment", """
        As this enchantment enters, choose a nonbasic land card name.
        Lands your opponents control with the chosen name lose all land types and abilities, and they gain "{T}: Add one mana of any color."
    """)
    private val vezzak = Cards.invent("Vezzak, Cruel Tinker", "{4}{U}{U}", "Legendary Planeswalker — Tezzeret", """
        [+1]: Draw a card.
        [0]: Until your next turn, target artifact you control becomes a 5/5 creature in addition to its other types.
        [−7]: Put any number of cards from your hand onto the battlefield face down. They're 5/5 artifact creatures.
    """, loyalty = "4")
    private val corpse = Cards.invent("Shambling Corpse M19c1", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val bear = Cards.invent("Brush Bear M19c1", "{1}{G}", "Creature — Bear", "", "2/2")
    private val pup = Cards.invent("Cinder Pup M19c1", "{1}{R}", "Creature — Dog", "", "2/2")
    private val doom = Cards.invent("Doom Bolt M19c1", "{B}", "Instant", "Destroy target creature.")
    private val jab = Cards.invent("Spark Jab M19c1", "{R}", "Instant", "This spell deals 1 damage to any target.")
    private val jolt = Cards.invent("Spark Jolt M19c1", "{R}", "Instant", "This spell deals 1 damage to any target.")
    private val veil = Cards.invent("Warding Veil M19c1", "{2}{W}", "Enchantment", "You have hexproof.")
    private val stalker = Cards.invent("Veiled Stalker M19c1", "{1}{U}", "Creature — Rogue", "Hexproof", "2/2")
    private val bat = Cards.invent("Night Bat M19c1", "{1}{B}", "Creature — Bat", "Flying", "1/1")
    private val delta = Cards.invent("Verdant Delta M19c1", null, "Land — Forest Island")

    // CR 508.4: the token enters attacking and untapped (it wasn't declared as an attacker); Alice chooses which player it attacks, Carol
    // here although the equipped creature attacks Bob; CR 613.4c, 205.1b: the equipped creature is a 4/2 Knight
    @Test
    fun swordMakesAnUntappedKnightAttackingThePlayerAliceChooses() = scenario(players = 3) {
        alice.battlefield(sword, bear)
        attach(sword, bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, defender = "bob")
        resolveAll()
        decision<Decision.Targets>()
        answer(Answer.Targets(listOf(target("carol"))))
        resolveAll()
        val knight = tokens("Knight Token").single()
        assertEquals(TargetRef.Player(carol.id), state.combat!!.attackers.single { it.id == knight }.target)
        assertFalse(state.objOrThrow(knight).tapped)
        expect {
            bear.power shouldBe 4
            assertTrue(Subtype("Knight") in bear.subtypes)
            bear.tapped shouldBe false
        }
    }

    // CR 611.2c, 601.2a: after the -3 Alice casts a Zombie card from her graveyard; when it dies it is a new card there, castable again this
    // turn; a Bear card there isn't
    @Test
    fun velkaLetsZombieSpellsBeCastFromTheGraveyardAllTurn() = scenario {
        alice.battlefield(velka, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(corpse, bear)
        alice.hand(doom)
        alice.activates(velka, ability = 2)
        resolveAll()
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().none { it.card == card(bear) })
        alice.casts(corpse, paying = listOf("Swamp", "Swamp#1"))
        resolveAll()
        expect { alice.battlefield has corpse }
        alice.casts(doom, target = corpse, paying = listOf("Swamp#2"))
        resolveAll()
        expect { alice.graveyard has corpse }
        alice.casts(corpse, paying = listOf("Swamp#3", "Swamp#4"))
        resolveAll()
        expect {
            alice.battlefield has corpse
            velka.counters(CounterKind.Loyalty) shouldBe 1
        }
    }

    // CR 118.12a, 701.21a: Carol, the target, sacrifices a creature rather than be dealt 5 damage
    @Test
    fun drakeTargetSacrificesACreatureInstead() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(drake)
        carol.battlefield(bear)
        alice.casts(drake)
        resolveAll()
        answer(Answer.Targets(listOf(target("carol"))))
        resolveAll()
        assertEquals(carol.id, pending!!.player)
        carol.answers(Answer.YesNo(true))
        if (pending is Decision.ChooseObjects) carol.chooses(bear)
        resolveAll()
        expect {
            carol.life shouldBe 20
            carol.graveyard has bear
            bob.life shouldBe 20
        }
    }

    // CR 118.12a: Carol keeps her creature and is dealt 5 damage by the Drake
    @Test
    fun drakeDealsFiveDamageWhenTheTargetDeclines() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(drake)
        carol.battlefield(bear)
        alice.casts(drake)
        resolveAll()
        answer(Answer.Targets(listOf(target("carol"))))
        resolveAll()
        carol.answers(Answer.YesNo(false))
        resolveAll()
        expect {
            carol.life shouldBe 15
            carol.battlefield has bear
        }
    }

    // CR 601.2a, 305.9: a spell among the exiled cards is cast this turn, a land among them can't be played; cast from the hand the sorcery
    // adds ten mana of one color (CR 106.1a), which pays for it
    @Test
    fun summitCastsASpellFromAmongTheExiledCards() = scenario {
        alice.battlefield(*Array(10) { "Mountain" })
        alice.hand(summit)
        alice.library(pup, "Forest", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.casts(summit)
        resolveAll()
        answer(Answer.ColorChoice(Color.Red))
        expect {
            alice.exile has pup
            alice.exile has "Forest"
        }
        assertEquals(10, alice.pool.size)
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.PlayLand>().none { it.card == card("Forest") })
        alice.casts(pup)
        resolveAll()
        expect { alice.battlefield has pup }
        assertEquals(8, alice.pool.size)
    }

    // CR 205.1a, 613.1f, 613.4b: discarding a card makes it a 1/1 Human with hexproof and no flying; CR 509.1b: it can't be blocked (that
    // is the effect's, not an ability it lost)
    @Test
    fun mercurionBecomesAnUnblockableHumanWithHexproof() = scenario {
        alice.battlefield(mercurion)
        alice.hand("Island")
        bob.battlefield(bat)
        alice.activates(mercurion, choosing = listOf("Island"))
        resolveAll()
        expect {
            mercurion.power shouldBe 1
            mercurion.toughness shouldBe 1
            mercurion.subtypes shouldBe listOf(Subtype("Human"))
            mercurion hasKeyword Keyword.Hexproof
            mercurion lacksKeyword Keyword.Flying
            alice.graveyard has "Island"
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(mercurion)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(bat to mercurion) }
    }

    // CR 702.11b-c: after the Spire's ability Alice's spells can target Bob, who has hexproof, and his creature with hexproof
    @Test
    fun spireLetsAliceTargetAHexproofOpponentAndHisCreature() = scenario {
        alice.battlefield(spire, "Mountain", "Mountain", "Mountain")
        alice.hand(jab, jolt)
        bob.battlefield(veil, stalker)
        alice.activates(spire, ability = 1, paying = listOf("Mountain"))
        resolveAll()
        alice.casts(jab, target = "bob", paying = listOf("Mountain#1"))
        resolveAll()
        alice.casts(jolt, target = stalker, paying = listOf("Mountain#2"))
        resolveAll()
        expect {
            bob.life shouldBe 19
            stalker.view.obj?.damage shouldBe 1
        }
    }

    // CR 702.11c: without the Spire's ability a player with hexproof can't be targeted by an opponent's spell
    @Test
    fun withoutTheSpireAHexproofOpponentIsNoTarget() = scenario {
        alice.battlefield("Mountain")
        alice.hand(jab)
        bob.battlefield(veil, stalker)
        alice.battlefield(bear)
        perform(Input.Cast(alice.id, card(jab)))
        val options = decision<Decision.Targets>().options
        assertFalse(TargetRef.Player(bob.id) in options)
        assertFalse(TargetRef.Object(card(stalker)) in options)
    }

    // CR 708.2: the cards put onto the battlefield face down, a land and an instant among them, are 5/5 artifact creatures with no name,
    // subtypes or abilities (the hexproof creature has no hexproof), not the 2/2 creatures of CR 708.2a
    @Test
    fun vezzakPutsCardsFaceDownAsFiveFiveArtifactCreatures() = scenario {
        alice.battlefield(vezzak, counters = listOf(CounterKind.Loyalty to 7))
        alice.hand(stalker, "Forest", doom)
        alice.activates(vezzak, ability = 2)
        resolveAll()
        alice.chooses(stalker, "Forest", doom)
        resolveAll()
        listOf(stalker, "Forest", doom).forEach { name ->
            val o = view()[card(name, zone = Zone.Battlefield)]!!
            assertTrue(o.obj!!.faceDown, name)
            val c = o.characteristics!!
            assertEquals(5 to 5, c.power to c.toughness, name)
            assertEquals(listOf(CardType.Artifact, CardType.Creature), c.types, name)
            assertTrue(c.subtypes.isEmpty() && c.abilities.isEmpty() && c.name.isNullOrEmpty(), "$name: $c")
        }
    }

    // CR 614.12, 613.1d, 613.1f, 305.6: Alice names the dual land; Bob's loses its land types and abilities and has only the granted mana
    // ability; Alice's own keeps its types (only lands her opponents control)
    @Test
    fun moonStripsTheNamedLandsOfAliceOpponents() = scenario {
        alice.battlefield("Mountain")
        alice.hand(moon)
        alice.battlefield(delta)
        bob.battlefield(delta)
        alice.casts(moon, paying = listOf("Mountain"))
        resolveAll()
        answer(Answer.CardName(delta))
        resolveAll()
        val bobs = view()[card(delta, owner = bob)]!!.characteristics!!
        val alices = view()[card(delta, owner = alice)]!!.characteristics!!
        assertTrue(bobs.subtypes.isEmpty())
        val activated = bobs.abilities.map { it.ability }.filterIsInstance<Ability.Activated>()
        assertEquals(1, activated.size)
        val add = (activated.single().instructions.steps.single() as Step.Do).effect as Effect.AddMana
        assertEquals(ManaKind.Choose(Value.Fixed(1)), add.mana.kind)
        assertEquals(listOf(Subtype("Forest"), Subtype("Island")), alices.subtypes)
    }
}
