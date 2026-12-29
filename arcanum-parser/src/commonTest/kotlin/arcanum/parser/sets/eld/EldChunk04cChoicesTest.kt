package arcanum.parser.sets.eld

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ELD chunk 04c: a number counted in the tested object's controller's graveyard, a card chosen from a revealed hand that its owner discards or
 * exiles, an Adventure card put from exile into a graveyard, control and lost abilities for as long as this creature remains, and a token whose
 * characteristics are picked at random. */
class EldChunk04cChoicesTest {
    private val revealOpponentsHand = doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))),
        bind = "revealed"))

    /** "the number of cards in its controller's graveyard" where "its" is the object tested. */
    private val cardsInItsControllersGraveyard = Value.Count(Objects.Each(and(inZone(Zone.Graveyard),
        ObjectFilter.OwnedBy(PlayerFilter.Is(Players.ControllerOf(Objects.Tested))))))

    // CR 700.2 (choose one), 202.3 (mana value), 404.1 (each player's own graveyard): the number counts the cards in the graveyard of that spell's or
    // that creature's controller, not yours
    @Test
    fun sinkInTheMere() = card(
        name = "Sink in the Mere",
        cost = "{U}{B}",
        type = "Instant",
        text = """
            Choose one —
            • Counter target spell with mana value less than or equal to the number of cards in its controller's graveyard.
            • Destroy target creature with mana value less than or equal to the number of cards in its controller's graveyard.
        """,
    ) parsesTo abilities(
        modal(
            mode(doing(Effect.Counter(target("spell"))),
                targets = listOf(slot("spell", and(spellFilter, ObjectFilter.ManaValue(Comparison.AtMost, cardsInItsControllersGraveyard))))),
            mode(destroy(target("creature")),
                targets = listOf(slot("creature", and(creature, ObjectFilter.ManaValue(Comparison.AtMost, cardsInItsControllersGraveyard))))),
        ),
    )

    // CR 701.20a (reveal), 701.9a (that player discards the card you chose), 716.2a, 404.1: then any one card that has an Adventure, owned by that
    // player, from exile into their graveyard, or none
    @Test
    fun recollectionPilfer() = card(
        name = "Recollection Pilfer",
        cost = "{2}{B}",
        type = "Sorcery",
        text = "Target opponent reveals their hand. You choose a nonland card from it. That player discards that card. You may put a card that has an Adventure that player owns from exile into that player's graveyard.",
    ) parsesTo abilities(
        spell(
            revealOpponentsHand,
            Step.Choose(Choice.Objects(nonland, n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
            doing(Effect.Discard(Players.Target("opponent"), n(1), ObjectFilter.Any, objects = Objects.Bound("chosen"))),
            Step.Choose(Choice.Objects(and(cardFilter, ObjectFilter.HasAdventure, inZone(Zone.Exile), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent")))),
                n(0), n(1)), bind = "put", chooser = Players.You),
            move(Objects.Bound("put"), Zone.Graveyard),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 701.20a; 608.2c: "If you do" is whether you chose a card; that player exiles it, and only if the card exiled is nonblack do you exile a card
    // from your hand (CR 105.2)
    @Test
    fun wraithsWail() = card(
        name = "Wraith's Wail",
        cost = "{B}",
        type = "Sorcery",
        text = "Target opponent reveals their hand. You may choose a nonland card from it. If you do, that player exiles that card. If a nonblack card is exiled this way, exile a card from your hand.",
    ) parsesTo abilities(
        spell(
            revealOpponentsHand,
            Step.Pay(steps = listOf(Step.Choose(Choice.Objects(nonland, n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You)),
                payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"),
                move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
                ifThen(Condition.Compare(Value.Count(Objects.Where(Objects.Bound("exiled"), and(not(ObjectFilter.OfColor(Color.Black)), inZone(Zone.Exile)))),
                    Comparison.AtLeast, n(1)),
                    Step.Choose(Choice.Objects(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.You))), n(1), n(1)), bind = "chosen",
                        chooser = Players.You),
                    move(Objects.Bound("chosen"), Zone.Exile),
                ),
            ),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 611.2b: control, the lost abilities and "can't attack or block" all last only while this creature remains on the battlefield (none at all if
    // it left before the ability resolved); CR 613.1b, 613.1f (layers 2 and 6)
    @Test
    fun scavengingWyrm() = card(
        name = "Scavenging Wyrm",
        cost = "{2}{R}{R}",
        type = "Creature — Dragon",
        pt = "4/3",
        text = """
            Flying
            When this creature enters, choose target Human or artifact an opponent controls. For as long as this creature remains on the battlefield, gain control of that permanent, it loses all abilities, and it can't attack or block.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        run {
            val remains = Duration.AsLongAs(arcanum.api.Condition.ObjectMatches(Objects.Self, arcanum.api.ObjectFilter.InZone(arcanum.api.Zone.Battlefield)))
            val it = Affected.Objects(target("permanent"))
            triggered(entersSelf,
                doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), it, remains)),
                doing(Effect.ApplyMechanics(listOf(Mechanic.LoseAbilities()), it, remains)),
                doing(Effect.ApplyMechanics(listOf(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any)), it, remains)),
                targets = listOf(slot("permanent", and(or(sub("Human"), artifact), opponents))))
        },
    )

    // CR 111.1, 111.4: one of the three tokens, picked at random as the ability resolves (nobody chooses); each is red and white with the line's
    // power, toughness, creature types and abilities
    @Test
    fun banditsRevelry() = card(
        name = "Bandits' Revelry",
        cost = "{1}{R}{W}{W}",
        type = "Enchantment",
        text = """
            At the beginning of your upkeep, choose one at random. Create a red and white creature token with those characteristics.
            • 3/1 Human Warrior with trample and haste.
            • 2/1 Human Cleric with lifelink and haste.
            • 1/2 Human Rogue with haste and "When this token enters, it deals 1 damage to any target."
        """,
    ) parsesTo abilities(
        run {
            val lines = listOf(
                "3/1 Human Warrior with trample and haste.",
                "2/1 Human Cleric with lifelink and haste.",
                "1/2 Human Rogue with haste and \"When this token enters, it deals 1 damage to any target.\"",
            )
            val redWhite = listOf(Color.Red, Color.White)
            val rogueAbility = triggered(entersSelf, damage(1, toAny), targets = listOf(anyTarget))
            triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
                Step.Choose(Choice.Option(lines), bind = "characteristics", chooser = Players.You, atRandom = true),
                ifThen(Condition.Chose("characteristics", lines[0]),
                    create(creatureToken("Human Warrior", redWhite, 3, 1, abilities = listOf(Keyword.Trample, Keyword.Haste)))),
                ifThen(Condition.Chose("characteristics", lines[1]),
                    create(creatureToken("Human Cleric", redWhite, 2, 1, abilities = listOf(Keyword.Lifelink, Keyword.Haste)))),
                ifThen(Condition.Chose("characteristics", lines[2]),
                    create(creatureToken("Human Rogue", redWhite, 1, 2, abilities = listOf(Keyword.Haste, rogueAbility)), bind = "token")),
            )
        },
    )
}
