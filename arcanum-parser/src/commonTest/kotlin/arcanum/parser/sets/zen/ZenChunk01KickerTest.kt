package arcanum.parser.sets.zen

import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Supertype
import arcanum.api.TokenSpec
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** The ZEN kicker cards (CR 702.33), with invented names and the real cards' oracle text. */
class ZenChunk01KickerTest {
    private val korSoldier = creatureToken("Kor Soldier", listOf(Color.White), 1, 1)
    private val theirCreatures = Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player")))))

    // CR 701.23d ("up to": as few as none), 701.24a (the searched player shuffles), 702.33d: "instead" replaces the whole search, with the same target
    @Test
    fun mercilessRansack() = card(
        name = "Merciless Ransack", cost = "{B}{B}{B}", type = "Sorcery",
        text = """
            Kicker {7} (You may pay an additional {7} as you cast this spell.)
            Search target player's library for up to three cards, exile them, then that player shuffles. If this spell was kicked, instead search that player's library for up to fifteen cards, exile them, then that player shuffles.
        """,
    ) parsesTo abilities(
        kicker("{7}"),
        spell(
            ifThen(kicked,
                doing(Effect.Search(Players.Target("player"), ObjectFilter.Any, max = n(15), min = n(0), zones = listOf(Zone.Library), bind = "found", searcher = Players.You)),
                move(Objects.Bound("found"), Zone.Exile), doing(Effect.Shuffle(Players.Target("player"))),
                otherwise = listOf(
                    doing(Effect.Search(Players.Target("player"), ObjectFilter.Any, max = n(3), min = n(0), zones = listOf(Zone.Library), bind = "found", searcher = Players.You)),
                    move(Objects.Bound("found"), Zone.Exile), doing(Effect.Shuffle(Players.Target("player"))))),
            targets = listOf(targetPlayer)),
    )

