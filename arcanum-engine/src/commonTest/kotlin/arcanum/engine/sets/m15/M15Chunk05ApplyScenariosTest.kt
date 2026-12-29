package arcanum.engine.sets.m15

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/** M15 chunk 05, played: an emblem that leaves 1 of each source's damage, hexproof lost for a turn, permanents protected from the graveyard, a blocked
 * creature that stays tapped, and pumps whose colour, timing or cost no earlier scenario plays. The cards are invented, with the real cards' oracle text. */
class M15Chunk05ApplyScenariosTest {
    private val orveth = Cards.invent("Orveth, Pride of Dawn", "{3}{W}", "Legendary Planeswalker — Ajani", """
        [+1]: Until end of turn, up to one target creature gets +1/+1 and gains first strike, vigilance, and lifelink.
        [−2]: Put a +1/+1 counter on each creature you control and a loyalty counter on each other planeswalker you control.
        [−7]: You get an emblem with "If a source would deal damage to you or a planeswalker you control, prevent all but 1 of that damage."
    """.trimIndent(), loyalty = "4")
    private val drinker = Cards.invent("Carnage Drinker", "{1}{R}", "Creature — Human Berserker",
        "Whenever a creature an opponent controls dies, this creature gets +2/+0 and gains first strike and haste until end of turn.", "2/1")
    private val gloom = Cards.invent("Sallow Gloom", "{2}{B}", "Sorcery", "Nonblack creatures get -1/-1 until end of turn.")
    private val trick = Cards.invent("Woodwalker's Trick", "{G}", "Instant",
        "Target creature you control gets +1/+1 and gains hexproof until end of turn.")
    private val acolyte = Cards.invent("Unselfish Acolyte", "{W}", "Creature — Human Cleric",
        "{1}{W}, Sacrifice this creature: Creatures you control get +1/+1 until end of turn.", "1/1")
    private val bloodlord = Cards.invent("Duskmantle Bloodlord", "{4}{B}", "Creature — Vampire",
        "Pay 2 life: This creature gains flying until end of turn.", "4/3")
    private val hive = Cards.invent("Avatar of the Gilded Hive", "{6}", "Artifact Creature — Phyrexian Avatar", """
        Trample
        {5}: Permanents you control gain indestructible until end of turn.
        {5}, Exile this card from your graveyard: Permanents you control gain indestructible until end of turn.
    """.trimIndent(), "6/6")
    private val pantheon = Cards.invent("Avatar of the Sunlit Pantheon", "{4}{W}{W}", "Creature — Avatar", """
        Vigilance
        {4}{W}{W}: Creatures you control get +2/+2 and gain first strike and lifelink until end of turn.
        {4}{W}{W}, Exile this card from your graveyard: Creatures you control get +2/+2 and gain first strike and lifelink until end of turn.
    """.trimIndent(), "6/6")
    private val bargain = Cards.invent("Festering Bargain", "{B}", "Instant", "Target creature gets -3/-3 until end of turn. You lose 3 life.")
    private val rampart = Cards.invent("Rimeglass Rampart", "{1}{U}{U}", "Creature — Wall", """
        Defender
        Whenever this creature blocks a creature, that creature doesn't untap during its controller's next untap step.
    """.trimIndent(), "0/7")
    private val throatcutter = Cards.invent("Veiled Throatcutter", "{2}{B}", "Creature — Human Assassin", """
        Hexproof
        {3}{B}: Until end of turn, this creature loses hexproof and gains first strike and deathtouch.
    """.trimIndent(), "2/1")

    private val cub = Cards.invent("Briarback Cub", "{1}{G}", "Creature — Bear", pt = "2/2")
    private val brute = Cards.invent("Quarrystone Brute", "{1}{R}", "Creature — Ogre", pt = "3/2")
    private val ox = Cards.invent("Hollowmarsh Ox", "{4}{G}", "Creature — Ox", pt = "4/4")
    private val rat = Cards.invent("Gutterline Rat", "{B}", "Creature — Rat", pt = "1/1")
    private val imp = Cards.invent("Rotvine Imp", "{B}{G}", "Creature — Imp", pt = "1/1")
    private val windup = Cards.invent("Tin Windup", "{1}", "Artifact Creature — Construct", pt = "1/1")
    private val mouse = Cards.invent("Fernhollow Mouse", "{G}", "Creature — Mouse", pt = "1/1")
    private val paperweight = Cards.invent("Cogged Paperweight", "{1}", "Artifact")
    private val slay = Cards.invent("Quiet Termination", "{0}", "Instant", "Destroy target creature.")
    private val unmaking = Cards.invent("Grand Unmaking", "{0}", "Sorcery", "Destroy all artifacts, creatures, and enchantments.")
    private val forfeit = Cards.invent("Shared Forfeit", "{0}", "Sorcery", "Each opponent sacrifices a creature of their choice.")
    private val retort = Cards.invent("Flaring Retort", "{0}", "Instant", "Flaring Retort deals 3 damage to any target.")

