package arcanum.engine.sets.ala

import arcanum.api.Ability
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.bng.pairsOf
import arcanum.engine.sets.bng.untapsForAlice
import arcanum.engine.sets.jou.tappedOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * ALA chunk 12 in play: the invented names carry the oracle text of Cunning Lethemancer, Drumhunter, Grixis Battlemage, Sedris, the Traitor King,
 * Deathgreeter, Kiss of the Amesha, Soul's Grace, Sphinx Sovereign, Sunseed Nurturer, Goblin Mountaineer, Mayael the Anima, Jund Battlemage, Skill
 * Borrower and Wild Nacatl.
 */
class AlaChunk12DrawLifeAbilitiesLookScenariosTest {
    private val mindbleeder = Cards.invent("Wily Mindbleeder", "{2}{B}", "Creature — Human Wizard", "At the beginning of your upkeep, each player discards a card.", "2/2")
    private val tracker = Cards.invent("Drumbeat Tracker", "{3}{G}", "Creature — Human Druid Warrior", """
        At the beginning of your end step, if you control a creature with power 5 or greater, you may draw a card.
        {T}: Add {C}.
    """, "2/2")
    private val tender = Cards.invent("Sunpetal Tender", "{2}{W}", "Creature — Human Druid Wizard", """
        At the beginning of your end step, if you control a creature with power 5 or greater, you may gain 2 life.
        {T}: Add {C}.
    """, "1/1")
    private val dregscape = Cards.invent("Dregscape Battlemage", "{2}{B}", "Creature — Human Wizard", """
        {U}, {T}: Draw a card, then discard a card.
        {R}, {T}: Target creature can't block this turn.
    """, "2/2")
    private val wildfire = Cards.invent("Wildfire Battlemage", "{2}{R}", "Creature — Human Shaman", """
        {B}, {T}: Target player loses 1 life.
        {G}, {T}: Create a 1/1 green Saproling creature token.
    """, "2/2")
    private val kadris = Cards.invent("Kadris, the Usurper King", "{3}{U}{B}{R}", "Legendary Creature — Zombie Warrior",
        "Each creature card in your graveyard has unearth {2}{B}. ({2}{B}: Return the card to the battlefield. The creature gains haste. " +
            "Exile it at the beginning of the next end step or if it would leave the battlefield. Unearth only as a sorcery.)", "5/5")
    private val greeter = Cards.invent("Gravewatch Greeter", "{B}", "Creature — Human Shaman", "Whenever another creature dies, you may gain 1 life.", "1/1")
    private val blessing = Cards.invent("Blessing of the Amesha", "{4}{W}{U}", "Sorcery", "Target player gains 7 life and draws two cards.")
    private val grace = Cards.invent("Grace of the Strong", "{1}{W}", "Instant", "You gain life equal to target creature's power.")
    private val magistrate = Cards.invent("Sphinx Magistrate", "{4}{W}{U}{U}{B}", "Artifact Creature — Sphinx", """
        Flying
        At the beginning of your end step, you gain 3 life if this creature is untapped. Otherwise, each opponent loses 3 life.
    """, "6/6")
    private val cragclimber = Cards.invent("Goblin Cragclimber", "{R}", "Creature — Goblin Scout",
        "Mountainwalk (This creature can't be blocked as long as defending player controls a Mountain.)", "1/1")
    private val mirael = Cards.invent("Mirael the Beastcaller", "{R}{G}{W}", "Legendary Creature — Elf Shaman",
        "{3}{R}{G}{W}, {T}: Look at the top five cards of your library. You may put a creature card with power 5 or greater from among them onto the battlefield. " +
            "Put the rest on the bottom of your library in any order.", "2/3")
    private val thief = Cards.invent("Knack Thief", "{2}{U}", "Artifact Creature — Human Wizard", """
        Play with the top card of your library revealed.
        As long as the top card of your library is an artifact or creature card, this creature has all activated abilities of that card. (If any of the abilities use that card's name, use this creature's name instead.)
    """, "1/3")
    private val nacatl = Cards.invent("Feral Nacatl", "{G}", "Creature — Cat Warrior", """
        This creature gets +1/+1 as long as you control a Mountain.
        This creature gets +1/+1 as long as you control a Plains.
    """, "1/1")

