package arcanum.engine.sets.grn

import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** GRN sweep, played: siblings of the set's engine and parser fixes, each with an invented card: "it" in a trigger on several kinds of
 * events (entering, dying, attacking, turned face up), and a creature type chosen as an ability is activated or kept by a copy of the spell. */
class GrnSweepScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val inquiry = Cards.invent("Case of the Quillmark Ledger", "{1}{W}", "Enchantment",
        "Whenever a Detective you control enters or is turned face up, put a +1/+1 counter on it.")
    private val sleuth = Cards.invent("Quillmark Sleuth", "{2}{W}", "Creature — Human Detective",
        "Disguise {W} (You may cast this card face down for {3} as a 2/2 creature with ward {2}. Turn it face up any time for its disguise cost.)", "2/2")
    private val constable = Cards.invent("Quillmark Constable", "{1}{W}", "Creature — Human Detective", "", "2/2")
    private val standard = Cards.invent("Rallying Pack Standard", "{2}{G}", "Enchantment",
        "Whenever another creature you control enters or attacks, put a +1/+1 counter on it.")
    private val ledger = Cards.invent("Kinlight Ledger", "{1}{G}", "Enchantment",
        "Whenever another creature you control enters or dies, you gain life equal to its power.")
    private val cub = Cards.invent("Bramblewood Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val snuff = Cards.invent("Quiet Snuffing", "{B}", "Instant", "Destroy target creature.")
    private val bell = Cards.invent("Ossuary Kin-Bell", "{2}", "Artifact",
        "{1}, {T}: Return target creature card of the creature type of your choice from your graveyard to your hand.")
    private val undertow = Cards.invent("Kinward Undertow", "{1}{U}", "Instant", "Return target creature of the creature type of your choice to its owner's hand.")
    private val echo = Cards.invent("Mirrorwake Echo", "{U}{U}", "Instant", "Copy target instant or sorcery spell. You may choose new targets for the copy.")
    private val elder = Cards.invent("Thornveil Elf Elder", "{1}{G}", "Creature — Elf Druid", "", "1/2")
    private val tracker = Cards.invent("Thornveil Elf Tracker", "{G}", "Creature — Elf Scout", "", "1/1")
    private val sapper = Cards.invent("Cinderpit Goblin Sapper", "{R}", "Creature — Goblin", "", "1/1")
    private val lens = Cards.invent("Watchglass Lens", "{1}{U}", "Enchantment", "You may look at an additional two cards each time you surveil.")
    private val peek = Cards.invent("Murkglass Peek", "{U}", "Instant", "Surveil 1.")

    /** [name], face down on alice's battlefield, turned face up for its disguise cost (CR 702.168d, 116.2b). */
    private fun Scenario.turnUp(name: String) {
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().single { it.source == card(name) })
        while (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
    }

    // CR 708.8, 702.168d: turning a Detective face up isn't entering, and makes no new object (CR 603.2): the trigger's "it" is that Detective,
    // which gets the counter (Case of the Pilfered Proof's wording)
    @Test
    fun detectiveTurnedFaceUpGetsTheCounter() = scenario {
        alice.battlefield("Plains", inquiry)
        alice.battlefield(sleuth, faceDown = true)
        turnUp(sleuth)
        resolveAll()
        expect {
            sleuth.counters(p1p1) shouldBe 1
            sleuth.power shouldBe 3
        }
    }

    // CR 603.6a: the other event of the same trigger: a Detective entering is the new permanent the event tests, and gets the counter
    @Test
    fun detectiveEnteringGetsTheCounter() = scenario {
        alice.battlefield("Plains", "Plains", inquiry)
        alice.hand(constable)
        alice.casts(constable)
        resolveAll()
        expect {
            constable.counters(p1p1) shouldBe 1
            constable.power shouldBe 3
        }
    }

    // CR 603.2, 508.1m: attacking makes no new object either: "it" is the creature that entered or the one that attacked (an "after" object,
    // which only the entering has, would name nothing as the creature attacks)
    @Test
    fun anotherCreatureAttackingGetsTheCounter() = scenario {
        alice.battlefield(standard, cub)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cub)
        resolveAll()
        expect {
            cub.counters(p1p1) shouldBe 1
            cub.power shouldBe 3
        }
    }

    // CR 603.10a, 608.2h: a creature that died is "it" as it last existed on the battlefield, with its two +1/+1 counters: 4 life, not the
    // 2 of the card in the graveyard (CR 603.6a: one entering would be the new permanent)
    @Test
    fun diesGainsTheCreaturesLastPower() = scenario {
        alice.battlefield("Swamp", ledger)
        alice.battlefield(cub, counters = listOf(p1p1 to 2))
        alice.hand(snuff)
        alice.casts(snuff, target = cub)
        resolveAll()
        expect {
            alice.graveyard has cub
            alice.life shouldBe 24
        }
    }

    // CR 614.1a, 701.25a, 102.2: "each time you surveil" is alice's surveils only: bob's surveil 1 looks at one card, and nobody is asked
    // whether to look at more (the replacement applies to its controller's surveils, grn chunk 04's Enhanced Surveillance wording)
    @Test
    fun lensDoesntChangeAnOpponentsSurveil() = scenario(players = 3) {
        alice.battlefield(lens)
        bob.hand(peek)
        bob.library(cub, elder, tracker)
        alice.passes()
        bob.castsWithoutCosts(peek)
        resolveAll()
        val looked = decision<Decision.ChooseObjects>()
        assertEquals(bob.id, looked.player)
        assertEquals(listOf(card(cub)), looked.options)
    }

    // CR 602.2b, 601.2c: the creature type is chosen as the ability is activated, before its target, which must be of that type: the Elf
    // card is offered, the Goblin card isn't
    @Test
    fun bellChoosesTheTypeBeforeItsTarget() = scenario {
        alice.battlefield("Swamp", bell)
        alice.graveyard(elder, sapper)
        // CR 602.2b, 601.2c: activatable, its target's type not chosen yet
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().any { it.source == card(bell) })
        alice.activates(bell)
        answer(Answer.SubtypeChoice(Subtype("Elf")))
        assertEquals(listOf(TargetRef.Object(card(elder))), decision<Decision.Targets>().options)
        answer(Answer.Targets(listOf(TargetRef.Object(card(elder)))))
        while (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        resolveAll()
        expect {
            alice.hand has elder
            alice.graveyard has sapper
        }
    }

    // CR 707.10: a copy copies the choices made as the spell was cast, the creature type too; CR 707.10c: its new target must be legal, so of
    // that type: the Elves of bob and carol are offered, bob's Goblin isn't; both Elves return (CR 608.2b)
    @Test
    fun copyKeepsTheTypeChosenForTheSpell() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island")
        bob.battlefield(elder, sapper)
        carol.battlefield(tracker)
        alice.hand(undertow, echo)
        // CR 601.2c: castable with a single target of a type not chosen yet
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().any { it.card == card(undertow) })
        alice.casts(undertow)
        answer(Answer.SubtypeChoice(Subtype("Elf")))
        answer(Answer.Targets(listOf(TargetRef.Object(card(elder)))))
        while (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        alice.casts(echo, target = undertow)
        resolveAll()
        answer(Answer.YesNo(true))
        assertEquals(setOf(TargetRef.Object(card(elder)), TargetRef.Object(card(tracker))), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(TargetRef.Object(card(tracker)))))
        resolveAll()
        expect {
            bob.hand has elder
            carol.hand has tracker
            bob.battlefield has sapper
        }
    }
}
