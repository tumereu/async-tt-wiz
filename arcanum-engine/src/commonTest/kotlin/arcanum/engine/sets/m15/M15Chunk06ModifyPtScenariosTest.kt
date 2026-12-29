package arcanum.engine.sets.m15

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals

/** M15 chunk 06, played: a bonus while you control a land type, together with the card's own pump, and the lords of each colour that lend a keyword.
 * The cards are invented, with the real cards' oracle text. */
class M15Chunk06ModifyPtScenariosTest {
    private val marshal = Cards.invent("Fearless Canal Marshal", "{1}{W}", "Creature — Human Soldier", """
        This creature gets +1/+1 as long as you control an Island.
        {3}{U}: Tap target creature.
    """.trimIndent(), "2/1")
    private val ape = Cards.invent("Kethrun Ape Chief", "{3}{R}", "Creature — Ape", """
        This creature gets +1/+1 as long as you control a Forest.
        {4}{G}: Target creature gets +2/+2 and gains trample until end of turn.
    """.trimIndent(), "3/3")
    private val sprig = Cards.invent("Dawnblade Sprig", "{G}", "Creature — Elf Warrior", """
        This creature gets +1/+1 as long as you control a Plains.
        {4}{W}: Creatures you control get +1/+1 until end of turn.
    """.trimIndent(), "1/1")

    /** A lord of one colour, the land that pays for it, a creature of its colour, and the keyword it lends for [mana] lands. */
    private class Exemplar(val name: String, val land: String, val mate: String, val keyword: Keyword, val mana: Int = 1)

    private fun exemplar(name: String, cost: String, type: String, color: String, activation: String, keyword: String) =
        Cards.invent(name, cost, "Creature — $type",
            "Other $color creatures you control get +1/+1.\n$activation, {T}: Another target $color creature you control gains $keyword until end of turn.", "2/2")

    private val novice = Cards.invent("Chalkwing Novice", "{W}", "Creature — Human", pt = "1/1")
    private val adept = Cards.invent("Brookside Adept", "{U}", "Creature — Human", pt = "1/1")
    private val thief = Cards.invent("Tombyard Thief", "{B}", "Creature — Human", pt = "1/1")
    private val runner = Cards.invent("Kilnyard Runner", "{R}", "Creature — Human", pt = "1/1")
    private val hedgehog = Cards.invent("Burrowing Hedgehog", "{G}", "Creature — Hedgehog", pt = "1/1")
    private val mates = listOf(novice, adept, thief, runner, hedgehog)

    private val scorn = Exemplar(exemplar("Exemplar of Burning Scorn", "{3}{R}", "Human Warrior", "red", "{R}", "haste"), "Mountain", runner, Keyword.Haste)
    private val exemplars = listOf(
        Exemplar(exemplar("Exemplar of First Light", "{3}{W}", "Human Soldier", "white", "{W}", "vigilance"), "Plains", novice, Keyword.Vigilance),
        Exemplar(exemplar("Exemplar of Drifting Fogs", "{3}{U}", "Human Wizard", "blue", "{U}", "flying"), "Island", adept, Keyword.Flying),
        Exemplar(exemplar("Exemplar of Broken Tombs", "{3}{B}", "Skeleton Warrior", "black", "{2}{B}", "deathtouch"), "Swamp", thief, Keyword.Deathtouch, mana = 3),
        scorn,
        Exemplar(exemplar("Exemplar of Endless Groves", "{3}{G}", "Human Druid", "green", "{G}", "trample"), "Forest", hedgehog, Keyword.Trample),
    )

    private val causeway = Cards.invent("Drowned Causeway", null, "Land — Island Swamp")
    private val collapse = Cards.invent("Ground Collapse", "{0}", "Sorcery", "Destroy target land.")
    private val spark = Cards.invent("Pinprick Spark", "{0}", "Instant", "Pinprick Spark deals 1 damage to any target.")

