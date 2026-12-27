package arcanum.parser.sets.iko

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Destination
import arcanum.api.EventRole
import arcanum.api.FaceDefinition
import arcanum.api.PlayKind
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TokenSpec
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Objects
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.thisWayAsItWas
import kotlin.test.Test

/** IKO chunk 08: mutate, part 2. Invented names, the real cards' oracle text. */
class IkoChunk08MutateTest {
    private val thisCreature = Objects.EventObject(EventRole.Object)
    // CR 111.10: the Feather token, a red artifact with its own sacrifice ability
    private val feather = TokenSpec.Defined(FaceDefinition(name = "Feather", colorIndicator = listOf(Color.Red), types = listOf(CardType.Artifact),
        abilities = listOf(activated(cost(mana("{1}"), sacrificeSelf),
            move(target("card"), Zone.Battlefield, tapped = true), targets = listOf(slot("card", inYourGraveyard(sub("Phoenix"))))))))

    private val mutateText = "(If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. They mutate into the creature on top plus all abilities from under it.)"

    // CR 702.140d (mutate trigger), 111.10 (a named token with an ability), 603.7
    @Test
    fun cinderquillRoc() = card(
        name = "Cinderquill Roc", cost = "{2}{R}{R}", type = "Creature — Phoenix", pt = "4/4",
        text = """
            Mutate {3}{R} $mutateText
            Flying
            Whenever this creature mutates, create a red artifact token named Feather with "{1}, Sacrifice this token: Return target Phoenix card from your graveyard to the battlefield tapped."
        """,
    ) parsesTo abilities(
        mutate("{3}{R}"),
        Keyword.Flying,
        triggered(wheneverThisMutates, create(feather)),
    )

    // CR 702.140d, 702.17b, 702.12b (reach, trample), 114.1
    @Test
    fun rustmawBeast() = card(
        name = "Rustmaw Beast", cost = "{3}{G}", type = "Creature — Beast", pt = "4/4",
        text = """
            Mutate {1}{G}{G} $mutateText
            Reach, trample
            Whenever this creature mutates, destroy target artifact or enchantment an opponent controls.
        """,
    ) parsesTo abilities(
        mutate("{1}{G}{G}"),
        Keyword.Reach,
        Keyword.Trample,
        triggered(wheneverThisMutates, destroy(target("permanent")),
            targets = listOf(slot("permanent", and(or(artifact, enchantment), opponents)))),
    )

    // CR 702.140d, 122.1 (counters)
    @Test
    fun mossgleamSpider() = card(
        name = "Mossgleam Spider", cost = "{2}{G}", type = "Creature — Spider", pt = "2/3",
        text = """
            Mutate {3}{G} $mutateText
            Reach
            Whenever this creature mutates, put two +1/+1 counters on it.
        """,
    ) parsesTo abilities(
        mutate("{3}{G}"),
        Keyword.Reach,
        triggered(wheneverThisMutates, counters(thisCreature, 2)),
    )

