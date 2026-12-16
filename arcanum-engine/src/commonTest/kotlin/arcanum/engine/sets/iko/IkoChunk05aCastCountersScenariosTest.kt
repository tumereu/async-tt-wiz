package arcanum.engine.sets.iko

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** IKO chunk 05a: spells with flash cost less and can't be countered, mutate spells cost less and loot, colorless mana only for colored
 * spells without {X}, a random counter kind the creature doesn't have, bounty counters. */
class IkoChunk05aCastCountersScenariosTest {
    private val nightbonder = Cards.invent("Wily Nightbonder", "{U/B}{U/B}", "Creature — Human Rogue", """
        Flash
        Spells with flash you cast cost {1} less to cast and can't be countered.
    """, "2/2")
    private val symbiote = Cards.invent("Mudwog Symbiote", "{1}{U}", "Creature — Frog", """
        Each creature spell you cast costs {1} less to cast if it has mutate.
        Whenever you cast a creature spell, if it has mutate, draw a card, then discard a card.
    """, "1/3")
    private val hatchery = Cards.invent("Titans' Hatchery", "{1}{B}{G}{U}", "Enchantment", """
        At the beginning of your upkeep, surveil 1.
        Exile a card from your graveyard: Add {C}. Spend this mana only to cast a spell that's one or more colors without {X} in its mana cost.
    """)
    private val colossus = Cards.invent("Facet Colossus", "{3}", "Artifact Creature — Giant",
        "At the beginning of combat on your turn, choose a kind of counter at random that this creature doesn't have on it from among flying, first strike, deathtouch, hexproof, lifelink, menace, reach, trample, vigilance, and +1/+1. Put a counter of that kind on this creature.",
        "3/3")
    private val varkis = Cards.invent("Varkis, Bane of Beasts", "{B}{G}", "Legendary Creature — Human Rogue", """
        Deathtouch
        At the beginning of your upkeep, if your opponents control no permanents with bounty counters on them, put a bounty counter on target creature or planeswalker an opponent controls.
        Whenever a permanent an opponent controls with a bounty counter on it dies, you gain 3 life and draw a card.
    """, "1/3")

    private val ambusher = Cards.invent("Iko5a Ambush Cat", "{1}{U}", "Creature — Cat", "Flash", "2/2")
    private val cancel = Cards.invent("Iko5a Cancel Rite", "{U}{U}", "Instant", "Counter target spell.")
    private val lurker = Cards.invent("Iko5a Mutating Lurker", "{2}{U}", "Creature — Fish", "Mutate {1}{U}\nFlying", "2/2")
    private val plainFish = Cards.invent("Iko5a Plain Fish", "{1}{U}", "Creature — Fish", "", "1/1")
    private val ember = Cards.invent("Iko5a Ember Pup", "{1}{R}", "Creature — Dog", "", "2/2")
    private val idol = Cards.invent("Iko5a Brass Idol", "{1}", "Artifact", "")
    private val surge = Cards.invent("Iko5a Fire Surge", "{X}{R}", "Sorcery", "Iko5a Fire Surge deals X damage to any target.")
    private val shot = Cards.invent("Iko5a Ember Shot", "{R}", "Instant", "Iko5a Ember Shot deals 2 damage to target creature.")
    private val bear = Cards.invent("Iko5a Thicket Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Iko5a Plow Ox", "{2}{W}", "Creature — Ox", "", "2/4")

    private val bounty = CounterKind.Named("bounty")

    private val gatewarden = Cards.invent("Iko5a Gate Warden", "{1}{W}", "Creature — Human Wizard",
        "Your opponents can't cast spells from anywhere other than their hands.", "1/3")
    private val echo = Cards.invent("Iko5a Echo Insight", "{U}", "Instant", "Draw a card.\nFlashback {U}")
    private val insight = Cards.invent("Iko5a Quick Insight", "{U}", "Instant", "Draw a card.")

