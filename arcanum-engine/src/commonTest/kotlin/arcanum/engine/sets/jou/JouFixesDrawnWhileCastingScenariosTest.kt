package arcanum.engine.sets.jou

import arcanum.api.Ability
import arcanum.api.Effect
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.change.Meaning
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.CardId
import arcanum.engine.state.ObjectId
import arcanum.engine.sets.ogw.castable
import arcanum.api.Zone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** JOU fixes: cards drawn while a spell is being cast or an ability activated (CR 121.8): face down in the hand, seen by nobody and without characteristics, until it is
 * cast or activated; what reveals them as they are drawn (miracle, "you may reveal the first card you draw", "reveal the first card you draw") happens only then, when the
 * spell can't be taken back any more. Here a triggered mana ability draws (CR 605.1b); a mana ability that has resolved on its own showed its card at once. */
class JouFixesDrawnWhileCastingScenariosTest {
    /** "Whenever you tap a Swamp for mana, add an additional {B} and [players] draw a card": made from the wording that gains 1 life. */
    private fun drawing(name: String, players: Players = Players.You, does: Effect = Effect.Draw(players, Value.Fixed(1))): String {
        val read = Cards.definition(Cards.invent("$name Pattern", "{2}", "Enchantment", "Whenever you tap a Swamp for mana, add an additional {B} and you gain 1 life."))
        val draw = Step.Do(does)
        return Cards.define(name, read.copy(faces = read.faces.map { f -> f.copy(name = name, abilities = f.abilities.map { a ->
            (a as Ability.Triggered).copy(text = null, instructions = a.instructions.copy(steps = a.instructions.steps.map { if ((it as? Step.Do)?.effect is Effect.GainLife) draw else it }
                .also { check(draw in it) { "No life gained by $a" } })) }) }))
    }
    private val mire = drawing("Whispering Mire Rite")
    private val sharedMire = drawing("Shared Mire Rite", Players.Each(PlayerFilter.Any))
    private val millingMire = drawing("Milling Mire Rite", does = Effect.Mill(Players.You, Value.Fixed(1)))
    private val dirge = Cards.invent("Mire Dirge", "{B}{B}", "Sorcery", "You gain 2 life.")
    private val epiphany = Cards.invent("Mire Epiphany", "{4}{U}", "Sorcery", "You gain 5 life.\nMiracle {0}")
    private val idol = Cards.invent("Tidemark Idol", "{1}", "Artifact", "{1}: You gain 1 life.")
    private val adept = Cards.invent("Mirewater Adept", "{1}{U}", "Creature — Human Wizard",
        "You may reveal the first card you draw each turn as you draw it. Whenever you reveal a creature card this way, you gain 2 life.", "1/1")
    private val herald = Cards.invent("Mirewater Herald", "{1}{U}", "Creature — Human Wizard",
        "Reveal the first card you draw on each of your turns. Whenever you reveal a creature card this way, you gain 2 life.", "1/1")
    private val offering = Cards.invent("Mire Offering", "{B}", "Sorcery", "As an additional cost to cast this spell, sacrifice a creature.\nYou gain 4 life.")
    private val gambler = Cards.invent("Mire Gambler", "{1}", "Artifact", "{1}, Discard a card at random: You gain 1 life.")
    private val prism = Cards.invent("Mire Prism", "{1}", "Artifact", "{1}, {T}: Add {U}{U}.")
    private val landEater = Cards.invent("Mire Land-Eater", "{1}", "Artifact", "Discard a land card: Add {R}.")
    private val eater = Cards.invent("Mire Card-Eater", "{1}", "Artifact", "Discard a card: Add {R}.")
    private val emberRite = Cards.invent("Ember Mire Chant", "{B}{B}{R}", "Sorcery", "You gain 3 life.")
    private val rant = Cards.invent("Mire Rant", "{5}{B}", "Instant", "You gain 6 life.\nMadness {B}")
    private val bargain = Cards.invent("Mire Bargain", "{1}{B}", "Instant", "As an additional cost to cast this spell, discard a card.\nYou gain 2 life.")
    private val bauble = Cards.invent("Mire Bauble", "{0}", "Artifact", "{T}, Sacrifice this artifact: Add one mana of any color.")
    private val stitched = Cards.invent("Mire Stitchling", "{1}{B}", "Creature — Zombie", "As an additional cost to cast this spell, exile a creature card from your graveyard.", "3/3")
    private val delver = Cards.invent("Mire Delver", "{1}{B}", "Sorcery", "As an additional cost to cast this spell, exile a card from your graveyard.\nYou gain 3 life.")
    private val purge = Cards.invent("Mire Purge", "{1}", "Artifact", "{0}: Discard a card.")

