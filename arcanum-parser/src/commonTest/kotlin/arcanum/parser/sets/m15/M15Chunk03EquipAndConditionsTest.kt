package arcanum.parser.sets.m15

import arcanum.api.ActivationRules
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostPart
import arcanum.api.DamageOccurrence
import arcanum.api.DamageTo
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.FaceDefinition
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Timing
import arcanum.api.TokenSpec
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.thisWay
import kotlin.test.Test

/** Magic 2015 chunk 03: Equipment (CR 301.5, 702.6), conditions about exile, the battlefield and the greatest power, a coin flip, an "unless" paid by
 * a target opponent, copies of an exiled card, a guess about a card in hand. */
class M15Chunk03EquipAndConditionsTest {
    /** The creature this Equipment is attached to ("equipped creature"). */
    private val equipped: Objects = Objects.AttachedTo(Objects.Self)
    private val yourUpkeep: Trigger = stepBegins(TurnStep.Upkeep, PlayerFilter.You)
    private fun equip(cost: String) = Keyword.Equip(manaCost(cost))
    private fun equipment(name: String, cost: String, text: String) = card(name = name, cost = cost, type = "Artifact — Equipment", text = text)
    private fun subtype(name: String) = listOf(SubtypeRef.Literal(Subtype(name)))

