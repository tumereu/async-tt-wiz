package arcanum.engine.sets.avr

import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.bng.attacksToBlocks
import arcanum.engine.sets.bng.pairsOf
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.soulbond.Soulbond
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Avacyn Restored chunk 05, played: soulbond (CR 702.95): who is asked and when, two creatures with soulbond, what ends a pair and what doesn't, and the
 * keywords and abilities a pair has. The cards are invented, with the set's oracle wording. Pairing as either enters, declining, a partner that dies,
 * phases out or is stolen, and "each of those creatures gets +2/+2" are in `SoulbondTest` and `ReauditCr35ScenariosTest`.
 */
class AvrChunk05SoulbondScenariosTest {
    private val soulbondLine = "Soulbond (You may pair this creature with another unpaired creature when either enters. They remain paired for as long as you control both of them.)"

    private val navigator = Cards.invent("Rimegate Navigator", "{4}{U}{U}", "Creature — Spirit", """
        $soulbondLine
        As long as Rimegate Navigator is paired with another creature, each of those creatures has "{1}{U}: Exile this creature, then return it to the battlefield under your control."
    """, "5/5")
    private val escort = Cards.invent("Gravewatch Escort", "{G}", "Creature — Human Cleric", """
        $soulbondLine
        As long as this creature is paired with another creature, both creatures have protection from Zombies.
    """, "1/1")
    private val familiar = Cards.invent("Brindlepaw Familiar", "{3}{G}", "Creature — Bear", """
        $soulbondLine
        As long as this creature is paired with another creature, each of those creatures gets +2/+2.
    """, "2/2")
    private val shieldmate = Cards.invent("Moorhaven Shieldmate", "{3}{U}", "Creature — Human Soldier", """
        $soulbondLine
        As long as this creature is paired with another creature, both creatures have hexproof. (They can't be the targets of spells or abilities your opponents control.)
    """, "2/3")
    private val alchemist = Cards.invent("Coilspark Alchemist", "{2}{U}", "Creature — Human Wizard", """
        $soulbondLine
        As long as this creature is paired with another creature, each of those creatures has "{2}{U}: Untap this creature."
    """, "1/4")
    private val trappers = Cards.invent("Gloomwood Trappers", "{4}{G}", "Creature — Human Warrior", """
        $soulbondLine
        As long as this creature is paired with another creature, both creatures have reach.
    """, "3/5")
    private val lancer = Cards.invent("Ashmouth Gate Lancer", "{2}{R}", "Creature — Human Knight", """
        $soulbondLine
        As long as this creature is paired with another creature, both creatures have first strike.
    """, "2/2")
    private val mauler = Cards.invent("Flashfire Mauler", "{1}{R}", "Creature — Human Berserker", """
        $soulbondLine
        As long as this creature is paired with another creature, both creatures have haste.
    """, "2/1")
    private val pilgrim = Cards.invent("Roadside Pilgrim", "{1}{W}", "Creature — Human Cleric", """
        $soulbondLine
        As long as this creature is paired with another creature, both creatures have lifelink.
    """, "2/1")
    private val peddler = Cards.invent("Mothdusk Peddler", "{1}{G}", "Creature — Human Druid", """
        $soulbondLine
        As long as this creature is paired with another creature, both creatures have deathtouch.
    """, "1/1")
    private val wurm = Cards.invent("Canopy-Breaker Wurm", "{4}{G}{G}", "Creature — Wurm", """
        $soulbondLine
        As long as this creature is paired with another creature, both creatures have trample.
    """, "6/4")
    private val paladin = Cards.invent("Gleamblade Paladin", "{1}{W}{W}", "Creature — Human Knight", """
        $soulbondLine
        As long as this creature is paired with another creature, both creatures have double strike.
    """, "2/2")
    private val gateguards = Cards.invent("Lychgate Gateguards", "{4}{W}", "Creature — Spirit Soldier", """
        $soulbondLine
        As long as this creature is paired with another creature, both creatures have vigilance.
    """, "2/5")
    private val flintwright = Cards.invent("Flintwright", "{R}", "Creature — Human Shaman", """
        $soulbondLine
        As long as Flintwright is paired with another creature, each of those creatures has "{R}: This creature gets +1/+0 until end of turn."
    """, "1/1")
    private val lookout = Cards.invent("Twinned Lookout", "{2}{U}", "Creature — Human Scout", """
        $soulbondLine
        As long as Twinned Lookout is paired with another creature, each of those creatures has "Whenever this creature deals damage to an opponent, draw a card."
    """, "2/1")
    private val forcemage = Cards.invent("Steadfast Forcemage", "{2}{G}", "Creature — Human Shaman", """
        $soulbondLine
        As long as this creature is paired with another creature, each of those creatures gets +1/+1.
    """, "2/2")
    private val argentheart = Cards.invent("Wolfen Argentheart", "{3}{G}{G}", "Creature — Wolf Warrior", """
        $soulbondLine
        As long as this creature is paired with another creature, each of those creatures gets +4/+4.
    """, "4/4")

