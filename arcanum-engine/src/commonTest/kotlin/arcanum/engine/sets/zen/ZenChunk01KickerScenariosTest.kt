package arcanum.engine.sets.zen

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.view.AbilityOrigin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** The ZEN kicker cards (CR 702.33), played: invented names with the real cards' oracle text. */
class ZenChunk01KickerScenariosTest {
    private val ox = Cards.invent("Cliffhold Ox", "{2}{W}", "Creature — Ox", "", "2/4")
    private val hawk = Cards.invent("Cliffhold Hawk", "{W}", "Creature — Bird", "Flying", "1/1")
    private val scion = Cards.invent("Nightkin Scion", "{1}{B}", "Creature — Vampire", "", "2/2")
    private val spark = Cards.invent("Cliffhold Spark", "{R}", "Instant", "Cliffhold Spark deals 2 damage to any target.")
    private val vigor = Cards.invent("Cliffhold Vigor", "{G}", "Instant", "Target creature gets +1/+1 until end of turn.")
    private val ward = Cards.invent("Cliffhold Ward", "{W}", "Instant", "Prevent all damage that would be dealt to you this turn.")
    private val pricker = Cards.invent("Cliffhold Pricker", "{R}", "Creature — Goblin", "{T}: This creature deals 1 damage to target creature.", "1/1")
    private val unhexer = Cards.invent("Cliffhold Unhexer", "{1}", "Artifact",
        "Creatures your opponents control with hexproof can be the targets of spells and abilities you control as though they didn't have hexproof.")
    private val seer = Cards.invent("Cliffhold Seer", "{2}{U}", "Legendary Planeswalker — Cliffhold", "[+1]: Draw a card.", loyalty = "6")

    private val ransack = Cards.invent("Merciless Ransack", "{B}{B}{B}", "Sorcery", """
        Kicker {7} (You may pay an additional {7} as you cast this spell.)
        Search target player's library for up to three cards, exile them, then that player shuffles. If this spell was kicked, instead search that player's library for up to fifteen cards, exile them, then that player shuffles.
    """)
    private val snare = Cards.invent("Wardbriar Snare", "{G}", "Instant", """
        Kicker {G} (You may pay an additional {G} as you cast this spell.)
        Target creature can't be the target of spells or abilities your opponents control this turn. If this spell was kicked, that creature gets +4/+4 until end of turn.
    """)
    private val tithing = Cards.invent("Crimson Tithing", "{4}{B}{B}", "Sorcery", """
        Kicker—Tap an untapped Vampire you control. (You may tap a Vampire you control in addition to any other costs as you cast this spell.)
        Target opponent loses half their life, rounded up. If this spell was kicked, you gain life equal to the life lost this way.
    """)
    private val shield = Cards.invent("Stand as One Shield", "{2}{W}", "Instant", """
        Kicker {3}{W} (You may pay an additional {3}{W} as you cast this spell.)
        Creatures you control get +1/+1 until end of turn. If this spell was kicked, instead creatures you control get +2/+2 and gain first strike until end of turn.
    """)
    private val embermaw = Cards.invent("Call of the Embermaw", "{R}{R}{R}{R}", "Sorcery", """
        Kicker {5} (You may pay an additional {5} as you cast this spell.)
        Create a 7/1 red Elemental creature token with trample and haste. Exile it at the beginning of the next end step. If this spell was kicked, that creature gets +7/+0 until end of turn.
    """)
    private val attrition = Cards.invent("Fenland Attrition", "{B}{B}", "Sorcery", """
        Kicker {3} (You may pay an additional {3} as you cast this spell.)
        Creatures target player controls get -1/-1 until end of turn. If this spell was kicked, those creatures get -2/-2 until end of turn instead.
    """)
    private val sphinx = Cards.invent("Sphinx of Faded Secrets", "{3}{U}{U}", "Creature — Sphinx", """
        Kicker {1}{U} (You may pay an additional {1}{U} as you cast this spell.)
        Flying
        When this creature enters, draw three cards. Then if it wasn't kicked, discard three cards.
    """, "3/5")
    private val reanimate = Cards.invent("Cliffhold Recall", "{B}", "Sorcery", "Return target creature card from your graveyard to the battlefield.")
    private val owl = Cards.invent("Gale Watch Owl", "{1}{U}", "Creature — Bird", """
        Kicker {4}{U} (You may pay an additional {4}{U} as you cast this spell.)
        Flying
        When this creature enters, if it was kicked, tap up to three target permanents.
    """, "1/2")
    private val scree = Cards.invent("Shifting Scree", "{R}", "Instant", """
        Kicker {3}{R} (You may pay an additional {3}{R} as you cast this spell.)
        Damage can't be prevented this turn. If this spell was kicked, it deals 5 damage to target player or planeswalker.
    """)

