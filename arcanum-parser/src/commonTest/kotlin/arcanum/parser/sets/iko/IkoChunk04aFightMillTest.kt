package arcanum.parser.sets.iko

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CopyException
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TokenSpec
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.thisWay
import kotlin.test.Test

/** IKO chunk 04a: fight, mill, "if {X}{Y} was spent to cast this spell" (Mythos), lesser mana value than the creature that died. */
class IkoChunk04aFightMillTest {
    private val youDontControl = and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))
    private fun spent(color: Color) = Condition.Compare(Value.ManaSpent(color = color, of = Objects.Self), Comparison.AtLeast, n(1))

    // CR 601.2h, 106.1 (mana of each colour named was spent), 707.9b (the copy exception adds a triggered ability), 603.4 (the
    // intervening "if it's a creature"), 701.14a (fight); "that permanent" is the target (CR 608.2c)
    @Test
    fun mythicEcho() = card(
        name = "Mythic Echo",
        cost = "{2}{U}{U}",
        type = "Sorcery",
        text = "Create a token that's a copy of target permanent. If {R}{G} was spent to cast this spell, instead create a token that's a copy of that permanent, except the token has \"When this token enters, if it's a creature, it fights up to one target creature you don't control.\"",
    ) parsesTo abilities(
        spell(
            ifThen(Condition.And(listOf(spent(Color.Red), spent(Color.Green))),
                doing(Effect.CreateToken(TokenSpec.CopyOf(target("permanent"), except = listOf(CopyException.AddAbilities(listOf(
                    triggered(entersSelf, doing(Effect.Fight(Objects.Self, target("creature"))), targets = listOf(slot("creature", youDontControl, min = 0)),
                        interveningIf = Condition.ObjectMatches(Objects.EventObject(EventRole.After), creature)))))), n(1), Players.You)),
                otherwise = listOf(doing(Effect.CreateToken(TokenSpec.CopyOf(target("permanent")), n(1), Players.You)))),
            targets = listOf(slot("permanent", permanentFilter)),
        ),
    )

    // CR 603.12 (a reflexive trigger), 400.7 ("it" is the permanent the card became), 701.14a; audit: the fight was read as the spell's
    @Test
    fun gravecallSurge() = card(
        name = "Gravecall Surge",
        cost = "{4}{B}{G}",
        type = "Instant",
        text = "Return target creature card from your graveyard to the battlefield. When you do, it fights up to one target creature you don't control. (Each deals damage equal to its power to the other.)",
    ) parsesTo abilities(
        spell(
            move(target("card"), Zone.Battlefield, postBind = "moved-card").thisWay(),
            ifThen(Condition.NonEmpty("moved-card"),
                reflexive(doing(Effect.Fight(Objects.Bound("moved-card"), target("creature"))), targets = listOf(slot("creature", youDontControl, min = 0)))),
            targets = listOf(slot("card", inYourGraveyard(creature))),
        ),
    )

    // CR 701.14a, 115.3 (another target: a different creature)
    @Test
    fun behemothClash() = card(
        name = "Behemoth Clash",
        cost = "{3}{R}{R}",
        type = "Instant",
        text = "Target creature fights another target creature. (Each deals damage equal to its power to the other.)",
    ) parsesTo abilities(
        spell(
            doing(Effect.Fight(target("creature"), target("other creature"))),
            targets = listOf(slot("creature", creature), TargetSlot("other creature", TargetKind.Objects(creature), min = n(1), max = n(1),
                distinctFrom = listOf("creature"))),
        ),
    )

    // CR 701.14a, 508.5 (defending player), 702.12 (indestructible)
    @Test
    fun ruinmawTheColossalApe() = card(
        name = "Ruinmaw, the Colossal Ape",
        cost = "{3}{G}{G}{G}",
        type = "Legendary Creature — Ape",
        pt = "7/6",
        text = """
            When Ruinmaw enters, it fights up to one target creature you don't control.
            Whenever Ruinmaw attacks, destroy target artifact or enchantment defending player controls.
            {1}{G}: Return target Human you control to its owner's hand. Ruinmaw gains indestructible until end of turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.Fight(Objects.Self, target("creature"))), targets = listOf(slot("creature", youDontControl, min = 0))),
        triggered(attacksSelf, destroy(target("permanent")), targets = listOf(slot("permanent",
            and(or(artifact, enchantment), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.DefendingPlayerOf(Objects.Self))))))),
        activated(manaCost("{1}{G}"), move(target("Human"), Zone.Hand), gains(Objects.Self, Keyword.Indestructible),
            targets = listOf(slot("Human", and(sub("Human"), you)))),
    )

    // CR 701.17a (mill), 603.10a (the creature that died, as it last existed), 608.2d (not targeted: one chosen as it resolves)
    @Test
    fun oasisOfEndings() = card(
        name = "Oasis of Endings",
        cost = "{W}{B}{G}",
        type = "Enchantment",
        text = """
            Whenever a nontoken creature you control dies, mill two cards. Then return a creature card with lesser mana value than the creature that died from your graveyard to your hand.
            {1}, Sacrifice this enchantment: You gain life equal to the greatest mana value among creatures you control.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.ZoneChange(and(not(token), creature, you), from = Zone.Battlefield, to = Zone.Graveyard)),
            mill(2),
            Step.Choose(Choice.Objects(and(creature, ObjectFilter.ManaValue(Comparison.Less,
                Value.Of(NumericProperty.ManaValue, Objects.EventObject(EventRole.Before), Combine.Single)), inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You)),
                n(1), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand)),
        activated(cost(mana("{1}"), sacrificeSelf), doing(Effect.GainLife(Players.You,
            Value.Of(NumericProperty.ManaValue, Objects.Each(creatureYouControl), Combine.Greatest)))),
    )

    // CR 701.17a (mill), then an optional untargeted return
    @Test
    fun corpseStir() = card(
        name = "Corpse Stir",
        cost = "{1}{B}",
        type = "Instant",
        text = "Mill three cards, then you may return a creature card from your graveyard to your hand. (To mill three cards, put the top three cards of your library into your graveyard.)",
    ) parsesTo abilities(
        spell(mill(3),
            Step.Choose(Choice.Objects(inYourGraveyard(creature), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand)),
    )

    // CR 605.1a (a mana ability), 701.17a (mill)
    @Test
    fun skullcallSeer() = card(
        name = "Skullcall Seer",
        cost = "{B}{G}",
        type = "Creature — Human Druid",
        pt = "3/1",
        text = """
            {T}: Add {B} or {G}.
            {T}: Mill two cards. (Put the top two cards of your library into your graveyard.)
        """,
    ) parsesTo abilities(
        tapForOneOf(Color.Black, Color.Green),
        activated(cost(tap), mill(2)),
    )

    // CR 601.2h, 106.1 (mana of each colour named was spent), 701.23a (search), 608.2d (the return is not targeted: chosen as it resolves)
    @Test
    fun mythicUnearthing() = card(
        name = "Mythic Unearthing",
        cost = "{2}{G}{G}",
        type = "Sorcery",
        text = """
            If {U}{B} was spent to cast this spell, search your library for a card, put that card into your graveyard, then shuffle.
            Return up to two permanent cards from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        spell(
            ifThen(Condition.And(listOf(spent(Color.Blue), spent(Color.Black))),
                search(cardFilter), move(Objects.Bound("found"), Zone.Graveyard), shuffle),
            Step.Choose(Choice.Objects(inYourGraveyard(permanentCard), n(0), n(2)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand),
        ),
    )
}