    private val ox = Cards.invent("Hillside Ox A05", "{2}{G}", "Creature — Ox", "", "3/3")
    private val cub = Cards.invent("Hillside Cub A05", "{G}", "Creature — Bear", "", "1/1")
    private val elk = Cards.invent("Hillside Elk A05", "{1}{G}", "Creature — Elk", "", "2/2")
    private val brute = Cards.invent("Hillside Brute A05", "{3}{G}", "Creature — Giant", "", "5/5")
    private val hawk = Cards.invent("Hillside Hawk A05", "{1}{W}", "Creature — Bird", "Flying", "2/2")
    private val sentinel = Cards.invent("Gate Sentinel A05", "{1}{W}", "Creature — Human Soldier", "First strike", "3/1")
    private val shambler = Cards.invent("Graveborn Shambler A05", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val imp = Cards.invent("Dooryard Imp A05", "{1}{R}", "Creature — Imp", "{0}: This creature deals 1 damage to any target.", "1/1")

    private val reckoning = Cards.invent("Twilight Reckoning A05", "{B}", "Instant", "Destroy target creature.")
    private val loyalty = Cards.invent("Borrowed Loyalty A05", "{2}{R}", "Sorcery", "Gain control of target creature until end of turn.")
    private val uprising = Cards.invent("Banner of Uprising A05", "{5}{R}{R}{R}", "Sorcery",
        "Gain control of all creatures until end of turn. Untap them. They gain haste until end of turn.")
    private val waking = Cards.invent("Waking Hollow A05", "{G}", "Instant", "Target land you control becomes a 4/4 Elemental creature until end of turn. It's still a land.")
    private val hush = Cards.invent("Sullen Hush A05", "{U}", "Instant", "Target creature loses all abilities until end of turn.")
    private val ember = Cards.invent("Measured Ember A05", "{1}{R}", "Instant", "Measured Ember A05 deals 4 damage to target creature.")
    private val gilding = Cards.invent("Gilding Touch A05", "{3}{U}", "Instant",
        "Target creature becomes a Treasure artifact with \"{T}, Sacrifice this artifact: Add one mana of any color\" and loses all other card types and abilities.")
    private val rising = Cards.invent("Communal Rising A05", "{4}{B}{B}", "Sorcery", "Return all creature cards from your graveyard to the battlefield.")

    private fun Scenario.libraries() = players.forEach { it.library(*Array(6) { "Island" }) }

    private fun Scenario.partnerOf(name: String): String? = Soulbond.partner(state, card(name, zone = Zone.Battlefield))?.let { nameOf(state.objOrThrow(it)) }

    private fun Scenario.assertPaired(a: String, b: String) {
        assertEquals(b, partnerOf(a))
        assertEquals(a, partnerOf(b))
    }

    private fun Scenario.assertUnpaired(vararg names: String) = names.forEach { assertNull(partnerOf(it), "$it is unpaired") }

    /** Nothing is asked and the Stack is empty. */
    private fun Scenario.assertQuiet() {
        assertNull(pending)
        assertTrue(state.stack.isEmpty(), "the Stack is empty")
    }

    /** [name] enters under Alice's control from her hand and is paired with [partner]. */
    private fun Scenario.pairs(name: String, partner: String) {
        alice.castsWithoutCosts(name)
        playOut(partner)
        assertPaired(name, partner)
    }

    private fun Scenario.casts(spell: String, target: String, by: ScenarioPlayer = alice) {
        by.castsWithoutCosts(spell, target = target)
        resolveAll()
    }

    /** Alice has [soulbound] on the battlefield, paired with the Ox as that enters, [others] in hand and a library. */
    private fun pairedWithOx(soulbound: String, vararg others: String, players: Int = 2, before: Scenario.() -> Unit = {}, block: Scenario.() -> Unit) =
        scenario(players = players) {
            libraries()
            alice.battlefield(soulbound)
            alice.hand(ox, *others)
            before()
            pairs(ox, soulbound)
            block()
        }

    // ---- Pairing

    // CR 702.95a, d: as it enters its controller chooses among their own unpaired creatures; paired ones and opponents' aren't offered
    @Test
    fun thePartnerIsChosenAmongYourUnpairedCreatures() = scenario(players = 3) {
        alice.battlefield(familiar, elk)
        bob.battlefield(brute)
        carol.battlefield(hawk)
        alice.hand(cub, ox, lancer)
        pairs(cub, familiar)
        alice.castsWithoutCosts(ox)
        resolveAll()
        assertQuiet()
        alice.castsWithoutCosts(lancer)
        resolveAll()
        assertEquals(alice.id, decision<Decision.May>().player)
        answer(Answer.YesNo(true))
        assertEquals(setOf<String?>(elk, ox), decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }.toSet())
        alice.chooses(elk)
        resolveAll()
        assertQuiet()
        assertPaired(lancer, elk)
        assertPaired(familiar, cub)
        assertUnpaired(ox)
    }

