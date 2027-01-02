package arcanum.parser.sets.pcube

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CountersToPut
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.api.DefinitionChecks
import arcanum.parser.OracleParser
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.paidInto
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.thisWay
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** PCUBE sweep: siblings of the chunks' fixes and widened rules, on invented cards: what "that creature" and "it" name where the trigger has no object
 * they could be, and which object a number is about. */
class PcubeSweepTest {
    private val revealed = Objects.Bound("revealed")
    private val triggerObject = Objects.EventObject(EventRole.Object)

    /** "reveal the top card of your library. If it's a creature card, put it onto the battlefield. That creature gains haste until end of turn." */
    private val revealAndRush = arrayOf(
        doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
        ifThen(Condition.ObjectMatches(revealed, creature), move(revealed, Zone.Battlefield)),
        gains(revealed, Keyword.Haste),
    )

    // ---- "that creature" where the trigger has no such object (CR 608.2c)

    // A step has no object: the card revealed and put onto the battlefield (CR 400.7j), not nothing
    @Test
    fun atAStepThatCreatureIsTheOneJustPutThere() = card(
        name = "Call of the Cornered",
        cost = "{4}{R}{G}",
        type = "Enchantment",
        text = "At the beginning of your upkeep, reveal the top card of your library. If it's a creature card, put it onto the battlefield. That creature gains haste until end of turn. Sacrifice it at the beginning of the next end step.",
    ) parsesTo abilities(
        triggered(yourUpkeep, *revealAndRush, delayed(nextEndStep, doing(Effect.Sacrifice(revealed, by = Players.You)))),
    )

    // Nor the creature whose own trigger it is
    @Test
    fun inItsOwnTriggerThatCreatureIsntThisCreature() = card(
        name = "Warhost of the Hidden Den",
        cost = "{4}{R}",
        type = "Creature — Orc Warrior",
        pt = "4/3",
        text = "Whenever this creature attacks, reveal the top card of your library. If it's a creature card, put it onto the battlefield. That creature gains haste until end of turn.",
    ) parsesTo abilities(triggered(attacksSelf, *revealAndRush))

    // The equipped creature the sentence before was about, in a step's trigger and in an activated ability
    @Test
    fun thatCreatureIsTheEquippedCreatureJustUntapped() = card(
        name = "Harness of Long Watches",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            At the beginning of your upkeep, untap equipped creature. That creature gains vigilance until end of turn.
            At the beginning of your end step, untap equipped creature. You gain life equal to that creature's power.
            {2}: Untap equipped creature. That creature gains first strike until end of turn.
            Equip {1}
        """,
    ) parsesTo abilities(
        triggered(yourUpkeep, untapIt(equipped), gains(equipped, Keyword.Vigilance)),
        triggered(yourEndStep, untapIt(equipped), doing(Effect.GainLife(Players.You, Value.Of(NumericProperty.Power, equipped, Combine.Single)))),
        activated(manaCost("{2}"), untapIt(equipped), gains(equipped, Keyword.FirstStrike)),
        equip("{1}"),
    )

    // The enchanted creature, not the Aura that entered
    @Test
    fun thatCreatureIsTheEnchantedCreatureNotTheAuraThatEntered() = card(
        name = "Banner of Brief Respite",
        cost = "{1}{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, untap enchanted creature. That creature gains haste until end of turn.
        """,
    ) parsesTo abilities(enchant(creature), triggered(entersSelf, untapIt(enchanted), gains(enchanted, Keyword.Haste)))

    // CR 700.2b: in the modes of a trigger on the enchanted creature's controller's step too
    @Test
    fun inAModeThatCreatureIsTheEnchantedCreature() = card(
        name = "Verdict by Turns",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            At the beginning of the upkeep of enchanted creature's controller, choose one —
            • Tap that creature.
            • Untap that creature.
        """,
    ) parsesTo abilities(
        enchant(creature),
        Ability.Triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Is(Players.ControllerOf(enchanted))),
            Instructions(modes = modes(mode(tapIt(enchanted)), mode(untapIt(enchanted))))),
    )

    // "that permanent" and "it" in the draw step: an enchanted permanent, whatever it is
    @Test
    fun atTheDrawStepThatPermanentIsTheEnchantedPermanent() = card(
        name = "Nettlecrown Fetter",
        cost = "{2}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant permanent
            At the beginning of the draw step of enchanted permanent's controller, tap that permanent.
        """,
    ) parsesTo abilities(
        enchant(permanentFilter),
        triggered(stepBegins(TurnStep.Draw, PlayerFilter.Is(Players.ControllerOf(enchanted))), tapIt(enchanted)),
    )

