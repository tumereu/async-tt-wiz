package arcanum.parser.sets.m13

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2013 chunk 06: regeneration, a land that saves up counters, effects until end of turn, and what may not attack or block (CR 508.1c, 509.1b). */
class M13Chunk06EffectsAndRestrictionsTest {
    // CR 613.4c, 701.19a
    @Test
    fun cinderMudstrider() = card(
        name = "Cinder Mudstrider", cost = "{1}{R}", type = "Creature — Lizard", pt = "2/1",
        text = """
            This creature gets +1/+1 as long as you control a Swamp.
            {2}{B}: Regenerate this creature. (The next time this creature would be destroyed this turn, instead tap it, remove it from combat, and heal all damage on it.)
        """,
    ) parsesTo abilities(
        static(pt(1, 1), condition = Condition.Exists(and(sub("Swamp"), you), atLeast = 1)),
        activated(manaCost("{2}{B}"), doing(Effect.Action(KeywordAction.Regenerate(Objects.Self)))),
    )

    // CR 122.1, 602.2b: the counters removed and the sacrifice are both the ability's cost, of this land
    @Test
    fun crucibleOfTheDeepworm() {
        val pressure = CounterKind.Named("pressure")
        card(
            name = "Crucible of the Deepworm", cost = null, type = "Land",
            text = """
                {T}: Add {C}.
                {1}{R}, {T}: Put a pressure counter on this land.
                {1}{R}, {T}, Remove two pressure counters from this land and sacrifice it: Create a 4/4 red Hellion creature token with haste. (It can attack and {T} as soon as it comes under your control.)
            """,
        ) parsesTo abilities(
            addOne("{C}"),
            activated(cost(mana("{1}{R}"), tap), counters(Objects.Self, 1, pressure)),
            activated(cost(mana("{1}{R}"), tap, CostPart.RemoveCounters(pressure, n(2), CostObjects.Self), sacrificeSelf),
                create(creatureToken("Hellion", listOf(Color.Red), 4, 4, listOf(Keyword.Haste)))),
        )
    }

    // CR 601.2b, 601.2h
    @Test
    fun headlongSurmise() = card(
        name = "Headlong Surmise", cost = "{R}{R}", type = "Sorcery",
        text = """
            As an additional cost to cast this spell, discard a card.
            Draw two cards.
        """,
    ) parsesTo abilities(static(Mechanic.AdditionalCost(cost = cost(discardACard))), spell(draw(2)))

    // CR 603.6a, 613.1f, 613.4c
    @Test
    fun warwingEagle() = card(
        name = "Warwing Eagle", cost = "{4}{W}", type = "Creature — Bird", pt = "2/2",
        text = """
            Flying
            When this creature enters, target creature gets +2/+2 and gains flying until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, pump(target("creature"), 2, 2, has(Keyword.Flying)), targets = listOf(slot("creature", creature))),
    )

    // CR 611.2c, 702.4a
    @Test
    fun twinbladeFrenzy() = card(
        name = "Twinblade Frenzy", cost = "{4}{R}", type = "Sorcery",
        text = "Creatures you control gain double strike until end of turn. (They deal both first-strike and regular combat damage.)",
    ) parsesTo abilities(spell(gains(Objects.Each(creatureYouControl), Keyword.DoubleStrike)))

    // CR 601.2i (cast, not resolved), 105.2, 509.1b
    @Test
    fun goblinSkirmishFool() = card(
        name = "Goblin Skirmish Fool", cost = "{3}{R}", type = "Creature — Goblin", pt = "2/2",
        text = "Whenever you cast a red spell, target creature can't block this turn.",
    ) parsesTo abilities(
        triggered(youCast(ObjectFilter.OfColor(Color.Red)), untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Any)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 613.1b, 122.1a, 701.26b, 702.10b: all of it done to the one target, in the order written (CR 608.2c); the counter stays
    @Test
    fun brandOfSedition() = card(
        name = "Brand of Sedition", cost = "{2}{R}", type = "Sorcery",
        text = "Gain control of target creature until end of turn. Put a +1/+1 counter on it and untap it. That creature gains haste until end of turn. (It can attack and {T} this turn.)",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
            counters(target("creature")),
            untapIt(target("creature")),
            gains(target("creature"), Keyword.Haste),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 615.1a, 611.2c: from any source, and to creatures that come under your control later this turn too
    @Test
    fun shelteredCrossing() = card(
        name = "Sheltered Crossing", cost = "{2}{W}", type = "Instant",
        text = "Prevent all damage that would be dealt to you and creatures you control this turn.",
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any,
            RecipientFilter(objects = creatureYouControl, players = PlayerFilter.You)))), null, Duration.EndOfTurn))),
    )

    // CR 702.2b
    @Test
    fun giftOfTheAsp() = card(
        name = "Gift of the Asp", cost = "{2}{G}", type = "Instant",
        text = "Target creature gains deathtouch until end of turn. (Any amount of damage it deals to a creature is enough to destroy it.)",
    ) parsesTo abilities(spell(gains(target("creature"), Keyword.Deathtouch), targets = listOf(slot("creature", creature))))

    // CR 603.6a, 613.4c
    @Test
    fun thornwoodForcemage() = card(
        name = "Thornwood Forcemage", cost = "{2}{G}", type = "Creature — Elf Shaman", pt = "2/2",
        text = "When this creature enters, target creature gets +2/+2 until end of turn.",
    ) parsesTo abilities(
        triggered(entersSelf, pump(target("creature"), 2, 2), targets = listOf(slot("creature", creature))),
    )

    // CR 702.9b, 509.1b
    @Test
    fun cloudskimTern() = card(
        name = "Cloudskim Tern", cost = "{1}{U}", type = "Creature — Bird", pt = "2/1",
        text = """
            Flying (This creature can't be blocked except by creatures with flying or reach.)
            This creature can block only creatures with flying.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CanBlockOnly(and(creature, ObjectFilter.HasKeyword(Keyword.Flying)))),
    )

