package arcanum.engine.sets.ktk

import arcanum.api.Color
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** KTK chunk 14: creatures that must attack, +1/+1 counters, a reveal, a search, and permanents tapped and untapped. */
class KtkChunk14AttackCountersTapUntapScenariosTest {
    private val rusher = Cards.invent("Sandblown Rusher", "{1}{R}", "Creature — Human Berserker", "Haste\nThis creature attacks each combat if able.", "2/2")
    private val gorak = Cards.invent("Gorak Skullbreaker", "{2}{R}{W}{B}", "Legendary Creature — Orc Warrior", """
        Haste
        Gorak attacks each combat if able.
        During your turn, Gorak has indestructible.
        Whenever a creature dealt damage by Gorak this turn dies, put a +1/+1 counter on Gorak.
    """, "7/2")
    private val ascendancy = Cards.invent("Dunescale Ascendancy", "{W}{B}{G}", "Enchantment", """
        When this enchantment enters, put a +1/+1 counter on each creature you control.
        Whenever a nontoken creature you control dies, create a 1/1 white Spirit creature token with flying.
    """)
    private val trial = Cards.invent("Trial of Fortitude", "{1}{W}", "Instant",
        "Put a +1/+1 counter on target creature you control. It gains protection from the color of your choice until end of turn. " +
            "(It can't be blocked, targeted, dealt damage, enchanted, or equipped by anything of that color.)")
    private val vizier = Cards.invent("Gravefeast Vizier", "{2}{B}{G}{U}", "Creature — Demon",
        "Whenever one or more cards are put into exile from your graveyard, put that many +1/+1 counters on this creature.", "4/4")
    private val barrows = Cards.invent("Delve the Barrows", "{4}{U}", "Sorcery",
        "Delve (Each card you exile from your graveyard while casting this spell pays for {1}.)\nDraw a card.")
    private val sweep = Cards.invent("Sweep the Ossuaries", "{1}{B}", "Sorcery", "Exile all cards from all graveyards.")
    private val glare = Cards.invent("Contemptuous Glare", "{B}", "Sorcery",
        "Target opponent reveals their hand. You choose a creature or planeswalker card from it. That player discards that card.")
    private val trail = Cards.invent("Trail of Hidden Things", "{1}{G}", "Enchantment", """
        Whenever a face-down creature you control enters, you may search your library for a basic land card, reveal it, put it into your hand, then shuffle.
        Whenever a permanent you control is turned face up, if it's a creature, it gets +2/+2 until end of turn.
    """)
    private val wayfarer = Cards.invent("Shrouded Wayfarer", "{2}{G}", "Creature — Human Scout", "Morph {G}", "3/3")
    private val layBare = Cards.invent("Lay the Face Bare", "{R}", "Instant", "Turn target face-down creature face up.")
    private val moment = Cards.invent("Icebound Moment", "{2}{U}", "Instant",
        "Tap target creature. It doesn't untap during its controller's next untap step.\nDraw a card.")
    private val ramparts = Cards.invent("Gleaming Ramparts", "{4}{W}", "Creature — Wall", "Defender\n{1}{W}, {T}: Tap target creature.", "0/7")
    private val meditation = Cards.invent("Hushed Meditation", "{2}{U}", "Enchantment",
        "Whenever you cast a noncreature spell, you may pay {1}. If you do, tap target creature an opponent controls and it doesn't untap " +
            "during its controller's next untap step.")
    private val emberfrost = Cards.invent("Emberfrost", "{1}{U}{R}", "Instant", """
        Choose one or both —
        • Tap target creature.
        • Emberfrost deals 2 damage to target creature.
    """)
    private val heron = Cards.invent("Rising Heron Technique", "{3}{U}{R}{W}", "Instant",
        "Untap all creatures you control. They gain flying and double strike until end of turn.")
    private val bastion = Cards.invent("Tuskplate Bastion", "{2}{W}{B}{G}", "Creature — Elephant",
        "Untap each creature you control with a +1/+1 counter on it during each other player's untap step.", "5/7")
    private val maw = Cards.invent("Gravemire Maw", "{4}{B}", "Creature — Zombie Crocodile",
        "Defender\n{1}{G}, Sacrifice another creature: You gain life equal to the sacrificed creature's toughness.", "4/4")
    private val unhorse = Cards.invent("Unhorse the Vanguard", "{R}{W}", "Instant",
        "Destroy target blocking creature. Creatures that were blocked by that creature this combat gain trample until end of turn.")