    // CR 601.2a, 601.3: each opponent's card is tested as the spell it would be, cast from where it is: from the graveyard
    // (flashback, CR 702.34a) it is prohibited (CR 101.2), from their hand it isn't (problem report SQNUTD: every spell was refused);
    // the warden's controller casts from the graveyard as before
    @Test
    fun gateWardenStopsOnlyOpponentsCastingFromOutsideTheirHands() = scenario(players = 3) {
        alice.battlefield(gatewarden, "Island")
        alice.graveyard(echo)
        bob.battlefield("Island", "Island")
        bob.graveyard(echo)
        bob.hand(insight)
        carol.battlefield("Island", "Island")
        carol.graveyard(echo)
        carol.hand(insight)
        players.forEach { it.library("Island", "Island", "Island") }
        val flashback = Engine.options(state, alice.id).filterIsInstance<Input.Cast>().single { it.card == card(echo, owner = alice) }
        perform(flashback)
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        resolveAll()
        expect { alice.exile has echo }
        for (opponent in listOf(bob, carol)) {
            alice.passes()
            if (opponent == carol) bob.passes()
            // Their own card's flashback: the same way, with the permission of that card's own ability (CR 702.34a)
            val own = card(echo, owner = opponent)
            val cast = Input.Cast(opponent.id, own, flashback.way.copy(permission = flashback.way.permission?.copy(source = own)))
            val refused = assertFailsWith<IllegalArgumentException> { perform(cast) }
            assertTrue(refused.message.orEmpty().endsWith("can't cast it"), refused.message)
            // Problem-report rule: what a host logs names the prohibiting rule's source and the spells it names
            val why = arcanum.engine.CastScreen.prohibitions(state, cast)
            assertTrue(why.size == 1 && "Iko5a Gate Warden" in why.single() && "WasCast" in why.single(), "$why")
            assertTrue(arcanum.engine.CastScreen.prohibitions(state, Input.Cast(opponent.id, card(insight, owner = opponent))).isEmpty())
            assertTrue(Engine.options(state, opponent.id).filterIsInstance<Input.Cast>().none { it.card == card(echo, owner = opponent) })
            opponent.casts(insight)
            resolveAll()
            expect { opponent.graveyard has insight }
        }
    }

    // CR 601.2f, 702.8a: the spell with flash costs {1} less (one Island pays {1}{U}); CR 101.2: the counterspell can't counter it
    @Test
    fun nightbonderMakesAFlashSpellCheaperAndUncounterable() = scenario {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(nightbonder, "Island")
        alice.hand(ambusher)
        bob.battlefield("Island", "Island")
        bob.hand(cancel)
        alice.casts(ambusher)
        alice.passes()
        bob.casts(cancel, target = ambusher)
        resolveAll()
        expect {
            alice.battlefield has ambusher
            bob.graveyard has cancel
        }
    }

    // CR 702.140a, 601.2f: a creature spell with mutate cast without mutating costs {1} less (two Islands pay {2}{U}); CR 603.4: it has mutate, so
    // its controller draws, then discards
    @Test
    fun symbioteDiscountsAndLootsForAMutateCreatureSpell() = scenario {
        alice.battlefield(symbiote, "Island", "Island")
        alice.hand(lurker)
        alice.library("Forest", "Forest")
        alice.casts(lurker)
        resolveAll()
        if (pending is Decision.ChooseObjects) alice.chooses("Forest")
        resolveAll()
        expect {
            alice.battlefield has lurker
            alice.graveyard has "Forest"
            alice.library.size shouldBe 1
        }
    }

    // CR 603.4: a creature spell without mutate pays its full cost and triggers nothing
    @Test
    fun symbioteIgnoresACreatureSpellWithoutMutate() = scenario {
        alice.battlefield(symbiote, "Island", "Island")
        alice.hand(plainFish)
        alice.library("Forest", "Forest")
        alice.casts(plainFish)
        resolveAll()
        expect {
            alice.battlefield has plainFish
            alice.library.size shouldBe 2
            alice.graveyard.size shouldBe 0
        }
    }

    // CR 106.6, 105.2c: the colorless mana pays the generic part of a red spell
    @Test
    fun hatcheryManaPaysForAColoredSpell() = scenario {
        alice.battlefield(hatchery, "Mountain")
        alice.graveyard("Forest")
        alice.hand(ember)
        alice.activates(hatchery, ability = 0)
        alice.casts(ember)
        resolveAll()
        expect {
            alice.battlefield has ember
            alice.exile has "Forest"
        }
    }

