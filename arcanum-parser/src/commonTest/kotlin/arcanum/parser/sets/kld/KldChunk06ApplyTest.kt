package arcanum.parser.sets.kld

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Kaladesh chunk 06: power and toughness changes and granted keywords until end of turn, some only for artifact creatures, Vehicles made
 * creatures (CR 205.1b), affinity (CR 702.41) and triggers on artifacts entering and on getting energy.
 */
class KldChunk06ApplyTest {
    // CR 608.2h: whether it's an artifact creature is checked as the spell resolves
    @Test
    fun forgedToEndure() = card(
        name = "Forged to Endure",
        cost = "{W}",
        type = "Instant",
        text = "Target creature gets +2/+2 until end of turn. If it's an artifact creature, it gains indestructible until end of turn. (Damage and effects that say \"destroy\" don't destroy it.)",
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 2, 2),
            ifThen(Condition.ObjectMatches(target("creature"), and(artifact, creature)), gains(target("creature"), Keyword.Indestructible)),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 115.1, 608.2h: only an attacking creature is a legal target
    @Test
    fun forgedToShatter() = card(
        name = "Forged to Shatter",
        cost = "{R}",
        type = "Instant",
        text = "Target attacking creature gets +3/+3 until end of turn. If it's an artifact creature, it gains trample until end of turn.",
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 3, 3),
            ifThen(Condition.ObjectMatches(target("creature"), and(artifact, creature)), gains(target("creature"), Keyword.Trample)),
            targets = listOf(slot("creature", and(attacking, creature))),
        ),
    )

    // CR 110.2a: a creature card from any graveyard, under your control; CR 700.4: dies
    @Test
    fun fiendOfGrimDesigns() = card(
        name = "Fiend of Grim Designs",
        cost = "{3}{B}{B}{B}",
        type = "Creature — Demon",
        pt = "5/5",
        text = """
            Flying
            When this creature enters, all other creatures get -2/-2 until end of turn.
            Whenever another creature dies, you get {E} (an energy counter).
            {2}{B}, Pay {E}{E}{E}{E}: Put target creature card from a graveyard onto the battlefield tapped under your control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, pump(Objects.Each(and(another, creature)), -2, -2)),
        triggered(dies(and(another, creature)), getEnergy(1)),
        activated(
            cost(mana("{2}{B}"), payEnergy(4)),
            move(target("card"), Zone.Battlefield, tapped = true, controller = Players.You),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard)))),
        ),
    )

    // CR 700.2: a modal spell with one mode chosen
    @Test
    fun contrivedStrength() = card(
        name = "Contrived Strength",
        cost = "{3}{G}{W}",
        type = "Sorcery",
        text = """
            Choose one —
            • Target creature gets +5/+5 and gains trample until end of turn.
            • Creatures you control get +2/+2 and gain vigilance until end of turn.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(pump(target("creature"), 5, 5, has(Keyword.Trample)), targets = listOf(slot("creature", creature))),
            mode(pump(Objects.Each(creatureYouControl), 2, 2, has(Keyword.Vigilance))),
        ))),
    )

    // CR 702.41a: affinity for artifacts; CR 509.1b
    @Test
    fun cogwiseSerpent() = card(
        name = "Cogwise Serpent",
        cost = "{5}{U}{U}",
        type = "Creature — Serpent",
        pt = "5/6",
        text = """
            Affinity for artifacts (This spell costs {1} less to cast for each artifact you control.)
            {5}{U}: This creature can't be blocked this turn.
        """,
    ) parsesTo abilities(
        Keyword.Affinity(artifact, "artifacts"),
        activated(cost(mana("{5}{U}")), untilEndOfTurn(Objects.Self, Mechanic.CantBeBlocked)),
    )

    // CR 122.1: no counters of any kind
    @Test
    fun perilousMiasma() = card(
        name = "Perilous Miasma",
        cost = "{2}{B}{G}",
        type = "Sorcery",
        text = "Creatures with no counters on them get -2/-2 until end of turn.",
    ) parsesTo abilities(
        spell(pump(Objects.Each(and(creature, not(ObjectFilter.HasCounter(null, atLeast = 1)))), -2, -2)),
    )

    // CR 613.1b: control changes in layer 2; CR 701.26b: untap
    @Test
    fun commandeeredGoods() = card(
        name = "Commandeered Goods",
        cost = "{1}{R}{R}",
        type = "Sorcery",
        text = "Gain control of target artifact or creature until end of turn. Untap it. It gains haste until end of turn.",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("permanent"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("permanent")),
            gains(target("permanent"), Keyword.Haste),
            targets = listOf(slot("permanent", or(artifact, creature))),
        ),
    )

    // CR 115.1: up to one target may be none; CR 603.2e: "becomes untapped"; CR 118.12: "you may pay"
    @Test
    fun passkeyOfTheMetropolis() = card(
        name = "Passkey of the Metropolis",
        cost = "{2}",
        type = "Artifact",
        text = """
            {T}, Discard a card: Up to one target creature can't be blocked this turn.
            Whenever this artifact becomes untapped, you may pay {2}. If you do, draw a card.
        """,
    ) parsesTo abilities(
        activated(cost(tap, discardACard), untilEndOfTurn(target("creature"), Mechanic.CantBeBlocked),
            targets = listOf(slot("creature", creature, min = 0))),
        triggered(on(EventPattern.Untap(ObjectFilter.Is(Objects.Self))),
            Step.Pay(manaCost("{2}"), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), draw(1))),
    )

    // CR 608.2c, 120.1: the first creature deals the damage
    @Test
    fun wayOfTheThicket() = card(
        name = "Way of the Thicket",
        cost = "{1}{G}",
        type = "Sorcery",
        text = "Target creature you control gains vigilance and trample until end of turn. It deals damage equal to its power to target creature you don't control.",
    ) parsesTo abilities(
        spell(
            gains(target("creature"), Keyword.Vigilance, Keyword.Trample),
            damage(power(target("creature")), toObjects(target("creature you don't control")), source = target("creature")),
            targets = listOf(slot("creature", creatureYouControl),
                slot("creature you don't control", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))))),
        ),
    )

    // CR 509.1b
    @Test
    fun turncoatTactics() = card(
        name = "Turncoat Tactics",
        cost = "{R}",
        type = "Sorcery",
        text = """
            Target creature can't block this turn.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Any)), draw(1), targets = listOf(slot("creature", creature))),
    )

    // CR 702.15, 702.12
    @Test
    fun rushOfSinew() = card(
        name = "Rush of Sinew",
        cost = "{1}{B}",
        type = "Instant",
        text = "Target creature gets +1/+0 and gains lifelink and indestructible until end of turn. (Damage dealt by that creature also causes its controller to gain that much life, and it can't be destroyed by damage or effects that say \"destroy.\")",
    ) parsesTo abilities(
        spell(pump(target("creature"), 1, 0, has(Keyword.Lifelink, Keyword.Indestructible)), targets = listOf(slot("creature", creature))),
    )

    // CR 603.6a: an artifact entering under your control
    @Test
    fun droolingGremlins() = card(
        name = "Drooling Gremlins",
        cost = "{2}{R}",
        type = "Creature — Gremlin",
        pt = "2/3",
        text = "Whenever an artifact you control enters, this creature gets +2/+0 and gains trample until end of turn.",
    ) parsesTo abilities(
        triggered(enters(and(artifact, you)), pump(Objects.Self, 2, 0, has(Keyword.Trample))),
    )

    // CR 602.1: three activated abilities, any number of times each
    @Test
    fun skyhullProwler() = card(
        name = "Skyhull Prowler",
        cost = "{2}{R}{R}",
        type = "Creature — Cat Dragon",
        pt = "3/3",
        text = """
            Flying
            {R}: This creature gets +1/+0 until end of turn.
            {R}: This creature gains first strike until end of turn.
            {R}: This creature gains haste until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(manaCost("{R}"), pump(Objects.Self, 1, 0)),
        activated(manaCost("{R}"), gains(Objects.Self, Keyword.FirstStrike)),
        activated(manaCost("{R}"), gains(Objects.Self, Keyword.Haste)),
    )

    // CR 205.1b: the Vehicles keep their other card types, supertypes and subtypes (the types are added, none replaced); CR 608.2c: in order, so
    // they get the +2/+0 too
    @Test
    fun revTheMotors() = card(
        name = "Rev the Motors",
        cost = "{3}{R}",
        type = "Sorcery",
        text = "Vehicles you control become artifact creatures until end of turn. Creatures you control get +2/+0 until end of turn.",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(Objects.Each(and(vehicle, you)), Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature), replaceTypes = false)),
            pump(Objects.Each(creatureYouControl), 2, 0),
        ),
    )

    // CR 700.2d: one or both modes, each with its own target
    @Test
    fun deftCut() = card(
        name = "Deft Cut",
        cost = "{1}{B}",
        type = "Instant",
        text = """
            Choose one or both —
            • Target creature gets -1/-1 until end of turn.
            • Put a +1/+1 counter on target creature.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(pump(target("creature"), -1, -1), targets = listOf(slot("creature", creature))),
            mode(counters(target("creature")), targets = listOf(slot("creature", creature))),
            max = 2,
        ))),
    )

    // CR 122.1, 107.14: once each time you get energy, however much
    @Test
    fun borderlandGlutton() = card(
        name = "Borderland Glutton",
        cost = "{3}{R}",
        type = "Creature — Gremlin",
        pt = "2/2",
        text = """
            Trample
            Whenever you get one or more {E} (energy counters), this creature gets +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(on(EventPattern.PlayerCountersPut(PlayerFilter.You, CounterKind.Energy)), pump(Objects.Self, 2, 2)),
    )

    // CR 603.4: the intervening if; CR 608.2c: three or more artifacts are counted as it resolves
    @Test
    fun gearworkParagon() = card(
        name = "Gearwork Paragon",
        cost = "{W}",
        type = "Creature — Dwarf Artificer",
        pt = "1/1",
        text = "At the beginning of combat on your turn, if you control an artifact, this creature gets +2/+1 until end of turn. If you control three or more artifacts, it also gains first strike until end of turn.",
    ) parsesTo abilities(
        triggered(
            beginningOfCombatOnYourTurn,
            pump(Objects.Self, 2, 1),
            ifThen(Condition.Exists(and(artifact, you), atLeast = 3), gains(Objects.Self, Keyword.FirstStrike)),
            interveningIf = Condition.Exists(and(artifact, you), atLeast = 1),
        ),
    )

    // CR 702.111
    @Test
    fun solderquickMonitor() = card(
        name = "Solderquick Monitor",
        cost = "{3}",
        type = "Artifact Creature — Lizard",
        pt = "3/2",
        text = "{R}: This creature gains menace until end of turn.",
    ) parsesTo abilities(
        activated(manaCost("{R}"), gains(Objects.Self, Keyword.Menace)),
    )

    // CR 603.6a
    @Test
    fun solderquickArtificer() = card(
        name = "Solderquick Artificer",
        cost = "{3}{U}",
        type = "Creature — Human Artificer",
        pt = "3/3",
        text = "Whenever an artifact you control enters, this creature gains flying until end of turn.",
    ) parsesTo abilities(
        triggered(enters(and(artifact, you)), gains(Objects.Self, Keyword.Flying)),
    )
}
