package arcanum.engine.sets.iko

import arcanum.api.Keyword
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.mutate.Mutate
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.option
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.alternativeOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** IKO chunk 02: mutate, part 1. */
class IkoChunk02MutateScenariosTest {
    private val reminder = "(If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. " +
        "They mutate into the creature on top plus all abilities from under it.)"
    private val wolf = Cards.invent("Mutate Test Wolf", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val bear = Cards.invent("Mutate Test Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Mutate Test Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val brute = Cards.invent("Mutate Test Brute", "{5}{G}", "Creature — Beast", "", "6/6")
    private val spark = Cards.invent("Mutate Test Spark", "{R}", "Instant", "Mutate Test Spark deals 1 damage to any target.")
    private val beetle = Cards.invent("Mutate Test Beetle", "{3}{G}", "Creature — Insect", "Mutate {G} $reminder\nReach", "1/5")

    private val bloodfiend = Cards.invent("Ravenous Bloodfiend", "{3}{B}", "Creature — Nightmare", """
        Mutate {2}{B} $reminder
        Deathtouch
        Whenever this creature mutates, each opponent loses X life and you gain X life, where X is the number of times this creature has mutated.
    """.trimIndent(), "3/3")
    private val quillcockatoo = Cards.invent("Quillcockatoo", "{3}{R}", "Creature — Bird Beast", """
        Mutate {2}{R} $reminder
        {T}: This creature deals X damage to any target, where X is the number of times this creature has mutated.
    """.trimIndent(), "3/4")
    private val leviathan = Cards.invent("Isleback Leviathan", "{5}{U}{U}", "Creature — Leviathan", """
        Mutate {5}{U} $reminder
        Whenever this creature mutates, tap up to X target creatures, where X is the number of times this creature has mutated. Those creatures don't untap during their controller's next untap step.
    """.trimIndent(), "7/7")
    private val starhorn = Cards.invent("Fortunate Starhorn", "{4}{G}", "Creature — Elk Beast", """
        Mutate {5}{G} $reminder
        Whenever this creature mutates, exile cards from the top of your library until you exile X permanent cards, where X is the number of times this creature has mutated. Put those permanent cards onto the battlefield.
    """.trimIndent(), "6/6")
    private val wishara = Cards.invent("Wishara, Apex of Longing", "{2}{G}{U}{R}", "Legendary Creature — Beast Elemental Dinosaur", """
        Mutate {3}{R/G}{U}{U} $reminder
        Flying, trample
        Whenever this creature mutates, exile cards from the top of your library until you exile a nonland permanent card. Put that card onto the battlefield or into your hand.
    """.trimIndent(), "6/6")
    private val mortharax = Cards.invent("Mortharax, Apex of Endings", "{2}{W}{B}{G}", "Legendary Creature — Cat Nightmare Beast", """
        Mutate {4}{G/W}{B}{B} $reminder
        Deathtouch, lifelink
        Whenever this creature mutates, return any number of target creature cards with total power 10 or less from your graveyard to the battlefield.
    """.trimIndent(), "5/5")
    private val tigon = Cards.invent("Packleader Tigon", "{3}{W}", "Creature — Cat", """
        Mutate {2}{W} $reminder
        Whenever this creature mutates, other creatures you control get +X/+X until end of turn, where X is the number of times this creature has mutated.
    """.trimIndent(), "3/4")
    private val vorrak = Cards.invent("Vorrak, Apex of Ages", "{2}{B}{G}{U}", "Legendary Creature — Nightmare Beast Elemental", """
        Mutate {2}{U/B}{G}{G} $reminder
        Trample
        You may cast this card from your graveyard using its mutate ability.
    """.trimIndent(), "6/6")
    private val murmurer = Cards.invent("Grotto Murmurer", "{4}{B}", "Creature — Nightmare", """
        Mutate {3}{B} $reminder
        Menace (This creature can't be blocked except by two or more creatures.)
        Whenever this creature mutates, each opponent discards a card.
    """.trimIndent(), "4/4")

    private fun Scenario.place(where: String) {
        val d = pending
        assertTrue(d is Decision.ChooseOption, "Expected the on top / under choice, not $d")
        answer(Answer.Option(where))
    }

    /** Casts [name] for its mutate cost onto [onto] and resolves it, merged [where]; its mutate trigger is then on the Stack or targeting. */
    private fun Scenario.mutates(name: String, onto: String, where: String = Mutate.ON_TOP) {
        alice.casts(name, way = alternativeOf(name, Keyword.Mutate.Kind), target = onto)
        allPass()
        place(where)
    }

    // CR 702.140c-d, 731.2: X counts every mutating spell merged with it, this one included: 1, then 2 (three players: each opponent)
    @Test
    fun drainCountsEachMutation() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Forest", "Forest", "Forest", wolf)
        alice.hand(bloodfiend, beetle)
        mutates(bloodfiend, onto = wolf)
        allPass()
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 19
            alice.life shouldBe 21
        }
        mutates(beetle, onto = bloodfiend, where = Mutate.UNDER)
        allPass()
        expect {
            bob.life shouldBe 17
            carol.life shouldBe 17
            alice.life shouldBe 23
        }
    }

