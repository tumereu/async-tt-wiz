package arcanum.parser.sets.afr

import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Measure
import arcanum.api.Modification
import arcanum.api.RecipientFilter
import arcanum.api.Trigger
import arcanum.api.Mechanic
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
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
import arcanum.parser.cube.whenThisEnters
import kotlin.test.Test

/**
 * AFR chunk 16: looking at the top of the library, typal and equipped statics, "becomes blocked" and combat damage triggers, a
 * blink at the end step, two Classes (no maximum hand size, a life-gain replacement), enters-tapped, a land that reveals a card as
 * it enters, and two searches for a basic land.
 * The test cards are invented: new names, the real cards' exact oracle text.
 */
class AfrChunk16LooksSearchesAndClassesTest {
    private val dragon = sub("Dragon")
    private val goblin = sub("Goblin")
    private val toBattlefield = Destination(Zone.Battlefield)

    // CR 401.4 (bottom of the library in a random order), 603.2c (one or more), 603.2h (once each turn)
    @Test
    fun keenWhittler() = card(
        name = "Keen Whittler",
        cost = "{1}{W}",
        type = "Creature — Human Artificer",
        pt = "1/1",
        text = """
            When this creature enters, look at the top four cards of your library. You may reveal an artifact card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
            Whenever one or more artifacts you control enter, put a +1/+1 counter on this creature. This ability triggers only once each turn.
        """,
    ) parsesTo abilities(
        whenThisEnters(
            Step.Do(Effect.LookAt(Objects.LibraryCards(Players.You, n(4), fromTop = true), bind = "seen", players = Players.You)),
            Step.Choose(Choice.Objects(artifact, min = n(0), max = n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            Step.Do(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            Step.Do(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")),
                Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
        ),
        triggered(
            Trigger.On(EventPattern.ZoneChange(and(artifact, you), to = Zone.Battlefield), oneOrMore = true),
            counters(Objects.Self),
            perTurn = 1,
        ),
    )

    // CR 205.3m (creature types), 613.4c, 603.4 (intervening if), 608.2d (an optional payment)
    @Test
    fun bonepriestOfVael() = card(
        name = "Bonepriest of Vael",
        cost = "{2}{B}{B}",
        type = "Creature — Tiefling Cleric",
        pt = "2/2",
        text = """
            Skeletons, Vampires, and Zombies you control get +1/+1.
            At the beginning of your end step, if a creature died this turn, you may pay {1}. If you do, create a 1/1 black Skeleton creature token.
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(or(sub("Skeleton"), sub("Vampire"), sub("Zombie")), you))),
        triggered(
            stepBegins(TurnStep.End, PlayerFilter.You),
            Step.Pay(cost(mana("{1}")), payer = Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), create(creatureToken("Skeleton", listOf(Color.Black), 1, 1))),
            interveningIf = Condition.HappenedThisTurn(EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard), atLeast = 1,
                measure = Measure.Events),
        ),
    )

    // CR 301.5 (Equipment attached to a creature), 613.4c; audit (unsure) "attached(f)" direction: Attached.attachments = has such an attachment: false alarm
    @Test
    fun hearthholdChampion() = card(
        name = "Hearthhold Champion",
        cost = "{1}{W}",
        type = "Creature — Dwarf Warrior",
        pt = "3/1",
        text = "As long as this creature is equipped, it gets +0/+2.",
    ) parsesTo abilities(
        static(pt(0, 2), condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.Attached(attachments = equipment))),
    )

    // CR 613.4c, 603.2c (entered this turn), 120.3
    @Test
    fun goblinRaidChief() = card(
        name = "Goblin Raid Chief",
        cost = "{1}{R}{R}",
        type = "Creature — Goblin Rogue",
        pt = "2/3",
        text = """
            Other Goblins you control get +1/+1.
            {R}, {T}: This creature deals damage equal to the number of Goblins that entered the battlefield under your control this turn to any target.
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(another, goblin, you))),
        activated(
            cost(mana("{R}"), tap),
            damage(Value.EventsThisTurn(EventPattern.ZoneChange(and(goblin, you), to = Zone.Battlefield), Measure.Objects), toAny),
            targets = listOf(anyTarget),
        ),
    )

    // CR 509.3d (becomes blocked), 603.2c (one or more), 510.2 (combat damage)
    @Test
    fun mindflayerSavant() = card(
        name = "Mindflayer Savant",
        cost = "{1}{U}{U}",
        type = "Legendary Creature — Horror",
        pt = "3/2",
        text = """
            Whenever a creature you control becomes blocked, you may return it to its owner's hand.
            Whenever one or more creatures you control deal combat damage to a player, draw a card.
        """,
    ) parsesTo abilities(
        triggered(
            on(EventPattern.BecomesBlocked(creatureYouControl, ObjectFilter.Any)),
            Step.May(listOf(move(Objects.EventObject(EventRole.Object), Zone.Hand) as Step.Do), player = Players.You),
        ),
        triggered(
            Trigger.On(listOf(EventPattern.Damage(creatureYouControl, RecipientFilter(players = PlayerFilter.Any), combat = true)), oneOrMore = true,
                batchPerPlayer = true),
            draw(1),
        ),
    )

    // CR 400.7 (a returned card is a new object), 110.2 (its owner's control), 115.1d (up to one target)
    @Test
    fun blinkingRing() = card(
        name = "Blinking Ring",
        cost = "{3}{W}",
        type = "Enchantment",
        text = "At the beginning of your end step, exile up to one target artifact or creature you control, then return that card to the battlefield under its owner's control.",
    ) parsesTo abilities(
        triggered(
            stepBegins(TurnStep.End, PlayerFilter.You),
            move(target("permanent"), Zone.Exile, postBind = "exiled"),
            move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))),
            targets = listOf(slot("permanent", and(or(artifact, creature), you), min = 0)),
        ),
    )

    // CR 402.2 (no maximum hand size), 717.2 (Class levels), 603.2 (draw trigger)
    @Test
    fun savantClass() = card(
        name = "Savant Class",
        cost = "{U}",
        type = "Enchantment — Class",
        text = """
            (Gain the next level as a sorcery to add its ability.)
            You have no maximum hand size.
            {2}{U}: Level 2
            When this Class becomes level 2, draw two cards.
            {4}{U}: Level 3
            Whenever you draw a card, put a +1/+1 counter on target creature you control.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.NoMaximumHandSize),
        classLevel("{2}{U}", 2, triggered(becomesLevel(2), draw(2))),
        classLevel("{4}{U}", 3, triggered(on(EventPattern.Draw(PlayerFilter.You)), counters(target("creature")),
            targets = listOf(slot("creature", creatureYouControl)))),
    )

    // CR 614.1 (replacement), 119.1; audit (incorrect): "that creature's toughness" is the returned creature card, not the Class
    // (the event's object); the returned card is a new object (CR 400.7), read as the permanent the move bound
    @Test
    fun healerClass() = card(
        name = "Healer Class",
        cost = "{W}",
        type = "Enchantment — Class",
        text = """
            (Gain the next level as a sorcery to add its ability.)
            If you would gain life, you gain that much life plus 1 instead.
            {3}{W}: Level 2
            Whenever you gain life, put a +1/+1 counter on target creature you control.
            {4}{W}: Level 3
            When this Class becomes level 3, return target creature card from your graveyard to the battlefield. You gain life equal to that creature's toughness.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.GainLife(PlayerFilter.You), modify = listOf(Modification.AddAmount(n(1))))),
        classLevel("{3}{W}", 2, triggered(on(EventPattern.GainLife(PlayerFilter.You)), counters(target("creature")),
            targets = listOf(slot("creature", creatureYouControl)))),
        classLevel("{4}{W}", 3, triggered(
            becomesLevel(3),
            move(target("card"), Zone.Battlefield, postBind = "moved-card"),
            Step.Do(Effect.GainLife(Players.You, toughness(Objects.Bound("moved-card")))),
            targets = listOf(slot("card", inYourGraveyard(creature))),
        )),
    )

    // CR 614.12 (enters tapped), 309.7 (completing a dungeon), 113.6m (works from the graveyard)
    @Test
    fun tombCrawler() = card(
        name = "Tomb Crawler",
        cost = "{B}",
        type = "Creature — Zombie",
        pt = "2/1",
        text = """
            This creature enters tapped.
            Whenever you complete a dungeon, you may return this card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(on(EventPattern.CompletesDungeon(PlayerFilter.You)), Step.May(listOf(Step.Do(Effect.Move(Objects.Self, Destination(Zone.Hand)))), player = Players.You),
            functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 614.12 (as enters), 701.16 (reveal), 205.3m, 106.1
    @Test
    fun hoardShrine() = card(
        name = "Hoard Shrine",
        cost = null,
        type = "Land",
        text = """
            As this land enters, you may reveal a Dragon card from your hand. This land enters tapped unless you revealed a Dragon card this way or you control a Dragon.
            As this land enters, choose a color.
            {T}: Add one mana of the chosen color.
        """,
    ) parsesTo abilities(
        asEnters(
            Step.Choose(Choice.Objects(and(dragon, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), min = n(0), max = n(1)), bind = "revealed",
                chooser = Players.You),
            Step.Do(Effect.Reveal(Objects.Bound("revealed"))),
            ifThen(Condition.Not(Condition.Or(listOf(Condition.NonEmpty("revealed"), Condition.Exists(and(dragon, you), atLeast = 1)))),
                Step.Modify(Modification.EntersTapped)),
        ),
        asEnters(Step.Choose(Choice.Color(), bind = "color", chooser = Players.You, remember = true)),
        activated(
            cost(tap),
            doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1), listOf(arcanum.api.ColorRef.Remembered("color")))), Players.You)),
        ),
    )

    // CR 701.23 (search), 701.24 (shuffle), 603.4 (intervening if)
    @Test
    fun faithfulMastiff() = card(
        name = "Faithful Mastiff",
        cost = "{1}{W}",
        type = "Creature — Dog",
        pt = "3/1",
        text = """
            Vigilance
            When this creature enters, if an opponent controls more lands than you, search your library for a basic Plains card, put it onto the battlefield tapped, then shuffle.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        whenThisEnters(
            search(basicLandOf("Plains")),
            move(Objects.Bound("found"), Zone.Battlefield, tapped = true),
            shuffle,
            interveningIf = Condition.PlayerExists(
                PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Where(Condition.Compare(
                    Value.Count(Objects.Each(and(land, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Tested))))), Comparison.Greater,
                    count(and(land, you)))))),
                atLeast = 1,
            ),
        ),
    )

    // CR 701.23, 701.24, 602.2 (sacrifice as a cost)
    @Test
    fun groveSprite() = card(
        name = "Grove Sprite",
        cost = "{G}",
        type = "Creature — Dryad",
        pt = "1/1",
        text = "{2}, Sacrifice this creature: Search your library for a basic Forest card, put it onto the battlefield tapped, then shuffle.",
    ) parsesTo abilities(
        activated(
            cost(mana("{2}"), sacrificeSelf),
            search(basicLandOf("Forest")),
            move(Objects.Bound("found"), Zone.Battlefield, tapped = true),
            shuffle,
        ),
    )

    private fun asEnters(vararg steps: Step) = static(
        Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.AsEnters(steps.toList()))),
    )

    private fun basicLandOf(type: String): ObjectFilter = ObjectFilter.And(listOf(ObjectFilter.Super(arcanum.api.Supertype.Basic), sub(type)))
}
