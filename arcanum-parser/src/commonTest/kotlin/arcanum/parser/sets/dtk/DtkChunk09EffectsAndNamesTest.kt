package arcanum.parser.sets.dtk

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.TokenSpec
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DTK chunk 09: a creature put in for a turn, -X/-X by a returned card, a look at face-down creatures in combat, copies of a player's creatures, an exiled
 * graveyard to play from, a card put on the top or bottom, an enchantment turned face down, life drained, costs to attack or block, and names repeated. */
class DtkChunk09EffectsAndNamesTest {
    // CR 608.2c, 611.2a, 603.7c: "that creature" and "it" are the creature put there; haste for as long as it stays
    @Test
    fun cinderwingCourier() = card(
        name = "Cinderwing Courier",
        cost = "{4}{B}{R}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying
            When this creature enters, you may put a creature card with mana value 3 or less from your hand or graveyard onto the battlefield. That creature gains haste. Return it to your hand at the beginning of the next end step.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf,
            Step.Choose(Choice.Objects(and(creature, manaValue(Comparison.AtMost, 3), or(inZone(Zone.Hand), inZone(Zone.Graveyard)), ObjectFilter.OwnedBy(PlayerFilter.You)),
                n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield, postBind = "put chosen"),
            doing(Effect.ApplyMechanics(listOf(has(Keyword.Haste)), Affected.Objects(Objects.Bound("put chosen")), Duration.Indefinitely)),
            delayed(nextEndStep, move(Objects.Where(Objects.Bound("put chosen"), inZone(Zone.Battlefield)), Zone.Hand))),
    )

