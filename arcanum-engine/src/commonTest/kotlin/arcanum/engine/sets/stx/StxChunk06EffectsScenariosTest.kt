package arcanum.engine.sets.stx

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * STX chunk 06: two modes or none, each for a different player (CR 700.2b, 601.2c), copies for the spells cast this turn counted as the trigger
 * resolves (CR 608.2h), a delayed return with counters by type (CR 603.7c, 614.1c), tokens for each exiled permanent's controller (CR 608.2h),
 * a chosen name that can't be cast until your next turn (CR 611.2b), an ability only opponents may activate as a sorcery (CR 602.2, 307.1),
 * a hand-size comparison with a margin, five times X damage to up to X targets (CR 601.2b-c) and a death trigger searching for a lesser mana
 * value (CR 603.10a). Invented cards with the real cards' oracle text.
 */
class StxChunk06EffectsScenariosTest {
    private val shadowquill = Cards.invent("Shadowquill Ancient", "{3}{W}{B}", "Legendary Creature — Elder Dragon", """
        Flying, double strike
        At the beginning of combat on your turn, you may choose two. Each mode must target a different player.
        • Target player creates a 2/1 white and black Inkling creature token with flying.
        • Target player draws a card and loses 1 life.
        • Target player puts a +1/+1 counter on each creature they control.
    """, "2/5")
    private val display = Cards.invent("Display of Resolve", "{1}{W}", "Instant", """
        When you cast this spell, copy it for each other instant and sorcery spell you've cast this turn. You may choose new targets for the copies.
        Put a +1/+1 counter on target creature. It gains vigilance until end of turn.
    """)
    private val conclusion = Cards.invent("Term's Conclusion", "{3}{W}", "Instant",
        "Exile any number of target creatures and/or planeswalkers you control. At the beginning of the next end step, return each of them to the battlefield under its owner's control. Each of them enters with an additional +1/+1 counter on it if it's a creature and an additional loyalty counter on it if it's a planeswalker.")
    private val lecturer = Cards.invent("Frostbound Lecturer", "{4}{U}", "Legendary Planeswalker — Will", """
        [−7]: Exile up to five target permanents. For each permanent exiled this way, its controller creates a 4/4 blue and red Elemental creature token.
    """, loyalty = "7")
    private val suspension = Cards.invent("Scholastic Suspension", "{1}{W}", "Sorcery — Lesson", """
        Choose one —
        • Choose a nonland card name. Opponents can't cast spells with the chosen name until your next turn.
        • Choose target nonland permanent. Until your next turn, it can't attack or block, and its activated abilities can't be activated.
    """)
    private val eddy = Cards.invent("Confinement Eddy", "{W}", "Enchantment — Aura", """
        Enchant nonland permanent
        Enchanted permanent can't attack or block, and its activated abilities can't be activated.
        {3}: Destroy this Aura. Only your opponents may activate this ability and only as a sorcery.
    """)
    private val elders = Cards.invent("Lessons of the Elders", "{2}{U}", "Sorcery — Lesson",
        "If an opponent has more cards in hand than you, draw two cards. Draw three cards instead if an opponent has at least four more cards in hand than you.")
    private val arcana = Cards.invent("Thunderous Arcana", "{X}{X}{X}{R}{R}", "Sorcery",
        "Thunderous Arcana deals five times X damage to each of up to X targets.")
    private val renewal = Cards.invent("Hasty Renewal", "{1}{B}{G}", "Instant",
        "Choose target creature. When that creature dies this turn, search your library for a creature card with lesser mana value, put it onto the battlefield tapped, then shuffle.")

    private val ox = Cards.invent("Lecture Hall Ox", "{1}{G}", "Creature — Ox", "", "2/2")
    private val owl = Cards.invent("Library Owl", "{1}{U}", "Creature — Bird", "", "1/1")
    private val sprite = Cards.invent("Pocket Sprite", "{G}", "Creature — Faerie", "", "1/1")
    private val giant = Cards.invent("Quadrangle Giant", "{3}{G}", "Creature — Giant", "", "4/4")
    private val trainee = Cards.invent("Campus Trainee", "{2}{G}", "Creature — Human", "", "3/3")
    private val sage = Cards.invent("Archive Sage", "{3}{W}", "Legendary Planeswalker — Sage", "[+1]: You gain 1 life.", loyalty = "3")
    private val lamp = Cards.invent("Study Lamp", "{1}", "Artifact", "")
    private val note = Cards.invent("Marginal Note", "{1}{U}", "Sorcery", "Draw a card.")
    private val spark = Cards.invent("Chalk Spark", "{R}", "Instant", "Chalk Spark deals 1 damage to any target.")
    private val bolt = Cards.invent("Campus Bolt", "{2}{R}", "Instant", "Campus Bolt deals 2 damage to any target.")

