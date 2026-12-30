package arcanum.engine.sets.reaudit

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.FaceDefinition
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.GameObject
import arcanum.engine.state.TargetRef
import arcanum.engine.view.AbilityOrigin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 53 (from an independent review of the week's fixes), played: negative numbers (CR 107.1b, 119.4b), what a permanent's
 * abilities could produce (CR 106.7), counters put for each of several creatures (CR 608.2f, h, 603.2c), exert under another's control (CR 701.43a),
 * cumulative upkeep's costs paid whole or not at all (CR 702.24a, 118.3) and of a phased-out permanent (CR 702.26b), and trample over planeswalkers
 * (CR 702.19c, e). The cards are invented, with real cards' oracle wording.
 */
class ReauditCr53ScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val age = CounterKind.Named("age")
    private val bear = Cards.invent("Mossy Bear C53", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Shellback Ox C53", "{3}{G}", "Creature — Ox", "", "2/5")

    private fun Scenario.libraries(count: Int = 25) = players.forEach { p -> p.library(*Array(count) { "Island" }) }

    // ---- 1. A negative number of additional counters (CR 107.1b, 614.1c)

    private val adept = Cards.invent("Mutagen Adept C53", "{2}{G}{U}", "Creature — Elf Mutant",
        "Each other creature you control enters with a number of additional +1/+1 counters on it equal to this creature's power and as a Mutant in addition to its other types.", "2/4")
    private val shrink = Cards.invent("Sapping Fog C53", "{B}", "Instant", "Target creature gets -4/-0 until end of turn.")
    private val sapling = Cards.invent("Knotted Sapling C53", "{1}{G}", "Creature — Plant", "This creature enters with two +1/+1 counters on it.", "1/1")
    private val planting = Cards.invent("Rooted Planting C53", "{1}{G}", "Sorcery", "Create a token that's a copy of target creature.")

    private fun Scenario.token(): GameObject = state.battlefield.map { state.objOrThrow(it) }.single { it.isToken }

    // CR 107.1b: a power of -2 adds no counter, and takes none of the token's own
    @Test
    fun aNegativeNumberOfAdditionalCountersTakesNoneAway() = scenario(players = 3) {
        alice.battlefield(adept, sapling)
        alice.hand(planting)
        bob.hand(shrink)
        alice.passes()
        bob.castsWithoutCosts(shrink, target = adept)
        playOut()
        expect { adept.power shouldBe -2 }
        alice.castsWithoutCosts(planting, target = sapling)
        playOut()
        assertEquals(2, token().counters(p1p1))
    }

    // ---- 2. "Pay any amount of life" with a life total below 0 (CR 107.1b, 119.4b)

    private val seraph = Cards.invent("Undying Seraph C53", "{7}", "Artifact Creature — Angel", "You can't lose the game and your opponents can't win the game.", "4/4")
    private val collector = Cards.invent("Tithe Collector C53", "{W}{B}", "Creature — Human Advisor",
        "When this creature enters, pay any amount of life. Target opponent reveals that many cards from their hand. You choose one of them and exile it.", "2/2")

    @Test
    fun anyAmountOfLifeIsNoneBelowZero() = scenario(players = 3) {
        libraries()
        alice.battlefield(seraph)
        alice.life = -3
        alice.hand(collector)
        carol.hand(bear, ox)
        alice.castsWithoutCosts(collector)
        allPass()
        answer(Answer.Targets(listOf(TargetRef.Player(carol.id))))
        allPass()
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
        assertEquals(-3, alice.life)
        assertEquals(2, carol.hand.size)
    }

    // ---- 3. What a permanent could produce: with any ability of it (CR 106.7)

    private val relicstead = Cards.invent("Crumbling Homestead C53", null, "Land", """
        This land enters tapped.
        When this land enters, add one mana of any color.
        {T}: Add {C}.
    """)
    private val pool = Cards.invent("Mirror Pool C53", null, "Land", "{T}: Add one mana of any type that a land you control could produce.")
    private val salvage = Cards.invent("Salvage Rite C53", "{B}{G}", "Enchantment", "Sacrifice a land: Add one mana of any type the sacrificed land could produce.")
    private val rift = Cards.invent("Hollow Rift C53", "{1}{R}", "Sorcery", "Destroy target land that could produce {G}.")
    private val vale = Cards.invent("Twilit Vale C53", null, "Land", """
        When this land enters, if you control a Swamp, add {B}.
        {T}: Add {C}.
    """)

    // CR 106.7: its triggered ability would add mana of any color if it resolved now
    @Test
    fun whatATriggeredAbilityAddsCouldBeProduced() = scenario(players = 3) {
        alice.battlefield(relicstead, pool)
        alice.activates(pool)
        val d = decision<Decision.ChooseColor>()
        assertEquals(Color.all.toSet(), d.among.toSet())
        assertTrue(d.colorless)
        answer(Answer.ColorChoice(Color.Red))
        assertEquals(listOf<Color?>(Color.Red), alice.pool.map { it.color })
    }

    @Test
    fun whatASacrificedLandsTriggeredAbilityAddsCouldBeProduced() = scenario {
        alice.battlefield(relicstead, salvage)
        alice.activates(salvage)
        assertEquals(Color.all.toSet(), decision<Decision.ChooseColor>().among.toSet())
    }

    // CR 106.7: "land that could produce {G}" is such a land too, and one with only {C} isn't
    @Test
    fun aLandThatCouldProduceAColorByItsTrigger() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(rift)
        bob.battlefield(relicstead, vale, "Island")
        alice.casts(rift)
        assertEquals(listOf(target(relicstead)), decision<Decision.Targets>().options)
    }

    // CR 106.7, 603.4: with its "if" not true now, the ability would add nothing
    @Test
    fun aTriggeredAbilityWhoseConditionFailsCouldProduceNothing() {
        listOf("Swamp" to setOf(Color.Black), "Forest" to setOf(Color.Green)).forEach { (land, colors) ->
            scenario {
                alice.battlefield(vale, pool, land)
                alice.activates(pool)
                val d = decision<Decision.ChooseColor>()
                assertEquals(colors, d.among.toSet())
                assertTrue(d.colorless)
            }
        }
    }

    // ---- 4. Counters put on each of several creatures (CR 608.2f, h, 603.2c)

    private val cub = Cards.invent("Den Cub C53", "{1}{G}", "Creature — Cat", "", "2/2")
    private val alpha = Cards.invent("Packmate Alpha C53", "{1}{G}", "Creature — Wolf",
        "This creature gets +2/+2 as long as you control another creature with power 4 or greater.", "1/1")
    private val banner = Cards.invent("Clan Banner C53", "{2}{W}", "Enchantment", "Creatures you control get +1/+1.")
    private val ledger = Cards.invent("Ledger of Growth C53", "{1}{G}", "Enchantment", "Whenever you put one or more +1/+1 counters on one or more creatures you control, you gain 1 life.")
    private val regent = Cards.invent("Regent of the Hunt C53", "{2}{G}", "Creature — Elf Warrior",
        "Whenever this creature attacks, for each creature you control with power greater than that creature's base power, put a number of +1/+1 counters on that creature equal to the difference.", "1/1")

    // CR 608.2f, h: every difference is found before any counter is put; CR 603.2c: they are one event
    @Test
    fun theCountersOfEachCreatureAreFoundAndPutTogether() = scenario(players = 3) {
        libraries()
        alice.battlefield(cub, alpha, banner, ledger, regent)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(regent), TargetRef.Player(carol.id)))))
        playOut()
        expect {
            cub.counters(p1p1) shouldBe 1
            alpha.counters(p1p1) shouldBe 1
            regent.counters(p1p1) shouldBe 1
            alice.life shouldBe 21
        }
    }

    // ---- 5. Exert (CR 701.43a, 502.3)

    private val charger = Cards.invent("Hornsworn Charger C53", "{2}{R}", "Creature — Minotaur Warrior",
        "You may exert this creature as it attacks. When you do, it gets +2/+0 until end of turn. (An exerted creature won't untap during your next untap step.)", "3/3")
    private val wrath = Cards.invent("Borrowed Wrath C53", "{2}{R}", "Sorcery",
        "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.")
    private val muse = Cards.invent("Seedwatch Muse C53", "{3}{G}{G}", "Creature — Spirit", "Untap all permanents you control during each other player's untap step.", "3/3")

    /** Alice borrows Bob's [charger] and exerts it attacking Carol; to Bob's turn, where it is untapped; Bob attacks Carol with it. */
    private fun Scenario.borrowedAndExerted() {
        libraries()
        bob.battlefield(charger, muse)
        alice.hand(wrath)
        alice.castsWithoutCosts(wrath, target = charger)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(charger), TargetRef.Player(carol.id), paying = listOf(AbilityOrigin.Printed(0, 0))))))
        playOut()
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        expect { charger.tapped shouldBe false }
        perform(Input.DeclareAttackers(bob.id, listOf(Attack(card(charger), TargetRef.Player(carol.id)))))
    }

    // CR 701.43a: it was exerted not to untap during Alice's next untap step, whoever controls it then; in Carol's before it, the Muse untaps it
    @Test
    fun anExertedPermanentStaysTappedInTheExertersUntapStepUnderAnother() = scenario(players = 3) {
        borrowedAndExerted()
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { charger.tapped shouldBe false }
        change(arcanum.engine.change.Changes.tap(state, card(charger), tapped = true))
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect {
            charger.tapped shouldBe true
            charger.controller shouldBe bob.id
        }
        // over with that step
        advanceTo(TurnStep.Upkeep, turn = 5)
        expect { charger.tapped shouldBe false }
    }

    // ---- 6, 7. Cumulative upkeep is paid whole or not at all (CR 702.24a, 118.3, 119.4)

    private val elder = Cards.invent("Draining Elder C53", "{2}{G}", "Creature — Treefolk", "Cumulative upkeep—Remove two +1/+1 counters from a creature you control.", "5/5")
    private val tollkeeper = Cards.invent("Grim Tollkeeper C53", "{2}{B}", "Creature — Horror", "Cumulative upkeep—Discard a card or pay 2 life.", "4/4")
    private val lender = Cards.invent("Coin Lender C53", "{2}{B}", "Creature — Human", "Cumulative upkeep—Discard a card or pay {2}.", "4/4")

    private fun Scenario.upkeepOf(player: ScenarioPlayer) {
        turn(number = 2, active = player)
        beginStep(TurnStep.Upkeep, player)
    }

    // CR 118.3: the same two counters don't pay twice, and none of it is paid
    @Test
    fun twoCountersDontPayForTwoAgeCounters() = scenario {
        libraries()
        alice.battlefield(elder, counters = listOf(age to 1))
        alice.battlefield(bear, counters = listOf(p1p1 to 2))
        upkeepOf(alice)
        playOut(bear)
        expect {
            alice.graveyard has elder
            bear.counters(p1p1) shouldBe 2
        }
    }

    // CR 702.24a: two from each of two creatures, or four from one
    @Test
    fun twoCountersForEachAgeCounter() {
        scenario {
            libraries()
            alice.battlefield(elder, counters = listOf(age to 1))
            alice.battlefield(bear, ox, counters = listOf(p1p1 to 3))
            upkeepOf(alice)
            playOut(bear, ox)
            expect {
                alice.battlefield has elder
                bear.counters(p1p1) + ox.counters(p1p1) shouldBe 2
            }
        }
        scenario {
            libraries()
            alice.battlefield(elder, counters = listOf(age to 1))
            alice.battlefield(bear, counters = listOf(p1p1 to 4))
            upkeepOf(alice)
            playOut(bear)
            expect {
                alice.battlefield has elder
                bear.counters(p1p1) shouldBe 0
            }
        }
    }

    // CR 119.4, 702.24a: 3 life don't pay 2 life twice
    @Test
    fun lifeForOneAgeCounterDoesntPayForTwo() = scenario {
        libraries()
        alice.battlefield(tollkeeper, counters = listOf(age to 1))
        alice.life = 3
        upkeepOf(alice)
        playOut(options = listOf("life"))
        assertTrue(pending == null && state.stack.isEmpty())
        assertEquals(3, alice.life)
        expect { alice.graveyard has tollkeeper }
    }

    // CR 702.24a: each choice on its own, only what can be paid with the rest offered: one card and 3 life are one of each
    @Test
    fun aCardAndLifePayForTwoAgeCounters() = scenario {
        libraries()
        alice.battlefield(tollkeeper, counters = listOf(age to 1))
        alice.life = 3
        alice.hand(bear)
        upkeepOf(alice)
        allPass()
        answer(Answer.YesNo(true))
        val d = decision<Decision.ChooseOption>()
        assertEquals(2, d.options.size)
        // the choices are made before anything is paid
        answer(Answer.Option(d.options.single { "life" in it }))
        playOut(bear)
        assertTrue(pending == null && state.stack.isEmpty())
        assertEquals(1, alice.life)
        expect {
            alice.battlefield has tollkeeper
            alice.graveyard has bear
        }
    }

    // CR 118.3: two lands pay {2} once, not twice; four pay both together
    @Test
    fun theManaForEveryAgeCounterIsNeeded() {
        listOf(2 to false, 4 to true).forEach { (lands, kept) ->
            scenario {
                libraries()
                alice.battlefield(lender, counters = listOf(age to 1))
                alice.battlefield(*Array(lands) { "Island" })
                upkeepOf(alice)
                playOut(options = listOf("{2}"))
                assertTrue(pending == null && state.stack.isEmpty())
                assertEquals(kept, card(lender) in state.battlefield)
                assertEquals(if (kept) lands else 0, state.battlefield.count { state.objOrThrow(it).tapped })
            }
        }
    }

    // ---- 8. Cumulative upkeep of a phased-out permanent (CR 702.24a, 702.26b, d, 603.4)

    private val golem = Cards.invent("Hoarding Golem C53", "{3}", "Artifact Creature — Golem", "Cumulative upkeep—Discard a card.", "4/4")
    private val fade = Cards.invent("Fade Aside C53", "{U}", "Instant", "Target creature phases out.")

    // CR 702.26d: treated as though it's not on the battlefield, so the "if" is false and nothing is asked
    @Test
    fun cumulativeUpkeepDoesNothingWhilePhasedOut() = scenario {
        libraries()
        alice.battlefield(golem, counters = listOf(age to 2))
        alice.hand(bear, ox, cub)
        bob.hand(fade)
        upkeepOf(alice)
        alice.passes()
        bob.castsWithoutCosts(fade, target = golem)
        playOut(bear, ox, cub)
        assertTrue(pending == null && state.stack.isEmpty())
        assertEquals(3, alice.hand.size)
        assertEquals(2, state.obj(card(golem))!!.counters(age))
    }

    // ---- 9, 10. Trample over planeswalkers (CR 702.19c, e)

    private val overWalkers = "Trample over planeswalkers (This creature can deal excess combat damage to the controller of the planeswalker it's attacking.)"
    private val hornbeast = Cards.invent("Rampaging Hornbeast C53", "{3}{G}", "Creature — Beast", overWalkers, "3/3")
    private val hornlord = Cards.invent("Towering Hornlord C53", "{5}{G}", "Creature — Beast", overWalkers, "9/9")
    private val stinger = Cards.invent("Venom Hornet C53", "{3}{G}", "Creature — Insect", "Deathtouch\n$overWalkers", "5/5")
    private val trampler = Cards.invent("Plain Trampler C53", "{3}{G}", "Creature — Beast", "Trample", "3/3")
    private val pia = Cards.invent("Pia, Tide Warden C53", "{2}{U}", "Legendary Planeswalker — Pia", "[+1]: Draw a card.", loyalty = "3")
    /** "Planeswalkers you control are 4/4 creatures in addition to their other types." (by hand: the parser doesn't read it) */
    private val halls = Cards.define("Waking Halls C53", CardDefinition(Layout.Normal, listOf(FaceDefinition("Waking Halls C53", types = listOf(CardType.Enchantment),
        abilities = listOf(Ability.Static(listOf(Mechanic.SetTypes(add = listOf(CardType.Creature)), Mechanic.SetPowerToughness(Value.Fixed(4), Value.Fixed(4))),
            affects = Affected.Objects(Objects.Each(ObjectFilter.And(listOf(ObjectFilter.Type(CardType.Planeswalker), ObjectFilter.ControlledBy(PlayerFilter.You)))))))))))
    private val recall = Cards.invent("Tidal Recall C53", "{U}", "Instant", "Return target nonland permanent to its owner's hand.")

    private fun you(p: ScenarioPlayer): TargetRef = TargetRef.Player(p.id)
    private fun Scenario.loyalty(n: Int = 3) = bob.battlefield(pia, counters = listOf(CounterKind.Loyalty to n))

    /** Alice attacks Bob's Pia with [attacker]; Bob makes [blocks], then casts [recall] on her if [recalled]; to the damage. */
    private fun Scenario.attackPia(attacker: String, vararg blocks: Pair<String, String>, recalled: Boolean = false) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(attacker, defender = pia)
        advanceTo(TurnStep.DeclareBlockers)
        if (blocks.isNotEmpty() || state.priority.holder == null) bob.blocks(*blocks)
        if (recalled) {
            alice.passes()
            bob.castsWithoutCosts(recall, target = pia)
            resolve()
        }
        allPass()
    }

    // CR 702.19c: a planeswalker that is a 4/4 creature too is trampled over with its loyalty's worth of damage
    @Test
    fun aCreaturePlaneswalkerIsTrampledOver() = scenario(players = 3) {
        libraries()
        alice.battlefield(hornlord)
        loyalty()
        bob.battlefield(halls)
        attackPia(hornlord)
        val d = decision<Decision.Divide>()
        assertEquals(listOf(Share(target(pia), 3)), d.lethal)
        assertFails { answer(Answer.Division(listOf(Share(target(pia), 2), Share(you(bob), 7)))) }
        answer(Answer.Division(listOf(Share(target(pia), 3), Share(you(bob), 6))))
        assertEquals(14, bob.life)
        assertEquals(20, carol.life)
    }

    // CR 702.19c, 702.2c: deathtouch makes any damage lethal to a creature, but the planeswalker needs damage equal to its loyalty
    @Test
    fun deathtouchDoesntShortenAPlaneswalkersLoyalty() = scenario {
        libraries()
        alice.battlefield(stinger)
        loyalty()
        bob.battlefield(halls, ox)
        attackPia(stinger, ox to stinger)
        assertEquals(setOf(Share(target(ox), 1), Share(target(pia), 3)), decision<Decision.Divide>().lethal.toSet())
        assertFails { answer(Answer.Division(listOf(Share(target(ox), 1), Share(target(pia), 1), Share(you(bob), 3)))) }
        answer(Answer.Division(listOf(Share(target(ox), 1), Share(target(pia), 3), Share(you(bob), 1))))
        assertEquals(19, bob.life)
    }

    // CR 702.19b, c: blocking the creature that attacks it, it needs both lethal damage and its loyalty's worth
    @Test
    fun aPlaneswalkerBlockingItsAttackerNeedsBoth() {
        listOf(3 to 4, 6 to 6).forEach { (loyalty, needed) ->
            scenario {
                libraries()
                alice.battlefield(hornlord)
                loyalty(loyalty)
                bob.battlefield(halls)
                attackPia(hornlord, pia to hornlord)
                val d = decision<Decision.Divide>()
                assertEquals(listOf(Share(target(pia), needed)), d.lethal)
                assertFails { answer(Answer.Division(listOf(Share(target(pia), needed - 1), Share(you(bob), 10 - needed)))) }
                answer(Answer.Division(listOf(Share(target(pia), needed), Share(you(bob), 9 - needed))))
                assertEquals(20 - (9 - needed), bob.life)
            }
        }
    }

    // CR 702.19e: unblocked, all of it to the defending player once the planeswalker is gone
    @Test
    fun theDefendingPlayerIsDealtTheDamageOnceThePlaneswalkerIsGone() = scenario(players = 3) {
        libraries()
        alice.battlefield(hornbeast)
        loyalty()
        bob.hand(recall)
        attackPia(hornbeast, recalled = true)
        assertNull(pending)
        assertEquals(17, bob.life)
        assertEquals(20, carol.life)
    }

    // CR 702.19e: blocked, what is beyond lethal damage to the blockers
    @Test
    fun theDefendingPlayerIsDealtTheExcessOnceThePlaneswalkerIsGone() = scenario {
        libraries()
        alice.battlefield(hornlord)
        loyalty()
        bob.battlefield(ox)
        bob.hand(recall)
        attackPia(hornlord, ox to hornlord, recalled = true)
        assertFails { answer(Answer.Division(listOf(Share(target(ox), 4), Share(you(bob), 5)))) }
        answer(Answer.Division(listOf(Share(target(ox), 5), Share(you(bob), 4))))
        assertEquals(16, bob.life)
    }

    // CR 702.19f, 506.4c: with trample alone, none of it
    @Test
    fun plainTrampleDealsNothingOnceThePlaneswalkerIsGone() = scenario {
        libraries()
        alice.battlefield(trampler)
        loyalty()
        bob.hand(recall)
        attackPia(trampler, recalled = true)
        assertNull(pending)
        assertEquals(20, bob.life)
    }
}
