package arcanum.parser.sets.soi

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.eachDealtDamage
import arcanum.parser.cube.ifPlayerDealtDamage
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.theDamagedOne
import kotlin.test.Test

/**
 * Shadows over Innistrad chunk 06: mill (CR 701.17), damage doubled (CR 614.1a, 701.10g), what was dealt damage "this way", and casting from the hand
 * and graveyard while resolving (CR 608.2g). Aberrant Researcher's and Jace's texts are tested in Innistrad Remastered's chunk 06.
 */
class SoiChunk06MillAndDamageTest {
    private val x: Value = Value.Announced("X")
    private val charge: CounterKind = CounterKind.Named("charge")
    private val planeswalker: ObjectFilter = ObjectFilter.Type(arcanum.api.CardType.Planeswalker)

    /** "If [source] would deal damage to [to], it deals double (or [times] times) that damage instead." */
    private fun multiplied(source: ObjectFilter, to: RecipientFilter, times: Int = 2, combat: Boolean? = null, condition: Condition? = null): Ability =
        static(Mechanic.Replacement(EventPattern.Damage(source, to, combat = combat), modify = listOf(Modification.MultiplyAmount(times))), condition = condition)

    /** "the highest life total among [players]" (CR 119.1) */
    private fun highestLife(players: PlayerFilter): Value = Value.GreatestFor(Players.Each(players), Value.LifeOf(Players.Tested))

    // ---- Mill (CR 701.17)

