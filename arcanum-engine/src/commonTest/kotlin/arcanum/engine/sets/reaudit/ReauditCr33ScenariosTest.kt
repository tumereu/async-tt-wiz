package arcanum.engine.sets.reaudit

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.FaceDefinition
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.TurnStep
import arcanum.api.Zone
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
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 33, played: who pays ward's cost for an ability that is gone (CR 702.21a), damage assigned with trample over planeswalkers
 * (CR 702.19c, 510.1e), rampage with no blocker left (CR 702.23a), a creature put onto the battlefield blocking a band (CR 702.22h), cumulative
 * upkeep's condition and its choices for each counter (CR 702.24a) and amplify (CR 702.38a, 614.12). The cards are invented, with real cards'
 * oracle wording.
 */
class ReauditCr33ScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val age = CounterKind.Named("age")
    private val bear = Cards.invent("Mossy Bear C33", "{1}{G}", "Creature — Bear", "", "2/2")
    private val unsummon = Cards.invent("Tidal Recall C33", "{U}", "Instant", "Return target creature to its owner's hand.")

    private fun Scenario.libraries(count: Int = 25) = players.forEach { p -> p.library(*Array(count) { "Island" }) }

    /** Plays the Stack out, choosing [targets] and answering each "may" with [say]; the players asked. */
    private fun Scenario.asked(vararg targets: String, say: (Decision.May) -> Boolean = { false }): List<PlayerId> {
        val asked = mutableListOf<PlayerId>()
        var guard = 60
        while (guard-- > 0) when (val d = pending) {
            is Decision.May -> { asked += d.player; answer(Answer.YesNo(say(d))) }
            is Decision.Targets -> answer(Answer.Targets(targets.map { target(it) }))
            is Decision.OrderTriggers -> answer(Answer.Order(d.triggers.map { it.index }))
            null -> if (state.stack.isEmpty()) return asked else allPass()
            else -> return asked
        }
        return asked
    }

    // ---- 1. Ward's payer, once the ability is gone (CR 702.21a)

    private val stag = Cards.invent("Glimmer Stag C33", "{2}{W}", "Creature — Elk", "Ward—Pay 2 life.", "2/2")
    private val charm = Cards.invent("Veil Charm C33", "{1}", "Artifact — Equipment", "Equipped creature has ward—Pay 2 life.\nEquip {1}")
    private val thrower = Cards.invent("Sparkthrower C33", "{1}{R}", "Creature — Goblin", "When this creature enters, it deals 2 damage to target creature.", "2/2")
    private val twins = Cards.invent("Twin Sparkthrower C33", "{1}{R}", "Creature — Goblin",
        "When this creature enters, it deals 1 damage to each of up to two target creatures.", "2/2")

    // CR 702.21a: "that player" is Alice, who controlled the ability, also once the first ward has countered it
    @Test
    fun wardAsksOnlyThePlayerWhoControlledTheAbility() = scenario(players = 3) {
        libraries()
        bob.battlefield(stag, charm)
        attach(charm, stag)
        alice.hand(thrower)
        alice.castsWithoutCosts(thrower)
        assertEquals(listOf(alice.id, alice.id), asked(stag))
        assertEquals(20, bob.life)
        expect { bob.battlefield has stag }
    }

    // CR 702.21a, 101.4: the wards of two players' creatures, one ability: neither of them is asked
    @Test
    fun wardsOfTwoPlayersAskOnlyTheAbilitysController() = scenario(players = 3) {
        val other = Cards.invent("Shimmer Hart C33", "{2}{W}", "Creature — Elk", "Ward—Pay 2 life.", "2/2")
        libraries()
        bob.battlefield(stag)
        carol.battlefield(other)
        alice.hand(twins)
        alice.castsWithoutCosts(twins)
        val asked = asked(stag, other)
        assertEquals(listOf(alice.id, alice.id), asked)
        assertEquals(20, bob.life)
        assertEquals(20, carol.life)
    }

    // ---- 2, 3. Trample over planeswalkers (CR 702.19c, 510.1e)

    private val hornbeast = Cards.invent("Rampaging Hornbeast C33", "{3}{G}", "Creature — Beast",
        "Trample over planeswalkers (This creature can deal excess combat damage to the controller of the planeswalker it's attacking.)", "3/3")
    private val hornlord = Cards.invent("Towering Hornlord C33", "{5}{G}", "Creature — Beast",
        "Trample over planeswalkers (This creature can deal excess combat damage to the controller of the planeswalker it's attacking.)", "9/9")
    private val ox = Cards.invent("Shellback Ox C33", "{3}{G}", "Creature — Ox", "", "2/5")
    private val pia = Cards.invent("Pia, Tide Warden C33", "{2}{U}", "Legendary Planeswalker — Pia", "[+1]: Draw a card.", loyalty = "3")

    /** Alice attacks Bob's Pia with [attackers]; Bob makes [blocks]; to the first damage decision or the end of combat damage. */
    private fun Scenario.attackPia(attackers: List<String>, vararg blocks: Pair<String, String>) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(*attackers.toTypedArray(), defender = pia)
        advanceTo(TurnStep.DeclareBlockers)
        if (blocks.isNotEmpty() || state.priority.holder == null) bob.blocks(*blocks)
        allPass()
    }

    // CR 702.19c: with less than lethal damage for its blocker, none reaches the planeswalker
    @Test
    fun theBlockerNeedsLethalDamageBeforeThePlaneswalker() = scenario {
        libraries()
        alice.battlefield(hornbeast)
        bob.battlefield(ox)
        bob.battlefield(pia, counters = listOf(CounterKind.Loyalty to 3))
        attackPia(listOf(hornbeast), ox to hornbeast)
        if (pending is Decision.Divide) {
            assertFails { answer(Answer.Division(listOf(Share(target(pia), 3)))) }
            answer(Answer.Division(listOf(Share(target(ox), 3))))
        }
        assertEquals(3, state.obj(card(pia))?.counters(CounterKind.Loyalty))
        assertEquals(3, state.obj(card(ox))?.damage)
    }

    // CR 702.19c: the excess to the planeswalker, and only what is beyond its loyalty to its controller
    @Test
    fun theExcessGoesToThePlaneswalkerThenItsController() = scenario(players = 3) {
        libraries()
        alice.battlefield(hornlord)
        bob.battlefield(ox)
        bob.battlefield(pia, counters = listOf(CounterKind.Loyalty to 3))
        attackPia(listOf(hornlord), ox to hornlord)
        decision<Decision.Divide>()
        assertFails { answer(Answer.Division(listOf(Share(target(ox), 4), Share(target(pia), 5)))) }
        assertFails { answer(Answer.Division(listOf(Share(target(ox), 5), Share(target(pia), 2), Share(TargetRef.Player(bob.id), 2)))) }
        answer(Answer.Division(listOf(Share(target(ox), 5), Share(target(pia), 3), Share(TargetRef.Player(bob.id), 1))))
        assertEquals(19, bob.life)
        expect { bob.graveyard has pia }
    }

    // CR 702.19c, 510.1e: the other attacker's damage to the planeswalker counts, in whichever order they were declared
    @Test
    fun anotherAttackersDamageToThePlaneswalkerCounts() {
        listOf(listOf(hornbeast, bear), listOf(bear, hornbeast)).forEach { attackers ->
            scenario {
                libraries()
                alice.battlefield(hornbeast, bear)
                bob.battlefield(pia, counters = listOf(CounterKind.Loyalty to 4))
                attackPia(attackers)
                val d = decision<Decision.Divide>()
                assertEquals(card(hornbeast), d.source)
                answer(Answer.Division(listOf(Share(target(pia), 2), Share(TargetRef.Player(bob.id), 1))))
                assertEquals(19, bob.life)
                expect { bob.graveyard has pia }
            }
        }
    }

    // ---- 5. Rampage with no creature blocking it any more (CR 702.23a)

    private val brute = Cards.invent("Stampeding Brute C33", "{3}{R}", "Creature — Beast", "Rampage 3", "3/3")
    private val altar = Cards.invent("Bone Altar C33", "{1}{B}", "Artifact", "Sacrifice a creature: You gain 1 life.")

    // CR 702.23a, b, 107.1b: no creature is beyond the first: +0/+0 (it was right before: CR fixes 30)
    @Test
    fun rampageGivesNothingOnceItsBlockerIsGone() = scenario {
        libraries()
        alice.battlefield(brute)
        bob.battlefield(bear, altar)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(brute)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bear to brute)
        alice.passes()
        bob.activates(altar, choosing = listOf(bear))
        playOut()
        assertTrue(state.stack.isEmpty() && pending == null)
        assertEquals(21, bob.life)
        expect {
            alice.battlefield has brute
            brute.power shouldBe 3
        }
    }

    // ---- 6. A creature put onto the battlefield blocking a member of a band (CR 702.22h)

    private val knight = Cards.invent("Shield Knight C33", "{1}{W}", "Creature — Human Knight", "Banding", "2/2")
    private val ogre = Cards.invent("Big Ogre C33", "{4}{R}", "Creature — Ogre", "", "5/5")
    private val wall = Cards.invent("Stone Wall C33", "{2}", "Creature — Wall", "", "0/6")
    private val shifter = Cards.invent("Mirage Shifter C33", "{2}{U}", "Creature — Illusion",
        "Whenever this creature blocks a creature, you may return this creature to its owner's hand. If you do, you may put a creature card from your hand onto the battlefield blocking that creature.",
        "1/1")

    // CR 702.22h, 509.4: it blocks the whole band, whose damage kills it
    @Test
    fun aCreatureEnteringBlockingABandMemberBlocksTheBand() = scenario {
        libraries()
        alice.battlefield(knight, ogre)
        bob.battlefield(shifter)
        bob.hand(wall)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(knight, ogre).map { Attack(card(it), TargetRef.Player(bob.id), band = 1) }))
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(shifter to knight)
        playOut(wall)
        assertEquals(setOf(card(knight), card(ogre)), state.combat!!.blockers.single { it.id == card(wall) }.attackers.toSet())
        advanceTo(TurnStep.CombatDamage)
        while (pending is Decision.Divide) divideAsSuggested()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.graveyard has wall
            bob.life shouldBe 20
        }
    }

    // ---- 7. Cumulative upkeep: "if this permanent is on the battlefield" (CR 702.24a, 603.4)

    private val golem = Cards.invent("Hoarding Golem C33", "{3}", "Artifact Creature — Golem", "Cumulative upkeep—Discard a card.", "4/4")

    /** To [player]'s upkeep, their trigger on the Stack. */
    private fun Scenario.upkeepOf(player: ScenarioPlayer) {
        turn(number = 2, active = player)
        beginStep(TurnStep.Upkeep, player)
    }

    // CR 702.24a: returned to its owner's hand in response: nothing is asked and nothing discarded
    @Test
    fun cumulativeUpkeepDoesNothingOnceItHasLeft() = scenario {
        libraries()
        alice.battlefield(golem, counters = listOf(age to 2))
        alice.hand(bear, ox, ogre)
        bob.battlefield("Island")
        bob.hand(unsummon)
        upkeepOf(alice)
        assertEquals(1, state.stack.size)
        alice.passes()
        bob.casts(unsummon, target = golem)
        assertEquals(emptyList(), asked(say = { true }))
        expect {
            alice.hand.size shouldBe 4
            alice.graveyard.size shouldBe 0
        }
    }

    // ---- 8, 9. Cumulative upkeep: each choice made separately for each age counter (CR 702.24a)

    private val ancient = Cards.invent("Sapping Ancient C33", "{2}{G}", "Creature — Treefolk",
        "Cumulative upkeep—Remove a +1/+1 counter from a creature you control.", "5/5")
    private val idol = Cards.invent("Tidewatch Idol C33", "{2}{U}", "Artifact", "Cumulative upkeep—Untap a tapped creature you control.")

    // CR 702.24a: a counter from each of two creatures pays for two age counters
    @Test
    fun aCounterFromADifferentCreatureForEachAgeCounter() = scenario {
        libraries()
        alice.battlefield(ancient, counters = listOf(age to 1))
        alice.battlefield(bear, ox, counters = listOf(p1p1 to 1))
        upkeepOf(alice)
        playOut(bear, ox)
        expect {
            alice.battlefield has ancient
            bear.counters(p1p1) shouldBe 0
            ox.counters(p1p1) shouldBe 0
            ancient.counters(age) shouldBe 2
        }
    }

    // CR 702.24a, 118.3: with one counter among them for two age counters the whole can't be paid, so none of it is
    @Test
    fun oneCounterDoesntPayForTwoAgeCounters() = scenario {
        libraries()
        alice.battlefield(ancient, counters = listOf(age to 1))
        alice.battlefield(bear, counters = listOf(p1p1 to 1))
        upkeepOf(alice)
        playOut(bear)
        expect {
            alice.graveyard has ancient
            bear.counters(p1p1) shouldBe 1
        }
    }

    // CR 702.24a: untapping a creature for each age counter
    @Test
    fun untappingACreatureForEachAgeCounter() = scenario {
        libraries()
        alice.battlefield(idol, counters = listOf(age to 1))
        alice.battlefield(bear, ox, ogre, tapped = true)
        // Before Alice's untap step they would untap: straight to the upkeep
        upkeepOf(alice)
        playOut(bear, ox)
        expect { alice.battlefield has idol }
        assertEquals(listOf(false, false, true), listOf(bear, ox, ogre).map { state.obj(card(it))!!.tapped })
    }

    // CR 702.24a, 118.3: one tapped creature can't be untapped twice
    @Test
    fun oneTappedCreatureDoesntPayTwice() = scenario {
        libraries()
        alice.battlefield(idol, counters = listOf(age to 1))
        alice.battlefield(bear, tapped = true)
        upkeepOf(alice)
        playOut(bear)
        expect { alice.graveyard has idol }
        assertEquals(true, state.obj(card(bear))!!.tapped)
    }

    // ---- 10-12. Amplify (CR 702.38a, 614.12, 614.13a, 707.5)

    private val amplifier = Cards.invent("Ridge Amplifier C33", "{1}{R}", "Creature — Goblin",
        "Amplify 1 (As this creature enters, put a +1/+1 counter on it for each Goblin card you reveal in your hand.)", "2/2")
    private val lookout = Cards.invent("Goblin Lantern C33", "{R}", "Creature — Goblin", "", "1/1")
    private val digger = Cards.invent("Goblin Digger C33", "{R}", "Creature — Goblin", "", "1/2")
    private val elf = Cards.invent("Bramble Elf C33", "{G}", "Creature — Elf", "", "1/1")
    private val mime = Cards.invent("Mirror Mime C33", "{3}{U}", "Creature — Shapeshifter", "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val twinning = Cards.invent("Twinning Rite C33", "{2}{U}", "Sorcery", "Create a token that's a copy of target creature you control.")
    private val summons = Cards.invent("Grove Summons C33", "{3}{G}", "Sorcery", "Put any number of permanent cards from your hand onto the battlefield.")
    private val banner = Cards.invent("Elfhame Banner C33", "{2}", "Artifact", "Creatures you control are Elves in addition to their other types.")
    /** "Cards in graveyards lose all abilities." (by hand: the parser doesn't read it) */
    private val jailer = Cards.define("Crypt Jailer C33", CardDefinition(Layout.Normal, listOf(FaceDefinition("Crypt Jailer C33", types = listOf(CardType.Enchantment),
        abilities = listOf(Ability.Static(listOf(Mechanic.LoseAbilities()), affects = Affected.Objects(Objects.Each(ObjectFilter.And(listOf(
            ObjectFilter.InZone(Zone.Graveyard), ObjectFilter.Category(ObjectCategory.Card)))))))))))
    private val raise = Cards.invent("Tomb Summons C33", "{3}{B}", "Sorcery", "Put target creature card from a graveyard onto the battlefield under your control.")

    /** The names of the cards amplify offers to reveal. */
    private fun Scenario.offered(): Set<String?> = decision<Decision.ChooseObjects>().options.map { nameOf(state.obj(it)!!) }.toSet()

    // CR 702.38a, 707.5: entering as a copy of it
    @Test
    fun aCreatureEnteringAsACopyAmplifies() = scenario {
        libraries()
        alice.battlefield(amplifier)
        alice.hand(mime, lookout, digger)
        alice.castsWithoutCosts(mime)
        allPass()
        alice.chooses(amplifier)
        assertEquals(setOf<String?>(lookout, digger), offered())
        alice.chooses(lookout, digger)
        assertEquals(1, state.battlefield.count { view()[it]?.power == 4 })
    }

    // CR 702.38a, 707.5, 111.10: a token copy of it
    @Test
    fun aTokenCopyAmplifies() = scenario {
        libraries()
        alice.battlefield(amplifier)
        alice.hand(twinning, lookout, digger, elf)
        alice.castsWithoutCosts(twinning, target = amplifier)
        allPass()
        assertEquals(setOf<String?>(lookout, digger), offered())
        alice.chooses(lookout, digger)
        assertEquals(1, state.battlefield.count { view()[it]?.power == 4 })
    }

    // CR 702.38a: a card entering at the same time can't be revealed
    @Test
    fun aCardEnteringWithItCantBeRevealed() = scenario {
        libraries()
        alice.hand(summons, amplifier, lookout, digger)
        alice.castsWithoutCosts(summons)
        allPass()
        alice.chooses(amplifier, lookout)
        assertEquals(setOf<String?>(digger), offered())
        alice.chooses(digger)
        expect {
            amplifier.counters(p1p1) shouldBe 1
            alice.battlefield has lookout
            alice.hand has digger
        }
    }

    // CR 702.38a, 614.12: it will be a Goblin Elf on the battlefield, so an Elf card shares a type with it
    @Test
    fun amplifySharesTheTypesItWillHaveOnTheBattlefield() = scenario {
        libraries()
        alice.battlefield(banner)
        alice.hand(amplifier, elf, bear)
        alice.castsWithoutCosts(amplifier)
        allPass()
        assertEquals(setOf<String?>(elf), offered())
        alice.chooses(elf)
        expect { amplifier.counters(p1p1) shouldBe 1 }
    }

    // CR 614.12, 702.38a: without abilities in the graveyard, it has amplify on the battlefield, so it applies as it enters
    @Test
    fun amplifyAppliesThoughLostInTheGraveyard() = scenario(players = 3) {
        libraries()
        bob.battlefield(jailer)
        carol.graveyard(amplifier)
        alice.hand(raise, lookout)
        alice.castsWithoutCosts(raise, target = amplifier)
        allPass()
        assertEquals(setOf<String?>(lookout), offered())
        alice.chooses(lookout)
        expect { amplifier.counters(p1p1) shouldBe 1 }
    }
}
