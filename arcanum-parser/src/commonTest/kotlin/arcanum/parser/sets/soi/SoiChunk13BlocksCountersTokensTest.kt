package arcanum.parser.sets.soi

import arcanum.api.ActivationRules
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Timing
import arcanum.api.TokenSpec
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Shadows over Innistrad chunk 13: what can attack and block (CR 508.1c, 509.1b), what can't be countered or targeted (CR 701.6, 702.11),
 * a counter that exiles, and creature tokens (CR 111). The test cards are invented (D15).
 */
class SoiChunk13BlocksCountersTokensTest {
    private val self = ObjectFilter.Is(Objects.Self)
    private val human = sub("Human")
    private val exileThisFromGraveyard = CostPart.Exile(CostObjects.Self, from = Zone.Graveyard)
    private val flyingSpirit: TokenSpec = creatureToken("Spirit", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Flying))

    // CR 509.1b
    @Test
    fun webbedColossus() = card(
        name = "Webbed Colossus",
        cost = "{4}{G}",
        type = "Creature — Spider",
        pt = "2/5",
        text = """
            Reach (This creature can block creatures with flying.)
            This creature can block an additional seven creatures each combat.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        static(Mechanic.CanBlockAdditional(7)),
    )

    // CR 509.1b
    @Test
    fun thicketWebspinner() = card(
        name = "Thicket Webspinner",
        cost = "{2}{G}",
        type = "Creature — Spider",
        pt = "3/3",
        text = """
            Reach
            This creature can block only creatures with flying.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        static(Mechanic.CanBlockOnly(and(creature, kw(Keyword.Flying.kind)))),
    )

    // CR 508.1c, 601.2i: a spell cast counts whatever became of it
    @Test
    fun siltSnapper() = card(
        name = "Silt Snapper",
        cost = "{5}{U}",
        type = "Creature — Turtle",
        pt = "6/6",
        text = "This creature can't attack unless you've cast a noncreature spell this turn.",
    ) parsesTo abilities(
        static(Mechanic.CantAttack(), condition = Condition.Not(
            Condition.HappenedThisTurn(EventPattern.Cast(noncreatureSpell, PlayerFilter.You), atLeast = 1, measure = Measure.Events))),
    )

    // CR 107.3m, 614.1c, 707.9
    @Test
    fun stolenCountenance() = card(
        name = "Stolen Countenance",
        cost = "{X}{2}{G}{U}",
        type = "Creature — Shapeshifter",
        pt = "0/0",
        text = """
            This spell can't be countered.
            You may have this creature enter as a copy of any creature on the battlefield, except it enters with X additional +1/+1 counters on it.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        static(Mechanic.Replacement(EventPattern.ZoneChange(self, to = Zone.Battlefield), modify = listOf(
            Modification.EntersAsCopy(creature, optional = true,
                withCounters = listOf(Modification.EntersWithCounters(p1p1, Value.CastX(Objects.Self))))))),
    )

    // CR 702.11b, 702.11c: a player with hexproof and permanents with it; audit false alarm: a card in the graveyard of the player who
    // pays, since costs are paid with one's own (CR 118.3, 109.5)
    @Test
    fun aurelleDawnsMercy() = card(
        name = "Aurelle, Dawn's Mercy",
        cost = "{3}{G}{W}",
        type = "Legendary Creature — Angel",
        pt = "4/5",
        text = """
            Flying
            You and Humans you control have hexproof.
            {2}, Exile a card from your graveyard: Create a 1/1 white Human Soldier creature token.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        playerStatic(Mechanic.CantBeTargeted(by = opponents, hexproof = true)),
        static(has(Keyword.Hexproof), affects = Objects.Each(and(human, you))),
        activated(cost(mana("{2}"), CostPart.Exile(CostObjects.Choose(cardFilter, count = n(1)), from = Zone.Graveyard)),
            create(creatureToken("Human Soldier", listOf(Color.White), 1, 1))),
    )

    // CR 509.1b: "another" leaves the Wolf itself out
    @Test
    fun denwoodWolf() = card(
        name = "Denwood Wolf",
        cost = "{2}{R}",
        type = "Creature — Wolf",
        pt = "3/3",
        text = "This creature can't block unless you control another Wolf or Werewolf.",
    ) parsesTo abilities(
        static(Mechanic.CantBlock(ObjectFilter.Any),
            condition = Condition.Not(Condition.Exists(and(another, or(sub("Wolf"), sub("Werewolf")), you), atLeast = 1))),
    )

    // CR 509.1b, 702.10
    @Test
    fun hestrelsPledged() = card(
        name = "Hestrel's Pledged",
        cost = "{1}{B}",
        type = "Creature — Vampire Soldier",
        pt = "2/1",
        text = """
            Flying
            This creature can't block.
            {R}: Target Vampire gains haste until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CantBlock(ObjectFilter.Any)),
        activated(manaCost("{R}"), gains(target("Vampire"), Keyword.Haste), targets = listOf(slot("Vampire", sub("Vampire")))),
    )

    // CR 701.6a, 614.1a
    @Test
    fun unwriteBeing() = card(
        name = "Unwrite Being",
        cost = "{2}{U}",
        type = "Instant",
        text = "Counter target creature spell. If that spell is countered this way, exile it instead of putting it into its owner's graveyard.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Counter(target("spell"))),
            targets = listOf(slot("spell", and(creature, spellFilter))),
            replacements = listOf(Mechanic.Replacement(
                event = EventPattern.ZoneChange(ObjectFilter.Is(target("spell")), from = Zone.Stack, to = Zone.Graveyard),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))),
        ),
    )

    // CR 602.5b
    @Test
    fun riteOfTheScarletLine() = card(
        name = "Rite of the Scarlet Line",
        cost = "{1}{B}",
        type = "Enchantment",
        text = "{1}, Discard a card: Create a 1/1 black Vampire Knight creature token with lifelink. Activate only once each turn.",
    ) parsesTo abilities(
        activated(cost(mana("{1}"), discardACard),
            create(creatureToken("Vampire Knight", listOf(Color.Black), 1, 1, abilities = listOf(Keyword.Lifelink))),
            rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You, perTurn = 1)),
    )

    // CR 701.27f: what it transforms into is judged with its new face up
    @Test
    fun covenOfTheSwellingMoon() = card(
        name = "Coven of the Swelling Moon",
        cost = "{4}{G}",
        type = "Creature — Human Shaman",
        pt = "5/4",
        text = "Whenever a permanent you control transforms into a non-Human creature, create a 2/2 green Wolf creature token.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Transform(and(permanentFilter, you, not(human), creature))),
            create(creatureToken("Wolf", listOf(Color.Green), 2, 2))),
    )

    // CR 603.6a, 702.2
    @Test
    fun mudflatCorpseHauler() = card(
        name = "Mudflat Corpse Hauler",
        cost = "{3}{U}",
        type = "Creature — Zombie",
        pt = "1/1",
        text = """
            When this creature enters, create a 2/2 black Zombie creature token.
            {2}{B}: Target Zombie gains deathtouch until end of turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(zombie)),
        activated(manaCost("{2}{B}"), gains(target("Zombie"), Keyword.Deathtouch), targets = listOf(slot("Zombie", sub("Zombie")))),
    )

    // CR 603.4, 700.4
    @Test
    fun heraldOfTheRestless() = card(
        name = "Herald of the Restless",
        cost = "{4}{W}",
        type = "Creature — Spirit",
        pt = "2/4",
        text = """
            Flying
            When this creature enters, if a creature died this turn, create a 1/1 white Spirit creature token with flying.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, create(flyingSpirit), interveningIf = Condition.HappenedThisTurn(
            EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard), atLeast = 1, measure = Measure.Events)),
    )

    // CR 113.6m, 602.5d
    @Test
    fun gravecallersAide() = card(
        name = "Gravecaller's Aide",
        cost = "{1}{B}",
        type = "Creature — Human Rogue",
        pt = "2/2",
        text = "{3}{B}, Exile this card from your graveyard: Create a 2/2 black Zombie creature token. Activate only as a sorcery.",
    ) parsesTo abilities(
        activated(cost(mana("{3}{B}"), exileThisFromGraveyard), create(zombie), rules = asSorcery),
    )

    // CR 113.6m, 602.5d
    @Test
    fun hearthsideAlmoner() = card(
        name = "Hearthside Almoner",
        cost = "{3}{W}",
        type = "Creature — Human Cleric",
        pt = "3/1",
        text = """
            Lifelink
            {2}{W}, Exile this card from your graveyard: Create two 1/1 white Spirit creature tokens with flying. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        activated(cost(mana("{2}{W}"), exileThisFromGraveyard), create(flyingSpirit, n(2)), rules = asSorcery),
    )

    // CR 111.1: "instant and sorcery card" counts the cards that are either
    @Test
    fun surgeOfTheDrowned() = card(
        name = "Surge of the Drowned",
        cost = "{5}{U}",
        type = "Sorcery",
        text = "Create a tapped 2/2 black Zombie creature token for each instant and sorcery card in your graveyard.",
    ) parsesTo abilities(
        spell(doing(Effect.CreateToken(zombie, count(inYourGraveyard(or(instant, sorcery))), Players.You, tapped = true))),
    )

    // CR 602.1a
    @Test
    fun vesselOfWisps() = card(
        name = "Vessel of Wisps",
        cost = "{1}{W}",
        type = "Enchantment",
        text = "{2}{W}, Sacrifice this enchantment: Create two 1/1 white Spirit creature tokens with flying.",
    ) parsesTo abilities(
        activated(cost(mana("{2}{W}"), sacrificeSelf), create(flyingSpirit, n(2))),
    )
}
