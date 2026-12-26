package arcanum.engine.sets.akh

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.change.Changes
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** AKH chunk 14, played: the top of the library, power and toughness, moves, prevention, reveals, sacrifices, searches, tapping and untapping. */
class AkhChunk14ZombiesAndTrialsScenariosTest {
    private val brick = CounterKind.Named("brick")

    private val keeper = Cards.invent("Keeper of the Royal Beasts", "{3}{G}", "Creature — Snake Cleric", """
        You may look at the top card of your library any time.
        You may cast creature spells from the top of your library.
        You can spend mana of any type to cast creature spells.
    """, "3/4")
    private val wanderer = Cards.invent("Gaunt Wanderer", "{3}{B}", "Creature — Horror", "This creature gets -1/-1 for each card in your hand.", "6/6")
    private val khopesh = Cards.invent("Whetted Khopesh", "{1}", "Artifact — Equipment", """
        Equipped creature gets +1/+1.
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val mastery = Cards.invent("Mastery of the Dead", "{3}{B}{B}", "Enchantment", """
        Zombies you control get +1/+1.
        When this enchantment enters, create two 2/2 black Zombie creature tokens.
    """)
    private val lord = Cards.invent("Lord of the Withered", "{2}{B}", "Creature — Zombie", """
        Other Zombies you control get +1/+1.
        {1}{B}, {T}: All Zombies gain menace until end of turn.
    """, "2/3")
    private val caracal = Cards.invent("Royal Dune Caracal", "{3}{W}{W}", "Creature — Cat", """
        Other Cats you control get +1/+1 and have lifelink. (Damage dealt by those creatures also causes you to gain that much life.)
        When this creature enters, create two 1/1 white Cat creature tokens with lifelink.
    """, "3/3")
    private val lizard = Cards.invent("Threshing Lizard", "{2}{R}", "Creature — Lizard",
        "This creature gets +1/+2 as long as you have one or fewer cards in hand.", "3/2")
    private val gale = Cards.invent("Gale of Return", "{2}{U}", "Instant", """
        Return target tapped creature to its owner's hand.
        Draw a card.
    """)
    private val vault = Cards.invent("Seer's Vault", "{4}", "Artifact", """
        {2}, {T}: Exile the top card of your library. Until end of turn, you may play that card. Put a brick counter on this artifact.
        {T}: Exile the top card of your library. Until end of turn, you may play that card without paying its mana cost. Activate only if there are three or more brick counters on this artifact.
    """)
    private val excavation = Cards.invent("Hallowed Excavation", "{3}{U}", "Sorcery",
        "Return up to two target cards with cycling from your graveyard to your hand.")
    private val scribe = Cards.invent("Scribe of the Studious", "{2}{U}", "Creature — Human Cleric",
        "{1}, {T}, Sacrifice this creature: Return target instant or sorcery card from your graveyard to your hand.", "2/2")
    private val moment = Cards.invent("Moment to Reflect", "{W}", "Instant", "Exile target creature that blocked or was blocked by a Zombie this turn.")
    private val ward = Cards.invent("Ward of the Hekma", "{4}{W}", "Enchantment",
        "If a source an opponent controls would deal damage to you, prevent 1 of that damage.")
    private val bounty = Cards.invent("Bounty of Rhonas", "{2}{G}", "Sorcery",
        "Reveal the top five cards of your library. You may put a creature card and/or an enchantment card from among them into your hand. Put the rest into your graveyard.")
    private val layBare = Cards.invent("Lay the Heart Bare", "{1}{B}", "Sorcery",
        "Target opponent reveals their hand. You choose a nonlegendary, nonland card from it. That player discards that card.")
    private val ordeal = Cards.invent("Ordeal of Ambition", "{1}{B}", "Enchantment", """
        When this enchantment enters, target opponent sacrifices a creature of their choice.
        When a Cartouche you control enters, return this enchantment to its owner's hand.
    """)
    private val resolve = Cards.invent("Resolve of the Champion", "{4}{W}", "Enchantment", """
        When this enchantment enters, you may search your library and/or graveyard for a card named Gideon, Dune Exemplar, reveal it, and put it into your hand. If you search your library this way, shuffle.
        Creatures you control get +1/+1.
    """)
    private val drake = Cards.invent("Riddle Drake", "{1}{U}{R}", "Creature — Drake", """
        Flying
        Riddle Drake's power is equal to the number of instant and sorcery cards in your graveyard.
    """, "*/4")
    private val wrapper = Cards.invent("Wrapping Mummy", "{1}{W}", "Creature — Zombie",
        "Whenever another Zombie you control enters, you may tap target artifact or creature.", "2/2")
    private val falcon = Cards.invent("Falcon of the Trials", "{2}{W}", "Creature — Bird Soldier", """
        Flying
        {1}{W}: Untap target creature. Activate only if you control a Gideon planeswalker.
    """, "2/2")
    private val prowler = Cards.invent("Initiate's Prowler", "{1}{G}", "Creature — Cat",
        "Whenever this creature deals combat damage to a player, untap target creature or land.", "3/1")
    private val dueller = Cards.invent("Duelling Mummy", "{3}{W}", "Creature — Zombie", "When this creature enters, untap target creature.", "3/3")

    private val gideon = Cards.invent("Gideon, Dune Exemplar", "{4}{W}", "Legendary Planeswalker — Gideon", "[+1]: You gain 1 life.", loyalty = "5")
    private val ox = Cards.invent("Akh14 Ox", "{1}{W}", "Creature — Ox", "", "3/3")
    private val boar = Cards.invent("Akh14 Boar", "{1}{G}", "Creature — Boar", "", "5/2")
    private val ghoul = Cards.invent("Akh14 Ghoul", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val shambler = Cards.invent("Akh14 Shambler", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val lynx = Cards.invent("Akh14 Lynx", "{W}", "Creature — Cat", "", "2/2")
    private val hero = Cards.invent("Akh14 Hero", "{1}{W}", "Legendary Creature — Human", "", "2/2")
    private val rock = Cards.invent("Akh14 Rock", "{1}", "Artifact", "")
    private val banner = Cards.invent("Akh14 Banner", "{W}", "Enchantment", "")
    private val idol = Cards.invent("Akh14 Idol", "{1}{G}", "Enchantment Creature — Spirit", "", "1/1")
    private val cheer = Cards.invent("Akh14 Cheer", "{W}", "Instant", "You gain 1 life.")
    private val insight = Cards.invent("Akh14 Insight", "{U}", "Sorcery", "Draw two cards.")
    private val slay = Cards.invent("Akh14 Slay", "{B}", "Instant", "Destroy target creature.")
    private val refresh = Cards.invent("Akh14 Refresh", "{U}", "Instant", "Untap target creature.")
    private val spark = Cards.invent("Akh14 Spark", "{R}", "Instant", "Akh14 Spark deals 3 damage to target player.")
    private val prick = Cards.invent("Akh14 Prick", "{R}", "Instant", "Akh14 Prick deals 1 damage to target player.")
    private val cycler = Cards.invent("Akh14 Cycler", "{3}{R}", "Creature — Lizard", "Cycling {2} ({2}, Discard this card: Draw a card.)", "3/3")
    private val swampcycler = Cards.invent("Akh14 Swampcycler", "{5}{B}", "Creature — Horror",
        "Swampcycling {2} ({2}, Discard this card: Search your library for a Swamp card, reveal it, put it into your hand, then shuffle.)", "5/5")
    private val cartouche = Cards.invent("Akh14 Cartouche", "{U}", "Enchantment — Aura Cartouche", """
        Enchant creature you control
        Enchanted creature gets +1/+1.
    """)

    private fun Scenario.canCast(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).any { it is Input.Cast && it.card == card(name) }

    private fun Scenario.canActivate(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    /** Gives [thief] control of [name] from the start (setup only). */
    private fun Scenario.steals(thief: ScenarioPlayer, name: String) =
        effect(thief, Mechanic.ControlledBy(Players.You), on = listOf(name), duration = Duration.Indefinitely)

    // ---- The top of the library

    // CR 401.5, 601.2a, 609.4b: Alice alone sees the top card; a creature there is cast with any mana, a sorcery there is not
    @Test
    fun keeperCastsCreaturesFromTheTopWithAnyMana() = scenario {
        alice.battlefield(keeper, "Island", "Island", "Island", "Island")
        alice.library(boar, insight, "Forest")
        assertTrue(card(boar) in Host.visible(state, alice.id))
        assertFalse(card(boar) in Host.visible(state, bob.id))
        assertFalse(card(insight) in Host.visible(state, alice.id))
        assertTrue(canCast(alice, boar))
        assertFalse(canCast(alice, insight))
        alice.casts(boar, way = permitted(boar))
        playOut()
        expect { boar.zone shouldBe Zone.Battlefield }
        assertTrue(card(insight) in Host.visible(state, alice.id))
        assertFalse(canCast(alice, insight))
    }

    // ---- Power and toughness

    // CR 613.4c, 704.5f: only its controller's hand counts; with six cards there it has toughness 0
    @Test
    fun wandererShrinksWithItsControllersHand() = scenario {
        alice.battlefield(wanderer, "Island")
        alice.hand(insight, ox, ox, ox, ox)
        alice.library("Forest", "Forest", "Forest")
        bob.hand(ox, ox, ox)
        expect {
            wanderer.power shouldBe 1
            wanderer.toughness shouldBe 1
        }
        alice.casts(insight)
        expect { wanderer.power shouldBe 2 }
        playOut()
        expect {
            alice.hand.size shouldBe 6
            alice.graveyard has wanderer
        }
    }

    // CR 301.5b-c, 702.6a, 613.4c: moving it moves the bonus; when its creature dies it stays, unattached; an opponent's creature is no target
    @Test
    fun khopeshMovesBetweenCreatures() = scenario {
        alice.battlefield(khopesh, ox, boar, "Swamp", "Swamp", "Swamp")
        alice.hand(slay)
        bob.battlefield(ghoul)
        alice.activates(khopesh, target = ox)
        playOut()
        expect {
            ox.power shouldBe 4
            ox.toughness shouldBe 4
        }
        alice.activates(khopesh)
        assertEquals(setOf(target(ox), target(boar)), decision<Decision.Targets>().options.toSet())
        targets(boar)
        playOut()
        expect {
            ox.power shouldBe 3
            boar.power shouldBe 6
            boar.toughness shouldBe 3
        }
        alice.casts(slay, target = boar)
        playOut()
        expect {
            alice.graveyard has boar
            khopesh.zone shouldBe Zone.Battlefield
            ox.power shouldBe 3
        }
    }

    // CR 613.4c, 603.6a: the tokens it makes and Alice's other Zombies, not Bob's nor her Ox
    @Test
    fun masteryRaisesTwoBiggerZombies() = scenario {
        alice.battlefield(ghoul, ox, *Array(5) { "Swamp" })
        bob.battlefield(shambler)
        alice.hand(mastery)
        alice.casts(mastery)
        playOut()
        val made = tokens("Zombie Token")
        assertEquals(2, made.size)
        expect {
            made.forEach {
                view[it]!!.controller shouldBe alice.id
                CardRef(it, "token").power shouldBe 3
            }
            ghoul.toughness shouldBe 3
            ox.power shouldBe 3
            shambler.power shouldBe 2
        }
    }

    // CR 613.4c, 611.2c: not itself nor Bob's; menace for every Zombie there as it resolves, each player's, but not one that enters later
    @Test
    fun lordGivesEveryZombieMenace() = scenario {
        alice.battlefield(lord, ghoul, ox, *Array(4) { "Swamp" })
        bob.battlefield(shambler)
        expect {
            lord.power shouldBe 2
            ghoul.power shouldBe 3
            ghoul.toughness shouldBe 3
            shambler.power shouldBe 2
        }
        alice.activates(lord)
        playOut()
        expect {
            lord.tapped shouldBe true
            lord hasKeyword Keyword.Menace.kind
            ghoul hasKeyword Keyword.Menace.kind
            shambler hasKeyword Keyword.Menace.kind
            ox lacksKeyword Keyword.Menace.kind
        }
    }

    // CR 611.2c, 702.111b, 514.2: a Zombie that enters after it resolved has no menace; one with it isn't blocked by a single creature
    @Test
    fun lordsMenaceSkipsLaterZombiesAndLastsTheTurn() = scenario {
        alice.battlefield(lord, ghoul, *Array(4) { "Swamp" })
        alice.hand(shambler)
        bob.battlefield(ox, boar)
        bob.library("Forest", "Forest")
        alice.activates(lord)
        playOut()
        alice.casts(shambler)
        playOut()
        expect {
            shambler.power shouldBe 3
            shambler lacksKeyword Keyword.Menace.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ghoul)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(ox to ghoul) }
        bob.blocks()
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { ghoul lacksKeyword Keyword.Menace.kind }
    }

    // CR 613.4c, 702.15b, 702.15f: a token's two lifelinks gain life once; the Caracal itself has neither bonus
    @Test
    fun caracalLeadsTheOtherCats() = scenario {
        alice.battlefield(lynx, *Array(5) { "Plains" })
        bob.battlefield(prowler)
        alice.hand(caracal)
        alice.casts(caracal)
        playOut()
        val made = tokens("Cat Token")
        assertEquals(2, made.size)
        expect {
            made.forEach { CardRef(it, "token").power shouldBe 2 }
            caracal.power shouldBe 3
            caracal lacksKeyword Keyword.Lifelink.kind
            lynx.power shouldBe 3
            lynx hasKeyword Keyword.Lifelink.kind
            prowler.power shouldBe 3
            prowler lacksKeyword Keyword.Lifelink.kind
        }
    }

    // CR 702.15b, 702.15f: 2 damage by a token with lifelink twice gains 2 life, not 4
    @Test
    fun caracalsTokenGainsLifeOnce() = scenario {
        alice.battlefield(*Array(5) { "Plains" })
        alice.hand(caracal)
        alice.library("Forest", "Forest")
        bob.library("Forest", "Forest")
        alice.casts(caracal)
        playOut()
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(tokens("Cat Token").first(), target("bob")))))
        advanceTo(TurnStep.CombatDamage)
        playOut()
        expect {
            bob.life shouldBe 18
            alice.life shouldBe 22
        }
    }

    // CR 611.3a: judged all the time, on its controller's hand alone
    @Test
    fun lizardGrowsWithOneCardInHand() = scenario {
        alice.battlefield(lizard, "Plains")
        alice.hand(cheer, ox)
        expect {
            lizard.power shouldBe 3
            lizard.toughness shouldBe 2
        }
        alice.casts(cheer)
        expect {
            lizard.power shouldBe 4
            lizard.toughness shouldBe 4
        }
    }

    // CR 604.3, 208.2a: instants and sorceries of its controller's graveyard only, wherever the Drake is
    @Test
    fun drakeCountsItsControllersSpells() = scenario {
        alice.battlefield(drake, "Plains")
        alice.graveyard(insight, ox, rock)
        alice.hand(cheer)
        bob.graveyard(slay, spark)
        expect {
            drake.power shouldBe 1
            drake.toughness shouldBe 4
        }
        alice.casts(cheer)
        playOut()
        expect { drake.power shouldBe 2 }
    }

    // ---- Moves

    // CR 601.2c, 400.3: only a tapped creature is a target, and a stolen one goes to its owner
    @Test
    fun galeReturnsATappedCreatureToItsOwner() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(gale)
        alice.library("Forest", "Swamp")
        bob.battlefield(ox)
        carol.battlefield(boar, tapped = true)
        carol.battlefield(ghoul, tapped = true)
        steals(bob, boar)
        alice.casts(gale)
        assertEquals(setOf(target(boar), target(ghoul)), decision<Decision.Targets>().options.toSet())
        targets(boar)
        playOut()
        expect {
            carol.hand has boar
            bob.hand.size shouldBe 0
            alice.hand has "Forest"
        }
    }

    // CR 608.2b: untapped in response, its only target is illegal: nothing returns and no card is drawn
    @Test
    fun galeDoesNothingOnceItsTargetIsUntapped() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(gale)
        alice.library("Forest", "Swamp")
        bob.battlefield(ox, tapped = true)
        bob.battlefield("Island")
        bob.hand(refresh)
        alice.casts(gale, target = ox)
        alice.passes()
        bob.casts(refresh, target = ox)
        playOut()
        expect {
            ox.zone shouldBe Zone.Battlefield
            alice.hand.size shouldBe 0
            alice.graveyard has gale
        }
    }

    // CR 602.5b: two brick counters aren't enough
    @Test
    fun vaultsSecondAbilityNeedsThreeBricks() = scenario {
        alice.battlefield(vault, counters = listOf(brick to 2))
        alice.library(boar, "Island")
        assertFailsWith<IllegalArgumentException> { alice.activates(vault, ability = 1) }
    }

    // CR 611.2a, 118.9, 122.1: the first ability's card is paid for and its third counter opens the second, whose card is free
    @Test
    fun vaultChargesForTheFirstAndNotForTheSecond() = scenario {
        alice.battlefield(vault, counters = listOf(brick to 2))
        alice.battlefield(*Array(4) { "Forest" })
        alice.library(boar, wrapper, "Island")
        alice.activates(vault, ability = 0)
        playOut()
        expect {
            alice.exile has boar
            vault.counters(brick) shouldBe 3
        }
        alice.casts(boar, way = permitted(boar))
        playOut()
        expect {
            boar.zone shouldBe Zone.Battlefield
            (0..3).count { card("Forest", it).tapped } shouldBe 4
        }
        change(Changes.tap(state, card(vault), tapped = false)!!)
        alice.activates(vault, ability = 1)
        playOut()
        alice.casts(wrapper, way = permitted(wrapper))
        playOut()
        expect {
            wrapper.zone shouldBe Zone.Battlefield
            vault.counters(brick) shouldBe 3
        }
    }

    // CR 305.1, 514.2: an exiled land takes the turn's land play; a card not played by the end of the turn stays in exile for good
    @Test
    fun vaultsPermissionEndsWithTheTurn() {
        scenario {
            alice.battlefield(vault, "Forest", "Forest")
            alice.library("Island", "Swamp")
            alice.activates(vault, ability = 0)
            playOut()
            alice.plays("Island")
            expect { "Island".zone shouldBe Zone.Battlefield }
        }
        scenario {
            alice.battlefield(vault, "Plains", "Plains", "Plains")
            alice.library(cheer, "Swamp", "Swamp")
            bob.library("Forest", "Forest")
            alice.activates(vault, ability = 0)
            playOut()
            assertTrue(canCast(alice, cheer))
            advanceTo(TurnStep.PrecombatMain, turn = 3)
            assertFalse(canCast(alice, cheer))
            expect { alice.exile has cheer }
        }
    }

    // CR 702.29f, 115.6: a card with typecycling has cycling; other cards, and another player's, are no targets
    @Test
    fun excavationFindsCyclingAndTypecycling() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(excavation)
        alice.graveyard(cycler, swampcycler, ox)
        bob.graveyard(cycler)
        alice.casts(excavation)
        val d = decision<Decision.Targets>()
        assertEquals(setOf(target(swampcycler), TargetRef.Object(card(cycler, owner = alice))), d.options.toSet())
        assertEquals(0, d.min)
        assertEquals(2, d.max)
        answer(Answer.Targets(d.options))
        playOut()
        expect {
            alice.hand has cycler
            alice.hand has swampcycler
            alice.graveyard has ox
            bob.graveyard has cycler
        }
    }

    // CR 602.1a, 701.21a: it is gone as the cost, and only instants and sorceries are targets
    @Test
    fun scribeTradesItselfForASpell() = scenario {
        alice.battlefield(scribe, "Island")
        alice.graveyard(insight, cheer, ox)
        alice.activates(scribe)
        assertEquals(setOf(target(insight), target(cheer)), decision<Decision.Targets>().options.toSet())
        targets(cheer)
        while (pending != null) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        expect { alice.graveyard has scribe }
        playOut()
        expect {
            alice.hand has cheer
            alice.graveyard has insight
        }
    }

    // CR 509.1g-h, 608.2h: the creature that blocked a Zombie, that Zombie itself not; still so after combat with the Zombie dead
    @Test
    fun momentExilesACreatureThatBlockedAZombie() = scenario {
        alice.battlefield(ghoul, lynx, "Plains")
        alice.hand(moment)
        bob.battlefield(ox, wanderer, rock)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ghoul, lynx)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ox to ghoul, wanderer to lynx)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            alice.graveyard has ghoul
            ox.zone shouldBe Zone.Battlefield
        }
        alice.casts(moment, target = ox)
        playOut()
        expect {
            bob.exile has ox
            wanderer.zone shouldBe Zone.Battlefield
        }
    }

    // CR 509.1h: the attacker a Zombie blocked, not the unblocked attacker nor the Zombie; next turn it no longer counts
    @Test
    fun momentExilesACreatureAZombieBlocked() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(ghoul, lynx, "Plains")
        alice.hand(moment)
        bob.battlefield(ox, boar, hero)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ox, boar, hero)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(ghoul to ox, lynx to hero)
        while (state.priority.holder != alice.id) passPriority()
        alice.casts(moment)
        assertEquals(setOf(target(ox)), decision<Decision.Targets>().options.toSet())
        targets(ox)
        playOut()
        expect {
            bob.exile has ox
            ghoul.zone shouldBe Zone.Battlefield
        }
    }

    // CR 509.1h, 601.2c: a combat without a Zombie leaves it without a target
    @Test
    fun momentHasNoTargetWithoutAZombieInCombat() = scenario {
        alice.battlefield(lynx, ghoul, "Plains")
        alice.hand(moment)
        bob.battlefield(ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(lynx)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ox to lynx)
        assertFailsWith<IllegalArgumentException> { alice.casts(moment, target = ox) }
    }

    // ---- Prevention, reveals and sacrifices

    // CR 615.1a, 109.5: 1 from each opponent's source each time (combat too), none from Alice's own, nor from damage to another player
    @Test
    fun wardPreventsOneFromEachOpponentsSource() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(ward, "Mountain")
        alice.hand(prick)
        bob.battlefield(ox, ghoul, "Mountain", "Mountain", "Mountain")
        bob.hand(spark, spark, prick)
        bob.casts(spark, target = "alice")
        playOut()
        expect { alice.life shouldBe 18 }
        bob.casts(prick, target = "alice")
        playOut()
        expect { alice.life shouldBe 18 }
        bob.casts(spark, target = "carol")
        playOut()
        expect { carol.life shouldBe 17 }
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ox, ghoul, defender = "alice")
        advanceTo(TurnStep.CombatDamage)
        playOut()
        expect { alice.life shouldBe 15 }
        while (state.priority.holder != alice.id) passPriority()
        alice.casts(prick, target = "alice")
        playOut()
        expect { alice.life shouldBe 14 }
    }

    // CR 616.1: two of them prevent 1 each
    @Test
    fun twoWardsPreventTwo() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(ward, ward)
        bob.battlefield("Mountain")
        bob.hand(spark)
        bob.casts(spark, target = "alice")
        while (state.stack.isNotEmpty() || pending != null) {
            val d = pending
            if (d is Decision.ChooseReplacement) answer(Answer.Replacement(d.options.first().index)) else playOut()
        }
        expect { alice.life shouldBe 19 }
    }

    // CR 608.2d, 701.20a: one creature card and one enchantment card; an enchantment creature may be either; the rest is put into the graveyard
    @Test
    fun bountyTakesACreatureAndAnEnchantment() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(bounty)
        alice.library(ox, idol, banner, rock, "Island", boar)
        alice.casts(bounty)
        allPass()
        assertEquals(setOf(card(ox), card(idol)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(idol)
        assertEquals(listOf(card(banner)), decision<Decision.ChooseObjects>().options)
        alice.chooses(banner)
        playOut()
        expect {
            alice.hand has idol
            alice.hand has banner
            alice.hand.size shouldBe 2
            alice.graveyard has ox
            alice.graveyard has rock
            alice.graveyard has "Island"
            alice.library has boar
        }
    }

    // CR 608.2d: nothing need be taken
    @Test
    fun bountyMayTakeNothing() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(bounty)
        alice.library(ox, banner, rock, "Island", "Swamp", boar)
        alice.casts(bounty)
        playOut()
        expect {
            alice.hand.size shouldBe 0
            alice.graveyard.size shouldBe 6
        }
    }

    // CR 205.4a, 701.9b: Alice picks, among the cards neither legendary nor land; Carol's hand is untouched
    @Test
    fun layBareTakesNoLegendaryOrLandCard() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(layBare)
        bob.hand(hero, "Island", ox, rock)
        carol.hand(boar)
        alice.casts(layBare, target = "bob")
        allPass()
        val d = decision<Decision.ChooseObjects>()
        assertEquals(alice.id, d.player)
        assertEquals(setOf(card(ox), card(rock)), d.options.toSet())
        alice.chooses(rock)
        playOut()
        expect {
            bob.graveyard has rock
            bob.hand.size shouldBe 3
            carol.hand.size shouldBe 1
        }
    }

    // CR 609.3: with only legendary and land cards nothing is discarded
    @Test
    fun layBareFindsNothing() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(layBare)
        bob.hand(hero, "Island")
        alice.casts(layBare, target = "bob")
        playOut()
        expect {
            bob.hand.size shouldBe 2
            alice.graveyard has layBare
        }
    }

    // CR 701.21a, 608.2d, 603.6a: the targeted opponent chooses, the other keeps theirs; Alice's Cartouche brings it back, Bob's wouldn't
    @Test
    fun ordealMakesAnOpponentSacrificeAndReturns() = scenario(players = 3) {
        alice.battlefield(lynx, "Swamp", "Swamp", "Island")
        alice.hand(ordeal, cartouche)
        bob.battlefield(ox, boar, rock)
        carol.battlefield(ghoul)
        alice.casts(ordeal, paying = listOf("Swamp", "Swamp"))
        allPass()
        targets("bob")
        allPass()
        val d = decision<Decision.ChooseObjects>()
        assertEquals(bob.id, d.player)
        assertEquals(setOf(card(ox), card(boar)), d.options.toSet())
        bob.chooses(boar)
        playOut()
        expect {
            bob.graveyard has boar
            ox.zone shouldBe Zone.Battlefield
            ghoul.zone shouldBe Zone.Battlefield
            ordeal.zone shouldBe Zone.Battlefield
        }
        alice.casts(cartouche, target = lynx)
        playOut()
        expect {
            alice.hand has ordeal
            lynx.power shouldBe 3
        }
    }

    // CR 109.5: an opponent's Cartouche leaves it where it is
    @Test
    fun ordealIgnoresAnOpponentsCartouche() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(ordeal)
        bob.battlefield(ox, "Island")
        bob.hand(cartouche)
        bob.casts(cartouche, target = ox)
        playOut()
        expect {
            ox.power shouldBe 4
            ordeal.zone shouldBe Zone.Battlefield
        }
    }

    // ---- Searches, tapping and untapping

    // CR 701.23a, 201.2, 613.4c: found in the graveyard or the library by its name; Alice's creatures alone grow
    @Test
    fun resolveFindsGideon() {
        for (zone in listOf("graveyard", "library")) scenario {
            alice.battlefield(ox, *Array(5) { "Plains" })
            alice.hand(resolve)
            if (zone == "graveyard") alice.graveyard(gideon, rock) else alice.library("Island", gideon, rock)
            bob.battlefield(boar)
            alice.casts(resolve)
            playOut(gideon, options = listOf(zone))
            expect {
                alice.hand has gideon
                ox.power shouldBe 4
                ox.toughness shouldBe 4
                boar.power shouldBe 5
            }
        }
    }

    // CR 603.6a, 109.5, 608.2d: another Zombie of Alice's taps an artifact or creature, a land is no target; she may decline
    @Test
    fun wrapperTapsAnArtifactOrCreature() {
        for (may in listOf(true, false)) scenario {
            alice.battlefield(wrapper, "Swamp", "Swamp")
            alice.hand(ghoul)
            bob.battlefield(rock, ox, "Island")
            alice.casts(ghoul)
            allPass()
            assertEquals(listOf(rock, ox, wrapper, ghoul).map { target(it) }.toSet(), decision<Decision.Targets>().options.toSet())
            targets(rock)
            playOut(may = may)
            expect {
                rock.tapped shouldBe may
                ox.tapped shouldBe false
            }
        }
    }

    // CR 603.2, 109.5: neither its own entering, a creature that is no Zombie, nor an opponent's Zombie
    @Test
    fun wrapperIgnoresOtherEntries() {
        scenario {
            alice.battlefield(*Array(4) { "Plains" })
            alice.hand(wrapper, ox)
            bob.battlefield(rock, boar)
            alice.casts(wrapper)
            allPass()
            assertEquals(null, pending)
            assertTrue(state.stack.isEmpty())
            alice.casts(ox)
            allPass()
            assertEquals(null, pending)
            assertTrue(state.stack.isEmpty())
        }
        scenario {
            turn(number = 2, active = bob)
            alice.battlefield(wrapper, rock)
            bob.battlefield("Swamp", "Swamp")
            bob.hand(ghoul)
            bob.casts(ghoul)
            allPass()
            assertEquals(null, pending)
            assertTrue(state.stack.isEmpty())
            expect { ghoul.zone shouldBe Zone.Battlefield }
        }
    }

    // CR 602.5b, 109.5: only with a Gideon planeswalker of Alice's own; then at any time, more than once
    @Test
    fun falconNeedsYourGideon() {
        scenario {
            alice.battlefield(falcon, "Plains", "Plains")
            alice.battlefield(ox, tapped = true)
            bob.battlefield(gideon, counters = listOf(CounterKind.Loyalty to 5))
            assertFalse(canActivate(alice, falcon))
            assertFailsWith<IllegalArgumentException> { alice.activates(falcon, target = ox) }
        }
        scenario {
            alice.battlefield(falcon, "Plains", "Plains")
            alice.battlefield(gideon, counters = listOf(CounterKind.Loyalty to 5))
            alice.battlefield(ox, tapped = true)
            assertTrue(canActivate(alice, falcon))
            alice.activates(falcon, target = ox)
            playOut()
            expect { ox.tapped shouldBe false }
        }
    }

    // CR 510.2, 603.2: a creature (itself too) or a land of any player, not an artifact
    @Test
    fun prowlerUntapsACreatureOrLand() = scenario {
        alice.battlefield(prowler)
        alice.battlefield("Forest", tapped = true)
        bob.battlefield(rock, tapped = true)
        bob.battlefield("Island")
        hits(prowler)
        assertEquals(setOf(prowler, "Forest", "Island").map { target(it) }.toSet(), decision<Decision.Targets>().options.toSet())
        targets("Forest")
        playOut()
        expect {
            bob.life shouldBe 17
            "Forest".tapped shouldBe false
            prowler.tapped shouldBe true
        }
    }

    // CR 603.6a, 701.26b
    @Test
    fun duellerUntapsACreatureAsItEnters() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.battlefield(ox, tapped = true)
        alice.hand(dueller)
        alice.casts(dueller)
        allPass()
        assertEquals(setOf(target(ox), target(dueller)), decision<Decision.Targets>().options.toSet())
        targets(ox)
        playOut()
        expect { ox.tapped shouldBe false }
    }
}