    // CR 702.95a: declined, it may still be paired with a creature that enters later; an opponent's creature entering doesn't trigger it
    @Test
    fun declinedItAsksAgainForYourNextCreatureOnly() = scenario(players = 3) {
        alice.battlefield(ox)
        alice.hand(familiar, cub)
        bob.hand(brute)
        carol.hand(hawk)
        alice.castsWithoutCosts(familiar)
        playOut(may = false)
        assertUnpaired(familiar, ox)
        bob.castsWithoutCosts(brute)
        resolveAll()
        assertQuiet()
        carol.castsWithoutCosts(hawk)
        resolveAll()
        assertQuiet()
        pairs(cub, familiar)
        assertUnpaired(ox)
        expect {
            cub.power shouldBe 3
            familiar.power shouldBe 4
            ox.power shouldBe 3
        }
    }

    // CR 603.3b, 603.4, 702.95a: two creatures with soulbond both trigger; once the first ability has paired them the other does nothing, and each has the
    // bonuses of both (CR 702.95b)
    @Test
    fun twoCreaturesWithSoulbondArePairedOnceAndShareBothBonuses() = scenario {
        alice.battlefield(lancer)
        alice.hand(forcemage)
        alice.castsWithoutCosts(forcemage)
        resolveAll()
        assertEquals(2, state.stack.size)
        decision<Decision.May>()
        answer(Answer.YesNo(true))
        resolveAll()
        assertQuiet()
        assertPaired(lancer, forcemage)
        expect {
            listOf(lancer, forcemage).forEach {
                it.power shouldBe 3
                it.toughness shouldBe 3
                it hasKeyword Keyword.FirstStrike
            }
        }
    }

    // CR 702.95a: declining one of the two abilities leaves the other to pair them
    @Test
    fun theSecondSoulbondAsksWhenTheFirstWasDeclined() = scenario {
        alice.battlefield(lancer)
        alice.hand(forcemage)
        alice.castsWithoutCosts(forcemage)
        resolveAll()
        answer(Answer.YesNo(false))
        resolveAll()
        assertUnpaired(lancer, forcemage)
        decision<Decision.May>()
        answer(Answer.YesNo(true))
        resolveAll()
        assertQuiet()
        assertPaired(lancer, forcemage)
    }

