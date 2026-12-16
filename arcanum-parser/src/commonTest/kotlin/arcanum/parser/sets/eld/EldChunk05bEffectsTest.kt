package arcanum.parser.sets.eld

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ELD chunk 05b: equip abilities granted with a quality, five target cards from an opponent's graveyard, a creature type chosen as a spell resolves,
 * life lost for the cards in hand, losing defender and becoming a Human, base power and toughness of other creatures, and a second counter when the
 * creature that entered is the stronger. */
class EldChunk05bEffectsTest {
    private val swampEnters = EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield)

    // CR 702.20 (vigilance), 702.110 (menace), 508.1m (attack trigger of an equipped creature, CR 301.5), 702.6c (equip [quality]: only a Knight you
    // control), 702.6d (several equip abilities, any may be activated), 613.1f
    @Test
    fun syrGwynHeroOfAshvale() = card(
        name = "Syr Brannoc, Hero of Ashgrove",
        cost = "{3}{R}{W}{B}",
        type = "Legendary Creature — Human Knight",
        pt = "5/5",
        text = """
            Vigilance, menace
            Whenever an equipped creature you control attacks, you draw a card and you lose 1 life.
            Equipment you control have equip Knight {0}.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        Keyword.Menace,
        triggered(on(EventPattern.Attack(and(creature, you, ObjectFilter.Attached(attachments = equipment)))), draw(1), loseLife(1)),
        static(has(Keyword.Equip(manaCost("{0}"), onto = sub("Knight"))), affects = Objects.Each(and(equipment, you))),
    )

    // CR 702.8 (flash), 118.3 (sacrifice a land as a cost), 509.1b, 115.1 (exactly five targets, all in the graveyard of one opponent), 113.6m (the
    // ability moves this card out of your graveyard, so it works only there), 602.5d (as a sorcery)
    @Test
    fun lochmereSerpent() = card(
        name = "Brackmoor Serpent",
        cost = "{4}{U}{B}",
        type = "Creature — Serpent",
        pt = "7/7",
        text = """
            Flash
            {U}, Sacrifice an Island: This creature can't be blocked this turn.
            {B}, Sacrifice a Swamp: You gain 1 life and draw a card.
            {U}{B}: Exile five target cards from an opponent's graveyard. Return this card from your graveyard to your hand. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        activated(cost(mana("{U}"), sacrificeA(sub("Island"))), untilEndOfTurn(Objects.Self, Mechanic.CantBeBlocked)),
        activated(cost(mana("{B}"), sacrificeA(sub("Swamp"))), gainLife(1), draw(1)),
        activated(manaCost("{U}{B}"),
            move(target("cards"), Zone.Exile),
            move(Objects.Self, Zone.Hand),
            targets = listOf(TargetSlot("cards", TargetKind.Objects(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Opponent))),
                min = n(5), max = n(5), sameOwner = true)),
            rules = asSorcery, functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 205.3m: the creature type chosen as the spell resolves; 608.2c, 611.2c: the creatures of that type then get -3/-3 (layer 7c)
    @Test
    fun witchsVengeance() = card(
        name = "Hexwife's Vengeance",
        cost = "{1}{B}{B}",
        type = "Sorcery",
        text = "Creatures of the creature type of your choice get -3/-3 until end of turn.",
    ) parsesTo abilities(
        spell(Step.Choose(Choice.CreatureType, bind = "type", chooser = Players.You),
            pump(Objects.Each(and(creature, ObjectFilter.Sub(SubtypeRef.Chosen("type")))), -3, -3)),
    )

    // CR 614.1c (enters tapped unless), 106.1, 121.1, 119.3: the life lost is the number of cards in your hand after the draw (608.2c)
    @Test
    fun castleLocthwain() = card(
        name = "Castle Mirefold",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped unless you control a Swamp.
            {T}: Add {B}.
            {1}{B}{B}, {T}: Draw a card, then you lose life equal to the number of cards in your hand.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.Replacement(swampEnters, modify = listOf(Modification.EntersTapped))), affects = Affected.Objects(Objects.Self),
            condition = Condition.Not(Condition.Exists(and(sub("Swamp"), you), atLeast = 1))),
        activated(cost(tap), add(ManaKind.Fixed(ManaCost.parse("{B}")!!))),
        activated(cost(mana("{1}{B}{B}"), tap),
            draw(1),
            doing(Effect.LoseLife(Players.You, count(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))))),
    )

    // CR 702.3 (defender), 613.1f (loses defender, layer 6), 205.1b: "becomes a Human" replaces its creature types (layer 4), until end of turn
    @Test
    fun wishfulMerfolk() = card(
        name = "Hopeful Merrow",
        cost = "{1}{U}",
        type = "Creature — Merfolk",
        pt = "3/2",
        text = """
            Defender
            {1}{U}: This creature loses defender and becomes a Human until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(manaCost("{1}{U}"), untilEndOfTurn(Objects.Self, Mechanic.LoseAbilities(Keyword.Defender.kind),
            Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Human"))), replaceSubtypes = true))),
    )

    // CR 702.9 (flying), 613.4b: base power and toughness 3/3 of every creature that isn't an Archon (layer 7b), tokens included; 111.1
    @Test
    fun harmoniousArchon() = card(
        name = "Concordant Archon",
        cost = "{4}{W}{W}",
        type = "Creature — Archon",
        pt = "4/5",
        text = """
            Flying
            Non-Archon creatures have base power and toughness 3/3.
            When this creature enters, create two 1/1 white Human creature tokens.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.SetPowerToughness(n(3), n(3)), affects = Objects.Each(and(not(sub("Archon")), creature))),
        triggered(entersSelf, create(creatureToken("Human", listOf(Color.White), 1, 1), count = n(2))),
    )

    // CR 614.1c (enters with counters), 603.2 (another green creature you control entering), 608.2c: "Then if" is checked after the first counter,
    // comparing the creature that entered (as it last existed if it left, 608.2h) with this creature's power then
    @Test
    fun yorvoLordOfGarenbrig() = card(
        name = "Yorvan, Lord of Garrowmere",
        cost = "{G}{G}{G}",
        type = "Legendary Creature — Giant Noble",
        pt = "0/0",
        text = """
            Yorvan enters with four +1/+1 counters on it.
            Whenever another green creature you control enters, put a +1/+1 counter on Yorvan. Then if that creature's power is greater than Yorvan's power, put another +1/+1 counter on Yorvan.
        """,
    ) parsesTo abilities(
        entersWith(p1p1, n(4)),
        triggered(enters(and(another, ObjectFilter.OfColor(ColorRef.Literal(Color.Green)), creature, you)),
            counters(Objects.Self),
            ifThen(Condition.Compare(power(Objects.EventObject(EventRole.After)), Comparison.Greater, power(Objects.Self)), counters(Objects.Self))),
    )
}