    private fun castAt(changes: List<Change>) = changes.indexOfFirst { it is Change.StackItemAdded && (Meaning.Cast in it.meanings || Meaning.Activated in it.meanings) }
    private fun revealedAt(changes: List<Change>, card: CardId) = changes.indexOfFirst { c ->
        ((c as? Change.Happened)?.event as? GameEvent.Revealed)?.ids.orEmpty().any { (it as? ObjectId.Card)?.card == card } }
    private fun Scenario.top(player: ScenarioPlayer = alice): CardId = (state.player(player.id).library.first() as ObjectId.Card).card
    private fun Scenario.inHand(card: CardId, player: ScenarioPlayer = alice): ObjectId = state.player(player.id).hand.first { (it as ObjectId.Card).card == card }

    /** What each player sees of [card] after every change of [move], begun on the state as it is now, as (who sees it, whether the spell or ability is cast by then). */
    private fun Scenario.sights(card: CardId, move: () -> Unit): List<Pair<List<String>, Boolean>> {
        val replay = state.deepCopy()
        val from = applied.size
        move()
        var cast = false
        return applied.drop(from).map { c ->
            replay.apply(c)
            if (castAt(listOf(c)) == 0) cast = true
            players.filter { p -> Host.visible(replay, p.id).any { (it as? ObjectId.Card)?.card == card } }.map { it.id.value } to cast
        }
    }

    // CR 121.8, 601.2i: in the hand and face down until the spell becomes cast, then its owner's alone to see
    @Test
    fun aCardDrawnWhileCastingIsSeenOnlyOnceTheSpellIsCast() = scenario(players = 3) {
        alice.battlefield(mire, "Swamp")
        alice.hand(dirge)
        alice.library(Plain.bear, "Island")
        val bear = top()
        val seen = sights(bear) { alice.casts(dirge) }
        assertTrue(seen.none { (who, cast) -> who.isNotEmpty() && !cast }, "$seen")
        assertEquals(listOf("alice"), seen.last().first)
        val drawn = applied.filterIsInstance<Change.ZoneChange>().flatMap { it.moves }.single { Meaning.Drew in it.meanings }
        assertTrue(drawn.after.faceDown)
        assertNull(pending)
        expect {
            alice.hand.names shouldBe listOf(Plain.bear)
            stack.names shouldBe listOf(dirge)
        }
        assertFalse(state.objOrThrow(inHand(bear)).faceDown)
        resolveAll()
        expect { alice.life shouldBe 22 }
    }

    // CR 121.8, 702.94a: the miracle card is offered once the spell is cast, which can't be taken back then; its trigger is put on the Stack above the spell
    @Test
    fun miracleWaitsUntilTheSpellIsCast() {
        for (yes in listOf(true, false)) scenario {
            alice.battlefield(mire, "Swamp")
            alice.hand(dirge)
            alice.library(epiphany, "Island")
            val drawn = top()
            alice.casts(dirge)
            assertEquals(inHand(drawn), decision<Decision.May>().source)
            expect { stack.names shouldBe listOf(dirge) }
            assertEquals(listOf(true, false), listOf(alice, bob).map { inHand(drawn) in Host.visible(state, it.id) })
            assertFalse(Input.Cancel(alice.id) in Engine.options(state, alice.id))
            assertFailsWith<IllegalArgumentException> { perform(Input.Cancel(alice.id)) }
            may(yes)
            assertEquals(yes, inHand(drawn) in Host.visible(state, bob.id))
            expect { stack.size shouldBe if (yes) 2 else 1 }
            if (yes) {
                assertTrue(castAt(applied) < revealedAt(applied, drawn))
                allPass()
                may(true)
                resolveAll()
            } else resolveAll()
            assertNull(pending)
            expect { alice.life shouldBe if (yes) 27 else 22 }
        }
    }