    // CR 603.6a, 702.95a: entering together, both abilities of the creature with soulbond see it: one asks after the other is declined
    @Test
    fun enteringTogetherBothAbilitiesTrigger() = scenario {
        alice.graveyard(familiar, ox)
        alice.hand(rising)
        alice.castsWithoutCosts(rising)
        resolveAll()
        assertEquals(2, state.stack.size)
        answer(Answer.YesNo(false))
        resolveAll()
        decision<Decision.May>()
        answer(Answer.YesNo(true))
        resolveAll()
        assertQuiet()
        assertPaired(familiar, ox)
    }

    // CR 702.95d: two creatures entering together trigger it twice; it is paired with one of them only
    @Test
    fun ofTwoEnteringTogetherOneIsPaired() = scenario {
        alice.battlefield(familiar)
        alice.graveyard(ox, cub)
        alice.hand(rising)
        alice.castsWithoutCosts(rising)
        resolveAll()
        assertEquals(2, state.stack.size)
        answer(Answer.YesNo(true))
        resolveAll()
        assertQuiet()
        val partner = partnerOf(familiar)!!
        assertPaired(familiar, partner)
        assertUnpaired(if (partner == ox) cub else ox)
    }

    /** The Ox enters beside the Familiar; with the soulbond ability on the Stack Alice casts [spell] on [target]: nothing is paired (CR 702.95c, 603.4). */
    private fun nothingIsPairedAfter(spell: String, target: String, other: String) = scenario {
        alice.battlefield(familiar)
        alice.hand(ox, spell)
        alice.castsWithoutCosts(ox)
        resolve()
        assertEquals(1, state.stack.size)
        casts(spell, target)
        assertQuiet()
        assertUnpaired(other)
        expect { other.power shouldBe if (other == ox) 3 else 2 }
    }

    // CR 702.95c, 603.4: the creature that entered is gone as the ability resolves, so its controller isn't asked
    @Test
    fun theEnteringCreatureDiesInResponse() = nothingIsPairedAfter(reckoning, ox, familiar)

    // CR 702.95c: so is the one with soulbond
    @Test
    fun theSoulbondCreatureDiesInResponse() = nothingIsPairedAfter(reckoning, familiar, ox)

    // CR 702.95c: or the creature that entered isn't a creature any more
    @Test
    fun theEnteringCreatureStopsBeingOneInResponse() = nothingIsPairedAfter(gilding, ox, familiar)

    // ---- Unpairing