    // CR 700.2b, 603.3c: choosing two modes, the second mode can't target the player the first one targets (each a different player)
    @Test
    fun shadowquillChoosesTwoModesForDifferentPlayers() = scenario(players = 3) {
        alice.battlefield(shadowquill)
        bob.library("Island")
        carol.library("Island")
        advanceTo(TurnStep.BeginningOfCombat)
        answer(Answer.YesNo(true))
        val modes = decision<Decision.Modes>()
        assertEquals(2, modes.min)
        assertEquals(2, modes.max)
        answer(Answer.Modes(listOf(0, 1)))
        val first = decision<Decision.Targets>()
        assertTrue(target("bob") in first.options)
        answer(Answer.Targets(listOf(target("bob"))))
        val second = decision<Decision.Targets>()
        assertFalse(target("bob") in second.options)
        answer(Answer.Targets(listOf(target("carol"))))
        playOut()
        expect {
            bob.battlefield has "Inkling Token"
            carol.hand has "Island"
            carol.life shouldBe 19
            alice.battlefield lacks "Inkling Token"
        }
    }

    // CR 700.2b: choosing no mode removes the ability from the Stack; only none or exactly two can be chosen
    @Test
    fun shadowquillMayChooseNone() = scenario {
        alice.battlefield(shadowquill)
        advanceTo(TurnStep.BeginningOfCombat)
        answer(Answer.YesNo(false))
        playOut()
        expect {
            stack.size shouldBe 0
            alice.battlefield lacks "Inkling Token"
            bob.battlefield lacks "Inkling Token"
        }
    }

    // CR 608.2h: the copies are counted as the trigger resolves: the instant Alice casts in response counts, so one copy (two counters in all)
    @Test
    fun displayCountsSpellsCastAfterIt() = scenario {
        alice.battlefield("Plains", "Plains", "Mountain", ox)
        alice.hand(display, spark)
        alice.casts(display, target = ox)
        alice.casts(spark, target = "bob")
        allPass()
        playOut(ox)
        expect {
            card(ox).counters(CounterKind.PowerToughness(1, 1)) shouldBe 2
            bob.life shouldBe 19
        }
    }

