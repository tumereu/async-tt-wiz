package arcanum.parser.sets.mh1

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** MH1 chunk 08: static abilities that grant abilities to a group (a creature type you control, attacking or unblocked Ninjas) or to themselves
 * under a condition. Invented names, the real oracle text. */
class Mh1Chunk08GainAbilitiesTest {

    private val sliver = sub("Sliver")
    private val otherSliversYouControl = Objects.Each(and(another, sliver, creature, you))
    private val allSliversYouControl = Objects.Each(and(sliver, creature, you))

    // CR 613.1f (ability-adding effect), 603.4-style condition on a creature entering this turn (700.4), 702.19 trample, 702.12 indestructible
    @Test
    fun boundingStag() = card(
        name = "Bounding Stag", cost = "{3}{G}", type = "Creature — Elk", pt = "4/2",
        text = "As long as you had another creature enter the battlefield under your control this turn, this creature has trample and indestructible.",
    ) parsesTo abilities(
        static(has(Keyword.Trample, Keyword.Indestructible), condition = Condition.HappenedThisTurn(
            EventPattern.ZoneChange(and(another, creature, you), to = Zone.Battlefield), atLeast = 1, measure = Measure.Events)),
    )

    // CR 613.1f, 702.9 flying, 702.10 haste: every Sliver you control, the source included (no "other")
    @Test
    fun skyforgedSliver() = card(
        name = "Skyforged Sliver", cost = "{R}{W}", type = "Creature — Sliver", pt = "1/1",
        text = "Sliver creatures you control have flying and haste.",
    ) parsesTo abilities(static(has(Keyword.Flying, Keyword.Haste), affects = allSliversYouControl))

    // CR 702.107a outlast (granted with its cost), 613.1f; "other" excludes the source, which has the printed outlast
    @Test
    fun patientSliver() = card(
        name = "Patient Sliver", cost = "{1}{W}", type = "Creature — Sliver", pt = "2/2",
        text = """
            Outlast {2} ({2}, {T}: Put a +1/+1 counter on this creature. Outlast only as a sorcery.)
            Other Sliver creatures you control have outlast {2}.
        """,
    ) parsesTo abilities(
        Keyword.Outlast(manaCost("{2}")),
        static(has(Keyword.Outlast(manaCost("{2}"))), affects = otherSliversYouControl),
    )

    // CR 613.1f, 702.83 exalted: the reminder text is not part of the granted ability
    @Test
    fun heraldOfSlivers() = card(
        name = "Herald of Slivers", cost = "{4}{W}", type = "Creature — Sliver", pt = "3/3",
        text = "Sliver creatures you control have exalted. (Whenever a creature you control attacks alone, it gets +1/+1 until end of turn for each instance of exalted among permanents you control.)",
    ) parsesTo abilities(static(has(Keyword.Exalted), affects = allSliversYouControl))

    // CR 613.1f, 702.7 first strike
    @Test
    fun spearheadSliver() = card(
        name = "Spearhead Sliver", cost = "{2}{W}", type = "Creature — Sliver", pt = "2/2",
        text = "Sliver creatures you control have first strike.",
    ) parsesTo abilities(static(has(Keyword.FirstStrike), affects = allSliversYouControl))

    // CR 613.1f, 113.1 (a granted activated ability belongs to each creature), 602.1 ({T} and a discard are costs), 121.1
    @Test
    fun scavengerSliver() = card(
        name = "Scavenger Sliver", cost = "{2}{R}", type = "Creature — Sliver", pt = "2/2",
        text = "Sliver creatures you control have \"{T}, Discard a card: Draw a card.\"",
    ) parsesTo abilities(static(has(activated(cost(tap, discardACard), draw(1))), affects = allSliversYouControl))

    // CR 613.1f, 603.1 (a granted triggered ability), 120.3 (damage to a player or planeswalker), 119.1 (gain life)
    @Test
    fun emberwingSliver() = card(
        name = "Emberwing Sliver", cost = "{1}{R}{W}", type = "Creature — Sliver", pt = "2/2",
        text = "Sliver creatures you control have \"When this creature enters, it deals 1 damage to target player or planeswalker and you gain 1 life.\"",
    ) parsesTo abilities(static(has(
        triggered(entersSelf, damage(1, Recipients(target = "player or planeswalker")), gainLife(1),
            targets = listOf(TargetSlot("player or planeswalker", TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Any),
                min = n(1), max = n(1))))),
        affects = allSliversYouControl))

    // CR 613.1f, 602.1, 701.26b untap ("this creature" is the Sliver that has the ability)
    @Test
    fun tirelessSliver() = card(
        name = "Tireless Sliver", cost = "{2}{U}", type = "Creature — Sliver Trilobite", pt = "2/2",
        text = "Sliver creatures you control have \"{2}: Untap this creature.\"",
    ) parsesTo abilities(static(has(activated(manaCost("{2}"), untapIt(Objects.Self))), affects = allSliversYouControl))

    // CR 613.1f, 700.4-style turn count of draws (121.2), 702.4 double strike
    @Test
    fun twinbladeMinotaur() = card(
        name = "Twinblade Minotaur", cost = "{2}{R}", type = "Creature — Minotaur Berserker", pt = "2/3",
        text = "As long as you've drawn two or more cards this turn, this creature has double strike.",
    ) parsesTo abilities(static(has(Keyword.DoubleStrike),
        condition = Condition.HappenedThisTurn(EventPattern.Draw(PlayerFilter.You), atLeast = 2, measure = Measure.Events)))

    // CR 613.1f, 603.1, 120.3 (damage dealt to a creature), 120.1 ("that much": the amount of the damage dealt)
    @Test
    fun vengefulSliver() = card(
        name = "Vengeful Sliver", cost = "{2}{R}", type = "Creature — Sliver", pt = "2/2",
        text = "Sliver creatures you control have \"Whenever this creature is dealt damage, it deals that much damage to target player or planeswalker.\"",
    ) parsesTo abilities(static(has(
        triggered(on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self)), per = DamageOccurrence.Recipient)),
            damage(Value.EventAmount, Recipients(target = "player or planeswalker")),
            targets = listOf(TargetSlot("player or planeswalker", TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Any),
                min = n(1), max = n(1))))),
        affects = allSliversYouControl))

    // CR 613.1f, 603.1, 510.2 (combat damage to a player), 122.1 (+1/+1 counter on "it", the Sliver)
    @Test
    fun growingSliver() = card(
        name = "Growing Sliver", cost = "{2}{G}", type = "Creature — Sliver", pt = "2/2",
        text = "Sliver creatures you control have \"Whenever this creature deals combat damage to a player, put a +1/+1 counter on it.\"",
    ) parsesTo abilities(static(has(triggered(combatDamageToAPlayer, counters(Objects.Self))), affects = allSliversYouControl))

    // CR 613.1f, 506.4 and 509.1h (unblocked: an attacker that has no blocker), 702.15 lifelink
    @Test
    fun shadowSneak() = card(
        name = "Shadow Sneak", cost = "{2}{B}", type = "Creature — Vampire Ninja", pt = "3/2",
        text = "Unblocked attacking Ninjas you control have lifelink.",
    ) parsesTo abilities(static(has(Keyword.Lifelink),
        affects = Objects.Each(and(ObjectFilter.HasStatus(Status.Unblocked), attacking, sub("Ninja"), you))))
}