    // CR 115.4, 109.5: "your opponents" are the caster's, whoever controls the creature; a rule about targeting, not hexproof (CR 702.11b)
    @Test
    fun wardbriarSnare() = card(
        name = "Wardbriar Snare", cost = "{G}", type = "Instant",
        text = """
            Kicker {G} (You may pay an additional {G} as you cast this spell.)
            Target creature can't be the target of spells or abilities your opponents control this turn. If this spell was kicked, that creature gets +4/+4 until end of turn.
        """,
    ) parsesTo abilities(
        kicker("{G}"),
        spell(untilEndOfTurn(target("creature"), Mechanic.CantBeTargeted(by = opponents)), ifThen(kicked, pump(target("creature"), 4, 4)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 702.33d, 614.1c
    @Test
    fun cloudgleamFigment() = card(
        name = "Cloudgleam Figment", cost = "{1}{U}", type = "Creature — Illusion", pt = "1/1",
        text = """
            Kicker {3} (You may pay an additional {3} as you cast this spell.)
            If this creature was kicked, it enters with two +1/+1 counters on it.
            This creature can't be blocked.
        """,
    ) parsesTo abilities(
        kicker("{3}"),
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(arcanum.api.Modification.EntersWithCounters(p1p1, n(2)))), condition = kicked),
        static(Mechanic.CantBeBlocked),
    )

    // CR 702.33a (a cost without mana; its objects are your own untapped ones, CR 701.26a), 107.1a, 608.2h (the life actually lost)
    @Test
    fun crimsonTithing() = card(
        name = "Crimson Tithing", cost = "{4}{B}{B}", type = "Sorcery",
        text = """
            Kicker—Tap an untapped Vampire you control. (You may tap a Vampire you control in addition to any other costs as you cast this spell.)
            Target opponent loses half their life, rounded up. If this spell was kicked, you gain life equal to the life lost this way.
        """,
    ) parsesTo abilities(
        Keyword.Kicker(listOf(cost(CostPart.TapObjects(CostObjects.Choose(sub("Vampire"), count = n(1)))))),
        spell(
            doing(Effect.LoseLife(Players.Target("opponent"), Value.Half(Value.LifeOf(Players.Target("opponent")), roundUp = true), bind = "lost")),
            ifThen(kicked, doing(Effect.GainLife(Players.You, Value.Bound("lost")))),
            targets = listOf(targetOpponent)),
    )

    // CR 702.33d, 611.2c
    @Test
    fun standAsOneShield() = card(
        name = "Stand as One Shield", cost = "{2}{W}", type = "Instant",
        text = """
            Kicker {3}{W} (You may pay an additional {3}{W} as you cast this spell.)
            Creatures you control get +1/+1 until end of turn. If this spell was kicked, instead creatures you control get +2/+2 and gain first strike until end of turn.
        """,
    ) parsesTo abilities(
        kicker("{3}{W}"),
        spell(ifThen(kicked, pump(Objects.Each(creatureYouControl), 2, 2, has(Keyword.FirstStrike)), otherwise = listOf(pump(Objects.Each(creatureYouControl), 1, 1)))),
    )

    // CR 702.33d, 115.4
    @Test
    fun cliffsideArc() = card(
        name = "Cliffside Arc", cost = "{R}", type = "Instant",
        text = """
            Kicker {4} (You may pay an additional {4} as you cast this spell.)
            Cliffside Arc deals 2 damage to any target. If this spell was kicked, it deals 4 damage instead.
        """,
    ) parsesTo abilities(
        kicker("{4}"),
        spell(ifThen(kicked, damage(4, toAny), otherwise = listOf(damage(2, toAny))), targets = listOf(anyTarget)),
    )

    // CR 702.33d, 111.3: twelve instead of the six
    @Test
    fun vowOfTheCliffhold() = card(
        name = "Vow of the Cliffhold", cost = "{2}{W}{W}{W}", type = "Sorcery",
        text = """
            Kicker {6} (You may pay an additional {6} as you cast this spell.)
            Create six 1/1 white Kor Soldier creature tokens. If this spell was kicked, create twelve of those tokens instead.
        """,
    ) parsesTo abilities(
        kicker("{6}"),
        spell(ifThen(kicked, create(korSoldier, n(12)), otherwise = listOf(create(korSoldier, n(6))))),
    )

    // CR 608.2c ("that creature", "it": the token), 603.7c
    @Test
    fun callOfTheEmbermaw() = card(
        name = "Call of the Embermaw", cost = "{R}{R}{R}{R}", type = "Sorcery",
        text = """
            Kicker {5} (You may pay an additional {5} as you cast this spell.)
            Create a 7/1 red Elemental creature token with trample and haste. Exile it at the beginning of the next end step. If this spell was kicked, that creature gets +7/+0 until end of turn.
        """,
    ) parsesTo abilities(
        kicker("{5}"),
        spell(create(creatureToken("Elemental", listOf(Color.Red), 7, 1, listOf(Keyword.Trample, Keyword.Haste)), bind = "token"),
            delayed(nextEndStep, move(Objects.Bound("token"), Zone.Exile)),
            ifThen(kicked, pump(Objects.Bound("token"), 7, 0))),
    )

    // CR 603.4, 701.21a: the player chooses
    @Test
    fun usherOfThornkeep() = card(
        name = "Usher of Thornkeep", cost = "{B}{B}", type = "Creature — Vampire Warrior", pt = "2/2",
        text = """
            Kicker {B} (You may pay an additional {B} as you cast this spell.)
            When this creature enters, if it was kicked, target player sacrifices a creature of their choice.
        """,
    ) parsesTo abilities(
        kicker("{B}"),
        triggered(entersSelf,
            Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player")))), n(1), n(1)), bind = "sacrificed",
                chooser = Players.Target("player")),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            targets = listOf(targetPlayer), interveningIf = kicked),
    )

    // CR 603.4, 611.2c
    @Test
    fun ridgebackAgitator() = card(
        name = "Ridgeback Agitator", cost = "{R}", type = "Creature — Goblin Warrior", pt = "1/1",
        text = """
            Kicker {R} (You may pay an additional {R} as you cast this spell.)
            When this creature enters, if it was kicked, creatures you control get +1/+0 and gain haste until end of turn.
        """,
    ) parsesTo abilities(
        kicker("{R}"),
        triggered(entersSelf, pump(Objects.Each(creatureYouControl), 1, 0, has(Keyword.Haste)), interveningIf = kicked),
    )

    // CR 603.4, 205.4a
    @Test
    fun ridgebackLandbreaker() = card(
        name = "Ridgeback Landbreaker", cost = "{2}{R}", type = "Creature — Goblin Shaman", pt = "2/1",
        text = """
            Kicker {R} (You may pay an additional {R} as you cast this spell.)
            Haste
            When this creature enters, if it was kicked, destroy target nonbasic land.
        """,
    ) parsesTo abilities(
        kicker("{R}"), Keyword.Haste,
        triggered(entersSelf, destroy(target("land")), targets = listOf(slot("land", and(not(ObjectFilter.Super(Supertype.Basic)), land))), interveningIf = kicked),
    )