    private val bear = Cards.invent("Ala12 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Ala12 Ox", "{1}{W}", "Creature — Ox", "", "1/4")
    private val ogre = Cards.invent("Ala12 Ogre", "{2}{R}", "Creature — Ogre", "", "4/4")
    private val giant = Cards.invent("Ala12 Giant", "{4}{R}", "Creature — Giant", "", "5/5")
    private val titan = Cards.invent("Ala12 Titan", "{4}{G}{G}", "Creature — Elemental",
        "Ala12 Titan's power and toughness are each equal to the number of lands you control.", "*/*")
    private val shambler = Cards.invent("Ala12 Shambler", "{1}{B}", "Creature — Zombie",
        "Unearth {B} ({B}: Return this card from your graveyard to the battlefield. It gains haste. Exile it at the beginning of the next end step or if it would leave the battlefield. Unearth only as a sorcery.)",
        "3/1")
    private val adept = Cards.invent("Ala12 Adept", "{1}{R}", "Creature — Human Shaman", """
        Flying
        {R}: Ala12 Adept gets +2/+0 until end of turn.
        When Ala12 Adept dies, you gain 1 life.
    """, "1/1")
    private val pinger = Cards.invent("Ala12 Pinger", "{2}{R}", "Creature — Human Wizard", "{T}: Ala12 Pinger deals 1 damage to any target.", "1/1")
    private val blade = Cards.invent("Ala12 Blade", "{1}", "Artifact — Equipment", """
        Equipped creature gets +2/+2.
        Equip {1}
    """)
    private val rock = Cards.invent("Ala12 Mossy Rock", "{1}", "Artifact", "{T}: Add {G}.")
    private val trinket = Cards.invent("Ala12 Trinket", "{1}", "Artifact", "")
    private val ridge = Cards.invent("Ala12 Ridge", null, "Land — Mountain Plains", "")
    private val hex = Cards.invent("Ala12 Hex", "{B}", "Instant", "Destroy target creature.")
    private val wrath = Cards.invent("Ala12 Wrath", "{2}{W}{W}", "Sorcery", "Destroy all creatures.")
    private val vigor = Cards.invent("Ala12 Vigor", "{G}", "Instant", "Target creature gets +3/+3 until end of turn.")
    private val notes = Cards.invent("Ala12 Notes", "{U}", "Instant", "Draw a card.")

    private fun lands(name: String, count: Int) = Array(count) { name }

    private fun Scenario.libraries() = players.forEach { it.library("Plains", "Plains", "Plains", "Plains") }

    private fun Scenario.canActivate(name: String, player: ScenarioPlayer = alice) =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    /** How many activated abilities [name] has now. */
    private fun Scenario.activatedOf(name: String) = view()[card(name)]!!.characteristics!!.abilities.count { it.ability is Ability.Activated }

    private fun Scenario.namesOf(ids: List<arcanum.engine.state.ObjectId>) = ids.map { nameOf(state.objOrThrow(it)) }

    // ---- Wily Mindbleeder (Cunning Lethemancer)

