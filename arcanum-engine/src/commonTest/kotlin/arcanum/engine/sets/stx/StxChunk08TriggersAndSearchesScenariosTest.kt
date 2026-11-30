package arcanum.engine.sets.stx

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.fin.backFaceUp
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * STX chunk 08: a target's mana value bounded by the combat damage dealt (CR 510.2, 603.2c), a search of library and graveyard together
 * (CR 701.23a), a counter that searches for the spell's name (CR 608.2h), "an opponent activates" (CR 605.1a), an attack on planeswalkers
 * as one event (CR 508.3d), a discard that draws more for a creature card (CR 701.9a), an exile at your next upkeep (CR 603.7b),
 * "casts or copies" (CR 707.10), copies for each creature sacrificed for the spell (CR 603.12), triggered abilities a permanent entering
 * causes countered unless paid for (CR 603.2, 118.12a) and cards put into exile once each turn (CR 603.2c). Invented cards with the real
 * cards' oracle text.
 */
class StxChunk08TriggersAndSearchesScenariosTest {
    private val bear = Cards.invent("Archive Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val wolf = Cards.invent("Archive Wolf", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val cub = Cards.invent("Archive Cub", "{G}", "Creature — Bear", "", "1/1")
    private val hulk = Cards.invent("Archive Hulk", "{4}{G}", "Creature — Giant", "", "5/5")
    private val tonic = Cards.invent("Study Tonic", "{G}", "Instant", "You gain 2 life.")
    private val purge = Cards.invent("Study Purge", "{B}", "Instant", "Exile target card from a graveyard.")
    private val owl = Cards.invent("Herald Owl", "{1}{W}", "Creature — Bird", "When Herald Owl enters, you gain 3 life.", "1/1")
    private val brawler = Cards.invent("Archive Brawler", "{R}", "Creature — Human", "{1}: This creature gets +1/+0 until end of turn.", "1/1")
    private val sage = Cards.invent("Archive Sage", "{3}{W}", "Legendary Planeswalker — Sage", "[+1]: You gain 1 life.", loyalty = "3")

    private val warsinger = Cards.invent("Elder Battlecantor", "{1}{R}{W}", "Creature — Spirit Cleric", """
        Vigilance, trample
        Whenever this creature deals combat damage to a player, you may return target creature card with mana value X or less from your graveyard to the battlefield, where X is the amount of damage this creature dealt to that player.
    """, "3/3")
    private val survey = Cards.invent("Biome Survey", "{X}{2}{G}", "Sorcery",
        "Search your library and graveyard for up to four creature cards with different names that each have mana value X or less and reveal them. An opponent chooses two of those cards. Shuffle the chosen cards into your library and put the rest onto the battlefield. Exile Biome Survey.")
    private val trial = Cards.invent("Trial of Gifts", "{1}{U}", "Instant",
        "Counter target instant or sorcery spell. Search its controller's graveyard, hand, and library for any number of cards with the same name as that spell and exile them. That player shuffles, then draws a card for each card exiled from their hand this way.")
    private val reveler = Cards.inventFaces("ModalDoubleFaced",
        face("Pyrescript Reveler", "{1}{R}", "Creature — Human Shaman", """
            Whenever an opponent activates an ability that isn't a mana ability, this creature deals 1 damage to that player.
            {1}{R}: This creature gets +2/+0 until end of turn.
        """, "2/1", null, null),
        face("Hush the Hall", "{W}{W}", "Instant", """
            Your opponents can't cast spells or activate planeswalkers' loyalty abilities this turn.
            Exile Hush the Hall.
        """, null, null, null))
    private val tova = Cards.inventFaces("ModalDoubleFaced",
        face("Tova, Cunning Familiar", "{1}{W}{W}", "Legendary Creature — Fox", """
            Whenever an opponent attacks one or more planeswalkers you control, put a loyalty counter on each planeswalker you control.
            Whenever a permanent you control becomes the target of a spell or ability an opponent controls, you may draw a card.
        """, "2/3", null, null),
        face("Rakka, Errant Partner", "{4}{R}{R}", "Legendary Planeswalker — Lukka", """
            [+1]: You may discard a card. If you do, draw a card. If a creature card was discarded this way, draw two cards instead.
            [−2]: Return target creature card from your graveyard to the battlefield. It gains haste. Exile it at the beginning of your next upkeep.
            [−7]: You get an emblem with "Whenever a creature you control enters, it deals damage equal to its power to any target."
        """, null, "5", null))
    private val hunter = Cards.invent("Spellstalker Horror", "{3}{B}", "Creature — Horror",
        "Whenever an opponent casts or copies an instant or sorcery spell, they lose 1 life.", "3/4")
    private val plumb = Cards.invent("Delve the Taboo", "{1}{B}", "Instant", """
        As an additional cost to cast this spell, you may sacrifice one or more creatures. When you do, copy this spell for each creature sacrificed this way.
        You draw a card and lose 1 life.
    """)
    private val proctor = Cards.invent("Stern Invigilator", "{1}{W}", "Creature — Spirit Cleric", """
        Flying
        Whenever a permanent entering causes a triggered ability to trigger, counter that ability unless its controller pays {2}.
    """, "1/3")
    private val pup = Cards.invent("Rockwarden's Pup", "{W}", "Creature — Spirit Dog",
        "Whenever one or more cards are put into exile during your turn, put a +1/+1 counter on this creature. This ability triggers only once each turn.", "1/1")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // CR 510.2, 603.2c: three damage dealt, so X is 3: the Bear (mana value 2) and the Cub (1) are legal targets, the Hulk (5) isn't
    @Test
    fun warsingerReturnsACreatureCardUpToTheDamageDealt() = scenario {
        alice.battlefield(warsinger)
        alice.graveyard(bear, cub, hulk)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(warsinger)
        advanceTo(TurnStep.CombatDamage)
        val d = decision<Decision.Targets>()
        assertTrue(target(bear) in d.options && target(cub) in d.options && target(hulk) !in d.options)
        answer(Answer.Targets(listOf(target(bear))))
        playOut()
        expect {
            alice.battlefield has bear
            alice.graveyard has hulk
            bob.life shouldBe 17
        }
    }

    // CR 701.23a: both zones searched; CR 601.2b: X = 2 keeps the Hulk out; bob chooses two, which are shuffled in; the rest enter
    @Test
    fun ecologicalAppreciationSearchesLibraryAndGraveyard() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(survey)
        alice.library(bear, hulk, cub, "Forest")
        alice.graveyard(wolf)
        alice.casts(survey, x = 2)
        allPass()
        val search = decision<Decision.ChooseObjects>()
        assertTrue(card(hulk) !in search.options && card(wolf) in search.options)
        alice.chooses(bear, cub, wolf)
        bob.chooses(bear, cub)
        resolveAll()
        expect {
            alice.battlefield has wolf
            alice.library has bear
            alice.library has cub
            alice.library has hulk
            alice.exile has survey
        }
    }