    // CR 400.7j, 608.2h: X is read from the card in the hand it was returned to
    @Test
    fun graveBarter() = card(
        name = "Grave Barter",
        cost = "{3}{B}",
        type = "Instant",
        text = "Return target creature card from your graveyard to your hand. Target creature gets -X/-X until end of turn, where X is the toughness of the card returned this way.",
    ) parsesTo abilities(
        Value.Times(toughness(Objects.Bound("returned")), -1).let { minus ->
            spell(
                move(target("card"), Zone.Hand, postBind = "returned"),
                untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(minus, minus)),
                targets = listOf(slot("card", inYourGraveyard(creature)), slot("creature", creature)))
        },
    )

    // CR 615.1a, 701.20e: a look as it resolves, at those attacking or blocking then
    @Test
    fun tellingBreeze() = card(
        name = "Telling Breeze",
        cost = "{2}{G}",
        type = "Instant",
        text = "Prevent all combat damage that would be dealt this turn. You may look at each face-down creature that's attacking or blocking.",
    ) parsesTo abilities(
        spell(
            doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, arcanum.api.RecipientFilter(), combat = true))), null, Duration.EndOfTurn)),
            Step.May(listOf(doing(Effect.LookAt(Objects.Each(and(or(attacking, ObjectFilter.HasStatus(Status.Blocking)),
                ObjectFilter.HasStatus(Status.FaceDown), creature)), Players.You))), Players.You)),
    )

    // CR 707.2, 608.2f
    @Test
    fun mirroredHost() = card(
        name = "Mirrored Host",
        cost = "{7}{U}{U}",
        type = "Sorcery",
        text = "For each creature target player controls, create a token that's a copy of that creature.",
    ) parsesTo abilities(
        spell(
            Step.ForEach(Each.Objects(Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player")))))), "creature",
                listOf(create(TokenSpec.CopyOf(Objects.Bound("creature"))))),
            targets = listOf(targetPlayer)),
    )

    // CR 607.2a, 305.1, 601.3: two permissions, the one to cast usable for one spell each turn
    @Test
    fun revelersHoard() = card(
        name = "Reveler's Hoard",
        cost = "{5}{B}{B}",
        type = "Enchantment",
        text = """
            When this enchantment enters, exile target opponent's graveyard.
            You may play lands from among cards exiled with this enchantment.
            You may cast spells from among cards exiled with this enchantment. You can't cast more than one spell this way each turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            move(Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), Zone.Exile, postBind = "linked-exiled"),
            doing(Effect.Remember("exiled", Objects.Bound("linked-exiled"))),
            targets = listOf(targetOpponent)),
        static(Mechanic.MayPlay(Zone.Exile, PlayKind.Land, holder = PlayerFilter.You), affects = Objects.Remembered("exiled")),
        static(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, perTurn = 1, holder = PlayerFilter.You), affects = Objects.Remembered("exiled")),
    )

    // CR 400.7, 603.6c, 608.2d
    @Test
    fun wanderingSovereign() = card(
        name = "Wandering Sovereign",
        cost = "{5}{G}{W}",
        type = "Creature — Dragon",
        pt = "6/6",
        text = """
            Flying
            When this creature dies, you may put it on your choice of the top or bottom of its owner's library.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Objects.EventObject(EventRole.After).let { it ->
            triggered(diesSelf, Step.May(listOf(
                Step.Choose(Choice.Option(listOf("top", "bottom")), bind = "position", chooser = Players.You),
                ifThen(Condition.Chose("position", "top"), move(it, Zone.Library, position = 0), otherwise = listOf(move(it, Zone.Library, position = -1)))), Players.You))
        },
    )

    // CR 708.2a
    @Test
    fun veilingMist() = card(
        name = "Veiling Mist",
        cost = "{G}",
        type = "Enchantment",
        text = """
            Face-down creature spells you cast cost {1} less to cast.
            {1}{G}: Turn this enchantment face down. (It becomes a 2/2 creature.)
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(ObjectFilter.HasStatus(Status.FaceDown), creature, spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
        activated(manaCost("{1}{G}"), doing(Effect.TurnFaceDown(Objects.Self))),
    )

    // CR 119.3, 608.2c: "that much" is the life lost
    @Test
    fun venomousCry() = card(
        name = "Venomous Cry",
        cost = "{B}",
        type = "Instant",
        text = "Target opponent loses 1 life for each attacking creature you control. You gain that much life.",
    ) parsesTo abilities(
        spell(
            doing(Effect.LoseLife(Players.Target("opponent"), count(and(attacking, creature, you)), bind = "lost")),
            doing(Effect.GainLife(Players.You, Value.Bound("lost"))),
            targets = listOf(targetOpponent)),
    )

    // CR 508.1h, 509.1d
    @Test
    fun hungeringBrute() = card(
        name = "Hungering Brute",
        cost = "{2}{R}",
        type = "Creature — Ogre Warrior",
        pt = "5/5",
        text = "This creature can't attack or block unless you pay {2}.",
    ) parsesTo abilities(
        static(Mechanic.AttackCost(manaCost("{2}")), Mechanic.BlockCost(manaCost("{2}"))),
    )

    // CR 201.2a, 603.2: "their" is the player casting the spell
    @Test
    fun tyrantOfEchoes() = card(
        name = "Tyrant of Echoes",
        cost = "{4}{B}{R}",
        type = "Legendary Creature — Elder Dragon",
        pt = "6/5",
        text = """
            Flying, haste
            Other creatures you control have haste.
            Whenever an opponent casts a creature or planeswalker spell with the same name as a card in their graveyard, that player loses 10 life.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Haste,
        static(has(Keyword.Haste), affects = Objects.Each(and(another, creature, you))),
        triggered(on(EventPattern.Cast(and(or(creature, ObjectFilter.Type(CardType.Planeswalker)), spellFilter,
            ObjectFilter.Where(Condition.ObjectMatches(Objects.Tested, ObjectFilter.SameNameAs(Objects.Each(and(inZone(Zone.Graveyard),
                ObjectFilter.OwnedBy(PlayerFilter.Is(Players.ControllerOf(Objects.Tested))))))))), PlayerFilter.Opponent)),
            loseLife(10, Players.EventPlayer)),
    )

    // CR 201.2a: "that has the same name", in your own graveyard
    @Test
    fun echoOfEmbers() = card(
        name = "Echo of Embers",
        cost = "{R}{R}",
        type = "Enchantment",
        text = "Whenever you cast an instant or sorcery spell that has the same name as a card in your graveyard, draw a card.",
    ) parsesTo abilities(
        triggered(youCast(and(or(instant, sorcery), spellFilter, ObjectFilter.SameNameAs(Objects.Each(ObjectFilter.And(yourGraveyard))))), draw(1)),
    )
}
