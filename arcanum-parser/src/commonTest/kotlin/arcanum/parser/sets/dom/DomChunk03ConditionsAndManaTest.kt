package arcanum.parser.sets.dom

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.CountersToPut
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Dominaria chunk 03: fights (CR 701.14), coins that only come up heads or tails (CR 705.2), a player who can't discard (CR 701.9a), a creature
 * that returns from exile with egg counters (CR 614.1a, 113.6), a Saga's damage replacement for the turn (CR 614.1a), a repeated process (CR
 * 608.2c), land types and land creatures (CR 205.1b, 305.6), loyalty abilities twice (CR 606.3) and mana counted from permanents (CR 106.1).
 */
class DomChunk03ConditionsAndManaTest {
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val egg = CounterKind.Named("egg")
    private val anyColorMana = activated(cost(tap), add(ManaKind.Choose(n(1))))

    // CR 608.2c: "if it's legendary" is the first target, judged as the spell resolves; CR 701.14a: then it fights the second target
    @Test
    fun ancientAnimus() = card(
        name = "Primeval Vendetta",
        cost = "{1}{G}",
        type = "Instant",
        text = "Put a +1/+1 counter on target creature you control if it's legendary. Then it fights target creature an opponent controls. (Each deals damage equal to its power to the other.)",
    ) parsesTo abilities(
        spell(
            ifThen(Condition.ObjectMatches(target("creature"), legendary), counters(target("creature"))),
            doing(Effect.Fight(target("creature"), target("second creature"))),
            targets = listOf(slot("creature", creatureYouControl), slot("second creature", creatureOpponentControls)),
        ),
    )

    // CR 702.33d, 603.4: "if it was kicked" is an intervening if; CR 115.1, 701.14a: "another target creature" is any creature but this one
    @Test
    fun territorialAllosaurus() = card(
        name = "Ridgeback Tyrannodon",
        cost = "{2}{G}{G}",
        type = "Creature — Dinosaur",
        pt = "5/5",
        text = """
            Kicker {2}{G} (You may pay an additional {2}{G} as you cast this spell.)
            When this creature enters, if it was kicked, it fights another target creature.
        """,
    ) parsesTo abilities(
        kicker("{2}{G}"),
        triggered(
            entersSelf,
            doing(Effect.Fight(Objects.Self, target("creature"))),
            targets = listOf(slot("creature", and(another, creature))),
            interveningIf = kicked,
        ),
    )

    // CR 705.2: both coins flipped by one instruction care only about heads or tails, so nobody wins or loses them
    @Test
    fun twoHeadedGiant() = card(
        name = "Twin-Skulled Ogre",
        cost = "{2}{R}{R}",
        type = "Creature — Giant Warrior",
        pt = "4/4",
        text = "Whenever this creature attacks, flip two coins. If both coins come up heads, this creature gains double strike until end of turn. If both coins come up tails, this creature gains menace until end of turn.",
    ) parsesTo abilities(
        triggered(
            attacksSelf,
            doing(Effect.FlipCoin(Players.You, bind = "flips", count = n(2), called = false)),
            ifThen(Condition.Compare(Value.FlipsWon("flips"), Comparison.Equal, n(2)), gains(Objects.Self, Keyword.DoubleStrike)),
            ifThen(Condition.Compare(Value.FlipsLost("flips"), Comparison.Equal, n(2)), gains(Objects.Self, Keyword.Menace)),
        ),
    )

