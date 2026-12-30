package arcanum.engine.sets.jou

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.PrintedNumber
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.CastScreen
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.modes
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** JOU chunk 05a: targets that depend on each other are chosen together (CR 601.2c, 603.3d, 700.2a, b): Latch-Quick Swapper's trade, and several slots, modes and spells
 * in general. */
class JouChunk05aTargetsTogetherScenariosTest {
    private val swap = "xchange control of target nonland permanent you control and target permanent an opponent controls that shares a card type with it."
    private val swapper = Cards.invent("Latch-Quick Swapper", "{2}{U}", "Creature — Human Rogue",
        "Inspired — Whenever this creature becomes untapped, you may e$swap", "2/3")
    private val bargain = Cards.invent("Mirrored Bargain", "{U}", "Sorcery", "E$swap")
    private val broker = Cards.invent("Two-Way Broker", "{1}{U}", "Creature — Human Rogue", "When this creature enters, choose one —\n• E$swap\n• You gain 2 life.", "1/1")
    private val duels = Cards.invent("Pit of Paired Duels", "{U}", "Sorcery", "Choose one —\n• E$swap\n• You gain 2 life.")
    private val urn = Cards.invent("Rivermouth Urn", "{1}", "Artifact", "")
    private val orchard = Cards.invent("Orchard of Far Edges", null, "Artifact Land", "{T}: Add {G}.")
    private val bell = Cards.invent("Quiet Shrinebell", "{1}{W}", "Enchantment", "")

    private val permanent = ObjectFilter.Category(ObjectCategory.Permanent)
    private val yours = ObjectFilter.And(listOf(permanent, ObjectFilter.ControlledBy(PlayerFilter.You)))
    private fun theirsLike(slot: String) = ObjectFilter.And(listOf(permanent, ObjectFilter.ControlledBy(PlayerFilter.Opponent),
        ObjectFilter.Shares(SharedQuality.CardType, Objects.Target(slot))))
    private fun slot(name: String, filter: ObjectFilter, min: Int = 1, max: Int = 1, distinctFrom: List<String> = emptyList()) =
        TargetSlot(name, TargetKind.Objects(filter), min = Value.Fixed(min), max = Value.Fixed(max), distinctFrom = distinctFrom)