    // CR 107.3a: X announced; CR 701.17c: the milled creature cards that are in the graveyard; one loss of life with that number in it (CR 119.3)
    @Test
    fun necromancersReproach() = card(
        name = "Necromancer's Reproach",
        cost = "{X}{B}",
        type = "Sorcery",
        text = "Mill X cards. Target player loses 2 life for each creature card put into your graveyard this way.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Mill(Players.You, x, postBind = "milled")),
            doing(Effect.LoseLife(Players.Target("player"),
                Value.Times(Value.Count(Objects.Where(Objects.Bound("milled"), and(creature, inZone(Zone.Graveyard)))), 2))),
            targets = listOf(targetPlayer),
            announced = listOf("X"),
        ),
    )

    // CR 113.6m: the ability works in the graveyard; CR 712.11a: onto the battlefield with its back face up
    @Test
    fun joltedUpright() = cardFaces(Layout.Transform,
        card(
            name = "Jolted Upright",
            cost = "{2}{U}{U}",
            type = "Sorcery",
            text = """
                Target opponent mills thirteen cards.
                {3}{U}{U}: Put this card from your graveyard onto the battlefield transformed. Activate only as a sorcery.
            """,
        ) to abilities(
            spell(mill(13, Players.Target("opponent")), targets = listOf(targetOpponent)),
            activated(manaCost("{3}{U}{U}"), doing(Effect.Move(Objects.Self, Destination(Zone.Battlefield, transformed = true))), rules = asSorcery),
        ),
        card(
            name = "Unending Dread",
            cost = null,
            type = "Creature — Nightmare",
            colorIndicator = "U",
            pt = "1/1",
            text = """
                Skulk (This creature can't be blocked by creatures with greater power.)
                When this creature deals combat damage to a player, return it to its owner's hand.
            """,
        ) to abilities(
            Keyword.Skulk,
            triggered(combatDamageToAPlayer, move(Objects.Self, Zone.Hand)),
        ),
    )

    // CR 603.2c: one event for the land cards put there together, and only the turn's first such event
    @Test
    fun skitteringUnease() = card(
        name = "Skittering Unease",
        cost = "{2}{G}",
        type = "Enchantment",
        text = """
            At the beginning of your upkeep, you may mill two cards. (You may put the top two cards of your library into your graveyard.)
            Whenever one or more land cards are put into your graveyard from anywhere for the first time each turn, create a 1/1 green Insect creature token.
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), Step.May(listOf(mill(2)), player = Players.You)),
        triggered(Trigger.On(listOf(EventPattern.ZoneChange(and(land, cardFilter, ObjectFilter.OwnedBy(PlayerFilter.You)), to = Zone.Graveyard)),
            oneOrMore = true, nthThisTurn = 1), create(creatureToken("Insect", listOf(Color.Green), 1, 1))),
    )

    // CR 118.3, 602.2b: five parts of one cost
    @Test
    fun vileDistillate() = card(
        name = "Vile Distillate",
        cost = "{B}",
        type = "Enchantment",
        text = "{B}, Pay 1 life, Mill a card, Discard a card, Sacrifice this enchantment: Destroy target creature.",
    ) parsesTo abilities(
        activated(cost(mana("{B}"), CostPart.PayLife(n(1)), CostPart.Mill(n(1)), discardACard, sacrificeSelf),
            destroy(target("creature")), targets = listOf(slot("creature", creature))),
    )

    @Test
    fun flaskOfForgetting() = card(
        name = "Flask of Forgetting",
        cost = "{1}{U}",
        type = "Enchantment",
        text = "{U}, Sacrifice this enchantment: Target player mills three cards. Draw a card.",
    ) parsesTo abilities(
        activated(cost(mana("{U}"), sacrificeSelf), mill(3, Players.Target("player")), draw(1), targets = listOf(targetPlayer)),
    )

    // ---- Casting while resolving (CR 608.2g)

    // CR 601.3e: the type and mana value are the spell's, compared with the counters there once the new one is on
    @Test
    fun thinkerInAVat() = card(
        name = "Thinker in a Vat",
        cost = "{2}",
        type = "Artifact",
        text = """
            {1}, {T}: Put a charge counter on this artifact, then you may cast an instant or sorcery spell with mana value equal to the number of charge counters on this artifact from your hand without paying its mana cost.
            {3}, {T}, Remove X charge counters from this artifact: Scry X.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap),
            counters(Objects.Self, n(1), charge),
            doing(Effect.Cast(
                Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))), PlayKind.Cast, withoutPaying = true, caster = Players.You, upTo = 1,
                resultingSpell = and(or(instant, sorcery),
                    ObjectFilter.ManaValue(Comparison.Equal, Value.Of(NumericProperty.Counters(charge), Objects.Self, Combine.Single))),
            ))),
        Ability.Activated(cost(mana("{3}"), tap, CostPart.RemoveCounters(charge, x, CostObjects.Self)),
            Instructions(steps = listOf(doing(Effect.Scry(Players.You, x))), announced = listOf("X")), anyTime),
    )

    // CR 400.3: a spell cast from your hand is a card you own; CR 201.2a: the triggering spell's name; CR 115.1: the card in the graveyard is a target; its costs are paid (no "without paying")
    @Test
    fun bridleTheTempest() = card(
        name = "Bridle the Tempest",
        cost = "{2}{R}",
        type = "Enchantment",
        text = "Whenever you cast an instant or sorcery spell from your hand, you may cast target card with the same name as that spell from your graveyard. (You still pay its costs.)",
    ) parsesTo abilities(
        triggered(on(EventPattern.Cast(and(or(instant, sorcery), spellFilter, ObjectFilter.OwnedBy(PlayerFilter.You)), PlayerFilter.You, from = Zone.Hand)),
            Step.May(listOf(doing(Effect.Cast(target("card"), PlayKind.Cast, bind = "spell", caster = Players.You))), player = Players.You),
            targets = listOf(slot("card", and(cardFilter, ObjectFilter.SameNameAs(Objects.EventObject(EventRole.Object)), inZone(Zone.Graveyard),
                ObjectFilter.OwnedBy(PlayerFilter.You))))),
    )

    // ---- Damage

    // CR 614.1a, 120.7: any source's damage, a spell's or an ability's source's too, combat damage or not
    @Test
    fun dawnlitScourger() = card(
        name = "Dawnlit Scourger",
        cost = "{2}{R}{R}",
        type = "Creature — Angel",
        pt = "4/9",
        text = """
            Flying, haste
            If a source would deal damage to you, it deals double that damage to you instead.
            If a source would deal damage to this creature, it deals double that damage to this creature instead.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Haste,
        multiplied(ObjectFilter.Any, RecipientFilter(players = PlayerFilter.You)),
        multiplied(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self))),
    )

    // The same sentence about everything, about the enchanted player (CR 303.4m), and with a color
    @Test
    fun doubledForOthers() {
        card(
            name = "Bruising Echo",
            cost = "{1}{R}{R}{R}",
            type = "Enchantment",
            text = "If a source would deal damage to a permanent or player, it deals double that damage to that permanent or player instead.",
        ) parsesTo abilities(multiplied(ObjectFilter.Any, RecipientFilter(objects = permanentFilter, players = PlayerFilter.Any)))
        card(
            name = "Echoing Vent",
            cost = "{3}{R}{R}",
            type = "Enchantment — Aura",
            text = """
                Enchant player
                If a red source would deal damage to enchanted player, it deals triple that damage to that player instead.
            """,
        ) parsesTo abilities(
            Keyword.Enchant(TargetKind.Players(PlayerFilter.Any)),
            multiplied(ObjectFilter.OfColor(ColorRef.Literal(Color.Red)), RecipientFilter(players = PlayerFilter.Is(Players.AttachedTo(Objects.Self))), times = 3),
        )
    }

    // CR 608.2c, 614.9, 615.1a: "it" and "that creature" are what the damage was really dealt to; exile instead of dying for the rest of the turn (614.1a)
    @Test
    fun cindersFromInside() = card(
        name = "Cinders from Inside",
        cost = "{X}{R}",
        type = "Sorcery",
        text = "Cinders from Inside deals X damage to any target. If a creature is dealt damage this way, it loses indestructible until end of turn. If that creature would die this turn, exile it instead.",
    ) parsesTo abilities(
        spell(
            doing(Effect.DealDamage(toAny, x, Objects.Self, postBind = "damaged")),
            eachDealtDamage(creature,
                untilEndOfTurn(theDamagedOne, Mechanic.LoseAbilities(keyword = Keyword.Indestructible)),
                doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(
                    EventPattern.ZoneChange(ObjectFilter.Is(theDamagedOne), from = Zone.Battlefield, to = Zone.Graveyard),
                    modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))), null, Duration.EndOfTurn))),
            targets = listOf(anyTarget),
            announced = listOf("X"),
        ),
    )

    // The player dealt the damage, "that player" and "they" alike
    @Test
    fun scaldingRetort() = card(
        name = "Scalding Retort",
        cost = "{1}{R}",
        type = "Instant",
        text = "Scalding Retort deals 2 damage to any target. If a player is dealt damage this way, that player can't gain life for the rest of the game.",
    ) parsesTo abilities(
        spell(
            doing(Effect.DealDamage(toAny, n(2), Objects.Self, postBind = "damaged")),
            ifPlayerDealtDamage(doing(Effect.ApplyMechanics(listOf(Mechanic.CantGainLife), Affected.Players(Players.Bound("damaged")), Duration.Indefinitely))),
            targets = listOf(anyTarget),
        ),
    )

    // CR 608.2c: the cards in hand counted after the draw; only an opponent of this enchantment's controller is dealt damage
    @Test
    fun deliriousInsights() = card(
        name = "Delirious Insights",
        cost = "{1}{U}{R}",
        type = "Enchantment",
        text = "At the beginning of each player's end step, that player draws a card. If the player is your opponent and has four or more cards in hand, this enchantment deals 2 damage to that player.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any),
            draw(1, Players.Active),
            ifThen(Condition.And(listOf(
                Condition.PlayerMatches(Players.EventPlayer, PlayerFilter.Opponent),
                Condition.Compare(Value.HandSize(Players.EventPlayer), Comparison.AtLeast, n(4)),
            )), damage(2, Recipients(players = Players.EventPlayer)))),
    )

    // CR 603.2, 120.7: a source an opponent controls (a spell, or an ability's source), and its controller, last known if it is gone (CR 608.2h)
    @Test
    fun emberedgeSeraph() = card(
        name = "Emberedge Seraph",
        cost = "{4}{R}{R}",
        type = "Creature — Angel",
        pt = "4/4",
        text = """
            Flying
            Whenever a source an opponent controls deals damage to you or a permanent you control, you may have this creature deal 1 damage to that source's controller.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.Damage(opponents, RecipientFilter(objects = and(permanentFilter, you), players = PlayerFilter.You))),
            Step.May(listOf(damage(1, Recipients(players = Players.ControllerOf(Objects.EventObject(EventRole.Source))))), player = Players.You)),
    )

    // ---- Mana and tokens

    // CR 605.1a: one mana ability, the color chosen as it resolves among those cards' colors; CR 106.5: no mana when none of them has a color
    @Test
    fun taintedCairnstone() {
        fun oneOf(among: ObjectFilter) = activated(cost(tap),
            doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1), colors = listOf(ColorRef.Of(Objects.Each(among))))), Players.You)))
        card(
            name = "Tainted Cairnstone",
            cost = "{2}",
            type = "Artifact",
            text = """
                This artifact enters tapped.
                {T}: Choose a color of a card in your graveyard. Add one mana of that color.
            """,
        ) parsesTo abilities(entersTapped, oneOf(inYourGraveyard(cardFilter)))
        card(
            name = "Copperbone Lens",
            cost = "{3}",
            type = "Artifact",
            text = "{T}: Choose a color of a permanent you control. Add one mana of that color.",
        ) parsesTo abilities(oneOf(and(permanentFilter, you)))
    }

    // CR 606.4: −X; CR 119.1: the greatest life total, any player's
    @Test
    fun sorelBleakAdversary() {
        card(
            name = "Sorel, Bleak Adversary",
            cost = "{4}{W}{B}",
            type = "Legendary Planeswalker — Sorin",
            loyalty = "6",
            text = """
                [+1]: Reveal the top card of your library and put that card into your hand. Each opponent loses life equal to its mana value.
                [−X]: Sorel deals X damage to target creature or planeswalker and you gain X life.
                [−9]: Create a number of 1/1 black Vampire Knight creature tokens with lifelink equal to the highest life total among all players.
            """,
        ) parsesTo abilities(
            loyalty(1,
                doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
                move(Objects.Bound("revealed"), Zone.Hand),
                doing(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), Value.Of(NumericProperty.ManaValue, Objects.Bound("revealed"), Combine.Single)))),
            Ability.Activated(Cost(listOf(CostPart.Loyalty(Value.Times(x, -1)))), Instructions(
                targets = listOf(slot("permanent", or(creature, planeswalker))),
                steps = listOf(damage(x, toObjects(target("permanent"))), doing(Effect.GainLife(Players.You, x))),
                announced = listOf("X"),
            ), anyTime),
            loyalty(-9, create(creatureToken("Vampire Knight", listOf(Color.Black), 1, 1, abilities = listOf(Keyword.Lifelink)), highestLife(PlayerFilter.Any))),
        )
        // CR 604.3, 107.1a: a characteristic-defining ability, half rounded up
        val half = Value.Half(highestLife(PlayerFilter.Opponent), roundUp = true)
        card(
            name = "Hatemonger Spirit",
            cost = "{3}{R}{R}",
            type = "Creature — Elemental Spirit",
            pt = "*/*",
            text = "Hatemonger Spirit's power and toughness are each equal to half the highest life total among your opponents, rounded up.",
        ) parsesTo abilities(static(Mechanic.SetPowerToughness(half, half), characteristicDefining = true))
    }
}
