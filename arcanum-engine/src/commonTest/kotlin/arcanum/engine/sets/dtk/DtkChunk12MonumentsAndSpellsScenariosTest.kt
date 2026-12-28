package arcanum.engine.sets.dtk

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals

/** DTK chunk 12: what a Monument keeps and loses as a Dragon, a land returning a Dragon or an Ugin, two modes on one planeswalker. */
class DtkChunk12MonumentsAndSpellsScenariosTest {
    private val monument = Cards.invent("Ojuran Monument", "{3}", "Artifact", """
        {T}: Add {W} or {U}.
        {4}{W}{U}: This artifact becomes a 4/4 white and blue Dragon artifact creature with flying until end of turn.
    """)
    private val relic = Cards.invent("Dtk12 Twinform Relic", "{1}", "Artifact — Equipment", """
        {1}: This artifact becomes a 2/2 red Bird artifact creature until end of turn.
        {1}: This artifact becomes a 4/4 white and blue Dragon artifact creature with flying until end of turn.
        Equip {1}
    """)
    private val refuge = Cards.invent("Refuge of the Spirit Wyrm", null, "Land", """
        {T}: Add {C}.
        {T}: Add one mana of any color. Spend this mana only to cast a Dragon creature spell.
        {2}, {T}, Sacrifice this land: Return target Dragon creature card or Ugin planeswalker card from your graveyard to your hand.
    """)
    private val command = Cards.invent("Silumvar's Command", "{3}{U}{B}", "Instant", """
        Choose two —
        • Counter target noncreature spell.
        • Return target permanent to its owner's hand.
        • Target creature gets -3/-3 until end of turn.
        • Destroy target planeswalker.
    """)
    private val dragon = Cards.invent("Dtk12 Dragon", "{5}{R}", "Creature — Dragon", "", "4/4")
    private val bear = Cards.invent("Dtk12 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ugin = Cards.invent("Dtk12 Ugin", "{7}", "Legendary Planeswalker — Ugin", "[+1]: You gain 1 life.", loyalty = "5")
    private val walker = Cards.invent("Dtk12 Wanderer", "{3}", "Legendary Planeswalker — Wanderer", "[+1]: You gain 1 life.", loyalty = "4")

    // CR 205.1b, 613.1d-f
    @Test
    fun theMonumentIsAnArtifactAndADragonForTheTurn() = scenario {
        alice.battlefield(monument, "Plains", "Island", "Island", "Island", "Island", "Island")
        alice.activates(monument, ability = 1)
        playOut()
        expect {
            monument.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            monument.subtypes shouldBe listOf(Subtype("Dragon"))
            monument.colors.toSet() shouldBe setOf(Color.White, Color.Blue)
            monument.power shouldBe 4
            monument hasKeyword Keyword.Flying
        }
    }

    // CR 205.1b: "a Dragon artifact creature" replaces the creature type Bird; the artifact type Equipment stays
    @Test
    fun aNewCreatureTypeReplacesOnlyCreatureTypes() = scenario {
        alice.battlefield(relic, "Island", "Island")
        alice.activates(relic, ability = 0)
        playOut()
        expect { relic.subtypes.toSet() shouldBe setOf(Subtype("Equipment"), Subtype("Bird")) }
        alice.activates(relic, ability = 1)
        playOut()
        expect {
            relic.subtypes.toSet() shouldBe setOf(Subtype("Equipment"), Subtype("Dragon"))
            relic.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            relic.power shouldBe 4
        }
    }

    // CR 109.2, 115.1: a Dragon creature card or an Ugin planeswalker card of its controller's graveyard, no other
    @Test
    fun theRefugeReturnsADragonOrAnUgin() = scenario {
        alice.battlefield(refuge, "Island", "Island")
        alice.graveyard(dragon, bear, ugin, walker)
        alice.activates(refuge, ability = 2)
        assertEquals(setOf(target(dragon), target(ugin)), decision<Decision.Targets>().options.toSet())
        playOut(ugin)
        expect {
            alice.hand has ugin
            alice.graveyard has dragon
            alice.graveyard has refuge
        }
    }

    // CR 601.2c, 608.2c: one planeswalker as the target of both modes: returned first, so there is nothing left to destroy
    @Test
    fun aPlaneswalkerReturnedIsNotDestroyed() = scenario {
        alice.battlefield("Island", "Island", "Island", "Swamp", "Swamp")
        alice.hand(command)
        bob.battlefield(walker, counters = listOf(CounterKind.Loyalty to 4))
        alice.casts(command, modes = listOf(1, 3), targets = listOf(walker, walker))
        playOut()
        expect {
            bob.hand has walker
            bob.graveyard.isEmpty()
        }
    }
}
