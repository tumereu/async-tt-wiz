package arcanum.engine.sets.bng

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Born of the Gods chunk 05a in play: keywords opponents' creatures can't have (CR 113.11), and blocks (CR 509). */
class BngChunk05aCombatScenariosTest {
    private fun paragon(name: String, cost: String, subtypes: String, pt: String, keyword: String): String =
        Cards.invent(name, cost, "Enchantment Creature — $subtypes",
            "Creatures you control have $keyword.\nCreatures your opponents control lose $keyword and can't have or gain $keyword.", pt)

    private val fury = paragon("Paragon of Fury", "{1}{R}{R}", "Human Warrior", "3/2", "trample")
    private val valiance = paragon("Paragon of Valiance", "{1}{W}{W}", "Human Soldier", "2/2", "first strike")
    private val hides = paragon("Paragon of Thick Hides", "{6}{G}{G}", "Boar", "6/5", "hexproof")
    private val lastBreaths = paragon("Paragon of Last Breaths", "{4}{B}{B}", "Gorgon", "2/3", "deathtouch")
    private val skies = paragon("Paragon of Open Skies", "{4}{U}{U}", "Human Wizard", "3/2", "flying")
    private val thalgrath = Cards.invent("Thalgrath the Unmoored", "{5}{U}{U}", "Legendary Creature — Kraken",
        "Thalgrath the Unmoored has hexproof unless it's attacking or blocking.\nThalgrath the Unmoored can't be blocked unless all creatures defending " +
            "player controls block it. (If any creature that player controls doesn't block this creature, it can't be blocked.)", "8/8")
    private val tyrant = Cards.invent("Slag-Winged Tyrant", "{4}{R}{R}", "Creature — Dragon",
        "Flying\n{1}{R}: This creature deals 1 damage to target creature. That creature can't block this combat. Activate only if this creature is attacking.", "5/4")
    private val kavesh = Cards.invent("Kavesh, Pride of the Dunes", "{1}{W}{W}", "Legendary Creature — Cat Soldier",
        "Vigilance\nWhenever Kavesh attacks, create a 1/1 white Cat Soldier creature token with vigilance that's attacking.\n" +
            "Whenever Kavesh blocks a creature, create a 1/1 white Cat Soldier creature token with vigilance that's blocking that creature.", "3/4")
    private val kraken = Cards.invent("Kraken of the Narrows", "{5}{U}{U}", "Creature — Kraken",
        "Creatures with power less than the number of Islands you control can't block this creature.", "6/6")
    private val undertow = Cards.invent("Undertow Elemental", "{U}", "Creature — Elemental",
        "{U}: Put this creature and each creature blocking or blocked by it on top of their owners' libraries, then those players shuffle.\n" +
            "{3}{U}{U}: Target creature blocks this creature this turn if able.", "0/1")
    private val veil = Cards.invent("Veil of Deep Water", "{1}{U}", "Instant",
        "Target creature you control gains protection from creatures your opponents control until end of turn. Untap it.")

    private val bear = Cards.invent("Dunefoot Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Dunefoot Ox", "{G}", "Creature — Ox", "", "1/1")
    private val stag = Cards.invent("Dunefoot Stag", "{2}{G}", "Creature — Elk", "", "3/3")
    private val giant = Cards.invent("Dunefoot Giant", "{4}{G}", "Creature — Giant", "", "4/4")
    private val hawk = Cards.invent("Dunefoot Hawk", "{1}{W}", "Creature — Bird", "Flying", "2/2")
    private val sliphide = Cards.invent("Dunefoot Sliphide", "{1}{G}", "Creature — Beast", "Hexproof", "2/2")
    private val pinger = Cards.invent("Dunefoot Pinger", "{1}{R}", "Creature — Goblin", "{T}: This creature deals 1 damage to target creature.", "1/1")
    private val brawler = Cards.invent("Dunefoot Brawler", "{1}{R}", "Creature — Orc",
        "Whenever this creature becomes blocked by a creature, you gain 1 life.", "2/2")
    private val lift = Cards.invent("Sudden Updraft", "{U}", "Instant", "Target creature gains flying and hexproof until end of turn.")
    private val shock = Cards.invent("Dunefoot Jolt", "{R}", "Instant", "Dunefoot Jolt deals 2 damage to target creature.")
    private val bolt = Cards.invent("Dunefoot Bolt", "{1}{R}", "Instant", "Dunefoot Bolt deals 4 damage to target creature.")
    private val withdraw = Cards.invent("Signal Withdrawal", "{W}", "Instant", "Untap target attacking creature and remove it from combat.")
    private val seize = Cards.invent("Sudden Allegiance", "{U}", "Instant", "Gain control of target creature until end of turn.")
    private val lure = Cards.invent("Dunefoot Taunt", "{G}", "Instant", "Target creature must be blocked this turn if able.")
    private val twice = Cards.invent("Dunefoot Banner", "{2}{W}", "Enchantment",
        "If one or more tokens would be created under your control, twice that many of those tokens are created instead.")

