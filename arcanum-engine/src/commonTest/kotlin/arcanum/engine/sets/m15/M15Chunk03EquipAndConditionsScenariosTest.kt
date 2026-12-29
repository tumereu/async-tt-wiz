package arcanum.engine.sets.m15

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** M15 chunk 03, played: Equipment that changes controller, becomes a creature or prevents an amount counted each time; conditions about exile, any
 * player's lands and the greatest power; an "unless" a target opponent may pay in two ways; copies of an exiled card; a guess about a card in hand.
 * The cards are invented, with the real cards' oracle text. */
class M15Chunk03EquipAndConditionsScenariosTest {
    private fun equipment(name: String, cost: String, text: String) = Cards.invent(name, cost, "Artifact — Equipment", text.trimIndent())

    private val pendant = equipment("Covetous Pendant", "{4}", """
        Equipped creature gets +2/+0 and has vigilance and "At the beginning of your upkeep, draw a card."
        Whenever equipped creature dies, target opponent gains control of this Equipment.
        Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val barding = equipment("Restless Barding", "{4}", """
        Equipped creature gets +4/+4.
        {0}: Until end of turn, this permanent becomes a 4/4 Spirit artifact creature that's no longer an Equipment. Activate only if you control no creatures.
        Equip {4} ({4}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val aegis = equipment("Aegis of the Gathered", "{1}", """
        If a source would deal damage to equipped creature, prevent X of that damage, where X is the number of creatures you control.
        Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val cuirass = equipment("Pitfighter's Cuirass", "{3}", """
        Equipped creature gets +2/+2 and has trample. (It can deal excess combat damage to the player or planeswalker it's attacking.)
        Equip {4} ({4}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val stew = equipment("Scalding Stew", "{1}", """
        Equipped creature can't be blocked.
        Whenever equipped creature is dealt damage, destroy it.
        Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val mitts = equipment("Cutpurse Mitts", "{2}", """
        Whenever equipped creature deals combat damage to a player, you may draw a card.
        Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val keeper = Cards.invent("Keeper of the Outer Dark", "{2}{W}", "Creature — Human Wizard", """
        Vigilance (Attacking doesn't cause this creature to tap.)
        This creature gets +2/+2 as long as an opponent owns a card in exile.
    """.trimIndent(), "2/2")
    private val fusewright = Cards.invent("Goblin Fusewright", "{1}{R}", "Creature — Goblin Warrior",
        "At the beginning of your upkeep, create a colorless artifact token named Land Mine with \"{R}, Sacrifice this token: This token deals 2 damage to target attacking creature without flying.\" Then flip a coin. If you lose the flip, this creature deals 2 damage to itself.",
        "1/2")
    private val torturer = Cards.invent("Lenient Torturer", "{3}{B}{B}", "Creature — Demon", """
        Flying
        At the beginning of your upkeep, draw a card unless target opponent sacrifices a creature of their choice or pays 3 life.
    """.trimIndent(), "5/3")
    private val floe = Cards.invent("Floe Breaker", "{4}{U}{U}", "Creature — Elemental", """
        Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
        This creature can't attack unless there is a Mountain on the battlefield.
    """.trimIndent(), "5/5")
    private val prank = Cards.invent("Shapewright's Prank", "{1}{U}{U}", "Instant",
        "Until end of turn, each creature target player controls loses all abilities and becomes a blue Frog with base power and toughness 1/1.")
    private val rule = Cards.invent("Rule of the Strongest", "{5}{R}", "Enchantment",
        "At the beginning of combat on your turn, if you control each creature on the battlefield with the greatest power, gain control of target creature an opponent controls until end of turn. Untap that creature. It gains haste until end of turn. (It can attack and {T} this turn.)")
    private val excavation = Cards.invent("Reckless Excavation", "{3}{R}", "Enchantment", """
        You can't play lands.
        Sacrifice a land: Draw two cards. Activate only once each turn.
    """.trimIndent())
    private val keshra = Cards.invent("Keshra, Firemaster", "{2}{R}{R}", "Legendary Planeswalker — Chandra", """
        [+1]: Keshra deals 1 damage to target player or planeswalker and 1 damage to up to one target creature that player or that planeswalker's controller controls. That creature can't block this turn.
        [0]: Exile the top card of your library. You may play it this turn.
        [−7]: Exile the top ten cards of your library. Choose an instant or sorcery card exiled this way and copy it three times. You may cast the copies without paying their mana costs.
    """.trimIndent(), loyalty = "4")
    private val sphinx = Cards.invent("Sphinx of Riddled Bargains", "{3}{U}{U}", "Creature — Sphinx", """
        Flying
        Whenever this creature deals combat damage to a player, choose a card in your hand. That player guesses whether the card's mana value is greater than 4. If the player guessed wrong, you may cast the card without paying its mana cost.
    """.trimIndent(), "4/4")

    private val page = Cards.invent("Gravel Page", "{W}", "Creature — Human", "", "2/2")
    private val sentry = Cards.invent("Loam Sentry", "{1}{G}", "Creature — Elf", "", "2/2")
    private val brute = Cards.invent("Slate Brute", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val titan = Cards.invent("Basalt Titan", "{4}{R}", "Creature — Giant", "", "5/5")
    private val tortoise = Cards.invent("Ochre Tortoise", "{3}{G}{G}", "Creature — Turtle", "", "5/5")
    private val kestrel = Cards.invent("Gale Kestrel", "{1}{U}", "Creature — Bird", "Flying", "2/2")
    private val porter = Cards.invent("Brass Porter", "{4}", "Artifact Creature — Construct", "", "3/3")
    private val lashing = Cards.invent("Ember Lashing", "{R}", "Instant", "Ember Lashing deals 3 damage to any target.")
    private val ending = Cards.invent("Quiet Ending", "{B}", "Instant", "Destroy target creature.")
    private val swell = Cards.invent("Sudden Swell", "{G}", "Instant", "Target creature gets +3/+3 until end of turn.")
    private val levy = Cards.invent("Grim Levy", "{3}{B}{B}", "Sorcery", "Each opponent loses 3 life.")

    private fun Scenario.attachedTo(equipment: String): TargetRef? = state.objOrThrow(card(equipment)).attachedTo

    /** From the end of [before]'s turn [number] to the next player's upkeep, its triggers on the Stack or asking for targets. */
    private fun Scenario.toUpkeepAfter(before: ScenarioPlayer, number: Int) {
        turn(number, active = before, step = TurnStep.End)
        advanceTo(TurnStep.Upkeep, number + 1)
    }

    // ---- Equipment

    // CR 603.10a, 611.2a, 301.5d: the player it goes to controls it unattached, may equip it, and controls its trigger the next time
    @Test
    fun pendantGoesFromPlayerToPlayer() = scenario(players = 3) {
        alice.battlefield("Swamp", page, pendant)
        attach(pendant, page)
        alice.hand(ending)
        bob.library("Forest", "Forest")
        carol.library("Forest", "Forest", "Forest")
        carol.battlefield("Island", "Island", "Swamp", brute)
        carol.hand(ending)
        expect { page.power shouldBe 4 }
        alice.casts(ending, target = page)
        resolveAll()
        assertEquals(setOf(target("bob"), target("carol")), decision<Decision.Targets>().options.toSet())
        targets("carol")
        resolveAll()
        assertNull(attachedTo(pendant))
        expect { pendant.controller shouldBe carol.id }
        advanceTo(TurnStep.PrecombatMain, 3)
        carol.activates(pendant, target = brute, paying = listOf("Island#0", "Island#1"))
        resolveAll()
        expect {
            brute.power shouldBe 5
            brute hasKeyword Keyword.Vigilance.kind
        }
        carol.casts(ending, target = brute)
        resolveAll()
        assertEquals(setOf(target("alice"), target("bob")), decision<Decision.Targets>().options.toSet())
        targets("alice")
        resolveAll()
        expect { pendant.controller shouldBe alice.id }
    }

    // CR 113.8, 109.5: the granted ability is the creature's: its controller draws in their own upkeep, not the Equipment's controller
    @Test
    fun pendantDrawsForTheCreaturesController() = scenario(players = 3) {
        alice.battlefield(pendant)
        bob.battlefield(brute)
        attach(pendant, brute)
        alice.library("Forest", "Forest")
        bob.library("Forest", "Forest")
        toUpkeepAfter(alice, number = 1)
        resolveAll()
        expect {
            bob.hand.size shouldBe 1
            alice.hand.size shouldBe 0
        }
    }

    // CR 205.1b, 613.4b, 302.6: a 4/4 Spirit artifact creature this turn, an Equipment again the next
    @Test
    fun bardingFightsOnItsOwn() = scenario {
        alice.battlefield(barding)
        bob.library("Forest", "Forest")
        alice.activates(barding)
        resolveAll()
        expect {
            barding.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            barding.subtypes shouldBe listOf(Subtype("Spirit"))
            barding.power shouldBe 4
            barding.toughness shouldBe 4
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(barding)
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) bob.blocks()
        advanceTo(TurnStep.CombatDamage)
        expect { bob.life shouldBe 16 }
        advanceTo(TurnStep.Upkeep, 2)
        expect {
            barding.types shouldBe listOf(CardType.Artifact)
            barding.subtypes shouldBe listOf(Subtype("Equipment"))
        }
    }

    // CR 602.5: only while you control no creatures; being one itself, it can't be activated again
    @Test
    fun bardingStaysAnEquipmentBesideACreature() {
        scenario {
            alice.battlefield(barding, page)
            assertFailsWith<IllegalArgumentException> { alice.activates(barding) }
        }
        scenario {
            alice.battlefield(barding)
            bob.battlefield(page)
            alice.activates(barding)
            resolveAll()
            assertFailsWith<IllegalArgumentException> { alice.activates(barding) }
        }
    }

    // CR 301.5c, 704.5p: attached to another player's creature, it becomes unattached as it turns into a creature, and stays so
    @Test
    fun bardingLeavesTheCreatureItWasOn() = scenario {
        alice.battlefield(barding)
        bob.battlefield(page)
        attach(barding, page)
        bob.library("Forest", "Forest")
        expect { page.power shouldBe 6 }
        alice.activates(barding)
        resolveAll()
        assertNull(attachedTo(barding))
        expect { page.power shouldBe 2 }
        advanceTo(TurnStep.Upkeep, 2)
        assertNull(attachedTo(barding))
    }

    // CR 615.10: X (2) of each blocker's damage: of 2 and 3 there remain 0 and 1
    @Test
    fun aegisPreventsFromEachSource() = scenario {
        alice.battlefield(page, sentry, aegis)
        attach(aegis, page)
        bob.battlefield(kestrel, brute)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(page)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(kestrel to page, brute to page)
        var guard = 10
        while (pending !is Decision.Divide && guard-- > 0) allPass()
        divideAsSuggested()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            page.zone shouldBe Zone.Battlefield
            page.view.obj?.damage shouldBe 1
        }
    }

    // CR 611.3a: X is counted as the damage would be dealt: with the other creature gone, 1 of 3 is prevented and the 2/2 dies
    @Test
    fun aegisCountsAsTheDamageIsDealt() = scenario {
        alice.battlefield("Mountain", "Swamp", page, sentry, aegis)
        attach(aegis, page)
        alice.hand(lashing, ending)
        alice.casts(lashing, target = page)
        alice.casts(ending, target = sentry)
        resolveAll()
        expect {
            sentry.zone shouldBe Zone.Graveyard
            page.zone shouldBe Zone.Graveyard
        }
    }

    // CR 109.5: "you" is the Equipment's controller, whoever controls the creature
    @Test
    fun aegisCountsItsControllersCreatures() = scenario(players = 3) {
        alice.battlefield("Mountain", aegis, sentry, brute, titan)
        carol.battlefield(page)
        attach(aegis, page)
        alice.hand(lashing)
        alice.casts(lashing, target = page)
        resolveAll()
        expect {
            page.zone shouldBe Zone.Battlefield
            page.view.obj?.damage shouldBe 0
        }
    }

    // CR 702.6a, 702.19b: equipped, a 2/2 is a 4/4 whose excess damage goes past the blocker
    @Test
    fun cuirassTramplesOver() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", page, cuirass)
        bob.battlefield(sentry)
        alice.activates(cuirass, target = page)
        resolveAll()
        expect {
            page.power shouldBe 4
            page.toughness shouldBe 4
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(page)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(sentry to page)
        var guard = 10
        while (pending !is Decision.Divide && guard-- > 0) allPass()
        divideAsSuggested()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            sentry.zone shouldBe Zone.Graveyard
            bob.life shouldBe 18
        }
    }

    // CR 701.8a, 608.2c: any damage destroys the creature (not the Equipment)
    @Test
    fun stewDestroysWhatIsHurt() = scenario {
        alice.battlefield("Mountain", titan, stew)
        attach(stew, titan)
        alice.hand(lashing)
        alice.casts(lashing, target = titan)
        resolveAll()
        expect {
            titan.zone shouldBe Zone.Graveyard
            stew.zone shouldBe Zone.Battlefield
        }
    }

    // CR 509.1b
    @Test
    fun stewMakesUnblockable() = scenario {
        alice.battlefield(titan, stew)
        attach(stew, titan)
        bob.battlefield(sentry)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(titan)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(sentry to titan) }
    }

    // CR 603.5: the draw is optional
    @Test
    fun mittsMayDraw() {
        for (draws in listOf(true, false)) scenario {
            alice.battlefield(page, mitts)
            attach(mitts, page)
            alice.library("Forest", "Forest")
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(page)
            advanceTo(TurnStep.DeclareBlockers)
            if (state.priority.holder == null) bob.blocks()
            advanceTo(TurnStep.CombatDamage)
            resolveAll()
            may(draws)
            expect { alice.hand.size shouldBe if (draws) 1 else 0 }
        }
    }

    // ---- Conditions

    // CR 108.3, 611.3a: a card an opponent owns, for as long as it is there; your own doesn't count
    @Test
    fun keeperWatchesTheOpponentsExile() {
        scenario(players = 3) {
            alice.battlefield(keeper)
            alice.exile("Forest")
            expect { keeper.power shouldBe 2 }
        }
        scenario(players = 3) {
            alice.battlefield(keeper)
            carol.exile("Island")
            expect { keeper.power shouldBe 4 }
            move("Island", Zone.Graveyard)
            expect {
                keeper.power shouldBe 2
                keeper.toughness shouldBe 2
            }
        }
    }

    // CR 508.1c, 109.2: no Mountain anywhere, no attack
    @Test
    fun floeNeedsAMountain() = scenario(players = 3) {
        alice.battlefield(floe, "Island")
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks(floe, defender = "bob") }
    }

    // CR 508.1c: the Mountain of a player who is neither attacking nor attacked is enough
    @Test
    fun floeAttacksWithAnyonesMountain() = scenario(players = 3) {
        alice.battlefield(floe)
        carol.battlefield("Mountain")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(floe, defender = "bob")
        assertEquals(listOf(card(floe)), state.combat?.attackers.orEmpty().map { it.id })
    }

    // CR 603.4: the greatest power is Alice's alone (twice), so she takes a creature, untapped and with haste, until end of turn
    @Test
    fun theStrongestTakesACreature() = scenario(players = 3) {
        alice.battlefield(rule, titan, "Forest")
        alice.battlefield(tortoise)
        bob.library("Forest")
        carol.battlefield(brute, tapped = true)
        advanceTo(TurnStep.BeginningOfCombat)
        playOut(brute)
        expect {
            brute.controller shouldBe alice.id
            brute.tapped shouldBe false
            brute hasKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(brute, defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) carol.blocks()
        advanceTo(TurnStep.Upkeep, 2)
        expect { brute.controller shouldBe carol.id }
    }

    // CR 603.4: an opponent's creature with as much power: not each creature with the greatest power is Alice's
    @Test
    fun aTieIsNotEnough() = scenario(players = 3) {
        alice.battlefield(rule, titan)
        bob.battlefield(brute)
        carol.battlefield(tortoise)
        advanceTo(TurnStep.BeginningOfCombat)
        assertNull(pending)
        expect { stack.isEmpty() }
    }

    // CR 603.4: asked again as it resolves; the target itself has grown past Alice's greatest power
    @Test
    fun theStrongestIsAskedAgainOnResolution() = scenario {
        alice.battlefield(rule, titan)
        bob.battlefield(brute, "Forest")
        bob.hand(swell)
        advanceTo(TurnStep.BeginningOfCombat)
        if (pending is Decision.Targets) targets(brute)
        alice.passes()
        bob.casts(swell, target = brute)
        resolveAll()
        expect {
            brute.power shouldBe 6
            brute.controller shouldBe bob.id
        }
    }

    // ---- Triggers and choices

    // CR 705.2, 608.2c: the token is made whatever the flip; losing it kills the 1/2
    @Test
    fun fusewrightFlipsForItsLife() {
        for (won in listOf(true, false)) scenario {
            alice.battlefield(fusewright)
            alice.library("Forest")
            random(Answer.CoinFlip(won))
            toUpkeepAfter(bob, number = 2)
            allPass()
            assertEquals(1, tokens("Land Mine").size)
            expect { fusewright.zone shouldBe if (won) Zone.Battlefield else Zone.Graveyard }
        }
    }

    // CR 608.2h: gone before its trigger resolves, it still makes the token; the damage finds nothing
    @Test
    fun fusewrightGoneStillMakesTheMine() = scenario {
        alice.battlefield(fusewright, "Swamp")
        alice.hand(ending)
        alice.library("Forest")
        random(Answer.CoinFlip(false))
        toUpkeepAfter(bob, number = 2)
        alice.casts(ending, target = fusewright)
        resolveAll()
        assertEquals(1, tokens("Land Mine").size)
        expect { fusewright.zone shouldBe Zone.Graveyard }
    }

    // CR 115.1: of Bob's creatures, only the attacker without flying
    @Test
    fun landMineHitsAnAttackerOnTheGround() = scenario {
        alice.battlefield(fusewright, "Mountain")
        alice.library("Forest")
        bob.library("Forest")
        bob.battlefield(page, kestrel, sentry)
        random(Answer.CoinFlip(true))
        toUpkeepAfter(bob, number = 2)
        allPass()
        advanceTo(TurnStep.DeclareAttackers, 4)
        bob.attacks(page, kestrel)
        while (state.priority.holder != alice.id) passPriority()
        alice.activates("Land Mine")
        assertEquals(listOf(target(page)), decision<Decision.Targets>().options)
        playOut(page)
        assertEquals(0, tokens("Land Mine").size)
        expect { page.zone shouldBe Zone.Graveyard }
    }

    /** Alice's upkeep with her Torturer, Carol its target; Bob, who could pay, is never asked. */
    private fun Scenario.carolIsAsked(hasCreature: Boolean = true, life: Int = 20) {
        alice.battlefield(torturer)
        alice.library("Forest", "Forest")
        bob.battlefield(sentry)
        if (hasCreature) carol.battlefield(page, brute)
        carol.life = life
        toUpkeepAfter(carol, number = 3)
        assertEquals(setOf(target("bob"), target("carol")), decision<Decision.Targets>().options.toSet())
        targets("carol")
        resolveAll()
    }

    private fun Scenario.carolPays(how: String) {
        assertEquals(carol.id, decision<Decision.May>().player)
        answer(Answer.YesNo(true))
        (pending as? Decision.ChooseOption)?.let { d -> answer(Answer.Option(d.options.first { how in it })) }
    }

    // CR 118.12a: a creature of her choice, and no card is drawn
    @Test
    fun torturerPaidWithACreature() = scenario(players = 3) {
        carolIsAsked()
        carolPays("acrifice")
        carol.chooses(page)
        resolveAll()
        expect {
            page.zone shouldBe Zone.Graveyard
            brute.zone shouldBe Zone.Battlefield
            carol.life shouldBe 20
            alice.hand.size shouldBe 0
        }
    }

    // CR 118.12a, 119.4
    @Test
    fun torturerPaidWithLife() = scenario(players = 3) {
        carolIsAsked()
        carolPays("life")
        resolveAll()
        expect {
            carol.life shouldBe 17
            page.zone shouldBe Zone.Battlefield
            alice.hand.size shouldBe 0
        }
    }

    // CR 118.12a: not paid, the card is drawn
    @Test
    fun torturerUnpaidDraws() = scenario(players = 3) {
        carolIsAsked()
        may(false)
        resolveAll()
        expect {
            carol.life shouldBe 20
            alice.hand.size shouldBe 1
        }
    }

    // CR 118.3, 119.4: with no creature and 2 life she can pay neither
    @Test
    fun torturerDrawsWhenNothingCanBePaid() = scenario(players = 3) {
        carolIsAsked(hasCreature = false, life = 2)
        if (pending is Decision.May) {
            assertEquals(false, decision<Decision.May>().payable)
            may(false)
        }
        resolveAll()
        expect {
            carol.life shouldBe 2
            alice.hand.size shouldBe 1
        }
    }

    // CR 611.2c, 613.1d-f, 613.4b-c: Carol's creatures as it resolves; an artifact stays one, a counter still counts; over at end of turn
    @Test
    fun prankMakesFrogsOfOnePlayersCreatures() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(prank)
        bob.battlefield(brute)
        bob.library("Forest")
        carol.battlefield(kestrel)
        carol.battlefield(porter, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        carol.hand(titan)
        alice.casts(prank, target = "carol")
        resolveAll()
        move(titan, Zone.Battlefield)
        expect {
            kestrel.power shouldBe 1
            kestrel lacksKeyword Keyword.Flying.kind
            kestrel.subtypes shouldBe listOf(Subtype("Frog"))
            porter.power shouldBe 2
            porter.toughness shouldBe 2
            porter.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            brute.power shouldBe 3
            titan.power shouldBe 5
        }
        advanceTo(TurnStep.Upkeep, 2)
        expect {
            kestrel.power shouldBe 2
            kestrel hasKeyword Keyword.Flying.kind
            porter.power shouldBe 4
        }
    }

    // CR 101.2, 305.1
    @Test
    fun excavationForbidsLandPlays() = scenario {
        alice.battlefield(excavation)
        alice.hand("Forest")
        assertFailsWith<IllegalArgumentException> { alice.plays("Forest") }
    }

    // CR 602.5b: once each turn, also on another player's; that player may play lands
    @Test
    fun excavationDrawsOnceEachTurn() = scenario {
        alice.battlefield(excavation, "Mountain", "Plains", "Swamp")
        alice.library("Forest", "Forest", "Forest", "Forest")
        bob.library("Forest")
        bob.hand("Island")
        alice.activates(excavation, choosing = listOf("Mountain"))
        resolveAll()
        expect { alice.hand.size shouldBe 2 }
        advanceTo(TurnStep.PrecombatMain, 2)
        bob.plays("Island")
        expect { bob.battlefield has "Island" }
        bob.passes()
        alice.activates(excavation, choosing = listOf("Plains"))
        resolveAll()
        expect {
            alice.hand.size shouldBe 4
            alice.battlefield has "Swamp"
        }
        bob.passes()
        assertFailsWith<IllegalArgumentException> { alice.activates(excavation, choosing = listOf("Swamp")) }
    }

    // ---- Keshra

    // CR 115.1, 509.1b: a creature the damaged player controls, which then can't block
    @Test
    fun keshraHurtsAPlayerAndTheirCreature() = scenario(players = 3) {
        alice.battlefield(keshra, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield(titan)
        bob.battlefield(sentry)
        carol.battlefield(brute)
        alice.activates(keshra, targets = listOf("carol", brute))
        resolveAll()
        expect {
            carol.life shouldBe 19
            brute.view.obj?.damage shouldBe 1
            sentry.view.obj?.damage shouldBe 0
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(titan, defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) assertFailsWith<IllegalArgumentException> { carol.blocks(brute to titan) }
    }

    // CR 707.12, 707.12a, 704.5e: three copies, two cast and one not; each has its own target; the ten cards stay in exile
    @Test
    fun keshraCopiesAnExiledSpell() = scenario(players = 3) {
        alice.battlefield(keshra, counters = listOf(CounterKind.Loyalty to 7))
        alice.library("Forest", lashing, "Forest", levy, "Forest", "Forest", titan, "Forest", "Forest", "Forest", "Island")
        alice.activates(keshra, ability = 2)
        allPass()
        assertEquals(2, decision<Decision.ChooseObjects>().options.size)
        alice.chooses(lashing)
        val casts = ArrayDeque(listOf("bob", "carol"))
        var guard = 20
        while (pending != null && guard-- > 0) {
            when (val d = pending) {
                is Decision.ChooseObjects -> answer(Answer.Objects(listOf(d.options.first())))
                is Decision.May -> answer(Answer.YesNo(casts.isNotEmpty()))
                is Decision.Targets -> targets(casts.removeFirst())
                else -> error("unexpected $d")
            }
        }
        expect { stack.names shouldBe listOf(lashing, lashing) }
        resolveAll()
        expect {
            bob.life shouldBe 17
            carol.life shouldBe 17
            alice.exile.size shouldBe 10
            alice.exile has lashing
            alice.library.names shouldBe listOf("Island")
            alice.graveyard.names shouldBe listOf(keshra)
        }
    }

    // CR 609.3: three cards are all there are, none of them an instant or sorcery: exiled, and nothing more
    @Test
    fun keshraFindsNoSpell() = scenario {
        alice.battlefield(keshra, counters = listOf(CounterKind.Loyalty to 7))
        alice.library("Forest", titan, "Forest")
        alice.activates(keshra, ability = 2)
        resolveAll()
        assertNull(pending)
        expect {
            stack.isEmpty()
            alice.exile.size shouldBe 3
        }
    }

    // ---- The guess

    /** The Sphinx hits Carol, Alice chooses [chosen] of her hand (with a second card beside it), Carol guesses [guess]. */
    private fun Scenario.carolGuesses(chosen: String, guess: String) {
        alice.battlefield(sphinx)
        alice.hand(chosen, "Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(sphinx, defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) carol.blocks()
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        alice.chooses(chosen)
        assertEquals(carol.id, decision<Decision.ChooseOption>().player)
        answer(Answer.Option(guess))
    }

    // CR 608.2g: guessed wrong, a sorcery is cast free in the combat damage step
    @Test
    fun sphinxCastsWhatWasGuessedWrong() = scenario(players = 3) {
        carolGuesses(levy, "no")
        assertEquals(alice.id, decision<Decision.May>().player)
        may(true)
        resolveAll()
        expect {
            bob.life shouldBe 17
            carol.life shouldBe 13
            alice.graveyard has levy
        }
    }

    // Guessed right: the card stays in hand and nothing is asked
    @Test
    fun sphinxKeepsWhatWasGuessedRight() = scenario(players = 3) {
        carolGuesses(levy, "yes")
        assertNull(pending)
        expect {
            alice.hand.size shouldBe 2
            stack.isEmpty()
        }
    }

    // Exactly 4 isn't greater than 4: "yes" is wrong
    @Test
    fun sphinxFourIsNotGreaterThanFour() = scenario(players = 3) {
        carolGuesses(porter, "yes")
        may(true)
        resolveAll()
        expect { porter.zone shouldBe Zone.Battlefield }
    }

    // CR 305.9: a land can't be cast, wrong guess or not (it is asked about like any other card, not to tell what it is)
    @Test
    fun sphinxCantCastALand() = scenario(players = 3) {
        carolGuesses("Forest", "yes")
        may(true)
        resolveAll()
        assertNull(pending)
        expect {
            alice.hand has "Forest"
            stack.isEmpty()
        }
    }

    // CR 609.3: with an empty hand there is no card to guess about
    @Test
    fun sphinxWithAnEmptyHand() = scenario {
        alice.battlefield(sphinx)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(sphinx)
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) bob.blocks()
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        assertNull(pending)
        expect {
            bob.life shouldBe 16
            stack.isEmpty()
        }
    }
}