    // CR 603.4
    @Test
    fun needlewingSwarm() = card(
        name = "Needlewing Swarm", cost = "{3}{B}", type = "Creature — Insect", pt = "2/2",
        text = """
            Kicker {2}{B} (You may pay an additional {2}{B} as you cast this spell.)
            Flying
            When this creature enters, if it was kicked, destroy target creature.
        """,
    ) parsesTo abilities(
        kicker("{2}{B}"), Keyword.Flying,
        triggered(entersSelf, destroy(target("creature")), targets = listOf(slot("creature", creature)), interveningIf = kicked),
    )

    // CR 702.33d, 110.4
    @Test
    fun swirlAwayHome() = card(
        name = "Swirl Away Home", cost = "{1}{U}", type = "Instant",
        text = """
            Kicker {1}{U} (You may pay an additional {1}{U} as you cast this spell.)
            Return target nonland permanent to its owner's hand. If this spell was kicked, draw a card.
        """,
    ) parsesTo abilities(
        kicker("{1}{U}"),
        spell(move(target("permanent"), Zone.Hand), ifThen(kicked, draw(1)), targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
    )

    // CR 603.4
    @Test
    fun cliffholdWindrider() = card(
        name = "Cliffhold Windrider", cost = "{W}{W}", type = "Creature — Kor Soldier", pt = "2/2",
        text = """
            Kicker {1}{W} (You may pay an additional {1}{W} as you cast this spell.)
            Flying
            When this creature enters, if it was kicked, target creature gains flying until end of turn.
        """,
    ) parsesTo abilities(
        kicker("{1}{W}"), Keyword.Flying,
        triggered(entersSelf, gains(target("creature"), Keyword.Flying), targets = listOf(slot("creature", creature)), interveningIf = kicked),
    )

    // CR 603.4
    @Test
    fun cliffholdPurifiers() = card(
        name = "Cliffhold Purifiers", cost = "{2}{W}", type = "Creature — Kor Cleric", pt = "2/3",
        text = """
            Kicker {W} (You may pay an additional {W} as you cast this spell.)
            When this creature enters, if it was kicked, destroy target artifact or enchantment.
        """,
    ) parsesTo abilities(
        kicker("{W}"),
        triggered(entersSelf, destroy(target("permanent")), targets = listOf(slot("permanent", or(artifact, enchantment))), interveningIf = kicked),
    )

    // CR 702.33d, 611.2c
    @Test
    fun fenlandAttrition() = card(
        name = "Fenland Attrition", cost = "{B}{B}", type = "Sorcery",
        text = """
            Kicker {3} (You may pay an additional {3} as you cast this spell.)
            Creatures target player controls get -1/-1 until end of turn. If this spell was kicked, those creatures get -2/-2 until end of turn instead.
        """,
    ) parsesTo abilities(
        kicker("{3}"),
        spell(ifThen(kicked, pump(theirCreatures, -2, -2), otherwise = listOf(pump(theirCreatures, -1, -1))), targets = listOf(targetPlayer)),
    )

    // CR 603.4
    @Test
    fun rotcapLurcher() = card(
        name = "Rotcap Lurcher", cost = "{3}{G}", type = "Creature — Fungus Beast", pt = "3/3",
        text = """
            Kicker {1}{G} (You may pay an additional {1}{G} as you cast this spell.)
            When this creature enters, if it was kicked, destroy target noncreature permanent.
        """,
    ) parsesTo abilities(
        kicker("{1}{G}"),
        triggered(entersSelf, destroy(target("permanent")), targets = listOf(slot("permanent", and(not(creature), permanentFilter))), interveningIf = kicked),
    )

    // CR 603.4
    @Test
    fun thicketSnarespinner() = card(
        name = "Thicket Snarespinner", cost = "{2}{G}", type = "Creature — Spider", pt = "1/3",
        text = """
            Kicker {2}{G} (You may pay an additional {2}{G} as you cast this spell.)
            Reach (This creature can block creatures with flying.)
            When this creature enters, if it was kicked, destroy target creature with flying.
        """,
    ) parsesTo abilities(
        kicker("{2}{G}"), Keyword.Reach,
        triggered(entersSelf, destroy(target("creature")), targets = listOf(slot("creature", and(creature, kw(Keyword.Flying.kind)))), interveningIf = kicked),
    )

    // CR 702.33d, 707.2
    @Test
    fun ritualOfManyfold() = card(
        name = "Ritual of Manyfold", cost = "{2}{U}{U}", type = "Sorcery",
        text = """
            Kicker {5} (You may pay an additional {5} as you cast this spell.)
            Create a token that's a copy of target creature. If this spell was kicked, create five of those tokens instead.
        """,
    ) parsesTo abilities(
        kicker("{5}"),
        spell(ifThen(kicked, create(TokenSpec.CopyOf(target("creature")), n(5)), otherwise = listOf(create(TokenSpec.CopyOf(target("creature"))))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 608.2c: no intervening if, so the three cards are drawn either way; CR 702.33d: put onto the battlefield without being cast, it wasn't kicked
    @Test
    fun sphinxOfFadedSecrets() = card(
        name = "Sphinx of Faded Secrets", cost = "{3}{U}{U}", type = "Creature — Sphinx", pt = "3/5",
        text = """
            Kicker {1}{U} (You may pay an additional {1}{U} as you cast this spell.)
            Flying
            When this creature enters, draw three cards. Then if it wasn't kicked, discard three cards.
        """,
    ) parsesTo abilities(
        kicker("{1}{U}"), Keyword.Flying,
        triggered(entersSelf, draw(3), ifThen(Condition.Not(kicked), discard(3))),
    )

    // CR 603.4, 115.1: any permanents, lands included
    @Test
    fun galeWatchOwl() = card(
        name = "Gale Watch Owl", cost = "{1}{U}", type = "Creature — Bird", pt = "1/2",
        text = """
            Kicker {4}{U} (You may pay an additional {4}{U} as you cast this spell.)
            Flying
            When this creature enters, if it was kicked, tap up to three target permanents.
        """,
    ) parsesTo abilities(
        kicker("{4}{U}"), Keyword.Flying,
        triggered(entersSelf, tapIt(target("permanents")), targets = listOf(slot("permanents", permanentFilter, min = 0, max = 3)), interveningIf = kicked),
    )

    // CR 603.4, 120.1: the creature deals it
    @Test
    fun ridgebackFirethrower() = card(
        name = "Ridgeback Firethrower", cost = "{2}{R}", type = "Creature — Goblin Shaman", pt = "2/2",
        text = """
            Kicker {1}{R} (You may pay an additional {1}{R} as you cast this spell.)
            When this creature enters, if it was kicked, it deals 2 damage to target creature.
        """,
    ) parsesTo abilities(
        kicker("{1}{R}"),
        triggered(entersSelf, damage(2, toObjects(target("creature"))), targets = listOf(slot("creature", creature)), interveningIf = kicked),
    )

    // CR 615.12, 702.33g: a target only when kicked
    @Test
    fun shiftingScree() = card(
        name = "Shifting Scree", cost = "{R}", type = "Instant",
        text = """
            Kicker {3}{R} (You may pay an additional {3}{R} as you cast this spell.)
            Damage can't be prevented this turn. If this spell was kicked, it deals 5 damage to target player or planeswalker.
        """,
    ) parsesTo abilities(
        kicker("{3}{R}"),
        spell(
            doing(Effect.ApplyMechanics(listOf(Mechanic.DamageCantBePrevented(EventPattern.Damage(ObjectFilter.Any, RecipientFilter()))), affects = null, duration = Duration.EndOfTurn)),
            ifThen(kicked, damage(5, Recipients(target = "player or planeswalker"))),
            targets = listOf(playerOrPlaneswalker.copy(onlyIf = kicked))),
    )

    // CR 702.33d, 702.15b
    @Test
    fun nightkinsNip() = card(
        name = "Nightkin's Nip", cost = "{B}", type = "Instant",
        text = """
            Kicker {2}{B} (You may pay an additional {2}{B} as you cast this spell.)
            Target creature gets +3/+0 until end of turn. If this spell was kicked, that creature gains lifelink until end of turn. (Damage dealt by the creature also causes its controller to gain that much life.)
        """,
    ) parsesTo abilities(
        kicker("{2}{B}"),
        spell(pump(target("creature"), 3, 0), ifThen(kicked, gains(target("creature"), Keyword.Lifelink)), targets = listOf(slot("creature", creature))),
    )
}
