package arcanum.parser.sets.eld

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.none
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ELD chunk 03: Auras (CR 303.4), fight (CR 701.14) and mill (CR 701.17). */
class EldChunk03EnchantFightMillTest {
    private val enchantCreature = enchant(creature)
    private val creatureYouDontControl = and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))
    private val eachPlayer = Players.Each(PlayerFilter.Any)

    /** A player's own graveyard holding [n] or more cards (CR 404.1), the player being the one tested. */
    private fun graveyardHolds(n: Int) =
        Condition.Exists(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Tested))), atLeast = n)

    // CR 611.3a, 613.4c: the -6/-0 applies instead of the -2/-0 while the enchanted creature's controller has seven or more cards in their
    // graveyard (CR 404.1); "its controller" is the enchanted creature's
    @Test
    fun dwindlingCharm() = card(
        name = "Dwindling Charm",
        cost = "{U}",
        type = "Enchantment — Aura",
        text = """
            Flash
            Enchant creature
            Enchanted creature gets -2/-0. It gets -6/-0 instead as long as its controller has seven or more cards in their graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchantCreature,
        static(pt(-2, 0), affects = enchanted, condition = Condition.Not(controllerHasSeven)),
        static(pt(-6, 0), affects = enchanted, condition = controllerHasSeven),
    )
    private val controllerHasSeven = Condition.ObjectMatches(enchanted, ObjectFilter.ControlledBy(PlayerFilter.Where(graveyardHolds(7))))

    // CR 613.4c: the count changes as artifacts and enchantments come and go
    @Test
    fun gleamingTribute() = card(
        name = "Gleaming Tribute",
        cost = "{1}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +1/+1 for each artifact and/or enchantment you control.
        """,
    ) parsesTo abilities(
        enchantCreature,
        static(Mechanic.ModifyPowerToughness(artifactsAndEnchantments, artifactsAndEnchantments), affects = enchanted),
    )
    private val artifactsAndEnchantments = count(and(or(artifact, enchantment), you))

    // CR 603.6a, 502.3
    @Test
    fun spellboundDoze() = card(
        name = "Spellbound Doze",
        cost = "{1}{U}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, tap enchanted creature.
            Enchanted creature doesn't untap during its controller's untap step.
        """,
    ) parsesTo abilities(
        enchantCreature,
        triggered(entersSelf, tapIt(enchanted)),
        static(Mechanic.DoesntUntap, affects = enchanted),
    )

    // CR 613.1d (types), 613.1e (colour), 613.1f (abilities), 613.4b (base power and toughness); CR 205.1a: it loses its other types
    @Test
    fun toadishCurse() = card(
        name = "Toadish Curse",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature loses all abilities and is a blue Frog creature with base power and toughness 1/1. (It loses all other card types and creature types.)
        """,
    ) parsesTo abilities(
        enchantCreature,
        static(*becomes(Color.Blue, "Frog", 1), affects = enchanted),
    )

    // CR 603.6a (the draw), 613.1d-f, 613.4b
    @Test
    fun elkenshape() = card(
        name = "Elkenshape",
        cost = "{1}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, draw a card.
            Enchanted creature loses all abilities and is a green Elk creature with base power and toughness 3/3. (It loses all other card types and creature types.)
        """,
    ) parsesTo abilities(
        enchantCreature,
        triggered(entersSelf, draw(1)),
        static(*becomes(Color.Green, "Elk", 3), affects = enchanted),
    )

    private fun becomes(color: Color, subtype: String, size: Int) = arrayOf(
        Mechanic.LoseAbilities(),
        Mechanic.SetColors(listOf(ColorRef.Literal(color))),
        Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype(subtype))), replaceTypes = true, replaceSubtypes = true),
        Mechanic.SetPowerToughness(n(size), n(size)),
    )

    // CR 205.1b: "in addition to its other types" keeps them; CR 702.17 (reach)
    @Test
    fun toweringSprout() = card(
        name = "Towering Sprout",
        cost = "{3}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +3/+3, has reach, and is a Giant in addition to its other types.
        """,
    ) parsesTo abilities(
        enchantCreature,
        static(pt(3, 3), has(Keyword.Reach), Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Giant")))), affects = enchanted),
    )

    // CR 303.4a (an Aura's enchant restriction), 508.1c, 509.1b, 602.5a
    @Test
    fun lockedInTheSpire() = card(
        name = "Locked in the Spire",
        cost = "{1}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature without flying
            Enchanted creature can't attack or block, and its activated abilities can't be activated.
        """,
    ) parsesTo abilities(
        enchant(and(creature, not(kw(Keyword.Flying.kind)))),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), Mechanic.CantBeActivated(manaAbilities = true), affects = enchanted),
    )

    // CR 701.14a (fight); CR 608.2b-c: "if it's a Knight" is the creature you control, checked as the spell resolves
    @Test
    fun lanceDuel() = card(
        name = "Lance Duel",
        cost = "{1}{R}",
        type = "Sorcery",
        text = "Choose target creature you control and target creature you don't control. The creature you control gets +2/+1 until end of turn if it's a Knight. Then those creatures fight each other. (Each deals damage equal to its power to the other.)",
    ) parsesTo abilities(
        spell(
            ifThen(Condition.ObjectMatches(target("creature"), sub("Knight")), pump(target("creature"), 2, 1)),
            doing(Effect.Fight(target("creature"), target("other creature"))),
            targets = listOf(slot("creature", creatureYouControl), slot("other creature", creatureYouDontControl)),
        ),
    )

    // CR 603.2 (this creature or another creature you control entering), 701.14a, 115.6 ("up to one": none is legal)
    @Test
    fun brambleMammoth() = card(
        name = "Bramble Mammoth",
        cost = "{5}{G}{G}",
        type = "Creature — Elephant",
        pt = "6/6",
        text = """
            Trample
            Whenever this creature or another creature you control enters, this creature fights up to one target creature you don't control.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(enters(or(isSelf, and(another, creature, you))), doing(Effect.Fight(Objects.Self, target("creature"))),
            targets = listOf(slot("creature", creatureYouDontControl, min = 0))),
    )

    // CR 701.14a, 111.10b (Food), 702.12 (indestructible), 701.26a (tap)
    @Test
    fun hungryWolf() = card(
        name = "Hungry Wolf",
        cost = "{2}{G}{G}",
        type = "Creature — Wolf",
        pt = "3/3",
        text = """
            When this creature enters, it fights up to one target creature you don't control.
            Sacrifice a Food: Put a +1/+1 counter on this creature. It gains indestructible until end of turn. Tap it.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.Fight(Objects.Self, target("creature"))), targets = listOf(slot("creature", creatureYouDontControl, min = 0))),
        activated(cost(sacrificeA(aFood)), counters(Objects.Self), gains(Objects.Self, Keyword.Indestructible), tapIt(Objects.Self)),
    )

    // CR 402.2 (no maximum hand size, every player), 107.3a ({X}{X}: X announced, paid twice), 701.17a: each opponent mills as many cards as
    // their own hand holds, all at once (CR 608.2f)
    @Test
    fun folioOfWhims() = card(
        name = "Folio of Whims",
        cost = "{1}{U}",
        type = "Artifact — Book",
        text = """
            Players have no maximum hand size.
            {X}{X}, {T}: Each player draws X cards.
            {2}{U}, {T}: Each opponent mills cards equal to the number of cards in their hand.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.NoMaximumHandSize, players = eachPlayer),
        Ability.Activated(cost(mana("{X}{X}"), tap), Instructions(steps = listOf(Step.Do(Effect.Draw(eachPlayer, Value.Announced("X")))), announced = listOf("X")),
            anyTime),
        activated(cost(mana("{2}{U}"), tap), Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), bind = "player", together = true,
            steps = listOf(Step.Do(Effect.Mill(Players.Bound("player"), Value.HandSize(Players.Bound("player"))))))),
    )

    // CR 603.2 (one ability, three events), 700.4 (dies), 603.10a (dying and leaving a graveyard look back), 400.1 (from anywhere but the
    // battlefield: library, hand, stack, exile, command); 701.17a
    @Test
    fun sirMordrainTheGrim() = card(
        name = "Sir Mordrain, the Grim",
        cost = "{3}{B}{B}",
        type = "Legendary Creature — Human Knight",
        pt = "5/4",
        text = """
            Whenever another creature dies, or a creature card is put into a graveyard from anywhere other than the battlefield, or a creature card leaves your graveyard, Sir Mordrain deals 1 damage to each opponent.
            {1}{B}: Each player mills a card. (They each put the top card of their library into their graveyard.)
        """,
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(
            EventPattern.ZoneChange(and(another, creature), from = Zone.Battlefield, to = Zone.Graveyard),
            EventPattern.ZoneChange(and(creature, cardFilter), to = Zone.Graveyard, notFrom = Zone.Battlefield),
            // only cards are in a graveyard (a token there ceases to exist, CR 111.7, 704.5d), so the filter needs no "card"
            EventPattern.ZoneChange(and(creature, ObjectFilter.OwnedBy(PlayerFilter.You)), from = Zone.Graveyard))),
            damage(1, eachOpponent)),
        activated(cost(mana("{1}{B}")), mill(1, eachPlayer)),
    )

    // CR 508.1c (can't attack unless): a player with fewer than seven cards in their graveyard, and the planeswalkers they control and the
    // battles they protect, can't be attacked by it (CR 506.2, 508.1b); 509.1b (can't block unless), 402.1, 701.17a
    @Test
    fun vantressWatcher() = card(
        name = "Vantress Watcher",
        cost = "{1}{U}",
        type = "Artifact Creature — Gargoyle",
        pt = "5/4",
        text = """
            Flying
            This creature can't attack unless defending player has seven or more cards in their graveyard.
            This creature can't block unless you have four or more cards in hand.
            {T}: Each player mills a card.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CantAttack(Recipients(
            objects = Objects.Each(ObjectFilter.Or(listOf(and(ObjectFilter.Type(CardType.Planeswalker), ObjectFilter.ControlledBy(fewerThanSeven)),
                and(ObjectFilter.Type(CardType.Battle), ObjectFilter.ProtectedBy(fewerThanSeven))))),
            players = Players.Each(fewerThanSeven)))),
        static(Mechanic.CantBlock(ObjectFilter.Any), condition = Condition.Not(Condition.Compare(Value.HandSize(Players.You), Comparison.AtLeast, n(4)))),
        activated(cost(tap), mill(1, eachPlayer)),
    )
    private val fewerThanSeven = PlayerFilter.Where(Condition.Not(graveyardHolds(7)))

    // CR 510.1a, 510.3a (combat damage to a player); 701.17a: every player mills
    @Test
    fun eyePlucker() = card(
        name = "Eye Plucker",
        cost = "{B}",
        type = "Creature — Faerie",
        pt = "1/1",
        text = """
            Flying
            Whenever this creature deals combat damage to a player, each player mills a card. (Each player puts the top card of their library into their graveyard.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(combatDamageToAPlayer, mill(1, eachPlayer)),
    )

    // CR 715.3 (Adventure), 701.17a
    @Test
    fun merfolkTruthkeeper() = cardFaces(Layout.Adventure,
        card(name = "Merfolk Truthkeeper", cost = "{U}", type = "Creature — Merfolk Wizard", pt = "0/4") to none,
        card(name = "Delve Deeper", cost = "{U}", type = "Sorcery — Adventure",
            text = "Target player mills four cards. (Then exile this card. You may cast the creature later from exile.)",
        ) to abilities(spell(mill(4, players = Players.Target("player")), targets = listOf(targetPlayer))),
    )

    // CR 701.17a (each opponent mills), 701.22a (scry), 608.2c ("Then")
    @Test
    fun hastyApprentice() = card(
        name = "Hasty Apprentice",
        cost = "{U}",
        type = "Creature — Human Wizard",
        pt = "1/2",
        text = "When this creature enters, each opponent mills two cards. Then you scry 2. (Look at the top two cards of your library, then put any number of them on the bottom and the rest on top in any order.)",
    ) parsesTo abilities(
        triggered(entersSelf, mill(2, Players.Each(PlayerFilter.Opponent)), scry(2)),
    )
}