    // CR 121.8: "the same is true with relation to another ability being activated"; 701.20a: a reveal that is mandatory waits too
    @Test
    fun aMandatoryRevealWaitsUntilTheAbilityIsActivated() = scenario {
        alice.battlefield(mire, "Swamp", idol, herald)
        alice.library(Plain.bear, "Island")
        val drawn = top()
        val seen = sights(drawn) { alice.activates(idol) }
        assertTrue(seen.none { (who, cast) -> who.isNotEmpty() && !cast }, "$seen")
        assertTrue(castAt(applied) < revealedAt(applied, drawn))
        assertEquals(listOf("alice", "bob"), seen.last().first)
        assertNull(pending)
        resolveAll()
        expect { alice.life shouldBe 23 }
    }

    // CR 121.8, 121.2c: every player's card drawn meanwhile, whoever casts; each reveals theirs afterwards by their own ability
    @Test
    fun otherPlayersCardsAreKeptFaceDownToo() = scenario(players = 3) {
        alice.battlefield(sharedMire, "Swamp")
        carol.battlefield(adept)
        alice.hand(dirge)
        players.forEach { it.library(Plain.bear, "Island") }
        val theirs = top(carol)
        val bobs = top(bob)
        val seen = sights(theirs) { alice.casts(dirge) }
        assertTrue(seen.none { (who, cast) -> who.isNotEmpty() && !cast }, "$seen")
        assertEquals(listOf("carol"), seen.last().first)
        assertEquals(listOf(carol.id, card(adept)), decision<Decision.May>().let { listOf(it.player, it.source) })
        assertEquals(listOf(inHand(theirs, carol)), decision<Decision.May>().about)
        may(true)
        assertTrue(players.all { inHand(theirs, carol) in Host.visible(state, it.id) })
        assertEquals(listOf(false, true, false), players.map { inHand(bobs, bob) in Host.visible(state, it.id) })
        resolveAll()
        expect { listOf(alice.life, bob.life, carol.life) shouldBe listOf(22, 20, 22) }
    }

    // CR 121.8, 601.2h: the ability let its player reveal the card as it was drawn; sacrificed for the spell since, it triggers on nothing any more (CR 603.2)
    @Test
    fun whatMayRevealItIsKnownAsItIsDrawn() = scenario {
        alice.battlefield(mire, "Swamp", adept)
        alice.hand(offering)
        alice.library(Plain.bear, "Island")
        val drawn = top()
        alice.casts(offering, choosing = listOf(adept))
        expect { alice.graveyard has adept }
        may(true)
        assertTrue(revealedAt(applied, drawn) > castAt(applied))
        resolveAll()
        expect { alice.life shouldBe 24 }
    }

    // CR 121.8, 734.1: a cost asks something after the draw: the player hasn't seen the card and can take the activation back, the card on top of the library again,
    // unknown; paid, the random card may be the one drawn, which then never was seen in the hand
    @Test
    fun aQuestionAfterTheDrawShowsNothing() {
        for (discard in listOf(true, false)) scenario {
            alice.battlefield(mire, "Swamp", gambler)
            alice.hand(Plain.ogre)
            alice.library(epiphany, "Island")
            val drawn = top()
            val before = state.deepCopy()
            val ability = view()[card(gambler)]!!.characteristics!!.abilities.first { it.ability is Ability.Activated }.origin
            fun Scenario.step(input: Input) = Engine.perform(state, input).changes.forEach { change(it) }
            step(Input.Activate(alice.id, card(gambler), ability))
            (pending as? Decision.ManaPayment)?.let { step(Input.Answer(it.id, Answer.ManaPayment(it.suggestion))) }
            val asked = decision<Decision.Random>()
            assertTrue(players.none { p -> Host.visible(state, p.id).any { (it as? ObjectId.Card)?.card == drawn } })
            assertTrue(Input.Cancel(alice.id) in Engine.options(state, alice.id))
            val back = state.deepCopy().also { s -> Engine.perform(s, Input.Cancel(alice.id)).changes.forEach(s::apply) }
            assertEquals(before.player(alice.id).library, back.player(alice.id).library)
            assertEquals(before.player(alice.id).hand, back.player(alice.id).hand)
            val among = (asked.what as arcanum.engine.decision.RandomKind.Objects).among
            assertEquals(2, among.size)
            step(Input.Answer(asked.id, Answer.RandomObjects(listOf(among.first { ((it as ObjectId.Card).card == drawn) == discard }))))
            // gone from the hand it is no miracle; still there it is
            if (discard) assertNull(pending) else may(false)
            expect { alice.graveyard.names shouldBe listOf(if (discard) epiphany else Plain.ogre) }
        }
    }

