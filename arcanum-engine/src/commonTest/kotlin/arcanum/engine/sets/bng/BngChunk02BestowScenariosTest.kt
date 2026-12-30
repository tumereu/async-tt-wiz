package arcanum.engine.sets.bng

import arcanum.api.CardType
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Born of the Gods chunk 02 in play: bestow (CR 702.103). The invented names carry the oracle text of Eidolon of Countless Battles, Everflame
 * Eidolon, Noble Quarry, Chromanticore, Flitterstep Eidolon, Ghostblade Eidolon, Herald of Torment, Spiteful Returned and the five Nyxborn creatures.
 */
class BngChunk02BestowScenariosTest {
    private fun bestower(name: String, cost: String, subtypes: String, pt: String, bestow: String, vararg lines: String): String =
        Cards.invent(name, cost, "Enchantment Creature — $subtypes", (listOf("Bestow $bestow (If you cast this card for its bestow cost, it's an Aura " +
            "spell with enchant creature. It becomes a creature again if it's not attached.)") + lines).joinToString("\n"), pt)

    private val host = bestower("Host of the Laurel Field", "{1}{W}{W}", "Spirit", "0/0", "{2}{W}{W}",
        "This creature and enchanted creature each get +1/+1 for each creature you control and +1/+1 for each Aura you control.")
    private val cinderveil = bestower("Cinderveil Eidolon", "{1}{R}", "Spirit", "1/1", "{2}{R}",
        "{R}: This creature gets +1/+0 until end of turn. If it's an Aura, enchanted creature gets +1/+0 until end of turn instead.",
        "Enchanted creature gets +1/+1.")
    private val unicorn = bestower("Glade Unicorn of Beckoning", "{2}{G}", "Unicorn", "1/1", "{5}{G}",
        "All creatures able to block this creature or enchanted creature do so.",
        "Enchanted creature gets +1/+1.")
    private val manticore = bestower("Quintessence Manticore", "{W}{U}{B}{R}{G}", "Manticore", "4/4", "{2}{W}{U}{B}{R}{G}",
        "Flying, first strike, vigilance, trample, lifelink",
        "Enchanted creature gets +4/+4 and has flying, first strike, vigilance, trample, and lifelink.")
    private val ripplestep = bestower("Ripplestep Shade", "{1}{U}", "Spirit", "1/1", "{5}{U}",
        "This creature can't be blocked.",
        "Enchanted creature gets +1/+1 and can't be blocked.")
    private val twinblade = bestower("Twinblade Shade", "{2}{W}", "Spirit", "1/1", "{5}{W}",
        "Double strike (This creature deals both first-strike and regular combat damage.)",
        "Enchanted creature gets +1/+1 and has double strike.")
    private val herald = bestower("Herald of Anguished Skies", "{1}{B}{B}", "Demon", "3/3", "{3}{B}{B}",
        "Flying",
        "At the beginning of your upkeep, you lose 1 life.",
        "Enchanted creature gets +3/+3 and has flying.")
    private val revenant = bestower("Rancorous Revenant", "{1}{B}", "Zombie", "1/1", "{3}{B}",
        "Whenever this creature or enchanted creature attacks, defending player loses 2 life.",
        "Enchanted creature gets +1/+1.")
    private val gloomshade = bestower("Starforged Gloomshade", "{1}{B}", "Spirit", "2/1", "{4}{B}", "Enchanted creature gets +2/+1.")
    private val reveler = bestower("Starforged Reveler", "{R}", "Satyr", "1/1", "{1}{R}", "Enchanted creature gets +1/+1.")
    private val shieldbearer = bestower("Starforged Shieldbearer", "{W}", "Human Soldier", "1/2", "{2}{W}", "Enchanted creature gets +1/+2.")
    private val tidefolk = bestower("Starforged Tidefolk", "{2}{U}", "Merfolk", "2/3", "{4}{U}", "Enchanted creature gets +2/+3.")
    private val packwolf = bestower("Starforged Packwolf", "{2}{G}", "Wolf", "3/1", "{4}{G}", "Enchanted creature gets +3/+1.")

