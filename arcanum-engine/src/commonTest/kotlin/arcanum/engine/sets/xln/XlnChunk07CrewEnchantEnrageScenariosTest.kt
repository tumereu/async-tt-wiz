package arcanum.engine.sets.xln

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * XLN chunk 07 in play: the invented names carry the oracle text of Conqueror's Galleon, Fell Flagship and Bellowing Aegisaur. The chunk's
 * other cards play as wordings other sets already play (the Auras as FDN's, the enrage triggers as RVR's, GRN's, FRA's and M19's "is dealt
 * damage" triggers, the crew-only Vehicles as WAR's) and are parser tests only.
 */
class XlnChunk07CrewEnchantEnrageScenariosTest {
    private val carrack = Cards.inventFaces("Transform",
        face("Marauder's Carrack", "{4}", "Artifact — Vehicle", """
            When this Vehicle attacks, exile it at end of combat, then return it to the battlefield transformed under your control.
            Crew 4 (Tap any number of creatures you control with total power 4 or more: This Vehicle becomes an artifact creature until end of turn.)
        """.trimIndent(), "2/10", null, null),
        face("Marauder's Cove", null, "Land", """
            (Transforms from Marauder's Carrack.)
            {T}: Add {C}.
            {2}, {T}: Draw a card, then discard a card.
            {4}, {T}: Draw a card.
            {6}, {T}: Return target card from your graveyard to your hand.
        """.trimIndent(), null, null, null))
    private val flagship = Cards.invent("Blackwake Flagship", "{3}", "Artifact — Vehicle", """
        Pirates you control get +1/+0.
        Whenever this Vehicle deals combat damage to a player, that player discards a card.
        Crew 3 (Tap any number of creatures you control with total power 3 or more: This Vehicle becomes an artifact creature until end of turn.)
    """, "3/3")
    private val shieldsaur = Cards.invent("Roaring Shieldsaur", "{5}{W}", "Creature — Dinosaur",
        "Enrage — Whenever this creature is dealt damage, put a +1/+1 counter on each other creature you control.", "3/5")

    private val ox = Cards.invent("Xln07 Harbor Ox", "{3}{G}", "Creature — Ox", "", "4/4")
    private val cub = Cards.invent("Xln07 Moss Cub", "{G}", "Creature — Bear", "", "1/1")
    private val corsair = Cards.invent("Xln07 Deck Corsair", "{1}{B}", "Creature — Human Pirate", "", "2/2")
    private val rivalCorsair = Cards.invent("Xln07 Rival Corsair", "{1}{B}", "Creature — Human Pirate", "", "2/2")
    private val emberBear = Cards.invent("Xln07 Ember Bear", "{1}{R}", "Creature — Bear", "", "2/2")
    private val jolt = Cards.invent("Xln07 Searing Jolt", "{R}", "Instant", "Xln07 Searing Jolt deals 2 damage to target creature.")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // ---- Marauder's Carrack // Marauder's Cove (Conqueror's Galleon)

    /** The audit's question: Bob's Carrack, Alice's for now (and hasty, so it can attack this turn), crewed by her Ox, attacks Carol and deals
     * its damage; only as the end of combat step begins is it exiled, and it comes back at once as the land, under Alice's control though Bob
     * owns it. */
    // CR 603.7a, 603.7e (the attack trigger makes the delayed trigger, Alice's), 511.2 (it triggers as the end of combat step begins), 400.7,
    // 712.11a (the exiled card returns as a new object, back face up), 110.2a ("under your control": the delayed trigger's controller, not
    // the card's owner)
    @Test
    fun carrackReturnsAsTheLandUnderItsAttackersControl() = scenario(players = 3) {
        bob.battlefield(carrack)
        alice.battlefield(ox)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(carrack), duration = Duration.Indefinitely)
        effect(alice, Mechanic.GainAbilities(listOf(Keyword.Haste)), on = listOf(carrack), duration = Duration.Indefinitely)
        alice.activates(carrack, ability = 0, choosing = listOf(ox))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(carrack, defender = "carol")
        resolveAll()
        expect { card(carrack).zone shouldBe Zone.Battlefield }
        advanceTo(TurnStep.EndOfCombat)
        expect {
            carol.life shouldBe 18
            card(carrack).types shouldBe listOf(CardType.Artifact, CardType.Creature)
        }
        resolveAll()
        expect {
            card(carrack).zone shouldBe Zone.Battlefield
            card(carrack).controller shouldBe alice.id
            card(carrack).types shouldBe listOf(CardType.Land)
            card(carrack).tapped shouldBe false
            bob.exile.isEmpty()
        }
        assertEquals(1, state.obj(card(carrack))?.face)
        assertEquals(bob.id, state.obj(card(carrack))?.owner)
    }

    // ---- Blackwake Flagship (Fell Flagship)

    /** Alice's Pirate, 3/2 with the Flagship's bonus, crews it alone; the Flagship hits Bob, who discards a card of his choice. Bob's own
     * Pirate gets no bonus, and Carol keeps her hand. */
    // CR 613.4c, 702.122a (the crew cost counts the Pirate's power with the bonus); CR 510.2, 603.2 ("that player" is the one dealt the
    // damage); CR 701.9b (he chooses the card)
    @Test
    fun flagshipsPirateCrewsItAloneAndThePlayerItHitsDiscards() = scenario(players = 3) {
        alice.battlefield(flagship, corsair)
        bob.battlefield(rivalCorsair)
        bob.hand("Island", "Swamp")
        carol.hand("Plains")
        expect {
            corsair.power shouldBe 3
            rivalCorsair.power shouldBe 2
        }
        alice.activates(flagship, ability = 0, choosing = listOf(corsair))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(flagship, defender = "bob")
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        bob.chooses("Swamp")
        resolveAll()
        expect {
            bob.life shouldBe 17
            bob.hand.names shouldBe listOf("Island")
            bob.graveyard has "Swamp"
            carol.hand.size shouldBe 1
            corsair.tapped shouldBe true
        }
    }

    // ---- Roaring Shieldsaur (Bellowing Aegisaur)

    /** Carol's spell deals 2 damage to Alice's Shieldsaur on Carol's turn: each other creature Alice controls gets a counter; the Shieldsaur
     * itself, Bob's creature and Carol's get none. */
    // CR 207.2c (enrage), 603.2c; CR 109.5, 603.3a: "you" is the Shieldsaur's controller, not the controller of the damage's source; CR 122.1a
    @Test
    fun shieldsaurDealtDamageCountersEachOtherCreatureOfItsController() = scenario(players = 3) {
        turn(number = 1, active = carol)
        alice.battlefield(shieldsaur, ox, cub)
        bob.battlefield(rivalCorsair)
        carol.battlefield("Mountain", emberBear)
        carol.hand(jolt)
        carol.casts(jolt, target = shieldsaur)
        resolveAll()
        expect {
            ox.counters(p1p1) shouldBe 1
            cub.counters(p1p1) shouldBe 1
            shieldsaur.counters(p1p1) shouldBe 0
            rivalCorsair.counters(p1p1) shouldBe 0
            emberBear.counters(p1p1) shouldBe 0
            shieldsaur.view.obj?.damage shouldBe 2
        }
    }
}
