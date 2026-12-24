package arcanum.parser.sets.dom

import arcanum.api.CardType
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Supertype
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Dominaria chunk 11: modify-pt. Lords and anthems over "other" groups (CR 613.4c, 611.3a), counts of permanents and graveyard cards
 * (CR 604.3), conditional bonuses while a graveyard or battlefield condition holds (CR 611.3a), and a deck-building permission (CR 100.2a).
 */
class DomChunk11ModifyPtTest {
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)

    // CR 613.4c, 702.2b (deathtouch), 702.15b (lifelink): the bonus skips this creature itself
    @Test
    fun arvadTheHallowed() = card(
        name = "Arvad the Hallowed",
        cost = "{3}{W}{B}",
        type = "Legendary Creature — Vampire Knight",
        pt = "3/3",
        text = """
            Deathtouch, lifelink
            Other legendary creatures you control get +2/+2.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        Keyword.Lifelink,
        static(pt(2, 2), affects = Objects.Each(and(another, legendary, creature, you))),
    )

    // CR 613.4c, 604.3: +1/+0 for each legendary creature you control
    @Test
    fun benalishCrownGuard() = card(
        name = "Benalish Crown Guard",
        cost = "{1}{W}",
        type = "Creature — Human Knight",
        pt = "2/2",
        text = "This creature gets +1/+0 for each legendary creature you control.",
    ) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(count(and(legendary, creature, you)), n(0))),
    )

    // CR 613.4c
    @Test
    fun benalishBannerKnight() = card(
        name = "Benalish Banner Knight",
        cost = "{W}{W}{W}",
        type = "Creature — Human Knight",
        pt = "3/3",
        text = "Other creatures you control get +1/+1.",
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(another, creature, you))),
    )

    // CR 613.4c, 611.3a (a condition checked continually), 702.10a (haste)
    @Test
    fun ghituEmberRunner() = card(
        name = "Ghitu Ember Runner",
        cost = "{R}",
        type = "Creature — Human Wizard",
        pt = "1/2",
        text = "As long as there are two or more instant and/or sorcery cards in your graveyard, this creature gets +1/+0 and has haste. (It can attack and {T} as soon as it comes under your control.)",
    ) parsesTo abilities(
        static(pt(1, 0), has(Keyword.Haste), condition = Condition.Exists(inYourGraveyard(or(instant, sorcery)), atLeast = 2)),
    )

    // CR 613.4c, 613.1f (the lifelink grant), 702.9/702.7/702.15
    @Test
    fun lyraDawnsHerald() = card(
        name = "Lyra, Dawn's Herald",
        cost = "{3}{W}{W}",
        type = "Legendary Creature — Angel",
        pt = "5/5",
        text = """
            Flying
            First strike (This creature deals combat damage before creatures without first strike.)
            Lifelink (Damage dealt by this creature also causes you to gain that much life.)
            Other Angels you control get +1/+1 and have lifelink.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.FirstStrike,
        Keyword.Lifelink,
        static(pt(1, 1), has(Keyword.Lifelink), affects = Objects.Each(and(another, sub("Angel"), you))),
    )

    // CR 613.4c, 604.3 (lands on the battlefield plus land cards in your graveyard), 602.2 + 113.6 (an ability that works from the
    // graveyard), 118.3 (returning two lands is a cost)
    @Test
    fun multaniGroveAvatar() = card(
        name = "Ulvanni, Grove Avatar",
        cost = "{4}{G}{G}",
        type = "Legendary Creature — Elemental Avatar",
        pt = "0/0",
        text = """
            Reach, trample
            Ulvanni gets +1/+1 for each land you control and each land card in your graveyard.
            {1}{G}, Return two lands you control to their owner's hand: Return this card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        Keyword.Trample,
        run {
            val x = Value.Sum(listOf(count(and(land, you)), count(inYourGraveyard(land))))
            static(Mechanic.ModifyPowerToughness(x, x))
        },
        activated(
            cost(mana("{1}{G}"), CostPart.ReturnToHand(CostObjects.Choose(and(land, you), count = n(2)))),
            move(Objects.Self, Zone.Hand),
            functionsIn = listOf(Zone.Graveyard),
        ),
    )

    // CR 613.4c, 604.3 ("other": this creature isn't counted), 100.2a (any number of copies in a deck)
    @Test
    fun ratWarren() = card(
        name = "Rat Warren",
        cost = "{1}{B}",
        type = "Creature — Rat",
        pt = "2/1",
        text = """
            This creature gets +1/+0 for each other Rat you control.
            A deck can have any number of cards named Rat Warren.
        """,
    ) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(count(and(another, sub("Rat"), you)), n(0))),
        static(Mechanic.AnyNumberInDeck),
    )

    // CR 613.4c, 205.3 (either creature type qualifies)
    @Test
    fun sporemantleThallid() = card(
        name = "Sporemantle Thallid",
        cost = "{1}{G}",
        type = "Creature — Fungus",
        pt = "2/2",
        text = "Each other creature you control that's a Fungus or Saproling gets +1/+1.",
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(another, creature, you, or(sub("Fungus"), sub("Saproling"))))),
    )

    // CR 613.4c, 611.3a, 205.3j (Teferi is a planeswalker type)
    @Test
    fun teferisWarden() = card(
        name = "Teferi's Warden",
        cost = "{5}",
        type = "Artifact Creature — Golem",
        pt = "2/6",
        text = "As long as you control a Teferi planeswalker, this creature gets +4/+0.",
    ) parsesTo abilities(
        static(pt(4, 0), condition = Condition.Exists(and(sub("Teferi"), planeswalker, you), atLeast = 1)),
    )

    // CR 613.4c, 604.3, 205.3i (only basic Islands count)
    @Test
    fun tempestSkyDjinn() = card(
        name = "Tempest Sky Djinn",
        cost = "{U}{U}{U}",
        type = "Creature — Djinn",
        pt = "0/4",
        text = """
            Flying
            This creature gets +1/+0 for each basic Island you control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.ModifyPowerToughness(count(and(ObjectFilter.Super(Supertype.Basic), sub("Island"), you)), n(0))),
    )
}