    // CR 121.8: face down it has no characteristics: it is no land card for "Discard a land card", but a card for "Discard a card" (whichever it is)
    @Test
    fun aFaceDownCardPaysOnlyWhatAsksForNoCharacteristics() {
        for (eats in listOf(landEater, eater)) scenario {
            alice.battlefield(mire, "Swamp", eats)
            alice.hand(emberRite, "Mountain")
            alice.library("Island", Plain.bear)
            val drawn = (state.player(alice.id).library.first() as ObjectId.Card).next()
            perform(Input.Cast(alice.id, card(emberRite)))
            val pay = decision<Decision.ManaPayment>()
            fun use(name: String) = pay.options.filterIsInstance<ManaUse.Ability>().first { it.source == card(name) }
            val uses = listOf(use("Swamp"), use(eats).copy(answers = listOf(Answer.Objects(listOf(drawn)))))
            if (eats == landEater) assertFailsWith<IllegalArgumentException> { answer(Answer.ManaPayment(uses)) } else {
                answer(Answer.ManaPayment(uses))
                expect {
                    alice.graveyard has "Island"
                    alice.hand.names shouldBe listOf("Mountain")
                    stack.names shouldBe listOf(emberRite)
                }
            }
        }
    }

    // CR 605.3b, 602.2b, 121.8: drawn while a mana ability was being activated, shown once it is: it has resolved in part, so it can't be taken back (CR 734.1)
    @Test
    fun aManaAbilityBeingActivatedCountsToo() = scenario {
        alice.battlefield(mire, "Swamp", prism)
        alice.library(epiphany, "Island")
        val drawn = top()
        alice.activates(prism)
        decision<Decision.May>()
        assertFalse(Input.Cancel(alice.id) in Engine.options(state, alice.id))
        assertFailsWith<IllegalArgumentException> { perform(Input.Cancel(alice.id)) }
        may(true)
        val activated = applied.indexOfFirst { it is Change.Status && it.id == card(prism) }
        assertTrue(activated in 0 until revealedAt(applied, drawn))
        assertEquals(1, state.stack.size)
        assertEquals(3, alice.pool.size)
    }

    // CR 605.4a, 702.94a, 734.1: no spell being cast and no other ability activated: the card is seen, and revealed, as it is drawn, and stays drawn
    @Test
    fun tappedForManaAloneItIsSeenAtOnce() = scenario {
        alice.battlefield(mire, "Swamp")
        alice.library(epiphany, "Island")
        alice.activates("Swamp")
        decision<Decision.May>()
        assertFalse(Input.Cancel(alice.id) in Engine.options(state, alice.id))
        assertFailsWith<IllegalArgumentException> { perform(Input.Cancel(alice.id)) }
        may(false)
        expect { alice.hand.names shouldBe listOf(epiphany) }
        assertTrue(applied.none { it is Change.Status && it.flag == arcanum.engine.state.StatusFlag.FaceDown })
        assertEquals(2, alice.pool.size)
    }

