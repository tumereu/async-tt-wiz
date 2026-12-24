package arcanum.parser.sets.emn

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Status
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Eldritch Moon chunk 02: Equipment (CR 301.5, 702.6a), the madness cards (CR 702.35a), and a land that puts cards its controller is made to discard
 * on top of their library (CR 614.1a, 701.9c).
 */
class EmnChunk02EquipmentMadnessTest {
    /** "[the creature] didn't deal combat damage to [to] this turn" (CR 120.2a). */
    private fun dealtNoCombatDamage(to: RecipientFilter): ObjectFilter =
        not(ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Any, to, combat = true), role = EventRole.Source))

    // ---- Equipment

    // CR 509.1c: a requirement that one Eldrazi block it; CR 613.4c, 301.5f
    @Test
    fun horrorHuntersFalchion() = card(
        name = "Horror Hunter's Falchion",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +3/+1 and must be blocked by an Eldrazi if able.
            Equip {4} ({4}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(3, 1), Mechanic.MustBeBlockedBy(sub("Eldrazi")), affects = equippedCreature),
        equip("{4}"),
    )

    // CR 603.4: the intervening if is about the creature it is attached to as the end step begins and as the ability resolves (301.5f); 701.21a
    @Test
    fun parchedHatchet() = card(
        name = "Parched Hatchet",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +4/+0.
            At the beginning of your end step, if equipped creature didn't deal combat damage to a creature this turn, sacrifice it.
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(4, 0), affects = equippedCreature),
        triggered(yourEndStep, doing(Effect.Sacrifice(equippedCreature, by = Players.You)),
            interveningIf = Condition.ObjectMatches(equippedCreature, dealtNoCombatDamage(RecipientFilter(objects = creature)))),
        equip("{2}"),
    )

    // CR 613.4c, 613.1f
    @Test
    fun parishionersBuckler() = card(
        name = "Parishioner's Buckler",
        cost = "{0}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +0/+3 and has vigilance.
            Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(0, 3), has(Keyword.Vigilance), affects = equippedCreature),
        equip("{3}"),
    )

    // CR 613.4c
    @Test
    fun zealotsQuarterstaff() = card(
        name = "Zealot's Quarterstaff",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+2.
            Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(2, 2), affects = equippedCreature),
        equip("{3}"),
    )

    // CR 502.3: its controller's next untap step; CR 701.3d: "that permanent" is the one it was attached to
    @Test
    fun fleshwrightsSuture() = card(
        name = "Fleshwright's Suture",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +3/+3.
            Whenever equipped creature attacks, it doesn't untap during its controller's next untap step.
            Whenever this Equipment becomes unattached from a permanent, sacrifice that permanent.
            Equip {2}
        """,
    ) parsesTo abilities(
        static(pt(3, 3), affects = equippedCreature),
        triggered(on(EventPattern.Attack(ObjectFilter.Is(equippedCreature))), doesntUntapNext(Objects.EventObject(EventRole.Object))),
        triggered(on(EventPattern.Unattach(objects = ObjectFilter.Is(Objects.Self), from = ObjectFilter.Category(ObjectCategory.Permanent))),
            doing(Effect.Sacrifice(Objects.EventObject(EventRole.From), by = Players.You))),
        equip("{2}"),
    )

    // CR 509.1c, 611.3a: the same words under "as long as equipped creature is attacking"
    @Test
    fun gallowsHalberd() = card(
        name = "Gallows Halberd",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            As long as equipped creature is attacking, it has first strike and must be blocked by a Horror if able.
            Equip {2}
        """,
    ) parsesTo abilities(
        static(has(Keyword.FirstStrike), Mechanic.MustBeBlockedBy(sub("Horror")), affects = equippedCreature,
            condition = Condition.ObjectMatches(equippedCreature, ObjectFilter.HasStatus(Status.Attacking))),
        equip("{2}"),
    )

    // ---- Madness (CR 702.35a)

    // CR 602.1a, 701.27a: three others sacrificed as the cost; back face CR 701.27a, 701.21a, 609.3: that opponent chooses three
    @Test
    fun outcastOfHouseVarro() = cardFaces(Layout.Transform,
        card(
            name = "Outcast of House Varro",
            cost = "{3}{B}{B}",
            type = "Creature — Vampire Horror",
            pt = "3/3",
            text = """
                Flying
                Sacrifice three other creatures: Transform this creature.
                Madness {B}{B}{B} $madnessText
            """,
        ) to abilities(
            Keyword.Flying,
            activated(cost(CostPart.Sacrifice(CostObjects.Choose(and(another, creature), count = n(3)))), transformSelf),
            madness("{B}{B}{B}"),
        ),
        card(
            name = "Unmaker of Lineages",
            cost = null,
            type = "Creature — Eldrazi Vampire",
            pt = "6/5",
            text = """
                Flying
                When this creature transforms into Unmaker of Lineages, target opponent sacrifices three creatures of their choice.
            """,
        ) to abilities(
            Keyword.Flying,
            triggered(on(EventPattern.Transform(and(ObjectFilter.Is(Objects.Self), ObjectFilter.Named("Unmaker of Lineages")))),
                *sacrificesOfTheirChoice(Players.Target("opponent"), 3, creature), targets = listOf(targetOpponent)),
        ),
    )

    // CR 701.21a, 609.3: the same number words for a target player
    @Test
    fun gallowsTithe() = card(
        name = "Gallows Tithe",
        cost = "{3}{B}",
        type = "Sorcery",
        text = "Target player sacrifices two creatures of their choice.",
    ) parsesTo abilities(
        spell(*sacrificesOfTheirChoice(Players.Target("player"), 2, creature), targets = listOf(targetPlayer)),
    )

    // CR 115.6: "up to two"; CR 611.2c: both until end of turn
    @Test
    fun forsakeSanity() = card(
        name = "Forsake Sanity",
        cost = "{2}{R}",
        type = "Instant",
        text = """
            Up to two target creatures each get +1/+0 and gain first strike until end of turn. (They deal combat damage before creatures without first strike.)
            Madness {1}{R} $madnessText
        """,
    ) parsesTo abilities(
        spell(pump(target("creatures"), 1, 0, has(Keyword.FirstStrike)), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
        madness("{1}{R}"),
    )

    // CR 120.1
    @Test
    fun distillersSalute() = card(
        name = "Distiller's Salute",
        cost = "{4}{R}",
        type = "Sorcery",
        text = """
            Distiller's Salute deals 4 damage to target creature.
            Madness {1}{R} $madnessText
        """,
    ) parsesTo abilities(
        spell(damage(4, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
        madness("{1}{R}"),
    )

    // CR 603.4: no cards in hand as it triggers and as it resolves
    @Test
    fun crimsonHallCleric() = card(
        name = "Crimson Hall Cleric",
        cost = "{2}{B}{R}",
        type = "Creature — Vampire Cleric",
        pt = "4/4",
        text = """
            Whenever this creature enters or attacks, if you have no cards in hand, this creature deals 2 damage to any target.
            Madness {1}{B}{R} $madnessText
        """,
    ) parsesTo abilities(
        triggered(entersOrAttacksSelf, damage(2, toAny), targets = listOf(anyTarget),
            interveningIf = Condition.Not(Condition.Exists(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), atLeast = 1))),
        madness("{1}{B}{R}"),
    )

    // CR 701.26a, 502.3: "their controller's" is each creature's own
    @Test
    fun frigidGrip() = card(
        name = "Frigid Grip",
        cost = "{2}{U}",
        type = "Instant",
        text = """
            Tap up to two target creatures. Those creatures don't untap during their controller's next untap step.
            Madness {3}{U} $madnessText
        """,
    ) parsesTo abilities(
        spell(tapIt(target("creatures")), doesntUntapNext(target("creatures")), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
        madness("{3}{U}"),
    )

    // CR 613.4c, 613.1f
    @Test
    fun feverOfTheVeins() = card(
        name = "Fever of the Veins",
        cost = "{1}{R}",
        type = "Sorcery",
        text = """
            Target creature gets +2/+2 and gains trample until end of turn.
            Madness {R} $madnessText
        """,
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 2, has(Keyword.Trample)), targets = listOf(slot("creature", creature))),
        madness("{R}"),
    )

    // CR 508.1d
    @Test
    fun ravenousGluttons() = card(
        name = "Ravenous Gluttons",
        cost = "{2}{R}{R}",
        type = "Creature — Vampire Berserker",
        pt = "5/3",
        text = """
            This creature attacks each combat if able.
            Madness {3}{R} $madnessText
        """,
    ) parsesTo abilities(
        static(Mechanic.MustAttack()),
        madness("{3}{R}"),
    )

    // CR 510.3a; CR 611.2a: the exiled card may be played until end of turn
    @Test
    fun cliffsideHaruspex() = card(
        name = "Cliffside Haruspex",
        cost = "{2}{R}",
        type = "Creature — Vampire Horror",
        pt = "3/2",
        text = """
            Trample
            Whenever this creature deals combat damage to a player, exile the top card of your library. Until end of turn, you may play that card.
            Madness {1}{R} $madnessText
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(combatDamageToAPlayer,
            doing(Effect.Move(Objects.LibraryCards(of = Players.You, count = n(1), fromTop = true), Destination(Zone.Exile), postBind = "exiled")),
            untilEndOfTurn(Objects.Bound("exiled"), Mechanic.MayPlay(from = Zone.Exile, how = PlayKind.Play, holder = PlayerFilter.You))),
        madness("{1}{R}"),
    )

    // CR 702.35a
    @Test
    fun warpedBloodkin() = card(
        name = "Warped Bloodkin",
        cost = "{3}{B}",
        type = "Creature — Vampire Horror",
        pt = "3/3",
        text = "Madness {2}{B} $madnessText",
    ) parsesTo abilities(
        madness("{2}{B}"),
    )

    // ---- Where a discarded card goes

    // CR 614.1a, 701.9c: revealed onto the library "instead of putting it anywhere else": any discard an opponent's spell or ability causes
    @Test
    fun drownyardCollege() = card(
        name = "Drownyard College",
        cost = null,
        type = "Land",
        text = """
            If a spell or ability an opponent controls causes you to discard a card, you may reveal that card and put it on top of your library instead of putting it anywhere else.
            {T}: Add {C}.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.Replacement(EventPattern.Discard(ObjectFilter.Any, PlayerFilter.You, causedBy = opponents),
            modify = listOf(Modification.ChangeDestination(Destination(Zone.Library, libraryPosition = 0), reveal = true)), optional = true)),
            affects = Affected.Objects(Objects.Self)),
        addOne("{C}"),
    )
}