    // CR 510.1, 603.2: the player dealt combat damage discards; CR 701.9a, 609.3: with no card in hand they discard nothing, so they "can't"
    @Test
    fun urgorosTheEmptyOne() = card(
        name = "Vorthas, the Hollow Wing",
        cost = "{4}{B}{B}",
        type = "Legendary Creature — Specter",
        pt = "4/3",
        text = """
            Flying
            Whenever Vorthas deals combat damage to a player, that player discards a card at random. If the player can't, you draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(
            combatDamageToAPlayer,
            doing(Effect.Discard(Players.EventPlayer, n(1), ObjectFilter.Any, random = true, postBind = "discarded")),
            ifThen(Condition.Not(Condition.NonEmpty("discarded")), draw(1)),
        ),
    )

    // CR 700.4, 614.1a: dying replaced by exile, the counters put on the card as it enters exile (CR 122.6); CR 113.6, 603.4: the upkeep
    // ability works in exile, its intervening if about this card there; CR 400.7: it returns as a new object
    @Test
    fun darigaazReincarnated() = card(
        name = "Ashgaroth Reborn",
        cost = "{4}{B}{R}{G}",
        type = "Legendary Creature — Dragon",
        pt = "7/7",
        text = """
            Flying, trample, haste
            If Ashgaroth would die, instead exile it with three egg counters on it.
            At the beginning of your upkeep, if this card is exiled with an egg counter on it, remove an egg counter from it. Then if this card has no egg counters on it, return it to the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Trample,
        Keyword.Haste,
        static(Mechanic.Replacement(
            EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard),
            modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile, counters = listOf(CountersToPut(egg, n(3)))))),
        )),
        triggered(
            stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            doing(Effect.RemoveCounters(Objects.Self, egg, n(1))),
            ifThen(Condition.Not(Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(egg, atLeast = 1))), move(Objects.Self, Zone.Battlefield)),
            interveningIf = Condition.ObjectMatches(Objects.Self, and(inZone(Zone.Exile), ObjectFilter.HasCounter(egg, atLeast = 1))),
            functionsIn = listOf(Zone.Exile),
        ),
    )

    // CR 715.2a: chapter abilities; CR 614.1a, 611.2a: chapter III makes a replacement for the rest of the turn, for a red source (a spell or a
    // permanent, CR 609.7) its controller controls dealing damage to anything (CR 120.1)
    @Test
    fun theFlameOfKeld() = card(
        name = "The Ember of Tolvar",
        cost = "{1}{R}",
        type = "Enchantment — Saga",
        text = """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
            I — Discard your hand.
            II — Draw two cards.
            III — If a red source you control would deal damage to a permanent or player this turn, it deals that much damage plus 2 to that permanent or player instead.
        """,
    ) parsesTo abilities(
        chapter(1, doing(Effect.Discard(Players.You, n(1), ObjectFilter.Any, objects = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))))),
        chapter(2, draw(2)),
        chapter(3, doing(Effect.ApplyMechanics(
            listOf(Mechanic.Replacement(
                EventPattern.Damage(and(ObjectFilter.OfColor(ColorRef.Literal(Color.Red)), you), RecipientFilter()),
                modify = listOf(Modification.AddAmount(n(2))),
            )),
            null,
            Duration.EndOfTurn,
        ))),
    )

    // CR 509.1h: the creatures blocking it; CR 613.4c: -2/-0 while two or more do
    @Test
    fun rampagingCyclops() = card(
        name = "Bellowing Cyclops",
        cost = "{3}{R}",
        type = "Creature — Cyclops",
        pt = "4/4",
        text = "This creature gets -2/-0 as long as two or more creatures are blocking it.",
    ) parsesTo abilities(
        static(pt(-2, 0), condition = Condition.Exists(and(creature, ObjectFilter.Blocking(Objects.Self)), atLeast = 2)),
    )

    // CR 608.2c: "repeat this process" while the card put into your hand has mana value 4 or greater (none found: the process ends); CR 120.1:
    // then one damage event, 1 for each card put into your hand this way
    @Test
    fun demonlordBelzenlok() = card(
        name = "Archfiend Morzhul",
        cost = "{4}{B}{B}",
        type = "Legendary Creature — Elder Demon",
        pt = "6/6",
        text = """
            Flying, trample
            When Archfiend Morzhul enters, exile cards from the top of your library until you exile a nonland card, then put that card into your hand. If the card's mana value is 4 or greater, repeat this process. Archfiend Morzhul deals 1 damage to you for each card put into your hand this way.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Trample,
        triggered(
            entersSelf,
            Step.RepeatWhile(
                listOf(
                    doing(Effect.RevealUntil(nonland, Players.You, n(1), reveal = false, into = Zone.Exile, foundBind = "found", restBind = "rest")),
                    move(Objects.Bound("found"), Zone.Hand, postBind = "put"),
                    Step.Bind(Objects.Union(listOf(Objects.Bound("put into hand"), Objects.Where(Objects.Bound("put"), ObjectFilter.InZone(Zone.Hand)))), "put into hand"),
                ),
                Condition.ObjectMatches(Objects.Bound("put"), manaValue(Comparison.AtLeast, 4)),
            ),
            damage(Value.Count(Objects.Bound("put into hand")), Recipients(players = Players.You)),
        ),
    )

    // CR 205.1b, 305.6: "in addition to its other types": the land keeps its types and abilities and gains the chosen type's mana ability
    @Test
    fun navigatorsCompass() = card(
        name = "Wayfinder's Sextant",
        cost = "{1}",
        type = "Artifact",
        text = """
            When this artifact enters, you gain 3 life.
            {T}: Until end of turn, target land you control becomes the basic land type of your choice in addition to its other types.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, gainLife(3)),
        activated(
            cost(tap),
            Step.Choose(Choice.BasicLandType, bind = "type", chooser = Players.You),
            untilEndOfTurn(target("land"), Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Chosen("type")))),
            targets = listOf(slot("land", and(land, you))),
        ),
    )

    // CR 205.1b: "They're still lands" keeps their types; CR 611.2c: the lands you control as it resolves; CR 611.2b: until your next turn
    @Test
    fun sylvanAwakening() = card(
        name = "Grovewake Rousing",
        cost = "{2}{G}",
        type = "Sorcery",
        text = "Until your next turn, all lands you control become 2/2 Elemental creatures with reach, indestructible, and haste. They're still lands.",
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(
            listOf(
                Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elemental")))),
                Mechanic.SetPowerToughness(n(2), n(2)),
                Mechanic.GainAbilities(listOf(Keyword.Reach, Keyword.Indestructible, Keyword.Haste)),
            ),
            Affected.Objects(Objects.Each(and(land, you))),
            Duration.UntilYourNextTurn,
        ))),
    )

    // CR 715.2b: one ability for chapters I and II; CR 611.2c, 611.2b: the creatures you control as it resolves have the mana ability until your
    // next turn; III: the counters, then those creatures gain keywords until end of turn
    @Test
    fun songOfFreyalise() = card(
        name = "Chant of the Elderwood",
        cost = "{1}{G}",
        type = "Enchantment — Saga",
        text = """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
            I, II — Until your next turn, creatures you control gain "{T}: Add one mana of any color."
            III — Put a +1/+1 counter on each creature you control. Those creatures gain vigilance, trample, and indestructible until end of turn.
        """,
    ) parsesTo abilities(
        chapters(listOf(1, 2), doing(Effect.ApplyMechanics(listOf(Mechanic.GainAbilities(listOf(anyColorMana))),
            Affected.Objects(Objects.Each(creatureYouControl)), Duration.UntilYourNextTurn))),
        chapter(3, counters(Objects.Each(creatureYouControl)), gains(Objects.Each(creatureYouControl), Keyword.Vigilance, Keyword.Trample, Keyword.Indestructible)),
    )

    // CR 400.7, 603.7: the exiled permanent returns as a new object at the next end step under its owner's control; CR 606.3, 611.3a: each
    // planeswalker you control may use loyalty abilities twice each turn
    @Test
    fun oathOfTeferi() = card(
        name = "Vow of the Chronomancer",
        cost = "{3}{W}{U}",
        type = "Legendary Enchantment",
        text = """
            When Vow of the Chronomancer enters, exile another target permanent you control. Return it to the battlefield under its owner's control at the beginning of the next end step.
            You may activate the loyalty abilities of planeswalkers you control twice each turn rather than only once.
        """,
    ) parsesTo abilities(
        triggered(
            entersSelf,
            move(target("permanent"), Zone.Exile, postBind = "exiled"),
            doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any), Instructions(steps = listOf(
                move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))))))),
            targets = listOf(slot("permanent", and(another, permanentFilter, you))),
        ),
        static(Mechanic.LoyaltyActivationsPerTurn(2), affects = Objects.Each(and(planeswalker, you))),
    )

    // CR 603.2c: one trigger for all the creatures attacking, "that much" is how many; CR 106.1b: any mix of red and green; CR 106.4: kept until
    // end of turn
    @Test
    fun grandWarlordRadha() = card(
        name = "Grand Raider Mirelda",
        cost = "{2}{R}{G}",
        type = "Legendary Creature — Elf Warrior",
        pt = "3/4",
        text = """
            Haste
            Whenever one or more creatures you control attack, add that much mana in any combination of {R} and/or {G}. Until end of turn, you don't lose this mana as steps and phases end.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(
            Trigger.On(EventPattern.Attack(creatureYouControl), oneOrMore = true),
            doing(Effect.AddMana(ManaProduction(ManaKind.Choose(Value.EventAmount, colors = listOf(ColorRef.Literal(Color.Red), ColorRef.Literal(Color.Green)),
                combination = true), keptUntil = Duration.EndOfTurn), Players.You)),
        ),
    )

    // CR 205.4e: "legendary" describes both types of the list; CR 106.7: no such permanent, no colour to choose and no mana
    @Test
    fun moxAmber() = card(
        name = "Mox Ochre",
        cost = "{0}",
        type = "Legendary Artifact",
        text = "{T}: Add one mana of any color among legendary creatures and planeswalkers you control.",
    ) parsesTo abilities(
        activated(cost(tap), add(ManaKind.Choose(n(1), colors = listOf(ColorRef.Of(Objects.Each(and(or(creature, planeswalker), legendary, you))))))),
    )

    // CR 201.2: "named [this card's name]" counts every artifact you control with that name, this one included
    @Test
    fun powerstoneShard() = card(
        name = "Thranstone Splinter",
        cost = "{3}",
        type = "Artifact",
        text = "{T}: Add {C} for each artifact you control named Thranstone Splinter.",
    ) parsesTo abilities(
        activated(cost(tap), add(ManaKind.Fixed(ManaCost.parse("{C}")!!, times = count(and(artifact, you, ObjectFilter.Named("Thranstone Splinter")))))),
    )
}