    // CR 106.6: it can't pay for a colorless spell (CR 105.2c) nor a spell with {X} in its mana cost (CR 107.3)
    @Test
    fun hatcheryManaCantPayForAColorlessSpellOrAnXSpell() {
        scenario {
            alice.battlefield(hatchery)
            alice.graveyard("Forest")
            alice.hand(idol)
            alice.activates(hatchery, ability = 0)
            perform(Input.Cast(alice.id, card(idol)))
            assertTrue(decision<Decision.ManaPayment>().options.none { it is ManaUse.Pool })
        }
        scenario {
            alice.battlefield(hatchery, "Mountain")
            alice.graveyard("Forest")
            alice.hand(surge)
            alice.activates(hatchery, ability = 0)
            perform(Input.Cast(alice.id, card(surge)))
            if (pending is Decision.Announce) answer(Answer.Number(1))
            while (pending is Decision.Targets) answer(Answer.Targets(listOf(target("bob"))))
            assertTrue(decision<Decision.ManaPayment>().options.none { it is ManaUse.Pool })
        }
    }

    private val allKinds = listOf(Keyword.Flying.kind, Keyword.FirstStrike.kind, Keyword.Deathtouch.kind, Keyword.Hexproof.kind, Keyword.Lifelink.kind,
        Keyword.Menace.kind, Keyword.Reach.kind, Keyword.Trample.kind, Keyword.Vigilance.kind).map { CounterKind.Keyword(it) }

    // CR 609.3, 122.1b: only the kinds it doesn't have can come up: with all but trample and +1/+1 on it, the first of the two left (trample) is put
    @Test
    fun colossusChoosesOnlyAmongTheKindsItLacks() = scenario {
        alice.battlefield(colossus, counters = (allKinds - CounterKind.Keyword(Keyword.Trample.kind)).map { it to 1 })
        random(Answer.DieRolls(listOf(1)))
        advanceTo(TurnStep.BeginningOfCombat)
        resolveAll()
        expect {
            card(colossus).counters(CounterKind.Keyword(Keyword.Trample.kind)) shouldBe 1
            card(colossus).counters(CounterKind.Keyword(Keyword.Flying.kind)) shouldBe 1
            card(colossus).counters(CounterKind.PowerToughness(1, 1)) shouldBe 0
        }
    }

    // CR 609.3: with every kind already on it, nothing is chosen and no counter is put
    @Test
    fun colossusWithEveryKindGetsNothing() = scenario {
        alice.battlefield(colossus, counters = (allKinds + CounterKind.PowerToughness(1, 1)).map { it to 1 })
        advanceTo(TurnStep.BeginningOfCombat)
        resolveAll()
        expect {
            (allKinds + CounterKind.PowerToughness(1, 1)).forEach { card(colossus).counters(it) shouldBe 1 }
        }
    }

    // CR 603.4: with no bounty counter among the opponents' permanents the trigger puts one on the target; with one on Carol's creature it
    // doesn't trigger at all
    @Test
    fun varkisPutsABountyOnlyWhileNoOpponentHasOne() {
        scenario(players = 3) {
            alice.battlefield(varkis)
            bob.battlefield(bear)
            carol.battlefield(ox)
            players.forEach { it.library("Island", "Island") }
            advanceTo(TurnStep.Upkeep, turn = 4)
            resolveAll()
            if (pending is Decision.Targets) answer(Answer.Targets(listOf(target(bear))))
            resolveAll()
            expect {
                card(bear).counters(bounty) shouldBe 1
                card(ox).counters(bounty) shouldBe 0
            }
        }
        scenario(players = 3) {
            alice.battlefield(varkis)
            bob.battlefield(bear)
            carol.battlefield(ox, counters = listOf(bounty to 1))
            players.forEach { it.library("Island", "Island") }
            advanceTo(TurnStep.Upkeep, turn = 4)
            assertTrue(pending !is Decision.Targets, "No trigger while an opponent controls a permanent with a bounty counter")
            assertTrue(state.stack.isEmpty())
            expect { card(bear).counters(bounty) shouldBe 0 }
        }
    }

    // CR 603.10a, 700.4: the opponent's creature with a bounty counter dies: you gain 3 life and draw a card
    @Test
    fun varkisRewardsABountyCreatureDying() = scenario(players = 3) {
        alice.battlefield(varkis, "Mountain")
        alice.hand(shot)
        alice.library("Island")
        bob.battlefield(bear, counters = listOf(bounty to 1))
        alice.casts(shot, target = bear)
        resolveAll()
        expect {
            bob.graveyard has bear
            alice.life shouldBe 23
            alice.hand has "Island"
        }
    }
}