    // CR 608.2h: the countered spell's name; the copies in bob's graveyard (the countered one too, already there), hand and library are exiled;
    // one came from his hand, so he draws one
    @Test
    fun testOfTalentsExilesEveryCopyAndRefillsTheHand() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield("Island", "Island")
        alice.hand(trial)
        bob.battlefield("Forest")
        bob.hand(tonic, tonic)
        bob.graveyard(tonic)
        bob.library(tonic, "Forest", "Forest")
        perform(Input.Cast(bob.id, card(tonic, index = 0, zone = Zone.Hand)))
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        bob.passes()
        alice.casts(trial, target = tonic)
        allPass()
        while (pending is Decision.ChooseObjects) answer(Answer.Objects((pending as Decision.ChooseObjects).options))
        resolveAll()
        expect {
            bob.life shouldBe 20
            bob.exile.names.count { it == tonic } shouldBe 4
            bob.graveyard.names.count { it == tonic } shouldBe 0
            bob.hand.size shouldBe 1
            bob.hand lacks tonic
        }
    }

    // CR 605.1a, 602.2: carol's activated ability triggers it, damage to carol only; tapping a land for mana doesn't
    @Test
    fun flamescrollCelebrantDamagesTheActivatingOpponent() = scenario(players = 3) {
        turn(number = 3, active = carol)
        alice.battlefield(reveler)
        carol.battlefield(brawler, "Mountain")
        carol.activates(brawler, paying = listOf("Mountain"))
        resolveAll()
        expect {
            carol.life shouldBe 19
            bob.life shouldBe 20
            brawler.power shouldBe 2
        }
    }

    // CR 606.3: after Hush the Hall, bob can't activate his planeswalker's loyalty ability or cast a spell this turn
    @Test
    fun revelInSilenceStopsLoyaltyAbilitiesAndSpells() = scenario {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield("Plains", "Plains")
        alice.hand(reveler)
        bob.battlefield(sage, counters = listOf(CounterKind.Loyalty to 3))
        bob.battlefield("Forest")
        bob.hand(tonic)
        alice.casts(reveler, way = CastWay(face = 1))
        allPass()
        expect { alice.exile has reveler }
        assertFailsWith<IllegalArgumentException> { bob.activates(sage) }
        assertFailsWith<IllegalArgumentException> { bob.casts(tonic) }
    }

    // CR 606.3: without Hush the Hall bob activates it on his turn
    @Test
    fun revelInSilenceControlBobCanActivateOtherwise() = scenario {
        turn(number = 2, active = bob)
        bob.battlefield(sage, counters = listOf(CounterKind.Loyalty to 3))
        bob.activates(sage)
        allPass()
        expect { sage.counters(CounterKind.Loyalty) shouldBe 4 }
    }

    // CR 508.1b, 508.3d: bob attacks Tova's planeswalkers with two creatures: one trigger, a loyalty counter on each of alice's planeswalkers
    @Test
    fun milaAddsLoyaltyOnceWhenAnOpponentAttacksPlaneswalkers() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(tova)
        alice.battlefield(sage, counters = listOf(CounterKind.Loyalty to 3))
        bob.battlefield(bear, wolf)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(bob.id, listOf(Attack(card(bear), TargetRef.Object(card(sage))), Attack(card(wolf), TargetRef.Object(card(sage))))))
        resolveAll()
        expect { sage.counters(CounterKind.Loyalty) shouldBe 4 }
    }

    // CR 508.1b: an attack on alice alone doesn't trigger it
    @Test
    fun milaIgnoresAnAttackOnlyOnThePlayer() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(tova)
        alice.battlefield(sage, counters = listOf(CounterKind.Loyalty to 3))
        bob.battlefield(bear)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(bob.id, listOf(Attack(card(bear), TargetRef.Player(alice.id)))))
        resolveAll()
        expect { sage.counters(CounterKind.Loyalty) shouldBe 3 }
    }

    // CR 701.9a: a creature card discarded, so two cards instead of one
    @Test
    fun lukkaPlusOneDrawsTwoForACreatureCard() = scenario {
        alice.battlefield(tova, counters = listOf(CounterKind.Loyalty to 5))
        backFaceUp(tova)
        alice.hand(bear, "Forest")
        alice.library("Plains", "Plains", "Plains")
        alice.activates(tova, ability = 0)
        allPass()
        answer(Answer.YesNo(true))
        alice.chooses(bear)
        resolveAll()
        expect {
            alice.graveyard has bear
            alice.hand.size shouldBe 3
        }
    }

    // CR 608.2c: a land card discarded: one card
    @Test
    fun lukkaPlusOneDrawsOneForANoncreatureCard() = scenario {
        alice.battlefield(tova, counters = listOf(CounterKind.Loyalty to 5))
        backFaceUp(tova)
        alice.hand(bear, "Forest")
        alice.library("Plains", "Plains", "Plains")
        alice.activates(tova, ability = 0)
        allPass()
        answer(Answer.YesNo(true))
        alice.chooses("Forest")
        resolveAll()
        expect {
            alice.hand.size shouldBe 2
            alice.hand has bear
        }
    }

    // CR 603.7b: the returned Hulk has haste and is exiled at alice's next upkeep, not at bob's
    @Test
    fun lukkaMinusTwoExilesAtYourNextUpkeep() = scenario {
        alice.battlefield(tova, counters = listOf(CounterKind.Loyalty to 5))
        backFaceUp(tova)
        alice.graveyard(hulk)
        alice.library("Plains", "Plains")
        bob.library("Forest", "Forest")
        alice.activates(tova, ability = 1, target = hulk)
        resolveAll()
        expect {
            alice.battlefield has hulk
            assertTrue(card(hulk).view.characteristics!!.abilities.any { it.ability == Keyword.Haste })
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { alice.battlefield has hulk }
        advanceTo(TurnStep.Draw, turn = 3)
        expect { alice.exile has hulk }
    }

    // CR 101.4: carol, the opponent who cast it, loses 1 life; nobody else does
    @Test
    fun mageHunterTaxesTheOpponentWhoCasts() = scenario(players = 3) {
        turn(number = 3, active = carol)
        alice.battlefield(hunter)
        carol.battlefield("Forest")
        carol.hand(tonic)
        carol.casts(tonic)
        resolveAll()
        expect {
            carol.life shouldBe 21
            bob.life shouldBe 20
            alice.life shouldBe 20
        }
    }

    // CR 603.12, 707.10: two creatures sacrificed, two copies: three cards drawn and three life lost
    @Test
    fun plumbTheForbiddenCopiesForEachCreatureSacrificed() = scenario {
        alice.battlefield("Swamp", "Swamp", bear, wolf)
        alice.hand(plumb)
        alice.library("Plains", "Plains", "Plains", "Plains")
        alice.casts(plumb, choosing = listOf(bear, wolf))
        resolveAll()
        expect {
            alice.graveyard has bear
            alice.graveyard has wolf
            alice.hand.size shouldBe 3
            alice.life shouldBe 17
        }
    }

    // CR 603.12: nothing sacrificed, no copy
    @Test
    fun plumbTheForbiddenWithoutSacrificeIsOneSpell() = scenario {
        alice.battlefield("Swamp", "Swamp", bear)
        alice.hand(plumb)
        alice.library("Plains", "Plains")
        alice.casts(plumb, choosing = emptyList())
        if (pending is Decision.ChooseObjects) alice.chooses()
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        expect {
            alice.battlefield has bear
            alice.hand.size shouldBe 1
            alice.life shouldBe 19
        }
    }

    // CR 603.2, 118.12a: the Owl entering triggers its own ability; bob doesn't pay {2}, so it is countered
    @Test
    fun strictProctorCountersAnEnterTriggerUnlessPaid() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(proctor)
        bob.battlefield("Plains", "Plains", "Plains", "Plains")
        bob.hand(owl)
        bob.casts(owl, paying = listOf("Plains", "Plains#1"))
        allPass()
        resolveAll()
        answer(Answer.YesNo(false))
        resolveAll()
        expect {
            bob.battlefield has owl
            bob.life shouldBe 20
        }
    }

    // CR 118.12a: bob pays {2}, so the Owl's ability resolves
    @Test
    fun strictProctorLetsAPaidTriggerResolve() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(proctor)
        bob.battlefield("Plains", "Plains", "Plains", "Plains")
        bob.hand(owl)
        bob.casts(owl, paying = listOf("Plains", "Plains#1"))
        allPass()
        resolveAll()
        answer(Answer.YesNo(true))
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        expect { bob.life shouldBe 23 }
    }

    // CR 603.2: a triggered ability no permanent entering caused (a cast trigger) isn't countered
    @Test
    fun strictProctorIgnoresOtherTriggers() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(proctor, hunter)
        bob.battlefield("Forest")
        bob.hand(tonic)
        bob.casts(tonic)
        resolveAll()
        expect { bob.life shouldBe 21 }
    }

    // CR 603.2c, 603.4: two exiles during alice's turn: one counter (once each turn)
    @Test
    fun stonebindersFamiliarOnceEachTurn() = scenario {
        alice.battlefield(pup, "Swamp", "Swamp")
        alice.hand(purge, purge)
        bob.graveyard(bear, wolf)
        perform(Input.Cast(alice.id, card(purge, index = 0)))
        answer(Answer.Targets(listOf(target(bear))))
        playOut()
        resolveAll()
        perform(Input.Cast(alice.id, card(purge, index = 1)))
        answer(Answer.Targets(listOf(target(wolf))))
        playOut()
        resolveAll()
        expect {
            bob.exile has bear
            bob.exile has wolf
            pup.counters(p1p1) shouldBe 1
        }
    }

    // CR 603.4: not during bob's turn
    @Test
    fun stonebindersFamiliarNotDuringAnOpponentsTurn() = scenario {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(pup, "Swamp")
        alice.hand(purge)
        bob.graveyard(bear)
        alice.casts(purge, target = bear)
        resolveAll()
        expect {
            bob.exile has bear
            pup.counters(p1p1) shouldBe 0
        }
    }
}
