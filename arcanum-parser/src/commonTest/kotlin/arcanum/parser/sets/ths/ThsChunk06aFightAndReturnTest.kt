package arcanum.parser.sets.ths

import arcanum.api.Ability
import arcanum.api.Color
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.DamageOccurrence
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** THS chunk 06a: fights, forced attacks, a spell another player copies, cards that come back at the next upkeep. */
class ThsChunk06aFightAndReturnTest {
    private val fights = "(Each deals damage equal to its power to the other.)"
    private val instantOrSorcery = or(instant, sorcery)

    // CR 603.7a, c (a delayed trigger for the turn about the first target, made before the fight), 701.14a; CR 115.1: two targets
    @Test
    fun feedTheHour() = card(
        name = "Feed the Hour",
        cost = "{2}{G}",
        type = "Sorcery",
        text = "Choose target creature an opponent controls. When that creature dies this turn, you gain 3 life. Target creature you control fights that creature. $fights",
    ) parsesTo abilities(
        spell(
            doing(Effect.CreateDelayedTrigger(dies(ObjectFilter.Is(target("creature"))), Instructions(steps = listOf(gainLife(3))), duration = Duration.EndOfTurn)),
            doing(Effect.Fight(target("second creature"), target("creature"))),
            targets = listOf(slot("creature", creatureOpponentControls), slot("second creature", creatureYouControl)),
        ),
    )

    // CR 105.2, 115.1, 701.14a
    @Test
    fun stalkTheStalker() = card(
        name = "Stalk the Stalker",
        cost = "{G}",
        type = "Sorcery",
        text = "Target green creature you control gets +2/+2 until end of turn. It fights target green creature an opponent controls.",
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 2, 2),
            doing(Effect.Fight(target("creature"), target("second creature"))),
            targets = listOf(slot("creature", and(green, creature, you)), slot("second creature", and(green, creature, opponents))),
        ),
    )
    private val green: ObjectFilter = ObjectFilter.OfColor(Color.Green)

    // CR 601.2c (none, one or two targets), 611.2c; CR 603.2, 510.2: the granted ability is each creature's own
    @Test
    fun meadowLesson() = card(
        name = "Meadow Lesson",
        cost = "{G}",
        type = "Instant",
        text = "Until end of turn, up to two target creatures you control each gain \"Whenever this creature deals combat damage to a player, draw a card.\"",
    ) parsesTo abilities(
        spell(
            gains(target("creature"), triggered(combatDamageToAPlayer, draw(1))),
            targets = listOf(slot("creature", creatureYouControl, min = 0, max = 2)),
        ),
    )

    // CR 508.1d (a requirement to attack, none to block), 611.2c (the creatures attacking as it resolves)
    @Test
    fun shoalwreckSiren() = card(
        name = "Shoalwreck Siren",
        cost = "{U}{B}",
        type = "Creature — Siren",
        pt = "1/2",
        text = """
            Flying
            {1}{U}: Target creature an opponent controls attacks this turn if able.
            {1}{B}, {T}: Attacking creatures get -1/-1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(manaCost("{1}{U}"), untilEndOfTurn(target("creature"), Mechanic.MustAttack()), targets = listOf(slot("creature", creatureOpponentControls))),
        activated(cost(mana("{1}{B}"), tap), pump(Objects.Each(and(attacking, creature)), -1, -1)),
    )

    // CR 700.2a (a mode for the activated ability), 401.4 (their owner orders the cards put on the bottom), 611.3a
    @Test
    fun bowOfTheReedwife() = card(
        name = "Bow of the Reedwife",
        cost = "{1}{G}{G}",
        type = "Legendary Enchantment Artifact",
        text = """
            Attacking creatures you control have deathtouch.
            {1}{G}, {T}: Choose one —
            • Put a +1/+1 counter on target creature.
            • Bow of the Reedwife deals 2 damage to target creature with flying.
            • You gain 3 life.
            • Put up to four target cards from your graveyard on the bottom of your library in any order.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Deathtouch), affects = Objects.Each(and(attacking, creature, you))),
        Ability.Activated(
            cost(mana("{1}{G}"), tap),
            Instructions(modes = modes(
                mode(counters(target("creature")), targets = listOf(slot("creature", creature))),
                mode(damage(2, toObjects(target("creature"))), targets = listOf(slot("creature", and(creature, ObjectFilter.HasKeyword(Keyword.Flying))))),
                mode(gainLife(3)),
                mode(move(target("cards"), Zone.Library, position = -1), targets = listOf(slot("cards", inYourGraveyard(cardFilter), min = 0, max = 4))),
            )),
            anyTime,
        ),
    )

    // CR 601.2h, 400.7j (the card the sacrificed creature became), 603.7a, c (one delayed trigger, both cards at once), 110.2a
    @Test
    fun bargainWithTheFerryman() = card(
        name = "Bargain with the Ferryman",
        cost = "{4}{B}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Choose target creature card in your graveyard. Return that card and the sacrificed card to the battlefield under your control at the beginning of your next upkeep. Exile Bargain with the Ferryman.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = Cost(listOf(CostPart.Sacrifice(CostObjects.Choose(creature, count = n(1)), postBind = "sacrificed card"))))),
        spell(
            delayed(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
                move(Objects.Union(listOf(target("card"), Objects.Bound("sacrificed card"))), Zone.Battlefield, controller = Players.You)),
            move(Objects.Self, Zone.Exile),
            targets = listOf(slot("card", inYourGraveyard(creature))),
        ),
    )

    // CR 707.10 (the player who puts the copy on the stack controls it), 707.10c (that player chooses its targets)
    @Test
    fun agoraCharlatan() = card(
        name = "Agora Charlatan",
        cost = "{2}{U}",
        type = "Creature — Human Wizard",
        pt = "2/3",
        text = "{2}{U}, {T}: The controller of target instant or sorcery spell copies it. That player may choose new targets for the copy.",
    ) parsesTo abilities(
        activated(cost(mana("{2}{U}"), tap),
            doing(Effect.CopySpell(target("spell"), controller = Players.ControllerOf(target("spell")), newTargets = true)),
            targets = listOf(slot("spell", and(instantOrSorcery, spellFilter)))),
    )

    // CR 603.2, 120.3a (you: this ability's controller); CR 113.7a
    @Test
    fun emberwineSatyr() = card(
        name = "Emberwine Satyr",
        cost = "{R}",
        type = "Creature — Satyr Shaman",
        pt = "2/1",
        text = """
            Whenever this creature is dealt damage, it deals that much damage to you.
            {1}{R}: This creature gets +1/+0 until end of turn and deals 1 damage to you.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self)), per = DamageOccurrence.Recipient)),
            damage(Value.EventAmount, toYou)),
        activated(manaCost("{1}{R}"), pump(Objects.Self, 1, 0), damage(1, toYou)),
    )
    private val toYou = Recipients(players = Players.You)

    // CR 608.2c, 508.1d: "that creature" is the one just dealt damage
    @Test
    fun gadflyLash() = card(
        name = "Gadfly Lash",
        cost = "{4}",
        type = "Artifact",
        text = "{2}, {T}: This artifact deals 1 damage to target creature. That creature attacks this turn if able.",
    ) parsesTo abilities(
        activated(cost(mana("{2}"), tap), damage(1, toObjects(target("creature"))), untilEndOfTurn(target("creature"), Mechanic.MustAttack()),
            targets = listOf(slot("creature", creature))),
    )
}
