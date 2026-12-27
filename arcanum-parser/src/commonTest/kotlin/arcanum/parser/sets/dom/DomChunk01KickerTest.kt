package arcanum.parser.sets.dom

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Effect
import arcanum.api.Subtype
import arcanum.api.Supertype
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Dominaria chunk 01: kicker (CR 702.33): a kicked version with other targets than the unkicked one, each chosen only for the version that
 * happens (CR 702.33g, 601.2c), damage divided among any number of targets (CR 601.2d), "wasn't kicked" judged on the permanent (CR 702.33d),
 * a kicker that is a sacrifice (CR 702.33a), doubling power and toughness (CR 701.10b) and a creature that attacks alone (CR 506.5).
 */
class DomChunk01KickerTest {
    private val saproling = creatureToken("Saproling", listOf(Color.Green), 1, 1)

    // CR 702.33g, 601.2c: the creature is a target only unkicked, the divided targets only kicked; CR 601.2d, 115.4, 115.6: any number of
    // targets (players, planeswalkers and battles too), each dealt at least 1
    @Test
    fun fightWithFire() = card(
        name = "Duel of Embers",
        cost = "{2}{R}",
        type = "Sorcery",
        text = """
            Kicker {5}{R} (You may pay an additional {5}{R} as you cast this spell.)
            Duel of Embers deals 5 damage to target creature. If this spell was kicked, it deals 10 damage divided as you choose among any number of targets instead. (Those targets can include players and planeswalkers.)
        """,
    ) parsesTo abilities(
        kicker("{5}{R}"),
        spell(
            ifThen(kicked, damage(Value.DividedShare, toAny), otherwise = listOf(damage(5, toObjects(target("creature"))))),
            targets = listOf(
                slot("creature", creature).copy(onlyIf = Condition.Not(kicked)),
                anyTarget.copy(min = n(0), max = null, divided = n(10), onlyIf = kicked),
            ),
        ),
    )