    private fun lands(name: String, count: Int) = Array(count) { name }

    // ---- "search target player's library for up to three cards"

    // CR 701.23d, 701.24a: the caster may find fewer than three; only the searched library changes
    @Test
    fun ransackTakesUpToThreeCards() = scenario(players = 3) {
        alice.battlefield(*lands("Swamp", 3))
        alice.hand(ransack)
        bob.library("Plains", "Island", "Mountain", "Forest", ox)
        carol.library("Plains", "Island")
        alice.casts(ransack, target = "bob", kicked = 0)
        resolveAll()
        val search = decision<Decision.ChooseObjects>()
        assertEquals(alice.id, search.player)
        assertEquals(0, search.min)
        assertEquals(3, search.max)
        alice.chooses(ox, "Forest")
        resolveAll()
        expect {
            bob.exile has ox
            bob.exile has "Forest"
            bob.exile.size shouldBe 2
            bob.library.size shouldBe 3
            carol.library.size shouldBe 2
            alice.graveyard has ransack
        }
    }

    // CR 702.33d, 608.2c: one search for up to fifteen, not a second one
    @Test
    fun ransackTakesUpToFifteenKicked() = scenario {
        alice.battlefield(*lands("Swamp", 10))
        alice.hand(ransack)
        bob.library(*lands("Plains", 17))
        alice.casts(ransack, target = "bob", kicked = 1)
        resolveAll()
        val search = decision<Decision.ChooseObjects>()
        assertEquals(0, search.min)
        assertEquals(15, search.max)
        answer(Answer.Objects(search.options.take(15)))
        resolveAll()
        expect {
            bob.exile.size shouldBe 15
            bob.library.size shouldBe 2
        }
    }

    // CR 701.23d, 609.3: a library of fewer cards can be exiled whole; the target may be the caster
    @Test
    fun ransackCanEmptyYourOwnSmallLibrary() = scenario {
        alice.battlefield(*lands("Swamp", 10))
        alice.hand(ransack)
        alice.library("Plains", "Island", "Mountain", "Forest")
        alice.casts(ransack, target = "alice", kicked = 1)
        resolveAll()
        alice.chooses("Plains", "Island", "Mountain", "Forest")
        resolveAll()
        expect {
            alice.exile.size shouldBe 4
            alice.library.isEmpty()
        }
    }

    // ---- "can't be the target of spells or abilities your opponents control this turn"

    // CR 608.2b: the opponent's spell already on the Stack has an illegal target and doesn't resolve
    @Test
    fun snareStopsASpellAlreadyCast() = scenario {
        alice.battlefield(ox, "Forest")
        alice.hand(snare)
        bob.battlefield("Mountain")
        bob.hand(spark)
        alice.passes()
        bob.casts(spark, target = ox)
        bob.passes()
        alice.casts(snare, target = ox, kicked = 0)
        resolveAll()
        expect {
            ox.view.obj?.damage shouldBe 0
            ox.toughness shouldBe 4
            ox lacksKeyword Keyword.Hexproof.kind
            bob.graveyard has spark
        }
    }

