package arcanum.engine.sets.mh1

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dgm.ownAlternative
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertTrue

/** MH1 chunk 05a, played: an overloaded exile whose creatures' controllers each search for basic lands (three players), the single-target
 * exile, an overloaded discard that makes the caster discard too, an overloaded type-setting, splice onto instant or sorcery (a creature
 * spell isn't one), haste only for the creature this creature's own exploit ability sacrificed, and a sacrifice-fed self type-setting. */
class Mh1Chunk05aOverloadSpliceScenariosTest {
    private val overload = "(You may cast this spell for its overload cost. If you do, change \"target\" in its text to \"each.\")"
    private fun splice(cost: String) = "Splice onto instant or sorcery $cost (As you cast an instant or sorcery spell, you may reveal this card " +
        "from your hand and pay its splice cost. If you do, add this card's effects to that spell.)"
    private val exploit = "Exploit (When this creature enters, you may sacrifice a creature.)"

    private val gales = Cards.invent("Gales of Forsaking", "{1}{W}", "Sorcery", """
        Exile target creature you don't control. For each creature exiled this way, its controller searches their library for a basic land card. Those players put those cards onto the battlefield tapped, then shuffle.
        Overload {4}{W}{W} $overload
    """.trimIndent())
    private val harrow = Cards.invent("Thought Harrow", "{2}{B}", "Sorcery", """
        Target player discards two cards.
        Overload {1}{B} $overload
    """.trimIndent())
    private val surge = Cards.invent("Wurmform Surge", "{G}", "Sorcery", """
        Until end of turn, target creature you control becomes a green Wurm with base power and toughness 6/4.
        Overload {4}{G}{G} $overload
    """.trimIndent())
    private val dreamlinger = Cards.invent("Dreamlinger", "{1}{U}", "Instant", "Draw a card.\n${splice("{2}{U}")}")
    private val craft = Cards.invent("Golemwright's Craft", "{2}{W}", "Sorcery",
        "Create a 3/3 colorless Phyrexian Golem artifact creature token.\n${splice("{3}{W}")}")
    private val drakeling = Cards.invent("Carrion Drakeling", "{4}{B}", "Creature — Zombie Bird", """
        Flying
        $exploit
        Whenever another creature you control dies, put a +1/+1 counter on this creature. It gains haste until end of turn if it exploited that creature.
    """.trimIndent(), "2/3")
    private val adept = Cards.invent("Emberheart Adept", "{2}{R}", "Creature — Human Shaman",
        "Sacrifice another creature: Until end of turn, this creature becomes a Dragon with base power and toughness 4/4, flying, and haste.", "2/2")
    private val ghoul = Cards.invent("Gravelurch Ghoul", "{B}", "Creature — Zombie", exploit, "1/1")
    private val thrall = Cards.invent("Mirefen Thrall", "{1}", "Creature — Zombie", "", "2/2")
    private val skulker = Cards.invent("Tidepool Skulker", "{1}", "Creature — Fish", "", "1/1")