    // CR 702.95e: a land paired while it was a creature is unpaired as it stops being one, and stays so when it is a creature again
    @Test
    fun aLandThatStopsBeingACreatureIsUnpairedForGood() = scenario {
        libraries()
        alice.battlefield("Forest")
        alice.hand(waking, waking, argentheart)
        casts(waking, "Forest")
        pairs(argentheart, "Forest")
        expect { "Forest".power shouldBe 8 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertUnpaired(argentheart, "Forest")
        expect { argentheart.power shouldBe 4 }
        casts(waking, "Forest")
        assertQuiet()
        assertUnpaired(argentheart, "Forest")
        expect { "Forest".power shouldBe 4 }
    }

    // CR 702.95e: the creature that stops being one is unpaired at once
    @Test
    fun aCreatureTurnedIntoAnArtifactIsUnpaired() = pairedWithOx(argentheart, gilding) {
        casts(gilding, ox)
        assertUnpaired(argentheart, ox)
        expect { argentheart.power shouldBe 4 }
    }

    // CR 702.95e: the creature with soulbond stolen until end of turn: both are unpaired, and it doesn't pair again as it comes back (it doesn't enter)
    @Test
    fun theSoulbondCreatureStolenAndReturned() = pairedWithOx(argentheart, players = 3, before = { bob.hand(loyalty) }) {
        casts(loyalty, argentheart, by = bob)
        assertUnpaired(argentheart, ox)
        expect {
            argentheart.controller shouldBe bob.id
            argentheart.power shouldBe 4
            ox.power shouldBe 3
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertQuiet()
        assertUnpaired(argentheart, ox)
        expect { argentheart.controller shouldBe alice.id }
    }

    // CR 702.95e: another player gaining control of both at once unpairs them too
    @Test
    fun bothStolenTogetherAreUnpaired() = pairedWithOx(argentheart, players = 3, before = { bob.hand(uprising) }) {
        bob.castsWithoutCosts(uprising)
        resolveAll()
        assertUnpaired(argentheart, ox)
        expect {
            argentheart.controller shouldBe bob.id
            ox.controller shouldBe bob.id
            ox.power shouldBe 3
        }
    }

    // CR 702.95e: only another player gaining control ends it
    @Test
    fun gainingControlOfYourOwnCreatureDoesNotUnpairIt() = pairedWithOx(argentheart, loyalty) {
        casts(loyalty, ox)
        assertPaired(argentheart, ox)
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertPaired(argentheart, ox)
        expect { ox.power shouldBe 7 }
    }

    // CR 702.95e names no such end, 611.3a: a creature with soulbond that loses its abilities stays paired; the bonus is gone until they return
    @Test
    fun losingAbilitiesEndsTheBonusNotThePair() = pairedWithOx(argentheart, hush) {
        casts(hush, argentheart)
        assertPaired(argentheart, ox)
        expect {
            argentheart.power shouldBe 4
            ox.power shouldBe 3
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertPaired(argentheart, ox)
        expect {
            argentheart.power shouldBe 8
            ox.power shouldBe 7
        }
    }

    // CR 613.8a: granting the keyword depends on losing the ability that grants it (both layer 6)
    @Test
    fun losingAbilitiesEndsAKeywordForBoth() = pairedWithOx(lancer, hush) {
        casts(hush, lancer)
        expect {
            lancer lacksKeyword Keyword.FirstStrike
            ox lacksKeyword Keyword.FirstStrike
        }
    }

    // CR 613.7a: the partner that lost its abilities after the Lancer entered hasn't got the keyword; the Lancer has
    @Test
    fun aPartnerThatLosesItsAbilitiesLater() = pairedWithOx(lancer, hush) {
        casts(hush, ox)
        expect {
            lancer hasKeyword Keyword.FirstStrike
            ox lacksKeyword Keyword.FirstStrike
        }
    }

    // CR 613.7a: one that lost them before the Lancer entered has it: the Lancer's effect has the later timestamp
    @Test
    fun aPartnerThatLostItsAbilitiesBefore() = scenario {
        alice.battlefield(ox)
        alice.hand(hush, lancer)
        casts(hush, ox)
        pairs(lancer, ox)
        expect { ox hasKeyword Keyword.FirstStrike }
    }

    // CR 704.3, 704.5g: the damage the bonus let it survive destroys the partner once the pair has ended
    @Test
    fun theBonusEndingKillsADamagedPartner() = pairedWithOx(argentheart, ember, reckoning) {
        casts(ember, ox)
        assertPaired(argentheart, ox)
        casts(reckoning, argentheart)
        expect {
            alice.graveyard has argentheart
            alice.graveyard has ox
        }
    }

    // ---- Abilities each of the two has

    // CR 702.95b, 603.2: each draws for its own damage to an opponent
    @Test
    fun eachOfThePairDrawsForItsCombatDamage() = scenario {
        libraries()
        alice.battlefield(ox)
        alice.hand(lookout)
        pairs(lookout, ox)
        // another turn of hers: the Lookout was cast this turn (CR 302.6)
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        hits(lookout, ox)
        expect {
            bob.life shouldBe 15
            alice.hand.size shouldBe 3
        }
    }

    // CR 120.1: any damage to an opponent, not only combat damage; none for damage to yourself
    @Test
    fun theLookoutsPartnerDrawsForDamageToAnyOpponent() = scenario(players = 3) {
        libraries()
        alice.battlefield(imp)
        alice.hand(lookout)
        pairs(lookout, imp)
        alice.activatesWithoutCosts(imp, target = "alice")
        resolveAll()
        expect {
            alice.life shouldBe 19
            alice.hand.size shouldBe 0
        }
        alice.activatesWithoutCosts(imp, target = "carol")
        resolveAll()
        expect {
            carol.life shouldBe 19
            alice.hand.size shouldBe 1
        }
    }

    // CR 702.95b, 611.2c: each pumps itself; the bonus stays though the pair, and with it the ability, ends
    @Test
    fun eachOfThePairPumpsItself() = pairedWithOx(flintwright, reckoning) {
        alice.activatesWithoutCosts(ox)
        resolveAll()
        expect {
            ox.power shouldBe 4
            flintwright.power shouldBe 1
        }
        alice.activatesWithoutCosts(flintwright)
        resolveAll()
        expect {
            ox.power shouldBe 4
            flintwright.power shouldBe 2
        }
        casts(reckoning, flintwright)
        expect { ox.power shouldBe 4 }
        assertFails { alice.activatesWithoutCosts(ox) }
    }

    // CR 702.95b, 701.26b: the one whose ability it is untaps
    @Test
    fun aTappedPartnerUntapsItself() = scenario {
        alice.battlefield(alchemist, tapped = true)
        alice.battlefield("Island", "Island", "Island")
        alice.hand(ox)
        pairs(ox, alchemist)
        alice.activates(alchemist)
        resolveAll()
        expect {
            alchemist.tapped shouldBe false
            "Island".tapped shouldBe true
        }
    }

    // CR 400.7, 702.95a: exiled and returned by its own ability, it is a new creature that may be paired again
    @Test
    fun theNavigatorReturnsAndPairsAgain() = pairedWithOx(navigator) {
        alice.activatesWithoutCosts(navigator)
        resolveAll()
        assertUnpaired(ox)
        decision<Decision.May>()
        answer(Answer.YesNo(true))
        resolveAll()
        assertQuiet()
        assertPaired(navigator, ox)
    }

    // CR 113.7a: the ability on the Stack doesn't need the pair any more
    @Test
    fun theNavigatorDiesInResponse() = pairedWithOx(navigator, reckoning) {
        val old = card(ox)
        alice.activatesWithoutCosts(ox)
        casts(reckoning, navigator)
        assertQuiet()
        assertTrue(card(ox, zone = Zone.Battlefield) != old, "the Ox is a new object")
        assertUnpaired(ox)
    }

    // CR 110.2a: "under your control": Bob's creature, paired while Alice controls it, returns under hers, and the Navigator may be paired with it again
    @Test
    fun aBorrowedPartnerReturnsUnderYourControl() = scenario(players = 3) {
        bob.battlefield(ox)
        alice.hand(navigator)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(ox), duration = Duration.Indefinitely)
        pairs(navigator, ox)
        alice.activatesWithoutCosts(ox)
        resolveAll()
        expect { ox.controller shouldBe alice.id }
        decision<Decision.May>()
        answer(Answer.YesNo(true))
        resolveAll()
        assertPaired(navigator, ox)
    }

    // ---- Keywords both have

    /** The creatures [player]'s Reckoning may target, with the Shieldmate paired with the Ox and the Cub beside them. */
    private fun targetsFor(player: Scenario.() -> ScenarioPlayer): Set<String?> {
        var offered = emptySet<String?>()
        scenario {
            alice.battlefield(shieldmate, cub, "Swamp")
            bob.battlefield(elk, "Swamp")
            alice.hand(ox)
            player().hand(reckoning)
            pairs(ox, shieldmate)
            if (player() == bob) alice.passes()
            perform(Input.Cast(player().id, card(reckoning)))
            offered = decision<Decision.Targets>().options.map { nameOf(state.objOrThrow((it as TargetRef.Object).id)) }.toSet()
        }
        return offered
    }

    // CR 702.11b: an opponent can't target either of the pair, their controller can
    @Test
    fun neitherOfThePairCanBeTargetedByAnOpponent() {
        assertEquals(setOf<String?>(cub, elk), targetsFor { bob })
        assertEquals(setOf<String?>(cub, elk, ox, shieldmate), targetsFor { alice })
    }

    // CR 702.16f: Zombies can block neither
    @Test
    fun zombiesCantBlockEither() = scenario {
        libraries()
        alice.battlefield(ox)
        alice.hand(escort)
        bob.battlefield(shambler, elk)
        pairs(escort, ox)
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        attacksToBlocks(alice, escort, ox)
        assertEquals(setOf(elk to escort, elk to ox), pairsOf(bob))
    }

    // CR 702.17b: the partner blocks a creature with flying
    @Test
    fun thePartnerBlocksAFlier() = pairedWithOx(trappers, before = { bob.battlefield(hawk) }) {
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks(hawk)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(ox to hawk)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.graveyard has hawk
            alice.life shouldBe 20
        }
    }

    // CR 702.10b, 302.6: both attack though both came under your control this turn
    @Test
    fun bothAttackTheTurnTheyEnter() = scenario {
        alice.hand(mauler, ox)
        alice.castsWithoutCosts(mauler)
        resolveAll()
        pairs(ox, mauler)
        hits(mauler, ox)
        expect { bob.life shouldBe 15 }
    }

    // CR 702.15b: you gain life for the damage of each
    @Test
    fun bothHaveLifelink() = pairedWithOx(pilgrim) {
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        hits(pilgrim, ox)
        expect {
            bob.life shouldBe 15
            alice.life shouldBe 25
        }
    }

    /** Bob's turn 2: his [attacker] attacks and Alice's Ox, paired with [soulbound], blocks it. */
    private fun oxBlocks(soulbound: String, attacker: String, block: Scenario.() -> Unit) = pairedWithOx(soulbound, before = { bob.battlefield(attacker) }) {
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks(attacker)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(ox to attacker)
        advanceTo(TurnStep.EndOfCombat)
        block()
    }

    // CR 702.2b: 3 damage from the partner destroys a 5/5
    @Test
    fun thePartnersDamageIsDeadly() = oxBlocks(peddler, brute) {
        expect {
            bob.graveyard has brute
            alice.graveyard has ox
        }
    }

    // CR 702.7b: the partner deals its damage first and survives a creature without first strike
    @Test
    fun thePartnerStrikesFirst() = oxBlocks(lancer, elk) {
        expect {
            bob.graveyard has elk
            ox.view.obj?.damage shouldBe 0
        }
    }

    // CR 702.19b: the partner's excess damage goes to the player it attacks
    @Test
    fun thePartnerTramples() = pairedWithOx(wurm, before = { bob.battlefield(cub) }) {
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        attacksToBlocks(alice, ox)
        bob.blocks(cub to ox)
        while (pending == null && state.turn.step != TurnStep.EndOfCombat) passPriority()
        divideAsSuggested()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 18
            bob.graveyard has cub
        }
    }

