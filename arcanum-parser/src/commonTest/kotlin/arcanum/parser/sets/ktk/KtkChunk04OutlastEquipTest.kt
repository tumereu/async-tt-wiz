package arcanum.parser.sets.ktk

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Supertype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** KTK chunk 04: Equipment, outlast, a counter the target had, a graveyard replacement of two events, free spells and planeswalkers. */
class KtkChunk04OutlastEquipTest {

    // ---- Equipment (CR 301.5, 702.6)

    // CR 601.2f, 602.2b: the cost of this Equipment's own equip ability, determined after its target is chosen; CR 105.2c: colorless
    @Test
    fun hollowflameBlade() = card(
        name = "Hollowflame Blade",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+2.
            Equip {3}
            This Equipment's equip ability costs {2} less to activate if it targets a colorless creature.
        """,
    ) parsesTo abilities(
        static(pt(2, 2), affects = equippedCreature),
        equip("{3}"),
        static(Mechanic.CostChange(and(ObjectFilter.AbilityOf(keyword = Keyword.Equip.Kind, source = ObjectFilter.Is(Objects.Self)),
            ObjectFilter.Targets(Objects.Each(and(colorlessOnly, creature)))), CostChange.Less(ManaCost.parse("{2}")!!, n(1)))),
    )

    // CR 113.1a: the ability is the equipped creature's, so "you" is that creature's controller and X its power as the ability resolves (CR 608.2h)
    @Test
    fun wyrmbannerThrone() = card(
        name = "Wyrmbanner Throne",
        cost = "{4}",
        type = "Legendary Artifact — Equipment",
        text = """
            Equipped creature has defender and "{2}, {T}: Other creatures you control gain trample and get +X/+X until end of turn, where X is this creature's power."
            Equip {3}
        """,
    ) parsesTo abilities(
        static(has(Keyword.Defender, activated(cost(mana("{2}"), tap),
            untilEndOfTurn(Objects.Each(and(another, creature, you)), has(Keyword.Trample), Mechanic.ModifyPowerToughness(power(Objects.Self), power(Objects.Self))))),
            affects = equippedCreature),
        equip("{3}"),
    )

    // CR 508.5: the player the equipped creature attacks
    @Test
    fun ribpiercerBow() = card(
        name = "Ribpiercer Bow",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Whenever equipped creature attacks, this Equipment deals 1 damage to target creature defending player controls.
            Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(ObjectFilter.Is(equippedCreature))), damage(1, toObjects(target("creature"))),
            targets = listOf(slot("creature", and(creature,
                ObjectFilter.ControlledBy(PlayerFilter.Is(Players.DefendingPlayerOf(Objects.EventObject(EventRole.Object)))))))),
        equip("{1}"),
    )

    // ---- Outlast (CR 702.107)

    // CR 602.2: the ability the outlast keyword stands for, activated by this creature's controller
    @Test
    fun steppeHerald() = card(
        name = "Steppe Herald",
        cost = "{W}",
        type = "Creature — Human Soldier",
        pt = "1/2",
        text = """
            ${outlastText("{2}{W}")}
            Whenever you activate this creature's outlast ability, create a 1/1 white Warrior creature token.
        """,
    ) parsesTo abilities(
        outlast("{2}{W}"),
        triggered(on(EventPattern.Activate(ObjectFilter.Is(Objects.Self), PlayerFilter.You, ability = ObjectFilter.AbilityOf(keyword = Keyword.Outlast.Kind))),
            create(creatureToken("Warrior", listOf(Color.White), 1, 1))),
    )

    // CR 702.107a alone
    @Test
    fun forsakenForebear() = card(
        name = "Forsaken Forebear",
        cost = "{B}",
        type = "Creature — Spirit Warrior",
        pt = "0/4",
        text = outlastText("{1}{B}"),
    ) parsesTo abilities(outlast("{1}{B}"))

    @Test
    fun saltRoadWarden() = card(
        name = "Salt-Road Warden",
        cost = "{3}{W}",
        type = "Creature — Human Scout",
        pt = "2/5",
        text = outlastText("{1}{W}"),
    ) parsesTo abilities(outlast("{1}{W}"))

    @Test
    fun houseBattleCleric() = sharesWithCounters("House Battle-Cleric", "{3}{W}", "Human Cleric", "3/2", "{W}", "lifelink", Keyword.Lifelink)

    @Test
    fun houseFalconer() = sharesWithCounters("House Falconer", "{2}{W}", "Human Soldier", "2/3", "{W}", "flying", Keyword.Flying)

    @Test
    fun steadfastBondKin() = sharesWithCounters("Steadfast Bond-Kin", "{1}{W}", "Dog Soldier", "2/1", "{1}{W}", "first strike", Keyword.FirstStrike)

    @Test
    fun farshotSquad() = sharesWithCounters("Farshot Squad", "{3}{G}", "Dog Archer", "3/3", "{1}{G}", "reach", Keyword.Reach,
        reminder = " (A creature with reach can block creatures with flying.)")

    @Test
    fun mireNightblade() = sharesWithCounters("Mire Nightblade", "{3}{B}", "Orc Assassin", "2/3", "{B}", "deathtouch", Keyword.Deathtouch)

    @Test
    fun tuskwardCaptain() = sharesWithCounters("Tuskward Captain", "{2}{G}", "Human Warrior", "2/3", "{G}", "trample", Keyword.Trample)

    /** "Outlast [outlast] / Each creature you control with a +1/+1 counter on it has [ability]." (CR 604.1, 611.3a: any of them, this creature too) */
    private fun sharesWithCounters(name: String, cost: String, subtypes: String, pt: String, outlast: String, ability: String, keyword: Keyword, reminder: String = "") = card(
        name = name,
        cost = cost,
        type = "Creature — $subtypes",
        pt = pt,
        text = """
            ${outlastText(outlast)}
            Each creature you control with a +1/+1 counter on it has $ability.$reminder
        """,
    ) parsesTo abilities(
        outlast(outlast),
        static(has(keyword), affects = Objects.Each(and(creature, you, withP1p1))),
    )

    // ---- Counters and graveyards

    // CR 608.2h: the counters the creature had as it last existed on the battlefield
    @Test
    fun serpentsDue() = card(
        name = "Serpent's Due",
        cost = "{4}{B}{B}",
        type = "Sorcery",
        text = "Destroy target creature. If that creature had a +1/+1 counter on it, create a 1/1 green Snake creature token.",
    ) parsesTo abilities(
        spell(destroy(target("creature")),
            ifThen(Condition.ObjectMatches(target("creature"), withP1p1), create(creatureToken("Snake", listOf(Color.Green), 1, 1))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 614.1a, 700.4: what dies is a permanent that is a creature, whoever controls it; elsewhere it is a creature card
    @Test
    fun orsaTheVanguard() = card(
        name = "Orsa, the Vanguard",
        cost = "{W}{B}{G}",
        type = "Legendary Creature — Human Soldier",
        pt = "4/4",
        text = """
            Whenever Orsa attacks, put a +1/+1 counter on another target tapped creature you control.
            If a nontoken creature an opponent owns would die or a creature card not on the battlefield would be put into an opponent's graveyard, exile that card instead.
        """,
    ) parsesTo abilities(
        triggered(attacksSelf, counters(target("creature")), targets = listOf(slot("creature", and(another, tapped, creature, you)))),
        static(
            exiledInstead(EventPattern.ZoneChange(and(not(token), creature, ownedByOpponent), from = Zone.Battlefield, to = Zone.Graveyard)),
            exiledInstead(EventPattern.ZoneChange(and(creature, ownedByOpponent), to = Zone.Graveyard, notFrom = Zone.Battlefield)),
        ),
    )

    // ---- Free spells and planeswalkers

    // CR 601.3e: the spell must be noncreature as it is cast; CR 118.9
    @Test
    fun ansaEnlightenedMaster() = card(
        name = "Ansa, Enlightened Master",
        cost = "{3}{U}{R}{W}",
        type = "Legendary Creature — Human Monk",
        pt = "3/2",
        text = """
            First strike, hexproof
            Whenever Ansa attacks, exile the top four cards of your library. Until end of turn, you may cast noncreature spells from among those cards without paying their mana costs.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        Keyword.Hexproof,
        triggered(attacksSelf,
            move(Objects.LibraryCards(Players.You, n(4), fromTop = true), Zone.Exile, postBind = "exiled"),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, resultingSpell = not(creature), withoutPaying = true, holder = PlayerFilter.You)),
                Affected.Objects(Objects.Bound("exiled")), Duration.EndOfTurn))),
    )

    // CR 205.1a (the card types are replaced, so it isn't a planeswalker), 205.4b (legendary), 114.3 (an emblem with two abilities)
    @Test
    fun orhanDragonVoice() = card(
        name = "Orhan, the Dragonvoiced",
        cost = "{3}{R}{R}",
        type = "Legendary Planeswalker — Sarkhan",
        loyalty = "4",
        text = """
            [+1]: Until end of turn, Orhan becomes a legendary 4/4 red Dragon creature with flying, indestructible, and haste. (He doesn't lose loyalty while he's not a planeswalker.)
            [−3]: Orhan deals 4 damage to target creature.
            [−6]: You get an emblem with "At the beginning of your draw step, draw two additional cards" and "At the beginning of your end step, discard your hand."
        """,
    ) parsesTo abilities(
        loyalty(1, untilEndOfTurn(Objects.Self,
            Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Dragon"))), addSupertypes = listOf(Supertype.Legendary),
                replaceTypes = true, replaceSubtypes = true),
            Mechanic.SetColors(listOf(ColorRef.Literal(Color.Red))),
            Mechanic.SetPowerToughness(n(4), n(4)),
            has(Keyword.Flying, Keyword.Indestructible, Keyword.Haste))),
        loyalty(-3, damage(4, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
        loyalty(-6, doing(Effect.CreateEmblem(listOf(
            triggered(stepBegins(TurnStep.Draw, PlayerFilter.You), draw(2)),
            triggered(yourEndStep, doing(Effect.Discard(Players.You, n(1), ObjectFilter.Any, objects = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))))),
        ), Players.You))),
    )

    // CR 611.2a, 611.2c: the creatures you control as it resolves, until your next turn
    @Test
    fun loricSolemnVisitor() = card(
        name = "Loric, Solemn Visitor",
        cost = "{2}{W}{B}",
        type = "Legendary Planeswalker — Sorin",
        loyalty = "4",
        text = """
            [+1]: Until your next turn, creatures you control get +1/+0 and gain lifelink.
            [−2]: Create a 2/2 black Vampire creature token with flying.
            [−6]: You get an emblem with "At the beginning of each opponent's upkeep, that player sacrifices a creature of their choice."
        """,
    ) parsesTo abilities(
        loyalty(1, Step.Do(Effect.ApplyMechanics(listOf(pt(1, 0), has(Keyword.Lifelink)), Affected.Objects(Objects.Each(creatureYouControl)), Duration.UntilYourNextTurn))),
        loyalty(-2, create(creatureToken("Vampire", listOf(Color.Black), 2, 2, listOf(Keyword.Flying)))),
        loyalty(-6, doing(Effect.CreateEmblem(listOf(
            triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Opponent),
                Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Active))), n(1), n(1)), bind = "sacrificed", chooser = Players.Active),
                doing(Effect.Sacrifice(Objects.Bound("sacrificed")))),
        ), Players.You))),
    )

    private val colorlessOnly: ObjectFilter = ObjectFilter.Colorless
    private val ownedByOpponent: ObjectFilter = ObjectFilter.OwnedBy(PlayerFilter.Opponent)

    /** "exile that card instead" (CR 614.1a) */
    private fun exiledInstead(event: EventPattern): Mechanic = Mechanic.Replacement(event, modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))
}
