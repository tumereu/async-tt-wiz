package arcanum.parser.sets.iko

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** IKO chunk 12: draw, extra land plays, gained abilities, life gain and looking at the top of the library. Invented names, the real cards' oracle text. */
class IkoChunk12DrawGainLifeLookTest {
    private val humanSoldier = creatureToken("Human Soldier", listOf(Color.White), 1, 1)

    // CR 603.2 (upkeep trigger), 700.4 (greatest = no other has more), 122.1 (counter), 608.2c ("otherwise")
    @Test
    fun primalEmpathy() = card(
        name = "Primal Harmony", cost = "{1}{G}{U}", type = "Enchantment",
        text = """
At the beginning of your upkeep, draw a card if you control a creature with the greatest power among creatures on the battlefield. Otherwise, put a +1/+1 counter on a creature you control.
""",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
        ifThen(Condition.Exists(and(creature, you, ObjectFilter.Power(Comparison.AtLeast, Value.Of(NumericProperty.Power, Objects.Each(creature), Combine.Greatest))), 1),
            draw(1),
            otherwise = listOf(Step.Choose(Choice.Objects(and(creature, you), n(1), n(1)), bind = "chosen", chooser = Players.You), counters(Objects.Bound("chosen"))))),
    )

    // CR 603.2, 121.1, 502.3 + 614.1 (does not untap during the next untap step), 602.2 (sacrifice as cost)
    @Test
    fun sleeperDart() = card(
        name = "Drowsy Dart", cost = "{2}", type = "Artifact",
        text = """
When this artifact enters, draw a card.
{T}, Sacrifice this artifact: Target creature doesn't untap during its controller's next untap step.
""",
    ) parsesTo abilities(
        triggered(entersSelf, draw(1)),
        activated(cost(tap, sacrificeSelf),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creature"))))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 603.2, 601.2i (cast trigger), 121.1: a spell that is not a creature spell
    @Test
    fun whirlwind() = card(
        name = "Gale of Thought", cost = "{1}{U}{R}{W}", type = "Enchantment",
        text = """
Whenever you cast a noncreature spell, draw a card.
""",
    ) parsesTo abilities(
        triggered(youCast(noncreatureSpell), draw(1)),
    )

    // CR 305.2 (additional land play), 603.2, 121.1, 701.9a (discard your hand: every card in it)
    @Test
    fun songOfCreation() = card(
        name = "Hymn of Making", cost = "{1}{G}{U}{R}", type = "Enchantment",
        text = """
You may play an additional land on each of your turns.
Whenever you cast a spell, draw two cards.
At the beginning of your end step, discard your hand.
""",
    ) parsesTo abilities(
        playerStatic(Mechanic.ExtraLandPlays(1)),
        triggered(youCast(ObjectFilter.Any), draw(2)),
        triggered(stepBegins(TurnStep.End, PlayerFilter.You),
            doing(Effect.Discard(Players.You, n(1), ObjectFilter.Any, objects = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))))),
    )

    // CR 113.6, 604.1, 613.1f (granting an ability to creatures with vigilance), 702.20 (vigilance), 701.26a (tap)
    @Test
    fun frondland() = card(
        name = "Thornland Felidar", cost = "{2}{G}{W}", type = "Creature — Cat Beast", pt = "3/5",
        text = """
Vigilance
Creatures you control with vigilance have "{1}, {T}: Tap target creature."
""",
    ) parsesTo abilities(
        Keyword.Vigilance,
        static(has(activated(cost(mana("{1}"), tap), tapIt(target("creature")), targets = listOf(slot("creature", creature)))),
            affects = Objects.Each(and(creature, you, kw(Keyword.Vigilance)))),
    )

    // CR 613.1f, 702.12 (indestructible), 205.3 (Human), 205.4 (legendary), 701.13 (exile), 111.1 (token), 608.2c (if it was a creature card)
    @Test
    fun enforcer() = card(
        name = "Warden's Enforcer", cost = "{W}{B}", type = "Creature — Human Soldier", pt = "2/3",
        text = """
Legendary Humans you control have indestructible.
{2}{W}{B}: Exile target card from a graveyard. If it was a creature card, create a 1/1 white Human Soldier creature token.
""",
    ) parsesTo abilities(
        static(has(Keyword.Indestructible), affects = Objects.Each(and(legendary, sub("Human"), you))),
        activated(cost(mana("{2}{W}{B}")),
            move(target("card"), Zone.Exile, postBind = "exiled"),
            ifThen(Condition.ObjectMatches(Objects.Bound("exiled"), creature), create(humanSoldier)),
            targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard))))),
    )

    // CR 702.9 (flying), 613.1f, 601.2f (extra cost for spells that target it), 113.6
    @Test
    fun skybonder() = card(
        name = "Jolly Skybonder", cost = "{1}{W/U}{W/U}", type = "Creature — Human Wizard", pt = "2/2",
        text = """
Flying
Creatures you control with flying have "Spells your opponents cast that target this creature cost {2} more to cast."
""",
    ) parsesTo abilities(
        Keyword.Flying,
        static(has(static(Mechanic.CostChange(and(spellFilter, opponents, ObjectFilter.Targets(objects = Objects.Self)),
            CostChange.More(ManaCost.parse("{2}")!!, n(1))))),
            affects = Objects.Each(and(creature, you, kw(Keyword.Flying)))),
    )

    // CR 702.8a + 604.1 (flash while you control a permanent with flash), 118.8 + 601.2b (additional cost), 701.8 (destroy)
    @Test
    fun mutual() = card(
        name = "Shared Ruin", cost = "{B}", type = "Sorcery",
        text = """
This spell has flash as long as you control a permanent with flash.
As an additional cost to cast this spell, sacrifice a creature.
Destroy target creature.
""",
    ) parsesTo abilities(
        static(has(Keyword.Flash), condition = Condition.Exists(and(permanentFilter, kw(Keyword.Flash), you), 1)),
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature)))),
        spell(destroy(target("creature")), targets = listOf(slot("creature", creature))),
    )

    // CR 702.19 (trample), 613.1f, 510.1c + 702.19 (assigns damage as though it weren't blocked)
    @Test
    fun proud() = card(
        name = "Haughty Wildbonder", cost = "{2}{R/G}{R/G}", type = "Creature — Human Warrior", pt = "4/3",
        text = """
Trample
Creatures you control with trample have "You may have this creature assign its combat damage as though it weren't blocked."
""",
    ) parsesTo abilities(
        Keyword.Trample,
        static(has(static(Mechanic.AssignsDamageAsThoughUnblocked)),
            affects = Objects.Each(and(creature, you, kw(Keyword.Trample)))),
    )

    // CR 702.4 (double strike), 611.3a + 613.1f (as long as), 207.2c
    @Test
    fun spelleater() = card(
        name = "Spellgobbler Wolverine", cost = "{2}{R}", type = "Creature — Wolverine", pt = "3/2",
        text = """
This creature has double strike as long as there are three or more instant and/or sorcery cards in your graveyard.
""",
    ) parsesTo abilities(
        static(has(Keyword.DoubleStrike), condition = Condition.Exists(inYourGraveyard(or(instant, sorcery)), 3)),
    )

    // CR 702.20, 603.2, 119.1 (gain 1 life for each creature with vigilance)
    @Test
    fun alert() = card(
        name = "Watchful Heedbonder", cost = "{1}{G/W}{G/W}", type = "Creature — Human Scout", pt = "2/4",
        text = """
Vigilance
At the beginning of your end step, you gain 1 life for each creature you control with vigilance.
""",
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(stepBegins(TurnStep.End, PlayerFilter.You),
            doing(Effect.GainLife(Players.You, count(and(creature, you, kw(Keyword.Vigilance)))))),
    )

    // CR 602.2, 118.3 (sacrifice as cost), 608.2h (last known toughness of the sacrificed creature), 119.1, 121.1
    @Test
    fun bushmeat() = card(
        name = "Gamemeat Poacher", cost = "{3}{B}", type = "Creature — Human Soldier", pt = "2/4",
        text = """
{1}, {T}, Sacrifice another creature: You gain life equal to the sacrificed creature's toughness. Draw a card.
""",
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap, sacrificeA(and(another, creature), preBind = "sacrificed")),
            doing(Effect.GainLife(Players.You, toughness(Objects.Bound("sacrificed")))), draw(1)),
    )

    // CR 119.1, 120.3, 121.1, 115.1 (two targets), 608.2c (in order)
    @Test
    fun ultimatum() = card(
        name = "Stirring Ultimatum", cost = "{U}{U}{R}{R}{R}{W}{W}", type = "Sorcery",
        text = """
Target player gains 5 life, Stirring Ultimatum deals 5 damage to any target, then you draw five cards.
""",
    ) parsesTo abilities(
        spell(doing(Effect.GainLife(Players.Target("player"), n(5))), damage(5, toAny), draw(5),
            targets = listOf(targetPlayer.copy(name = "player"), anyTarget)),
    )

    // CR 700.2 (modes), 119.1, 701.8 (destroy), 122.1
    @Test
    fun lightOfHope() = card(
        name = "Ray of Hope", cost = "{W}", type = "Instant",
        text = """
Choose one —
• You gain 4 life.
• Destroy target enchantment.
• Put a +1/+1 counter on target creature.
""",
    ) parsesTo abilities(
        modal(mode(gainLife(4)),
            mode(destroy(target("enchantment")), targets = listOf(slot("enchantment", enchantment))),
            mode(counters(target("creature")), targets = listOf(slot("creature", creature)))),
    )

    // CR 701.20 (look/reveal), 401.4 (the rest on the bottom in any order), 400.3
    @Test
    fun adventurous() = card(
        name = "Eager Impulse", cost = "{G}", type = "Sorcery",
        text = """
Look at the top three cards of your library. You may reveal a creature or land card from among them and put it into your hand. Put the rest on the bottom of your library in any order.
""",
    ) parsesTo abilities(
        spell(doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(3), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(or(creature, land), n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))), move(Objects.Bound("chosen"), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Zone.Library, position = -1)),
    )

    // CR 701.20, 401.4: any number of creature cards (none is allowed)
    @Test
    fun lead() = card(
        name = "Lead the Charge", cost = "{2}{G}", type = "Sorcery",
        text = """
Look at the top five cards of your library. You may reveal any number of creature cards from among them and put the revealed cards into your hand. Put the rest on the bottom of your library in any order.
""",
    ) parsesTo abilities(
        spell(doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(5), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(creature, n(0), null, from = Objects.Bound("seen")), bind = "revealed", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("revealed"))), move(Objects.Bound("revealed"), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("revealed")), Zone.Library, position = -1)),
    )

}
