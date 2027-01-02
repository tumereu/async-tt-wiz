package arcanum.engine.sets.pcube

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.change.Changes
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.spm.loreChapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Peasant Cube chunk 04: tokens, squad, power-up and counters. */
class PcubeChunk04TokensSquadPowerUpCountersScenariosTest {
    private val wexley = Cards.invent("Wexley, Gamma Prodigy", "{1}{G/U}", "Legendary Creature — Gamma Scientist Hero", """
        When Wexley enters, draw a card.
        Power-up — {4}{G/U}: Put a +1/+1 counter on Wexley for each card in your hand. (Activate each power-up ability only once. Reduce the cost by his mana cost if he entered this turn.)
    """, "1/1")
    private val tallow = Cards.invent("Tallow, Towering Hand", "{1}{G}", "Legendary Creature — Human Scientist Hero", """
        Reach (This creature can block creatures with flying.)
        Power-up — {4}{G}: Put two +1/+1 counters on Tallow. Then draw a card for each creature you control with power 4 or greater. (Activate each power-up ability only once. Reduce the cost by his mana cost if he entered this turn.)
    """, "2/2")
    private val replica = Cards.invent("Perry Replica", "{1}{W}", "Creature — Human Citizen", """
        Squad {2} (As an additional cost to cast this spell, you may pay {2} any number of times. When this creature enters, create that many tokens that are copies of it.)
        Whenever this creature attacks, each creature you control named Perry Replica gets +1/+0 until end of turn.
    """, "1/3")
    private val skulker = Cards.invent("Voidstep Skulker", "{2}{U}", "Artifact Creature — Human Soldier", """
        Flash
        Squad {2} (As an additional cost to cast this spell, you may pay {2} any number of times. When this creature enters, create that many tokens that are copies of it.)
        Benediction of the Omnissiah — When this creature enters, draw a card.
    """, "1/2")
    private val marisel = Cards.invent("Marisel, Tide Drover", "{3}{U}", "Legendary Creature — Human Wizard", """
        When Marisel enters or dies, create a 1/1 blue Jellyfish creature token with flying.
        Creatures you control with flying get +1/+1.
    """, "2/2")
    private val warden = Cards.invent("Skyram Warden", "{3}{W}{W}", "Creature — Giant Warrior Ranger", """
        When this creature enters, create three 1/1 white Kithkin Soldier creature tokens.
        Tap three untapped Kithkin you control: This creature gets +2/+0 and gains flying until end of turn.
    """, "3/3")
    private val sabela = Cards.invent("Sabela of the Iron Pride", "{2}{W}", "Legendary Creature — Cat Soldier", """
        During your turn, creature tokens you control get +1/+4.
        {3}{W}: Create a 1/1 white Soldier creature token.
        Partner (You can have two commanders if both have partner.)
    """, "1/4")
    private val baron = Cards.invent("The Baron, Rebel Lookout", "{W}", "Legendary Creature — Human Rebel Ally", """
        The Baron enters with a +1/+1 counter on him.
        {T}, Remove a counter from The Baron: Put a +1/+1 counter on another target creature you control. It gains hexproof until end of turn. (It can't be the target of spells or abilities your opponents control.)
    """, "0/1")
    private val vessk = Cards.invent("Vessk, Tyrant of Dust", "{2}{R}{R}", "Legendary Creature — Alien Warrior", """
        Trample
        Battle cry (Whenever this creature attacks, each other attacking creature gets +1/+0 until end of turn.)
        Paradox — Whenever you cast a spell from anywhere other than your hand, create a 2/2 red Alien Warrior creature token.
    """, "5/4")
    private val saga = Cards.invent("The Raven Clan Departs", "{2}{G}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter.)
        I — Exile a permanent card from your graveyard. You gain life equal to its mana value.
        II — Put a number of +1/+1 counters on target creature you control equal to the mana value of the exiled card.
        III — Return this Saga and the exiled card to their owner's hand.
    """)
    private val aldric = Cards.invent("Commander Aldric Thornmane", "{2}{R}{G}", "Legendary Creature — Elf Warrior",
        "Whenever a creature you control becomes blocked, it gets +3/+3 until end of turn for each creature blocking it.", "4/4")
    private val cub = Cards.invent("Bristlehide Yearling", "{G}", "Creature — Boar", "", "1/1")
    private val cur = Cards.invent("Hillside Cur", "{1}{R}", "Creature — Dog", "", "2/2")
    private val ogre = Cards.invent("Tollgate Ogre", "{2}{R}", "Creature — Ogre", "", "5/5")
    private val ember = Cards.invent("Pocket Ember", "{R}", "Instant", "Pocket Ember deals 2 damage to any target.")
    private val rebound = Cards.invent("Rebound Ember", "{R}", "Sorcery", "You gain 1 life.\nFlashback {1}{R}")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private fun lands(name: String, count: Int) = Array(count) { name }

    // ---- Power-up

    // CR 702.193a-b, 118.7e: the turn he entered, {4}{G/U} less {1}{G/U} is {3}; CR 608.2h: the cards in hand as it resolves, the one drawn too
    @Test
    fun wexleyPowersUpForLessTheTurnHeEntered() = scenario {
        alice.battlefield("Forest", *lands("Plains", 4))
        alice.hand(wexley, "Swamp", "Swamp")
        alice.library("Island", "Island")
        alice.casts(wexley, paying = listOf("Forest", "Plains"))
        playOut()
        alice.activates(wexley)
        playOut()
        expect {
            alice.hand.size shouldBe 3
            wexley.counters(p1p1) shouldBe 3
            wexley.power shouldBe 4
        }
    }

    // CR 608.2c: with the two counters he has power 4 himself and is counted; not an opponent's creature
    @Test
    fun tallowCountsHimselfAfterTheCounters() = scenario {
        alice.battlefield(tallow, ogre, cub, *lands("Forest", 5))
        alice.library(*lands("Island", 5))
        bob.battlefield(ogre)
        alice.activates(tallow)
        playOut()
        expect {
            tallow.power shouldBe 4
            alice.hand.size shouldBe 2
        }
    }

    // ---- Squad

    // CR 702.157a, 707.2: two copies, each with its own enters ability; the copies weren't cast, so their squad makes no more
    @Test
    fun eachSquadCopyDraws() = scenario {
        alice.battlefield(*lands("Island", 7))
        alice.hand(skulker)
        alice.library(*lands("Forest", 6))
        alice.casts(skulker, kicked = 2)
        playOut()
        assertEquals(2, tokens(skulker).size)
        expect {
            alice.battlefield.names.count { it == skulker } shouldBe 3
            alice.hand.size shouldBe 3
        }
    }

    // CR 702.8a, 702.157a: cast in an opponent's turn without paying for squad
    @Test
    fun theSkulkerAloneInAnOpponentsTurn() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 7))
        alice.hand(skulker)
        alice.library(*lands("Forest", 6))
        turn(number = 2, active = bob, priority = alice)
        alice.casts(skulker, kicked = 0)
        playOut()
        assertEquals(0, tokens(skulker).size)
        expect {
            alice.battlefield has skulker
            alice.hand.size shouldBe 1
        }
    }

    // CR 707.2, 201.2: the token has the name too, so each attacker's trigger gives both +1/+0; another player's with the name gets nothing
    @Test
    fun replicasPumpEachOther() = scenario {
        alice.battlefield(*lands("Plains", 4))
        alice.hand(replica)
        alice.library(*lands("Forest", 4))
        bob.battlefield(replica)
        bob.library(*lands("Forest", 4))
        alice.casts(replica, kicked = 1)
        playOut()
        val mine = listOf(card(replica, 0, owner = alice, zone = Zone.Battlefield), card(replica, 1, owner = alice, zone = Zone.Battlefield))
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        perform(Input.DeclareAttackers(alice.id, mine.map { Attack(it, target("bob")) }))
        playOut()
        val theirs = card(replica, 0, owner = bob, zone = Zone.Battlefield)
        expect {
            mine.forEach { CardRef(it, replica).power shouldBe 3 }
            CardRef(theirs, replica).power shouldBe 1
        }
    }

    // ---- Tokens

    // CR 603.6a, 604.2: the Jellyfish is 2/2 beside her; CR 603.6c, 603.10a: she dies and leaves another, both 1/1 without her
    @Test
    fun mariselLeavesAJellyfishBothTimes() = scenario {
        alice.battlefield(*lands("Island", 4), "Mountain")
        alice.hand(marisel, ember)
        alice.casts(marisel, paying = List(4) { "Island" })
        playOut()
        expect {
            "Jellyfish Token".power shouldBe 2
            "Jellyfish Token".toughness shouldBe 2
            marisel.power shouldBe 2
        }
        alice.casts(ember, target = marisel)
        playOut()
        val jellyfish = tokens("Jellyfish Token")
        assertEquals(2, jellyfish.size)
        expect {
            alice.graveyard has marisel
            jellyfish.forEach {
                CardRef(it, "Jellyfish").power shouldBe 1
                CardRef(it, "Jellyfish").toughness shouldBe 1
            }
        }
    }

    // CR 302.6: tapping them isn't their own {T} ability, so Kithkin that came this turn pay
    @Test
    fun theWardenRidesOnNewKithkin() = scenario {
        alice.battlefield(*lands("Plains", 5))
        alice.hand(warden)
        alice.casts(warden)
        playOut()
        assertEquals(3, tokens("Kithkin Soldier Token").size)
        alice.activates(warden, choosing = List(3) { "Kithkin Soldier Token" })
        playOut()
        assertTrue(tokens("Kithkin Soldier Token").all { state.obj(it)!!.tapped })
        expect {
            warden.power shouldBe 5
            warden.toughness shouldBe 3
            warden hasKeyword Keyword.Flying
            warden.tapped shouldBe false
        }
    }

    // CR 604.2: 2/5 in your turn and nontoken creatures as they are; CR 514.2: the damage is gone before the turn in which it is 1/1 again
    @Test
    fun sabelasSoldiersAreLargeInYourTurnOnly() = scenario {
        alice.battlefield(sabela, cub, *lands("Plains", 4), "Mountain")
        alice.hand(ember)
        bob.library("Forest")
        alice.activates(sabela, paying = List(4) { "Plains" })
        playOut()
        expect {
            "Soldier Token".power shouldBe 2
            "Soldier Token".toughness shouldBe 5
            cub.power shouldBe 1
            sabela.toughness shouldBe 4
        }
        alice.casts(ember, target = "Soldier Token")
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            alice.battlefield has "Soldier Token"
            "Soldier Token".power shouldBe 1
            "Soldier Token".toughness shouldBe 1
        }
    }

    // ---- Counters

    // CR 614.1c
    @Test
    fun theBaronEntersWithACounter() = scenario {
        alice.battlefield("Plains")
        alice.hand(baron)
        alice.casts(baron)
        playOut()
        expect {
            baron.counters(p1p1) shouldBe 1
            baron.power shouldBe 1
            baron.toughness shouldBe 2
        }
    }

    // CR 601.2h, 602.2b: his counter pays; CR 702.11b: no opponent can target the creature that got one
    @Test
    fun theBaronPassesHisCounterOn() = scenario(players = 3) {
        alice.battlefield(baron, counters = listOf(p1p1 to 1))
        alice.battlefield(cub)
        bob.battlefield("Mountain")
        bob.hand(ember)
        alice.activates(baron, target = cub)
        playOut()
        expect {
            baron.counters(p1p1) shouldBe 0
            baron.power shouldBe 0
            baron.tapped shouldBe true
            cub.counters(p1p1) shouldBe 1
            cub hasKeyword Keyword.Hexproof
        }
        alice.passes()
        bob.casts(ember)
        val options = decision<Decision.Targets>().options
        assertTrue(target(baron) in options)
        assertTrue(target(cub) !in options)
        answer(Answer.Targets(listOf(target("carol"))))
        playOut()
        expect { carol.life shouldBe 18 }
    }

    // ---- Cast from elsewhere

    // CR 601.2a, 702.34a: the flashback spell makes a Warrior, the one from the hand doesn't; CR 702.91a: each other attacker gets +1/+0
    @Test
    fun vesskAnswersASpellFromTheGraveyard() = scenario {
        alice.battlefield(vessk, cub, *lands("Mountain", 3))
        alice.hand(rebound)
        alice.casts(rebound)
        playOut()
        assertEquals(0, tokens("Alien Warrior Token").size)
        alice.casts(rebound)
        playOut()
        assertEquals(1, tokens("Alien Warrior Token").size)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(vessk, cub)
        playOut()
        expect {
            alice.life shouldBe 22
            vessk.power shouldBe 5
            cub.power shouldBe 2
            "Alien Warrior Token".power shouldBe 2
        }
    }

    // ---- The Saga

    /** [name] goes from exile to its owner's graveyard. */
    private fun Scenario.leavesExile(name: String) = change(Changes.move(state, listOf(card(name, zone = Zone.Exile)), Zone.Graveyard))

    // CR 607.2a, 715.2b: a permanent card is chosen as chapter I resolves (a land card could be, the instant not); CR 715.4: the Saga is still
    // there as chapter III resolves, so it goes to the hand with the card
    @Test
    fun theRavenClanTakesTheCardAlong() = scenario {
        alice.battlefield(cub)
        alice.graveyard(ogre, "Mountain", ember)
        loreChapter(saga, 1)
        allPass()
        assertEquals(2, decision<Decision.ChooseObjects>().options.size)
        alice.chooses(ogre)
        playOut()
        expect {
            alice.exile.names shouldBe listOf(ogre)
            alice.life shouldBe 23
        }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        playOut(cub)
        expect { cub.counters(p1p1) shouldBe 3 }
        advanceTo(TurnStep.PrecombatMain, turn = 7)
        playOut()
        expect {
            alice.hand has saga
            alice.hand has ogre
            alice.exile.isEmpty()
            alice.battlefield lacks saga
            alice.graveyard lacks saga
            alice.life shouldBe 23
        }
    }

    // CR 609.3: nothing to exile: no life, no counters, and the Saga returns alone
    @Test
    fun theRavenClanWithAnEmptyGraveyard() = scenario {
        alice.battlefield(cub)
        loreChapter(saga, 1)
        playOut()
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        playOut(cub)
        advanceTo(TurnStep.PrecombatMain, turn = 7)
        playOut()
        expect {
            alice.life shouldBe 20
            cub.counters(p1p1) shouldBe 0
            alice.hand has saga
        }
    }

    // CR 607.2a, 400.7: a card that left exile is no longer the exiled card: no counters, and it stays where it is
    @Test
    fun aCardThatLeftExileIsNotTakenAlong() = scenario {
        alice.battlefield(cub)
        alice.graveyard(ogre)
        loreChapter(saga, 1)
        playOut(ogre)
        leavesExile(ogre)
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        playOut(cub)
        advanceTo(TurnStep.PrecombatMain, turn = 7)
        playOut()
        expect {
            cub.counters(p1p1) shouldBe 0
            alice.hand has saga
            alice.hand lacks ogre
            alice.graveyard has ogre
        }
    }

    // CR 607.2a: the other Saga of the same name, a chapter ahead, exiled nothing: it gives no counters and takes along only itself
    @Test
    fun eachRavenClanHasItsOwnCard() = scenario {
        alice.battlefield(cub)
        alice.battlefield(saga, counters = listOf(CounterKind.Lore to 1))
        alice.graveyard(ogre)
        loreChapter(saga, 1)
        playOut(ogre, cub)
        expect {
            alice.exile has ogre
            cub.counters(p1p1) shouldBe 0
        }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        playOut(cub)
        expect {
            cub.counters(p1p1) shouldBe 3
            alice.exile has ogre
            alice.hand has saga
            alice.battlefield.names.count { it == saga } shouldBe 1
        }
    }

    // ---- Becomes blocked

    // CR 509.3c: one trigger for each blocked creature; CR 509.1g: each counts only the creatures blocking it, whoever controls them
    @Test
    fun aldricCountsEachCreaturesOwnBlockers() = scenario(players = 3) {
        alice.battlefield(aldric, cur, cub)
        bob.battlefield(ogre, sabela)
        carol.battlefield(warden, tallow)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(
            Attack(card(aldric), target("carol")), Attack(card(cur), target("bob")), Attack(card(cub), target("bob")))))
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ogre to cur, sabela to cur)
        carol.blocks(warden to aldric)
        playOut()
        expect {
            cur.power shouldBe 8
            cur.toughness shouldBe 8
            aldric.power shouldBe 7
            aldric.toughness shouldBe 7
            cub.power shouldBe 1
        }
    }

    // CR 506.4, 608.2h: a blocker gone before the trigger resolves isn't counted
    @Test
    fun aldricCountsTheBlockersLeftAsItResolves() = scenario {
        alice.battlefield(aldric, cur, "Mountain")
        alice.hand(ember)
        bob.battlefield(ogre, marisel)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cur)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ogre to cur, marisel to cur)
        alice.casts(ember, target = marisel)
        playOut()
        expect {
            bob.graveyard has marisel
            cur.power shouldBe 5
            cur.toughness shouldBe 5
        }
    }
}