    private fun Scenario.libraries(cards: Int = 8) = players.forEach { it.library(*Array(cards) { "Swamp" }) }
    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    // CR 613.4c, 702.7b, 702.20b, 702.15b: all of it at once, and only until end of turn
    @Test
    fun orvethArmsOneAttacker() = scenario {
        libraries()
        alice.battlefield(orveth, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield(cub)
        alice.activates(orveth, ability = 0, target = cub)
        resolveAll()
        hits(cub)
        expect {
            orveth.counters(CounterKind.Loyalty) shouldBe 5
            cub hasKeyword Keyword.FirstStrike.kind
            cub.tapped shouldBe false
            bob.life shouldBe 17
            alice.life shouldBe 23
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            cub.power shouldBe 2
            listOf(Keyword.FirstStrike, Keyword.Vigilance, Keyword.Lifelink).forEach { cub lacksKeyword it.kind }
        }
    }

    // CR 615.1a, 114.4: 1 of each source's damage is dealt, to its owner and her planeswalkers; not to her creatures, nor to another player
    @Test
    fun orvethsEmblemLeavesOneDamageOfEachSource() = scenario(players = 3) {
        libraries()
        alice.battlefield(orveth, counters = listOf(CounterKind.Loyalty to 9))
        alice.battlefield(mouse)
        bob.battlefield(cub, brute, ox)
        bob.hand(retort, retort, retort)
        alice.activates(orveth, ability = 2)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        perform(Input.DeclareAttackers(bob.id, listOf(Attack(card(cub), TargetRef.Player(alice.id)), Attack(card(brute), TargetRef.Player(alice.id)),
            Attack(card(ox), TargetRef.Object(card(orveth))))))
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.life shouldBe 18
            orveth.counters(CounterKind.Loyalty) shouldBe 1
        }
        bob.casts(retort, target = "alice")
        resolveAll()
        bob.casts(retort, target = "carol")
        resolveAll()
        bob.casts(retort, target = mouse)
        resolveAll()
        expect {
            alice.life shouldBe 17
            carol.life shouldBe 17
            alice.graveyard has mouse
        }
    }

    // CR 603.2c: once for each creature that dies, any opponent's but not your own; 702.10b: haste lets it attack at once
    @Test
    fun theDrinkerGrowsWithEachOpponentsDeath() = scenario(players = 3) {
        libraries()
        alice.battlefield(drinker, sick = true)
        alice.battlefield(mouse)
        alice.hand(slay, forfeit)
        bob.battlefield(cub)
        carol.battlefield(brute)
        alice.casts(slay, target = mouse)
        resolveAll()
        expect {
            drinker.power shouldBe 2
            drinker lacksKeyword Keyword.Haste.kind
        }
        alice.casts(forfeit)
        resolveAll()
        expect {
            drinker.power shouldBe 6
            drinker.toughness shouldBe 1
            drinker hasKeyword Keyword.FirstStrike.kind
        }
        hits(drinker)
        expect { bob.life shouldBe 14 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            drinker.power shouldBe 2
            drinker lacksKeyword Keyword.Haste.kind
        }
    }

    // CR 105.2: a black and green creature is black, a colourless one isn't; whoever controls them
    @Test
    fun theGloomSparesEveryBlackCreature() = scenario {
        alice.battlefield(*lands("Swamp", 3), mouse, rat)
        alice.hand(gloom)
        bob.battlefield(imp, windup, cub)
        alice.casts(gloom)
        resolveAll()
        expect {
            alice.graveyard has mouse
            bob.graveyard has windup
            rat.toughness shouldBe 1
            imp.toughness shouldBe 1
            cub.toughness shouldBe 1
        }
    }

