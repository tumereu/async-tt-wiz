package arcanum.parser.sets.znr

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.none
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ZNR chunk 11: test-only cards (additional costs, casting limits, copies, cost changes, counters, tokens, damage, destroy, draw). Invented names, the real cards' oracle text. */
class ZnrChunk11CostsTest {
    private fun landFace(name: String, color: String) = card(
        name = name, cost = null, type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {$color}.
        """,
    ) to abilities(entersTapped, activated(cost(tap), add(ManaKind.Fixed(ManaCost.parse("{$color}")!!))))

    private val untilNextTurn = { objects: Objects, m: Mechanic -> Step.Do(Effect.ApplyMechanics(listOf(m), Affected.Objects(objects), Duration.UntilYourNextTurn)) }

    @Test
    fun kozuulWrath() = cardFaces(Layout.ModalDoubleFaced,
        card(name = "Kozuul's Wrath", cost = "{2}{R}", type = "Instant", text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Kozuul's Wrath deals damage equal to the sacrificed creature's power to any target.
        """) to abilities(
            static(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature, preBind = "sacrificed")))),
            spell(damage(power(Objects.Bound("sacrificed")), toAny), targets = listOf(anyTarget)),
        ),
        landFace("Kozuul's Hollow", "R"),
    )

    @Test
    fun throbbingChant() = card(name = "Throbbing Chant", cost = "{1}{R}", type = "Sorcery", text = """
        As an additional cost to cast this spell, discard a card.
        Draw two cards.
    """) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(discardACard))),
        spell(draw(2)),
    )

    @Test
    fun archonOfEldara() = card(name = "Archon of Eldara", cost = "{2}{W}", type = "Creature — Archon", pt = "2/3", text = """
        Flying
        Each player can't cast more than one spell each turn.
        Nonbasic lands your opponents control enter tapped.
    """) parsesTo abilities(
        Keyword.Flying,
        playerStatic(Mechanic.CantCast(ObjectFilter.Any), players = Players.Each(PlayerFilter.Any),
            condition = Condition.HappenedThisTurn(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.Is(Players.Affected)), atLeast = 1, measure = Measure.Events)),
        static(Mechanic.Replacement(EventPattern.ZoneChange(and(not(ObjectFilter.Super(Supertype.Basic)), land, opponents), to = Zone.Battlefield),
            modify = listOf(Modification.EntersTapped))),
    )

    @Test
    fun lithoformMotor() = card(name = "Lithoform Motor", cost = "{4}", type = "Legendary Artifact", text = """
        {2}, {T}: Copy target activated or triggered ability you control. You may choose new targets for the copy.
        {3}, {T}: Copy target instant or sorcery spell you control. You may choose new targets for the copy.
        {4}, {T}: Copy target permanent spell you control. (The copy becomes a token.)
    """) parsesTo abilities(
        activated(cost(mana("{2}"), tap), Step.Do(Effect.CopySpell(target("ability"), Players.You, newTargets = true)),
            targets = listOf(slot("ability", and(or(ObjectFilter.AbilityOf(AbilityKind.Activated), ObjectFilter.AbilityOf(AbilityKind.Triggered)), you)))),
        activated(cost(mana("{3}"), tap), Step.Do(Effect.CopySpell(target("spell"), Players.You, newTargets = true)),
            targets = listOf(slot("spell", and(or(instant, sorcery), spellFilter, you)))),
        activated(cost(mana("{4}"), tap), Step.Do(Effect.CopySpell(target("spell"), Players.You, newTargets = false)),
            targets = listOf(slot("spell", and(or(artifact, ObjectFilter.Type(CardType.Battle), creature, enchantment, ObjectFilter.Type(CardType.Planeswalker)), spellFilter, you)))),
    )

    @Test
    fun charixLookalike() = card(name = "Charix Lookalike", cost = "{2}{U}{U}", type = "Legendary Creature — Leviathan Crab", pt = "0/17", text = """
        Spells your opponents cast that target Charix Lookalike cost {2} more to cast.
        {3}: Charix Lookalike gets +X/-X until end of turn, where X is the number of Islands you control.
    """) parsesTo abilities(
        static(Mechanic.CostChange(and(spellFilter, opponents, ObjectFilter.Targets(Objects.Self)), CostChange.More(ManaCost.parse("{2}")!!, n(1)))),
        activated(cost(mana("{3}")), untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(count(and(sub("Island"), you)),
            Value.Times(count(and(sub("Island"), you)), -1)))),
    )

    @Test
    fun jwariReversal() = cardFaces(Layout.ModalDoubleFaced,
        card(name = "Jwari Reversal", cost = "{1}{U}", type = "Instant", text = "Counter target spell unless its controller pays {1}.") to abilities(spell(
            Step.Pay(manaCost("{1}"), payer = Players.ControllerOf(target("spell")), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(target("spell")))),
            targets = listOf(slot("spell", spellFilter)),
        )),
        landFace("Jwari Shoals", "U"),
    )

    @Test
    fun mendedHealer() = card(name = "Mended Healer", cost = "{3}{W}", type = "Creature — Kor Cleric", pt = "2/3", text = """
        Whenever you gain life for the first time each turn, create a 1/1 white Cat creature token.
        {2}{W}: Another target Cleric gains lifelink until end of turn.
    """) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.GainLife(PlayerFilter.You)), nthThisTurn = 1), create(creatureToken("Cat", listOf(Color.White), 1, 1))),
        activated(cost(mana("{2}{W}")), gains(target("Cleric"), Keyword.Lifelink), targets = listOf(slot("Cleric", and(another, sub("Cleric"))))),
    )

    @Test
    fun emeralSummons() = cardFaces(Layout.ModalDoubleFaced,
        card(name = "Emeral's Summons", cost = "{4}{W}{W}{W}", type = "Sorcery",
            text = "Create two 4/4 white Angel Warrior creature tokens with flying. Non-Angel creatures you control gain indestructible until your next turn.") to abilities(spell(
            create(creatureToken("Angel Warrior", listOf(Color.White), 4, 4, listOf(Keyword.Flying)), n(2)),
            untilNextTurn(Objects.Each(and(not(sub("Angel")), creature, you)), has(Keyword.Indestructible)),
        )),
        payLifeLand("Emeral Highlands", "W"),
    )

    @Test
    fun kabiraStrike() = cardFaces(Layout.ModalDoubleFaced,
        card(name = "Kabira Strike", cost = "{1}{W}", type = "Instant",
            text = "Kabira Strike deals damage equal to the number of creatures you control to target creature or planeswalker.") to abilities(
            spell(damage(count(creatureYouControl), toObjects(target("permanent"))), targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker))))),
        ),
        landFace("Kabira Flats", "W"),
    )

    @Test
    fun moltenBurst() = card(name = "Molten Burst", cost = "{2}{R}", type = "Instant", text = """
        Choose one —
        • Molten Burst deals 2 damage to target creature or planeswalker.
        • Destroy target artifact.
    """) parsesTo abilities(modal(
        mode(damage(2, toObjects(target("permanent"))), targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker))))),
        mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
    ))

    @Test
    fun rockfallSorcerer() = card(name = "Rockfall Sorcerer", cost = "{3}{R}", type = "Creature — Human Wizard Sorcerer", pt = "3/3",
        text = "Whenever you cast an instant, sorcery, or Wizard spell, this creature deals 1 damage to any target.") parsesTo abilities(triggered(youCast(or(instant, sorcery, sub("Wizard"))), damage(1, toAny), targets = listOf(anyTarget)))

    @Test
    fun scouringBlaze() = card(name = "Scouring Blaze", cost = "{1}{R}", type = "Sorcery", text = """
        Destroy target land. Its controller may search their library for a basic land card, put it onto the battlefield tapped, then shuffle.
        Draw a card.
    """) parsesTo abilities(spell(
        destroy(target("land")),
        Step.May(listOf(
            Step.Do(Effect.Search(Players.ControllerOf(target("land")), basicLand(), max = n(1), zones = listOf(Zone.Library), bind = "found", searcher = Players.ControllerOf(target("land")))),
            Step.Do(Effect.Move(Objects.Bound("found"), Destination(Zone.Battlefield, tapped = true, controller = Players.ControllerOf(target("land"))))),
            Step.Do(Effect.Shuffle(Players.ControllerOf(target("land")))),
        ), player = Players.ControllerOf(target("land"))),
        draw(1),
        targets = listOf(slot("land", land)),
    ))

    @Test
    fun ondoReversal() = cardFaces(Layout.ModalDoubleFaced,
        card(name = "Ondo Reversal", cost = "{6}{W}{W}", type = "Sorcery", text = "Destroy all nonland permanents.") to abilities(spell(destroy(Objects.Each(and(nonland, permanentFilter))))),
        landFace("Ondo Heights", "W"),
    )

    @Test
    fun farseerAdept() = card(name = "Farseer Adept", cost = "{2}{W}", type = "Creature — Kor Wizard", pt = "3/3",
        text = "When this creature enters, you and target opponent each draw a card.") parsesTo abilities(triggered(entersSelf, doing(Effect.Draw(Players.Each(PlayerFilter.Or(listOf(PlayerFilter.You, PlayerFilter.Is(Players.Target("opponent"))))), n(1))),
        targets = listOf(targetOpponent)))

    @Test
    fun relicPhial() = card(name = "Relic Phial", cost = "{3}", type = "Artifact", text = """
        {2}, {T}, Sacrifice a creature: Draw a card.
        As long as you control a Cleric, this artifact has "Whenever a creature you control dies, each opponent loses 1 life and you gain 1 life."
    """) parsesTo abilities(
        activated(cost(mana("{2}"), tap, sacrificeA(creature)), draw(1)),
        static(Mechanic.GainAbilities(listOf(triggered(on(EventPattern.ZoneChange(creatureYouControl, from = Zone.Battlefield, to = Zone.Graveyard)),
            loseLife(1, Players.Each(PlayerFilter.Opponent)), gainLife(1)))),
            condition = Condition.Exists(and(sub("Cleric"), you), atLeast = 1)),
    )

    @Test
    fun skyriderWizard() = card(name = "Skyrider Wizard", cost = "{2}{U}", type = "Creature — Human Wizard", pt = "2/2", text = """
        Flying
        Whenever you cast an instant, sorcery, or Wizard spell, you may draw a card. If you do, discard a card.
    """) parsesTo abilities(
        Keyword.Flying,
        triggered(youCast(or(instant, sorcery, sub("Wizard"))),
            Step.Pay(steps = listOf(draw(1)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), discard(1))),
    )
}