    // CR 101.4, 701.9a, 609.3: each player chooses in turn order, then all discard together; one without cards discards nothing
    @Test
    fun everybodyDiscardsAtOnce() = scenario(players = 3) {
        alice.battlefield(mindbleeder)
        alice.hand(bear, ogre)
        bob.hand(trinket, hex)
        libraries()
        untapsForAlice(players = 3)
        resolveAll()
        assertEquals(alice.id, decision<Decision.ChooseObjects>().player)
        alice.chooses(ogre)
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        expect { alice.graveyard.isEmpty() }
        bob.chooses(trinket)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf(bear)
            alice.graveyard.names shouldBe listOf(ogre)
            bob.hand.names shouldBe listOf(hex)
            bob.graveyard.names shouldBe listOf(trinket)
            carol.graveyard.isEmpty()
        }
    }

    // ---- Drumbeat Tracker (Drumhunter) and Sunpetal Tender (Sunseed Nurturer)

    /** What the end-step ability of the Tracker (a card) or the Tender (2 life) has given Alice. */
    private fun Scenario.expectGiven(name: String, given: Boolean) = expect {
        alice.hand.names shouldBe if (given && name == tracker) listOf("Plains") else emptyList()
        alice.life shouldBe if (given && name == tender) 22 else 20
    }

    // CR 603.4, 514.2: power raised until end of turn still counts in the end step
    @Test
    fun aCreatureMadeStrongForTheTurnCounts() {
        for (name in listOf(tracker, tender)) scenario {
            alice.battlefield(name, bear)
            alice.hand(vigor)
            libraries()
            alice.castsWithoutCosts(vigor, target = bear)
            playOut()
            advanceTo(TurnStep.End)
            resolveAll()
            may(true)
            playOut()
            expectGiven(name, true)
        }
    }

    // CR 603.4: no ability without a strong creature of your own as the step begins; nothing when it is gone as the ability resolves
    @Test
    fun theStrongCreatureIsNeededTwice() {
        for (name in listOf(tracker, tender)) {
            scenario {
                alice.battlefield(name, ogre)
                bob.battlefield(giant)
                libraries()
                advanceTo(TurnStep.End)
                assertNull(pending)
                expect { stack.isEmpty() }
            }
            scenario {
                alice.battlefield(name, giant)
                bob.hand(hex)
                libraries()
                advanceTo(TurnStep.End)
                expect { stack.size shouldBe 1 }
                bob.castsWithoutCosts(hex, target = giant)
                playOut()
                expectGiven(name, false)
            }
        }
    }

    // ---- Dregscape Battlemage (Grixis Battlemage) and Wildfire Battlemage (Jund Battlemage)

    // CR 602.2b, 118.3: both abilities tap it, so only one of them each turn
    @Test
    fun aBattlemageUsesOneAbilityATurn() {
        scenario(players = 3) {
            alice.battlefield(wildfire, "Swamp", "Forest")
            assertEquals(true, canActivate(wildfire))
            alice.activates(wildfire, target = "carol")
            assertEquals(false, canActivate(wildfire))
            playOut()
            expect { listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 20, 19) }
        }
        scenario {
            alice.battlefield(wildfire, "Swamp", "Forest")
            alice.activates(wildfire, ability = 1)
            assertEquals(false, canActivate(wildfire))
            playOut()
            assertEquals(1, tokens("Saproling Token").size)
        }
        scenario {
            alice.battlefield(dregscape, "Island", "Mountain")
            alice.hand(bear)
            alice.library("Plains")
            alice.activates(dregscape)
            assertEquals(false, canActivate(dregscape))
            playOut(bear)
            expect {
                alice.hand.names shouldBe listOf("Plains")
                alice.graveyard.names shouldBe listOf(bear)
            }
        }
    }

    // CR 509.1b
    @Test
    fun theDregscapeBattlemageStopsABlocker() = scenario {
        alice.battlefield(dregscape, bear, "Island", "Mountain")
        bob.battlefield(ogre, ox)
        alice.activates(dregscape, ability = 1, target = ogre)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        advanceTo(TurnStep.DeclareBlockers)
        assertEquals(setOf(ox to bear), pairsOf(bob))
    }

    // ---- Kadris, the Usurper King (Sedris, the Traitor King)

    // CR 702.84a, 702.10b: a creature card of yours, no other card and nobody else's; it attacks at once and is exiled at the end
    @Test
    fun kadrisUnearthsYourCreatures() = scenario {
        alice.battlefield(kadris, *lands("Swamp", 3))
        alice.graveyard(bear, trinket)
        bob.graveyard(ogre)
        assertEquals(listOf(true, false, false), listOf(bear, trinket, ogre).map { canActivate(it) })
        assertEquals(0, activatedOf(ogre))
        alice.activates(bear)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        advanceTo(TurnStep.End)
        playOut()
        expect {
            bob.life shouldBe 18
            alice.exile.names shouldBe listOf(bear)
            alice.graveyard.names shouldBe listOf(trinket)
        }
    }

    // CR 113.7a, 603.7c, 614.1a: Kadris gone, the ability on the Stack still returns the Bear, and the Bear still goes to exile; no more unearthing
    @Test
    fun unearthGoesOnWithoutKadris() = scenario {
        alice.battlefield(kadris, *lands("Swamp", 3))
        alice.graveyard(bear, ox)
        bob.hand(hex, wrath)
        alice.activates(bear)
        bob.castsWithoutCosts(hex, target = kadris)
        playOut()
        expect {
            alice.battlefield has bear
            bear hasKeyword Keyword.Haste.kind
            alice.graveyard.names.toSet() shouldBe setOf(ox, kadris)
        }
        assertEquals(listOf(0, 0), listOf(activatedOf(ox), activatedOf(kadris)))
        bob.castsWithoutCosts(wrath)
        playOut()
        expect { alice.exile.names shouldBe listOf(bear) }
    }

    // CR 113.2c, 702.84a: a card with an unearth of its own has both, each with its cost
    @Test
    fun aCardWithUnearthHasItTwice() {
        val paid = mutableSetOf<Int>()
        for (ability in 0..1) scenario {
            alice.battlefield(kadris, *lands("Swamp", 4))
            alice.graveyard(shambler)
            assertEquals(2, activatedOf(shambler))
            alice.activates(shambler, ability = ability)
            paid += tappedOf(alice)
            playOut()
            expect { alice.battlefield has shambler }
        }
        assertEquals(setOf(1, 3), paid)
    }

    // CR 109.5: the graveyard of whoever controls Kadris
    @Test
    fun anotherPlayersKadrisServesTheirGraveyard() = scenario(players = 3) {
        alice.battlefield(kadris)
        alice.graveyard(bear)
        carol.graveyard(ox)
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(kadris), duration = Duration.Indefinitely)
        assertEquals(listOf(0, 1), listOf(activatedOf(bear), activatedOf(ox)))
    }

    // ---- Gravewatch Greeter (Deathgreeter)

    // CR 603.10a: it sees the creatures that die with it, anybody's, but not itself; each time you may
    @Test
    fun theGreeterSeesThoseThatDieWithIt() {
        for (yes in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(greeter, bear)
            carol.battlefield(ox)
            bob.hand(wrath)
            bob.castsWithoutCosts(wrath)
            playOut(may = yes)
            expect {
                alice.graveyard.names.toSet() shouldBe setOf(greeter, bear)
                listOf(alice.life, carol.life) shouldBe listOf(if (yes) 22 else 20, 20)
            }
        }
    }

    // ---- Blessing of the Amesha (Kiss of the Amesha)

    // CR 608.2c
    @Test
    fun theBlessingGivesTheTargetBoth() = scenario(players = 3) {
        alice.hand(blessing)
        libraries()
        alice.castsWithoutCosts(blessing, target = "carol")
        playOut()
        expect {
            listOf(alice.life, carol.life) shouldBe listOf(20, 27)
            listOf(alice.hand.size, carol.hand.size) shouldBe listOf(0, 2)
        }
    }

    // ---- Grace of the Strong (Soul's Grace)

    // CR 608.2h, 107.1b: the power as it is now, anybody's creature; a power below zero gains nothing and costs nothing
    @Test
    fun graceCountsThePowerAsItIs() {
        for ((counter, life) in listOf(1 to 23, -1 to 20)) scenario(players = 3) {
            alice.hand(grace)
            carol.battlefield(ox, counters = listOf(CounterKind.PowerToughness(counter, counter) to 2))
            expect { ox.power shouldBe 1 + 2 * counter }
            alice.castsWithoutCosts(grace, target = ox)
            playOut()
            expect { listOf(alice.life, carol.life) shouldBe listOf(life, 20) }
        }
    }

    // ---- Sphinx Magistrate (Sphinx Sovereign)

    // CR 608.2c, 608.2h: untapped gives life, tapped takes it from each opponent, asked as the ability resolves: of a Sphinx that has left, as it last was
    @Test
    fun theMagistrateJudgesItsOwnRest() {
        for (tapped in listOf(false, true)) for (killed in listOf(false, true)) scenario(players = 3) {
            alice.battlefield(magistrate, tapped = tapped)
            bob.hand(hex)
            advanceTo(TurnStep.End)
            expect { stack.size shouldBe 1 }
            if (killed) bob.castsWithoutCosts(hex, target = magistrate)
            playOut()
            expect {
                if (killed) alice.graveyard has magistrate else alice.battlefield has magistrate
                listOf(alice.life, bob.life, carol.life) shouldBe if (tapped) listOf(20, 17, 17) else listOf(23, 20, 20)
            }
        }
    }

    // ---- Goblin Cragclimber (Goblin Mountaineer)

    // CR 702.14c, 305.6: the attacked player's Mountain, of any kind; Bob's and Alice's own don't count
    @Test
    fun mountainwalkLooksAtTheDefendingPlayer() {
        for (mountain in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(cragclimber, "Mountain")
            bob.battlefield(if (mountain) "Forest" else ridge)
            carol.battlefield(ox, if (mountain) ridge else "Forest")
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(cragclimber, defender = "carol")
            if (!mountain) {
                allPass()
                carol.blocks(ox to cragclimber)
            }
            advanceTo(TurnStep.CombatDamage)
            expect { carol.life shouldBe if (mountain) 19 else 20 }
        }
    }

    // ---- Mirael the Beastcaller (Mayael the Anima)

    // CR 604.3, 108.4a, 401.4: a power defined by your lands counts in the library too; the other four cards go to the bottom in the order chosen
    @Test
    fun miraelFindsAStrongCreatureAndOrdersTheRest() = scenario {
        alice.battlefield(mirael, *lands("Forest", 2), *lands("Mountain", 2), *lands("Plains", 2))
        alice.library(titan, trinket, giant, ogre, "Island", "Swamp")
        alice.activates(mirael)
        resolveAll()
        decision<Decision.ChooseObjects>().let {
            assertEquals(listOf(0, 1), listOf(it.min, it.max))
            assertEquals(setOf<String?>(titan, giant), namesOf(it.options).toSet())
            assertEquals(setOf<String?>(trinket, ogre, "Island"), namesOf(it.others).toSet())
        }
        alice.chooses(titan)
        assertEquals(setOf<String?>(trinket, giant, ogre, "Island"), namesOf(decision<Decision.ChooseObjects>().options).toSet())
        alice.chooses("Island", ogre, trinket, giant)
        resolveAll()
        expect {
            titan.power shouldBe 6
            alice.battlefield has titan
            alice.library.names shouldBe listOf("Swamp", "Island", ogre, trinket, giant)
        }
    }

    // CR 608.2d: "you may": all five go to the bottom
    @Test
    fun miraelMayLeaveAllFive() = scenario {
        alice.battlefield(mirael, *lands("Forest", 2), *lands("Mountain", 2), *lands("Plains", 2))
        alice.library(giant, trinket, bear, ogre, "Island", "Swamp")
        alice.activates(mirael)
        resolveAll()
        alice.chooses()
        alice.chooses(bear, "Island", giant, ogre, trinket)
        resolveAll()
        expect { alice.library.names shouldBe listOf("Swamp", bear, "Island", giant, ogre, trinket) }
    }

    // ---- Knack Thief (Skill Borrower)

    // CR 613.1f, 201.5b: the activated ability only, no keyword and no trigger; the name in it is the Thief's
    @Test
    fun theThiefUsesTheTopCardsAbilityAsItsOwn() = scenario {
        alice.battlefield(thief, "Mountain")
        alice.library(adept, "Plains")
        bob.hand(hex)
        assertEquals(1, activatedOf(thief))
        alice.activates(thief)
        playOut()
        expect {
            listOf(thief.power, adept.power) shouldBe listOf(3, 1)
            thief lacksKeyword Keyword.Flying.kind
        }
        bob.castsWithoutCosts(hex, target = thief)
        playOut()
        expect {
            alice.graveyard.names shouldBe listOf(thief)
            alice.life shouldBe 20
        }
    }

    // CR 113.7a, 611.3a: the ability is gone with the card, but one already activated goes on, the Thief its source
    @Test
    fun theAbilityGoesWithTheCardButNotOffTheStack() = scenario {
        alice.battlefield(thief)
        alice.library(pinger, "Plains", bear)
        alice.hand(notes)
        alice.activates(thief, target = "bob")
        alice.castsWithoutCosts(notes)
        resolveAll()
        assertEquals(0, activatedOf(thief))
        expect {
            bob.life shouldBe 19
            log mentions "$thief dealt 1 damage"
            alice.hand.names shouldBe listOf(pinger)
        }
    }

    // CR 302.6: {T} in a borrowed ability needs the Thief itself to have been there since the turn began
    @Test
    fun aNewThiefCannotTapForTheAbility() {
        for (sick in listOf(true, false)) scenario {
            alice.battlefield(thief, sick = sick)
            alice.library(pinger)
            assertEquals(!sick, canActivate(thief))
        }
    }

    // CR 702.6a, 301.5c, 701.3b: equip is an activated ability, but the Thief is no Equipment, so it is attached to nothing
    @Test
    fun theThiefHasEquipButEquipsNothing() = scenario {
        alice.battlefield(thief, bear, "Plains")
        alice.library(blade)
        assertEquals(1, activatedOf(thief))
        alice.activates(thief, target = bear)
        playOut()
        expect {
            stack.isEmpty()
            thief.view.obj?.attachedTo shouldBe null
            listOf(bear.power, thief.power) shouldBe listOf(2, 1)
        }
    }

    // CR 605.1a, 605.3a: a borrowed mana ability pays for a spell
    @Test
    fun theThiefTapsForMana() = scenario {
        alice.battlefield(thief, "Plains")
        alice.library(rock)
        alice.hand(bear)
        alice.casts(bear, paying = listOf("Plains", thief))
        playOut()
        expect {
            alice.battlefield has bear
            thief.tapped shouldBe true
        }
    }

    // CR 109.5: the library of whoever controls the Thief; a land on top gives nothing
    @Test
    fun theThiefLooksAtItsControllersLibrary() {
        for (stolen in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(thief)
            alice.library("Plains", pinger)
            carol.library(pinger, "Plains")
            if (stolen) effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(thief), duration = Duration.Indefinitely)
            assertEquals(if (stolen) 1 else 0, activatedOf(thief))
        }
    }

    // ---- Feral Nacatl (Wild Nacatl)

    // CR 611.3a, 613.4c, 305.6: one land of both types serves both abilities, two Mountains only one; another player's lands don't count
    @Test
    fun theNacatlGrowsWithItsLands() {
        for ((own, size) in listOf(
            emptyList<String>() to 1, listOf("Mountain") to 2, listOf("Plains") to 2, listOf("Mountain", "Mountain") to 2,
            listOf("Mountain", "Plains") to 3, listOf(ridge) to 3,
        )) scenario {
            alice.battlefield(nacatl, *own.toTypedArray())
            bob.battlefield("Mountain", "Plains")
            expect { listOf(nacatl.power, nacatl.toughness) shouldBe listOf(size, size) }
        }
    }
}
