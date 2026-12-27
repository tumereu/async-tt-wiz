package arcanum.parser.sets.hou

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Hour of Devastation chunk 07: a search of the library and the graveyard for three named cards, one for X creature cards of mana value X with
 * different names and one for a creature card with eternalize or embalm; a trigger on activating either ability; your lands kept tapped through
 * your next untap step after a sweeper, a control change, a life total reset and a token; two groups of "up to two" untap targets; a cast trigger
 * comparing the spell's mana value with this object's counters, its "that much" that mana value; and "whenever you cycle or discard a card". */
class HouChunk07SearchUntapAndTriggersTest {
    /** "Lands you control don't untap during your next untap step.": a rule for that step, so the lands you control as it comes (CR 502.3, 611.2c). */
    private val landsStayTapped = doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(Objects.Each(and(land, you))),
        Duration.ThroughNextStep(TurnStep.Untap, Players.You)))
    private val doom = CounterKind.Named("doom")
    private val charge = CounterKind.Named("charge")
    /** "Whenever you cycle or discard a card": the discard alone, a cycled card discarded to pay its cost (CR 702.29a, 702.29d). */
    private val youDiscard = on(EventPattern.Discard(ObjectFilter.Any, PlayerFilter.You))

    // ---- Searches

    // CR 701.23a (both zones searched), 701.23b (one of each name; one in the public graveyard must be found, from either zone, those only in the
    // library needn't be), 201.2 (a name with a comma is one name), 701.20a (revealed), 701.24a
    @Test
    fun nissasEncouragement() = card(
        name = "Sylwen's Encouragement",
        cost = "{4}{G}",
        type = "Sorcery",
        text = "Search your library and graveyard for a card named Forest, a card named Thornveil Colossus, and a card named Sylwen, Genesis Weaver. Reveal those cards, put them into your hand, then shuffle.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Search(Players.You, or(ObjectFilter.Named("Forest"), ObjectFilter.Named("Thornveil Colossus"), ObjectFilter.Named("Sylwen, Genesis Weaver")),
                max = n(3), reveal = true, zones = listOf(Zone.Library, Zone.Graveyard), differentNames = true, bind = "found", searcher = Players.You)),
            move(Objects.Bound("found"), Zone.Hand),
            shuffle),
    )

    // CR 107.3a (X announced), 202.3 (each found card's mana value X), 701.23a (with different names), 701.23b (a hidden zone: up to X), 701.20a, 701.24a
    @Test
    fun uncageTheMenagerie() = card(
        name = "Unleash the Bestiary",
        cost = "{X}{G}{G}",
        type = "Sorcery",
        text = "Search your library for up to X creature cards with different names that each have mana value X, reveal them, put them into your hand, then shuffle.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Search(Players.You, and(creature, ObjectFilter.ManaValue(Comparison.Equal, Value.Announced("X"))), max = Value.Announced("X"),
                reveal = true, zones = listOf(Zone.Library), differentNames = true, bind = "found", searcher = Players.You)),
            move(Objects.Bound("found"), Zone.Hand),
            shuffle,
            announced = listOf("X")),
    )

    // CR 702.128a, 702.129a (embalm and eternalize: activated abilities of a card in a graveyard), 701.23a; 602.2 + 603.2 (activating such an
    // ability triggers the second ability)
    @Test
    fun vizierOfTheAnointed() = card(
        name = "Archivist of the Anointed",
        cost = "{3}{U}",
        type = "Creature — Human Cleric",
        pt = "2/4",
        text = """
            When this creature enters, you may search your library for a creature card with eternalize or embalm, put that card into your graveyard, then shuffle.
            Whenever you activate an eternalize or embalm ability, draw a card.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(
            search(and(creature, or(kw(Keyword.Eternalize.Kind), kw(Keyword.Embalm.Kind)))),
            move(Objects.Bound("found"), Zone.Graveyard),
            shuffle), player = Players.You)),
        triggered(on(EventPattern.Activate(ObjectFilter.Any, PlayerFilter.You, ability = or(ObjectFilter.AbilityOf(keyword = Keyword.Eternalize.Kind),
            ObjectFilter.AbilityOf(keyword = Keyword.Embalm.Kind)))), draw(1)),
    )

    // ---- Lands kept tapped (CR 502.3, 611.2c)

    // CR 701.8a
    @Test
    fun bontusLastReckoning() = card(
        name = "Ghoulmaw's Last Reckoning",
        cost = "{1}{B}{B}",
        type = "Sorcery",
        text = "Destroy all creatures. Lands you control don't untap during your next untap step.",
    ) parsesTo abilities(
        spell(destroy(Objects.Each(creature)), landsStayTapped),
    )

    // CR 115.1a, 611.2a (control gained for good, layer 2, CR 613.1b)
    @Test
    fun kefnetsLastWord() = card(
        name = "Sphinxlord's Last Word",
        cost = "{2}{U}{U}",
        type = "Sorcery",
        text = "Gain control of target artifact, creature, or enchantment. Lands you control don't untap during your next untap step.",
    ) parsesTo abilities(
        spell(
            doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("permanent")), Duration.Indefinitely)),
            landsStayTapped,
            targets = listOf(slot("permanent", or(artifact, creature, enchantment)))),
    )

    // CR 119.5 (a life total set: life gained or lost), 103.4 (the starting life total)
    @Test
    fun oketrasLastMercy() = card(
        name = "Solaria's Last Mercy",
        cost = "{1}{W}{W}",
        type = "Sorcery",
        text = "Your life total becomes equal to your starting life total. Lands you control don't untap during your next untap step.",
    ) parsesTo abilities(
        spell(doing(Effect.SetLife(Players.You, Value.StartingLife(Players.You))), landsStayTapped),
    )

    // CR 111.1
    @Test
    fun rhonassLastStand() = card(
        name = "Serpentis's Last Stand",
        cost = "{G}{G}",
        type = "Sorcery",
        text = "Create a 5/4 green Snake creature token. Lands you control don't untap during your next untap step.",
    ) parsesTo abilities(
        spell(create(creatureToken("Snake", listOf(Color.Green), 5, 4)), landsStayTapped),
    )

    // ---- Untap two groups

    // CR 115.1c, 115.3 (a slot for each "target", up to two in each; a creature land may be in both), 701.26b; 606.3 (loyalty abilities); the
    // rest of the top ten on the bottom in a random order, its owner not choosing it (CR 401.4 is for an order chosen)
    @Test
    fun nissaGenesisMage() = card(
        name = "Sylwen, Genesis Weaver",
        cost = "{5}{G}{G}",
        type = "Legendary Planeswalker — Nissa",
        loyalty = "5",
        text = """
            [+2]: Untap up to two target creatures and up to two target lands.
            [−3]: Target creature gets +5/+5 until end of turn.
            [−10]: Look at the top ten cards of your library. You may put any number of creature and/or land cards from among them onto the battlefield. Put the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        loyalty(2, untapIt(Objects.Union(listOf(target("creature"), target("land")))),
            targets = listOf(slot("creature", creature, min = 0, max = 2), slot("land", land, min = 0, max = 2))),
        loyalty(-3, pump(target("creature"), 5, 5), targets = listOf(slot("creature", creature))),
        loyalty(-10,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(10), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(or(creature, land), n(0), null, from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
    )

    // ---- Cast and discard triggers

    // CR 614.1c (enters with a counter), 603.2 (the spell's mana value compared with this object's doom counters as it is cast, CR 601.2i; X
    // counted on the Stack, 202.3e), 608.2h + ruling (that much: the number as the ability triggered, the spell's mana value, not the counters as
    // it resolves), 122.1
    @Test
    fun imminentDoom() = card(
        name = "Encroaching Doomsday",
        cost = "{2}{R}",
        type = "Enchantment",
        text = """
            This enchantment enters with a doom counter on it.
            Whenever you cast a spell with mana value equal to the number of doom counters on this enchantment, this enchantment deals that much damage to any target. Then put a doom counter on this enchantment.
        """,
    ) parsesTo abilities(
        entersWith(doom, n(1)),
        triggered(youCast(and(spellFilter, ObjectFilter.ManaValue(Comparison.Equal, Value.Of(NumericProperty.Counters(doom), Objects.Self, Combine.Single)))),
            damage(Value.Of(NumericProperty.ManaValue, Objects.EventObject(EventRole.Object), Combine.Single), toAny),
            counters(Objects.Self, 1, doom),
            targets = listOf(anyTarget)),
    )

    // Chalice of the Void (held out, read by the same rule): CR 614.1c + 107.3m (enters with the X it was cast with), 603.2 (any player's spell
    // whose mana value equals this object's charge counters as it is cast), 701.6a
    @Test
    fun chaliceOfTheVoid() = card(
        name = "Goblet of the Hollow",
        cost = "{X}{X}",
        type = "Artifact",
        text = """
            This artifact enters with X charge counters on it.
            Whenever a player casts a spell with mana value equal to the number of charge counters on this artifact, counter that spell.
        """,
    ) parsesTo abilities(
        entersWith(charge, Value.CastX(of = Objects.Self)),
        triggered(on(EventPattern.Cast(and(spellFilter, ObjectFilter.ManaValue(Comparison.Equal, Value.Of(NumericProperty.Counters(charge), Objects.Self, Combine.Single))),
            PlayerFilter.Any)), doing(Effect.Counter(Objects.EventObject(EventRole.Object)))),
    )

    // CR 702.29a, 702.29d (a cycled card is discarded to pay the cost: one trigger for it), 509.1b
    @Test
    fun cunningSurvivor() = card(
        name = "Wily Survivor",
        cost = "{1}{U}",
        type = "Creature — Human Warrior",
        pt = "1/3",
        text = "Whenever you cycle or discard a card, this creature gets +1/+0 until end of turn and can't be blocked this turn.",
    ) parsesTo abilities(
        triggered(youDiscard, untilEndOfTurn(Objects.Self, pt(1, 0), Mechanic.CantBeBlocked)),
    )

    // CR 702.29a, 702.29d
    @Test
    fun grislySurvivor() = card(
        name = "Gruesome Survivor",
        cost = "{2}{B}",
        type = "Creature — Minotaur Warrior",
        pt = "2/3",
        text = "Whenever you cycle or discard a card, this creature gets +2/+0 until end of turn.",
    ) parsesTo abilities(
        triggered(youDiscard, pump(Objects.Self, 2, 0)),
    )

    // CR 702.29a, 702.29d, 115.1d (the trigger's target: a creature an opponent controls), 702.9a
    @Test
    fun ominousSphinx() = card(
        name = "Foreboding Sphinx",
        cost = "{3}{U}{U}",
        type = "Creature — Sphinx",
        pt = "4/4",
        text = """
            Flying
            Whenever you cycle or discard a card, target creature an opponent controls gets -2/-0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(youDiscard, pump(target("creature"), -2, 0), targets = listOf(slot("creature", creatureOpponentControls))),
    )
}