    private val cub = "Cat Soldier Token"

    private fun Scenario.attack(attacker: ScenarioPlayer, vararg names: String, defender: String? = null) {
        if (attacker != alice) turn(number = 2, active = attacker)
        advanceTo(TurnStep.DeclareAttackers)
        attacker.attacks(*names, defender = defender)
    }

    /** Every declaration of blockers offered to [player], as blocker to attacker names. */
    private fun Scenario.blocksOf(player: ScenarioPlayer): List<Set<Pair<String, String>>> {
        fun name(id: arcanum.engine.state.ObjectId) = view()[id]!!.characteristics!!.name!!
        return Engine.options(state, player.id).filterIsInstance<Input.DeclareBlockers>().map { d -> d.blocks.map { name(it.blocker) to name(it.attacker) }.toSet() }
    }

    private fun Scenario.blockersOf(attacker: String): Set<arcanum.engine.state.ObjectId> =
        state.combat!!.blockers.filter { card(attacker) in it.attackers }.map { it.id }.toSet()

    // ---- The Paragons (Archetypes of Aggression, Courage, Endurance, Finality, Imagination)

    // CR 113.11, 702.9b: the printed flyer is blocked by a ground creature, and so is the creature given flying after the Paragon was there
    @Test
    fun opponentsCreaturesAreBlockedAsIfTheyNeverFlew() = scenario {
        alice.battlefield(skies, bear, ox)
        bob.battlefield(hawk, stag)
        bob.hand(lift)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(lift, target = stag)
        playOut()
        expect {
            hawk lacksKeyword Keyword.Flying
            stag lacksKeyword Keyword.Flying
            stag lacksMechanic { it is Mechanic.CanBeBlockedOnlyBy }
            // the other part of the effect applies
            stag hasKeyword Keyword.Hexproof
            bear hasKeyword Keyword.Flying
            skies hasKeyword Keyword.Flying
        }
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(hawk, stag)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(bear to stag, ox to hawk)
    }

    // CR 113.11, 702.11b
    @Test
    fun hexproofGainedLaterDoesntStopTargeting() = scenario {
        alice.battlefield(hides, "Mountain", "Mountain")
        alice.hand(shock, shock)
        bob.battlefield(sliphide, bear)
        bob.hand(lift)
        bob.castsWithoutCosts(lift, target = bear)
        playOut()
        alice.casts(shock, target = bear)
        playOut()
        alice.casts(shock, target = sliphide)
        playOut()
        expect {
            bear.zone shouldBe Zone.Graveyard
            sliphide.zone shouldBe Zone.Graveyard
        }
    }

    // CR 113.11, 122.1b, 613.7: a flying counter gives nothing, put on before or after the Paragon entered
    @Test
    fun keywordCountersGiveNothing() = scenario {
        val flying = CounterKind.Keyword(Keyword.Flying)
        bob.battlefield(stag, counters = listOf(flying to 1))
        alice.battlefield(skies)
        bob.battlefield(giant, counters = listOf(flying to 1))
        expect {
            for (creature in listOf(stag, giant)) {
                creature lacksKeyword Keyword.Flying
                creature lacksMechanic { it is Mechanic.CanBeBlockedOnlyBy }
            }
        }
    }

