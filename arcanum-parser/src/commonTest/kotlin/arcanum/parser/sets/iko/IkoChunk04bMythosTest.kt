package arcanum.parser.sets.iko

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** IKO chunk 04b: Mythos ("if {X}{Y} was spent to cast this spell"), excess damage with trample, a two-kind cost condition, prevented damage
 * as counters, mana of a type a nonland permanent produced. */
class IkoChunk04bMythosTest {
    private fun spent(color: Color) = Condition.Compare(Value.ManaSpent(color = color, of = Objects.Self), Comparison.AtLeast, n(1))
    private fun spent(first: Color, second: Color) = Condition.And(listOf(spent(first), spent(second)))
    private val nonlandPermanent = and(nonland, permanentFilter)

    // CR 608.2b, 608.2c (both conditions checked as it resolves: the target's type then, and the mana spent to cast it, CR 601.2h, 106.1)
    @Test
    fun mythicUnmaking() = card(
        name = "Mythic Unmaking",
        cost = "{2}{B}",
        type = "Instant",
        text = "Destroy target nonland permanent if it's a creature or if {G}{W} was spent to cast this spell.",
    ) parsesTo abilities(
        spell(
            ifThen(Condition.Or(listOf(Condition.ObjectMatches(target("permanent"), creature), spent(Color.Green, Color.White))), destroy(target("permanent"))),
            targets = listOf(slot("permanent", nonlandPermanent)),
        ),
    )

    // CR 608.2c, 101.4 (each player chooses, in APNAP order, then all sacrifice), 701.21a; with {B}{R} spent you choose for each of them
    @Test
    fun mythicReckoning() = card(
        name = "Mythic Reckoning",
        cost = "{2}{W}{W}",
        type = "Sorcery",
        text = "Each player chooses an artifact, a creature, an enchantment, and a planeswalker from among the nonland permanents they control, then sacrifices the rest. If {B}{R} was spent to cast this spell, you choose the permanents for each player instead.",
    ) parsesTo abilities(
        spell(
            ifThen(spent(Color.Black, Color.Red), eachPlayerKeeps(chooser = Players.You), otherwise = listOf(eachPlayerKeeps(chooser = Players.Bound("player")))),
        ),
    )

