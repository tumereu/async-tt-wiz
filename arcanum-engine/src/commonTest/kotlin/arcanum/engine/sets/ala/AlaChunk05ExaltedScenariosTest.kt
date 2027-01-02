package arcanum.engine.sets.ala

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ths.fightOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * ALA chunk 05 in play: the invented names carry the oracle text of Akrasan Squire, Guardians of Akrasa, Sigiled Paladin, Angelic Benediction,
 * Battlegrace Angel, Dawnray Archer, Rafiq of the Many and Sighted-Caste Sorcerer. Two attackers, each at another player, are played in
 * M13Chunk04ExaltedScenariosTest.
 */
class AlaChunk05ExaltedScenariosTest {
    private val exalted = "Exalted (Whenever a creature you control attacks alone, that creature gets +1/+1 until end of turn.)"

    private val page = Cards.invent("Sunlit Page", "{W}", "Creature — Human Soldier", exalted, "1/1")
    private val wardens = Cards.invent("Wardens of the Sunfield", "{2}{W}", "Creature — Human Soldier", "Defender (This creature can't attack.)\n$exalted", "0/4")
    private val paladin = Cards.invent("Crestmarked Paladin", "{W}{W}", "Creature — Human Knight", "First strike\n$exalted", "2/2")
    private val benison = Cards.invent("Benison of the Lone Charge", "{3}{W}", "Enchantment",
        "$exalted\nWhenever a creature you control attacks alone, you may tap target creature.")
    private val seraph = Cards.invent("Warblessed Seraph", "{3}{W}{W}", "Creature — Angel",
        "Flying\n$exalted\nWhenever a creature you control attacks alone, it gains lifelink until end of turn.", "4/4")
    private val tariq = Cards.invent("Tariq of the Hundred Banners", "{1}{G}{W}{U}", "Legendary Creature — Human Knight",
        "$exalted\nWhenever a creature you control attacks alone, it gains double strike until end of turn.", "3/3")
    private val archer = Cards.invent("Daybeam Archer", "{2}{U}", "Creature — Human Archer",
        "$exalted\n{W}, {T}: This creature deals 1 damage to target attacking or blocking creature.", "1/1")
    private val sorcerer = Cards.invent("Clearsight Sorcerer", "{1}{W}", "Creature — Human Wizard Sorcerer",
        "$exalted\n{U}: This creature gains shroud until end of turn. (It can't be the target of spells or abilities.)", "1/1")

    private val bear = Cards.invent("Ala05 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Ala05 Ogre", "{2}{R}", "Creature — Ogre", "", "4/4")
    private val ox = Cards.invent("Ala05 Ox", "{1}{W}", "Creature — Ox", "", "1/4")
    private val drummer = Cards.invent("Ala05 Drummer", "{1}{R}", "Creature — Goblin",
        "Whenever this creature attacks, create a 1/1 red Goblin creature token that's tapped and attacking.", "1/1")
    private val walker = Cards.invent("Ala05 Walker", "{2}{W}", "Legendary Planeswalker — Gideon", "[+1]: You gain 1 life.", loyalty = "5")
    private val hex = Cards.invent("Ala05 Hex", "{B}", "Instant", "Destroy target creature.")
    private val spark = Cards.invent("Ala05 Spark", "{R}", "Instant", "Ala05 Spark deals 2 damage to any target.")

    private val loyaltyCounter = CounterKind.Loyalty

    /** The others pass until [player] has priority. */
    private fun Scenario.untilPriority(player: ScenarioPlayer) {
        while (state.priority.holder != player.id) passPriority()
    }

    private fun Scenario.libraries() = players.forEach { it.library("Plains", "Plains", "Plains") }

    // ---- Sunlit Page (Akrasan Squire), Wardens of the Sunfield (Guardians of Akrasa), Crestmarked Paladin (Sigiled Paladin)