    /** A creature that taps the targets of [slots] as it enters. */
    private fun tapper(name: String, vararg slots: TargetSlot) = Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(
        name, ManaCost.parse("{W}"), types = listOf(CardType.Creature), power = PrintedNumber.Fixed(1), toughness = PrintedNumber.Fixed(1),
        abilities = listOf(Ability.Triggered(Trigger.On(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield)),
            Instructions(targets = slots.toList(), steps = slots.map { Step.Do(Effect.Tap(Objects.Target(it.name))) }))),
    ))))
    private val pairTapper = tapper("Doombell Duelist", slot("mine", yours, max = 2), slot("theirs", theirsLike("mine")))
    private val chainTapper = tapper("Kindred Whisperer", slot("mine", yours), slot("theirs", theirsLike("mine")),
        slot("other", theirsLike("theirs"), distinctFrom = listOf("theirs")))
    private val eitherTapper = tapper("Lanternwick Fox", slot("first", ObjectFilter.Type(CardType.Artifact)),
        slot("another", ObjectFilter.And(listOf(ObjectFilter.Type(CardType.Artifact), ObjectFilter.ControlledBy(PlayerFilter.You))), distinctFrom = listOf("first")))
    private val optionalTapper = tapper("Votive Bronze Ox", slot("mine", yours, min = 0), slot("theirs", theirsLike("mine")))

    private fun Scenario.offered(): List<String> = decision<Decision.Targets>().options.map { nameOf(state.objOrThrow((it as TargetRef.Object).id))!! }.sorted()
    /** The Swapper untaps in Alice's third-turn untap step; its trigger is put on the Stack in her upkeep (CR 502.4, 603.3). */
    private fun Scenario.untaps() {
        listOf(alice, bob).forEach { it.library("Island", "Island", "Island") }
        turn(number = 2, active = if (players.size > 2) carol else bob, step = TurnStep.End)
        var guard = 40
        while (pending == null && state.turn.step != TurnStep.Upkeep && guard-- > 0) passPriority()
    }

    // CR 601.2c, 603.3d: only what shares a type with some opponent's permanent is offered; the second target is any one opponent's, a land too; 701.12a, 611.2a: they
    // trade for good
    @Test
    fun theSwapperTradesLikeForLike() = scenario(players = 3) {
        alice.battlefield(swapper, tapped = true)
        alice.battlefield(urn, bell, "Island")
        bob.battlefield(orchard, "Forest")
        carol.battlefield(Plain.ogre)
        untaps()
        assertEquals(listOf(swapper, urn), offered())
        targets(urn)
        assertNull(pending, "the artifact land is the only artifact an opponent controls")
        resolveAll()
        may(true)
        resolveAll()
        advanceTo(TurnStep.PostcombatMain)
        expect {
            orchard.controller shouldBe alice.id
            urn.controller shouldBe bob.id
            Plain.ogre.controller shouldBe carol.id
        }
    }

    // CR 603.3d: no pair of legal targets: the ability is removed without asking for the first of them
    @Test
    fun nothingIsAskedWhenNoTwoShareAType() = scenario(players = 3) {
        alice.battlefield(swapper, tapped = true)
        alice.battlefield(urn)
        bob.battlefield(bell, "Forest")
        carol.battlefield("Swamp")
        untaps()
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
    }

    // CR 608.2b, 701.12a: a target that no longer shares a type, or is gone, is illegal and nothing is exchanged; 608.2d: nor when declined
    @Test
    fun noTradeWhenATargetIsGoneOrTheOfferDeclined() {
        for (gone in listOf(true, false)) scenario {
            alice.battlefield(swapper, tapped = true)
            alice.battlefield(urn)
            bob.battlefield(orchard)
            untaps()
            assertNull(pending)
            if (gone) move(urn, Zone.Graveyard)
            resolveAll()
            if (!gone || pending != null) may(gone)
            resolveAll()
            expect { orchard.controller shouldBe bob.id }
        }
    }

    // CR 601.2c: for a spell, what the screen lets be picked; the engine refuses a target that leaves none for the other. The first candidate has one partner, taken unasked
    @Test
    fun aSpellsDeadEndTargetsCantBePicked() = scenario {
        alice.battlefield(Plain.bear, urn, bell, "Island")
        alice.hand(bargain)
        bob.battlefield(Plain.ogre, "Forest")
        alice.casts(bargain)
        val picks = CastScreen.selection(state, emptyList()).candidates
        assertEquals(listOf(target(Plain.bear)), picks)
        assertFailsWith<IllegalArgumentException> { targets(bell) }
        targets(Plain.bear)
        targetsIfAsked(Plain.ogre)
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        assertNull(pending)
        resolveAll()
        assertNull(pending)
        expect { Plain.ogre.controller shouldBe alice.id }
    }

    // CR 700.2b: a triggered ability's mode whose targets can be chosen together is available, one whose can't isn't
    @Test
    fun aModeIsJudgedByItsTargetsTogether() {
        for (partner in listOf(true, false)) scenario {
            alice.battlefield(urn, "Island", "Island")
            alice.hand(broker)
            bob.battlefield(if (partner) orchard else bell)
            alice.casts(broker)
            allPass()
            assertEquals(listOf(partner, true), decision<Decision.Modes>().options.map { it.available })
            modes(if (partner) 0 else 1)
            resolveAll()
            expect {
                urn.controller shouldBe if (partner) bob.id else alice.id
                alice.life shouldBe if (partner) 20 else 22
            }
        }
    }

    // CR 700.2a: a spell's mode too
    @Test
    fun aSpellsModeIsJudgedByItsTargetsTogether() {
        for (partner in listOf(true, false)) scenario {
            alice.battlefield(urn, "Island")
            alice.hand(duels)
            bob.battlefield(if (partner) orchard else bell)
            alice.casts(duels)
            assertEquals(listOf(partner, true), decision<Decision.Modes>().options.map { it.available })
        }
    }

    // CR 601.2c: of up to two targets, one that leaves nothing for the next slot alone may be chosen with one that does, not by itself
    @Test
    fun aTargetIsOfferedWhereAnotherBesideItLeavesEnough() = scenario {
        alice.battlefield(urn, bell, "Plains")
        alice.hand(pairTapper)
        bob.battlefield(orchard)
        alice.casts(pairTapper)
        allPass()
        assertEquals(listOf("Plains", pairTapper, bell, urn).sorted(), offered())
        assertFailsWith<IllegalArgumentException> { targets(bell) }
        targets(bell, urn)
        allPass()
        expect {
            bell.tapped shouldBe true
            urn.tapped shouldBe true
            orchard.tapped shouldBe true
        }
    }

    // CR 601.2c, 115.3: three slots, each about the one before: only what leads to the end is offered, at each step
    @Test
    fun aChainOfTargetsIsFollowedToItsEnd() = scenario(players = 3) {
        alice.battlefield(urn, bell, "Plains")
        alice.hand(chainTapper)
        // bell - Fast of Bob's is a dead end (no second enchantment); urn - Golem - Ogre, urn - Idol - Golem, whisperer - Ogre - Golem, whisperer - Golem - Idol go on
        bob.battlefield(Plain.charm, Plain.ogre)
        carol.battlefield(Plain.golem, Plain.idol)
        alice.casts(chainTapper)
        allPass()
        assertEquals(listOf(chainTapper, urn).sorted(), offered())
        targets(urn)
        assertEquals(listOf(Plain.golem, Plain.idol).sorted(), offered())
        targets(Plain.idol)
        allPass()
        expect {
            Plain.golem.tapped shouldBe true
            Plain.ogre.tapped shouldBe false
            Plain.charm.tapped shouldBe false
        }
    }

    // CR 115.3, 601.2c: "another target artifact you control": your only one is left for it
    @Test
    fun theOnlyOneLeftForAnotherTargetIsntOffered() = scenario {
        alice.battlefield(urn, "Plains")
        alice.hand(eitherTapper)
        bob.battlefield(Plain.idol, orchard)
        alice.casts(eitherTapper)
        allPass()
        assertEquals(listOf(Plain.idol, orchard).sorted(), offered())
        targets(Plain.idol)
        allPass()
        expect {
            Plain.idol.tapped shouldBe true
            urn.tapped shouldBe true
        }
    }

    // CR 601.2c: "up to one target" can't be none where the next target must share a type with it
    @Test
    fun upToOneTargetIsNeededWhereTheNextIsAboutIt() = scenario {
        alice.battlefield(urn, bell, "Plains")
        alice.hand(optionalTapper)
        bob.battlefield(orchard, Plain.charm)
        alice.casts(optionalTapper)
        allPass()
        assertEquals(1, decision<Decision.Targets>().min)
        assertFailsWith<IllegalArgumentException> { targets() }
        targets(bell)
        allPass()
        expect { Plain.charm.tapped shouldBe true }
    }
}