    private fun Scenario.libraries(cards: Int = 8) = players.forEach { it.library(*Array(cards) { "Swamp" }) }
    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    // CR 611.3a, 205.3i: any land with the type counts, but only your own; 704.5g: once it's gone, damage already marked is lethal
    @Test
    fun theMarshalNeedsAnIslandOfYourOwn() = scenario {
        alice.battlefield(marshal)
        alice.hand(causeway, spark, collapse)
        bob.battlefield("Island")
        expect { marshal.power shouldBe 2 }
        alice.plays(causeway)
        expect {
            marshal.power shouldBe 3
            marshal.toughness shouldBe 2
        }
        alice.casts(spark, target = marshal)
        resolveAll()
        expect { marshal.zone shouldBe Zone.Battlefield }
        alice.casts(collapse, target = causeway)
        resolveAll()
        expect { marshal.zone shouldBe Zone.Graveyard }
    }

    // CR 613.4c: its static bonus and its own pump add up; 702.19b: what is more than lethal to the blocker goes to the player
    @Test
    fun theApeTramplesWithBothBonuses() = scenario {
        libraries()
        alice.battlefield(*lands("Forest", 5), ape)
        bob.battlefield(hedgehog)
        alice.activates(ape, target = ape)
        resolveAll()
        expect {
            ape.power shouldBe 6
            ape.toughness shouldBe 6
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ape)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(hedgehog to ape)
        while (pending == null && state.turn.step != TurnStep.CombatDamage) passPriority()
        if (pending is Decision.Divide) divideAsSuggested()
        expect {
            bob.graveyard has hedgehog
            bob.life shouldBe 15
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            ape.power shouldBe 4
            ape lacksKeyword Keyword.Trample.kind
        }
    }

    // CR 613.4c, 611.2c: the Sprig is among the creatures it pumps, on top of its own bonus; an opponent's creature isn't
    @Test
    fun theSprigGrowsTwice() = scenario {
        alice.battlefield(*lands("Plains", 5), sprig, novice)
        bob.battlefield(hedgehog)
        expect { sprig.power shouldBe 2 }
        alice.activates(sprig)
        resolveAll()
        expect {
            sprig.power shouldBe 3
            sprig.toughness shouldBe 3
            novice.power shouldBe 2
            hedgehog.power shouldBe 1
        }
    }

    // CR 613.4c, 105.2, 115.1: only your other creatures of the colour, for the bonus and for the target alike; the keyword ends with the turn
    @Test
    fun eachExemplarHelpsItsOwnColor() = exemplars.forEach { lord ->
        scenario {
            libraries()
            alice.battlefield(*lands(lord.land, lord.mana), lord.name, *mates.toTypedArray())
            bob.battlefield(lord.mate)
            expect {
                mates.map { card(it).power } shouldBe mates.map { if (it == lord.mate) 2 else 1 }
                card(lord.mate).toughness shouldBe 2
                card(lord.mate, 1).power shouldBe 1
                lord.name.power shouldBe 2
            }
            alice.activates(lord.name)
            assertEquals(listOf(card(lord.mate, 0)), decision<Decision.Targets>().options.map { (it as arcanum.engine.state.TargetRef.Object).id }, lord.name)
            playOut(lord.mate)
            expect {
                lord.name.tapped shouldBe true
                card(lord.mate) hasKeyword lord.keyword.kind
                card(lord.mate, 1) lacksKeyword lord.keyword.kind
            }
            advanceTo(TurnStep.Upkeep, turn = 2)
            expect {
                card(lord.mate) lacksKeyword lord.keyword.kind
                card(lord.mate).power shouldBe 2
            }
        }
    }

    // CR 702.10b, 602.5a: the red creature that came this turn attacks at once, with the lord's bonus
    @Test
    fun theRedExemplarSendsANewcomerToAttack() = scenario {
        libraries()
        alice.battlefield("Mountain", scorn.name)
        alice.battlefield(runner, sick = true)
        alice.activates(scorn.name, target = runner)
        resolveAll()
        hits(runner)
        expect { bob.life shouldBe 18 }
    }
}