    // CR 608.2g, 121.8, 702.35a: a spell cast while an ability resolves (madness) keeps it face down too
    @Test
    fun aSpellCastWhileSomethingResolves() = scenario {
        alice.battlefield(mire, "Swamp", purge)
        alice.hand(rant)
        alice.library(epiphany, "Island")
        val drawn = top()
        alice.activates(purge)
        var guard = 20
        while (guard-- > 0) when (val d = pending) {
            null -> if (state.stack.isEmpty()) break else passPriority()
            is Decision.May -> if ((d.source as? ObjectId.Card)?.card == drawn) break else may(true)
            is Decision.ManaPayment -> answer(Answer.ManaPayment(d.suggestion))
            is Decision.ChooseObjects -> alice.chooses(rant)
            else -> error("$d")
        }
        assertEquals(drawn, (decision<Decision.May>().source as ObjectId.Card).card)
        may(true)
        val made = applied.toList()
        val cast = made.indexOfLast { it is Change.StackItemAdded && Meaning.Cast in it.meanings }
        assertTrue(cast in 0 until revealedAt(made, drawn))
        assertTrue(made.filterIsInstance<Change.ZoneChange>().flatMap { it.moves }.single { Meaning.Drew in it.meanings }.after.faceDown)
        expect { stack has rant }
    }

    // ---- Several reveals of one card drawn, with what CR fixes 54 made of two miracles

    private val sage = Cards.invent("Mirewater Sage", "{3}{U}{R}", "Creature — Human Wizard", "Each instant and sorcery card in your hand has miracle {2}.", "4/4")
    private val teller = Cards.invent("Mirewater Teller", "{1}{U}", "Creature — Human Wizard",
        "Reveal the first card you draw on each of your turns. Whenever you reveal a nonland card this way, you gain 2 life.", "1/1")

    /** Alice draws [epiphany] as she casts [dirge], or in her draw step. */
    private fun Scenario.drawsEpiphany(casting: Boolean) {
        players.forEach { it.library("Island", "Island") }
        alice.library(epiphany, "Island")
        if (casting) {
            alice.battlefield(mire, "Swamp")
            alice.hand(dirge)
            alice.casts(dirge)
        } else advanceTo(TurnStep.Draw, turn = 1 + players.size)
    }

    // CR 702.94a, 607.5, 121.8: of two miracles each asks with its own cost, also of a card drawn while casting and turned up since, and only the one it was
    // revealed by triggers
    @Test
    fun eachOfTwoMiraclesAsksOnceTheSpellIsCast() {
        for (casting in listOf(true, false)) for ((first, second) in listOf(true to false, false to true, true to true)) scenario(players = 3) {
            alice.battlefield(sage)
            drawsEpiphany(casting)
            val before = state.stack.size
            assertEquals(if (casting) 1 else 0, before)
            assertEquals("You may reveal this card as you draw it. (Miracle {0})", decision<Decision.May>().text)
            may(first)
            assertEquals("You may reveal this card as you draw it. (Miracle {2})", decision<Decision.May>().text)
            may(second)
            (pending as? Decision.OrderTriggers)?.let { answer(Answer.Order(it.triggers.indices.toList())) }
            assertNull(pending)
            assertEquals(before + listOf(first, second).count { it }, state.stack.size)
            if (first && second) return@scenario
            // {0} is cast for nothing; {2} can't be paid
            allPass()
            if (pending != null) may(first)
            resolveAll()
            assertEquals(20 + (if (casting) 2 else 0) + (if (first) 5 else 0), alice.life)
        }
    }

    // CR 701.20a, 702.94a, 607.2h: a mandatory reveal isn't asked beside the miracle's own, and each reveal triggers only what is linked to it
    @Test
    fun aMiracleBesideAMandatoryReveal() {
        for (casting in listOf(true, false)) for (yes in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(teller)
            drawsEpiphany(casting)
            val drawn = state.objects.values.first { it.definition == Cards.definition(epiphany) }.id
            assertEquals("You may reveal this card as you draw it.", decision<Decision.May>().text)
            may(yes)
            (pending as? Decision.OrderTriggers)?.let { answer(Answer.Order(it.triggers.indices.toList())) }
            assertNull(pending)
            assertEquals((if (casting) 1 else 0) + 1 + (if (yes) 1 else 0), state.stack.size)
            val card = ((state.objects[drawn]?.id ?: drawn) as ObjectId.Card).card
            val by = applied.filterIsInstance<Change.Happened>().filter { c -> (c.event as? GameEvent.Revealed)?.ids.orEmpty().any { (it as? ObjectId.Card)?.card == card } }.map { it.by?.name }
            assertEquals(listOfNotNull(epiphany.takeIf { yes }, teller), by)
            if (casting) assertTrue(castAt(applied) < revealedAt(applied, card))
        }
    }

