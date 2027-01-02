package arcanum.parser.sets.m12

import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.DamageOccurrence
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whenThisEnters
import kotlin.test.Test

/** M12 chunk 04b: a graveyard and/or library search put onto the battlefield attached to a target, a combat phase skipped, spells that blue or black
 * spells can't counter, X paid with one colour of mana only, a creature that stays tapped through your next untap step, and a graveyard trigger on combat
 * damage dealt to you or a planeswalker you control. Elixir of Immortality and Chandra's Phoenix are tested in M14 (M14Chunk03bUnreadTest). */
class M12Chunk04bUnreadTest {
    // CR 701.23a (one search of the chosen zones), 701.3a, 303.4f: attached to the target of the ability; 701.24a: a shuffle only of a searched library
    @Test
    fun arachnusSpinner() = card(
        name = "Loomweb Matron",
        cost = "{5}{G}",
        type = "Creature — Spider",
        pt = "5/7",
        text = """
            Reach
            Tap an untapped Spider you control: Search your graveyard and/or library for a card named Loomweb Snare and put it onto the battlefield attached to target creature. If you search your library this way, shuffle.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        activated(
            cost(CostPart.TapObjects(CostObjects.Choose(sub("Spider"), count = n(1)))),
            doing(Effect.Search(Players.You, ObjectFilter.Named("Loomweb Snare"), max = n(1), zones = listOf(Zone.Graveyard, Zone.Library), bind = "found",
                searcher = Players.You, zonesChosen = true)),
            doing(Effect.Move(Objects.Bound("found"), Destination(Zone.Battlefield, attachedTo = toObjects(target("creature"))))),
            ifThen(Condition.Searched("found", Zone.Library), shuffle),
            targets = listOf(slot("creature", creature)),
        ),
    )

    private fun skipsNextCombat(players: Players): Step =
        doing(Effect.ApplyMechanics(listOf(Mechanic.SkipCombatPhase), Affected.Players(players), Duration.Indefinitely, uses = 1))

    // CR 500.11, 614.10, 614.10a: their next combat phase, whenever it comes: used up by the one it skips
    @Test
    fun stonehornDignitary() = card(
        name = "Basaltgate Envoy",
        cost = "{3}{W}",
        type = "Creature — Rhino Soldier",
        pt = "1/4",
        text = "When this creature enters, target opponent skips their next combat phase.",
    ) parsesTo abilities(
        whenThisEnters(skipsNextCombat(Players.Target("opponent")), targets = listOf(targetOpponent)),
    )

    // CR 614.10a: each opponent their own
    @Test
    fun eachOpponentSkipsTheirNextCombatPhase() = card(
        name = "Hush of Empty Fields",
        cost = "{2}{W}{W}",
        type = "Sorcery",
        text = "Each opponent skips their next combat phase.",
    ) parsesTo abilities(
        spell(Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", together = true, steps = listOf(skipsNextCombat(Players.Bound("opponent"))))),
    )

    private val blueOrBlackSpell = and(or(ObjectFilter.OfColor(Color.Blue), ObjectFilter.OfColor(Color.Black)), spellFilter)

    // CR 101.2, 611.2c: rules for the turn, about later spells and creatures too; your own blue and black spells count
    @Test
    fun autumnsVeil() = card(
        name = "Hush of the Understory",
        cost = "{G}",
        type = "Instant",
        text = "Spells you control can't be countered by blue or black spells this turn, and creatures you control can't be the targets of blue or black spells this turn.",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(Objects.Each(and(spellFilter, you)), Mechanic.CantBeCounteredBy(blueOrBlackSpell)),
            untilEndOfTurn(Objects.Each(creatureYouControl), Mechanic.CantBeTargeted(by = blueOrBlackSpell)),
        ),
    )

    // CR 107.3a, 601.2h: how X is paid is a rule of the spell, whatever cost it is cast for
    @Test
    fun consumeSpirit() = card(
        name = "Drink the Ember Soul",
        cost = "{X}{1}{B}",
        type = "Sorcery",
        text = """
            Spend only black mana on X.
            Drink the Ember Soul deals X damage to any target and you gain X life.
        """,
    ) parsesTo abilities(
        static(Mechanic.XPaidWith(listOf(Color.Black))),
        spell(
            damage(Value.Announced(name = "X"), toAny),
            doing(Effect.GainLife(Players.You, Value.Announced(name = "X"))),
            targets = listOf(anyTarget),
            announced = listOf("X"),
        ),
    )

    // CR 502.3, 611.2a: your next untap step, not its controller's
    @Test
    fun arbalestElite() = card(
        name = "Steadfast Arbalester",
        cost = "{2}{W}{W}",
        type = "Creature — Human Archer",
        pt = "2/3",
        text = "{2}{W}, {T}: This creature deals 3 damage to target attacking or blocking creature. This creature doesn't untap during your next untap step.",
    ) parsesTo abilities(
        activated(
            cost(mana("{2}{W}"), tap),
            damage(3, toObjects(target("creature"))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(Objects.Self), Duration.ThroughNextStep(TurnStep.Untap, Players.You))),
            targets = listOf(slot("creature", and(or(attacking, ObjectFilter.HasStatus(Status.Blocking)), creature))),
        ),
    )

    // CR 603.2c: once for you and once for each such planeswalker dealt combat damage at once; 603.4, 113.6b: only from the graveyard
    @Test
    fun vengefulPharaoh() = card(
        name = "Sepulcher Tyrant of Ket",
        cost = "{2}{B}{B}{B}",
        type = "Creature — Zombie",
        pt = "5/4",
        text = """
            Deathtouch (Any amount of damage this deals to a creature is enough to destroy it.)
            Whenever combat damage is dealt to you or a planeswalker you control, if this card is in your graveyard, destroy target attacking creature, then put this card on top of your library.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        triggered(
            on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = and(ObjectFilter.Type(arcanum.api.CardType.Planeswalker), you), players = PlayerFilter.You),
                combat = true, per = DamageOccurrence.Recipient)),
            destroy(target("creature")),
            move(Objects.Self, Zone.Library, position = 0),
            targets = listOf(slot("creature", and(attacking, creature))),
            interveningIf = Condition.ObjectMatches(Objects.Self, inZone(Zone.Graveyard)),
            functionsIn = listOf(Zone.Graveyard),
        ),
    )
}
