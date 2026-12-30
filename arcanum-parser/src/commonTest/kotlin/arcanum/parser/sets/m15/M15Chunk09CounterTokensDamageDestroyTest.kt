package arcanum.parser.sets.m15

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.DamageOccurrence
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Measure
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.atOnce
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2015 chunk 09: countering, tokens made by triggers and abilities, damage, and destroying a whole group. The cards are invented, with the
 * real cards' oracle text. */
class M15Chunk09CounterTokensDamageDestroyTest {
    private val wasp = creatureToken("Insect", listOf(Color.Green), 1, 1, listOf(Keyword.Flying, Keyword.Deathtouch))
    private val beast = creatureToken("Beast", listOf(Color.Green), 3, 3)
    private val exileFromGraveyard: CostPart = CostPart.Exile(CostObjects.Self, from = Zone.Graveyard)
    private val playerOrPlaneswalker = TargetSlot("player or planeswalker", TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Any),
        min = n(1), max = n(1))
    private fun controlledBy(players: Players): ObjectFilter = ObjectFilter.ControlledBy(PlayerFilter.Is(players))

    // CR 603.2, 118.12: whoever controls the spell or ability pays, or it is countered
    @Test
    fun repulsingSliver() = card(
        name = "Repulsing Sliver",
        cost = "{1}{U}",
        type = "Creature — Sliver",
        pt = "1/1",
        text = "Whenever a Sliver creature you control becomes the target of a spell or ability an opponent controls, counter that spell or ability " +
            "unless its controller pays {2}.",
    ) parsesTo abilities(
        triggered(on(EventPattern.BecomesTarget(and(sub("Sliver"), creature, you), by = opponents)),
            Step.Pay(manaCost("{2}"), payer = Players.ControllerOf(Objects.EventObject(EventRole.Source)), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(Objects.EventObject(EventRole.Source))))),
    )

    // CR 608.2c, 608.2h: the blue creature is looked for as the spell resolves, and both the draw and the discard depend on it
    @Test
    fun edictOfRefusal() = card(
        name = "Edict of Refusal",
        cost = "{2}{U}{U}",
        type = "Instant",
        text = "Counter target spell. If you control a blue creature, draw a card, then discard a card.",
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))),
            ifThen(Condition.Exists(and(ObjectFilter.OfColor(Color.Blue), creature, you), atLeast = 1), draw(1), discard(1)),
            targets = listOf(slot("spell", spellFilter))),
    )

    // CR 603.4: "if" right after the trigger event, each player's upkeep
    @Test
    fun retributionMuster() = card(
        name = "Retribution Muster",
        cost = "{3}{W}",
        type = "Enchantment",
        text = "At the beginning of each upkeep, if you lost life last turn, create a 1/1 white Soldier creature token.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Any), create(soldier),
            interveningIf = Condition.HappenedLastTurn(EventPattern.LoseLife(PlayerFilter.You), atLeast = 1, measure = Measure.Events)),
    )

    // CR 603.2c, 120.3: damage dealt at once by several sources is one event for the creature; "that many" is all of it
    @Test
    fun waspHollow() = card(
        name = "Wasp Hollow",
        cost = "{2}{G}",
        type = "Creature — Insect",
        pt = "0/2",
        text = """
            Defender (This creature can't attack.)
            Whenever this creature is dealt damage, create that many 1/1 green Insect creature tokens with flying and deathtouch. (Any amount of damage a creature with deathtouch deals to a creature is enough to destroy it.)
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        triggered(on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self)), per = DamageOccurrence.Recipient)),
            create(wasp, Value.EventAmount)),
    )

    // CR 111.4, 603.6a
    @Test
    fun waspMatriarch() = card(
        name = "Wasp Matriarch",
        cost = "{4}{G}{G}{G}",
        type = "Creature — Insect",
        pt = "2/2",
        text = """
            Flying, deathtouch
            When this creature enters, create four 1/1 green Insect creature tokens with flying and deathtouch.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Deathtouch,
        triggered(entersSelf, create(wasp, n(4))),
    )

    // CR 113.6m: the second ability works from the graveyard, because its cost exiles the card from there
    @Test
    fun avatarOfTheDeepwood() = card(
        name = "Avatar of the Deepwood",
        cost = "{4}{G}{G}",
        type = "Creature — Avatar",
        pt = "6/6",
        text = """
            Reach
            {3}{G}{G}: Create a 3/3 green Beast creature token.
            {3}{G}{G}, Exile this card from your graveyard: Create a 3/3 green Beast creature token.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        activated(manaCost("{3}{G}{G}"), create(beast)),
        activated(cost(mana("{3}{G}{G}"), exileFromGraveyard), create(beast)),
    )

    // CR 603.2, 118.12: paid as the trigger resolves; CR 701.21a: any Spirit of yours, a creature or not
    @Test
    fun ghostlyCompact() = card(
        name = "Ghostly Compact",
        cost = "{1}{W}",
        type = "Enchantment",
        text = """
            Whenever a nontoken creature you control enters, you may pay {W}. If you do, create a 1/1 white Spirit creature token with flying.
            {1}{W}, Sacrifice a Spirit: Target non-Spirit creature gains indestructible until end of turn. (Damage and effects that say "destroy" don't destroy it.)
        """,
    ) parsesTo abilities(
        triggered(enters(and(not(token), creature, you)),
            Step.Pay(manaCost("{W}"), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), create(creatureToken("Spirit", listOf(Color.White), 1, 1, listOf(Keyword.Flying))))),
        activated(cost(mana("{1}{W}"), sacrificeA(sub("Spirit"))), gains(target("creature"), Keyword.Indestructible),
            targets = listOf(slot("creature", and(not(sub("Spirit")), creature)))),
    )

    // CR 508.3a, 508.5: attacks on you or on your planeswalkers, one trigger for each such creature
    @Test
    fun ringOfEmbers() = card(
        name = "Ring of Embers",
        cost = "{1}{R}",
        type = "Enchantment",
        text = "Whenever a creature without flying attacks you or a planeswalker you control, this enchantment deals 1 damage to that creature.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(and(creature, not(kw(Keyword.Flying))),
            target = RecipientFilter(objects = and(ObjectFilter.Type(CardType.Planeswalker), you), players = PlayerFilter.You))),
            damage(1, toObjects(Objects.EventObject(EventRole.Object)))),
    )

    // CR 120.1, 608.2f: one instruction, both damages at once
    @Test
    fun scorchImp() = card(
        name = "Scorch Imp",
        cost = "{R}",
        type = "Creature — Devil",
        pt = "1/1",
        text = "When this creature enters, it deals 1 damage to target creature and 1 damage to you.",
    ) parsesTo abilities(
        triggered(entersSelf, atOnce(damage(1, toObjects(target("creature"))), damage(1, Recipients(players = Players.You))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 205.3i: every Mountain, basic or not
    @Test
    fun quakeStrike() = card(
        name = "Quake Strike",
        cost = "{2}{R}",
        type = "Instant",
        text = "Quake Strike deals damage to target creature equal to the number of Mountains you control.",
    ) parsesTo abilities(
        spell(damage(count(and(sub("Mountain"), you)), toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
    )

    // CR 115.1, 601.2c: the creature's controller is the targeted player, or the targeted planeswalker's controller; CR 113.6m
    @Test
    fun avatarOfTheCinderWastes() {
        val steps = atOnce(damage(3, Recipients(target = "player or planeswalker")), damage(3, toObjects(target("creature"))))
        val targets = listOf(playerOrPlaneswalker, slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Or(listOf(
            PlayerFilter.Is(Players.Target("player or planeswalker")),
            PlayerFilter.Is(Players.ControllerOf(target("player or planeswalker"))))))), min = 0))
        card(
            name = "Avatar of the Cinder Wastes",
            cost = "{4}{R}{R}",
            type = "Creature — Avatar",
            pt = "6/6",
            text = """
                First strike
                {3}{R}{R}: This creature deals 3 damage to target player or planeswalker and 3 damage to up to one target creature that player or that planeswalker's controller controls.
                {3}{R}{R}, Exile this card from your graveyard: It deals 3 damage to target player or planeswalker and 3 damage to up to one target creature that player or that planeswalker's controller controls.
            """,
        ) parsesTo abilities(
            Keyword.FirstStrike,
            activated(manaCost("{3}{R}{R}"), steps, targets = targets),
            activated(cost(mana("{3}{R}{R}"), exileFromGraveyard), steps, targets = targets),
        )
    }

    // CR 701.8a
    @Test
    fun returnToWilds() = card(
        name = "Return to Wilds",
        cost = "{1}{G}",
        type = "Instant",
        text = "Destroy all enchantments.",
    ) parsesTo abilities(spell(destroy(Objects.Each(enchantment))))

    // CR 701.8a, 105.2: a colorless creature is nonwhite too
    @Test
    fun massPetrify() = card(
        name = "Mass Petrify",
        cost = "{5}{W}{W}",
        type = "Sorcery",
        text = "Destroy all nonwhite creatures.",
    ) parsesTo abilities(spell(destroy(Objects.Each(and(not(ObjectFilter.OfColor(Color.White)), creature)))))

    // CR 508.5, 603.4: "that player" is the defending player the condition asks about
    @Test
    fun rampartDragon() = card(
        name = "Rampart Dragon",
        cost = "{5}{R}{R}",
        type = "Creature — Dragon",
        pt = "5/5",
        text = """
            Flying
            When this creature enters, destroy all Walls your opponents control.
            Whenever this creature attacks, if defending player controls no Walls, it deals 2 damage to each creature without flying that player controls.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, destroy(Objects.Each(and(sub("Wall"), opponents)))),
        triggered(attacksSelf, damage(2, toObjects(Objects.Each(and(creature, not(kw(Keyword.Flying)), controlledBy(Players.EventPlayer))))),
            interveningIf = Condition.Not(Condition.Exists(and(sub("Wall"), controlledBy(Players.DefendingPlayerOf(Objects.Self))), atLeast = 1))),
    )
}