    // CR 702.140c, 731.2c, 302.6: merged onto a creature that was already there, it isn't summoning sick; X is 1
    @Test
    fun tapAbilityDealsDamageEqualToMutations() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", wolf)
        alice.hand(quillcockatoo)
        mutates(quillcockatoo, onto = wolf)
        allPass()
        alice.activates(quillcockatoo, target = "bob")
        allPass()
        expect { bob.life shouldBe 19 }
    }

    // CR 601.2c, 702.140d: X = 1 allows one target, not two; the tapped creature stays tapped through its controller's next untap step
    @Test
    fun tapsUpToXTargetCreatures() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", wolf)
        alice.hand(leviathan)
        bob.battlefield(ox, bear)
        mutates(leviathan, onto = wolf)
        assertFails { targets(ox, bear) }
        targets(ox)
        allPass()
        advanceTo(arcanum.api.TurnStep.Upkeep, turn = state.turn.number + 1)
        expect {
            ox.tapped shouldBe true
            bear.tapped shouldBe false
        }
    }

    // CR 701.20, 110.4b: exiled until one permanent card (a land counts); it enters, the instant exiled before it stays in exile
    @Test
    fun exilesUntilXPermanentCards() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", wolf)
        alice.hand(starhorn)
        alice.library(spark, bear, ox)
        mutates(starhorn, onto = wolf)
        allPass()
        expect {
            bear.zone shouldBe Zone.Battlefield
            spark.zone shouldBe Zone.Exile
            ox.zone shouldBe Zone.Library
        }
    }

    // CR 701.20, 608.2d: lands are passed over (exiled); the found nonland permanent card goes where you choose
    @Test
    fun foundCardGoesToHandOrBattlefield() = listOf("hand", "battlefield").forEach { where ->
        scenario {
            alice.battlefield("Forest", "Island", "Island", "Mountain", "Mountain", "Mountain", "Island", wolf)
            alice.hand(wishara)
            alice.library("Forest", bear, ox)
            mutates(wishara, onto = wolf)
            allPass()
            option(where)
            allPass()
            expect {
                bear.zone shouldBe (if (where == "hand") Zone.Hand else Zone.Battlefield)
                alice.exile.size shouldBe 1
                ox.zone shouldBe Zone.Library
            }
        }
    }

    // CR 601.2c, 115.1: the targets' powers may total at most 10: 6 + 3 can be chosen, 6 + 3 + 2 can't
    @Test
    fun returnsCreatureCardsWithTotalPowerTenOrLess() = scenario {
        alice.battlefield("Plains", "Swamp", "Swamp", "Forest", "Forest", "Forest", "Forest", wolf)
        alice.hand(mortharax)
        alice.graveyard(brute, ox, bear)
        mutates(mortharax, onto = wolf)
        assertFails { targets(brute, ox, bear) }
        targets(brute, ox)
        allPass()
        expect {
            brute.zone shouldBe Zone.Battlefield
            ox.zone shouldBe Zone.Battlefield
            bear.zone shouldBe Zone.Graveyard
        }
    }

    // CR 611.2c, 702.140d: the other creatures you control get +1/+1; the merged creature doesn't
    @Test
    fun otherCreaturesGetX() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", wolf, bear)
        alice.hand(tigon)
        mutates(tigon, onto = wolf)
        allPass()
        expect {
            bear.power shouldBe 3
            tigon.power shouldBe 3
        }
    }

    // CR 601.3e, 702.140a: from the graveyard it can be cast only for its mutate cost
    @Test
    fun castsFromGraveyardOnlyByMutating() = scenario {
        alice.battlefield("Island", "Swamp", "Forest", "Forest", "Forest", wolf)
        alice.graveyard(vorrak)
        val ways = Engine.options(state, alice.id).filterIsInstance<Input.Cast>().filter { it.card == card(vorrak) }.map { it.way }
        assertTrue(ways.isNotEmpty(), "Offered a way to cast it from the graveyard")
        assertTrue(ways.all { it.alternative != null }, "Only for its mutate cost: $ways")
        alice.casts(vorrak, way = ways.first(), target = wolf)
        allPass()
        place(Mutate.ON_TOP)
        expect {
            vorrak.power shouldBe 6
            vorrak hasKeyword Keyword.Trample
        }
    }

    // CR 702.140d, 701.9a: three players: each opponent discards a card
    @Test
    fun eachOpponentDiscards() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", wolf)
        alice.hand(murmurer)
        bob.hand(bear)
        carol.hand(ox)
        mutates(murmurer, onto = wolf)
        allPass()
        expect {
            bob.hand.size shouldBe 0
            carol.hand.size shouldBe 0
            bear.zone shouldBe Zone.Graveyard
        }
    }
}