    /** Pays the open payment with the abilities of [sources], those that make a choice of colour as [color] says. */
    private fun Scenario.pays(vararg sources: String, color: arcanum.api.Color? = null) {
        val pay = decision<Decision.ManaPayment>()
        answer(Answer.ManaPayment(sources.map { name ->
            pay.options.filterIsInstance<ManaUse.Ability>().filter { it.source == card(name) }.let { ways -> ways.firstOrNull { it.color == color } ?: ways.first() } }))
    }

    // CR 601.2g, 601.2h, 121.8: the cost is paid after the mana abilities, so the card one of them drew can be discarded for it, face down and unseen
    @Test
    fun aCardDrawnForTheManaCanPayTheRestOfTheCost() {
        for (drawnOne in listOf(true, false)) scenario {
            alice.battlefield(mire, "Swamp")
            alice.hand(bargain, Plain.ogre, "Forest")
            alice.library(epiphany, "Island")
            val drawn = top()
            perform(Input.Cast(alice.id, card(bargain)))
            pays("Swamp")
            val again = decision<Decision.ChooseObjects>()
            assertEquals(setOf(card(Plain.ogre), card("Forest"), inHand(drawn)), again.options.toSet())
            assertTrue(players.none { p -> Host.visible(state, p.id).any { (it as? ObjectId.Card)?.card == drawn } })
            assertTrue(Input.Cancel(alice.id) in Engine.options(state, alice.id))
            answer(Answer.Objects(listOf(if (drawnOne) inHand(drawn) else card(Plain.ogre))))
            if (!drawnOne) may(false)
            assertNull(pending)
            expect {
                stack.names shouldBe listOf(bargain)
                alice.graveyard.names.toSet() shouldBe setOf(if (drawnOne) epiphany else Plain.ogre)
            }
        }
    }

    // CR 601.2g, 601.2h: nothing new to take: asked once, before the mana as ever
    @Test
    fun whatIsChosenIsntAskedAgainWhenTheManaBringsNothing() = scenario {
        alice.battlefield(mire, "Mountain", "Island", bauble)
        alice.hand(bargain, Plain.ogre, "Forest")
        alice.library(epiphany, "Island")
        perform(Input.Cast(alice.id, card(bargain)))
        answer(Answer.Objects(listOf(card(Plain.ogre))))
        pays("Mountain", bauble, color = arcanum.api.Color.Black)
        assertNull(pending)
        expect { alice.graveyard.names.toSet() shouldBe setOf(bauble, Plain.ogre) }
    }

    // CR 601.2g, 601.2h, 701.21a: an artifact sacrificed for the mana is in the graveyard by the time a card there is exiled; it is no creature card
    @Test
    fun anArtifactSacrificedForTheManaCanBeExiledForTheCost() {
        for (spell in listOf(delver, stitched)) scenario {
            alice.battlefield(bauble, "Swamp")
            alice.hand(spell)
            alice.graveyard(Plain.bear, Plain.ogre)
            perform(Input.Cast(alice.id, card(spell)))
            // no creature card comes of the mana: asked first, as ever
            if (spell == stitched) answer(Answer.Objects(listOf(card(Plain.bear))))
            pays(bauble, "Swamp", color = arcanum.api.Color.Black)
            if (spell == delver) {
                assertEquals(3, decision<Decision.ChooseObjects>().options.size)
                answer(Answer.Objects(listOf(state.player(alice.id).graveyard.first { it != card(Plain.bear) && it != card(Plain.ogre) })))
            }
            assertNull(pending)
            expect { alice.graveyard.names.toSet() shouldBe if (spell == delver) setOf(Plain.bear, Plain.ogre) else setOf(bauble, Plain.ogre) }
        }
    }