    private val bear = Cards.invent("Laurel Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Laurel Ox", "{G}", "Creature — Ox", "", "1/1")
    private val stag = Cards.invent("Laurel Stag", "{2}{G}", "Creature — Elk", "", "3/3")
    private val slay = Cards.invent("Laurel Doom", "{B}", "Instant", "Destroy target creature.")
    private val recall = Cards.invent("Laurel Recall", "{U}", "Instant", "Return target permanent to its owner's hand.")

    /** Lands of every basic type for [player], enough for a bestow cost however it is paid and another spell. */
    private fun lands(player: ScenarioPlayer) =
        listOf("Plains" to 2, "Island" to 4, "Swamp" to 6, "Mountain" to 4, "Forest" to 2).forEach { (land, n) -> repeat(n) { player.battlefield(land) } }

    /** Alice casts [name] from her hand for its bestow cost, enchanting [on], and it resolves. */
    private fun Scenario.bestows(name: String, on: String) {
        alice.casts(name, way = alternativeOf(name, Keyword.Bestow.Kind), target = on)
        playOut()
    }

    /** What [player] may declare as blocks: each option as attacker and blocker names. */
    private fun Scenario.blocksOf(player: ScenarioPlayer): List<Set<Pair<String, String>>> {
        fun name(id: arcanum.engine.state.ObjectId) = view()[id]!!.characteristics!!.name!!
        return Engine.options(state, player.id).filterIsInstance<Input.DeclareBlockers>()
            .map { d -> d.blocks.map { name(it.attacker) to name(it.blocker) }.toSet() }
    }

    // CR 611.3a, 611.3c, 613.4c: cast as a creature it counts itself and the bear at once (0/0 printed); attached to nothing, only it gets the bonus
    @Test
    fun hostAsACreatureCountsItself() = scenario {
        lands(alice)
        alice.battlefield(bear)
        alice.hand(host)
        alice.casts(host)
        playOut()
        expect {
            host.power shouldBe 2
            host.toughness shouldBe 2
            bear.power shouldBe 2
        }
    }

    // CR 702.103b: bestowed it's an Aura and no creature, so it counts as an Aura only: two creatures and one Aura
    @Test
    fun hostBestowedCountsCreaturesAndItselfAsAnAura() = scenario {
        lands(alice)
        alice.battlefield(bear, ox)
        alice.hand(host)
        bestows(host, on = bear)
        expect {
            bear.power shouldBe 5
            bear.toughness shouldBe 5
            ox.power shouldBe 1
        }
    }

    // CR 109.5, 303.4e: on an opponent's creature it counts what its own controller has: no creature and one Aura
    @Test
    fun hostOnAnOpponentsCreatureCountsItsControllersPermanents() = scenario(players = 3) {
        lands(alice)
        alice.hand(host)
        bob.battlefield(bear, ox)
        carol.battlefield(stag)
        bestows(host, on = bear)
        expect {
            bear.power shouldBe 3
            bear.toughness shouldBe 3
        }
    }

    // CR 702.103f, 704.5f: the enchanted creature dies, it's a creature again and counts itself: a 1/1 that stays
    @Test
    fun hostStaysAsACreatureWhenTheEnchantedCreatureDies() = scenario {
        lands(alice)
        alice.battlefield(bear)
        alice.hand(host, slay)
        bestows(host, on = bear)
        alice.casts(slay, target = bear)
        playOut()
        expect {
            bear.zone shouldBe Zone.Graveyard
            host.zone shouldBe Zone.Battlefield
            host.power shouldBe 1
            host.toughness shouldBe 1
        }
    }

    // CR 608.2c: no Aura: the creature itself gets +1/+0, each time
    @Test
    fun cinderveilPumpsItselfAsACreature() = scenario {
        alice.battlefield(cinderveil, bear, "Mountain", "Mountain")
        alice.activates(cinderveil)
        playOut()
        alice.activates(cinderveil)
        playOut()
        expect {
            cinderveil.power shouldBe 3
            cinderveil.toughness shouldBe 1
            bear.power shouldBe 2
        }
    }

