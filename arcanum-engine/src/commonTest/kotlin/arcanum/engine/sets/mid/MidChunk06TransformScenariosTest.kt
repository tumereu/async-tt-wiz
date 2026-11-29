package arcanum.engine.sets.mid

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.fin.backFaceUp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** MID chunk 06: transforming double-faced cards the engine hadn't played: a counter threshold fed by sacrifices over several turns that untaps
 * it, a back face that remembers the cards it exiled, an exact life total, a layer 6 + 7b effect on tokens, counters equal to the mana spent,
 * a trigger on a spell's damage (CR 701.27, 712). Invented names carry the oracle text of the real cards. */
class MidChunk06TransformScenariosTest {
    private val cellar = Cards.inventFaces("Transform",
        face("Murk Cellar", null, "Land", """
            {T}: Add {C}.
            {1}, {T}, Sacrifice a creature: Put a soul counter on this land. Then if there are three or more soul counters on it, remove those counters, transform it, then untap it. Activate only as a sorcery.
        """.trimIndent(), null, null, null),
        face("Creeping Murk", null, "Artifact Creature — Horror Construct", """
            Whenever this creature attacks, you may exile a creature card from your graveyard. If you do, each opponent loses X life and you gain X life, where X is the number of creature cards exiled with this creature.
            {4}: This creature phases out.
        """.trimIndent(), "3/7", null, null))
    private val priest = Cards.inventFaces("Transform",
        face("Torvald, Fallen Priest", "{2}{B}", "Legendary Creature — Human Cleric", """
            Whenever Torvald enters or another nontoken Human you control dies, you lose 1 life and create a 1/1 white Human creature token.
            At the beginning of your end step, if you have exactly 13 life, you may pay {4}{B}{B}. If you do, transform Torvald.
        """.trimIndent(), "2/3", null, null),
        face("Vorthrax, the Fallen", null, "Legendary Creature — Demon", "Flying, trample, lifelink", "6/6", null, "B"))
    private val maker = Cards.inventFaces("Transform",
        face("Marionette Maker", "{2}{U}", "Creature — Human Wizard", """
            Whenever you cast an instant or sorcery spell, create a 2/2 black Zombie creature token with decayed. (It can't block. When it attacks, sacrifice it at end of combat.)
            At the beginning of your upkeep, if you control three or more creature tokens, you may transform this creature.
        """.trimIndent(), "2/3", null, null),
        face("Marionette Works", null, "Artifact", """
            Creature tokens you control lose all abilities and have base power and toughness 3/3.
            At the beginning of your upkeep, you may transform this artifact.
        """.trimIndent(), null, null, "U"))
    private val egg = Cards.inventFaces("Transform",
        face("Kindling Egg", "{1}{R}", "Creature — Dragon Egg", """
            Defender
            Whenever you cast an instant or sorcery spell, put a number of ember counters on this creature equal to the amount of mana spent to cast that spell. Then if this creature has seven or more ember counters on it, remove them and transform this creature.
        """.trimIndent(), "0/4", null, null),
        face("Kindled Drake", null, "Creature — Dragon", "Flying", "4/4", null, "R"))
    private val channeler = Cards.inventFaces("Transform",
        face("Spark Channeler", "{1}{R}", "Creature — Human Wizard", "When a spell you control deals damage, transform this creature.", "2/2", null, null),
        face("Spark Embodied", null, "Creature — Elemental Wizard", """
            Whenever a spell you control deals damage, put a flame counter on this creature.
            {1}, Remove a flame counter from this creature: Exile the top card of your library. You may play that card this turn.
        """.trimIndent(), "3/3", null, "R"))
    private val awakener = Cards.inventFaces("Transform",
        face("Fervent Awakener", "{B}", "Creature — Human Wizard", "{2}{B}, Sacrifice another creature: Draw a card, then transform this creature. Activate only once each turn.", "1/1", null, null),
        face("Risen Revenant", null, "Creature — Demon", "", "4/4", null, "B"))
    private val raise = Cards.invent("Raise Thralls", "{1}{U}", "Instant", "Create three 1/1 black Zombie creature tokens.")
    private val whisper = Cards.invent("Kindling Whisper", "{2}{R}", "Instant", "Draw a card.")
    private val surge = Cards.invent("Kindling Surge", "{3}{R}", "Instant", "Draw a card.")
    private val zap = Cards.invent("Sparkflash", "{R}", "Instant", "Sparkflash deals 1 damage to any target.")
    private val bear = Cards.invent("Moorland Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val thrallA = Cards.invent("Moorland Thrall", "{B}", "Creature — Zombie", "", "1/1")
    private val thrallB = Cards.invent("Moorland Servant", "{B}", "Creature — Zombie", "", "1/1")
    private val thrallC = Cards.invent("Moorland Drudge", "{B}", "Creature — Zombie", "", "1/1")
    /** The attack trigger: yes, and the first creature card offered. */
    private fun Scenario.exileOne() {
        resolveAll()
        answer(Answer.YesNo(true))
        (pending as? Decision.ChooseObjects)?.let { answer(Answer.Objects(listOf(it.options.first()))) }
        resolveAll()
    }
    private val soul = CounterKind.Named("soul")

    private fun Scenario.face(name: String): Int? = state.obj(card(name))?.face
    private fun Scenario.libraries() { alice.library(bear, bear, bear, bear, bear, bear); bob.library(bear, bear, bear, bear, bear, bear); }

    // CR 122.1, 608.2c ("Then if" sees the counter just put), 701.27a, 701.26a (it untaps after it transforms), 602.5d (sorcery timing), 701.21a (the
    // sacrificed creature is gone): two counters change nothing, the third removes them all, transforms the land and untaps it
    @Test
    fun theThirdSoulCounterTransformsAndUntapsTheLand() = scenario {
        libraries()
        alice.battlefield(cellar, "Forest", "Forest", "Forest", thrallA, thrallB, thrallC)
        alice.activates(cellar, ability = 1, choosing = listOf(thrallA))
        resolveAll()
        expect {
            cellar.counters(soul) shouldBe 1
            cellar.tapped shouldBe true
            thrallA.zone shouldBe Zone.Graveyard
        }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        alice.activates(cellar, ability = 1, choosing = listOf(thrallB))
        resolveAll()
        assertEquals(0, face(cellar))
        expect { cellar.counters(soul) shouldBe 2 }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        alice.activates(cellar, ability = 1, choosing = listOf(thrallC))
        resolveAll()
        assertEquals(1, face(cellar))
        expect {
            cellar.counters(soul) shouldBe 0
            cellar.tapped shouldBe false
            cellar.power shouldBe 3
        }
    }

    // CR 602.5d: only at sorcery speed
    @Test
    fun theLandCantSacrificeInTheOpponentsTurn() = scenario {
        libraries()
        alice.battlefield(cellar, "Forest", thrallA)
        turn(number = 2, active = bob)
        assertFails { alice.activates(cellar, ability = 1, choosing = listOf(thrallA)) }
    }

    // CR 607.2a (the cards it exiled are remembered), 603.12 ("If you do": nothing exiled, nothing happens), 107.3 (X counted as the ability resolves),
    // 103.4 (3 players: every opponent loses the life)
    @Test
    fun creepingMurkDrainsEachOpponentByTheCardsItExiled() = scenario(players = 3) {
        libraries()
        carol.library(bear, bear, bear, bear)
        alice.battlefield(cellar)
        backFaceUp(cellar)
        alice.graveyard(bear, bear)
        advanceTo(TurnStep.DeclareAttackers, turn = 1)
        alice.attacks(cellar)
        exileOne()
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 19
            alice.life shouldBe 21
            alice.exile.size shouldBe 1
        }
        advanceTo(TurnStep.DeclareAttackers, turn = 4)
        alice.attacks(cellar)
        exileOne()
        expect {
            bob.life shouldBe 14 // 2 lost, and 3 combat damage from the first attack (unblocked)
            carol.life shouldBe 17
            alice.life shouldBe 23
            alice.exile.size shouldBe 2
        }
    }