    // CR 109.5: cast on Bob's creature, Alice's opponents can't target it, its own controller included
    @Test
    fun snareOnAnotherPlayersCreatureStopsItsController() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest")
        alice.hand(snare)
        bob.battlefield(ox, hawk, "Forest")
        bob.hand(vigor)
        alice.casts(snare, target = ox, kicked = 1)
        resolveAll()
        alice.passes()
        expect { ox.toughness shouldBe 8 }
        assertFails { bob.casts(vigor, target = ox) }
    }

    // CR 109.5, 115.1: nor a third player's ability can target it; it has no hexproof (CR 702.11b), so an effect that looks past hexproof doesn't help
    @Test
    fun snareIsNotHexproof() = scenario(players = 3) {
        alice.battlefield("Forest")
        alice.hand(snare)
        bob.battlefield(ox, hawk, scion)
        carol.battlefield(pricker, unhexer)
        alice.casts(snare, target = ox, kicked = 0)
        resolveAll()
        alice.passes()
        bob.passes()
        perform(Input.Activate(carol.id, card(pricker), AbilityOrigin.Printed(0, 0)))
        val offered = decision<Decision.Targets>().options
        assertTrue(target(hawk) in offered)
        assertTrue(target(ox) !in offered)
    }

    // CR 109.5, 514.2: Alice still can, and next turn everyone can
    @Test
    fun snareLeavesItsCasterFreeAndEndsWithTheTurn() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(snare, vigor)
        alice.library("Plains")
        bob.battlefield(ox, "Mountain")
        bob.hand(spark)
        bob.library("Plains")
        alice.casts(snare, target = ox, kicked = 1)
        resolveAll()
        alice.casts(vigor, target = ox)
        resolveAll()
        expect { ox.toughness shouldBe 9 }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect { ox.toughness shouldBe 4 }
        bob.casts(spark, target = ox)
        resolveAll()
        expect { ox.view.obj?.damage shouldBe 2 }
    }

    // ---- "Kicker—Tap an untapped Vampire you control"

    // CR 702.33a, 302.6 (no {T}, so a creature that just came can be tapped), 107.1a (rounded up), 608.2h
    @Test
    fun tithingTapsAVampireAndGainsTheLifeLost() = scenario(players = 3) {
        alice.battlefield(*lands("Swamp", 6))
        alice.battlefield(scion, sick = true)
        alice.hand(tithing)
        bob.life = 15
        alice.casts(tithing, target = "bob", kicked = 1, choosing = listOf(scion))
        resolveAll()
        expect {
            scion.tapped shouldBe true
            bob.life shouldBe 7
            alice.life shouldBe 28
            carol.life shouldBe 20
        }
    }

    @Test
    fun tithingUnkickedGainsNothing() = scenario {
        alice.battlefield(*lands("Swamp", 6))
        alice.battlefield(scion)
        alice.hand(tithing)
        alice.casts(tithing, target = "bob", kicked = 0)
        resolveAll()
        expect {
            scion.tapped shouldBe false
            bob.life shouldBe 10
            alice.life shouldBe 20
        }
    }

    // CR 118.3, 702.33a: another player's Vampire, a tapped one and a creature that isn't a Vampire can't pay it
    @Test
    fun tithingCantTapAnotherPlayersVampire() = scenario {
        alice.battlefield(*lands("Swamp", 6), ox)
        alice.battlefield(scion, tapped = true)
        alice.hand(tithing)
        bob.battlefield(scion)
        alice.casts(tithing)
        (pending as? Decision.Targets)?.let { answer(Answer.Targets(it.options)) }
        assertTrue((pending as? Decision.May)?.payable != true)
        playOut()
        expect {
            alice.graveyard has tithing
            card(scion, 1).controller shouldBe bob.id
            card(scion, 1).tapped shouldBe false
            ox.tapped shouldBe false
            bob.life shouldBe 10
            alice.life shouldBe 20
        }
    }

    // ---- "instead" and the other effects of a kicked spell

    // CR 702.33d: +2/+2 and first strike instead of +1/+1
    @Test
    fun shieldGivesTheKickedBonusInstead() = scenario {
        alice.battlefield(*lands("Plains", 7), ox)
        alice.hand(shield)
        bob.battlefield(hawk)
        alice.casts(shield, kicked = 1)
        resolveAll()
        expect {
            ox.power shouldBe 4
            ox.toughness shouldBe 6
            ox hasKeyword Keyword.FirstStrike.kind
            hawk.power shouldBe 1
        }
    }

    // CR 608.2c: "that creature" is the token; CR 603.7b: exiled at the next end step
    @Test
    fun embermawsTokenGrowsAndIsExiled() = scenario {
        alice.battlefield(*lands("Mountain", 9))
        alice.hand(embermaw)
        alice.casts(embermaw, kicked = 1)
        resolveAll()
        expect {
            "Elemental Token".power shouldBe 14
            "Elemental Token".toughness shouldBe 1
            "Elemental Token" hasKeyword Keyword.Trample.kind
            "Elemental Token" hasKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.battlefield lacks "Elemental Token" }
    }

    // CR 702.33d: only the target player's creatures, -2/-2 and not -3/-3
    @Test
    fun attritionShrinksOnePlayersCreatures() = scenario(players = 3) {
        alice.battlefield(*lands("Swamp", 5), hawk)
        alice.hand(attrition)
        bob.battlefield(ox, scion)
        carol.battlefield(pricker)
        alice.casts(attrition, target = "bob", kicked = 1)
        resolveAll()
        expect {
            ox.power shouldBe 0
            ox.toughness shouldBe 2
            bob.graveyard has scion
            carol.battlefield has pricker
            alice.battlefield has hawk
        }
    }

    // CR 702.33d, 608.2c: unkicked, the three cards to discard are chosen after the draw
    @Test
    fun sphinxDiscardsUnkicked() = scenario {
        alice.battlefield(*lands("Island", 5))
        alice.hand(sphinx, "Plains")
        alice.library("Swamp", "Mountain", "Forest", "Island")
        alice.casts(sphinx, kicked = 0)
        resolveAll()
        assertEquals(4, decision<Decision.ChooseObjects>().options.size)
        alice.chooses("Plains", "Swamp", "Mountain")
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf("Forest")
            alice.graveyard.size shouldBe 3
        }
    }

    @Test
    fun sphinxKeepsTheCardsKicked() = scenario {
        alice.battlefield(*lands("Island", 7))
        alice.hand(sphinx)
        alice.library("Swamp", "Mountain", "Forest", "Island")
        alice.casts(sphinx, kicked = 1)
        resolveAll()
        expect {
            alice.hand.size shouldBe 3
            alice.graveyard.isEmpty()
        }
    }

    // CR 702.33d: returned to the battlefield it wasn't cast, so it wasn't kicked
    @Test
    fun sphinxReturnedFromTheGraveyardWasntKicked() = scenario {
        alice.battlefield("Swamp")
        alice.hand(reanimate)
        alice.graveyard(sphinx)
        alice.library("Swamp", "Mountain", "Forest", "Island")
        alice.casts(reanimate, target = sphinx)
        playOut()
        expect {
            alice.battlefield has sphinx
            alice.hand.isEmpty()
            alice.graveyard.size shouldBe 4
        }
    }

    // CR 115.1, 110.4: up to three permanents of any kind and any player
    @Test
    fun owlTapsUpToThreePermanents() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 7))
        alice.hand(owl)
        bob.battlefield(ox, "Forest")
        carol.battlefield(unhexer, hawk)
        alice.casts(owl, kicked = 1)
        allPass()
        val choice = decision<Decision.Targets>()
        assertEquals(0, choice.min)
        assertEquals(3, choice.max)
        answer(Answer.Targets(listOf(target(ox), target("Forest"), target(unhexer))))
        resolveAll()
        expect {
            ox.tapped shouldBe true
            "Forest".tapped shouldBe true
            unhexer.tapped shouldBe true
            hawk.tapped shouldBe false
        }
    }

    // ---- "Damage can't be prevented this turn. If this spell was kicked, it deals 5 damage to target player or planeswalker."

    // CR 702.33g: unkicked it targets nothing; CR 615.12: a prevention effect that applies prevents nothing
    @Test
    fun screeUnkickedStopsPrevention() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(scree, spark)
        bob.battlefield("Plains")
        bob.hand(ward)
        alice.passes()
        bob.casts(ward)
        resolveAll()
        alice.casts(scree, kicked = 0)
        resolveAll()
        expect { bob.life shouldBe 20 }
        alice.casts(spark, target = "bob")
        resolveAll()
        expect { bob.life shouldBe 18 }
    }

    // CR 702.33g, 120.3c: kicked, a planeswalker can be the target
    @Test
    fun screeKickedDamagesAPlaneswalker() = scenario {
        alice.battlefield(*lands("Mountain", 5))
        alice.hand(scree)
        bob.battlefield(seer, counters = listOf(CounterKind.Loyalty to 6))
        alice.casts(scree, target = seer, kicked = 1)
        resolveAll()
        expect {
            seer.counters(CounterKind.Loyalty) shouldBe 1
            bob.life shouldBe 20
        }
    }
}