    /** Three lands of each basic type. */
    private fun ScenarioPlayer.lands() = listOf("Plains", "Island", "Swamp", "Mountain", "Forest").forEach { battlefield(it, it, it) }

    /** Six cards to draw for each of [players]. */
    private fun stock(vararg players: ScenarioPlayer) = players.forEach { it.library("Island", "Island", "Island", "Island", "Island", "Island") }

    private fun Scenario.attackBob(vararg attackers: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(*attackers, defender = "bob")
    }

    /** Passes priority until [player] has it. */
    private fun Scenario.priorityTo(player: ScenarioPlayer) {
        while (state.priority.holder != player.id) passPriority()
    }

    /** Combat damage is dealt, divided as suggested, up to the end of combat step. */
    private fun Scenario.dealCombatDamage() {
        while (state.turn.step != TurnStep.EndOfCombat) if (pending is Decision.Divide) divideAsSuggested() else passPriority()
    }

    // ---- Creatures that must attack

    // CR 508.1d, 702.10b: also as it has just come; whichever opponent it attacks
    @Test
    fun theRusherAttacksAnyOpponent() {
        for (defender in listOf("bob", "carol")) scenario(players = 3) {
            alice.lands()
            alice.battlefield(Plain.bear)
            alice.hand(rusher)
            alice.casts(rusher)
            resolveAll()
            advanceTo(TurnStep.DeclareAttackers)
            assertFailsWith<IllegalArgumentException> { alice.attacks() }
            assertFailsWith<IllegalArgumentException> { alice.attacks(Plain.bear, defender = defender) }
            alice.attacks(rusher, defender = defender)
            dealCombatDamage()
            expect {
                bob.life shouldBe if (defender == "bob") 18 else 20
                carol.life shouldBe if (defender == "carol") 18 else 20
            }
        }
    }

    // CR 508.1a, d: a tapped creature isn't able to attack
    @Test
    fun aTappedRusherStaysHome() = scenario {
        alice.battlefield(Plain.bear)
        alice.battlefield(rusher, tapped = true)
        attackBob(Plain.bear)
        dealCombatDamage()
        expect { bob.life shouldBe 18 }
    }