    // CR 603.2: the check that keeps a step's trigger unread when its "that creature" was found nowhere: the trigger's own, or a delayed one's
    @Test
    fun aStepHasNoObjectToName() {
        val atUpkeep = triggered(yourUpkeep, untapIt(triggerObject))
        assertTrue(DefinitionChecks.readsObjectOfStep(atUpkeep))
        assertTrue(DefinitionChecks.readsObjectOfStep(triggered(attacksSelf, delayed(nextEndStep, untapIt(triggerObject)))))
        assertFalse(DefinitionChecks.readsObjectOfStep(triggered(attacksSelf, untapIt(triggerObject))))
        assertFalse(DefinitionChecks.readsObjectOfStep(triggered(yourUpkeep, untapIt(equipped))))
        val problems = DefinitionChecks.problems(CardDefinition(Layout.Normal, listOf(FaceDefinition("Pcubesweep Step Watcher", abilities = listOf(atUpkeep)))))
        assertTrue(problems.any { "event role" in it }, problems.toString())
    }

    // ---- "it" after the enchanted permanent was named (CR 608.2c)

    // Never the Aura: in the next sentence, and in the trigger of a "When you do", which needs it to have been untapped (CR 603.12, 701.26b)
    @Test
    fun itAfterTheEnchantedPermanentIsThatPermanent() = card(
        name = "Mirewood Wrap",
        cost = "{1}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant permanent
            When this Aura enters, untap enchanted permanent. It gains haste until end of turn.
            At the beginning of your end step, untap enchanted permanent. When you do, it gains vigilance until end of turn.
        """,
    ) parsesTo abilities(
        enchant(permanentFilter),
        triggered(entersSelf, untapIt(enchanted), gains(enchanted, Keyword.Haste)),
        triggered(yourEndStep, doing(Effect.Untap(enchanted, bind = "done this way")),
            ifThen(Condition.NonEmpty("done this way"), reflexive(gains(enchanted, Keyword.Vigilance)))),
    )

    @Test
    fun afterWhenYouDoItIsTheEnchantedCreature() = card(
        name = "Gladewatch Mantle",
        cost = "{1}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            At the beginning of your end step, untap enchanted creature. When you do, it gains vigilance until end of turn.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(yourEndStep, doing(Effect.Untap(enchanted, bind = "done this way")),
            ifThen(Condition.NonEmpty("done this way"), reflexive(gains(enchanted, Keyword.Vigilance)))),
    )

    // ---- "When you do" after an action that may not have happened (CR 603.12, 603.2g, 614.6)

    private val done = "done this way"
    private val youGainTwo = reflexive(gainLife(2))
    private fun dealtTo(player: Players): Condition =
        Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Is(Players.Bound(done)), PlayerFilter.Is(player))), atLeast = 1)

    // CR 615.6, 614.9: only when the damage was dealt to you, neither prevented nor dealt to something else
    @Test
    fun whenYouDoAfterDamageYouMayHaveDealtToYou() = card(
        name = "Pcubesweep Duelist",
        cost = "{0}",
        type = "Creature — Human Assassin",
        pt = "3/2",
        text = "When this creature enters, you may have it deal 2 damage to you. When you do, it deals 4 damage to target creature.",
    ) parsesTo abilities(triggered(entersSelf, Step.May(listOf(
        doing(Effect.DealDamage(Recipients(players = Players.You), n(2), Objects.Self, postBind = done)),
        ifThen(dealtTo(Players.You), reflexive(damage(4, toObjects(target("creature"))), targets = listOf(slot("creature", creature)))),
    ), player = Players.You)))

    // CR 115.4, 615.6: the target may be a permanent or a player
    @Test
    fun whenYouDoAfterDamageToAnyTarget() = card(
        name = "Pcubesweep Ember",
        cost = "{0}",
        type = "Instant",
        text = "Pcubesweep Ember deals 3 damage to any target. When you do, you gain 2 life.",
    ) parsesTo abilities(spell(
        doing(Effect.DealDamage(toAny, n(3), Objects.Self, postBind = done)),
        ifThen(Condition.Or(listOf(
            Condition.Compare(Value.Count(Objects.Where(Objects.Bound(done), ObjectFilter.Is(target("any")))), Comparison.AtLeast, n(1)),
            dealtTo(Players.Target("any")),
        )), youGainTwo),
        targets = listOf(anyTarget),
    ))

    // CR 701.14b: only when they fought
    @Test
    fun whenYouDoAfterAFight() = card(
        name = "Pcubesweep Scrapper",
        cost = "{0}",
        type = "Creature — Human Warrior",
        pt = "4/4",
        text = "When this creature enters, you may have it fight target creature you don't control. When you do, you gain 2 life.",
    ) parsesTo abilities(triggered(entersSelf, Step.May(listOf(
        Step.Pay(steps = listOf(doing(Effect.Fight(Objects.EventObject(EventRole.After), target("creature")))), payer = Players.You, mandatory = true, bind = done),
        ifThen(Condition.Did(done), youGainTwo),
    ), player = Players.You), targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))))))

    // CR 701.26b, 122.1d: optional or not, chosen as it resolves, targeted or paid as a cost: only when it became untapped
    @Test
    fun whenYouDoAfterAnyUntapping() {
        card(name = "Pcubesweep Rally", cost = "{0}", type = "Instant", text = "You may untap target creature. When you do, you gain 2 life.") parsesTo abilities(spell(
            Step.May(listOf(doing(Effect.Untap(target("creature"), bind = done)), ifThen(Condition.NonEmpty(done), youGainTwo)), player = Players.You),
            targets = listOf(slot("creature", creature)),
        ))
        card(name = "Pcubesweep Coax", cost = "{0}", type = "Instant", text = "You may untap a tapped creature you control. When you do, you gain 2 life.") parsesTo abilities(spell(
            Step.Pay(Cost(listOf(CostPart.UntapObjects(CostObjects.Choose(creature, count = n(1)), bind = done))), payer = Players.You, bind = "paid"),
            ifThen(Condition.And(listOf(Condition.Did("paid"), Condition.NonEmpty(done))), youGainTwo),
        ))
        card(name = "Pcubesweep Stir", cost = "{0}", type = "Instant", text = "Untap up to two creatures. When you do, you gain 2 life.") parsesTo abilities(spell(
            Step.Choose(arcanum.api.Choice.Objects(creature, min = n(0), max = n(2)), bind = "untapped", chooser = Players.You),
            doing(Effect.Untap(Objects.Bound("untapped"), bind = done)),
            ifThen(Condition.NonEmpty(done), youGainTwo),
        ))
    }

    // CR 701.13a, 614.6: what a replacement effect sent elsewhere wasn't exiled; "If you do" asks only whether it was paid (CR 118.11, 118.12); of two ways to
    // pay, the exile is asked about only when it was the one chosen
    @Test
    fun whenYouDoAfterExilingACard() {
        fun exiles(bind: String?) = CostPart.Exile(CostObjects.Choose(cardFilter, count = n(1)), from = Zone.Graveyard, postBind = bind)
        val moved = "moved this way"
        card(name = "Pcubesweep Gleaning", cost = "{0}", type = "Instant", text = "You may exile a card from your graveyard. When you do, you gain 2 life.") parsesTo abilities(spell(
            Step.Pay(Cost(listOf(exiles(moved))), payer = Players.You, bind = "paid"),
            ifThen(paidInto(Zone.Exile), youGainTwo),
        ))
        card(name = "Pcubesweep Remit", cost = "{0}", type = "Instant", text = "You may exile a card from your graveyard. If you do, you gain 2 life.") parsesTo abilities(spell(
            Step.Pay(Cost(listOf(exiles(null))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), gainLife(2)),
        ))
        card(name = "Pcubesweep Ransom", cost = "{0}", type = "Instant", text = "You may pay {2} or exile a card from your graveyard. When you do, you gain 2 life.") parsesTo abilities(spell(
            Step.Pay(Cost(listOf(CostPart.OneOf(listOf(cost(mana("{2}")), cost(exiles(moved)))))), payer = Players.You, bind = "paid"),
            ifThen(Condition.And(listOf(Condition.Did("paid"), Condition.Or(listOf(Condition.Not(Condition.NonEmpty(moved)),
                Condition.Compare(Value.Count(Objects.Where(Objects.Bound(moved), inZone(Zone.Exile))), Comparison.AtLeast, n(1)))))), youGainTwo),
        ))
    }

    // CR 400.7, 603.12, 614.6: the card that returned keeps the name it had in exile, which the trigger asks for and "it" reads
    @Test
    fun whenYouDoAfterReturningTheExiledCard() {
        val exiled = Objects.Bound("exiled")
        card(name = "Pcubesweep Rebound", cost = "{1}{W}", type = "Sorcery",
            text = "Exile target creature you control, then return it to the battlefield under your control. When you do, put a +1/+1 counter on it.") parsesTo abilities(spell(
            move(target("creature"), Zone.Exile, postBind = "exiled"),
            move(exiled, Zone.Battlefield, postBind = "exiled", controller = Players.You).thisWay(),
            ifThen(Condition.NonEmpty("exiled"), reflexive(counters(exiled))),
            targets = listOf(slot("creature", creatureYouControl)),
        ))
    }

    // ---- "When a spell or ability an opponent controls causes you to discard this card" (CR 701.9a)

    private val opponentMakesYouDiscardThis = on(EventPattern.Discard(ObjectFilter.Is(Objects.Self), PlayerFilter.You, causedBy = opponents))

    // CR 400.7e: "it" is the new object where the discarded card went
    @Test
    fun theDiscardedCardReturnsAsTheCardItBecame() = card(
        name = "Quarrelwood Grazer",
        cost = "{5}{G}",
        type = "Creature — Beast",
        pt = "4/5",
        text = "When a spell or ability an opponent controls causes you to discard this card, return it to your hand.",
    ) parsesTo abilities(triggered(opponentMakesYouDiscardThis, move(Objects.EventObject(EventRole.After), Zone.Hand)))

    // CR 400.7e, 603.7c: the delayed trigger returns the card the discard put into your graveyard, while it is there
    @Test
    fun theDiscardedCardReturnsAtTheNextEndStep() = card(
        name = "Dunewrought Sentinel",
        cost = "{5}",
        type = "Artifact Creature — Golem",
        pt = "3/3",
        text = "When a spell or ability an opponent controls causes you to discard this card, return this card from your graveyard to the battlefield with a +1/+1 counter on it at the beginning of the next end step.",
    ) parsesTo abilities(
        triggered(opponentMakesYouDiscardThis,
            Step.Bind(Objects.EventObject(EventRole.After), "event object"),
            delayed(nextEndStep, doing(Effect.Move(Objects.Where(Objects.SelfAfter, inYourGraveyard()),
                Destination(Zone.Battlefield, counters = listOf(CountersToPut(p1p1, n(1)))))))),
    )

    // CR 608.2h, 115.10: "that player" controls the spell or ability that caused the discard, a role a discard has
    @Test
    fun thatPlayerControlsWhatCausedTheDiscard() = card(
        name = "Grudgebound Thinker",
        cost = "{2}{U}",
        type = "Creature — Human Wizard",
        pt = "1/3",
        text = "When a spell or ability an opponent controls causes you to discard this card, that player loses 5 life.",
    ) parsesTo abilities(triggered(opponentMakesYouDiscardThis, loseLife(5, Players.ControllerOf(Objects.EventObject(EventRole.Source)))))

    // ---- "shares a creature type with it" (CR 603.10a, 608.2h)

    private val restToTheBottom = doing(Effect.Move(Objects.Bound("rest"), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))
    private fun revealsAKinOf(it: Objects, trigger: Trigger): Ability = triggered(trigger, Step.May(listOf(
        doing(Effect.RevealUntil(and(creature, ObjectFilter.Shares(SharedQuality.CreatureType, it)), Players.You, n(1), reveal = true, foundBind = "found", restBind = "rest")),
        move(Objects.Bound("found"), Zone.Hand), restToTheBottom), player = Players.You))

    // The creature that died, as it last existed on the battlefield; the one that entered, as it is
    @Test
    fun sharingATypeWithACreatureThatDiedOrEntered() = card(
        name = "Den Recordkeeper",
        cost = "{2}{G}",
        type = "Creature — Human Scout",
        pt = "2/2",
        text = """
            Whenever another creature you control dies, you may reveal cards from the top of your library until you reveal a creature card that shares a creature type with it. Put that card into your hand and the rest on the bottom of your library in a random order.
            Whenever another creature you control enters, you may reveal cards from the top of your library until you reveal a creature card that shares a creature type with it. Put that card into your hand and the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        revealsAKinOf(Objects.EventObject(EventRole.Before), dies(and(another, creature, you))),
        revealsAKinOf(Objects.EventObject(EventRole.After), enters(and(another, creature, you))),
    )

