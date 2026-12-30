package arcanum.parser.sets.frf

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.AttackTarget
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Mode
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** FRF chunk 09: permanents of either of two colors, creatures entering with a counter or an effect, and cards moved, revealed, sacrificed, tapped and
 * untapped. */
class FrfChunk09ColorsModesAndMovesTest {
    private val creatureSlot = slot("creature", creature)
    private val warrior: ObjectFilter = sub("Warrior")
    private val dragon: ObjectFilter = sub("Dragon")

    /** "you control a <color> or <color> permanent" */
    private fun youControlOneOf(first: Color, second: Color): Condition =
        Condition.Exists(and(or(ObjectFilter.OfColor(first), ObjectFilter.OfColor(second)), permanentFilter, you), atLeast = 1)

    /** "When this creature enters, choose one — • Put a +1/+1 counter on this creature. • [other]" (CR 700.2b) */
    private fun counterOr(other: Mode): Ability = Ability.Triggered(entersSelf, Instructions(modes = modes(mode(counters(Objects.Self)), other)))

    // ---- Draw

    // CR 603.4: an "if" after the effect is checked only as the ability resolves; tied creatures all have the greatest toughness, whoever controls them
    @Test
    fun oakhideBeastcaller() = card(
        name = "Oakhide Beastcaller",
        cost = "{2}{G}",
        type = "Creature — Dog Shaman",
        pt = "2/1",
        text = "At the beginning of your upkeep, draw a card if you control the creature with the greatest toughness or tied for the greatest toughness.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            ifThen(Condition.Exists(and(creature, you, ObjectFilter.Toughness(Comparison.AtLeast,
                Value.Of(NumericProperty.Toughness, Objects.Each(creature), Combine.Greatest))), atLeast = 1), draw(1))),
    )

    // CR 603.4 (an intervening "if"), 118.12 (the discard is a cost paid as the ability resolves)
    @Test
    fun itinerantPrizefighter() = card(
        name = "Itinerant Prizefighter",
        cost = "{1}{W}",
        type = "Creature — Human Monk",
        pt = "3/1",
        text = "Whenever this creature deals combat damage to a player, if you control a blue or red permanent, you may discard a card. If you do, draw a card.",
    ) parsesTo abilities(
        triggered(combatDamageToAPlayer,
            Step.Pay(cost(discardACard), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), draw(1)),
            interveningIf = youControlOneOf(Color.Blue, Color.Red)),
    )

    // ---- Control and abilities

    // CR 701.12b, 205.2a: two different permanents, lands too, whoever controls them
    @Test
    fun tradedAllegiances() = card(
        name = "Traded Allegiances",
        cost = "{5}{U}",
        type = "Sorcery",
        text = "Exchange control of two target permanents that share a card type. (Artifact, creature, enchantment, land, and planeswalker are card types.)",
    ) parsesTo abilities(
        spell(doing(Effect.ExchangeControl(target("permanent"), target("other permanent"))), targets = listOf(
            slot("permanent", permanentFilter),
            slot("other permanent", and(permanentFilter, ObjectFilter.Shares(SharedQuality.CardType, target("permanent")))).copy(distinctFrom = listOf("permanent")))),
    )

    // CR 611.3a, 105.2
    @Test
    fun longroadKinWarden() = card(
        name = "Longroad Kin-Warden",
        cost = "{3}{G}",
        type = "Creature — Human Warrior",
        pt = "3/3",
        text = "This creature has lifelink as long as you control a white or black permanent.",
    ) parsesTo abilities(static(has(Keyword.Lifelink), condition = youControlOneOf(Color.White, Color.Black)))

    // CR 611.3a, 613.1f, 613.4c: both parts have the condition
    @Test
    fun skirmishBrawler() = card(
        name = "Skirmish Brawler",
        cost = "{1}{B}",
        type = "Creature — Orc Warrior",
        pt = "2/2",
        text = "As long as you control a red or white permanent, this creature gets +1/+0 and has first strike.",
    ) parsesTo abilities(static(pt(1, 0), has(Keyword.FirstStrike), condition = youControlOneOf(Color.Red, Color.White)))

    // CR 509.1b: this creature with or without a counter, each other one only with a +1/+1 counter
    @Test
    fun vanguardAurochs() = card(
        name = "Vanguard Aurochs",
        cost = "{4}{G}",
        type = "Creature — Beast",
        pt = "3/4",
        text = """
            This creature can't be blocked by more than one creature.
            Each creature you control with a +1/+1 counter on it can't be blocked by more than one creature.
        """,
    ) parsesTo abilities(
        static(Mechanic.MaximumBlockers(1)),
        static(Mechanic.MaximumBlockers(1), affects = Objects.Each(and(creature, you, ObjectFilter.HasCounter(p1p1, atLeast = 1)))),
    )

    // CR 603.6a, 701.3a: "it" is the creature that entered
    @Test
    fun bladeOfTheExaltedName() = card(
        name = "Blade of the Exalted Name",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +3/+2.
            Whenever a legendary creature you control enters, you may attach this Equipment to it.
            Equip {4} ({4}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(3, 2), affects = Objects.AttachedTo(Objects.Self)),
        triggered(enters(and(legendary, creature, you)),
            Step.May(listOf(doing(Effect.Attach(Objects.Self, toObjects(Objects.EventObject(EventRole.After))))), Players.You)),
        Keyword.Equip(manaCost("{4}")),
    )

    // ---- Moves

    // CR 118.12 (paid as the ability resolves, the target chosen before), 107.4e (hybrid mana), 508.4 (its controller chooses what it's attacking)
    @Test
    fun anzhaGrinningAtTheGrave() = card(
        name = "Anzha, Grinning at the Grave",
        cost = "{2}{R}",
        type = "Legendary Creature — Human Warrior",
        pt = "3/2",
        text = """
            First strike
            Whenever Anzha attacks, you may pay {W/B}{W/B}. If you do, return target creature card with power 2 or less from your graveyard to the battlefield tapped and attacking.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        triggered(attacksSelf,
            Step.Pay(cost(mana("{W/B}{W/B}")), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"),
                doing(Effect.Move(target("card"), Destination(Zone.Battlefield, tapped = true, attacking = AttackTarget.Chosen)))),
            targets = listOf(slot("card", inYourGraveyard(creature, power(Comparison.AtMost, 2))))),
    )

    // CR 608.2d: chosen as the ability resolves, not a target
    @Test
    fun burrowLurkingKrotiq() = card(
        name = "Burrow-Lurking Krotiq",
        cost = "{5}{G}",
        type = "Creature — Insect",
        pt = "5/5",
        text = """
            Trample
            When this creature enters, return another creature you control to its owner's hand.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(entersSelf,
            Step.Choose(Choice.Objects(and(another, creatureYouControl), n(1), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand)),
    )

    // CR 400.7j: "it" is the permanent the card became
    @Test
    fun dreadfulRousing() = card(
        name = "Dreadful Rousing",
        cost = "{4}{B}",
        type = "Sorcery",
        text = "Return target creature card from your graveyard to the battlefield. If it's a Dragon, put two +1/+1 counters on it.",
    ) parsesTo abilities(
        spell(
            move(target("card"), Zone.Battlefield, postBind = "moved-card"),
            ifThen(Condition.ObjectMatches(Objects.Bound("moved-card"), dragon), counters(Objects.Bound("moved-card"), 2)),
            targets = listOf(slot("card", inYourGraveyard(creature)))),
    )

    // CR 513.1 ("the end step": every turn's), 701.24a: its owner's library, whoever controls it
    @Test
    fun stormshriekWyrmling() = card(
        name = "Stormshriek Wyrmling",
        cost = "{4}{R}",
        type = "Creature — Dragon",
        pt = "5/5",
        text = """
            Flying, trample, haste
            At the beginning of the end step, this creature's owner shuffles it into their library.
        """,
    ) parsesTo abilities(
        Keyword.Flying, Keyword.Trample, Keyword.Haste,
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any), move(Objects.Self, Zone.Library), doing(Effect.Shuffle(Players.OwnerOf(Objects.Self)))),
    )

    // CR 603.2 (one ability, triggering on this creature and on each other Warrior), 118.12
    @Test
    fun clanlessWoeTaker() = card(
        name = "Clanless Woe-Taker",
        cost = "{W}",
        type = "Creature — Human Warrior",
        pt = "2/1",
        text = "Whenever this creature or another Warrior you control enters, you may exile target creature card from a graveyard. If you do, you gain 1 life.",
    ) parsesTo abilities(
        triggered(enters(or(ObjectFilter.Is(Objects.Self), and(another, warrior, you))),
            Step.Pay(steps = listOf(move(target("card"), Zone.Exile, postBind = "exiled")), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), gainLife(1)),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard))))),
    )

    // CR 608.2h, 707.2: "that creature" is the target as it last existed on the battlefield (an audit's doubt, a false alarm: played in
    // FrfChunk09ColorsModesAndMovesScenariosTest)
    @Test
    fun usurpTheShape() = card(
        name = "Usurp the Shape",
        cost = "{4}{U}{U}",
        type = "Instant",
        text = "Return target creature to its owner's hand. You create a token that's a copy of that creature.",
    ) parsesTo abilities(
        spell(
            move(target("creature"), Zone.Hand),
            create(TokenSpec.CopyOf(target("creature"))),
            targets = listOf(creatureSlot)),
    )

    // ---- "Choose one": a +1/+1 counter or something else (CR 700.2b)

    // CR 701.23a, 701.24b: the found card isn't shuffled, and goes on top
    @Test
    fun trailwiseDogGuide() = card(
        name = "Trailwise Dog-Guide",
        cost = "{1}{G}",
        type = "Creature — Dog Scout",
        pt = "1/1",
        text = """
            When this creature enters, choose one —
            • Put a +1/+1 counter on this creature.
            • Search your library for a basic land card, reveal it, then shuffle and put that card on top.
        """,
    ) parsesTo abilities(
        counterOr(mode(
            search(basicLand(), reveal = true),
            doing(Effect.Shuffle(Players.You, except = Objects.Bound("found"))),
            move(Objects.Bound("found"), Zone.Library, position = 0))),
    )

    @Test
    fun cloudpathSurveyor() = card(
        name = "Cloudpath Surveyor",
        cost = "{3}{U}{U}",
        type = "Creature — Bird Scout",
        pt = "2/2",
        text = """
            Flying
            When this creature enters, choose one —
            • Put a +1/+1 counter on this creature.
            • Return target creature to its owner's hand.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        counterOr(mode(move(target("creature"), Zone.Hand), targets = listOf(creatureSlot))),
    )

    @Test
    fun contraryOgre() = card(
        name = "Contrary Ogre",
        cost = "{5}{R}",
        type = "Creature — Ogre Warrior",
        pt = "3/5",
        text = """
            When this creature enters, choose one —
            • Put a +1/+1 counter on this creature.
            • Destroy target artifact.
        """,
    ) parsesTo abilities(
        counterOr(mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact)))),
    )

    // CR 120.3, 608.2i: the creature is the object the damage was dealt to, by any source (an audit's doubt, a false alarm: played in
    // FrfChunk09ColorsModesAndMovesScenariosTest)
    @Test
    fun cowledKnifehand() = card(
        name = "Cowled Knifehand",
        cost = "{2}{B}",
        type = "Creature — Human Assassin",
        pt = "1/2",
        text = """
            When this creature enters, choose one —
            • Put a +1/+1 counter on this creature.
            • Destroy target creature that was dealt damage this turn.
        """,
    ) parsesTo abilities(
        counterOr(mode(destroy(target("creature")), targets = listOf(slot("creature", and(creature,
            ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Any, RecipientFilter()), role = EventRole.Object)))))),
    )

    @Test
    fun duneMarchOutcast() = card(
        name = "Dune-March Outcast",
        cost = "{2}{W}",
        type = "Creature — Human Warrior",
        pt = "2/1",
        text = """
            When this creature enters, choose one —
            • Put a +1/+1 counter on this creature.
            • Create a 1/1 white Spirit creature token with flying.
        """,
    ) parsesTo abilities(
        counterOr(mode(create(creatureToken("Spirit", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Flying))))),
    )

    // ---- Counters, a hand revealed, sacrifices

    // CR 122.1, 608.2h: the counters counted as the ability resolves
    @Test
    fun scrollOfTheOldMasters() = card(
        name = "Scroll of the Old Masters",
        cost = "{2}",
        type = "Artifact",
        text = """
            Whenever you cast a noncreature spell, put a lore counter on this artifact.
            {3}, {T}: Target creature you control gets +1/+1 until end of turn for each lore counter on this artifact.
        """,
    ) parsesTo Value.Of(NumericProperty.Counters(CounterKind.Lore), Objects.Self, Combine.Single).let { lore ->
        abilities(
            triggered(youCast(noncreatureSpell), counters(Objects.Self, 1, CounterKind.Lore)),
            activated(cost(mana("{3}"), tap), untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(lore, lore)),
                targets = listOf(slot("creature", creatureYouControl))),
        )
    }

    // CR 701.20a, 701.9a; 608.2c: the life is lost whether or not a card was discarded
    @Test
    fun envoyToTheWastes() {
        val opponent = Players.Target("opponent")
        card(
            name = "Envoy to the Wastes",
            cost = "{2}{B}",
            type = "Sorcery",
            text = "Target opponent reveals their hand. You choose a nonland card from it. That player discards that card. If you control a Warrior, that player loses 2 life.",
        ) parsesTo abilities(
            spell(
                doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(opponent)))), bind = "revealed")),
                Step.Choose(Choice.Objects(nonland, n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
                doing(Effect.Discard(opponent, objects = Objects.Bound("chosen"), count = n(1), filter = ObjectFilter.Any)),
                ifThen(Condition.Exists(and(warrior, you), atLeast = 1), loseLife(2, opponent)),
                targets = listOf(targetOpponent)),
        )
    }

    // CR 701.21a, 603.6c, 603.10a
    @Test
    fun goblinPowderCask() = card(
        name = "Goblin Powder Cask",
        cost = "{4}",
        type = "Artifact",
        text = """
            At the beginning of your upkeep, sacrifice this artifact.
            When this artifact is put into a graveyard from the battlefield, it deals 3 damage to any target.
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), sacrificeIt),
        triggered(diesSelf, damage(3, toAny), targets = listOf(anyTarget)),
    )

    // CR 105.2: one or more colors is not colorless
    @Test
    fun constructOfTheSpiritDragon() = card(
        name = "Construct of the Spirit Dragon",
        cost = "{4}",
        type = "Artifact Creature — Construct",
        pt = "4/5",
        text = "When this creature enters, sacrifice a permanent that's one or more colors.",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Choose(Choice.Objects(and(permanentFilter, not(ObjectFilter.Colorless), you), n(1), n(1)), bind = "sacrificed", chooser = Players.You),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed")))),
    )

    // ---- Tap and untap

    // CR 508.3a (each Dragon declared as an attacker, this one too), 502.3
    @Test
    fun orjutaiWintersSoul() = card(
        name = "Orjutai, Winter's Soul",
        cost = "{5}{W}{U}",
        type = "Legendary Creature — Dragon",
        pt = "5/6",
        text = """
            Flying, vigilance
            Whenever a Dragon you control attacks, tap target nonland permanent an opponent controls. That permanent doesn't untap during its controller's next untap step.
        """,
    ) parsesTo abilities(
        Keyword.Flying, Keyword.Vigilance,
        triggered(on(EventPattern.Attack(and(dragon, you))),
            tapIt(target("permanent")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("permanent")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("permanent"))))),
            targets = listOf(slot("permanent", and(nonland, permanentFilter, opponents)))),
    )

    // CR 608.2c: one spell, its paragraphs in order
    @Test
    fun pointOfPressure() = card(
        name = "Point of Pressure",
        cost = "{1}{W}",
        type = "Instant",
        text = """
            Tap target creature.
            Draw a card.
        """,
    ) parsesTo abilities(spell(tapIt(target("creature")), draw(1), targets = listOf(creatureSlot)))

    @Test
    fun regainFocus() = card(
        name = "Regain Focus",
        cost = "{1}{U}",
        type = "Instant",
        text = """
            Untap target creature.
            Draw a card.
        """,
    ) parsesTo abilities(spell(untapIt(target("creature")), draw(1), targets = listOf(creatureSlot)))
}