    // CR 113.8 (the creature's controller draws), 603.10a (it looks back at what it was attached to), 611.2a (no duration: it lasts)
    @Test
    fun avariceAmulet() = equipment(
        name = "Covetous Pendant",
        cost = "{4}",
        text = """
            Equipped creature gets +2/+0 and has vigilance and "At the beginning of your upkeep, draw a card."
            Whenever equipped creature dies, target opponent gains control of this Equipment.
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(2, 0), has(Keyword.Vigilance, triggered(yourUpkeep, draw(1))), affects = equipped),
        triggered(dies(ObjectFilter.Is(equipped)),
            doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.Target("opponent"))), Affected.Objects(Objects.Self), Duration.Indefinitely)),
            targets = listOf(targetOpponent)),
        equip("{2}"),
    )

    // CR 205.1b (still an artifact, its creature type Spirit, no longer an Equipment), 613.4b, 602.5 (only with no creatures)
    @Test
    fun hauntedPlateMail() = equipment(
        name = "Restless Barding",
        cost = "{4}",
        text = """
            Equipped creature gets +4/+4.
            {0}: Until end of turn, this permanent becomes a 4/4 Spirit artifact creature that's no longer an Equipment. Activate only if you control no creatures.
            Equip {4} ({4}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(4, 4), affects = equipped),
        activated(manaCost("{0}"),
            untilEndOfTurn(Objects.Self,
                Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature), addSubtypes = subtype("Spirit"), replaceSubtypes = true,
                    removeSubtypes = subtype("Equipment")),
                Mechanic.SetPowerToughness(n(4), n(4))),
            rules = ActivationRules(Timing.Any, PlayerFilter.You, condition = Condition.Not(Condition.Exists(creatureYouControl, atLeast = 1)))),
        equip("{4}"),
    )

    // CR 615.10: that much of each source's damage; the creatures of the Equipment's controller (CR 109.5)
    @Test
    fun shieldOfTheAvatar() = equipment(
        name = "Aegis of the Gathered",
        cost = "{1}",
        text = """
            If a source would deal damage to equipped creature, prevent X of that damage, where X is the number of creatures you control.
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(equipped))), each = count(creatureYouControl))),
        equip("{2}"),
    )

    // CR 613.4c, 702.19
    @Test
    fun brawlersPlate() = equipment(
        name = "Pitfighter's Cuirass",
        cost = "{3}",
        text = """
            Equipped creature gets +2/+2 and has trample. (It can deal excess combat damage to the player or planeswalker it's attacking.)
            Equip {4} ({4}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(2, 2), has(Keyword.Trample), affects = equipped),
        equip("{4}"),
    )

    // CR 509.1b; 603.2c (once for all the damage dealt to it at one time); 608.2c: "it" is the creature dealt the damage
    @Test
    fun hotSoup() = equipment(
        name = "Scalding Stew",
        cost = "{1}",
        text = """
            Equipped creature can't be blocked.
            Whenever equipped creature is dealt damage, destroy it.
            Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeBlocked, affects = equipped),
        triggered(on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(equipped)), per = DamageOccurrence.Recipient)),
            destroy(Objects.EventObject(EventRole.Object))),
        equip("{3}"),
    )

    // CR 510.2, 603.5
    @Test
    fun roguesGloves() = equipment(
        name = "Cutpurse Mitts",
        cost = "{2}",
        text = """
            Whenever equipped creature deals combat damage to a player, you may draw a card.
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(ObjectFilter.Is(equipped), RecipientFilter(players = PlayerFilter.Any), combat = true)),
            Step.May(listOf(draw(1)), Players.You)),
        equip("{2}"),
    )

    // CR 108.3, 406.1, 611.3a
    @Test
    fun wardenOfTheBeyond() = card(
        name = "Keeper of the Outer Dark",
        cost = "{2}{W}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = """
            Vigilance (Attacking doesn't cause this creature to tap.)
            This creature gets +2/+2 as long as an opponent owns a card in exile.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        static(pt(2, 2), condition = Condition.Exists(and(cardFilter, inZone(Zone.Exile), ObjectFilter.OwnedBy(PlayerFilter.Opponent)), atLeast = 1)),
    )

    // CR 705.2, 111.4, 120.3: the creature deals the damage to itself, not to the token
    @Test
    fun goblinKaboomist() = card(
        name = "Goblin Fusewright",
        cost = "{1}{R}",
        type = "Creature — Goblin Warrior",
        pt = "1/2",
        text = """
            At the beginning of your upkeep, create a colorless artifact token named Land Mine with "{R}, Sacrifice this token: This token deals 2 damage to target attacking creature without flying." Then flip a coin. If you lose the flip, this creature deals 2 damage to itself.
        """,
    ) parsesTo abilities(
        triggered(yourUpkeep,
            doing(Effect.CreateToken(TokenSpec.Defined(FaceDefinition("Land Mine", colorIndicator = emptyList(), types = listOf(CardType.Artifact),
                abilities = listOf(activated(cost(mana("{R}"), sacrificeSelf), damage(2, toObjects(target("creature"))),
                    targets = listOf(slot("creature", and(attacking, creature, not(ObjectFilter.HasKeyword(Keyword.Flying))))))))), n(1), Players.You)),
            doing(Effect.FlipCoin(bind = "flip", players = Players.You)),
            ifThen(Condition.Not(Condition.WonFlip("flip")), damage(2, toObjects(Objects.Self)))),
    )

    // CR 118.12a: that opponent may pay one of the two; if they don't, you draw
    @Test
    fun indulgentTormentor() = card(
        name = "Lenient Torturer",
        cost = "{3}{B}{B}",
        type = "Creature — Demon",
        pt = "5/3",
        text = """
            Flying
            At the beginning of your upkeep, draw a card unless target opponent sacrifices a creature of their choice or pays 3 life.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(yourUpkeep,
            Step.Pay(cost(CostPart.OneOf(listOf(cost(sacrificeA(creature)), cost(CostPart.PayLife(n(3)))))), payer = Players.Target("opponent"), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), draw(1)),
            targets = listOf(targetOpponent)),
    )

    // CR 508.1c, 109.2: anyone's Mountain
    @Test
    fun glacialCrasher() = card(
        name = "Floe Breaker",
        cost = "{4}{U}{U}",
        type = "Creature — Elemental",
        pt = "5/5",
        text = """
            Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
            This creature can't attack unless there is a Mountain on the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        static(Mechanic.CantAttack(), condition = Condition.Not(Condition.Exists(sub("Mountain"), atLeast = 1))),
    )

    // CR 115.1 (the player is the target), 205.1a, 613.4b
    @Test
    fun polymorphistsJest() = card(
        name = "Shapewright's Prank",
        cost = "{1}{U}{U}",
        type = "Instant",
        text = "Until end of turn, each creature target player controls loses all abilities and becomes a blue Frog with base power and toughness 1/1.",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player"))))),
                Mechanic.LoseAbilities(),
                Mechanic.SetTypes(addSubtypes = subtype("Frog"), replaceSubtypes = true),
                Mechanic.SetColors(listOf(ColorRef.Literal(Color.Blue))),
                Mechanic.SetPowerToughness(n(1), n(1))),
            targets = listOf(targetPlayer)),
    )

    // CR 603.4, 208.1: one of yours has the greatest power and nobody else's has as much
    @Test
    fun mightMakesRight() = card(
        name = "Rule of the Strongest",
        cost = "{5}{R}",
        type = "Enchantment",
        text = "At the beginning of combat on your turn, if you control each creature on the battlefield with the greatest power, gain control of target creature an opponent controls until end of turn. Untap that creature. It gains haste until end of turn. (It can attack and {T} this turn.)",
    ) parsesTo abilities(
        triggered(beginningOfCombatOnYourTurn,
            untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("creature")),
            gains(target("creature"), Keyword.Haste),
            targets = listOf(slot("creature", creatureOpponentControls)),
            interveningIf = Condition.And(listOf(
                Condition.Exists(and(creature, you, greatestPower), atLeast = 1),
                Condition.Not(Condition.Exists(and(creature, not(you), greatestPower), atLeast = 1))))),
    )

    // CR 101.2, 305.1; 602.5b
    @Test
    fun aggressiveMining() = card(
        name = "Reckless Excavation",
        cost = "{3}{R}",
        type = "Enchantment",
        text = """
            You can't play lands.
            Sacrifice a land: Draw two cards. Activate only once each turn.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.CantPlayLands(land, asPlayed = true)),
        activated(cost(sacrificeA(land)), draw(2), rules = ActivationRules(Timing.Any, PlayerFilter.You, perTurn = 1)),
    )

    // CR 608.2f (one damage event), 115.1; 614.6 ("exiled this way": the cards that arrived there); 707.12, 707.12a (three copies of one card, each cast or not), 118.9
    @Test
    fun chandraPyromaster() = card(
        name = "Keshra, Firemaster",
        cost = "{2}{R}{R}",
        type = "Legendary Planeswalker — Chandra",
        loyalty = "4",
        text = """
            [+1]: Keshra deals 1 damage to target player or planeswalker and 1 damage to up to one target creature that player or that planeswalker's controller controls. That creature can't block this turn.
            [0]: Exile the top card of your library. You may play it this turn.
            [−7]: Exile the top ten cards of your library. Choose an instant or sorcery card exiled this way and copy it three times. You may cast the copies without paying their mana costs.
        """,
    ) parsesTo abilities(
        loyalty(1,
            doing(Effect.DealDamage(Recipients(target = "player or planeswalker"), n(1), Objects.Self, also = listOf(DamageTo(toObjects(target("creature")), n(1))))),
            untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Any)),
            targets = listOf(
                TargetSlot("player or planeswalker", TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Any), min = n(1), max = n(1)),
                slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Or(listOf(PlayerFilter.Is(Players.Target("player or planeswalker")),
                    PlayerFilter.Is(Players.ControllerOf(target("player or planeswalker"))))))), min = 0))),
        loyalty(0, exileTop(1),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)), Affected.Objects(Objects.Bound("exiled")),
                Duration.EndOfTurn))),
        loyalty(-7, exileTop(10).thisWay(),
            Step.Choose(Choice.Objects(or(instant, sorcery), n(1), n(1), from = Objects.Bound("exiled")), bind = "chosen", chooser = Players.You),
            doing(Effect.CopyCard(Objects.Bound("chosen"), Players.You, bind = "copies", times = n(3))),
            Step.ForEach(Each.Objects(Objects.Bound("copies")), bind = "copy", steps = listOf(
                Step.May(listOf(doing(Effect.Cast(Objects.Bound("copy"), PlayKind.Cast, withoutPaying = true, caster = Players.You))), player = Players.You)))),
    )

    // CR 608.2d (choices as it resolves), 608.2g (cast then); the guess is wrong either way it can be
    @Test
    fun masterOfPredicaments() = card(
        name = "Sphinx of Riddled Bargains",
        cost = "{3}{U}{U}",
        type = "Creature — Sphinx",
        pt = "4/4",
        text = """
            Flying
            Whenever this creature deals combat damage to a player, choose a card in your hand. That player guesses whether the card's mana value is greater than 4. If the player guessed wrong, you may cast the card without paying its mana cost.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(combatDamageToAPlayer,
            Step.Choose(Choice.Objects(and(cardFilter, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(1), n(1)), bind = "chosen", chooser = Players.You),
            ifThen(Condition.NonEmpty("chosen"),
                Step.Choose(Choice.Option(listOf("yes", "no")), bind = "guess", chooser = Players.EventPlayer),
                ifThen(Condition.Or(listOf(
                    Condition.And(listOf(greaterThanFour, Condition.Chose("guess", "no"))),
                    Condition.And(listOf(Condition.Not(greaterThanFour), Condition.Chose("guess", "yes"))))),
                    Step.May(listOf(doing(Effect.Cast(Objects.Bound("chosen"), PlayKind.Cast, withoutPaying = true, caster = Players.You))), player = Players.You)))),
    )

    private val greatestPower: ObjectFilter = ObjectFilter.Power(Comparison.AtLeast, Value.Of(NumericProperty.Power, Objects.Each(creature), Combine.Greatest))
    private val greaterThanFour: Condition = Condition.ObjectMatches(Objects.Bound("chosen"), manaValue(Comparison.Greater, 4))
    private fun exileTop(count: Int) =
        doing(Effect.Move(Objects.LibraryCards(Players.You, n(count), fromTop = true), Destination(Zone.Exile), postBind = "exiled"))
}