    // ---- Numbers about "it"

    // CR 509.3c, 509.1g: the creatures blocking the enchanted creature, not the Aura
    @Test
    fun creaturesBlockingTheEnchantedCreature() {
        val blocking = Value.Times(count(and(creature, ObjectFilter.Blocking(triggerObject))), 2)
        card(
            name = "Mantle of the Ringed Boar",
            cost = "{1}{G}",
            type = "Enchantment — Aura",
            text = """
                Enchant creature
                Whenever enchanted creature becomes blocked, it gets +2/+2 until end of turn for each creature blocking it.
            """,
        ) parsesTo abilities(
            enchant(creature),
            triggered(on(EventPattern.BecomesBlocked(ObjectFilter.Is(enchanted), ObjectFilter.Any)),
                untilEndOfTurn(triggerObject, Mechanic.ModifyPowerToughness(blocking, blocking))),
        )
    }

    // CR 608.2c, 608.2h: "it" is the target, so the number is never this spell's own counters: unread rather than misread
    @Test
    fun countersOnItArentThisSpellsOwn() {
        val face = OracleParser.parse(card(
            name = "Chorus of Likeness",
            cost = "{2}{G}",
            type = "Sorcery",
            text = "Put a number of +1/+1 counters on target creature you control equal to the number of +1/+1 counters on it.",
        ))
        assertFalse("objects=Self" in face.abilities.toString(), face.abilities.toString())
    }
}