    // CR 603.12, 608.2d: declining the exile loses and gains nothing
    @Test
    fun decliningTheExileDrainsNothing() = scenario {
        libraries()
        alice.battlefield(cellar)
        backFaceUp(cellar)
        alice.graveyard(bear)
        advanceTo(TurnStep.DeclareAttackers, turn = 1)
        alice.attacks(cellar)
        resolveAll()
        answer(Answer.YesNo(false))
        resolveAll()
        expect {
            bob.life shouldBe 20
            alice.life shouldBe 20
            alice.exile.size shouldBe 0
        }
    }

    // CR 603.4 (intervening "if": 13 exactly when it triggers), 118.12 (pay at resolution), 701.27a
    @Test
    fun exactlyThirteenLifeAndThePaymentTransformsThePriest() = scenario {
        libraries()
        alice.life = 13
        alice.battlefield(priest, "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        advanceTo(TurnStep.End)
        resolveAll()
        answer(Answer.YesNo(true))
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        assertEquals(1, face(priest))
        expect { priest.power shouldBe 6 }
    }

    // CR 603.4: 12 life or 14 life, the trigger never goes on the stack
    @Test
    fun anyOtherLifeTotalDoesntTriggerThePriest() {
        for (life in listOf(12, 14)) scenario {
            libraries()
            alice.life = life
            alice.battlefield(priest, "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
            advanceTo(TurnStep.End)
            expect { stack.isEmpty() }
            assertTrue(pending == null || pending !is Decision.May)
            assertEquals(0, face(priest))
        }
    }

    // CR 118.12: declining the payment leaves it as it is
    @Test
    fun notPayingLeavesThePriest() = scenario {
        libraries()
        alice.life = 13
        alice.battlefield(priest, "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        advanceTo(TurnStep.End)
        resolveAll()
        answer(Answer.YesNo(false))
        resolveAll()
        assertEquals(0, face(priest))
    }

    // CR 603.4 (three or more creature tokens at the upkeep), 111.1; CR 613.1f, 613.4b: its tokens lose decayed and are 3/3, the creature card isn't
    // one of them, the opponent's token isn't yours
    @Test
    fun theWorksMakeYourCreatureTokensThreeByThreeWithoutAbilities() = scenario {
        libraries()
        alice.battlefield(maker, bear, "Island", "Island", "Island", "Island")
        alice.hand(raise)
        alice.casts(raise)
        resolveAll()
        expect { "Zombie Token".power shouldBe 2 }
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        answer(Answer.YesNo(true))
        resolveAll()
        assertEquals(1, face(maker))
        expect {
            card("Zombie Token", 0).power shouldBe 3
            card("Zombie Token", 1).power shouldBe 3
            card("Zombie Token", 1).toughness shouldBe 3
            "Zombie Token" lacksKeyword arcanum.api.Keyword.Decayed
            bear.power shouldBe 2
        }
    }

    // CR 603.4: two creature tokens are fewer than three
    @Test
    fun twoTokensDoNotTriggerTheMaker() = scenario {
        libraries()
        alice.battlefield(maker, "Island", "Island")
        alice.hand(zap)
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { stack.isEmpty() }
    }

    // CR 601.2h (the mana spent: three for the first spell, four for the second), 122.1, 608.2c: seven in all removes them and transforms it
    @Test
    fun counterEqualToTheManaSpentThenTransformsAtSeven() = scenario {
        libraries()
        alice.battlefield(egg, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(whisper, surge)
        alice.casts(whisper)
        resolveAll()
        expect { egg.counters(CounterKind.Named("ember")) shouldBe 3 }
        assertEquals(0, face(egg))
        alice.casts(surge)
        resolveAll()
        assertEquals(1, face(egg))
        expect {
            egg.counters(CounterKind.Named("ember")) shouldBe 0
            egg.power shouldBe 4
        }
    }

    // CR 700.4, 120.1: the damage a spell you control deals transforms it; as the back face it puts a flame counter on itself, and the counter
    // pays for exiling the top card, which you may play this turn (CR 118.12 as the counter is removed as a cost)
    @Test
    fun aSpellsDamageTransformsTheChannelerThenFeedsIt() = scenario {
        libraries()
        alice.battlefield(channeler, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(zap, zap)
        alice.library(bear, bear)
        alice.casts(zap, target = bob.id.value)
        resolveAll()
        assertEquals(1, face(channeler))
        expect { channeler.counters(CounterKind.Named("flame")) shouldBe 0 }
        alice.casts(zap, target = bob.id.value)
        resolveAll()
        expect { channeler.counters(CounterKind.Named("flame")) shouldBe 1 }
        alice.activates(channeler)
        resolveAll()
        expect {
            channeler.counters(CounterKind.Named("flame")) shouldBe 0
            alice.exile.size shouldBe 1
        }
    }

    // CR 701.21a (audit: a player sacrifices only a permanent they control): another player's creature isn't offered or accepted
    @Test
    fun theAwakenerSacrificesOnlyYourOwnCreature() = scenario {
        libraries()
        alice.battlefield(awakener, thrallB, "Swamp", "Swamp", "Swamp")
        bob.battlefield(thrallA)
        alice.activates(awakener, choosing = listOf(thrallB))
        resolveAll()
        assertEquals(1, face(awakener))
        expect {
            thrallB.zone shouldBe Zone.Graveyard
            thrallA.zone shouldBe Zone.Battlefield
            awakener.power shouldBe 4
        }
    }

    // CR 701.21a: with no creature of yours but another, the cost can't be paid with the opponent's
    @Test
    fun theAwakenerCantSacrificeAnOpponentsCreature() = scenario {
        libraries()
        alice.battlefield(awakener, "Swamp", "Swamp", "Swamp")
        bob.battlefield(thrallA)
        assertFails { alice.activates(awakener, choosing = listOf(thrallA)) }
    }
}