    // CR 601.2g, 601.2h, 734.1: a creature card milled for the mana can be exiled for the cost; milled, it was seen, so the cast can't be taken back
    @Test
    fun aCardMilledForTheManaCanBeExiledForTheCost() = scenario {
        alice.battlefield(millingMire, "Swamp")
        alice.hand(stitched)
        alice.graveyard(Plain.bear, Plain.ogre)
        alice.library(Plain.bear, "Island")
        val milled = top()
        perform(Input.Cast(alice.id, card(stitched)))
        pays("Swamp")
        val again = decision<Decision.ChooseObjects>()
        assertEquals(3, again.options.size)
        assertFalse(Input.Cancel(alice.id) in Engine.options(state, alice.id))
        answer(Answer.Objects(listOf(again.options.first { (it as ObjectId.Card).card == milled })))
        expect {
            stack.names shouldBe listOf(stitched)
            alice.graveyard.names.toSet() shouldBe setOf(Plain.bear, Plain.ogre)
        }
    }

    private val tithe = Cards.invent("Mire Grave Tithe", "{1}{B}", "Sorcery", "As an additional cost to cast this spell, exile three cards from your graveyard.\nYou gain 5 life.")

    /** [chosen] answers [asked] with what is new alone: nothing of the payment done before the question is taken back or done again (D29). */
    private fun Scenario.onlyWhatIsNew(asked: Decision, chosen: ObjectId) {
        val outcome = Engine.perform(state, Input.Answer(asked.id, Answer.Objects(listOf(chosen))))
        assertTrue(outcome.notes.none { "redone" in it }, outcome.notes.toString())
        assertTrue(outcome.changes.none { it is Change.Reverted })
        assertTrue(outcome.changes.none { it is Change.ZoneChange && it.moves.any { m -> Meaning.Sacrificed in m.meanings } })
    }

    private fun Scenario.lifeOf() = state.player(alice.id).life

    // CR 601.2g, 601.2h, 118.3: too few cards in the graveyard before the mana: castable while an artifact sacrificed for it makes up for them, and the payment suggested does
    @Test
    fun tooFewCardsBeforeTheManaAreEnoughAfterIt() {
        for (inGraveyard in 1..3) scenario(players = 3) {
            alice.battlefield(bauble, "Swamp", "Swamp")
            alice.hand(tithe)
            alice.graveyard(*List(inGraveyard) { Plain.bear }.toTypedArray())
            assertEquals(inGraveyard >= 2, tithe in castable())
            if (inGraveyard < 2) return@scenario
            perform(Input.Cast(alice.id, card(tithe)))
            val pay = decision<Decision.ManaPayment>()
            val lands = pay.options.filterIsInstance<ManaUse.Ability>().filter { nameOf(state.objOrThrow(it.source)) == "Swamp" }.distinctBy { it.source }
            val usesBauble = pay.suggestion.any { it is ManaUse.Ability && it.source == card(bauble) }
            assertEquals(inGraveyard == 2, usesBauble, "the suggested payment sacrifices it only where it must")
            if (inGraveyard == 2) assertFailsWith<IllegalArgumentException> { answer(Answer.ManaPayment(lands)) }
            answer(Answer.ManaPayment(pay.suggestion))
            // exactly three then: nothing to choose
            assertNull(pending)
            expect {
                stack.names shouldBe listOf(tithe)
                alice.exile.names.size shouldBe 3
                alice.graveyard.names shouldBe emptyList()
            }
        }
    }

    // CR 601.2, 734.1: with the question after the mana open the cast can be taken back, all of it: nothing hidden was seen
    @Test
    fun aCastIsTakenBackWithTheQuestionAfterTheManaOpen() = scenario {
        alice.battlefield(bauble, "Swamp")
        alice.hand(delver)
        alice.graveyard(Plain.bear, Plain.ogre)
        val before = state.deepCopy()
        perform(Input.Cast(alice.id, card(delver)))
        pays(bauble, "Swamp", color = arcanum.api.Color.Black)
        val asked = decision<Decision.ChooseObjects>()
        assertTrue(asked.options.all { state.obj(it)?.zone == Zone.Graveyard }, "what is offered is where it is offered from")
        assertFailsWith<IllegalArgumentException> { answer(Answer.Objects(emptyList())) }
        onlyWhatIsNew(asked, card(Plain.ogre))
        perform(Input.Cancel(alice.id))
        assertNull(pending)
        assertEquals(before.battlefield, state.battlefield)
        assertEquals(before.player(alice.id), state.player(alice.id))
        assertTrue(delver in castable())
    }