    // CR 113.11, 613.1f: each player's Paragon denies the other's, whichever entered first
    @Test
    fun twoParagonsLeaveNobodyFlying() = scenario {
        alice.battlefield(skies, hawk)
        bob.battlefield(skies, hawk)
        expect {
            for (name in listOf(skies, hawk)) for (i in 0..1) {
                card(name, i) lacksKeyword Keyword.Flying
            }
        }
    }

    // CR 102.2, 611.3b: each opponent's creatures, and only while the Paragon is there
    @Test
    fun everyOpponentIsDeniedWhileItStays() = scenario(players = 3) {
        alice.battlefield(skies, valiance, lastBreaths, fury, bear)
        bob.battlefield(hawk)
        carol.battlefield("Elvish Seer", counters = listOf(CounterKind.Keyword(Keyword.Flying) to 1))
        expect {
            hawk lacksKeyword Keyword.Flying
            "Elvish Seer" lacksKeyword Keyword.Flying
            for (kind in listOf(Keyword.Flying, Keyword.FirstStrike, Keyword.Deathtouch, Keyword.Trample)) bear hasKeyword kind
        }
        move(skies, Zone.Graveyard)
        expect {
            hawk hasKeyword Keyword.Flying
            "Elvish Seer" hasKeyword Keyword.Flying
            bear lacksKeyword Keyword.Flying
        }
    }

    // ---- Slag-Winged Tyrant (Forgestoker Dragon)

