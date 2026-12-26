package arcanum.parser.sets.hou

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * HOU chunk 05, eternalize and conditions: the invented names carry the oracle text of Dreamstealer, Earthshaker Khenra, Sinuous Striker,
 * Sunscourge Champion, Adorned Pouncer, Champion of Wits, Proven Combatant, Resilient Khenra, Steadfast Sentinel, Tenacious Hunter, Sidewinder
 * Naga, Solitary Camel, Liliana's Defeat, Nicol Bolas, God-Pharaoh and Hour of Glory.
 */
class HouChunk05EternalizeTest {
    private val black: ObjectFilter = ObjectFilter.OfColor(ColorRef.Literal(Color.Black))

    // CR 702.111b (menace), 510.2 + 603.2 (combat damage to a player), 120.3 + 608.2h ("that many": the damage dealt to that player), 701.9b (that
    // player chooses the cards), 702.129a (eternalize: a 4/4 black Zombie copy, activated only as a sorcery)
    @Test
    fun slumberThief() = card(
        name = "Slumber Thief",
        cost = "{2}{B}",
        type = "Creature — Human Wizard",
        pt = "1/2",
        text = """
            Menace
            Whenever this creature deals combat damage to a player, that player discards that many cards.
            Eternalize {4}{B}{B} ({4}{B}{B}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a 4/4 black Zombie Human Wizard with no mana cost. Eternalize only as a sorcery.)
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(combatDamageToAPlayer, doing(Effect.Discard(Players.EventPlayer, Value.EventAmount, ObjectFilter.Any))),
        Keyword.Eternalize(manaCost("{4}{B}{B}")),
    )

    // CR 702.10a (haste), 603.3d + 115.1 (the target chosen as it's put on the Stack), 608.2b (checked again as it resolves, against this
    // creature's power then, as it last existed once it has left, CR 113.7a), 509.1b (can't block), 611.2a (this turn), 702.129a
    @Test
    fun quakestrideKhenra() = card(
        name = "Quakestride Khenra",
        cost = "{1}{R}",
        type = "Creature — Jackal Warrior",
        pt = "2/1",
        text = """
            Haste
            When this creature enters, target creature with power less than or equal to this creature's power can't block this turn.
            Eternalize {4}{R}{R} ({4}{R}{R}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a 4/4 black Zombie Jackal Warrior with no mana cost. Eternalize only as a sorcery.)
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(entersSelf, untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Any)),
            targets = listOf(slot("creature", and(creature, ObjectFilter.Power(Comparison.AtMost, power(Objects.Self)))))),
        Keyword.Eternalize(manaCost("{4}{R}{R}")),
    )

    // CR 602.1 + 611.2a (an activated pump until end of turn), 702.129a (an eternalize cost of mana and a discard, paid in any order with the
    // exile of this card, CR 601.2h, 602.2b)
    @Test
    fun coilingLasher() = card(
        name = "Coiling Lasher",
        cost = "{2}{U}",
        type = "Creature — Snake Warrior",
        pt = "2/2",
        text = """
            {U}: This creature gets +1/-1 until end of turn.
            Eternalize—{3}{U}{U}, Discard a card. ({3}{U}{U}, Discard a card, Exile this card from your graveyard: Create a token that's a copy of it, except it's a 4/4 black Zombie Snake Warrior with no mana cost. Eternalize only as a sorcery.)
        """,
    ) parsesTo abilities(
        activated(manaCost("{U}"), pump(Objects.Self, 1, -1)),
        Keyword.Eternalize(cost(mana("{3}{U}{U}"), discardACard)),
    )

    // CR 603.6a (enters), 608.2h (its power as the ability resolves: 4 for the eternalized token, CR 702.129a, 707.9b), 702.129a (a cost of mana
    // and a discard)
    @Test
    fun dawnscorchChampion() = card(
        name = "Dawnscorch Champion",
        cost = "{2}{W}",
        type = "Creature — Human Wizard",
        pt = "2/3",
        text = """
            When this creature enters, you gain life equal to its power.
            Eternalize—{2}{W}{W}, Discard a card. ({2}{W}{W}, Discard a card, Exile this card from your graveyard: Create a token that's a copy of it, except it's a 4/4 black Zombie Human Wizard with no mana cost. Eternalize only as a sorcery.)
        """,
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.GainLife(Players.You, power(Objects.Self)))),
        Keyword.Eternalize(cost(mana("{2}{W}{W}"), discardACard)),
    )

    // CR 702.4b (double strike), 702.129a (the token copies it with its abilities, CR 707.2)
    @Test
    fun gildedLeaper() = card(
        name = "Gilded Leaper",
        cost = "{1}{W}",
        type = "Creature — Cat",
        pt = "1/1",
        text = """
            Double strike
            Eternalize {3}{W}{W} ({3}{W}{W}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a 4/4 black Zombie Cat with no mana cost. Eternalize only as a sorcery.)
        """,
    ) parsesTo abilities(
        Keyword.DoubleStrike,
        Keyword.Eternalize(manaCost("{3}{W}{W}")),
    )

    // CR 603.6a, 608.2h (its power as it resolves), 121.1 (draw), 608.2c ("If you do": only after drawing, CR 603.5), 701.9a (discard), 702.129a
    @Test
    fun paragonOfInsight() = card(
        name = "Paragon of Insight",
        cost = "{2}{U}",
        type = "Creature — Snake Wizard",
        pt = "2/1",
        text = """
            When this creature enters, you may draw cards equal to its power. If you do, discard two cards.
            Eternalize {5}{U}{U} ({5}{U}{U}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a 4/4 black Zombie Snake Wizard with no mana cost. Eternalize only as a sorcery.)
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Pay(cost = null, steps = listOf(Step.Do(Effect.Draw(Players.You, power(Objects.Self)))), payer = Players.You, mandatory = false,
                bind = "paid"),
            ifThen(Condition.Did("paid"), discard(2))),
        Keyword.Eternalize(manaCost("{5}{U}{U}")),
    )

    // CR 702.129a (eternalize alone)
    @Test
    fun seasonedDuelist() = card(
        name = "Seasoned Duelist",
        cost = "{U}",
        type = "Creature — Human Warrior",
        pt = "1/1",
        text = "Eternalize {4}{U}{U} ({4}{U}{U}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a 4/4 black Zombie Human Warrior with no mana cost. Eternalize only as a sorcery.)",
    ) parsesTo abilities(
        Keyword.Eternalize(manaCost("{4}{U}{U}")),
    )

    // CR 603.3d (the target chosen as it triggers, whether or not you then choose to do it, CR 608.2d), 107.3c + 608.2h (X is this creature's
    // power as it resolves), 611.2a (until end of turn), 702.129a
    @Test
    fun bolsteringKhenra() = card(
        name = "Bolstering Khenra",
        cost = "{1}{G}",
        type = "Creature — Jackal Wizard",
        pt = "2/2",
        text = """
            When this creature enters, you may have target creature get +X/+X until end of turn, where X is this creature's power.
            Eternalize {4}{G}{G} ({4}{G}{G}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a 4/4 black Zombie Jackal Wizard with no mana cost. Eternalize only as a sorcery.)
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.May(listOf(untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(power(Objects.Self), power(Objects.Self)))), Players.You),
            targets = listOf(slot("creature", creature))),
        Keyword.Eternalize(manaCost("{4}{G}{G}")),
    )

    // CR 702.20b (vigilance), 702.129a
    @Test
    fun unwaveringWarden() = card(
        name = "Unwavering Warden",
        cost = "{3}{W}",
        type = "Creature — Human Cleric",
        pt = "2/3",
        text = """
            Vigilance
            Eternalize {4}{W}{W} ({4}{W}{W}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a 4/4 black Zombie Human Cleric with no mana cost. Eternalize only as a sorcery.)
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        Keyword.Eternalize(manaCost("{4}{W}{W}")),
    )

    // CR 611.3a (a static ability's condition, checked continuously), 122.1 (-1/-1 counters): any creature on the battlefield with one, whoever
    // controls it, this creature included; 702.20b, 702.2b
    @Test
    fun patientStalker() = card(
        name = "Patient Stalker",
        cost = "{2}{G}{G}",
        type = "Creature — Crocodile",
        pt = "4/4",
        text = "As long as a creature has a -1/-1 counter on it, this creature has vigilance and deathtouch.",
    ) parsesTo abilities(
        static(has(Keyword.Vigilance, Keyword.Deathtouch), condition = Condition.Exists(and(creature, ObjectFilter.HasCounter(m1m1, atLeast = 1)), atLeast = 1)),
    )

    // CR 611.3a (either half of the condition, checked continuously: a Desert you control, or a Desert card in your graveyard, CR 404.1), 613.4c
    // (+1/+0, layer 7c), 613.1f (trample, layer 6)
    @Test
    fun duneslitherNaga() = card(
        name = "Duneslither Naga",
        cost = "{2}{G}",
        type = "Creature — Snake Warrior",
        pt = "3/2",
        text = "As long as you control a Desert or there is a Desert card in your graveyard, this creature gets +1/+0 and has trample.",
    ) parsesTo abilities(
        static(pt(1, 0), has(Keyword.Trample), condition = desertCondition),
    )

    // CR 611.3a (the same Desert condition), 702.15b (lifelink)
    @Test
    fun loneDuneCamel() = card(
        name = "Lone Dune Camel",
        cost = "{2}{W}",
        type = "Creature — Camel",
        pt = "3/2",
        text = "This creature has lifelink as long as you control a Desert or there is a Desert card in your graveyard. (Damage dealt by this creature also causes you to gain that much life.)",
    ) parsesTo abilities(
        static(has(Keyword.Lifelink), condition = desertCondition),
    )

    // CR 701.8a (destroy), 205.3j (Liliana: a planeswalker subtype), 608.2h (whether that permanent was a Liliana planeswalker, and its
    // controller, as it last existed: whether or not it was destroyed), 119.3 (loses life); "her": that permanent
    @Test
    fun necromancersDownfall() = card(
        name = "Necromancer's Downfall",
        cost = "{B}",
        type = "Sorcery",
        text = "Destroy target black creature or black planeswalker. If that permanent was a Liliana planeswalker, her controller loses 3 life.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")),
            ifThen(Condition.ObjectMatches(target("permanent"), and(sub("Liliana"), planeswalker)), loseLife(3, Players.ControllerOf(target("permanent")))),
            targets = listOf(slot("permanent", or(and(black, creature), and(black, planeswalker))))),
    )

    // CR 606.3 (loyalty abilities), 701.13a + 406.3 (exiled one at a time from the top until a nonland card, face up), 611.2a + 118.9 (until end of
    // turn you may cast that card without paying its mana cost, at the time its type allows, CR 601.2, 307.1; only while it stays exiled, CR
    // 400.7), 609.3 + 701.13a (each opponent exiles two cards of their choice from their hand, as many as they have), 115.1c (one target: an
    // opponent, or a creature or planeswalker an opponent controls), 120.3 (damage), 406.2 (exile each nonland permanent your opponents control)
    @Test
    fun vorthaxGodTyrant() = card(
        name = "Vorthax, God-Tyrant",
        cost = "{4}{U}{B}{R}",
        type = "Legendary Planeswalker — Bolas",
        loyalty = "7",
        text = """
            [+2]: Target opponent exiles cards from the top of their library until they exile a nonland card. Until end of turn, you may cast that card without paying its mana cost.
            [+1]: Each opponent exiles two cards from their hand.
            [−4]: Vorthax deals 7 damage to target opponent, creature an opponent controls, or planeswalker an opponent controls.
            [−12]: Exile each nonland permanent your opponents control.
        """,
    ) parsesTo abilities(
        loyalty(2,
            doing(Effect.RevealUntil(nonland, Players.Target("opponent"), n(1), reveal = false, into = Zone.Exile, foundBind = "found")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, withoutPaying = true, holder = PlayerFilter.You)),
                Affected.Objects(Objects.Bound("found")), Duration.EndOfTurn)),
            targets = listOf(targetOpponent)),
        loyalty(1, Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), bind = "opponent", together = true, steps = listOf(
            Step.Choose(Choice.Objects(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Bound("opponent")))), n(2), n(2)),
                bind = "chosen", chooser = Players.Bound("opponent")),
            move(Objects.Bound("chosen"), Zone.Exile)))),
        loyalty(-4, damage(7, Recipients(target = "opponent or permanent")), targets = listOf(TargetSlot("opponent or permanent",
            TargetKind.Either(and(or(creature, planeswalker), opponents), PlayerFilter.Opponent), min = n(1), max = n(1)))),
        loyalty(-12, move(Objects.Each(and(nonland, permanentFilter, opponents)), Zone.Exile)),
    )

    // CR 406.2 (exile), 205.3m (God: a creature type), 608.2h (whether that creature was a God, its controller and its name as it last existed:
    // whether or not it was exiled), 701.20a (reveal their hand), 201.2 (names): every card in that player's hand with that name
    @Test
    fun hourOfExaltation() = card(
        name = "Hour of Exaltation",
        cost = "{3}{B}",
        type = "Instant",
        text = "Exile target creature. If that creature was a God, its controller reveals their hand and exiles all cards from it with the same name as that creature.",
    ) parsesTo abilities(
        run {
            val theirHand = and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.ControllerOf(target("creature")))))
            spell(move(target("creature"), Zone.Exile),
                ifThen(Condition.ObjectMatches(target("creature"), sub("God")),
                    doing(Effect.Reveal(Objects.Each(theirHand))),
                    move(Objects.Each(and(ObjectFilter.SameNameAs(target("creature")), theirHand)), Zone.Exile)),
                targets = listOf(slot("creature", creature)))
        },
    )
}
