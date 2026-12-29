package arcanum.parser.sets.ktk

import arcanum.api.Ability
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** KTK chunk 11: Auras, fights, milling and surveilling, the five Banners and a land. */
class KtkChunk11AurasFightMillBannersTest {
    private fun addOneOf(vararg colors: Color): Ability = activated(cost(tap), doing(Effect.AddMana(
        ManaProduction(ManaKind.Choose(n(1), colors = colors.map { ColorRef.Literal(it) })), Players.You)))
    /** "[mana], {T}, Sacrifice this artifact: Draw a card." */
    private fun cashIn(cost: String): Ability = activated(cost(mana(cost), tap, sacrificeSelf), draw(1))

    // ---- Auras

    // CR 702.5a, 613.4c
    @Test
    fun witheringWound() = card(
        name = "Withering Wound", cost = "{1}{B}", type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets -2/-2.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(-2, -2), affects = enchanted),
    )

    // CR 702.8a, 601.3d (flash only while the condition is met), 207.2c (ferocious has no rules meaning)
    @Test
    fun wyrmsClutch() = card(
        name = "Wyrm's Clutch", cost = "{2}{R}", type = "Enchantment — Aura",
        text = """
            Ferocious — If you control a creature with power 4 or greater, you may cast this spell as though it had flash. (You may cast it any time you could cast an instant.)
            Enchant creature
            Enchanted creature gets +2/+0 and has first strike.
        """,
    ) parsesTo abilities(
        static(Mechanic.InstantSpeed, condition = ferocious).copy(abilityWord = FEROCIOUS),
        enchant(creature),
        static(pt(2, 0), has(Keyword.FirstStrike), affects = enchanted),
    )

    // CR 113.10 (the granted ability is the creature's), 701.19a
    @Test
    fun shedScaleskin() = card(
        name = "Shed Scaleskin", cost = "{B}", type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+0 and has "{2}{B}: Regenerate this creature."
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 0), has(activated(cost(mana("{2}{B}")), doing(Effect.Action(KeywordAction.Regenerate(Objects.Self))))), affects = enchanted),
    )

    // CR 702.5a, 613.4c
    @Test
    fun rampartCraft() = card(
        name = "Rampart Craft", cost = "{3}{W}", type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+4.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 4), affects = enchanted),
    )

    // CR 502.3, 603.6a, 113.10
    @Test
    fun tollingChimeCurse() = card(
        name = "Tolling Chime Curse", cost = "{1}{U}", type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, tap enchanted creature.
            Enchanted creature doesn't untap during its controller's untap step.
            Enchanted creature has "{6}: Untap this creature."
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, tapIt(enchanted)),
        static(Mechanic.DoesntUntap, affects = enchanted),
        static(has(activated(cost(mana("{6}")), untapIt(Objects.Self))), affects = enchanted),
    )

    // ---- Fights

    // CR 701.14a, 608.2c: "it" is the first target; "you don't control" is wider than "an opponent controls" (CR 102.3)
    @Test
    fun hastyBootkick() = card(
        name = "Hasty Bootkick", cost = "{3}{R}", type = "Instant",
        text = "Target creature you control gets +1/+0 until end of turn. It fights target creature you don't control.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 1, 0), doing(Effect.Fight(target("creature"), target("second creature"))),
            targets = listOf(slot("creature", creatureYouControl), slot("second creature", and(creature, notYours)))),
    )

    // CR 700.2a, 701.14a, 118.12a (unless), 509.1b
    @Test
    fun glacierClanCharm() = card(
        name = "Glacier Clan Charm", cost = "{G}{U}{R}", type = "Instant",
        text = """
            Choose one —
            • Target creature you control gets +1/+1 until end of turn. It fights target creature you don't control.
            • Counter target spell unless its controller pays {3}.
            • Creatures with power 3 or less can't block this turn.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(pump(target("creature"), 1, 1), doing(Effect.Fight(target("creature"), target("second creature"))),
                targets = listOf(slot("creature", creatureYouControl), slot("second creature", and(creature, notYours)))),
            mode(Step.Pay(manaCost("{3}"), payer = Players.ControllerOf(target("spell")), bind = "paid"),
                ifThen(arcanum.api.Condition.Not(arcanum.api.Condition.Did("paid")), doing(Effect.Counter(target("spell")))),
                targets = listOf(slot("spell", spellFilter))),
            mode(untilEndOfTurn(Objects.Each(and(creature, power(Comparison.AtMost, 3))), Mechanic.CantBlock(attackers = ObjectFilter.Any))),
        ))),
    )

    // ---- Mill and surveil

    // CR 603.6a, 701.17a: every permanent but this one, lands and tokens too
    @Test
    fun altarOfTheHatching() = card(
        name = "Altar of the Hatching", cost = "{1}", type = "Artifact",
        text = "Whenever another permanent you control enters, each opponent mills a card.",
    ) parsesTo abilities(
        triggered(enters(and(another, permanentFilter, you)), mill(1, Players.Each(PlayerFilter.Opponent))),
    )

    // CR 701.9a (the opponent chooses), 701.17a (you, not the target)
    @Test
    fun rakshansWhisper() = card(
        name = "Rakshan's Whisper", cost = "{2}{B}", type = "Sorcery",
        text = "Target opponent discards two cards. You mill two cards.",
    ) parsesTo abilities(
        spell(discard(2, Players.Target("opponent")), mill(2), targets = listOf(targetOpponent)),
    )

    // CR 603.2c ("one or more" triggers once for one event), 404.1 (your graveyard: cards you own)
    @Test
    fun sidrassaBroodQueen() = card(
        name = "Sidrassa, Brood Queen", cost = "{1}{B}{G}{U}", type = "Legendary Creature — Snake Shaman", pt = "3/3",
        text = """
            Whenever Sidrassa enters or attacks, mill three cards.
            Whenever one or more creature cards are put into your graveyard from your library, create a 2/2 black Zombie creature token.
        """,
    ) parsesTo abilities(
        triggered(entersOrAttacksSelf, mill(3)),
        triggered(Trigger.On(EventPattern.ZoneChange(and(creature, ObjectFilter.OwnedBy(PlayerFilter.You)), from = Zone.Library, to = Zone.Graveyard), oneOrMore = true),
            create(creatureToken("Zombie", listOf(Color.Black), 2, 2))),
    )

    // CR 503.1a, 701.25a
    @Test
    fun marshAscendancy() = card(
        name = "Marsh Ascendancy", cost = "{B}{G}{U}", type = "Enchantment",
        text = "At the beginning of your upkeep, surveil 2. (Look at the top two cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), doing(Effect.Surveil(Players.You, n(2)))),
    )

    // ---- Banners (CR 605.1a: the first is a mana ability; 602.1a: the second's cost)

    @Test
    fun dunePennant() = card(
        name = "Dune Pennant", cost = "{3}", type = "Artifact",
        text = """
            {T}: Add {W}, {B}, or {G}.
            {W}{B}{G}, {T}, Sacrifice this artifact: Draw a card.
        """,
    ) parsesTo abilities(addOneOf(Color.White, Color.Black, Color.Green), cashIn("{W}{B}{G}"))

    @Test
    fun riverPennant() = card(
        name = "River Pennant", cost = "{3}", type = "Artifact",
        text = """
            {T}: Add {U}, {R}, or {W}.
            {U}{R}{W}, {T}, Sacrifice this artifact: Draw a card.
        """,
    ) parsesTo abilities(addOneOf(Color.Blue, Color.Red, Color.White), cashIn("{U}{R}{W}"))

    @Test
    fun warbandPennant() = card(
        name = "Warband Pennant", cost = "{3}", type = "Artifact",
        text = """
            {T}: Add {R}, {W}, or {B}.
            {R}{W}{B}, {T}, Sacrifice this artifact: Draw a card.
        """,
    ) parsesTo abilities(addOneOf(Color.Red, Color.White, Color.Black), cashIn("{R}{W}{B}"))

    @Test
    fun marshPennant() = card(
        name = "Marsh Pennant", cost = "{3}", type = "Artifact",
        text = """
            {T}: Add {B}, {G}, or {U}.
            {B}{G}{U}, {T}, Sacrifice this artifact: Draw a card.
        """,
    ) parsesTo abilities(addOneOf(Color.Black, Color.Green, Color.Blue), cashIn("{B}{G}{U}"))

    @Test
    fun glacierPennant() = card(
        name = "Glacier Pennant", cost = "{3}", type = "Artifact",
        text = """
            {T}: Add {G}, {U}, or {R}.
            {G}{U}{R}, {T}, Sacrifice this artifact: Draw a card.
        """,
    ) parsesTo abilities(addOneOf(Color.Green, Color.Blue, Color.Red), cashIn("{G}{U}{R}"))

    // CR 105.2c (colorless), 119.3
    @Test
    fun cryptOfTheGhostWyrm() = card(
        name = "Crypt of the Ghost Wyrm", cost = null, type = "Land",
        text = """
            {T}: Add {C}.
            {2}, {T}: You gain 1 life for each colorless creature you control.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(mana("{2}"), tap), doing(Effect.GainLife(Players.You, count(and(ObjectFilter.Colorless, creature, you))))),
    )
}