    // CR 702.20b: neither taps to attack
    @Test
    fun neitherTapsToAttack() = pairedWithOx(gateguards) {
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        alice.attacks(gateguards, ox)
        expect {
            gateguards.tapped shouldBe false
            ox.tapped shouldBe false
        }
    }

    /** Alice's [soulbound] and the Ox attack, and Bob's 3/1 with first strike blocks [soulbound] or, [blocked] false, nothing. */
    private fun bothAttackTheSentinel(soulbound: String, blocked: Boolean, block: Scenario.() -> Unit) =
        pairedWithOx(soulbound, before = { bob.battlefield(sentinel) }) {
            advanceTo(TurnStep.PrecombatMain, turn = 3)
            attacksToBlocks(alice, soulbound, ox)
            if (blocked) bob.blocks(sentinel to soulbound) else bob.blocks()
            advanceTo(TurnStep.EndOfCombat)
            block()
        }

    // CR 702.4b: both deal damage twice
    @Test
    fun bothStrikeTwice() = bothAttackTheSentinel(paladin, blocked = false) { expect { bob.life shouldBe 10 } }

    // CR 702.4c: the Paladin dies in the first combat damage step, and the Ox, without double strike now, deals no damage in the second
    @Test
    fun doubleStrikeLostBetweenTheDamageSteps() = bothAttackTheSentinel(paladin, blocked = true) {
        expect {
            alice.graveyard has paladin
            ox lacksKeyword Keyword.DoubleStrike
            bob.life shouldBe 17
        }
    }

    // CR 702.7c: nor does it deal its damage again when it was first strike it lost
    @Test
    fun firstStrikeLostBetweenTheDamageSteps() = bothAttackTheSentinel(lancer, blocked = true) {
        expect {
            alice.graveyard has lancer
            ox lacksKeyword Keyword.FirstStrike
            bob.life shouldBe 17
        }
    }
}
