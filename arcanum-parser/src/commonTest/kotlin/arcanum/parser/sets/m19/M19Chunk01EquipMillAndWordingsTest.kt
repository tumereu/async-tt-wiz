package arcanum.parser.sets.m19

import arcanum.api.Affected
import arcanum.api.AttackTarget
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Supertype
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * M19 chunk 01: Equipment, mill, and the chunk's wordings read for the first time (an attacking token, an "unless that player sacrifices",
 * a graveyard permission for a creature type, casting from among exiled cards, losing all abilities, ignoring hexproof of players and
 * creatures, a 5/5 until your next turn, lands losing their types and abilities, a blocking requirement on "it", and "another target").
 */
class M19Chunk01EquipMillAndWordingsTest {
    private val knight = creatureToken("Knight", listOf(Color.White), 2, 2, abilities = listOf(Keyword.Vigilance))
    private val zombiesYouControl = count(and(sub("Zombie"), you))

    // CR 205.1b (a Knight in addition to its other types), 508.4 (a token put onto the battlefield attacking, untapped: its controller
    // chooses what it attacks), 702.6a
    @Test
    fun sigilSword() = card(
        name = "Sigil Sword", cost = "{3}", type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+0, has vigilance, and is a Knight in addition to its other types.
            Whenever equipped creature attacks, create a 2/2 white Knight creature token with vigilance that's attacking.
            Equip {3}
        """,
    ) parsesTo abilities(
        static(pt(2, 0), has(Keyword.Vigilance), Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Knight")))), affects = equippedCreature),
        triggered(on(EventPattern.Attack(ObjectFilter.Is(equippedCreature))), doing(Effect.CreateToken(knight, n(1), Players.You, attacking = AttackTarget.Chosen))),
        equip("{3}"),
    )

    // CR 613.4c (+2/+0), 702.6a
    @Test
    fun raiderAxe() = card(
        name = "Raider Axe", cost = "{2}", type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+0.
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(2, 0), affects = equippedCreature),
        equip("{2}"),
    )

    // CR 510.2, 603.2 (equipped creature deals combat damage to a player), 603.5 (an optional draw)
    @Test
    fun thiefGloves() = card(
        name = "Thief Gloves", cost = "{2}", type = "Artifact — Equipment",
        text = """
            Whenever equipped creature deals combat damage to a player, you may draw a card.
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(ObjectFilter.Is(equippedCreature), RecipientFilter(players = PlayerFilter.Any), combat = true)),
            Step.May(listOf(draw(1)), Players.You)),
        equip("{2}"),
    )

    // CR 606.4 (loyalty abilities), 701.17c (a milled card is found where it went), 608.2h (X counted as it resolves), 611.2c (the permission
    // changes no characteristics: it covers cards put into your graveyard later this turn, and any number of them); cr 43: the spell cast is the
    // Zombie, not the card it is cast from (CR 601.3e)
    @Test
    fun velkaGraveMatron() = card(
        name = "Velka, Grave Matron", cost = "{2}{B}{B}", type = "Legendary Planeswalker — Liliana", loyalty = "4",
        text = """
            [+1]: Mill three cards. If at least one Zombie card is milled this way, each opponent loses 2 life and you gain 2 life.
            [−2]: Target creature gets -X/-X until end of turn, where X is the number of Zombies you control.
            [−3]: You may cast Zombie spells from your graveyard this turn.
        """,
    ) parsesTo abilities(
        loyalty(1, mill(3, postBind = "milled"),
            ifThen(Condition.Compare(Value.Count(Objects.Where(Objects.Bound("milled"), sub("Zombie"))), Comparison.AtLeast, n(1)),
                loseLife(2, Players.Each(PlayerFilter.Opponent)), gainLife(2))),
        loyalty(-2, untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(Value.Times(zombiesYouControl, -1), Value.Times(zombiesYouControl, -1))),
            targets = listOf(slot("creature", creature))),
        loyalty(-3, doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Cast, holder = PlayerFilter.You, resultingSpell = sub("Zombie"))),
            Affected.Objects(Objects.Each(inYourGraveyard())), Duration.EndOfTurn))),
    )

    // CR 503.1a (an upkeep trigger), 701.17a, 400.7 (only land cards that are in their graveyard count)
    @Test
    fun patientMason() = card(
        name = "Patient Mason", cost = "{3}{U}{U}", type = "Enchantment",
        text = "At the beginning of your upkeep, target opponent mills three cards, then you draw a card for each land card put into their graveyard this way.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), mill(3, Players.Target("opponent"), postBind = "milled"),
            doing(Effect.Draw(Players.You, Value.Count(Objects.Where(Objects.Bound("milled"), and(land, inZone(Zone.Graveyard)))))),
            targets = listOf(targetOpponent)),
    )

    // CR 121.2 (each card drawn is a draw of its own), 701.17a
    @Test
    fun mindRust() = card(
        name = "Mind Rust", cost = "{2}{U}", type = "Enchantment",
        text = "Whenever you draw a card, each opponent mills two cards.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Draw(PlayerFilter.You)), mill(2, Players.Each(PlayerFilter.Opponent))),
    )

    // CR 118.12a ("unless": that player may sacrifice; one who can't or won't is dealt the damage), 701.21a (they sacrifice a creature they
    // control)
    @Test
    fun tyrantDrake() = card(
        name = "Tyrant Drake", cost = "{3}{R}{R}", type = "Creature — Dragon", pt = "5/5",
        text = """
            Flying
            When this creature enters, it deals 5 damage to target opponent unless that player sacrifices a creature of their choice.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf,
            Step.Pay(cost(sacrificeA(creature)), payer = Players.Target("opponent"), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), damage(5, Recipients(players = Players.Target("opponent")))),
            targets = listOf(targetOpponent)),
    )

    // CR 406.3, 601.2a (spells cast from exile this turn; no land is played this way, CR 305.9), 106.1a (ten mana of one color)
    @Test
    fun summitOfMight() = card(
        name = "Summit of Might", cost = "{7}{R}{R}{R}", type = "Sorcery",
        text = """
            Exile the top seven cards of your library. Until end of turn, you may cast spells from among them.
            If this spell was cast from your hand, add ten mana of any one color.
        """,
    ) parsesTo abilities(
        spell(
            move(Objects.LibraryCards(Players.You, n(7), fromTop = true), Zone.Exile, postBind = "exiled"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, holder = PlayerFilter.You)), Affected.Objects(Objects.Bound("exiled")),
                Duration.EndOfTurn)),
            ifThen(Condition.CastFrom(Zone.Hand, Objects.Self, owner = PlayerFilter.You), add(ManaKind.Choose(n(10)))),
        ),
    )

    // CR 702.8a (flash), 101.2 (can't be countered), 205.1a (a Human: its creature types replaced), 613.1f (it loses all abilities, then gains
    // hexproof, as written), 613.4b (base 1/1), 509.1b
    @Test
    fun mercurionTheFluid() = card(
        name = "Mercurion, the Fluid", cost = "{4}{W}{U}{B}", type = "Legendary Creature — Elder Dragon", pt = "7/7",
        text = """
            Flash
            This spell can't be countered.
            Flying
            Discard a card: Until end of turn, Mercurion becomes a Human with base power and toughness 1/1, loses all abilities, and gains hexproof. It can't be blocked this turn.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        static(Mechanic.CantBeCountered),
        Keyword.Flying,
        activated(cost(discardACard),
            untilEndOfTurn(Objects.Self, Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Human"))), replaceSubtypes = true),
                Mechanic.SetPowerToughness(n(1), n(1)), Mechanic.LoseAbilities(), has(Keyword.Hexproof)),
            untilEndOfTurn(Objects.Self, Mechanic.CantBeBlocked)),
    )

    // CR 702.11b-c (hexproof on a permanent and on a player), 702.11e, 611.2c (creatures that get hexproof later this turn are covered too)
    @Test
    fun scryingSpire() = card(
        name = "Scrying Spire", cost = null, type = "Land",
        text = """
            {T}: Add {C}.
            {1}, {T}: Until end of turn, your opponents and creatures your opponents control with hexproof can be the targets of spells and abilities you control as though they didn't have hexproof.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(mana("{1}"), tap),
            doing(Effect.ApplyMechanics(listOf(Mechanic.TargetableDespiteHexproof(by = you)), Affected.Players(Players.Each(PlayerFilter.Opponent)), Duration.EndOfTurn)),
            doing(Effect.ApplyMechanics(listOf(Mechanic.TargetableDespiteHexproof(by = you)),
                Affected.Objects(Objects.Each(and(creature, opponents, kw(Keyword.Hexproof)))), Duration.EndOfTurn))),
    )

    // CR 606.4, 205.1b (a creature in addition to its other types), 613.4b (base 5/5), 611.2b (until your next turn); the -7: any cards,
    // lands, instants and sorceries too, face down with only the characteristics listed, 5/5 artifact creatures (CR 708.2)
    @Test
    fun vezzakCruelTinker() = card(
        name = "Vezzak, Cruel Tinker", cost = "{4}{U}{U}", type = "Legendary Planeswalker — Tezzeret", loyalty = "4",
        text = """
            [+1]: Draw a card.
            [0]: Until your next turn, target artifact you control becomes a 5/5 creature in addition to its other types.
            [−7]: Put any number of cards from your hand onto the battlefield face down. They're 5/5 artifact creatures.
        """,
    ) parsesTo abilities(
        loyalty(1, draw(1)),
        loyalty(0, doing(Effect.ApplyMechanics(listOf(Mechanic.SetTypes(add = listOf(CardType.Creature)), Mechanic.SetPowerToughness(n(5), n(5))),
            Affected.Objects(target("artifact")), Duration.UntilYourNextTurn)), targets = listOf(slot("artifact", and(artifact, you)))),
        loyalty(-7,
            Step.Choose(Choice.Objects(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), min = n(0), max = null), bind = "chosen", chooser = Players.You),
            doing(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Battlefield, faceDown = true, faceDownAs = FaceDefinition(name = "",
                types = listOf(CardType.Artifact, CardType.Creature), power = PrintedNumber.Fixed(5), toughness = PrintedNumber.Fixed(5)))))),
    )

    // CR 614.12, 607.2d (the name chosen as it entered), 613.1d (layer 4: no land types, so no basic land type's mana ability, CR 305.6),
    // 613.1f (layer 6: the abilities lost, the granted one kept), 611.3a (every such land, as the game goes on)
    @Test
    fun highlandMoon() = card(
        name = "Highland Moon", cost = "{R}", type = "Enchantment",
        text = """
            As this enchantment enters, choose a nonbasic land card name.
            Lands your opponents control with the chosen name lose all land types and abilities, and they gain "{T}: Add one mana of any color."
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.AsEnters(listOf(
            Step.Choose(Choice.CardName(and(not(ObjectFilter.Super(Supertype.Basic)), land)), bind = "name", chooser = Players.You, remember = true)))))),
        static(Mechanic.LoseAllLandTypes, Mechanic.LoseAbilities(), has(activated(cost(tap), add(ManaKind.Choose(n(1))))),
            affects = Objects.Each(and(land, opponents, ObjectFilter.RememberedName("name")))),
    )

    // CR 509.1c (a requirement on every creature able to block it), 611.2c (creatures arriving later this turn too), 613.4c
    @Test
    fun proclaimMastery() = card(
        name = "Proclaim Mastery", cost = "{3}{G}{G}", type = "Sorcery",
        text = "Target creature gets +3/+3 until end of turn. All creatures able to block it this turn do so.",
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 3, 3),
            untilEndOfTurn(Objects.Each(creature), Mechanic.MustBlock(ObjectFilter.Is(target("creature")))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 702.19 (trample), 509.1a (it can block one more creature)
    @Test
    fun twinBarkhulk() = card(
        name = "Twin Barkhulk", cost = "{5}{G}{G}", type = "Creature — Treefolk", pt = "7/7",
        text = """
            Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
            This creature can block an additional creature each combat.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        static(Mechanic.CanBlockAdditional(1)),
    )

    // CR 603.2 (becomes the target of a spell), 701.21a, 509.1b (blocked only by Spirits), 115.1 ("another target": not this creature)
    @Test
    fun drownedShipmate() = card(
        name = "Drowned Shipmate", cost = "{1}{U}", type = "Creature — Spirit Pirate", pt = "2/2",
        text = """
            When this creature becomes the target of a spell, sacrifice it.
            This creature can't be blocked except by Spirits.
            {3}{U}: Another target creature you control can't be blocked this turn except by Spirits.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.BecomesTarget(ObjectFilter.Is(Objects.Self), by = spellFilter)), doing(Effect.Sacrifice(Objects.Self, by = Players.You))),
        static(Mechanic.CanBeBlockedOnlyBy(sub("Spirit"))),
        activated(cost(mana("{3}{U}")), untilEndOfTurn(target("creature"), Mechanic.CanBeBlockedOnlyBy(sub("Spirit"))),
            targets = listOf(slot("creature", and(another, creature, you)))),
    )
}