    // CR 602.5b, 509.1b: only while it attacks; the creature it damaged can't block, another can
    @Test
    fun theDamagedCreatureCantBlock() = scenario {
        alice.battlefield(tyrant, bear, "Mountain", "Mountain")
        bob.battlefield(stag, ox)
        assertFailsWith<IllegalArgumentException> { alice.activates(tyrant, target = stag) }
        attack(alice, tyrant, bear)
        alice.activates(tyrant, target = stag)
        playOut()
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(stag to bear) }
        bob.blocks(ox to bear)
        advanceTo(TurnStep.EndOfCombat)
        // CR 511.2, 514.2: the damage stays, the restriction ends with the combat phase
        advanceTo(TurnStep.PostcombatMain)
        expect {
            card(stag).view.obj?.damage shouldBe 1
            stag lacksMechanic { it is Mechanic.CantBlock }
        }
    }

    // ---- Kavesh, Pride of the Dunes (Brimaz, King of Oreskos)

    // CR 509.4, 509.4b: the token blocks the attacker beside Kavesh, a flyer too, and both deal damage; CR 509.3d: the attacker becomes blocked by it
    @Test
    fun theTokenBlocksWhatKaveshBlocks() = scenario {
        alice.battlefield(kavesh)
        bob.battlefield(brawler)
        attack(bob, brawler)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(kavesh to brawler)
        playOut()
        val token = tokens(cub).single()
        assertEquals(setOf(card(kavesh), token), blockersOf(brawler))
        expect {
            bob.life shouldBe 22
            state.obj(token)?.tapped shouldBe false
        }
        playOutCombat()
        expect {
            brawler.zone shouldBe Zone.Graveyard
            alice.life shouldBe 20
        }
    }

    // CR 113.7a, 509.4: Kavesh dead in response, the token still blocks, and the attacker stays blocked
    @Test
    fun theTokenBlocksThoughKaveshDied() = scenario {
        alice.battlefield(kavesh)
        bob.battlefield(giant)
        bob.hand(bolt)
        attack(bob, giant)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(kavesh to giant)
        bob.castsWithoutCosts(bolt, target = kavesh)
        playOut()
        expect { kavesh.zone shouldBe Zone.Graveyard }
        assertEquals(tokens(cub).toSet(), blockersOf(giant))
        assertEquals(1, tokens(cub).size)
    }

    // CR 509.4a: the attacker removed from combat in response, the token enters and blocks nothing
    @Test
    fun theTokenBlocksNothingWhenTheAttackerIsGone() = scenario {
        alice.battlefield(kavesh)
        bob.battlefield(giant, ox)
        bob.hand(withdraw)
        attack(bob, giant, ox)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(kavesh to giant)
        bob.castsWithoutCosts(withdraw, target = giant)
        playOut()
        val token = tokens(cub).single()
        assertTrue(state.combat!!.blockers.none { it.id == token })
        assertTrue(state.combat!!.attackers.single { it.id == card(ox) }.blocked != true)
    }

    // CR 614.1a, 509.4: the tokens a replacement adds block too
    @Test
    fun addedTokensBlockToo() = scenario {
        alice.battlefield(kavesh, twice)
        bob.battlefield(giant)
        attack(bob, giant)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(kavesh to giant)
        playOut()
        assertEquals(2, tokens(cub).size)
        assertEquals(tokens(cub).toSet() + card(kavesh), blockersOf(giant))
    }

    // CR 508.4: the attacking token enters untapped
    @Test
    fun theAttackingTokenIsUntapped() = scenario {
        alice.battlefield(kavesh)
        bob.battlefield(ox)
        attack(alice, kavesh)
        playOut()
        val token = tokens(cub).single()
        assertTrue(state.combat!!.attackers.any { it.id == token })
        assertEquals(false, state.obj(token)?.tapped)
    }

    // ---- Kraken of the Narrows (Kraken of the Straits)

    // CR 509.1b: less than three, not three; the attacker's controller's Islands count, not the defending player's or another's
    @Test
    fun onlyItsControllersIslandsCount() = scenario(players = 3) {
        alice.battlefield(kraken, "Island", "Island", "Island")
        bob.battlefield(bear, stag, "Island", "Island", "Island", "Island")
        carol.battlefield("Island")
        attack(alice, kraken, defender = bob.name())
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(bear to kraken) }
        bob.blocks(stag to kraken)
    }

    // ---- Undertow Elemental (Vortex Elemental)

    // CR 400.3, 509.1h: blocking, it takes the attacker it blocks, to each one's owner's library; the other attacker stays
    @Test
    fun undertowTakesTheAttackerItBlocks() = scenario {
        alice.battlefield(undertow, "Island")
        bob.battlefield(giant, bear)
        attack(bob, giant, bear)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(undertow to giant)
        passUntil(alice)
        alice.activates(undertow)
        playOut()
        expect {
            undertow.zone shouldBe Zone.Library
            giant.zone shouldBe Zone.Library
            alice.library has undertow
            bob.library has giant
            bear.zone shouldBe Zone.Battlefield
        }
    }

    // CR 400.3: a blocker another player owns goes to its owner's library, not its controller's
    @Test
    fun undertowTakesItsBlockersToTheirOwners() = scenario(players = 3) {
        alice.battlefield(undertow, "Island")
        bob.battlefield(bear, ox)
        carol.battlefield(stag)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(stag))
        attack(alice, undertow, defender = bob.name())
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bear to undertow, stag to undertow)
        alice.activates(undertow)
        playOut()
        expect {
            alice.library has undertow
            bob.library has bear
            carol.library has stag
            ox.zone shouldBe Zone.Battlefield
        }
    }

    // CR 113.7a, 608.2h: dead in response, what blocked it still goes
    @Test
    fun undertowGoneStillTakesItsBlockers() = scenario {
        alice.battlefield(undertow, "Island")
        bob.battlefield(bear, ox)
        bob.hand(shock)
        attack(alice, undertow)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bear to undertow)
        alice.activates(undertow)
        bob.castsWithoutCosts(shock, target = undertow)
        playOut()
        expect {
            undertow.zone shouldBe Zone.Graveyard
            bob.library has bear
            ox.zone shouldBe Zone.Battlefield
        }
    }

    // CR 506.4: removed from combat but still on the battlefield, it is no longer blocked, so its blocker isn't "blocking it"
    @Test
    fun undertowRemovedFromCombatTakesNoBlocker() = scenario {
        alice.battlefield(undertow, "Island")
        bob.battlefield(bear)
        bob.hand(withdraw)
        attack(alice, undertow)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bear to undertow)
        alice.activates(undertow)
        bob.castsWithoutCosts(withdraw, target = undertow)
        playOut()
        expect {
            undertow.zone shouldBe Zone.Library
            bear.zone shouldBe Zone.Battlefield
        }
    }

    // CR 506.4: a blocker that changed controllers was removed from combat, so nothing is "blocked by it"
    @Test
    fun undertowTakenOverTakesNoAttacker() = scenario {
        alice.battlefield(undertow, "Island")
        bob.battlefield(giant)
        bob.hand(seize)
        attack(bob, giant)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(undertow to giant)
        passUntil(alice)
        alice.activates(undertow)
        bob.castsWithoutCosts(seize, target = undertow)
        playOut()
        expect {
            undertow.zone shouldBe Zone.Library
            giant.zone shouldBe Zone.Battlefield
        }
    }

    // CR 506.4, 608.2h: removed from combat first and dead afterwards, it wasn't blocked as it last existed
    @Test
    fun undertowRemovedFromCombatThenKilledTakesNoBlocker() = scenario {
        alice.battlefield(undertow, "Island")
        bob.battlefield(bear)
        bob.hand(withdraw, shock)
        attack(alice, undertow)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bear to undertow)
        alice.activates(undertow)
        bob.castsWithoutCosts(shock, target = undertow)
        bob.castsWithoutCosts(withdraw, target = undertow)
        playOut()
        expect {
            undertow.zone shouldBe Zone.Graveyard
            bear.zone shouldBe Zone.Battlefield
        }
    }

    // ---- Veil of Deep Water (Crypsis)

    // CR 702.16b, 702.16f: opponents' creatures can't block it and their abilities can't target it; its controller's can, and so can a spell
    @Test
    fun protectedFromOpponentsCreaturesOnly() = scenario(players = 3) {
        alice.battlefield(bear, pinger)
        bob.battlefield(stag, "Mountain")
        carol.battlefield(giant, brawler)
        bob.battlefield(pinger)
        bob.hand(shock)
        alice.hand(veil)
        alice.castsWithoutCosts(veil, target = bear)
        playOut()
        attack(alice, bear, defender = carol.name())
        alice.activates(pinger, target = bear)
        playOut()
        expect { card(bear).view.obj?.damage shouldBe 1 }
        passUntil(bob)
        bob.activates(pinger)
        val offered = decision<Decision.Targets>().options
        assertTrue(target(bear) !in offered)
        assertTrue(target(giant) in offered)
        targets(giant)
        playOut()
        advanceTo(TurnStep.EndOfCombat)
        expect { carol.life shouldBe 18 }
        passUntil(bob)
        bob.casts(shock, target = bear)
        playOut()
        expect { bear.zone shouldBe Zone.Graveyard }
    }

    // CR 702.16e, 701.26b: untapped, it blocks, takes no damage and deals its own
    @Test
    fun theVeiledCreatureUntapsAndBlocksUnharmed() = scenario {
        alice.battlefield(bear, tapped = true)
        alice.hand(veil)
        bob.battlefield(giant)
        attack(bob, giant)
        passUntil(alice)
        alice.castsWithoutCosts(veil, target = bear)
        playOut()
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(bear to giant)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.life shouldBe 20
            card(bear).view.obj?.damage shouldBe 0
            card(giant).view.obj?.damage shouldBe 2
        }
    }

    // ---- Thalgrath the Unmoored (Tromokratis)

    // CR 509.1b: all three or none, and that is what is offered
    @Test
    fun allOfTheDefendersCreaturesOrNone() = scenario {
        alice.battlefield(thalgrath)
        bob.battlefield(bear, stag, ox)
        attack(alice, thalgrath)
        advanceTo(TurnStep.DeclareBlockers)
        val all = setOf(bear to thalgrath, stag to thalgrath, ox to thalgrath)
        assertEquals(setOf(emptySet(), all), blocksOf(bob).toSet())
        val refused = assertFailsWith<IllegalArgumentException> { bob.blocks(bear to thalgrath, stag to thalgrath) }
        assertTrue("can't be blocked unless all creatures defending player controls block it" in refused.message.orEmpty(), refused.message)
        bob.blocks(*all.toTypedArray())
        assertEquals(3, blockersOf(thalgrath).size)
    }

    // CR 509.1a, 509.1b: one of them tapped can't block, so none can
    @Test
    fun aTappedCreatureLetsThalgrathThrough() = scenario {
        alice.battlefield(thalgrath)
        bob.battlefield(bear, stag)
        bob.battlefield(ox, tapped = true)
        attack(alice, thalgrath)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 12 }
    }

    // CR 509.1b, 802.4a: another attacker may be blocked instead; the creatures of a third player don't count
    @Test
    fun onlyTheDefendingPlayersCreaturesCount() = scenario(players = 3) {
        alice.battlefield(thalgrath, giant)
        bob.battlefield(bear, stag)
        carol.battlefield(ox, tapped = true)
        attack(alice, thalgrath, giant, defender = bob.name())
        advanceTo(TurnStep.DeclareBlockers)
        assertEquals(setOf(emptySet(), setOf(bear to giant), setOf(stag to giant), setOf(bear to thalgrath, stag to thalgrath)), blocksOf(bob).toSet())
        assertFailsWith<IllegalArgumentException> { bob.blocks(bear to thalgrath, stag to giant) }
        bob.blocks(bear to thalgrath, stag to thalgrath)
        assertEquals(2, blockersOf(thalgrath).size)
    }

    // CR 509.1c: it must be blocked if able, so all of them block it
    @Test
    fun aTauntMakesThemAllBlock() = scenario {
        alice.battlefield(thalgrath, giant)
        bob.battlefield(bear, stag, ox)
        alice.hand(lure)
        attack(alice, thalgrath, giant)
        alice.castsWithoutCosts(lure, target = thalgrath)
        playOut()
        advanceTo(TurnStep.DeclareBlockers)
        assertEquals(listOf(setOf(bear to thalgrath, stag to thalgrath, ox to thalgrath)), blocksOf(bob).distinct())
        assertFailsWith<IllegalArgumentException> { bob.blocks() }
        assertFailsWith<IllegalArgumentException> { bob.blocks(bear to giant) }
    }

    // CR 509.1c: a creature that must block and can block something else does that when not all can block Thalgrath
    @Test
    fun aRequirementDoesntReachThalgrathWhenOneCantBlock() = scenario {
        alice.battlefield(thalgrath, giant)
        bob.battlefield(bear, stag)
        effect(alice, Mechanic.CantBlock(ObjectFilter.Any), on = listOf(stag))
        effect(alice, Mechanic.MustBlock(ObjectFilter.Any), on = listOf(bear), duration = Duration.EndOfTurn)
        attack(alice, thalgrath, giant)
        advanceTo(TurnStep.DeclareBlockers)
        assertEquals(listOf(setOf(bear to giant)), blocksOf(bob).distinct())
    }

    // CR 611.3a, 702.11b, 511.3: hexproof before it attacks, not while attacking, and again after combat
    @Test
    fun hexproofUnlessAttacking() = scenario {
        alice.battlefield(thalgrath)
        bob.battlefield(stag, tapped = true)
        expect { thalgrath hasKeyword Keyword.Hexproof }
        attack(alice, thalgrath)
        expect { thalgrath lacksKeyword Keyword.Hexproof }
        advanceTo(TurnStep.PostcombatMain)
        expect { thalgrath hasKeyword Keyword.Hexproof }
    }

    // CR 611.3a, 509.1g: nor while it blocks
    @Test
    fun hexproofUnlessBlocking() = scenario {
        alice.battlefield(thalgrath)
        bob.battlefield(stag)
        attack(bob, stag)
        expect { thalgrath hasKeyword Keyword.Hexproof }
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(thalgrath to stag)
        expect { thalgrath lacksKeyword Keyword.Hexproof }
    }

    // ---- Driving

    private fun ScenarioPlayer.name(): String = id.value

    private fun Scenario.passUntil(player: ScenarioPlayer) {
        var guard = 10
        while (state.priority.holder != player.id && guard-- > 0) passPriority()
    }

    private fun Scenario.playOutCombat() {
        var guard = 20
        while (state.turn.step != TurnStep.EndOfCombat && guard-- > 0) if (pending != null) playOut() else allPass()
    }
}