    // CR 608.2c, 702.103b: an Aura: the enchanted creature gets +1/+0 instead, beside the Aura's own +1/+1
    @Test
    fun cinderveilPumpsTheEnchantedCreatureAsAnAura() = scenario {
        lands(alice)
        alice.battlefield(bear)
        alice.hand(cinderveil)
        bestows(cinderveil, on = bear)
        alice.activates(cinderveil)
        playOut()
        expect {
            bear.power shouldBe 4
            bear.toughness shouldBe 3
        }
    }

    // CR 608.2h, 702.103f: the enchanted creature dies in response: as the ability resolves it's a creature, and gets +1/+0 itself
    @Test
    fun cinderveilIsJudgedAsTheAbilityResolves() = scenario {
        lands(alice)
        alice.battlefield(bear)
        alice.hand(cinderveil, slay)
        bestows(cinderveil, on = bear)
        alice.activates(cinderveil)
        alice.casts(slay, target = bear)
        playOut()
        expect {
            bear.zone shouldBe Zone.Graveyard
            cinderveil.power shouldBe 2
            cinderveil.toughness shouldBe 1
        }
    }

    // CR 113.7a, 608.2h: returned to hand in response, it was last an Aura on the bear: the bear gets +1/+0 (the Aura's +1/+1 is gone)
    @Test
    fun cinderveilGoneBeforeTheAbilityResolvesWasAnAura() = scenario {
        lands(alice)
        alice.battlefield(bear)
        alice.hand(cinderveil, recall)
        bestows(cinderveil, on = bear)
        alice.activates(cinderveil)
        alice.casts(recall, target = cinderveil)
        playOut()
        expect {
            cinderveil.zone shouldBe Zone.Hand
            bear.power shouldBe 3
            bear.toughness shouldBe 2
        }
    }

    // CR 509.1c: attacking as a creature, every creature that can block it does; a tapped one can't
    @Test
    fun unicornIsBlockedByAllAsACreature() = scenario {
        alice.battlefield(unicorn, ox)
        bob.battlefield(bear, stag)
        bob.battlefield(BngCards.tallier, tapped = true)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(unicorn, ox)
        allPass()
        assertEquals(setOf(setOf(unicorn to bear, unicorn to stag)), blocksOf(bob).toSet())
    }

    // CR 509.1c, 702.103b: bestowed, the enchanted creature is the one to block, not the creature attacking beside it
    @Test
    fun unicornBestowedLuresToTheEnchantedCreature() = scenario {
        lands(alice)
        alice.battlefield(ox, stag)
        alice.hand(unicorn)
        bob.battlefield(bear)
        bestows(unicorn, on = ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox, stag)
        allPass()
        assertEquals(setOf(setOf(ox to bear)), blocksOf(bob).toSet())
    }

    // CR 509.1a, 509.1c: on Bob's creature attacking Carol, her creature must block it; Alice isn't attacked, so hers can't
    @Test
    fun unicornOnAnOpponentsCreatureBindsTheDefendingPlayer() = scenario(players = 3) {
        lands(alice)
        alice.battlefield(ox)
        alice.hand(unicorn)
        bob.battlefield(bear)
        bob.library("Island", "Island")
        carol.battlefield(stag)
        bestows(unicorn, on = bear)
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks(bear, defender = "carol")
        allPass()
        assertEquals(setOf(setOf(bear to stag)), blocksOf(carol).toSet())
        assertTrue(blocksOf(alice).all { it.isEmpty() })
    }

