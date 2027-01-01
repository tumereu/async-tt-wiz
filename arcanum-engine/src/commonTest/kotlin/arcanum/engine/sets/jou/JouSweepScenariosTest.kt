package arcanum.engine.sets.jou

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.Mode
import arcanum.api.Modes
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.CastScreen
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.RandomKind
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.modes
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** JOU sweep: siblings of what the set's cards broke: targets that depend on each other wherever they are chosen (CR 601.2c, 115.7e, 602.2b, 603.12), modes that can't be chosen together
 * (700.2b), triggered mana of several colors (605.1b), unspent mana (616.1), strive (601.2f), the first card drawn (603.2) and what a payment has made known (734.1). */
class JouSweepScenariosTest {
    private val swap = "xchange control of target nonland permanent you control and target permanent an opponent controls that shares a card type with it."
    private val bargain = Cards.invent("Barter Beyond Borders", "{U}", "Sorcery", "E$swap")
    private val echo = Cards.invent("Echoed Barter", "{U}", "Instant", "Copy target instant or sorcery spell. You may choose new targets for the copy.")
    private val redirect = Cards.invent("Barter Redirected", "{U}", "Instant", "You may choose new targets for target instant or sorcery spell.")
    private val scales = Cards.invent("Swapstone Scales", "{1}", "Artifact", "{1}: E$swap")
    private val magpie = Cards.invent("Haggling Magpie", "{U}", "Creature — Bird", "When this creature enters, you may pay {1}. When you do, e$swap", "1/1")
    private val urn = Cards.invent("Jou Sweep Urn", "{1}", "Artifact", "")
    private val bell = Cards.invent("Jou Sweep Bell", "{1}{W}", "Enchantment", "")
    private val orchard = Cards.invent("Jou Sweep Orchard", null, "Artifact Land", "{T}: Add {G}.")

    private fun Scenario.offered(): List<String> = decision<Decision.Targets>().options.map { nameOf(state.objOrThrow((it as TargetRef.Object).id))!! }.sorted()

    // ---- Targets chosen together (CR 601.2c)

    // CR 707.10c, 115.7e: new targets for a copy: a first target that leaves none for the second isn't offered
    @Test
    fun aCopysNewTargetsLeaveEnoughForEachOther() = scenario {
        alice.battlefield(Plain.bear, urn, bell)
        bob.battlefield(Plain.ogre, orchard)
        alice.hand(bargain, echo)
        alice.castsWithoutCosts(bargain, targets = listOf(Plain.bear, Plain.ogre))
        alice.castsWithoutCosts(echo, target = bargain)
        resolve()
        may(true)
        assertEquals(listOf(Plain.bear, urn).sorted(), offered())
        targets(urn)
        targetsIfAsked(orchard)
        resolveAll()
        expect {
            orchard.controller shouldBe alice.id
            urn.controller shouldBe bob.id
            Plain.ogre.controller shouldBe alice.id
            Plain.bear.controller shouldBe bob.id
        }
    }

    // CR 115.7d, e: the same for new targets of the spell itself, chosen by another player; they are its controller's still (109.5)
    @Test
    fun aSpellsNewTargetsLeaveEnoughForEachOther() = scenario(players = 3) {
        alice.battlefield(Plain.bear, urn, bell)
        bob.battlefield(Plain.ogre)
        carol.battlefield(orchard, "Forest")
        alice.hand(bargain)
        bob.hand(redirect)
        alice.castsWithoutCosts(bargain, targets = listOf(Plain.bear, Plain.ogre))
        bob.castsWithoutCosts(redirect, target = bargain)
        resolve()
        assertEquals(bob.id, pending?.player)
        may(true)
        assertFalse(bell in offered())
        assertTrue(urn in offered())
        targets(urn)
        if (pending is Decision.May) may(true)
        targetsIfAsked(orchard)
        resolveAll()
        expect {
            orchard.controller shouldBe alice.id
            urn.controller shouldBe carol.id
            Plain.ogre.controller shouldBe bob.id
        }
    }