    // CR 702.11b, 608.2b: with its only target illegal, nothing of the spell happens, so no life is lost either; its own controller may target it still
    @Test
    fun theTrickUndoesTheWholeBargain() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(bargain, bargain)
        bob.battlefield(cub, brute, "Forest", "Forest")
        bob.hand(trick, trick)
        alice.casts(bargain, target = cub)
        alice.passes()
        bob.casts(trick, target = cub)
        resolveAll()
        expect {
            cub.power shouldBe 3
            cub hasKeyword Keyword.Hexproof.kind
            alice.life shouldBe 20
        }
        alice.passes()
        bob.casts(trick, target = cub)
        resolveAll()
        expect { cub.power shouldBe 4 }
        alice.casts(bargain, target = brute)
        resolveAll()
        expect {
            bob.graveyard has brute
            alice.life shouldBe 17
        }
    }

    // CR 602.2b: it's gone before the ability resolves; 611.2c: a creature that enters later isn't affected
    @Test
    fun theAcolyteDiesForTheOthers() = scenario {
        alice.battlefield("Plains", "Plains", "Forest", "Forest", acolyte, mouse)
        alice.hand(cub)
        bob.battlefield(rat)
        alice.activates(acolyte)
        expect { acolyte.zone shouldBe Zone.Graveyard }
        resolveAll()
        alice.casts(cub)
        resolveAll()
        expect {
            mouse.power shouldBe 2
            mouse.toughness shouldBe 2
            rat.power shouldBe 1
            cub.power shouldBe 2
        }
    }

    // CR 119.4: life can be paid only by a player who has that much; 702.9b
    @Test
    fun theBloodlordPaysLifeToFly() = scenario {
        libraries()
        alice.life = 3
        alice.battlefield(bloodlord)
        bob.battlefield(cub)
        assertEquals(listOf<String?>(bloodlord), activatable())
        alice.activates(bloodlord)
        resolveAll()
        assertEquals(emptyList(), activatable())
        expect {
            alice.life shouldBe 1
            bloodlord hasKeyword Keyword.Flying.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bloodlord)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(cub to bloodlord) }
    }

    // CR 113.6m: the exiling ability works only in the graveyard, the other only on the battlefield; 702.12b, 611.2c
    @Test
    fun theHiveProtectsPermanentsFromTheGraveyard() = scenario {
        alice.battlefield(*lands("Forest", 10), hive, paperweight, mouse)
        alice.hand(slay, unmaking)
        bob.battlefield(windup)
        assertEquals(1, activatable().count { it == hive })
        alice.casts(slay, target = hive)
        resolveAll()
        assertEquals(1, activatable().count { it == hive })
        alice.activates(hive, ability = 1)
        expect { hive.zone shouldBe Zone.Exile }
        resolveAll()
        alice.casts(unmaking)
        resolveAll()
        expect {
            paperweight.zone shouldBe Zone.Battlefield
            mouse.zone shouldBe Zone.Battlefield
            bob.graveyard has windup
        }
    }

    // CR 702.12b: from the battlefield it protects itself as well
    @Test
    fun theHiveProtectsItselfToo() = scenario {
        alice.battlefield(*lands("Forest", 5), hive, paperweight)
        alice.hand(unmaking)
        alice.activates(hive, ability = 0)
        resolveAll()
        alice.casts(unmaking)
        resolveAll()
        expect {
            hive.zone shouldBe Zone.Battlefield
            paperweight.zone shouldBe Zone.Battlefield
        }
    }

    // CR 113.6m, 702.7b (the blocker dies before it deals damage), 702.15b (each lifelinker's damage)
    @Test
    fun thePantheonArmsAnAttackFromTheGraveyard() = scenario {
        libraries()
        alice.battlefield(*lands("Plains", 6), cub, mouse)
        alice.graveyard(pantheon)
        bob.battlefield(ox)
        alice.activates(pantheon, ability = 1)
        resolveAll()
        expect {
            pantheon.zone shouldBe Zone.Exile
            ox.power shouldBe 4
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cub, mouse)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ox to cub)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.graveyard has ox
            cub.view.obj?.damage shouldBe 0
            bob.life shouldBe 17
            alice.life shouldBe 27
        }
    }

    // CR 509.3b, 502.3, 611.2a: the blocked creature misses its own controller's next untap step only, even once the Wall is gone
    @Test
    fun theRampartKeepsWhatItBlockedTapped() = scenario(players = 3) {
        libraries()
        alice.battlefield(rampart)
        bob.battlefield(cub, brute)
        bob.hand(slay)
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks(cub, brute, defender = "alice")
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(rampart to cub)
        resolveAll()
        advanceTo(TurnStep.PostcombatMain)
        bob.casts(slay, target = rampart)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect { cub.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 5)
        expect {
            cub.tapped shouldBe true
            brute.tapped shouldBe false
        }
        advanceTo(TurnStep.Upkeep, turn = 8)
        expect { cub.tapped shouldBe false }
    }

    // CR 613.1f, 702.7b, 702.2b: it kills a bigger blocker first; hexproof is back the next turn
    @Test
    fun theThroatcutterStrikesFirstAndHidesAgain() = scenario {
        libraries()
        alice.battlefield(*lands("Swamp", 4), throatcutter)
        bob.battlefield(ox)
        bob.hand(slay)
        alice.activates(throatcutter)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(throatcutter)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ox to throatcutter)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.graveyard has ox
            throatcutter.zone shouldBe Zone.Battlefield
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect {
            throatcutter hasKeyword Keyword.Hexproof.kind
            throatcutter lacksKeyword Keyword.FirstStrike.kind
            throatcutter lacksKeyword Keyword.Deathtouch.kind
        }
        assertFails { bob.casts(slay, target = throatcutter) }
    }

    // CR 702.11b: without hexproof an opponent may target it for the rest of the turn
    @Test
    fun theThroatcutterCanBeTargetedOnceItStrikes() = scenario {
        alice.battlefield(*lands("Swamp", 4), throatcutter)
        bob.hand(slay)
        alice.activates(throatcutter)
        resolveAll()
        alice.passes()
        bob.casts(slay, target = throatcutter)
        resolveAll()
        expect { alice.graveyard has throatcutter }
    }
}