    // CR 702.140d, 700.4 (instant or sorcery card in a graveyard)
    @Test
    fun spellweaveDrakkis() = card(
        name = "Spellweave Drakkis", cost = "{1}{U}{R}", type = "Creature — Lizard Beast", pt = "2/3",
        text = """
            Mutate {U/R}{U/R} $mutateText
            Whenever this creature mutates, return target instant or sorcery card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        mutate("{U/R}{U/R}"),
        triggered(wheneverThisMutates, move(target("card"), Zone.Hand),
            targets = listOf(slot("card", inYourGraveyard(or(instant, sorcery))))),
    )

    // CR 702.140d, 119.1 (gaining life)
    @Test
    fun gleamhornAuricorn() = card(
        name = "Gleamhorn Auricorn", cost = "{4}{W}", type = "Creature — Unicorn", pt = "4/4",
        text = """
            Mutate {3}{W} $mutateText
            Vigilance
            Whenever this creature mutates, you gain 4 life.
        """,
    ) parsesTo abilities(
        mutate("{3}{W}"),
        Keyword.Vigilance,
        triggered(wheneverThisMutates, gainLife(4)),
    )

    // CR 702.140d, 701.23a (search), 305.1
    @Test
    fun wanderingGreathorn() = card(
        name = "Wandering Greathorn", cost = "{3}{G}", type = "Creature — Beast", pt = "3/4",
        text = """
            Mutate {2}{G} $mutateText
            Whenever this creature mutates, search your library for a basic land card, put it onto the battlefield tapped, then shuffle.
        """,
    ) parsesTo abilities(
        mutate("{2}{G}"),
        triggered(wheneverThisMutates,
            search(basicLand()),
            doing(Effect.Move(objects = Objects.Bound("found"), to = arcanum.api.Destination(zone = Zone.Battlefield, tapped = true))),
            shuffle),
    )

    // CR 702.140d, 700.2 (hybrid mana in a mutate cost), 202.3 (mana value 3 or less)
    @Test
    fun gravepantherCat() = card(
        name = "Gravepanther Cat", cost = "{1}{W}{B}", type = "Creature — Cat Nightmare", pt = "3/3",
        text = """
            Mutate {2}{W/B}{W/B} $mutateText
            Whenever this creature mutates, return target creature card with mana value 3 or less from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        mutate("{2}{W/B}{W/B}"),
        triggered(wheneverThisMutates, move(target("card"), Zone.Battlefield),
            targets = listOf(slot("card", inYourGraveyard(creature, manaValue(arcanum.api.Comparison.AtMost, 3))))),
    )