    // CR 707.10: one copy for each other instant and sorcery cast this turn before it (a sorcery and an instant): three counters in all
    @Test
    fun displayCopiesForEachOtherInstantAndSorcery() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Island", "Island", "Island", "Mountain", "Mountain", ox)
        alice.library("Island", "Island")
        alice.hand(display, note, spark)
        alice.casts(note)
        allPass()
        alice.casts(spark, target = "bob")
        allPass()
        alice.casts(display, target = ox)
        playOut(ox)
        expect { card(ox).counters(CounterKind.PowerToughness(1, 1)) shouldBe 3 }
    }

    // CR 603.7c, 614.1c, 122.6: at the next end step both return, the creature with a +1/+1 counter, the planeswalker with one more loyalty
    @Test
    fun conclusionReturnsEachWithItsCounter() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", ox)
        alice.battlefield(sage, counters = listOf(CounterKind.Loyalty to 3))
        alice.hand(conclusion)
        alice.casts(conclusion, targets = listOf(ox, sage))
        allPass()
        expect {
            alice.exile has ox
            alice.exile has sage
        }
        advanceTo(TurnStep.End)
        playOut()
        expect {
            card(ox).zone shouldBe arcanum.api.Zone.Battlefield
            card(ox).counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            card(sage).zone shouldBe arcanum.api.Zone.Battlefield
            sage.loyalty shouldBe 4
        }
    }

    // CR 608.2h: each exiled permanent's controller creates the token (Bob for his creature, Carol for her artifact), Alice none for nothing of hers
    @Test
    fun lecturerGivesEachControllerAToken() = scenario(players = 3) {
        alice.battlefield(lecturer, counters = listOf(CounterKind.Loyalty to 7))
        bob.battlefield(giant)
        carol.battlefield(lamp)
        alice.activates(lecturer, targets = listOf(giant, lamp))
        playOut()
        expect {
            bob.exile has giant
            carol.exile has lamp
            bob.battlefield has "Elemental Token"
            carol.battlefield has "Elemental Token"
            alice.battlefield lacks "Elemental Token"
        }
    }

    // CR 611.2b, 611.2c: Bob can't cast the named spell after the Lesson resolved (another name he still can)
    @Test
    fun suspensionStopsTheChosenName() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.hand(suspension)
        bob.battlefield("Mountain", "Mountain", "Mountain")
        bob.hand(spark, bolt)
        alice.casts(suspension, modes = listOf(0))
        allPass()
        answer(Answer.CardName(spark))
        playOut()
        alice.passes()
        assertFailsWith<IllegalArgumentException> { bob.casts(spark, target = "alice") }
        bob.casts(bolt, target = "alice")
        allPass()
        expect { alice.life shouldBe 18 }
    }

    // CR 602.2, 307.1: Bob may destroy Alice's Aura in his main phase, Alice can't activate it
    @Test
    fun eddyOnlyAnOpponentMayDestroyIt() = scenario {
        alice.battlefield(eddy)
        bob.battlefield(giant, "Forest", "Forest", "Forest")
        attach(eddy, giant)
        assertFailsWith<IllegalArgumentException> { alice.activates(eddy) }
        expect { eddy.zone shouldBe arcanum.api.Zone.Battlefield }
    }

    // CR 602.2, 307.1: on his own turn, in a main phase with an empty Stack, Bob destroys it
    @Test
    fun eddyDestroyedByTheOpponentAsASorcery() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(eddy)
        bob.battlefield(giant, "Forest", "Forest", "Forest")
        attach(eddy, giant)
        bob.activates(eddy)
        playOut()
        expect { alice.graveyard has eddy }
    }

    // CR 602.5d, 307.1: not on Alice's turn, even though Bob may activate it
    @Test
    fun eddyNotOnAlicesTurn() = scenario {
        turn(number = 1, active = alice, priority = bob)
        alice.battlefield(eddy)
        bob.battlefield(giant, "Forest", "Forest", "Forest")
        attach(eddy, giant)
        assertFailsWith<IllegalArgumentException> { bob.activates(eddy) }
    }

    // An opponent with at least four more cards than Alice: three cards instead of two (Carol has fewer)
    @Test
    fun eldersDrawsThreeAgainstAMuchBiggerHand() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(elders)
        alice.library("Island", "Island", "Island")
        bob.hand("Forest", "Forest", "Forest", "Forest")
        alice.casts(elders)
        allPass()
        expect { alice.hand.size shouldBe 3 }
    }

    // Fewer than four more: two cards
    @Test
    fun eldersDrawsTwoAgainstABiggerHand() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(elders)
        alice.library("Island", "Island", "Island")
        bob.hand("Forest", "Forest", "Forest")
        alice.casts(elders)
        allPass()
        expect { alice.hand.size shouldBe 2 }
    }

    // CR 601.2b-c: X is 1, so at most one target, dealt 5 damage
    @Test
    fun arcanaTargetsUpToX() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(arcana)
        bob.battlefield(giant, trainee)
        alice.casts(arcana, targets = listOf(giant), x = 1)
        allPass()
        expect {
            bob.graveyard has giant
            bob.battlefield has trainee
            bob.life shouldBe 20
        }
    }

    // CR 603.10a: the dying creature's mana value (2) is the bound: the 1-mana creature is found, not the 2-mana one
    @Test
    fun renewalFindsALesserCreature() = scenario {
        alice.battlefield("Swamp", "Forest", "Forest", "Mountain", "Mountain", "Mountain", ox)
        alice.hand(renewal, bolt)
        alice.library(owl, sprite, "Forest")
        alice.casts(renewal, target = ox)
        allPass()
        alice.casts(bolt, target = ox)
        allPass()
        expect { alice.graveyard has ox }
        allPass()
        val search = decision<Decision.ChooseObjects>()
        assertFalse(search.options.any { state.obj(it)?.let { o -> nameOf(o) } == owl })
        alice.chooses(sprite)
        playOut()
        expect {
            card(sprite).zone shouldBe arcanum.api.Zone.Battlefield
            sprite.tapped shouldBe true
        }
    }
}
