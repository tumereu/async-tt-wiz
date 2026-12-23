package arcanum.parser.sets.grn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** GRN chunk 08: mentor (CR 702.134) beside flying, haste, first strike, vigilance, pumps, a beginning-of-combat bonus,
 * a token that must attack, a dies trigger, a prevention static, a damage-dealt trigger and "can't attack or block alone". */
class GrnChunk08MentorTest {
    private val mentor = "Mentor (Whenever this creature attacks, put a +1/+1 counter on target attacking creature with lesser power.)"

    // CR 702.9a (flying), 702.134a; the colour checks happen as the ability resolves (CR 608.2c); "up to one" may choose none (CR 115.1)
    @Test
    fun aureliaExemplarOfJustice() = card(
        name = "Seraphine, Banner of Valor",
        cost = "{2}{R}{W}",
        type = "Legendary Creature — Angel",
        pt = "2/5",
        text = """
            Flying
            $mentor
            At the beginning of combat on your turn, choose up to one target creature you control. Until end of turn, that creature gets +2/+0, gains trample if it's red, and gains vigilance if it's white.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Mentor,
        triggered(beginningOfCombatOnYourTurn,
            pump(target("creature"), 2, 0),
            ifThen(Condition.ObjectMatches(target("creature"), ObjectFilter.OfColor(Color.Red)), gains(target("creature"), Keyword.Trample)),
            ifThen(Condition.ObjectMatches(target("creature"), ObjectFilter.OfColor(Color.White)), gains(target("creature"), Keyword.Vigilance)),
            targets = listOf(slot("creature", creatureYouControl, min = 0)),
        ),
    )

    // CR 702.10a (haste), 702.134a
    @Test
    fun bargingSergeant() = card(
        name = "Ramhorn Sergeant",
        cost = "{4}{R}",
        type = "Creature — Minotaur Soldier",
        pt = "4/2",
        text = """
            Haste
            $mentor
        """,
    ) parsesTo abilities(Keyword.Haste, Keyword.Mentor)

    // CR 702.134a
    @Test
    fun bladeInstructor() = card(
        name = "Blade Drillmistress",
        cost = "{2}{W}",
        type = "Creature — Human Soldier",
        pt = "3/1",
        text = mentor,
    ) parsesTo abilities(Keyword.Mentor)

    // CR 702.134a; CR 602.1, 611.2a: the activated pump lasts until end of turn
    @Test
    fun borosChallenger() = card(
        name = "Ironbanner Challenger",
        cost = "{R}{W}",
        type = "Creature — Human Soldier",
        pt = "2/3",
        text = """
            $mentor
            {2}{R}{W}: This creature gets +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Mentor,
        activated(manaCost("{2}{R}{W}"), pump(Objects.Self, 1, 1)),
    )

    // CR 702.134a; CR 602.1, 611.2a
    @Test
    fun goblinBanneret() = card(
        name = "Goblin Pennantbearer",
        cost = "{R}",
        type = "Creature — Goblin Soldier",
        pt = "1/1",
        text = """
            $mentor
            {1}{R}: This creature gets +2/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Mentor,
        activated(manaCost("{1}{R}"), pump(Objects.Self, 2, 0)),
    )

    // CR 702.134a
    @Test
    fun hammerDropper() = card(
        name = "Anvil Dropper",
        cost = "{2}{R}{W}",
        type = "Creature — Giant Soldier",
        pt = "5/2",
        text = mentor,
    ) parsesTo abilities(Keyword.Mentor)

    // CR 508.1d: the token must attack this combat if able; haste lets it (CR 302.6)
    @Test
    fun legionWarboss() = card(
        name = "Legion Rallymaster",
        cost = "{2}{R}",
        type = "Creature — Goblin Soldier",
        pt = "2/2",
        text = """
            $mentor
            At the beginning of combat on your turn, create a 1/1 red Goblin creature token. That token gains haste until end of turn and attacks this combat if able.
        """,
    ) parsesTo abilities(
        Keyword.Mentor,
        triggered(beginningOfCombatOnYourTurn,
            create(creatureToken("Goblin", listOf(Color.Red), 1, 1), bind = "token"),
            gains(Objects.Bound("token"), Keyword.Haste),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MustAttack()), Affected.Objects(Objects.Bound("token")), Duration.EndOfCombat)),
        ),
    )

    // CR 700.4 (dies), 603.10a; CR 122.1: one counter on each white creature its controller controls as the trigger resolves
    @Test
    fun lightOfTheLegion() = card(
        name = "Radiance of the Legion",
        cost = "{4}{W}{W}",
        type = "Creature — Angel",
        pt = "5/5",
        text = """
            Flying
            $mentor
            When this creature dies, put a +1/+1 counter on each white creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Mentor,
        triggered(diesSelf, counters(Objects.Each(and(ObjectFilter.OfColor(Color.White), creature, you)))),
    )

    // CR 702.9a, 702.20a (vigilance), 702.134a
    @Test
    fun parhelionPatrol() = card(
        name = "Sunhalo Patrol",
        cost = "{3}{W}",
        type = "Creature — Human Knight",
        pt = "2/3",
        text = """
            Flying
            Vigilance (Attacking doesn't cause this creature to tap.)
            $mentor
        """,
    ) parsesTo abilities(Keyword.Flying, Keyword.Vigilance, Keyword.Mentor)

    // CR 702.7a (first strike), 702.134a
    @Test
    fun sunhomeStalwart() = card(
        name = "Brightforge Stalwart",
        cost = "{1}{W}",
        type = "Creature — Human Soldier",
        pt = "2/2",
        text = """
            First strike (This creature deals combat damage before creatures without first strike.)
            $mentor
        """,
    ) parsesTo abilities(Keyword.FirstStrike, Keyword.Mentor)

    // CR 615.1a: a prevention effect for noncombat damage to its controller's other creatures; CR 201.5: the name means this object
    @Test
    fun tajicLegionsEdge() = card(
        name = "Kavric, Legion's Vanguard",
        cost = "{1}{R}{W}",
        type = "Legendary Creature — Human Soldier",
        pt = "3/2",
        text = """
            Haste
            $mentor
            Prevent all noncombat damage that would be dealt to other creatures you control.
            {R}{W}: Kavric gains first strike until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        Keyword.Mentor,
        static(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = and(another, creature, you)), combat = false))),
        activated(manaCost("{R}{W}"), gains(Objects.Self, Keyword.FirstStrike)),
    )

    // CR 120.3, 603.2: that much damage, dealt by this creature, to the target player
    @Test
    fun truefireCaptain() = card(
        name = "Blazebrand Captain",
        cost = "{R}{R}{W}{W}",
        type = "Creature — Human Knight",
        pt = "4/3",
        text = """
            $mentor
            Whenever this creature is dealt damage, it deals that much damage to target player.
        """,
    ) parsesTo abilities(
        Keyword.Mentor,
        triggered(on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self)), per = DamageOccurrence.Recipient)),
            damage(Value.EventAmount, Recipients(players = Players.Target("player"))),
            targets = listOf(targetPlayer),
        ),
    )

    // CR 506.5: it attacks or blocks only together with another creature
    @Test
    fun wojekBodyguard() = card(
        name = "Wojek Shieldguard",
        cost = "{2}{R}",
        type = "Creature — Human Soldier",
        pt = "3/3",
        text = """
            $mentor
            This creature can't attack or block alone.
        """,
    ) parsesTo abilities(
        Keyword.Mentor,
        static(Mechanic.CantAttackAlone, Mechanic.CantBlockAlone),
    )
}