    /** "Change the target or targets of target instant or sorcery spell." */
    private val upheaval = Cards.definition(redirect).let { read -> Cards.define("Barter Upended", read.copy(faces = read.faces.map { f -> f.copy(name = "Barter Upended",
        abilities = f.abilities.map { a -> (a as Ability.Spell).copy(text = "Change the target or targets of target instant or sorcery spell.", instructions = a.instructions.copy(steps =
            a.instructions.steps.map { Step.Do(((it as Step.Do).effect as Effect.ChangeTargets).copy(optional = false)) })) }) })) }

    /** "Reselect the targets at random for target instant or sorcery spell." */
    private val scramble = Cards.definition(redirect).let { read -> Cards.define("Barter Scrambled", read.copy(faces = read.faces.map { f -> f.copy(name = "Barter Scrambled",
        abilities = f.abilities.map { a -> (a as Ability.Spell).copy(text = "Reselect the targets at random for target instant or sorcery spell.", instructions = a.instructions.copy(steps =
            a.instructions.steps.map { Step.Do(((it as Step.Do).effect as Effect.ChangeTargets).copy(optional = false, atRandom = true)) })) }) })) }
    private val pair = Cards.invent("Paired Up For Loss", "{B}", "Sorcery", "Choose two target creatures controlled by the same player. That player sacrifices one of them of their choice.")

    // CR 115.7a, e: every target changed: the first only to one that leaves another for the second; with no such set none changes
    @Test
    fun changingEveryTargetFindsASetThatFits() {
        for (partner in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(Plain.bear, urn, bell)
            bob.battlefield(Plain.ogre)
            carol.battlefield(if (partner) orchard else "Forest")
            alice.hand(bargain)
            bob.hand(upheaval)
            alice.castsWithoutCosts(bargain, targets = listOf(Plain.bear, Plain.ogre))
            bob.castsWithoutCosts(upheaval, target = bargain)
            resolve()
            if (pending is Decision.Targets) assertEquals(listOf(urn), offered())
            targetsIfAsked(urn)
            targetsIfAsked(orchard)
            resolveAll()
            expect {
                urn.controller shouldBe if (partner) carol.id else alice.id
                Plain.bear.controller shouldBe if (partner) alice.id else bob.id
            }
        }
    }

    // jou fixes 3, CR 115.7, 601.2c: targets reselected at random are picked among those that go together: never a first one that leaves none for the second, and
    // of a slot whose targets limit each other only such as fit the ones picked before
    @Test
    fun targetsReselectedAtRandomFitTogether() {
        fun Scenario.scrambles(spell: String, rolls: List<Int>): List<Int> {
            val sides = mutableListOf<Int>()
            random(*rolls.map { roll -> { kind: RandomKind -> sides += (kind as RandomKind.Die).sides; Answer.DieRolls(listOf(roll)) as Answer } }.toTypedArray())
            bob.castsWithoutCosts(scramble, target = spell)
            resolveAll()
            return sides
        }
        for (roll in 1..2) scenario {
            alice.battlefield(Plain.bear, urn, bell)
            bob.battlefield(Plain.ogre, orchard)
            alice.hand(bargain)
            bob.hand(scramble)
            alice.castsWithoutCosts(bargain, targets = listOf(Plain.bear, Plain.ogre))
            assertEquals(2, scrambles(bargain, listOf(roll, 1)).first(), "the enchantment has no partner")
            expect { (if (roll == 1) Plain.ogre else orchard).controller shouldBe alice.id }
        }
        scenario {
            alice.battlefield(Plain.bear, urn)
            bob.battlefield(Plain.ogre, magpie, Plain.bear)
            alice.hand(pair)
            bob.hand(scramble)
            alice.castsWithoutCosts(pair, targets = listOf(Plain.ogre, magpie))
            // Alice's only creature has none to go with; after Bob's first there are two left
            assertEquals(listOf(3, 2), scrambles(pair, listOf(1, 1)).take(2))
        }
    }

