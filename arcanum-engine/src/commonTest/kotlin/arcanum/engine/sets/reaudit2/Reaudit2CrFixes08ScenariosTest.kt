package arcanum.engine.sets.reaudit2

import arcanum.api.CardType
import arcanum.api.Cost
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 08 (push 2026-12-22): damage and counters (CR 120, 122) and costs (CR 118, 119), played;
 * each scenario fails before its fix unless its comment says otherwise. The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes08ScenariosTest {
    private val p1p1: CounterKind = CounterKind.PowerToughness(1, 1)
    private val bear = Cards.invent("Grove Cub C08", "{1}{G}", "Creature — Bear", "", "2/2")
    private val brute = Cards.invent("Quarry Brute C08", "{3}{R}", "Creature — Giant", "", "4/4")
    private val slay = Cards.invent("Swift Slaying C08", "{B}", "Instant", "Destroy target creature.")
    private val jolt = Cards.invent("Searing Jolt C08", "{R}", "Instant", "Searing Jolt C08 deals 4 damage to any target.")
    private val library = arrayOf("Island", "Forest", "Plains", "Swamp", "Mountain", "Island")

    private fun Scenario.damage(name: String): Int = state.objOrThrow(card(name)).damage

    // ---- 1. Excess damage of all the sources together (CR 120.4a, 120.10)

    private val jarl = Cards.invent("Frostcrown Jarl C08", "{2}{U}{R}", "Legendary Creature — Giant Wizard",
        "Whenever a creature or planeswalker an opponent controls is dealt excess damage, if a Giant, Wizard, or spell you controlled dealt damage to it this turn, draw a card.",
        "3/3")
    private val ogre = Cards.invent("Cliff Ogre C08", "{2}{R}", "Creature — Giant", "", "3/3")
    private val walker = Cards.invent("Mira of the Vale C08", "{2}{W}", "Legendary Planeswalker — Mira", "[+1]: You gain 1 life.", loyalty = "4")

    // CR 120.10: two attackers deal 6 to a planeswalker with loyalty 4: 2 excess together, though neither alone (3 players)
    @Test
    fun attackersTogetherDealExcessDamageToAPlaneswalker() = scenario(players = 3) {
        alice.battlefield(jarl, ogre)
        alice.library(*library)
        carol.battlefield(walker, counters = listOf(CounterKind.Loyalty to 4))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(jarl, ogre, defender = walker)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            alice.hand.size shouldBe 1
            carol.graveyard has walker
        }
    }

    private val forge = Cards.invent("Forge of Embers C08", "{1}{R}{R}", "Sorcery",
        "Forge of Embers C08 deals 5 damage to target creature, planeswalker, or battle. Look at the top X cards of your library, where X is the excess damage dealt this way. You may exile one of those cards. Put the rest on the bottom of your library in a random order. You may play the exiled card this turn.")
    private val siege = Cards.invent("Siege of the Low Marsh C08", "{2}{R}", "Battle — Siege", "")

    // CR 120.4a: 5 damage to a battle with defense 3 is 2 excess
    @Test
    fun damageBeyondABattlesDefenseIsExcess() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(forge)
        alice.library(*library)
        bob.battlefield(siege, counters = listOf(CounterKind.Defense to 3))
        alice.casts(forge, target = siege)
        resolveAll()
        assertEquals(2, decision<Decision.ChooseObjects>().let { it.options + it.others }.size)
    }

    // CR 120.4a: a planeswalker with loyalty 1 that is a 4/4 creature too: 4 excess for its loyalty, the greatest of the two
    @Test
    fun aCreaturePlaneswalkersExcessIsTheGreatest() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(forge)
        alice.library(*library)
        bob.battlefield(walker, counters = listOf(CounterKind.Loyalty to 1))
        effect(bob, Mechanic.SetTypes(add = listOf(CardType.Creature)), Mechanic.SetPowerToughness(Value.Fixed(4), Value.Fixed(4)), on = listOf(walker))
        alice.casts(forge, target = walker)
        resolveAll()
        assertEquals(4, decision<Decision.ChooseObjects>().let { it.options + it.others }.size)
    }

    // ---- 2. A source of your choice (CR 609.7a, 120.7)

    private val rebuke = Cards.invent("Mirrored Rebuke C08", "{1}{W}", "Instant",
        "The next time a source of your choice would deal damage to you this turn, prevent that damage. When damage is prevented this way, Mirrored Rebuke C08 deals that much damage to that source's controller and you draw that many cards.")
    private val fanatic = Cards.invent("Cinder Zealot C08", "{R}", "Creature — Goblin", "Sacrifice this creature: It deals 2 damage to any target.", "1/1")
    private val wisp = Cards.invent("Bursting Wisp C08", "{R}", "Creature — Elemental", "When this creature dies, it deals 2 damage to each player.", "1/1")

    // already worked (DOM chunk 04): a spell on the Stack
    @Test
    fun aSpellOnTheStackIsASource() = scenario(players = 3) {
        alice.library(*library)
        bob.hand(jolt)
        alice.hand(rebuke)
        bob.castsWithoutCosts(jolt, target = "alice")
        alice.castsWithoutCosts(rebuke)
        resolve()
        alice.chooses(jolt)
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 16
            alice.hand.size shouldBe 4
        }
    }

    // CR 609.7a: the source of an ability on the Stack, sacrificed as its cost, "even if that object is no longer in the zone it used to be in"
    @Test
    fun theSacrificedSourceOfAnAbilityCanBeChosen() = scenario(players = 3) {
        alice.library(*library)
        bob.battlefield(fanatic)
        val source = card(fanatic)
        alice.hand(rebuke)
        carol.battlefield(bear)
        turn(active = bob)
        bob.activates(fanatic, target = "alice")
        alice.castsWithoutCosts(rebuke)
        resolve()
        assertTrue(source in decision<Decision.ChooseObjects>().options)
        alice.answers(Answer.Objects(listOf(source)))
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 18
            alice.hand.size shouldBe 2
        }
    }

    // CR 609.7a, 603.10a: the source of a "when this creature dies" ability on the Stack
    @Test
    fun theDeadSourceOfATriggeredAbilityCanBeChosen() = scenario(players = 3) {
        alice.library(*library)
        bob.battlefield(wisp)
        carol.battlefield(bear)
        val source = card(wisp)
        alice.hand(slay, rebuke)
        alice.castsWithoutCosts(slay, target = wisp)
        resolve()
        alice.castsWithoutCosts(rebuke)
        resolve()
        // the creature that died, not its card in the graveyard, deals the damage
        assertTrue(source in decision<Decision.ChooseObjects>().options)
        alice.answers(Answer.Objects(listOf(source)))
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 16
            carol.life shouldBe 18
        }
    }

    private val charger = Cards.invent("Blazing Charger C08", "{2}{R}", "Creature — Elemental", "When this creature enters, it deals 3 damage to target opponent.", "3/3")

    // CR 609.7a: a permanent spell chosen: the damage of the permanent it becomes is prevented
    @Test
    fun aPermanentSpellIsAlsoThePermanentItBecomes() = scenario(players = 3) {
        alice.library(*library)
        bob.hand(charger)
        alice.hand(rebuke)
        turn(active = bob)
        bob.castsWithoutCosts(charger)
        alice.castsWithoutCosts(rebuke)
        resolve()
        alice.chooses(charger)
        resolve()
        (pending as? Decision.Targets)?.let { bob.answers(Answer.Targets(listOf(target("alice")))) }
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 17
            alice.hand.size shouldBe 3
        }
    }

    // ---- 3. Deathtouch with wither or infect (CR 120.3d, 702.2b, 704.5h)

    private val stalker = Cards.invent("Blightfang Stalker C08", "{1}{B}", "Creature — Horror", """
        Wither, deathtouch
        {T}: This creature deals 1 damage to target creature.
    """, "1/1")
    private val rotter = Cards.invent("Rotfang Lurker C08", "{1}{B}", "Creature — Phyrexian", "Infect, deathtouch", "1/1")

    private val dartfrog = Cards.invent("Venomous Dartfrog C08", "{1}{G}", "Creature — Frog", """
        Deathtouch
        {T}: This creature deals 1 damage to target creature.
    """, "1/1")

    // CR 120.3d, 704.5h: one -1/-1 counter, no damage marked, and destroyed
    @Test
    fun witherWithDeathtouchDestroys() = scenario {
        alice.battlefield(stalker)
        bob.battlefield(brute)
        alice.activates(stalker, target = brute)
        resolveAll()
        expect { bob.graveyard has brute }
    }

    @Test
    fun infectWithDeathtouchDestroysInCombat() = scenario {
        alice.battlefield(rotter)
        bob.battlefield(brute)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(rotter)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(brute to rotter)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect { bob.graveyard has brute }
    }

    // CR 704.5h: "since the last time state-based actions were checked": an indestructible creature that survived the check isn't destroyed
    // when it stops being indestructible later in the turn
    @Test
    fun deathtouchDamageCountsForOneCheckOnly() = scenario {
        alice.battlefield(dartfrog)
        bob.battlefield(brute)
        effect(bob, Mechanic.Indestructible, on = listOf(brute), duration = arcanum.api.Duration.EndOfCombat)
        alice.activates(dartfrog, target = brute)
        resolveAll()
        assertEquals(1, damage(brute))
        advanceTo(TurnStep.PostcombatMain)
        resolveAll()
        expect { bob.battlefield has brute }
    }

    // ---- 4 and 9. Moving counters (CR 122.5)

    private val adept = Cards.invent("Fluxweaver Adept C08", "{1}{U}", "Creature — Human Mutant", """
        This creature enters with two +1/+1 counters on it.
        {1}{U}: Move a +1/+1 counter from this creature onto target creature.
    """, "0/1")
    private val warden = Cards.invent("Heirloom Bat C08", "{1}{W}", "Creature — Bat", "When this creature dies, put its counters on target creature you control.", "2/1")
    private val shackles = Cards.invent("Frozen Shackles C08", "{1}{U}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature can't become untapped and can't have counters put on it.
    """)
    private val bough = Cards.invent("Bountiful Bough C08", "{1}{G}", "Enchantment",
        "If one or more +1/+1 counters would be put on a creature you control, that many plus one +1/+1 counters are put on it instead.")

    // CR 122.5: its source has left: no counter is put
    @Test
    fun nothingMovesFromACreatureThatLeft() = scenario {
        alice.battlefield(bear)
        alice.battlefield(adept, counters = listOf(p1p1 to 2))
        bob.hand(slay)
        alice.activatesWithoutCosts(adept, target = bear)
        bob.castsWithoutCosts(slay, target = adept)
        resolveAll()
        expect { bear.counters(p1p1) shouldBe 0 }
    }

    // CR 122.8: "put its counters on" after it died puts as many as it had (it did before too)
    @Test
    fun itsCountersArePutAfterItDied() = scenario {
        alice.battlefield(bear)
        alice.battlefield(warden, counters = listOf(p1p1 to 2, CounterKind.Stun to 1))
        bob.hand(slay)
        bob.castsWithoutCosts(slay, target = warden)
        resolve()
        if (pending is Decision.Targets) alice.chooses(bear)
        resolveAll()
        expect {
            bear.counters(p1p1) shouldBe 2
            bear.counters(CounterKind.Stun) shouldBe 1
        }
    }

    // CR 122.5: the same object: nothing is removed or put, so nothing replaces it
    @Test
    fun aCounterDoesntMoveOntoItsOwnCreature() = scenario {
        alice.battlefield(bough)
        alice.battlefield(adept, counters = listOf(p1p1 to 2))
        alice.activatesWithoutCosts(adept, target = adept)
        resolveAll()
        expect { adept.counters(p1p1) shouldBe 2 }
    }

    // CR 122.5: the second object can't have counters put on it: none is removed
    @Test
    fun aCounterStaysWhenTheOtherCreatureCantHaveIt() = scenario {
        alice.battlefield(shackles)
        alice.battlefield(adept, counters = listOf(p1p1 to 2))
        bob.battlefield(bear)
        attach(shackles, to = bear)
        alice.activatesWithoutCosts(adept, target = bear)
        resolveAll()
        expect {
            adept.counters(p1p1) shouldBe 2
            bear.counters(p1p1) shouldBe 0
        }
    }

    // ---- 5. Who puts the counters a permanent enters with (CR 122.6a)

    private val raider = Cards.invent("Lopsided Raider C08", "{4}{G}{G}", "Legendary Creature — Phyrexian Praetor", """
        If you would put one or more counters on a permanent or player, put twice that many of each of those kinds of counters on that permanent or player instead.
        If an opponent would put one or more counters on a permanent or player, they put half that many of each of those kinds of counters on that permanent or player instead, rounded down.
    """, "6/6")
    private val recall = Cards.invent("Rift Recall C08", "{1}{W}", "Instant",
        "Exile target creature, then return that card to the battlefield under its owner's control with a +1/+1 counter on it.")

    // CR 122.6a: the controller of the object that enters puts the counter, whoever controls the spell (3 players)
    @Test
    fun theEnteringPermanentsControllerPutsItsCounters() = scenario(players = 3) {
        alice.battlefield(raider, bear)
        bob.hand(recall)
        bob.castsWithoutCosts(recall, target = bear)
        resolveAll()
        expect { bear.counters(p1p1) shouldBe 2 }
    }

    // CR 122.6a: and an opponent's creature Alice returns gets the counter from that opponent
    @Test
    fun anOpponentsPermanentEntersWithHalfItsCounters() = scenario(players = 3) {
        alice.battlefield(raider)
        alice.hand(recall)
        carol.battlefield(bear)
        alice.castsWithoutCosts(recall, target = bear)
        resolveAll()
        expect { bear.counters(p1p1) shouldBe 0 }
    }

    // ---- 7. Untapping as a cost (CR 122.1d, 118.11, 118.3)

    private val sentry = Cards.invent("Riverwheel Sentry C08", "{2}{U}", "Creature — Merfolk", "{Q}: Target creature gets -2/-0 until end of turn.", "2/3")
    private val medium = Cards.invent("Tidepool Mystic C08", "{G}", "Creature — Merfolk Druid", "{Q}: Add {G}.", "1/1")
    private val rouser = Cards.invent("Street Rouser C08", "{G}{W}", "Creature — Elf Citizen", "{T}, Untap a tapped creature you control: You gain 1 life.", "2/2")

    // CR 122.1d, 118.11: the stun counter is removed instead, the cost is paid and it stays tapped
    @Test
    fun aStunnedCreaturePaysTheUntapSymbol() = scenario {
        alice.battlefield(sentry, tapped = true, counters = listOf(CounterKind.Stun to 1))
        bob.battlefield(bear)
        alice.activates(sentry, target = bear)
        resolveAll()
        expect {
            sentry.tapped shouldBe true
            sentry.counters(CounterKind.Stun) shouldBe 0
            bear.power shouldBe 0
        }
    }

    // CR 122.1d: in a mana ability too
    @Test
    fun aStunnedCreaturePaysTheUntapSymbolForMana() = scenario {
        alice.battlefield(medium, tapped = true, counters = listOf(CounterKind.Stun to 1))
        alice.activates(medium)
        expect {
            medium.tapped shouldBe true
            medium.counters(CounterKind.Stun) shouldBe 0
        }
        assertEquals(1, alice.pool.size)
    }

    // CR 122.1d: untapping another creature as a cost
    @Test
    fun aStunnedCreatureIsUntappedAsACost() = scenario {
        alice.battlefield(rouser)
        alice.battlefield(bear, tapped = true, counters = listOf(CounterKind.Stun to 2))
        alice.activates(rouser, paying = listOf(bear))
        resolveAll()
        expect {
            alice.life shouldBe 21
            bear.tapped shouldBe true
            bear.counters(CounterKind.Stun) shouldBe 1
        }
    }

    // CR 118.3: one that can't become untapped can't pay it
    @Test
    fun aCreatureThatCantUntapCantPayTheUntapSymbol() = scenario {
        alice.battlefield(sentry, medium, tapped = true)
        effect(bob, Mechanic.CantBecomeUntapped, on = listOf(sentry, medium))
        bob.battlefield(bear)
        assertFails { alice.activates(sentry, target = bear) }
        assertFails { alice.activates(medium) }
    }

    // ---- 8. A stun counter beside another untap replacement (CR 122.1d, 616.1e)

    private val spellbound = Cards.invent("Rootbound Brute C08", "{3}{G}", "Creature — Plant",
        "If this creature would untap during your untap step, remove a +1/+1 counter from it instead. If you do, untap it. (Otherwise, it doesn't untap.)", "1/1")

    private fun Scenario.untapStep(counters: Int, stunFirst: Boolean) {
        alice.battlefield(spellbound, tapped = true, counters = listOf(p1p1 to counters, CounterKind.Stun to 1).filter { it.second > 0 })
        listOf(alice, bob, carol).forEach { it.library(*library) }
        advanceTo(TurnStep.End, turn = 3)
        allPass()
        val choice = decision<Decision.ChooseReplacement>()
        assertEquals(alice.id, choice.player)
        answer(Answer.Replacement(choice.options.first { (it.text == "Remove a stun counter from it instead") == stunFirst }.index))
        if (state.turn.step != TurnStep.Upkeep) advanceTo(TurnStep.Upkeep)
    }

    // CR 616.1e: the stun counter first: only it is removed
    @Test
    fun theStunCounterCanBeRemovedFirst() = scenario(players = 3) {
        untapStep(counters = 3, stunFirst = true)
        expect {
            spellbound.tapped shouldBe true
            spellbound.counters(CounterKind.Stun) shouldBe 0
            spellbound.counters(p1p1) shouldBe 3
        }
    }

    // CR 616.1f: the other first: "if you do, untap it" is replaced by the stun counter's effect
    @Test
    fun theOtherReplacementFirstRemovesBoth() = scenario(players = 3) {
        untapStep(counters = 3, stunFirst = false)
        expect {
            spellbound.tapped shouldBe true
            spellbound.counters(CounterKind.Stun) shouldBe 0
            spellbound.counters(p1p1) shouldBe 2
        }
    }

    // CR 616.1e: without a +1/+1 counter the stun counter can still go
    @Test
    fun theStunCounterGoesWithoutOtherCounters() = scenario(players = 3) {
        untapStep(counters = 0, stunFirst = true)
        expect {
            spellbound.tapped shouldBe true
            spellbound.counters(CounterKind.Stun) shouldBe 0
        }
    }

    // ---- 10. Paying 0 life (CR 119.4b, 118.3b)

    // CR 508.1h, 119.4b: at a life total below 0 an attack cost of 0 life can be paid, 1 can't
    @Test
    fun zeroLifeIsPaidToAttackAtAnyLifeTotal() = listOf(0 to true, 1 to false).forEach { (life, can) ->
        scenario {
            alice.battlefield(bear)
            effect(alice, Mechanic.CantLoseGame, affects = arcanum.api.Affected.Players(arcanum.api.Players.You))
            effect(bob, Mechanic.AttackCost(Cost(listOf(CostPart.PayLife(Value.Fixed(life))))), on = listOf(bear))
            alice.life = -3
            advanceTo(TurnStep.DeclareAttackers)
            if (can) alice.attacks(bear) else assertFails { alice.attacks(bear) }
        }
    }
}
