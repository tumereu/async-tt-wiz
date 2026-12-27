package arcanum.engine.sets.reaudit2

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.input.Attack
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 34, played: splice (CR 702.47: whatever the targets of the spliced text are called, onto an overloaded
 * spell, its effects in a chosen order and on its own targets), a Ninja whose returned creature attacked nothing any more (CR 508.4a), and epic's copies
 * without what other effects gave the spell (CR 702.50a, 707.2). The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes34ScenariosTest {
    private fun arcane(cost: String) = "\nSplice onto Arcane $cost (As you cast an Arcane spell, you may reveal this card from your hand and pay its splice cost. " +
        "If you do, add this card's effects to that spell.)"

    private val lance = Cards.invent("Ember Lance C34", "{1}{R}", "Instant — Arcane", "Ember Lance C34 deals 3 damage to any target.")
    private val shard = Cards.invent("Frost Shard C34", "{1}{R}", "Instant — Arcane", "Frost Shard C34 deals 2 damage to any target." + arcane("{1}{R}"))
    private val vigor = Cards.invent("Vine Vigor C34", "{G}", "Instant — Arcane", "Target creature gets +2/+2 until end of turn." + arcane("{G}"))
    private val lash = Cards.invent("Tide Lash C34", "{1}{U}", "Instant — Arcane", "Return target creature to its owner's hand." + arcane("{3}{U}"))
    private val calm = Cards.invent("Still Calm C34", "{W}", "Instant — Arcane", "You gain 3 life.")
    private val bear = Cards.invent("Mossy Bear C34", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Grim Ogre C34", "{2}{R}", "Creature — Ogre", "", "3/3")

    private fun Scenario.lands() {
        alice.battlefield(*Array(5) { "Mountain" }, *Array(5) { "Forest" }, *Array(5) { "Island" }, *Array(5) { "Plains" }, *Array(5) { "Swamp" })
        players.forEach { it.library(*Array(6) { "Island" }) }
    }

    /** Alice casts [name] from her hand, each card offered to splice spliced when it is among [splicing], in the order they are named, with [targets] for the targets asked
     * one after another and [mode] for the modes; the cards offered, in the order they were. */
    private fun Scenario.casting(name: String, splicing: List<String>, targets: List<String> = emptyList(), mode: Int? = null, way: CastWay = CastWay(),
                                 divisions: List<List<Int>> = emptyList()): List<String> {
        perform(Input.Cast(alice.id, card(name, owner = alice), way))
        val offered = mutableListOf<String>()
        val left = targets.toMutableList()
        val shares = divisions.toMutableList()
        while (true) when (val d = pending) {
            null -> return offered
            is Decision.May -> {
                val card = d.text.removePrefix("Splice ").removeSuffix(" onto it?")
                offered += card
                answer(Answer.YesNo(card in splicing))
            }
            is Decision.ChooseObjects -> {
                assertTrue(d.orders, "$d")
                answer(Answer.Objects(splicing.map { card(it) }))
            }
            is Decision.Modes -> answer(Answer.Modes(listOf(mode!!)))
            is Decision.Targets -> answer(Answer.Targets(left.removeAt(0).split("+").map { target(it) }))
            is Decision.Divide -> answer(Answer.Division(d.among.zip(shares.removeAt(0)).map { (t, n) -> Share(t, n) }))
            is Decision.ManaPayment -> answer(Answer.ManaPayment(d.suggestion))
            else -> error("Unexpected $d")
        }
    }

    // ---- 1. A spliced card whose targets are called what the spell's are (CR 702.47b, d)

    @Test
    fun aCardWithTheSpellsKindOfTargetIsSplicedWithATargetOfItsOwn() = scenario(players = 3) {
        lands()
        alice.hand(lance, shard)
        assertEquals(listOf(shard), casting(lance, listOf(shard), listOf("bob", "carol")))
        // CR 701.20a: it stays revealed until the spell leaves the Stack
        assertTrue(card(shard) in Host.visible(state, bob.id))
        allPass()
        expect {
            bob.life shouldBe 17
            carol.life shouldBe 18
            alice.hand has shard
        }
        assertFalse(card(shard) in Host.visible(state, bob.id))
    }

    // CR 702.47d, 601.2c: the same target for each instance of "target"; 608.2b: one illegal by then, the other is still dealt its damage
    @Test
    fun theSameTargetMayBeChosenForBothAndOneMayBecomeIllegal() {
        scenario {
            lands()
            alice.hand(lance, shard)
            casting(lance, listOf(shard), listOf("bob", "bob"))
            allPass()
            expect { bob.life shouldBe 15 }
        }
        scenario {
            lands()
            bob.battlefield(bear)
            alice.hand(lance, shard)
            casting(lance, listOf(shard), listOf(bear, "bob"))
            move(bear, arcanum.api.Zone.Exile)
            allPass()
            expect { bob.life shouldBe 18 }
        }
    }

    // CR 702.47a, b: every one of them is offered, whatever was said to the others
    @Test
    fun twoCardsWithTheSameKindOfTargetAreBothOffered() {
        scenario {
            lands()
            alice.battlefield(bear)
            bob.battlefield(ogre)
            alice.hand(calm, vigor, lash)
            assertEquals(listOf(vigor, lash), casting(calm, listOf(vigor, lash), listOf(bear, ogre)))
            allPass()
            expect {
                alice.life shouldBe 23
                bear.power shouldBe 4
                bob.hand has ogre
            }
        }
        scenario {
            lands()
            bob.battlefield(ogre)
            alice.hand(calm, vigor, lash)
            assertEquals(listOf(vigor, lash), casting(calm, listOf(lash), listOf(ogre)))
            allPass()
            expect { bob.hand has ogre }
        }
    }

    // CR 702.47b: not one whose targets can't be chosen
    @Test
    fun aCardWithoutALegalTargetIsntOffered() = scenario {
        lands()
        alice.hand(calm, vigor, shard)
        assertEquals(listOf(shard), casting(calm, emptyList()))
    }

    private val sparks = Cards.invent("Split Sparks C34", "{R}", "Instant — Arcane",
        "Split Sparks C34 deals 3 damage divided as you choose among one, two, or three targets." + arcane("{R}"))

    // CR 601.2d, 702.47d: each text's damage is divided on its own, among the same targets too
    @Test
    fun eachTextDividesItsOwnDamage() = scenario(players = 3) {
        lands()
        alice.hand(sparks, sparks)
        perform(Input.Cast(alice.id, card(sparks, 0)))
        answer(Answer.YesNo(true))
        repeat(2) { answer(Answer.Targets(listOf(target("bob"), target("carol")))) }
        for (shares in listOf(1 to 2, 1 to 2)) answer(Answer.Division(listOf(Share(target("bob"), shares.first), Share(target("carol"), shares.second))))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        allPass()
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 16
        }
    }

    private val barter = Cards.invent("Whispered Barter C34", "{U}", "Instant — Arcane", "You may discard a card. If you do, draw two cards." + arcane("{U}"))

    // CR 702.47c, 608.2c: "if you do" of the spliced text is about its own "you may", not the spell's
    @Test
    fun aSplicedIfYouDoIsAboutItsOwnChoice() = scenario {
        lands()
        alice.hand(barter, barter, bear, ogre)
        perform(Input.Cast(alice.id, card(barter, 0)))
        answer(Answer.YesNo(true))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        allPass()
        answer(Answer.YesNo(true))
        alice.chooses(bear)
        answer(Answer.YesNo(false))
        assertNull(pending)
        expect { alice.hand.names.filterNotNull().sorted() shouldBe listOf(barter, ogre, "Island", "Island").sorted() }
    }

    // ---- 2. Onto an overloaded spell (CR 702.47a, 702.96)

    private val gale = Cards.invent("Scouring Gale C34", "{U}", "Instant", "Tap target creature you don't control.\n" +
        "Overload {2}{U} (You may cast this spell for its overload cost. If you do, change \"target\" in its text to \"each.\")")
    private val muse = Cards.invent("Drowsy Muse C34", "{1}{U}", "Instant", "Draw a card.\nSplice onto instant or sorcery {2}{U} (As you cast an instant or sorcery spell, " +
        "you may reveal this card from your hand and pay its splice cost. If you do, add this card's effects to that spell.)")

    @Test
    fun aCardIsSplicedOntoAnOverloadedSpell() = scenario(players = 3) {
        lands()
        bob.battlefield(bear)
        carol.battlefield(ogre)
        alice.hand(gale, muse)
        val overload = arcanum.engine.Engine.options(state, alice.id).filterIsInstance<Input.Cast>().first { it.card == card(gale) && it.way.alternative != null }.way
        assertEquals(listOf(muse), casting(gale, listOf(muse), way = overload))
        allPass()
        expect {
            bear.tapped shouldBe true
            ogre.tapped shouldBe true
            alice.hand.names.filterNotNull().sorted() shouldBe listOf(muse, "Island")
        }
        assertEquals(6, state.battlefield.count { state.objOrThrow(it).tapped && nameOf(state.objOrThrow(it)) !in setOf(bear, ogre) })
    }

    // ---- 3. The order of the spliced effects (CR 702.47b)

    private val rite = Cards.invent("Ember Rite C34", "{1}{R}", "Instant — Arcane", "Add {R}{R}{R}.")
    private val breach = Cards.invent("Breach Gate C34", "{R}", "Instant — Arcane",
        "You may put a creature card from your hand onto the battlefield. That creature gains haste. Sacrifice that creature at the beginning of the next end step." + arcane("{2}{R}{R}"))
    private val recall = Cards.invent("Grave Recall C34", "{B}", "Instant — Arcane", "Return target creature card from your graveyard to your hand." + arcane("{1}{B}"))

    @Test
    fun theirControllerChoosesTheOrderOfTheSplicedEffects() = listOf(true, false).forEach { recallFirst ->
        scenario {
            lands()
            alice.graveyard(ogre)
            alice.hand(rite, breach, recall)
            casting(rite, if (recallFirst) listOf(recall, breach) else listOf(breach, recall), listOf(ogre))
            allPass()
            playOut(ogre)
            expect { if (recallFirst) alice.battlefield has ogre else alice.hand has ogre }
        }
    }

    // ---- 4. Onto a modal spell (CR 702.47d, 700.2d)

    private val charm = Cards.invent("Twinfold Charm C34", "{1}{R}", "Instant — Arcane", "Choose one —\n• Twinfold Charm C34 deals 2 damage to target creature.\n• Destroy target artifact.")

    @Test
    fun aSplicedEffectActsOnItsOwnTargetNotTheModes() = scenario {
        lands()
        alice.battlefield(bear)
        bob.battlefield(ogre)
        alice.hand(charm, vigor)
        casting(charm, listOf(vigor), listOf(bear, ogre).reversed(), mode = 0)
        allPass()
        expect {
            ogre.power shouldBe 3
            bear.power shouldBe 4
        }
        assertEquals(2, state.objOrThrow(card(ogre)).damage)
    }

    private val tonic = Cards.invent("Twofold Tonic C34", "{G}", "Sorcery",
        "Choose two. You may choose the same mode more than once.\n• Put a +1/+1 counter on up to one target creature.\n• You gain 2 life.")

    // CR 700.2d: a mode chosen again without a target does nothing to the target it had the first time
    @Test
    fun aModeChosenAgainWithoutATargetDoesNothing() = scenario {
        lands()
        alice.battlefield(bear)
        alice.hand(tonic)
        perform(Input.Cast(alice.id, card(tonic)))
        answer(Answer.Modes(listOf(0, 0)))
        answer(Answer.Targets(listOf(target(bear))))
        answer(Answer.Targets(emptyList()))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        allPass()
        expect { bear.power shouldBe 3 }
    }

    // ---- 5. Put onto the battlefield attacking what can't be attacked any more (CR 702.49c, 508.4a)

    private val ninja = Cards.invent("Shadowpaw Ninja C34", "{2}{U}", "Creature — Cat Ninja",
        "Ninjutsu {1}{U} ({1}{U}, Return an unblocked attacker you control to hand: Put this card onto the battlefield from your hand tapped and attacking.)", "2/2")
    private val fencer = Cards.invent("Quick Fencer C34", "{1}{W}", "Creature — Human Soldier", "First strike", "3/2")
    private val sage = Cards.invent("Vara of the Mists C34", "{2}{U}", "Legendary Planeswalker — Vara", "[+1]: You gain 1 life.", loyalty = "3")

    /** Alice's [fencer] and [bear] attack [target], her [ogre] Carol; nobody blocks. */
    private fun Scenario.unblockedAttack(target: TargetRef) {
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(fencer), target), Attack(card(bear), target), Attack(card(ogre), TargetRef.Player(carol.id)))))
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) declareNone()
    }

    private fun Scenario.ninjaFor(returned: String) {
        perform(Input.Activate(alice.id, card(ninja), arcanum.engine.Engine.options(state, alice.id).filterIsInstance<Input.Activate>().first { it.source == card(ninja) }.ability))
        while (pending != null) when (val d = pending) {
            is Decision.ChooseObjects -> answer(Answer.Objects(listOf(card(returned))))
            is Decision.ManaPayment -> answer(Answer.ManaPayment(d.suggestion))
            else -> error("Unexpected $d")
        }
    }

    private fun Scenario.attackers() = state.combat?.attackers.orEmpty().map { it.id }

    @Test
    fun aNinjaDoesntAttackAPlaneswalkerThatIsGone() = scenario(players = 3) {
        lands()
        alice.battlefield(fencer, bear, ogre)
        alice.hand(ninja)
        bob.battlefield(sage, counters = listOf(CounterKind.Loyalty to 3))
        unblockedAttack(target(sage))
        // The first-strike damage destroys it
        advanceTo(TurnStep.CombatDamage)
        expect { bob.graveyard has sage }
        ninjaFor(bear)
        // CR 702.49b, 701.20a: revealed while the ability is on the Stack
        assertTrue(card(ninja) in Host.visible(state, bob.id))
        resolve()
        expect {
            alice.battlefield has ninja
            ninja.tapped shouldBe true
        }
        assertFalse(card(ninja) in attackers())
        assertEquals(setOf(card(fencer), card(ogre)), attackers().toSet())
    }

    @Test
    fun aNinjaDoesntAttackAPlayerWhoLeft() = scenario(players = 3) {
        lands()
        alice.battlefield(fencer, bear, ogre)
        alice.hand(ninja)
        unblockedAttack(TargetRef.Player(bob.id))
        ninjaFor(bear)
        perform(Input.Concede(bob.id))
        resolve()
        expect { alice.battlefield has ninja }
        assertFalse(card(ninja) in attackers())
    }

    // CR 702.49c, still: what the returned creature attacks, when that is still there
    @Test
    fun aNinjaAttacksWhatTheReturnedCreatureDid() = scenario(players = 3) {
        lands()
        alice.battlefield(fencer, bear, ogre)
        alice.hand(ninja)
        bob.battlefield(sage, counters = listOf(CounterKind.Loyalty to 3))
        unblockedAttack(target(sage))
        ninjaFor(ogre)
        resolve()
        assertEquals(TargetRef.Player(carol.id), state.combat!!.attackers.single { it.id == card(ninja) }.target)
    }

    // ---- 7. One object pays for one mana (CR 702.51a, 702.126a)

    private val clockwork = Cards.invent("Clockwork Muse C34", "{2}{U}", "Enchantment", "Noncreature spells you cast have improvise. (Your artifacts can help cast those spells. " +
        "Each artifact you tap after you're done activating mana abilities pays for {1}.)")
    private val gnat = Cards.invent("Brass Gnat C34", "{1}", "Artifact Creature — Insect", "", "0/1")
    private val blaze = Cards.invent("Rally Blaze C34", "{2}{R}{R}", "Instant", "Convoke (Your creatures can help cast this spell. Each creature you tap while casting this spell " +
        "pays for {1} or one mana of that creature's color.)\nRally Blaze C34 deals 4 damage to any target.")

    @Test
    fun anArtifactCreaturePaysForOneManaByConvokeOrImprovise() = listOf(2, 3).forEach { mountains ->
        scenario {
            alice.battlefield(clockwork, gnat, *Array(mountains) { "Mountain" })
            alice.hand(blaze)
            assertEquals(mountains == 3, runCatching { alice.casts(blaze, target = "bob") }.isSuccess && pending == null && card(blaze) in state.stack, "$mountains Mountains")
        }
    }

    // ---- 8. Epic's copy has the spell's own colours (CR 702.50a, 707.2, 707.10)

    private val servant = Cards.invent("Hue Servant C34", "{2}", "Artifact Creature — Scarecrow",
        "As this creature enters, choose a color.\nAll cards that aren't on the battlefield, spells, and permanents are the chosen color in addition to their other colors.", "1/3")
    private val bloom = Cards.invent("Endless Bloom C34", "{3}{G}{G}", "Sorcery", "Create a 1/1 green Saproling creature token.\n" +
        "Epic (For the rest of the game, you can't cast spells. At the beginning of each of your upkeeps, copy this spell except for its epic ability.)")

    @Test
    fun anEpicCopyIsntTheColorAnotherEffectGaveTheSpell() = listOf(true, false).forEach { servantLeaves ->
        scenario {
            lands()
            alice.hand(servant, bloom)
            alice.castsWithoutCosts(servant)
            allPass()
            assertIs<Decision.ChooseColor>(pending)
            alice.answers(Answer.ColorChoice(Color.Blue))
            alice.castsWithoutCosts(bloom)
            allPass()
            if (servantLeaves) move(servant, arcanum.api.Zone.Graveyard)
            advanceTo(TurnStep.Upkeep, turn = 3)
            allPass()
            val copy = state.stack.single()
            assertEquals(if (servantLeaves) setOf(Color.Green) else setOf(Color.Green, Color.Blue), view()[copy]!!.characteristics!!.colors.toSet())
            allPass()
            assertEquals(2, state.battlefield.count { nameOf(state.objOrThrow(it)) .orEmpty().startsWith("Saproling") })
        }
    }
}