    // CR 702.83a, 506.5, 113.2c: the Page attacks a planeswalker alone: its own exalted, the Wardens' and the Paladin's each trigger, not Bob's
    @Test
    fun eachExaltedPermanentHelpsALoneAttackerAtAPlaneswalker() = scenario(players = 3) {
        alice.battlefield(page, wardens, paladin)
        bob.battlefield(paladin)
        carol.battlefield(walker, counters = listOf(loyaltyCounter to 5))
        libraries()
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(page), TargetRef.Object(card(walker))))))
        playOut()
        expect {
            listOf(page.power, page.toughness) shouldBe listOf(4, 4)
            card(paladin, 0).power shouldBe 2
            wardens.power shouldBe 0
        }
        advanceTo(TurnStep.EndOfCombat)
        expect {
            walker.counters(loyaltyCounter) shouldBe 1
            carol.life shouldBe 20
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { page.power shouldBe 1 }
    }

    // CR 702.83b, 506.5, 508.4: a token put onto the battlefield attacking was never declared as an attacker: the Drummer still attacks alone
    @Test
    fun aTokenThatEntersAttackingDoesntEndAttackingAlone() = scenario {
        alice.battlefield(drummer, page)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drummer)
        playOut()
        expect {
            drummer.power shouldBe 2
            card("Goblin Token").power shouldBe 1
        }
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 17 }
    }

    // CR 113.7a: the ability on the Stack doesn't need its source any more
    @Test
    fun exaltedOfACreatureThatDiedStillResolves() = scenario {
        alice.battlefield(bear, page)
        bob.battlefield("Swamp")
        bob.hand(hex)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        alice.passes()
        bob.casts(hex, target = page)
        resolveAll()
        expect {
            alice.graveyard has page
            bear.power shouldBe 3
        }
    }

    // ---- Benison of the Lone Charge (Angelic Benediction)

    // CR 603.5: Alice may tap any creature, the player's she doesn't attack too, or decline as it resolves
    @Test
    fun benisonMayTapACreature() {
        for (taps in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(benison, bear)
            bob.battlefield(ogre)
            carol.battlefield(ox)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(bear, defender = "bob")
            resolveAll()
            assertEquals(setOf(target(bear), target(ogre), target(ox)), decision<Decision.Targets>().options.toSet())
            targets(ogre)
            playOut(may = taps)
            expect {
                bear.power shouldBe 3
                ogre.tapped shouldBe taps
                ox.tapped shouldBe false
            }
        }
    }

    // ---- Warblessed Seraph (Battlegrace Angel)

    // CR 506.5, 702.15b: "it" is the Bear that attacks alone, not the Seraph; the lifelink ends with the turn
    @Test
    fun seraphGivesTheLoneAttackerLifelink() = scenario {
        alice.battlefield(seraph, bear)
        libraries()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        playOut()
        expect {
            bear hasKeyword Keyword.Lifelink.kind
            seraph lacksKeyword Keyword.Lifelink.kind
            seraph.power shouldBe 4
        }
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 17
            alice.life shouldBe 23
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { bear lacksKeyword Keyword.Lifelink.kind }
    }

    // ---- Daybeam Archer (Dawnray Archer)

    // CR 115.1, 506.4, 509.1g: an attacking or a blocking creature, not one that does neither
    @Test
    fun archerShootsOnlyIntoCombat() = scenario {
        alice.battlefield(archer, ox, paladin, "Plains")
        bob.battlefield(ogre, bear)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ogre)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(ox to ogre)
        untilPriority(alice)
        alice.activates(archer)
        assertEquals(setOf(target(ogre), target(ox)), decision<Decision.Targets>().options.toSet())
        targets(ogre)
        playOut()
        expect {
            archer.tapped shouldBe true
            ogre.view.obj?.damage shouldBe 1
        }
    }

    // ---- Tariq of the Hundred Banners (Rafiq of the Many)

    // CR 702.4b, 702.83a: the lone Bear deals 3 twice, and Tariq attacking alone 4 twice
    @Test
    fun tariqGivesTheLoneAttackerDoubleStrike() {
        for ((attacker, left) in listOf(bear to 14, tariq to 12)) scenario(players = 3) {
            alice.battlefield(tariq, bear)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(attacker, defender = "carol")
            playOut()
            fightOut()
            expect {
                carol.life shouldBe left
                bob.life shouldBe 20
            }
        }
    }

    // ---- Clearsight Sorcerer (Sighted-Caste Sorcerer)

    // CR 702.18a, 608.2b: shroud in response takes the target away from Bob's spell; exalted targets nothing and still works
    @Test
    fun sorcerersShroudStopsASpellButNotExalted() = scenario {
        alice.battlefield(sorcerer, "Island")
        bob.battlefield("Mountain")
        bob.hand(spark)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(sorcerer)
        alice.passes()
        bob.casts(spark, target = sorcerer)
        bob.passes()
        alice.activates(sorcerer)
        resolveAll()
        expect {
            bob.graveyard has spark
            alice.battlefield has sorcerer
            listOf(sorcerer.power, sorcerer.toughness) shouldBe listOf(2, 2)
            sorcerer.view.obj?.damage shouldBe 0
        }
    }
}
