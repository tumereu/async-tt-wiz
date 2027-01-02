package arcanum.parser.sets.dka

import arcanum.api.CardType
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.SharedQuality
import arcanum.api.SubtypeRef
import arcanum.api.Subtype
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DKA chunk 06, first half: an artifact that is a creature in other players' turns, attackers lost among the trees, a forced attack, mana for flashback, and
 * a counterspell with a free spell. */
class DkaChunk06aUnreadTest {
    // CR 205.1b: a "Gargoyle artifact creature" keeps its other card types and replaces creature types only; 611.3a; layers 4, 7b and 6
    @Test
    fun parapetSentinel() = card(
        name = "Parapet Sentinel",
        cost = "{3}",
        type = "Artifact",
        text = """
            This artifact enters tapped.
            {T}: Add {C}.
            During turns other than yours, this artifact is a 2/3 Gargoyle artifact creature with flying.
        """,
    ) parsesTo abilities(
        entersTapped,
        addOne("{C}"),
        static(
            Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Gargoyle"))), replaceSubtypes = true),
            Mechanic.SetPowerToughness(n(2), n(3)),
            has(Keyword.Flying),
            condition = Condition.Not(Condition.YourTurn),
        ),
    )

    // CR 508.3a (one trigger for each creature), 506.4, 701.20a; 608.2c: the card goes to the bottom whether or not it is a Forest card
    @Test
    fun tracklessThicket() = card(
        name = "Trackless Thicket",
        cost = "{3}{G}{G}",
        type = "Enchantment",
        text = "Whenever a creature attacks you or a planeswalker you control, reveal the top card of your library. If it's a Forest card, remove that creature from combat. Then put the revealed card on the bottom of your library.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(creature, target = RecipientFilter(objects = and(ObjectFilter.Type(CardType.Planeswalker), you), players = PlayerFilter.You))),
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
            ifThen(Condition.ObjectMatches(Objects.Bound("revealed"), sub("Forest")), doing(Effect.RemoveFromCombat(Objects.EventObject(EventRole.Object)))),
            move(Objects.Bound("revealed"), Zone.Library, position = -1)),
    )

    // CR 508.1d: a requirement to attack, none to block
    @Test
    fun jeeringImps() = card(
        name = "Jeering Imps",
        cost = "{2}{R}",
        type = "Creature — Devil",
        pt = "2/2",
        text = "{2}{R}: Target creature attacks this turn if able.",
    ) parsesTo abilities(
        activated(manaCost("{2}{R}"), untilEndOfTurn(target("creature"), Mechanic.MustAttack()), targets = listOf(slot("creature", creature))),
    )

    // CR 106.6, 601.2a: a spell that has flashback and was cast from a graveyard, whatever cost is paid for it
    @Test
    fun altarOfTheDeparted() = card(
        name = "Altar of the Departed",
        cost = "{3}",
        type = "Artifact",
        text = """
            This artifact enters tapped.
            {T}: Add two mana in any combination of colors. Spend this mana only to cast spells with flashback from a graveyard.
        """,
    ) parsesTo abilities(
        entersTapped,
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(amount = n(2), combination = true),
            restriction = and(spellFilter, kw(Keyword.Flashback.Kind), ObjectFilter.WasCast(Zone.Graveyard))), players = Players.You))),
    )

    // CR 608.2g (cast while this resolves), 608.2h (the card types the target had on the Stack), 608.2c: no "if you do"
    @Test
    fun backlashOfThought() = card(
        name = "Backlash of Thought",
        cost = "{4}{U}{U}",
        type = "Instant",
        text = "Counter target spell. You may cast a spell that shares a card type with it from your hand without paying its mana cost.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Counter(target("spell"))),
            doing(Effect.Cast(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))), PlayKind.Cast, withoutPaying = true,
                caster = Players.You, upTo = 1, resultingSpell = ObjectFilter.Shares(SharedQuality.CardType, target("spell")))),
            targets = listOf(slot("spell", spellFilter)),
        ),
    )
}