    private fun eachPlayerKeeps(chooser: Players): Step {
        val theirs = ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("player")))
        val kinds = listOf(artifact, creature, enchantment, ObjectFilter.Type(CardType.Planeswalker)).zip(listOf("artifact", "creature", "enchantment", "planeswalker"))
        return Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), "player", together = true,
            steps = kinds.map { (type, word) ->
                // The question in the chooser's words; when you choose for each player, the card's "they control" (whose permanents they are),
                // "they" being the player chosen for
                Step.Choose(Choice.Objects(and(type, nonland, permanentFilter, theirs), n(1), n(1)), bind = "kept $word", chooser = chooser,
                    text = "Choose ${if (word.first() in "aeiou") "an" else "a"} $word from among the nonland permanents ${if (chooser == Players.You) "they" else "you"} control.",
                    they = Players.Bound("player").takeIf { chooser == Players.You })
            } + Step.Do(Effect.Sacrifice(Objects.Except(Objects.Each(and(nonland, permanentFilter, theirs)),
                Objects.Union(kinds.map { Objects.Bound("kept ${it.second}") })))))
    }

    // CR 601.2d (damage divided as cast, any number of targets), 608.2b (only the targets still legal), 611.2a (until your next turn), 602.5
    // (their activated abilities, mana abilities too)
    @Test
    fun mythicBarrage() = card(
        name = "Mythic Barrage",
        cost = "{2}{R}{R}",
        type = "Sorcery",
        text = "Mythic Barrage deals 5 damage divided as you choose among any number of target creatures and/or planeswalkers. If {W}{U} was spent to cast this spell, until your next turn, those permanents can't attack or block and their activated abilities can't be activated.",
    ) parsesTo abilities(
        spell(
            damage(Value.DividedShare, toObjects(target("planeswalkers"))),
            ifThen(spent(Color.White, Color.Blue), doing(Effect.ApplyMechanics(listOf(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any),
                Mechanic.CantBeActivated(manaAbilities = true)), Affected.Objects(target("planeswalkers")), Duration.UntilYourNextTurn))),
            targets = listOf(slot("planeswalkers", or(creature, ObjectFilter.Type(CardType.Planeswalker)), min = 0, max = null).copy(divided = n(5))),
        ),
    )

    // CR 120.4a (excess damage: beyond lethal, to that creature's controller in the same event), 608.2c (trample checked as it resolves)
    @Test
    fun tramplingGore() = card(
        name = "Trampling Gore",
        cost = "{1}{G}",
        type = "Instant",
        text = "Target creature you control deals damage equal to its power to target creature you don't control. If the creature you control has trample, excess damage is dealt to that creature's controller instead.",
    ) parsesTo abilities(
        spell(
            ifThen(Condition.ObjectMatches(target("creature"), kw(Keyword.Trample)),
                doing(Effect.DealDamage(toObjects(target("creature you don't control")), power(target("creature")), target("creature"),
                    excessTo = Recipients(players = Players.ControllerOf(target("creature you don't control"))))),
                otherwise = listOf(damage(power(target("creature")), toObjects(target("creature you don't control")), source = target("creature")))),
            targets = listOf(slot("creature", creatureYouControl), slot("creature you don't control", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))))),
        ),
    )

    // CR 601.2f (a cost reduction applies while you control a permanent of each kind), 205.3m (Human is a creature type)
    @Test
    fun kindredInsight() = card(
        name = "Kindred Insight",
        cost = "{2}{U}",
        type = "Sorcery",
        text = """
            This spell costs {2} less to cast if you control a Human creature and a non-Human creature.
            Draw two cards.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(what = ObjectFilter.Is(Objects.Self), change = CostChange.Less(mana = ManaCost.parse("{2}")!!, times = n(1))),
            condition = Condition.And(listOf(Condition.Exists(and(sub("Human"), creature, you), atLeast = 1),
                Condition.Exists(and(not(sub("Human")), creature, you), atLeast = 1)))),
        spell(draw(2)),
    )

    // CR 615.1a, 120.2b (noncombat damage only), 615.5 (the additional effect counts the damage prevented), 615.12 (damage that can't be
    // prevented isn't, so it gives no counters)
    @Test
    fun stormhideIbex() = card(
        name = "Stormhide Ibex",
        cost = "{2}{W}",
        type = "Creature — Bird Goat",
        pt = "1/3",
        text = """
            Flying
            If noncombat damage would be dealt to this creature, prevent that damage. Put a +1/+1 counter on this creature for each 1 damage prevented this way.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self)), combat = false),
            additional = Instructions(steps = listOf(counters(Objects.Self, Value.Bound("prevented")))), bind = "prevented")),
    )

    // CR 106.12 (a triggered mana ability: "tap … for mana"), 605.1b, 106.1 (any type that permanent produced); CR 701.20a, 401.4 (the rest on
    // the bottom in a random order)
    @Test
    fun tavrinBondedProdigy() = card(
        name = "Tavrin, Bonded Prodigy",
        cost = "{G}{U}",
        type = "Legendary Creature — Human Druid",
        pt = "2/2",
        text = """
            Whenever you tap a nonland permanent for mana, add one mana of any type that permanent produced.
            {5}{G}{U}: Look at the top five cards of your library. You may put a non-Human creature card from among them onto the battlefield. Put the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Tap(and(nonland, permanentFilter, you), forMana = true)), doing(Effect.AddMana(ManaProduction(ManaKind.SameAsProduced(n(1))), Players.You))),
        activated(manaCost("{5}{G}{U}"),
            doing(Effect.LookAt(objects = Objects.LibraryCards(of = Players.You, count = n(5), fromTop = true), players = Players.You, bind = "looked")),
            Step.Choose(Choice.Objects(filter = and(not(sub("Human")), creature), min = n(0), max = n(1), from = Objects.Bound("looked")), bind = "chosen", chooser = Players.You),
            doing(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Battlefield))),
            doing(Effect.Move(Objects.Except(Objects.Bound("looked"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
        ),
    )
}