    // CR 702.140a, 701.20 (look at the top card), 608.2d (an optional put)
    // Audit (unsure) "you may put it onto the battlefield: no may wrapper": see the expectation, the put is a chosen move
    @Test
    fun cartonBeast() = card(
        name = "Carton Beast", cost = "{2}{G}{U}", type = "Creature — Elemental Beast", pt = "2/4",
        text = """
            Mutate {G}{U} $mutateText
            {1}, {T}: Look at the top card of your library. If it's a land card, you may put it onto the battlefield. If you don't put the card onto the battlefield, put it into your hand.
        """,
    ) parsesTo abilities(
        mutate("{G}{U}"),
        activated(cost(mana("{1}"), tap),
            Step.Do(Effect.LookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true), Players.You, bind = "seen")),
            ifThen(Condition.ObjectMatches(Objects.Bound("seen"), land),
                Step.Pay(steps = listOf(move(Objects.Bound("seen"), Zone.Battlefield).thisWayAsItWas("put onto the battlefield this way")), payer = Players.You, bind = "put")),
            ifThen(Condition.Not(Condition.NonEmpty("put onto the battlefield this way")), move(Objects.Bound("seen"), Zone.Hand))),
    )

    // CR 702.140d, 702.36a (flash)
    @Test
    fun tidalShark() = card(
        name = "Tidal Shark", cost = "{4}{U}", type = "Creature — Shark Beast", pt = "4/3",
        text = """
            Mutate {3}{U} $mutateText
            Flash
            Whenever this creature mutates, you may return target creature an opponent controls to its owner's hand.
        """,
    ) parsesTo abilities(
        mutate("{3}{U}"),
        Keyword.Flash,
        triggered(wheneverThisMutates, arcanum.api.Step.May(listOf(move(target("creature"), Zone.Hand)), player = arcanum.api.Players.You),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 702.140d, 611.2 (until end of turn), 205.3 (other creatures you control)
    @Test
    fun brightmaneLeosaur() = card(
        name = "Brightmane Leosaur", cost = "{R}{W}", type = "Creature — Dinosaur Cat", pt = "2/2",
        text = """
            Mutate {1}{R/W}{R/W} $mutateText
            Whenever this creature mutates, other creatures you control get +2/+1 until end of turn.
        """,
    ) parsesTo abilities(
        mutate("{1}{R/W}{R/W}"),
        triggered(wheneverThisMutates, pump(Objects.Each(and(another, creature, you)), 2, 1)),
    )

    // CR 702.140a, 702.36a, 510.3a (combat damage to a player triggers)
    @Test
    fun deepwaterOctopus() = card(
        name = "Deepwater Octopus", cost = "{1}{U}{U}", type = "Creature — Octopus", pt = "2/2",
        text = """
            Mutate {1}{U} $mutateText
            Flash
            Whenever this creature deals combat damage to a player, draw a card.
        """,
    ) parsesTo abilities(
        mutate("{1}{U}"),
        Keyword.Flash,
        triggered(combatDamageToAPlayer, draw(1)),
    )

    // CR 702.140d, 702.4b (double strike), 120.3 (damage), 119.1 (life)
    @Test
    fun thunderstrikeApex() = card(
        name = "Thunderstrike, Apex of Fangs", cost = "{1}{R}{W}{B}", type = "Legendary Creature — Dinosaur Cat Nightmare", pt = "3/5",
        text = """
            Mutate {2}{B/R}{W}{W} $mutateText
            Double strike
            Whenever this creature mutates, it deals 4 damage to target creature or planeswalker an opponent controls and you gain 4 life.
        """,
    ) parsesTo abilities(
        mutate("{2}{B/R}{W}{W}"),
        Keyword.DoubleStrike,
        triggered(wheneverThisMutates, damage(4, toObjects(target("permanent"))), gainLife(4),
            targets = listOf(slot("permanent", and(or(creature, arcanum.api.ObjectFilter.Type(arcanum.api.CardType.Planeswalker)), opponents)))),
    )

    // CR 702.140d, 111.1 (create a token)
    @Test
    fun trumpetingBrute() = card(
        name = "Trumpeting Brute", cost = "{1}{G}{U}", type = "Creature — Beast", pt = "3/3",
        text = """
            Mutate {3}{G/U}{G/U} $mutateText
            Whenever this creature mutates, create a 3/3 green Beast creature token.
        """,
    ) parsesTo abilities(
        mutate("{3}{G/U}{G/U}"),
        triggered(wheneverThisMutates, create(creatureToken("Beast", listOf(arcanum.api.Color.Green), 3, 3))),
    )

    // CR 702.140d, 702.15 (flying, first strike), 118.9 (cast without paying its mana cost), 700.4
    @Test
    fun thunderclapApex() = card(
        name = "Thunderclap, Apex of Storms", cost = "{U}{R}{W}", type = "Legendary Creature — Elemental Dinosaur Cat", pt = "3/3",
        text = """
            Mutate {1}{W/U}{R}{R} $mutateText
            Flying, first strike
            Whenever this creature mutates, you may cast target noncreature card with mana value 3 or less from your graveyard without paying its mana cost.
        """,
    ) parsesTo abilities(
        mutate("{1}{W/U}{R}{R}"),
        Keyword.Flying,
        Keyword.FirstStrike,
        triggered(wheneverThisMutates, arcanum.api.Step.May(listOf(doing(Effect.Cast(target("card"), PlayKind.Cast, withoutPaying = true, bind = "spell", caster = arcanum.api.Players.You))), player = arcanum.api.Players.You),
            targets = listOf(slot("card", inYourGraveyard(not(creature), manaValue(arcanum.api.Comparison.AtMost, 3))))),
    )

    // CR 702.140d, 122.1
    @Test
    fun skyfoxVulpikeet() = card(
        name = "Skyfox Vulpikeet", cost = "{3}{W}", type = "Creature — Fox Bird", pt = "2/3",
        text = """
            Mutate {2}{W} $mutateText
            Flying
            Whenever this creature mutates, put a +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        mutate("{2}{W}"),
        Keyword.Flying,
        triggered(wheneverThisMutates, counters(thisCreature, 1)),
    )
}