    // CR 602.2b, 601.2c: an activated ability: not activatable without a pair; only what has a partner can be picked
    @Test
    fun anActivatedAbilitysTargetsAreChosenTogether() {
        for (partner in listOf(true, false)) scenario {
            alice.battlefield(scales, bell, "Island")
            bob.battlefield(if (partner) orchard else Plain.ogre, "Forest")
            assertEquals(partner, scales in activatable())
            if (!partner) return@scenario
            alice.activates(scales)
            if (pending is Decision.Targets) {
                assertEquals(listOf(target(scales)), CastScreen.selection(state, emptyList()).candidates)
                assertFailsWith<IllegalArgumentException> { targets(bell) }
                targets(scales)
            }
            targetsIfAsked(orchard)
            (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
            resolveAll()
            expect { orchard.controller shouldBe alice.id }
        }
    }

    // CR 603.12, 603.3d: a reflexive triggered ability's too
    @Test
    fun aReflexiveTriggersTargetsAreChosenTogether() = scenario(players = 3) {
        alice.battlefield("Island", "Island", urn, bell)
        alice.hand(magpie)
        bob.battlefield(Plain.ogre)
        carol.battlefield(orchard)
        alice.casts(magpie)
        allPass()
        allPass()
        may(true)
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        assertEquals(listOf(magpie, urn).sorted(), offered())
        targets(urn)
        targetsIfAsked(orchard)
        resolveAll()
        expect { orchard.controller shouldBe alice.id }
    }

    // ---- Modes chosen together (CR 700.2)

    /** "Choose one or more. Each mode must target a different player." • [Target] opponent loses 1, 2 or 3 life. */
    private val threefold = Modes((1..3).map { n ->
        val slot = TargetSlot("opponent$n", TargetKind.Players(PlayerFilter.Opponent), min = Value.Fixed(1), max = Value.Fixed(1),
            distinctFrom = (1..3).filter { it != n }.map { "opponent$it" })
        Mode(Instructions(targets = listOf(slot), steps = listOf(Step.Do(Effect.LoseLife(Players.Target("opponent$n"), Value.Fixed(n))))), text = "Target opponent loses $n life.")
    }, min = 1, max = 3, chooser = Players.You)
    private val tormentor = "Threefold Tormentor".let { name -> Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(name, ManaCost.parse("{B}"),
        types = listOf(CardType.Creature), power = PrintedNumber.Fixed(1), toughness = PrintedNumber.Fixed(1), abilities = listOf(Ability.Triggered(
            Trigger.On(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield)), Instructions(modes = threefold))))))) }
    private val torment = "Threefold Torment".let { name -> Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(name, ManaCost.parse("{B}"),
        types = listOf(CardType.Sorcery), abilities = listOf(Ability.Spell(Instructions(modes = threefold))))))) }

    // CR 700.2b: with one opponent a second mode has no legal target of its own, so it can't be chosen: the ability isn't lost for it
    @Test
    fun noMoreModesOfATriggerThanHaveTargets() {
        for (players in 2..3) scenario(players = players) {
            alice.battlefield("Swamp")
            alice.hand(tormentor)
            alice.casts(tormentor)
            allPass()
            assertEquals(1 to players - 1, decision<Decision.Modes>().let { it.min to it.max })
            assertFailsWith<IllegalArgumentException> { answer(Answer.Modes((0 until players).toList())) }
            modes(*(3 - players + 1..2).toList().toIntArray())
            targetsIfAsked("bob")
            targetsIfAsked("carol")
            resolveAll()
            expect { bob.life shouldBe if (players == 2) 17 else 18 }
            if (players == 3) expect { carol.life shouldBe 17 }
        }
    }

    // CR 700.2a, 601.2b: nor of a spell
    @Test
    fun noMoreModesOfASpellThanHaveTargets() {
        for (players in 2..3) scenario(players = players) {
            alice.battlefield("Swamp")
            alice.hand(torment)
            alice.casts(torment)
            assertEquals(1 to players - 1, decision<Decision.Modes>().let { it.min to it.max })
            assertFailsWith<IllegalArgumentException> { answer(Answer.Modes((0 until players).toList())) }
        }
    }

    // ---- Triggered mana of several colors (CR 605.1b)

    private val anyColors = Cards.invent("Ember-Tide Pattern", "{3}{G}", "Enchantment — Aura",
        "Enchant land\nWhenever enchanted land is tapped for mana, its controller adds an additional two mana in any combination of colors.")
    /** "... an additional two mana in any combination of {U} and/or {R}." */
    private val garland = Cards.definition(anyColors).let { read -> Cards.define("Ember-Tide Garland", read.copy(faces = read.faces.map { f -> f.copy(name = "Ember-Tide Garland",
        abilities = f.abilities.map { a -> if (a !is Ability.Triggered) a else a.copy(text = null, instructions = a.instructions.copy(steps = a.instructions.steps.map { step ->
            val add = (step as Step.Do).effect as Effect.AddMana
            Step.Do(add.copy(mana = add.mana.copy(kind = (add.mana.kind as ManaKind.Choose).copy(colors = listOf(ColorRef.Literal(Color.Blue), ColorRef.Literal(Color.Red))))))
        })) }) })) }
    private val vigil = Cards.invent("Everred Lantern", "{4}", "Artifact", "Whenever you tap a land for mana, add one mana of any type that land produced.")
    private val grove = Cards.invent("Prismbloom Grove", null, "Land", "{T}: Add two mana in any combination of colors.")
    private val toll = Cards.invent("Toll of Two Colors", "{U}", "Instant", "Counter target spell unless its controller pays {U}{R}.")
    private fun rite(cost: String) = Cards.invent("Jou Sweep Rite of ${cost.filter { it.isLetterOrDigit() }}", cost, "Instant", "You gain 1 life.")

    private fun payable(vararg costs: Pair<String, Boolean>, on: Scenario.() -> Unit) = scenario {
        val spells = costs.associate { (cost, pays) -> rite(cost) to pays }
        on()
        alice.hand(*spells.keys.toTypedArray())
        assertEquals(spells.filterValues { it }.keys.sorted(), castable().map { it!! }.sorted())
    }

    // CR 106.1, 605.4a: a combination of two colors only, and mana of a type the land produced beside a combination of the land's own
    @Test
    fun otherManaOfCombinationsPays() {
        payable("{G}{U}{R}" to true, "{G}{R}{R}" to true, "{G}{U}{W}" to false) { alice.battlefield("Forest", garland); attach(garland, "Forest") }
        payable("{G}{W}{B}" to true, "{W}{U}{B}" to false) { alice.battlefield("Forest", anyColors); attach(anyColors, "Forest") }
        payable("{U}{R}{R}" to true, "{U}{U}{U}" to true, "{U}{R}{W}" to false) { alice.battlefield(grove, vigil) }
    }

    // CR 118.12, 605.3a: a cost paid as something resolves
    @Test
    fun aCostPaidOnResolutionIsPaidWithBothColors() = scenario {
        alice.battlefield("Forest", garland)
        attach(garland, "Forest")
        alice.hand(Plain.heal)
        bob.hand(toll)
        alice.castsWithoutCosts(Plain.heal)
        bob.castsWithoutCosts(toll, target = Plain.heal)
        resolve()
        (pending as? Decision.May)?.let { may(true) }
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        expect { alice.life shouldBe 22 }
    }

    // ---- Unspent mana (CR 616.1, 106.4)

    private val grey = Cards.invent("Jou Sweep Grey Stone", "{5}", "Artifact", "If you would lose unspent mana, that mana becomes colorless instead.")
    private val red = Cards.invent("Jou Sweep Red Stone", "{5}", "Artifact", "If you would lose unspent mana, that mana becomes red instead.")
    private val green = Cards.invent("Jou Sweep Green Stone", "{5}", "Artifact", "You don't lose unspent green mana as steps and phases end.")

    // CR 614.6: mana that isn't lost is replaced by neither; the choice is about the rest, and there is none when nothing would be lost
    @Test
    fun keptManaBecomesNothing() {
        for (land in listOf("Island", null)) scenario {
            alice.battlefield(grey, red, green, "Forest", *listOfNotNull(land).toTypedArray())
            alice.activates("Forest")
            land?.let { alice.activates(it) }
            while (pending == null && state.turn.step == TurnStep.PrecombatMain) passPriority()
            if (land != null) answer(Answer.Replacement(decision<Decision.ChooseReplacement>().options.first { "colorless" in it.text.orEmpty() }.index))
            assertNull(pending)
            assertEquals(listOf<Color?>(Color.Green) + if (land != null) listOf(null) else emptyList(), alice.pool.map { it.color })
        }
    }

    // ---- Strive (CR 601.2f)

    private val drill = Cards.invent("Bounteous Vigil", "{4}{G}", "Sorcery", "Strive — This spell costs {1}{G} more to cast for each target beyond the first.\nAny number of target creatures each get +2/+2 until end of turn.")
    private val permission = Cards.invent("Gilded Permission", "{1}", "Sorcery", "You may cast a sorcery spell from your hand without paying its mana cost.")

    // CR 118.9d, 601.2f: cast without paying its mana cost, it still costs more for each target beyond the first
    @Test
    fun striveIsPaidWithoutTheManaCost() {
        for (count in 1..2) scenario {
            alice.battlefield(Plain.bear, Plain.elf, "Forest", "Forest", "Forest")
            alice.hand(drill, permission)
            alice.castsWithoutCosts(permission)
            resolve()
            var guard = 6
            while (pending != null && guard-- > 0) when (val d = pending) {
                is Decision.May -> may(true)
                is Decision.Targets -> targets(*listOf(Plain.bear, Plain.elf).take(count).toTypedArray())
                is Decision.ManaPayment -> answer(Answer.ManaPayment(d.suggestion))
                is Decision.ChooseObjects -> alice.chooses(drill)
                else -> error("Unexpected $d")
            }
            assertEquals(1, state.stack.size)
            assertEquals(2 * (count - 1), tappedOf(alice))
        }
    }

    // ---- The first card drawn (CR 603.2, 701.20a)

    private val herald = Cards.invent("Jou Sweep Herald", "{1}{U}", "Creature — Human Wizard",
        "Reveal the first card you draw on each of your turns. Whenever you reveal a creature card this way, you gain 2 life.", "1/1")
    private val secondHerald = Cards.invent("Jou Sweep Second Herald", "{1}{U}", "Creature — Human Wizard",
        "Reveal the first card you draw on each of your turns. Whenever you reveal a creature card this way, you gain 5 life.", "1/1")
    private val threeCards = Cards.invent("Jou Sweep Studies", "{U}", "Sorcery", "Draw three cards.")

    // CR 607.2, 603.2: two such permanents each reveal the first of three cards drawn, and each has its own trigger; the others stay unrevealed
    @Test
    fun eachPermanentRevealsTheFirstCard() = scenario {
        alice.battlefield(herald, secondHerald)
        alice.library(Plain.bear, Plain.ogre, Plain.elf)
        alice.hand(threeCards)
        alice.castsWithoutCosts(threeCards)
        resolveAll()
        while (pending is Decision.OrderTriggers) { settle(); resolveAll() }
        expect { alice.life shouldBe 27 }
    }

    // ---- What a payment has made known (CR 734.1)

    private val gamble = Cards.invent("Reckless Mire Gamble", "{0}", "Sorcery", "As an additional cost to cast this spell, discard a card at random.\nYou gain 4 life.")
    private val rant = Cards.invent("Jou Sweep Rant", "{5}{B}", "Instant", "You gain 6 life.\nMadness {B}")
    private val quarantine = Cards.invent("Grave Quarantine", "{W}{W}", "Enchantment", "If a card would be put into a graveyard from anywhere, exile it instead.")

    // CR 734.1, 601.2h, 616.1: the card discarded at random is known by the time its replacements are asked about: the cast can't be taken back for another roll
    @Test
    fun aCastIsntTakenBackAfterARandomResult() = scenario {
        alice.hand(gamble, rant, Plain.ogre)
        bob.battlefield(quarantine)
        random({ _ -> Answer.RandomObjects(listOf(card(rant))) })
        alice.casts(gamble)
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        val asked = decision<Decision.ChooseReplacement>()
        assertFalse(Input.Cancel(alice.id) in Engine.options(state, alice.id))
        assertFailsWith<IllegalArgumentException> { perform(Input.Cancel(alice.id)) }
        answer(Answer.Replacement(asked.options.first().index))
        resolveAll()
        if (pending is Decision.May) may(false)
        resolveAll()
        expect {
            alice.life shouldBe 24
            alice.exile has rant
        }
    }
}