    // CR 508.1d, 702.12b, 603.10a: it survives the lethal damage of its blocker on your turn, and grows as the blocker dies with it
    @Test
    fun gorakGrowsByTheBlockerItKills() = scenario {
        alice.battlefield(gorak)
        bob.battlefield(Plain.giant)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks() }
        alice.attacks(gorak, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.giant to gorak)
        dealCombatDamage()
        resolveAll()
        expect {
            Plain.giant.zone shouldBe Zone.Graveyard
            gorak.zone shouldBe Zone.Battlefield
            gorak.counters(Plain.p1p1) shouldBe 1
            gorak.power shouldBe 8
        }
    }

    // CR 603.10a: the audit's question: only a creature Gorak dealt damage to, only in the turn of the damage, and however it dies
    @Test
    fun gorakGrowsByAnyDeathOfWhatItDamagedThisTurn() {
        for ((victim, turn, counters) in listOf(Triple(Plain.giant, 1, 1), Triple(Plain.bear, 1, 0), Triple(Plain.giant, 2, 0))) scenario {
            alice.battlefield("Swamp")
            alice.battlefield(gorak)
            alice.hand(Plain.doom)
            bob.battlefield(Plain.giant, counters = listOf(Plain.p1p1 to 4))
            bob.battlefield(Plain.bear)
            stock(alice, bob)
            attackBob(gorak)
            advanceTo(TurnStep.DeclareBlockers)
            bob.blocks(Plain.giant to gorak)
            dealCombatDamage()
            expect { Plain.giant.view.obj?.damage shouldBe 7 }
            if (turn == 2) advanceTo(TurnStep.Upkeep, turn = 2)
            priorityTo(alice)
            alice.casts(Plain.doom, target = victim)
            resolveAll()
            expect {
                victim.zone shouldBe Zone.Graveyard
                gorak.counters(Plain.p1p1) shouldBe counters
            }
        }
    }

    // CR 702.12b: indestructible in its controller's turn only
    @Test
    fun gorakIsIndestructibleOnYourTurn() {
        for (yours in listOf(true, false)) scenario {
            alice.battlefield(gorak)
            bob.battlefield("Swamp")
            bob.hand(Plain.doom)
            turn(number = 2, active = if (yours) alice else bob)
            priorityTo(bob)
            bob.casts(Plain.doom, target = gorak)
            resolveAll()
            expect { gorak.zone shouldBe if (yours) Zone.Battlefield else Zone.Graveyard }
        }
    }

    // ---- +1/+1 counters

    // CR 603.6a
    @Test
    fun theAscendancyGrowsYourCreatures() = scenario {
        alice.lands()
        alice.battlefield(Plain.bear, Plain.ogre, Plain.idol)
        alice.hand(ascendancy)
        bob.battlefield(Plain.giant)
        alice.casts(ascendancy)
        resolveAll()
        expect {
            Plain.bear.counters(Plain.p1p1) shouldBe 1
            Plain.ogre.power shouldBe 4
            Plain.idol.counters(Plain.p1p1) shouldBe 0
            Plain.giant.counters(Plain.p1p1) shouldBe 0
        }
    }

    // CR 603.10a, 110.2: creatures you controlled as they died, whoever owns them; not the token, nor what an opponent controlled
    @Test
    fun theAscendancyMakesSpiritsOfNontokenCreatures() = scenario {
        alice.lands()
        alice.battlefield(ascendancy, Plain.bear)
        alice.hand(Plain.doom, Plain.doom)
        bob.battlefield("Swamp", "Swamp", Plain.giant, Plain.ogre)
        bob.hand(Plain.doom, Plain.doom)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(Plain.ogre), duration = Duration.Indefinitely)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(Plain.bear), duration = Duration.Indefinitely)
        for ((victim, spirits) in listOf(Plain.giant to 0, Plain.bear to 0)) {
            alice.casts(Plain.doom, target = victim)
            resolveAll()
            assertEquals(spirits, tokens("Spirit Token").size)
        }
        for ((victim, spirits) in listOf(Plain.ogre to 1, "Spirit Token" to 0)) {
            priorityTo(bob)
            bob.casts(Plain.doom, target = victim)
            resolveAll()
            assertEquals(spirits, tokens("Spirit Token").size)
            if (spirits == 1) expect {
                "Spirit Token".power shouldBe 1
                "Spirit Token".toughness shouldBe 1
                "Spirit Token".colors shouldBe listOf(Color.White)
                "Spirit Token".controller shouldBe alice.id
                "Spirit Token" hasKeyword Keyword.Flying.kind
            }
        }
    }

    // CR 608.2b, d, 702.16b: the color is chosen as it resolves; protection from the removal's color makes its target illegal
    @Test
    fun theTrialSavesFromTheChosenColor() {
        for (color in listOf(Color.Black, Color.Red)) scenario {
            alice.battlefield("Plains", "Plains", Plain.bear)
            alice.hand(trial)
            bob.battlefield("Swamp")
            bob.hand(Plain.doom)
            priorityTo(bob)
            bob.casts(Plain.doom, target = Plain.bear)
            priorityTo(alice)
            alice.casts(trial, target = Plain.bear)
            assertEquals(null, pending)
            resolveAll()
            assertEquals(alice.id, decision<Decision>().player)
            answer(Answer.ColorChoice(color))
            expect { Plain.bear.power shouldBe 3 }
            resolveAll()
            expect {
                Plain.bear.zone shouldBe if (color == Color.Black) Zone.Battlefield else Zone.Graveyard
                bob.graveyard has Plain.doom
            }
        }
    }

    // CR 702.16e, f, 514.2: a creature of the chosen color can't block it, until end of turn
    @Test
    fun theTrialGetsPastBlockersOfTheColor() {
        for (turn in listOf(1, 3)) scenario {
            alice.battlefield("Plains", "Plains", Plain.turtle)
            alice.hand(trial)
            bob.battlefield(Plain.bear, Plain.ogre)
            stock(alice, bob)
            alice.casts(trial, target = Plain.turtle)
            resolveAll()
            answer(Answer.ColorChoice(Color.Green))
            advanceTo(TurnStep.DeclareAttackers, turn = turn)
            alice.attacks(Plain.turtle, defender = "bob")
            advanceTo(TurnStep.DeclareBlockers)
            if (turn == 1) {
                assertFailsWith<IllegalArgumentException> { bob.blocks(Plain.bear to Plain.turtle) }
                bob.blocks(Plain.ogre to Plain.turtle)
            } else bob.blocks(Plain.bear to Plain.turtle)
            dealCombatDamage()
            expect {
                bob.life shouldBe 20
                Plain.turtle.view.obj?.damage shouldBe if (turn == 1) 3 else 2
            }
        }
    }

    // CR 603.2c, 601.2h: the cards delved away together are one trigger, above the spell they paid for
    @Test
    fun theVizierFeedsOnDelvedCards() = scenario {
        alice.battlefield("Island", "Island", vizier)
        alice.hand(barrows)
        alice.graveyard(Plain.bear, Plain.ogre, Plain.heal, Plain.idol)
        stock(alice)
        alice.casts(barrows, paying = listOf("Island", "Island#1", Plain.bear, Plain.ogre, Plain.heal))
        expect { stack.size shouldBe 2 }
        resolve()
        expect {
            vizier.counters(Plain.p1p1) shouldBe 3
            vizier.power shouldBe 7
            alice.graveyard.names shouldBe listOf(Plain.idol)
            stack.names shouldBe listOf(barrows)
        }
    }

    // CR 404.1: your graveyard's cards only, however many of the opponents' go with them; none of yours, no trigger
    @Test
    fun theVizierCountsYourGraveyardOnly() {
        for (yours in listOf(2, 0)) scenario(players = 3) {
            alice.lands()
            alice.battlefield(vizier)
            alice.hand(sweep)
            if (yours > 0) alice.graveyard(Plain.bear, "Forest")
            bob.graveyard(Plain.ogre, Plain.giant, Plain.idol)
            carol.graveyard(Plain.elf)
            alice.casts(sweep)
            allPass()
            expect {
                bob.graveyard.size shouldBe 0
                carol.graveyard.size shouldBe 0
                stack.size shouldBe if (yours > 0) 1 else 0
            }
            resolveAll()
            expect { vizier.counters(Plain.p1p1) shouldBe yours }
        }
    }

    // CR 608.2h: "that many" is the number of cards that were exiled, also when one has left exile before the ability resolves
    @Test
    fun theVizierCountsACardThatLeftExile() = scenario {
        alice.lands()
        alice.battlefield(vizier)
        alice.hand(sweep)
        alice.graveyard(Plain.bear, Plain.ogre, Plain.idol)
        alice.casts(sweep)
        allPass()
        expect { stack.size shouldBe 1 }
        move(Plain.bear, Zone.Hand)
        resolveAll()
        expect { vizier.counters(Plain.p1p1) shouldBe 3 }
    }

    // ---- A reveal and a search

    // CR 701.9b: you choose, among the creature and planeswalker cards only
    @Test
    fun theGlareTakesACreatureOrPlaneswalker() {
        for (pick in listOf(Plain.bear, Plain.walker)) scenario(players = 3) {
            alice.battlefield("Swamp")
            alice.hand(glare)
            bob.hand(Plain.elf)
            carol.hand(Plain.bear, Plain.walker, Plain.shock, Plain.idol, "Island")
            alice.casts(glare, target = "carol")
            resolveAll()
            val choice = decision<Decision.ChooseObjects>()
            assertEquals(alice.id, choice.player)
            assertEquals(setOf(card(Plain.bear), card(Plain.walker)), choice.options.toSet())
            alice.chooses(pick)
            resolveAll()
            expect {
                carol.graveyard.names shouldBe listOf(pick)
                carol.hand.size shouldBe 4
                bob.hand.size shouldBe 1
            }
        }
    }

    // CR 609.3
    @Test
    fun theGlareFindsNothingToTake() = scenario {
        alice.battlefield("Swamp")
        alice.hand(glare)
        bob.hand(Plain.shock, "Island")
        alice.casts(glare, target = "bob")
        resolveAll()
        expect {
            alice.graveyard has glare
            bob.hand.size shouldBe 2
            bob.graveyard.size shouldBe 0
        }
    }

    // CR 603.4, 708.2a, 708.8: cast face down it finds a basic land, turned face up it grows until end of turn; cast face up it does neither
    @Test
    fun theTrailFollowsAMorphedCreature() {
        for (faceDown in listOf(true, false)) scenario {
            alice.lands()
            alice.battlefield(trail)
            alice.hand(wayfarer)
            alice.library(Plain.bear, "Swamp", Plain.idol)
            stock(bob)
            if (faceDown) alice.casts(wayfarer, way = alternativeOf(wayfarer, Keyword.Morph)) else alice.casts(wayfarer)
            resolveAll()
            if (!faceDown) {
                assertEquals(null, pending)
                expect { alice.library.size shouldBe 3 }
                return@scenario
            }
            assertEquals(alice.id, decision<Decision.May>().player)
            answer(Answer.YesNo(true))
            assertFailsWith<IllegalArgumentException> { alice.chooses(Plain.bear) }
            alice.chooses("Swamp")
            resolveAll()
            expect {
                alice.hand.names shouldBe listOf("Swamp")
                alice.library.size shouldBe 2
                wayfarer.power shouldBe 2
            }
            perform(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().single { it.source == card(wayfarer) })
            while (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
            resolveAll()
            expect {
                wayfarer.power shouldBe 5
                wayfarer.toughness shouldBe 5
            }
            advanceTo(TurnStep.Upkeep, turn = 2)
            expect { wayfarer.power shouldBe 3 }
        }
    }

    // CR 603.4: whoever turns it up; an artifact turned face up isn't a creature any more, so nothing triggers; nor for an opponent's creature
    @Test
    fun theTrailGrowsOnlyYourCreaturesTurnedUp() {
        for ((hidden, yours) in listOf(Plain.bear to true, Plain.idol to true, Plain.bear to false)) scenario {
            alice.battlefield(trail)
            (if (yours) alice else bob).battlefield(hidden, faceDown = true)
            bob.battlefield("Mountain")
            bob.hand(layBare)
            priorityTo(bob)
            bob.casts(layBare, target = hidden)
            allPass()
            val grows = hidden == Plain.bear && yours
            expect { stack.size shouldBe if (grows) 1 else 0 }
            resolveAll()
            expect { hidden.power shouldBe if (hidden == Plain.idol) null else if (grows) 4 else 2 }
        }
    }

    // ---- Tapped and untapped

    // CR 502.3: tapped through its controller's next untap step, untapped in the one after
    @Test
    fun theMomentHoldsForOneUntapStep() = scenario {
        alice.lands()
        alice.hand(moment)
        bob.battlefield(Plain.ogre)
        stock(alice, bob)
        alice.casts(moment, target = Plain.ogre)
        resolveAll()
        expect {
            Plain.ogre.tapped shouldBe true
            alice.hand.names shouldBe listOf("Island")
        }
        for ((turn, tapped) in listOf(2 to true, 3 to true, 4 to false)) {
            advanceTo(TurnStep.Upkeep, turn = turn)
            expect { Plain.ogre.tapped shouldBe tapped }
        }
    }

    // CR 608.2b: with its only target gone it does nothing, the draw included
    @Test
    fun theMomentWithoutItsTargetDrawsNothing() = scenario {
        alice.lands()
        alice.hand(moment, Plain.doom)
        bob.battlefield(Plain.ogre)
        stock(alice)
        alice.casts(moment, target = Plain.ogre)
        alice.casts(Plain.doom, target = Plain.ogre)
        resolveAll()
        expect {
            alice.graveyard has moment
            alice.hand.size shouldBe 0
        }
    }

    // CR 702.3b, 509.1a: having tapped an attacker before attacks, the Ramparts can't block themselves
    @Test
    fun theRampartsTapAnAttackerOrBlock() {
        for (tapping in listOf(true, false)) scenario {
            alice.battlefield("Plains", "Plains", ramparts, Plain.turtle)
            bob.battlefield(Plain.ogre, Plain.bear)
            turn(number = 2, active = bob)
            advanceTo(TurnStep.BeginningOfCombat)
            priorityTo(alice)
            if (tapping) {
                alice.activates(ramparts, target = Plain.ogre)
                resolveAll()
                expect {
                    ramparts.tapped shouldBe true
                    Plain.ogre.tapped shouldBe true
                }
            }
            advanceTo(TurnStep.DeclareAttackers)
            if (tapping) assertFailsWith<IllegalArgumentException> { bob.attacks(Plain.ogre, defender = "alice") }
            bob.attacks(Plain.bear, defender = "alice")
            advanceTo(TurnStep.DeclareBlockers)
            if (tapping) assertFailsWith<IllegalArgumentException> { alice.blocks(ramparts to Plain.bear) }
            else alice.blocks(ramparts to Plain.bear)
        }
    }

    // CR 702.3b, 302.6
    @Test
    fun theRampartsCantAttackNorTapWhileSick() = scenario {
        alice.battlefield("Plains", "Plains", Plain.bear)
        alice.battlefield(ramparts, sick = true)
        assertEquals(false, ramparts in activatable())
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks(ramparts) }
    }

    // CR 118.12, 502.3: the audit's question: declining the payment leaves the creature alone; with 3 players it is its own controller's untap step
    @Test
    fun theMeditationTapsOnlyWhenPaid() {
        for (paid in listOf(true, false)) scenario(players = 3) {
            alice.lands()
            alice.battlefield(meditation, Plain.bear)
            alice.hand(Plain.heal, Plain.elf)
            bob.battlefield(Plain.giant)
            carol.battlefield(Plain.ogre)
            stock(alice, bob, carol)
            alice.casts(Plain.elf)
            expect { stack.size shouldBe 1 }
            resolveAll()
            alice.casts(Plain.heal)
            assertEquals(setOf(target(Plain.giant), target(Plain.ogre)), decision<Decision.Targets>().options.toSet())
            playOut(Plain.ogre, may = paid)
            expect {
                Plain.ogre.tapped shouldBe paid
                Plain.giant.tapped shouldBe false
                alice.life shouldBe 22
            }
            assertEquals(if (paid) 3 else 2, state.battlefield.count { state.objOrThrow(it).tapped && card(Plain.ogre) != it })
            for ((turn, tapped) in listOf(2 to paid, 3 to paid, 6 to false)) {
                advanceTo(TurnStep.Upkeep, turn = turn)
                expect { Plain.ogre.tapped shouldBe tapped }
            }
        }
    }

    // CR 700.2d: either mode or both, with one creature or two
    @Test
    fun emberfrostDoesOneOrBoth() {
        for ((modes, targets) in listOf(
            listOf(0) to listOf(Plain.ogre), listOf(1) to listOf(Plain.ogre),
            listOf(0, 1) to listOf(Plain.ogre, Plain.ogre), listOf(0, 1) to listOf(Plain.ogre, Plain.turtle),
        )) scenario {
            alice.lands()
            alice.hand(emberfrost)
            bob.battlefield(Plain.ogre, Plain.turtle)
            alice.casts(emberfrost, targets = targets, modes = modes)
            resolveAll()
            val burned = if (1 in modes) targets.last() else null
            expect {
                Plain.ogre.tapped shouldBe (0 in modes)
                Plain.turtle.tapped shouldBe false
                for (x in listOf(Plain.ogre, Plain.turtle)) x.view.obj?.damage shouldBe if (x == burned) 2 else 0
            }
        }
    }

    // CR 608.2b: one target gone, the other mode still happens
    @Test
    fun emberfrostWithOneTargetLeft() {
        for (gone in listOf(Plain.ogre, Plain.turtle)) scenario {
            alice.lands()
            alice.hand(emberfrost, Plain.doom)
            bob.battlefield(Plain.ogre, Plain.turtle)
            alice.casts(emberfrost, targets = listOf(Plain.ogre, Plain.turtle), modes = listOf(0, 1))
            alice.casts(Plain.doom, target = gone)
            resolveAll()
            expect {
                gone.zone shouldBe Zone.Graveyard
                if (gone == Plain.ogre) Plain.turtle.view.obj?.damage shouldBe 2 else Plain.ogre.tapped shouldBe true
            }
        }
    }

    // CR 506.4b, 702.4b, 702.9b: untapped attackers go on attacking, over ground blockers, dealing damage twice; an opponent's creatures get nothing
    @Test
    fun theHeronTechniqueLiftsTheAttackers() = scenario {
        alice.lands()
        alice.battlefield(Plain.bear, Plain.elf)
        alice.battlefield(Plain.turtle, tapped = true)
        alice.hand(heron)
        bob.battlefield(Plain.ogre)
        bob.battlefield(Plain.giant, tapped = true)
        attackBob(Plain.bear, Plain.elf)
        expect { Plain.bear.tapped shouldBe true }
        alice.casts(heron)
        resolveAll()
        expect {
            for (mine in listOf(Plain.bear, Plain.elf, Plain.turtle)) {
                mine.tapped shouldBe false
                mine hasKeyword Keyword.Flying.kind
                mine hasKeyword Keyword.DoubleStrike.kind
            }
            Plain.giant.tapped shouldBe true
            Plain.ogre lacksKeyword Keyword.Flying.kind
        }
        dealCombatDamage()
        expect { bob.life shouldBe 14 }
    }

    // CR 502.3: in every other player's untap step, your creatures with a counter only, itself too with one
    @Test
    fun theBastionUntapsInEachOtherPlayersUntapStep() = scenario(players = 3) {
        val grown = listOf(Plain.p1p1 to 1)
        alice.battlefield(bastion, Plain.pinger, tapped = true, counters = grown)
        alice.battlefield(Plain.ogre, tapped = true)
        carol.battlefield(Plain.giant, tapped = true, counters = grown)
        stock(alice, bob, carol)
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            bastion.tapped shouldBe false
            Plain.pinger.tapped shouldBe false
            Plain.ogre.tapped shouldBe true
            Plain.giant.tapped shouldBe true
        }
        priorityTo(alice)
        alice.activates(Plain.pinger, target = "carol")
        resolveAll()
        expect { Plain.pinger.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect {
            Plain.pinger.tapped shouldBe false
            Plain.ogre.tapped shouldBe true
            Plain.giant.tapped shouldBe false
        }
    }

    // CR 502.3: "doesn't untap during its controller's next untap step" doesn't hold in the opponent's untap step, but still in its controller's own
    @Test
    fun theBastionUntapsAHeldCreature() = scenario {
        alice.battlefield(bastion)
        alice.battlefield(Plain.pinger, counters = listOf(Plain.p1p1 to 1))
        bob.lands()
        bob.hand(moment)
        stock(alice, bob)
        priorityTo(bob)
        bob.casts(moment, target = Plain.pinger)
        resolveAll()
        expect { Plain.pinger.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { Plain.pinger.tapped shouldBe false }
        priorityTo(alice)
        alice.activates(Plain.pinger, target = "bob")
        resolveAll()
        for ((turn, tapped) in listOf(3 to true, 4 to false)) {
            advanceTo(TurnStep.Upkeep, turn = turn)
            expect { Plain.pinger.tapped shouldBe tapped }
        }
    }

    // ---- Audit

    // CR 608.2h, 701.21a: the toughness it last had, counters included; the audit's question: neither an opponent's creature nor itself will do
    @Test
    fun theMawEatsYourOtherCreatures() {
        for (yours in listOf(true, false)) scenario {
            alice.lands()
            alice.battlefield(maw)
            (if (yours) alice else bob).battlefield(Plain.turtle, counters = listOf(Plain.p1p1 to 1))
            assertEquals(yours, maw in activatable())
            if (!yours) return@scenario
            alice.activates(maw, choosing = listOf(Plain.turtle))
            expect { Plain.turtle.zone shouldBe Zone.Graveyard }
            resolveAll()
            expect { alice.life shouldBe 25 }
        }
    }

    // CR 608.2c, h, 702.19b, d: the audit's question: what it blocked gains trample whether or not it was destroyed; another attacker doesn't
    @Test
    fun theVanguardIsRiddenDown() {
        for (indestructible in listOf(false, true)) scenario {
            alice.battlefield("Mountain", "Plains", Plain.giant, Plain.ogre)
            alice.hand(unhorse)
            bob.battlefield(Plain.bear, Plain.turtle)
            if (indestructible) effect(bob, Mechanic.GainAbilities(listOf(Keyword.Indestructible)), on = listOf(Plain.bear))
            attackBob(Plain.giant, Plain.ogre)
            advanceTo(TurnStep.DeclareBlockers)
            bob.blocks(Plain.bear to Plain.giant, Plain.turtle to Plain.ogre)
            alice.casts(unhorse, target = Plain.bear)
            resolveAll()
            expect {
                Plain.bear.zone shouldBe if (indestructible) Zone.Battlefield else Zone.Graveyard
                Plain.giant hasKeyword Keyword.Trample.kind
                Plain.ogre lacksKeyword Keyword.Trample.kind
            }
            dealCombatDamage()
            expect { bob.life shouldBe if (indestructible) 17 else 15 }
        }
    }

    // CR 702.19b, 509.1a: another creature still blocking it is dealt lethal damage first; a creature not blocking can't be the target
    @Test
    fun theVanguardWithASecondBlocker() = scenario {
        alice.battlefield("Mountain", "Plains", Plain.giant)
        alice.hand(unhorse)
        bob.battlefield(Plain.bear, Plain.elf, Plain.turtle)
        attackBob(Plain.giant)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.bear to Plain.giant, Plain.elf to Plain.giant)
        alice.casts(unhorse)
        assertEquals(setOf(target(Plain.bear), target(Plain.elf)), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target(Plain.bear))))
        playOut()
        dealCombatDamage()
        expect {
            bob.life shouldBe 16
            Plain.elf.zone shouldBe Zone.Graveyard
            Plain.turtle.zone shouldBe Zone.Battlefield
        }
    }
}