    // CR 508.1c, 509.1b (restrictions, checked as attackers and blockers are declared), 508.3a-b (any creature, attacking you or your planeswalker)
    @Test
    fun drowsingCinderwyrm() = card(
        name = "Drowsing Cinderwyrm", cost = "{R}", type = "Creature — Dragon", pt = "3/3",
        text = """
            Flying
            This creature can't attack or block unless it has five or more +1/+1 counters on it.
            Whenever a creature attacks you or a planeswalker you control, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any),
            condition = Condition.Not(Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(p1p1, atLeast = 5)))),
        triggered(on(EventPattern.Attack(creature, target = RecipientFilter(objects = and(ObjectFilter.Type(CardType.Planeswalker), you),
            players = PlayerFilter.You))), counters(Objects.Self)),
    )

    // CR 508.1c: one Knight or one Soldier is enough
    @Test
    fun bannerFalcon() = card(
        name = "Banner Falcon", cost = "{W}", type = "Creature — Bird", pt = "2/1",
        text = """
            Flying
            This creature can't attack unless you control a Knight or a Soldier.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CantAttack(), condition = Condition.Not(Condition.Exists(and(or(sub("Knight"), sub("Soldier")), you), atLeast = 1))),
    )

    // CR 506.5, 508.1c, 509.1b
    @Test
    fun moggTagalongs() = card(
        name = "Mogg Tagalongs", cost = "{1}{R}", type = "Creature — Goblin", pt = "3/3",
        text = "This creature can't attack or block alone.",
    ) parsesTo abilities(static(Mechanic.CantAttackAlone, Mechanic.CantBlockAlone))

    // CR 509.1b
    @Test
    fun anguishedWisp() = card(
        name = "Anguished Wisp", cost = "{B}", type = "Creature — Spirit", pt = "1/1",
        text = "This creature can't block and can't be blocked.",
    ) parsesTo abilities(static(Mechanic.CantBlock(ObjectFilter.Any), Mechanic.CantBeBlocked))

    // CR 509.1b, 113.6m (the second ability works only in the graveyard), 603.6a
    @Test
    fun shroudbornGhoul() = card(
        name = "Shroudborn Ghoul", cost = "{4}{B}", type = "Creature — Zombie", pt = "4/1",
        text = """
            This creature can't block.
            Whenever a Swamp you control enters, you may return this card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBlock(ObjectFilter.Any)),
        triggered(enters(and(sub("Swamp"), you)), Step.May(listOf(move(Objects.Self, Zone.Hand)), Players.You), functionsIn = listOf(Zone.Graveyard)),
    )
}