    /** "You may cast a sorcery spell from your hand" paying for it: made from "without paying its mana cost". */
    private val litany = Cards.definition(Cards.invent("Mire Litany Pattern", "{1}", "Sorcery", "You may cast a sorcery spell from your hand without paying its mana cost.")).let { read ->
        Cards.define("Mire Litany", read.copy(faces = read.faces.map { f -> f.copy(name = "Mire Litany", abilities = f.abilities.map { a -> (a as Ability.Spell).copy(text = null,
            instructions = a.instructions.copy(steps = a.instructions.steps.map { paidFor(it) })) }) })) }
    private fun paidFor(step: Step): Step = when (step) {
        is Step.Do -> (step.effect as? Effect.Cast)?.let { Step.Do(it.copy(withoutPaying = false)) } ?: step
        is Step.May -> step.copy(steps = step.steps.map(::paidFor))
        else -> step
    }

    // CR 608.2g, 601.2g, 601.2h: the same for a spell cast while another resolves
    @Test
    fun aSpellCastWhileAnotherResolvesTakesWhatTheManaBrought() = scenario(players = 3) {
        alice.battlefield(bauble, "Swamp")
        alice.hand(litany, delver)
        alice.graveyard(Plain.bear, Plain.ogre)
        alice.castsWithoutCosts(litany)
        resolve()
        var guard = 0
        while (pending !is Decision.ManaPayment) {
            check(guard++ < 6) { "No payment asked: $pending" }
            when (val d = pending) {
                is Decision.May -> may(true)
                is Decision.ChooseObjects -> answer(Answer.Objects(listOf(card(delver))))
                else -> error("Asked $d")
            }
        }
        pays(bauble, "Swamp", color = arcanum.api.Color.Black)
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(3, asked.options.size)
        assertTrue(asked.options.all { state.obj(it)?.zone == Zone.Graveyard })
        val sacrificed = asked.options.first { nameOf(state.objOrThrow(it)) == bauble }
        onlyWhatIsNew(asked, sacrificed)
        answer(Answer.Objects(listOf(sacrificed)))
        expect {
            stack.names shouldBe listOf(delver)
            alice.exile.names shouldBe listOf(bauble)
            alice.graveyard.names.toSet() shouldBe setOf(litany, Plain.bear, Plain.ogre)
        }
    }

    // CR 603.3, 601.2h: what triggers on an artifact sacrificed for the mana goes on the Stack once the spell is cast, once
    @Test
    fun whatTriggersOnTheManaIsPutOnTheStackAfterTheCast() = scenario {
        val watcher = Cards.invent("Mire Tinkerer", "{B}", "Creature — Human", "Whenever you sacrifice an artifact, you gain 1 life.", "1/1")
        alice.battlefield(bauble, "Swamp", watcher)
        alice.hand(delver)
        alice.graveyard(Plain.bear, Plain.ogre)
        val life = lifeOf()
        perform(Input.Cast(alice.id, card(delver)))
        pays(bauble, "Swamp", color = arcanum.api.Color.Black)
        answer(Answer.Objects(listOf(card(Plain.ogre))))
        assertEquals(2, state.stack.size)
        resolveAll()
        assertEquals(life + 4, lifeOf())
    }

    // CR 800.4a: another player leaves while it is asked: the same payment goes on without them
    @Test
    fun aPlayerLeavesWithTheQuestionAfterTheManaOpen() = scenario(players = 3) {
        alice.battlefield(bauble, "Swamp")
        alice.hand(delver)
        alice.graveyard(Plain.bear, Plain.ogre)
        perform(Input.Cast(alice.id, card(delver)))
        pays(bauble, "Swamp", color = arcanum.api.Color.Black)
        perform(Input.Concede(bob.id))
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(3, asked.options.size)
        answer(Answer.Objects(listOf(card(Plain.ogre))))
        expect {
            stack.names shouldBe listOf(delver)
            alice.graveyard.names.toSet() shouldBe setOf(bauble, Plain.bear)
        }
    }
}
