package arcanum.engine.sets.vcube

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dgm.ownAlternative
import arcanum.engine.sets.eoe.permissionWay
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** VCUBE chunk 06: burn, kicker and aggro. */
class VcubeChunk06BurnAndAggroScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val split = Cards.inventFaces("Split",
        face("Smitten", "{R}", "Instant", "Smitten deals 2 damage to target creature.", null, null, null),
        face("Smuggled", "{2}{R}", "Instant", "Return target creature you don't control to its owner's hand.", null, null, null))
    private val mindscorch = Cards.invent("Mindscorch", "{4}{R}{R}", "Instant", """
        You may exile a red card from your hand rather than pay this spell's mana cost.
        Mindscorch deals 4 damage divided as you choose among any number of target creatures.
    """)
    private val compact = Cards.invent("Blazing Compact", "{1}{B}{R}", "Instant", """
        As an additional cost to cast this spell, pay X life.
        Blazing Compact deals X damage divided as you choose among any number of target creatures.
    """)
    private val blast = Cards.invent("Delayed Ember Blast", "{1}{R}{R}", "Instant", """
        Delayed Ember Blast deals 2 damage to each opponent and each creature they control. If this spell was cast from exile, it deals 5 damage to each opponent and each creature they control instead.
        Foretell {4}{R}{R} (During your turn, you may pay {2} and exile this card from your hand face down. Cast it on a later turn for its foretell cost.)
    """)
    private val bombers = Cards.invent("Slagheart Bombers", "{2}{R}", "Creature — Goblin Pirate", """
        Menace, haste
        Boast — Sacrifice another creature or artifact: This creature deals damage equal to 2 plus the sacrificed permanent's mana value to any target. (Activate only if this creature attacked this turn and only once each turn.)
    """, "2/2")
    private val vanguard = Cards.invent("Emberfist Vanguard", "{2}{R}", "Creature — Human Warrior", """
        Dash {3}{R} (You may cast this spell for its dash cost. If you do, it gains haste, and it's returned from the battlefield to its owner's hand at the beginning of the next end step.)
        Backup 1 (When this creature enters, put a +1/+1 counter on target creature. If that's another creature, it gains the following ability until end of turn.)
        Double strike
    """, "2/1")
    private val sable = Cards.invent("Sable, Ravenous Scion", "{1}{R}", "Legendary Creature — Vampire Warrior", """
        Trample
        When Sable enters and whenever it deals combat damage to a player, create a Blood token. (It's an artifact with "{1}, {T}, Discard a card, Sacrifice this token: Draw a card.")
        Whenever you discard a card, put a +1/+1 counter on Sable.
    """, "1/1")
    private val inspector = Cards.invent("Gleeful Inspector", "{1}{B/R}{B/R}", "Creature — Devil Detective", """
        When this creature enters, discard your hand, then investigate four times. (To investigate, create a Clue token. It's an artifact with "{2}, Sacrifice this token: Draw a card.")
        As long as you have one or fewer cards in hand, this creature gets +2/+2 and has menace.
    """, "3/3")
    private val kittenText = """
        Trample
        Landfall — Whenever a land you control enters, put a +1/+1 counter on target creature you control. If this is the second time this ability has resolved this turn, double the number of +1/+1 counters on that creature instead.
    """
    private val kitten = Cards.invent("Brambleclaw Kitten", "{1}{G}", "Creature — Cat", kittenText, "2/2")
    private val challenger = Cards.invent("Thornblade Challenger", "{3}{R}{G}", "Creature — Elf Berserker", """
        Cascade
        Haste
        Escape—{3}{R}{G}, Exile three other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
    """, "4/3")
    private val rhazgor = Cards.invent("Rhazgor the Vaulter", "{1}{R}", "Legendary Creature — Human Villain", """
        Multikicker {2} (You may pay an additional {2} any number of times as you cast this spell.)
        Rhazgor enters with a +1/+1 counter on him for each time he was kicked.
        When Rhazgor enters, he deals damage equal to his power to each of up to X targets, where X is the number of times he was kicked.
    """, "2/2")
    private val spark = Cards.invent("Spark of Destiny", "{R/W}", "Creature — Kithkin", """
        {R/W}: This creature becomes a Kithkin Spirit with base power and toughness 2/2.
        {R/W}{R/W}{R/W}: If this creature is a Spirit, it becomes a Kithkin Spirit Warrior with base power and toughness 4/4.
        {R/W}{R/W}{R/W}{R/W}{R/W}{R/W}: If this creature is a Warrior, it becomes a Kithkin Spirit Warrior Avatar with base power and toughness 8/8, flying, and first strike.
    """, "1/1")

    private val bear = Cards.invent("Vc6 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Vc6 Ogre", "{3}{R}", "Creature — Ogre", "", "3/3")
    private val giant = Cards.invent("Vc6 Giant", "{5}{G}", "Creature — Giant", "", "6/6")
    private val zap = Cards.invent("Vc6 Zap", "{0}", "Instant", "Vc6 Zap deals 6 damage to target creature.")
    private val glimpse = Cards.invent("Vc6 Glimpse", "{0}", "Sorcery", "Exile the top card of your library. You may play that card this turn.")
    private val grove = Cards.invent("Vc6 Grove", "{G}", "Enchantment", "{0}: You may put a land card from your hand onto the battlefield.")
    private val fount = Cards.invent("Vc6 Fount", "{U}", "Enchantment", "{0}: Draw two cards.")

    private fun Scenario.castable(name: String) =
        Engine.options(state, alice.id).filterIsInstance<Input.Cast>().filter { it.card == card(name) }

    private fun mountains(n: Int) = Array(n) { "Mountain" }

    // CR 709.3a (only the half being cast is on the Stack), 108.3, 400.3: a creature an opponent controls returns to its owner's hand
    @Test
    fun smuggledReturnsAnotherPlayersCreatureToItsOwner() = scenario(players = 3) {
        alice.battlefield(*mountains(3), ogre)
        alice.hand(split)
        bob.battlefield(bear)
        carol.battlefield(giant)
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(bear), duration = Duration.Indefinitely)
        perform(Input.Cast(alice.id, card(split), way = CastWay(face = 1)))
        assertEquals(setOf(target(bear), target(giant)), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target(bear))))
        playOut()
        expect { bob.hand has bear }
    }

    // CR 118.9, 601.2d, 601.2h: on an opponent's turn, no mana, another red card exiled
    @Test
    fun mindscorchIsCastForAnotherRedCardOnAnyTurn() = scenario {
        alice.hand(mindscorch, ogre, kitten)
        bob.battlefield(bear, giant)
        turn(number = 2, active = bob, priority = alice)
        alice.casts(mindscorch, targets = listOf(bear, giant), way = ownAlternative(mindscorch), choosing = listOf(ogre))
        if (pending is Decision.Divide) answer(Answer.Division(listOf(Share(target(giant), 1), Share(target(bear), 3))))
        playOut()
        expect {
            alice.exile has ogre
            alice.hand has kitten
            bob.graveyard has bear
            card(giant).view.obj?.damage shouldBe 1
        }
    }

    // CR 601.2a: the card being cast is on the Stack, so it can't be exiled from the hand to pay for itself
    @Test
    fun mindscorchDoesNotPayForItself() = scenario {
        alice.hand(mindscorch, bear)
        bob.battlefield(ogre)
        assertTrue(castable(mindscorch).isEmpty())
    }

    // CR 118.8, 119.4, 601.2b, 601.2d: X life paid as it is cast, X damage divided, at most X targets
    @Test
    fun compactPaysLifeForTheDamageItDivides() = scenario {
        alice.battlefield("Mountain", "Swamp", "Mountain")
        alice.hand(compact)
        bob.battlefield(bear, ogre, giant)
        alice.casts(compact, x = 5, targets = listOf(bear, ogre))
        if (pending is Decision.Divide) answer(Answer.Division(listOf(Share(target(bear), 2), Share(target(ogre), 3))))
        playOut()
        expect {
            alice.life shouldBe 15
            bob.graveyard has bear
            bob.graveyard has ogre
            bob.battlefield has giant
        }
    }

    // CR 608.2c: from the hand 2 damage to each opponent and their creatures, never the caster's
    @Test
    fun blastFromTheHandDealsTwo() = scenario(players = 3) {
        alice.battlefield(*mountains(3), bear)
        alice.hand(blast)
        bob.battlefield(ogre)
        carol.battlefield(kitten)
        alice.casts(blast)
        playOut()
        expect {
            listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 18, 18)
            card(ogre).view.obj?.damage shouldBe 2
            carol.graveyard has kitten
            alice.battlefield has bear
        }
    }

    // CR 702.143a, 601.2a: foretold and cast on a later turn it is cast from exile, 5 damage and not 7
    @Test
    fun blastForetoldDealsFive() = scenario(players = 3) {
        alice.battlefield(*mountains(6))
        alice.hand(blast)
        carol.battlefield(giant)
        players.forEach { it.library("Island", "Island", "Island", "Island") }
        alice.takesSpecialAction(blast, "foretell", paying = listOf("Mountain", "Mountain#1"))
        assertTrue(castable(blast).isEmpty())
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        alice.casts(blast)
        playOut()
        expect {
            listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 15, 15)
            card(giant).view.obj?.damage shouldBe 5
        }
    }

    // CR 601.2a: cast from exile for its mana cost under another permission, never foretold: 5 damage too
    @Test
    fun blastPlayedFromExileWithoutForetellDealsFive() = scenario {
        alice.battlefield(*mountains(3))
        alice.hand(glimpse)
        alice.library(blast, "Island")
        alice.casts(glimpse)
        playOut()
        alice.casts(blast, way = permissionWay(alice, blast))
        playOut()
        expect { bob.life shouldBe 15 }
    }

    // CR 702.142a, 608.2h, 202.3: 2 plus the mana value of what was sacrificed, once a turn, only after attacking
    @Test
    fun bombersThrowWhatTheySacrifice() = scenario(players = 3) {
        alice.battlefield(bombers, ogre, bear)
        assertFalse(Engine.options(state, alice.id).any { it is Input.Activate && it.source == card(bombers) })
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bombers, defender = "bob")
        alice.activates(bombers, target = "carol", choosing = listOf(ogre))
        playOut()
        expect {
            carol.life shouldBe 14
            alice.graveyard has ogre
        }
        assertFalse(Engine.options(state, alice.id).any { it is Input.Activate && it.source == card(bombers) })
    }

    // CR 702.109a, 702.165a: dashed, its backup still triggers; the other creature has double strike this turn and keeps the counter
    @Test
    fun dashedVanguardBacksUpAnAttacker() = scenario {
        alice.battlefield(*mountains(4), bear)
        alice.hand(vanguard)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        alice.casts(vanguard, way = alternativeOf(vanguard, Keyword.Dash.Kind))
        playOut(bear)
        expect {
            bear.counters(p1p1) shouldBe 1
            bear hasKeyword Keyword.DoubleStrike.kind
            bear lacksKeyword Keyword.Haste.kind
            vanguard hasKeyword Keyword.Haste.kind
        }
        hits(vanguard, bear)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 20 - 2 * 2 - 2 * 3 }
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.hand has vanguard }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            bear.counters(p1p1) shouldBe 1
            bear lacksKeyword Keyword.DoubleStrike.kind
        }
    }

    // CR 603.2, 111.10g: one ability, triggering as it enters and again on combat damage; the Blood token's cost discards (CR 701.9a)
    @Test
    fun sableMakesBloodTwiceAndGrowsOnDiscards() = scenario {
        alice.battlefield(*mountains(3))
        alice.hand(sable, bear)
        alice.library("Island", "Island", "Island")
        bob.library("Island", "Island", "Island")
        alice.casts(sable)
        playOut()
        assertEquals(1, tokens("Blood Token").size)
        alice.activates("Blood Token", choosing = listOf(bear))
        playOut(bear)
        expect {
            sable.counters(p1p1) shouldBe 1
            alice.graveyard has bear
        }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        hits(sable)
        assertEquals(1, tokens("Blood Token").size)
        expect { bob.life shouldBe 18 }
    }

    // CR 701.9a, 701.16a, 611.3a: the whole hand, then four Clues; the bonus ends as soon as there are two cards in hand
    @Test
    fun inspectorDiscardsTheWholeHand() = scenario {
        alice.battlefield(*mountains(3), fount)
        alice.hand(inspector, bear, ogre, giant)
        alice.library("Island", "Island", "Island")
        alice.casts(inspector)
        playOut()
        assertEquals(4, tokens("Clue Token").size)
        expect {
            alice.hand.isEmpty()
            alice.graveyard.size shouldBe 3
            inspector.power shouldBe 5
            inspector hasKeyword Keyword.Menace.kind
        }
        alice.activates(fount)
        playOut()
        expect {
            inspector.toughness shouldBe 3
            inspector lacksKeyword Keyword.Menace.kind
        }
    }

    /** Alice puts a land onto the battlefield; the landfall trigger targets [on]. */
    private fun Scenario.landfall(on: String, resolve: Boolean = true) {
        alice.activates(grove)
        while (pending !is Decision.Targets) when (val d = pending) {
            is Decision.May -> answer(Answer.YesNo(true))
            is Decision.ChooseObjects -> answer(Answer.Objects(d.options.take(1)))
            else -> allPass()
        }
        answer(Answer.Targets(listOf(target(on))))
        if (resolve) playOut()
    }

    // CR 608.2c, 701.10e: the second resolution doubles instead of putting one, the first and the third put one
    @Test
    fun kittenCountsOneTwoThree() = scenario {
        alice.battlefield(grove, bear)
        alice.battlefield(kitten, counters = listOf(p1p1 to 2))
        alice.hand("Forest", "Forest", "Forest")
        landfall(kitten)
        expect { kitten.counters(p1p1) shouldBe 3 }
        landfall(kitten)
        expect { kitten.counters(p1p1) shouldBe 6 }
        landfall(kitten)
        expect { kitten.counters(p1p1) shouldBe 7 }
    }

    // CR 701.10e: twice no counters is none; the one that would be put is not
    @Test
    fun kittenDoublesNothingOnACreatureWithoutCounters() = scenario {
        alice.battlefield(grove, kitten, bear)
        alice.hand("Forest", "Forest")
        landfall(kitten)
        landfall(bear)
        expect {
            kitten.counters(p1p1) shouldBe 1
            bear.counters(p1p1) shouldBe 0
        }
    }

    // CR 608.2b: an ability whose only target is illegal doesn't resolve, so the next one is the first resolution
    @Test
    fun kittenDoesNotCountAnAbilityThatDidNotResolve() = scenario {
        alice.battlefield(grove, bear, ogre)
        alice.battlefield(kitten, counters = listOf(p1p1 to 2))
        alice.hand("Forest", "Forest", zap)
        landfall(bear, resolve = false)
        alice.casts(zap, target = bear)
        playOut()
        expect { alice.graveyard has bear }
        landfall(kitten)
        expect { kitten.counters(p1p1) shouldBe 3 }
    }

    // CR 702.85a, 702.138a: escaped it is cast, so it cascades; only the caster's own graveyard pays
    @Test
    fun challengerCascadesWhenItEscapes() = scenario {
        alice.battlefield(*mountains(4), "Forest")
        alice.graveyard(challenger, "Island", "Island", "Island")
        alice.library("Swamp", bear, "Plains")
        alice.casts(challenger)
        playOut()
        expect {
            alice.battlefield has challenger
            alice.battlefield has bear
            alice.exile.size shouldBe 3
            challenger hasKeyword Keyword.Haste.kind
        }
    }

    @Test
    fun challengerCannotEscapeWithAnotherPlayersGraveyard() = scenario {
        alice.battlefield(*mountains(4), "Forest")
        alice.graveyard(challenger, "Island", "Island")
        bob.graveyard("Island", "Island", "Island")
        assertTrue(castable(challenger).isEmpty())
    }

    // CR 702.33c-d, 601.2c, 115.4: kicked twice he is 4/4 and hits two different targets, players and creatures
    @Test
    fun rhazgorHitsAsManyTargetsAsHeWasKicked() = scenario(players = 3) {
        alice.battlefield(*mountains(6))
        alice.hand(rhazgor)
        bob.battlefield(giant)
        alice.casts(rhazgor, kicked = 2)
        while (pending !is Decision.Targets) allPass()
        assertEquals(2, decision<Decision.Targets>().max)
        assertEquals(0, decision<Decision.Targets>().min)
        answer(Answer.Targets(listOf(target("carol"), target(giant))))
        playOut()
        expect {
            rhazgor.power shouldBe 4
            carol.life shouldBe 16
            bob.life shouldBe 20
            card(giant).view.obj?.damage shouldBe 4
        }
    }

    // CR 608.2h: gone before the trigger resolves, he deals damage equal to his last known power
    @Test
    fun rhazgorDiesInResponseAndStillDealsHisPower() = scenario {
        alice.battlefield(*mountains(4))
        alice.hand(rhazgor)
        bob.hand(zap)
        alice.casts(rhazgor, kicked = 1)
        while (pending !is Decision.Targets) allPass()
        answer(Answer.Targets(listOf(target("bob"))))
        alice.passes()
        bob.casts(zap, target = rhazgor)
        playOut()
        expect {
            alice.graveyard has rhazgor
            bob.life shouldBe 17
        }
    }

    // CR 601.2c, 702.33d: not kicked, no targets and no damage
    @Test
    fun rhazgorUnkickedHitsNobody() = scenario {
        alice.battlefield(*mountains(2))
        alice.hand(rhazgor)
        bob.battlefield(bear)
        alice.casts(rhazgor, kicked = 0)
        playOut()
        assertEquals(null, pending)
        expect {
            rhazgor.power shouldBe 2
            bob.life shouldBe 20
            bob.battlefield has bear
        }
    }

    // CR 608.2c (the condition is judged as it resolves), 205.1a, 613.4b, 613.7a: each effect lasts, the latest one sets the size and the types;
    // no later effect takes the flying and first strike of the last ability away
    @Test
    fun sparkGrowsStepByStep() = scenario {
        alice.battlefield(*mountains(14))
        alice.battlefield(spark, counters = listOf(p1p1 to 1))
        alice.activates(spark, ability = 1)
        playOut()
        expect { spark.power shouldBe 2 }
        alice.activates(spark, ability = 0)
        playOut()
        expect { spark.power shouldBe 3 }
        alice.activates(spark, ability = 1)
        playOut()
        expect {
            spark.power shouldBe 5
            spark lacksKeyword Keyword.Flying.kind
        }
        alice.activates(spark, ability = 2)
        playOut()
        expect {
            spark.toughness shouldBe 9
            spark.subtypes shouldBe listOf("Kithkin", "Spirit", "Warrior", "Avatar").map { Subtype(it) }
            spark hasKeyword Keyword.Flying.kind
            spark hasKeyword Keyword.FirstStrike.kind
        }
        alice.activates(spark, ability = 0)
        playOut()
        expect {
            spark.power shouldBe 3
            spark.subtypes shouldBe listOf("Kithkin", "Spirit").map { Subtype(it) }
            spark hasKeyword Keyword.Flying.kind
        }
    }
}