    // CR 613.1f, 702.15b, 702.20b: +4/+4 and the five keywords for the enchanted creature; CR 702.103f: afterwards a 4/4 creature with its own
    @Test
    fun manticoreGivesItsKeywordsAndStaysWithThem() = scenario {
        lands(alice)
        alice.battlefield(bear)
        alice.hand(manticore, slay)
        val five = listOf(Keyword.Flying.kind, Keyword.FirstStrike.kind, Keyword.Vigilance.kind, Keyword.Trample.kind, Keyword.Lifelink.kind)
        bestows(manticore, on = bear)
        expect { five.forEach { bear hasKeyword it } }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, defender = "bob")
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 14
            alice.life shouldBe 26
            bear.tapped shouldBe false
        }
        alice.casts(slay, target = bear)
        playOut()
        expect {
            (CardType.Creature in manticore.types) shouldBe true
            manticore.power shouldBe 4
            five.forEach { manticore hasKeyword it }
        }
    }

    // CR 509.1b: as a creature it can't be blocked, the creature attacking beside it can
    @Test
    fun ripplestepCantBeBlockedAsACreature() = scenario {
        alice.battlefield(ripplestep, ox)
        bob.battlefield(bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ripplestep, ox)
        allPass()
        assertEquals(setOf(emptySet(), setOf(ox to bear)), blocksOf(bob).toSet())
    }

    // CR 509.1b, 613.4c: bestowed, the enchanted creature can't be blocked
    @Test
    fun ripplestepBestowedMakesTheCreatureUnblockable() = scenario {
        lands(alice)
        alice.battlefield(stag, ox)
        alice.hand(ripplestep)
        bob.battlefield(bear)
        bestows(ripplestep, on = stag)
        expect { stag.power shouldBe 4 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(stag, ox)
        allPass()
        assertEquals(setOf(emptySet(), setOf(ox to bear)), blocksOf(bob).toSet())
    }

    // CR 702.4a: the enchanted 3/3 deals its damage in both combat damage steps
    @Test
    fun twinbladeGivesDoubleStrike() = scenario {
        lands(alice)
        alice.battlefield(bear)
        alice.hand(twinblade)
        bestows(twinblade, on = bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, defender = "bob")
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 14 }
    }

    // CR 109.5, 503.1a: on Bob's creature the Aura's controller loses the life, in her own upkeep only
    @Test
    fun heraldOnAnOpponentsCreatureCostsItsController() = scenario(players = 3) {
        lands(alice)
        alice.hand(herald)
        bob.battlefield(bear)
        bob.library("Island", "Island")
        carol.library("Island", "Island")
        bestows(herald, on = bear)
        expect {
            bear.power shouldBe 5
            bear hasKeyword Keyword.Flying.kind
        }
        advanceTo(TurnStep.Upkeep, turn = 4)
        playOut()
        expect {
            alice.life shouldBe 19
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // CR 508.5: as a creature, the player it attacks loses 2 life, and no one else
    @Test
    fun revenantAttackingAsACreature() = scenario(players = 3) {
        alice.battlefield(revenant)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(revenant, defender = "carol")
        playOut()
        expect {
            carol.life shouldBe 18
            bob.life shouldBe 20
        }
    }

    // CR 508.5, 702.103b: on Bob's creature, the player that creature attacks loses 2 life: here Alice, the Aura's own controller
    @Test
    fun revenantOnAnOpponentsCreatureThatAttacksYou() = scenario(players = 3) {
        lands(alice)
        alice.hand(revenant)
        bob.battlefield(bear)
        bob.library("Island", "Island")
        bestows(revenant, on = bear)
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks(bear, defender = "alice")
        playOut()
        expect {
            alice.life shouldBe 18
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // CR 702.103b, 702.103f, 613.4c: each gives its bonus as an Aura, and is a creature with its printed power and toughness once the host dies
    @Test
    fun starforgedCreaturesAsAuraAndCreature() {
        val bonuses = listOf(Triple(gloomshade, 2, 1), Triple(reveler, 1, 1), Triple(shieldbearer, 1, 2), Triple(tidefolk, 2, 3), Triple(packwolf, 3, 1))
        for ((name, power, toughness) in bonuses) scenario {
            lands(alice)
            alice.battlefield(bear)
            alice.hand(name, slay)
            bestows(name, on = bear)
            expect {
                bear.power shouldBe 2 + power
                bear.toughness shouldBe 2 + toughness
            }
            alice.casts(slay, target = bear)
            playOut()
            expect {
                bear.zone shouldBe Zone.Graveyard
                name.zone shouldBe Zone.Battlefield
                name.power shouldBe power
                name.toughness shouldBe toughness
            }
        }
    }
}