    // CR 702.33d, 614.1c; CR 506.5 (attacks alone), 701.10b: +X/+Y, its power and toughness as the ability resolves
    @Test
    fun grunnTheLonelyKing() = card(
        name = "Brukk, the Solitary Lord",
        cost = "{4}{G}{G}",
        type = "Legendary Creature — Ape Warrior",
        pt = "5/5",
        text = """
            Kicker {3} (You may pay an additional {3} as you cast this spell.)
            If Brukk was kicked, it enters with five +1/+1 counters on it.
            Whenever Brukk attacks alone, double its power and toughness until end of turn.
        """,
    ) parsesTo abilities(
        kicker("{3}"),
        kickedEntersWith(5),
        triggered(on(EventPattern.Attack(ObjectFilter.Is(Objects.Self), alone = true)),
            untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(power(Objects.Self), toughness(Objects.Self), multiplied = true))),
    )

    // CR 702.33d: whether the permanent's spell was kicked; CR 603.4 (an intervening "if"), 701.21a; every player's end step
    @Test
    fun skizzik() = card(
        name = "Cinderskitter",
        cost = "{3}{R}",
        type = "Creature — Elemental",
        pt = "5/3",
        text = """
            Kicker {R} (You may pay an additional {R} as you cast this spell.)
            Trample, haste
            At the beginning of the end step, if this creature wasn't kicked, sacrifice it.
        """,
    ) parsesTo abilities(
        kicker("{R}"),
        Keyword.Trample,
        Keyword.Haste,
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any), Step.Do(Effect.Sacrifice(Objects.Self, by = Players.You)),
            interveningIf = Condition.Not(kicked)),
    )

    // CR 702.33d, 614.1c
    @Test
    fun academyDrake() = card(
        name = "Scholarly Wyrmling",
        cost = "{2}{U}",
        type = "Creature — Drake",
        pt = "2/2",
        text = """
            Kicker {4} (You may pay an additional {4} as you cast this spell.)
            Flying
            If this creature was kicked, it enters with two +1/+1 counters on it.
        """,
    ) parsesTo abilities(kicker("{4}"), Keyword.Flying, kickedEntersWith(2))

    // CR 702.33d, 614.1c
    @Test
    fun balothGorger() = card(
        name = "Thicket Gorger",
        cost = "{2}{G}{G}",
        type = "Creature — Beast",
        pt = "4/4",
        text = """
            Kicker {4} (You may pay an additional {4} as you cast this spell.)
            If this creature was kicked, it enters with three +1/+1 counters on it.
        """,
    ) parsesTo abilities(kicker("{4}"), kickedEntersWith(3))

    // CR 702.33d
    @Test
    fun blinkOfAnEye() = card(
        name = "Flicker of Thought",
        cost = "{1}{U}",
        type = "Instant",
        text = """
            Kicker {1}{U} (You may pay an additional {1}{U} as you cast this spell.)
            Return target nonland permanent to its owner's hand. If this spell was kicked, draw a card.
        """,
    ) parsesTo abilities(
        kicker("{1}{U}"),
        spell(
            move(target("permanent"), Zone.Hand),
            ifThen(kicked, draw(1)),
            targets = listOf(slot("permanent", and(nonland, permanentFilter))),
        ),
    )

    // CR 702.33d, 603.4; each opponent discards (CR 701.9a)
    @Test
    fun caligoSkinWitch() = card(
        name = "Murkfen Hexer",
        cost = "{1}{B}",
        type = "Creature — Human Wizard",
        pt = "1/3",
        text = """
            Kicker {3}{B} (You may pay an additional {3}{B} as you cast this spell.)
            When this creature enters, if it was kicked, each opponent discards two cards.
        """,
    ) parsesTo abilities(
        kicker("{3}{B}"),
        triggered(entersSelf, discard(2, Players.Each(PlayerFilter.Opponent)), interveningIf = kicked),
    )

    // CR 702.33d, 603.4
    @Test
    fun excavationElephant() = card(
        name = "Relic-Digger Mammoth",
        cost = "{4}{W}",
        type = "Creature — Elephant",
        pt = "3/5",
        text = """
            Kicker {1}{W} (You may pay an additional {1}{W} as you cast this spell.)
            When this creature enters, if it was kicked, return target artifact card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        kicker("{1}{W}"),
        triggered(entersSelf, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(artifact))), interveningIf = kicked),
    )

    // CR 702.33d, 603.4
    @Test
    fun ghituChronicler() = card(
        name = "Ashlore Annalist",
        cost = "{1}{R}",
        type = "Creature — Human Wizard",
        pt = "1/3",
        text = """
            Kicker {3}{R} (You may pay an additional {3}{R} as you cast this spell.)
            When this creature enters, if it was kicked, return target instant or sorcery card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        kicker("{3}{R}"),
        triggered(entersSelf, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(or(instant, sorcery)))),
            interveningIf = kicked),
    )

    // CR 702.33d: the kicked version replaces only the +2/+2, the untap happens either way (CR 608.2c)
    @Test
    fun giftOfGrowth() = card(
        name = "Bloom of Vigor",
        cost = "{1}{G}",
        type = "Instant",
        text = """
            Kicker {2} (You may pay an additional {2} as you cast this spell.)
            Untap target creature. It gets +2/+2 until end of turn. If this spell was kicked, that creature gets +4/+4 until end of turn instead.
        """,
    ) parsesTo abilities(
        kicker("{2}"),
        spell(
            untapIt(target("creature")),
            ifThen(kicked, pump(target("creature"), 4, 4), otherwise = listOf(pump(target("creature"), 2, 2))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 702.33a: a kicker that is a sacrifice; CR 702.33g, 601.2c: the player or planeswalker is a target only when kicked
    @Test
    fun goblinBarrage() = card(
        name = "Shrapnel Salvo",
        cost = "{3}{R}",
        type = "Sorcery",
        text = """
            Kicker—Sacrifice an artifact or Goblin. (You may sacrifice an artifact or Goblin in addition to any other costs as you cast this spell.)
            Shrapnel Salvo deals 4 damage to target creature. If this spell was kicked, it also deals 4 damage to target player or planeswalker.
        """,
    ) parsesTo abilities(
        Keyword.Kicker(listOf(cost(sacrificeA(or(artifact, sub("Goblin")))))),
        spell(
            damage(4, toObjects(target("creature"))),
            ifThen(kicked, damage(4, Recipients(target = "player or planeswalker"))),
            targets = listOf(
                slot("creature", creature),
                TargetSlot("player or planeswalker", TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Any),
                    min = n(1), max = n(1), onlyIf = kicked),
            ),
        ),
    )

    // CR 702.33d, 701.23
    @Test
    fun growFromTheAshes() = card(
        name = "Rise from the Cinders",
        cost = "{2}{G}",
        type = "Sorcery",
        text = """
            Kicker {2} (You may pay an additional {2} as you cast this spell.)
            Search your library for a basic land card, put it onto the battlefield, then shuffle. If this spell was kicked, instead search your library for two basic land cards, put them onto the battlefield, then shuffle.
        """,
    ) parsesTo abilities(
        kicker("{2}"),
        spell(
            ifThen(kicked,
                search(basicLand(), max = 2), move(Objects.Bound("found"), Zone.Battlefield), shuffle,
                otherwise = listOf(search(basicLand()), move(Objects.Bound("found"), Zone.Battlefield), shuffle)),
        ),
    )

    // CR 702.33d, 603.4 ("if he was kicked": this creature), 111.1
    @Test
    fun josuVessLichKnight() = card(
        name = "Varrek Doln, Grave Knight",
        cost = "{2}{B}{B}",
        type = "Legendary Creature — Zombie Knight",
        pt = "4/5",
        text = """
            Kicker {5}{B} (You may pay an additional {5}{B} as you cast this spell.)
            Menace
            When Varrek Doln enters, if he was kicked, create eight 2/2 black Zombie Knight creature tokens with menace.
        """,
    ) parsesTo abilities(
        kicker("{5}{B}"),
        Keyword.Menace,
        triggered(entersSelf, create(creatureToken("Zombie Knight", listOf(Color.Black), 2, 2, listOf(Keyword.Menace)), n(8)), interveningIf = kicked),
    )

    // CR 702.33d, 603.4; CR 613.1b (control until end of turn); "that creature" and "it" are the target
    @Test
    fun keldonOverseer() = card(
        name = "Ashfang Overseer",
        cost = "{2}{R}",
        type = "Creature — Human Warrior",
        pt = "3/1",
        text = """
            Kicker {3}{R} (You may pay an additional {3}{R} as you cast this spell.)
            Haste
            When this creature enters, if it was kicked, gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.
        """,
    ) parsesTo abilities(
        kicker("{3}{R}"),
        Keyword.Haste,
        triggered(entersSelf,
            untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("creature")),
            gains(target("creature"), Keyword.Haste),
            targets = listOf(slot("creature", creature)),
            interveningIf = kicked),
    )

    // CR 702.33d, 603.4
    @Test
    fun krosanDruid() = card(
        name = "Mossgrove Druid",
        cost = "{2}{G}",
        type = "Creature — Centaur Druid",
        pt = "2/3",
        text = """
            Kicker {4}{G} (You may pay an additional {4}{G} as you cast this spell.)
            When this creature enters, if it was kicked, you gain 10 life.
        """,
    ) parsesTo abilities(kicker("{4}{G}"), triggered(entersSelf, gainLife(10), interveningIf = kicked))

    // CR 702.33d: "four of those tokens" is the same token, another number
    @Test
    fun saprolingMigration() = card(
        name = "Sporeling Exodus",
        cost = "{1}{G}",
        type = "Sorcery",
        text = """
            Kicker {4} (You may pay an additional {4} as you cast this spell.)
            Create two 1/1 green Saproling creature tokens. If this spell was kicked, create four of those tokens instead.
        """,
    ) parsesTo abilities(
        kicker("{4}"),
        spell(ifThen(kicked, create(saproling, n(4)), otherwise = listOf(create(saproling, n(2))))),
    )

    // CR 702.33d, 603.4
    @Test
    fun sergeantAtArms() = card(
        name = "Keepwatch Sergeant",
        cost = "{2}{W}",
        type = "Creature — Human Soldier",
        pt = "2/3",
        text = """
            Kicker {2}{W} (You may pay an additional {2}{W} as you cast this spell.)
            When this creature enters, if it was kicked, create two 1/1 white Soldier creature tokens.
        """,
    ) parsesTo abilities(kicker("{2}{W}"), triggered(entersSelf, create(soldier, n(2)), interveningIf = kicked))

    // CR 702.33d: the same damage to the same target, another amount
    @Test
    fun shivanFire() = card(
        name = "Scorchvale Fire",
        cost = "{R}",
        type = "Instant",
        text = """
            Kicker {4} (You may pay an additional {4} as you cast this spell.)
            Scorchvale Fire deals 2 damage to target creature. If this spell was kicked, it deals 4 damage instead.
        """,
    ) parsesTo abilities(
        kicker("{4}"),
        spell(
            ifThen(kicked, damage(4, toObjects(target("creature"))), otherwise = listOf(damage(2, toObjects(target("creature"))))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 702.33d, 603.4; CR 205.3m: every creature but those of the five creature types, each to its owner's hand (CR 400.3)
    @Test
    fun slinnVodaTheRisingDeep() = card(
        name = "Thalassa Vorn, the Risen Tide",
        cost = "{6}{U}{U}",
        type = "Legendary Creature — Leviathan",
        pt = "8/8",
        text = """
            Kicker {1}{U} (You may pay an additional {1}{U} as you cast this spell.)
            When Thalassa Vorn enters, if it was kicked, return all creatures to their owners' hands except for Merfolk, Krakens, Leviathans, Octopuses, and Serpents.
        """,
    ) parsesTo abilities(
        kicker("{1}{U}"),
        triggered(entersSelf,
            move(Objects.Each(and(creature, not(or(sub("Merfolk"), sub("Kraken"), sub("Leviathan"), sub("Octopus"), sub("Serpent"))))), Zone.Hand),
            interveningIf = kicked),
    )

    // CR 702.33d, 614.1c; CR 702.110 (menace)
    @Test
    fun strongholdConfessor() = card(
        name = "Bastion Penitent",
        cost = "{B}",
        type = "Creature — Human Cleric",
        pt = "1/1",
        text = """
            Kicker {3} (You may pay an additional {3} as you cast this spell.)
            Menace (This creature can't be blocked except by two or more creatures.)
            If this creature was kicked, it enters with two +1/+1 counters on it.
        """,
    ) parsesTo abilities(kicker("{3}"), Keyword.Menace, kickedEntersWith(2))

    // CR 702.33d, 614.1c
    @Test
    fun untamedKavu() = card(
        name = "Wildborn Kavu",
        cost = "{1}{G}",
        type = "Creature — Kavu",
        pt = "2/2",
        text = """
            Kicker {3} (You may pay an additional {3} as you cast this spell.)
            Vigilance, trample
            If this creature was kicked, it enters with three +1/+1 counters on it.
        """,
    ) parsesTo abilities(kicker("{3}"), Keyword.Vigilance, Keyword.Trample, kickedEntersWith(3))

    // CR 702.33d, 603.4; CR 111.4: a named legendary token
    @Test
    fun verixBladewing() = card(
        name = "Varax Emberwing",
        cost = "{2}{R}{R}",
        type = "Legendary Creature — Dragon",
        pt = "4/4",
        text = """
            Kicker {3} (You may pay an additional {3} as you cast this spell.)
            Flying
            When Varax Emberwing enters, if it was kicked, create Torax Emberwing, a legendary 4/4 red Dragon creature token with flying.
        """,
    ) parsesTo abilities(
        kicker("{3}"),
        Keyword.Flying,
        triggered(entersSelf, create(TokenSpec.Defined(FaceDefinition("Torax Emberwing", colorIndicator = listOf(Color.Red),
            supertypes = listOf(Supertype.Legendary), types = listOf(CardType.Creature), subtypes = listOf(Subtype("Dragon")),
            power = PrintedNumber.Fixed(4), toughness = PrintedNumber.Fixed(4), abilities = listOf(Keyword.Flying)))), interveningIf = kicked),
    )

    // CR 702.33a: a kicker that is a sacrifice; CR 702.33d: the -5/-5 replaces the -2/-2
    @Test
    fun viciousOffering() = card(
        name = "Cruel Tithe",
        cost = "{1}{B}",
        type = "Instant",
        text = """
            Kicker—Sacrifice a creature. (You may sacrifice a creature in addition to any other costs as you cast this spell.)
            Target creature gets -2/-2 until end of turn. If this spell was kicked, that creature gets -5/-5 until end of turn instead.
        """,
    ) parsesTo abilities(
        Keyword.Kicker(listOf(cost(sacrificeA(creature)))),
        spell(
            ifThen(kicked, pump(target("creature"), -5, -5), otherwise = listOf(pump(target("creature"), -2, -2))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 702.33d, 122.1
    @Test
    fun wildOnslaught() = card(
        name = "Wildbrush Onrush",
        cost = "{3}{G}",
        type = "Instant",
        text = """
            Kicker {4} (You may pay an additional {4} as you cast this spell.)
            Put a +1/+1 counter on each creature you control. If this spell was kicked, put two +1/+1 counters on each creature you control instead.
        """,
    ) parsesTo abilities(
        kicker("{4}"),
        spell(ifThen(kicked, counters(Objects.Each(creatureYouControl), 2), otherwise = listOf(counters(Objects.Each(creatureYouControl), 1)))),
    )
}