    /** Overloaded with three players: bob lost two creatures and finds two basic lands, carol one, all tapped; alice's creature stays. */
    // CR 702.96b, 608.2h (each exiled creature's last controller), 101.4, 701.23
    @Test
    fun overloadedGalesLetsEachPlayerSearchPerCreature() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains", skulker)
        alice.hand(gales)
        bob.battlefield(thrall, ghoul)
        bob.library("Plains", "Island", "Swamp")
        carol.battlefield(adept)
        carol.library("Forest", "Mountain")
        alice.casts(gales, way = ownAlternative(gales))
        playOut("Plains", "Island", "Forest")
        expect {
            alice.battlefield has skulker
            bob.exile has thrall
            bob.exile has ghoul
            carol.exile has adept
            bob.battlefield.names.filterNotNull().sorted() shouldBe listOf("Island", "Plains")
            carol.battlefield.names shouldBe listOf("Forest")
            "Island".tapped shouldBe true
            "Forest".tapped shouldBe true
            bob.library.size shouldBe 1
        }
    }

    /** One target: only its controller searches, once. */
    // CR 702.96a, 701.23
    @Test
    fun galesExilesItsTargetAndItsControllerSearches() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains")
        alice.hand(gales)
        bob.battlefield(thrall, ghoul)
        bob.library("Plains", "Island")
        carol.library("Forest")
        alice.casts(gales, target = ghoul)
        playOut("Island")
        expect {
            bob.exile has ghoul
            bob.battlefield.names.filterNotNull().sorted() shouldBe listOf("Island", thrall)
            "Island".tapped shouldBe true
            carol.library.size shouldBe 1
        }
    }

    /** Overloaded: "each player" includes the caster. */
    // CR 702.96b
    @Test
    fun overloadedHarrowMakesEveryPlayerDiscard() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(harrow, "Island", "Forest")
        bob.hand("Plains", "Swamp")
        carol.hand("Mountain", "Forest", "Island")
        alice.casts(harrow, way = ownAlternative(harrow))
        playOut("Mountain", "Island")
        expect {
            alice.hand.size shouldBe 0
            bob.hand.size shouldBe 0
            carol.hand.names shouldBe listOf("Forest")
            alice.graveyard.size shouldBe 3
        }
    }

    /** Overloaded: each creature alice controls is a green Wurm with base 6/4 until end of turn; bob's creature is unchanged. */
    // CR 702.96b, 205.1b, 105.3, 613.4b
    @Test
    fun overloadedSurgeMakesEachCreatureAWurm() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", thrall, skulker)
        alice.hand(surge)
        bob.battlefield(ghoul)
        alice.casts(surge, way = ownAlternative(surge))
        playOut()
        expect {
            thrall.power shouldBe 6
            skulker.toughness shouldBe 4
            skulker.colors shouldBe listOf(Color.Green)
            skulker.subtypes shouldBe listOf(Subtype("Wurm"))
            ghoul.power shouldBe 1
        }
    }

    /** Spliced onto a sorcery: the Golem and the draw; the spliced card stays in hand. */
    // CR 702.47a, b
    @Test
    fun dreamlingerSplicedOntoASorcery() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Island", "Island", "Island")
        alice.hand(craft, dreamlinger)
        alice.library("Swamp")
        perform(Input.Cast(alice.id, card(craft)))
        alice.answers(Answer.YesNo(true))
        playOut()
        expect {
            alice.battlefield has "Phyrexian Golem Token"
            alice.hand.names.filterNotNull().sorted() shouldBe listOf(dreamlinger, "Swamp")
            alice.graveyard has craft
        }
    }

    /** A creature spell isn't an instant or sorcery spell: no splice is offered. */
    // CR 702.47a
    @Test
    fun noSpliceOntoACreatureSpell() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(thrall, dreamlinger)
        perform(Input.Cast(alice.id, card(thrall)))
        assertTrue(pending is Decision.ManaPayment, "no splice question: $pending")
    }

    /** Its own exploit: a +1/+1 counter and haste. */
    // CR 702.110b, 603.10a
    @Test
    fun drakelingExploitingGainsHaste() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", thrall, skulker)
        alice.hand(drakeling)
        alice.casts(drakeling)
        playOut(thrall)
        expect {
            alice.graveyard has thrall
            drakeling.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            drakeling hasKeyword Keyword.Haste.kind
        }
    }

    /** Another creature's exploit, then a sacrifice to the Adept: a counter each time, no haste; the Adept is a 4/4 Dragon with flying and haste. */
    // CR 702.110b (only what this creature exploited), 205.1b, 613.4b
    @Test
    fun drakelingGetsNoHasteFromOtherSacrifices() = scenario {
        alice.battlefield("Swamp", drakeling, adept, thrall, skulker)
        alice.hand(ghoul)
        alice.casts(ghoul)
        playOut(skulker)
        expect {
            alice.graveyard has skulker
            drakeling.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            drakeling lacksKeyword Keyword.Haste.kind
        }
        alice.activates(adept, choosing = listOf(thrall))
        playOut()
        expect {
            drakeling.counters(CounterKind.PowerToughness(1, 1)) shouldBe 2
            drakeling lacksKeyword Keyword.Haste.kind
            adept.power shouldBe 4
            adept.toughness shouldBe 4
            adept.subtypes shouldBe listOf(Subtype("Dragon"))
            adept hasKeyword Keyword.Flying.kind
            adept hasKeyword Keyword.Haste.kind
        }
    }
}
