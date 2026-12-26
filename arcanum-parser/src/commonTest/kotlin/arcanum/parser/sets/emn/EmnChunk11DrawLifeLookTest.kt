package arcanum.parser.sets.emn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Eldritch Moon chunk 11: destroying, drawing, gaining and losing life, granted keywords, looks at the top of the library, casting from exile. */
class EmnChunk11DrawLifeLookTest {
    private val human = sub("Human")
    private val vampire = sub("Vampire")
    private val zombie = sub("Zombie")
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)

    /** Looks at the top [count] cards ([seen]), chooses up to [max] of [filter] among them ([taken]), does [then]; the rest go on the bottom. */
    private fun lookAndTake(count: Int, filter: ObjectFilter, max: Int, vararg then: Step, randomOrder: Boolean, seen: String, taken: String): Array<Step> = arrayOf(
        doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(count), fromTop = true), Players.You, bind = seen)),
        Step.Choose(Choice.Objects(filter, n(0), n(max), from = Objects.Bound(seen)), bind = taken, chooser = Players.You),
        *then,
        doing(Effect.Move(Objects.Except(Objects.Bound(seen), Objects.Bound(taken)),
            Destination(Zone.Library, libraryPosition = -1, randomOrder = randomOrder))),
    )

    // CR 603.7c (the chosen creatures), 611.2c and 502.3 ("their controller's next untap step"), 114.1, 118.9
    @Test
    fun selwynMoonlitScholar() = card(
        name = "Selwyn, Moonlit Scholar",
        cost = "{1}{G}{W}{U}",
        type = "Legendary Planeswalker — Selwyn",
        loyalty = "4",
        text = """
            [+1]: Choose up to two target creatures. Until your next turn, whenever either of those creatures deals combat damage, you draw a card.
            [−2]: Tap up to two target nonland permanents. They don't untap during their controller's next untap step.
            [−7]: Draw three cards. You get an emblem with "You may cast spells from your hand without paying their mana costs."
        """,
    ) parsesTo abilities(
        loyalty(1, doing(Effect.CreateDelayedTrigger(
            Trigger.On(EventPattern.Damage(ObjectFilter.Is(target("creatures")), RecipientFilter(), combat = true, per = DamageOccurrence.Source)),
            Instructions(steps = listOf(draw(1))), duration = Duration.UntilYourNextTurn, repeats = true)),
            targets = listOf(slot("creatures", creature, min = 0, max = 2))),
        loyalty(-2, tapIt(target("permanents")), doesntUntapNext(target("permanents")),
            targets = listOf(slot("permanents", and(nonland, permanentFilter), min = 0, max = 2))),
        loyalty(-7, draw(3), doing(Effect.CreateEmblem(listOf(static(
            Mechanic.MayPlay(Zone.Hand, PlayKind.Cast, withoutPaying = true, holder = PlayerFilter.You),
            affects = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))))), Players.You))),
    )

    // CR 608.2h: the destroyed creature's controller as it last existed
    @Test
    fun foregoneDemise() = card(
        name = "Foregone Demise",
        cost = "{5}{B}",
        type = "Sorcery",
        text = "Destroy target creature. Its controller loses 2 life and you gain 2 life.",
    ) parsesTo abilities(
        spell(destroy(target("creature")), loseLife(2, Players.ControllerOf(target("creature"))), gainLife(2), targets = listOf(slot("creature", creature))),
    )

    // CR 603.2, 202.3
    @Test
    fun callOfTheUnmade() = card(
        name = "Call of the Unmade",
        cost = "{2}{G}{G}",
        type = "Enchantment",
        text = "Whenever you cast an Eldrazi creature spell with mana value 7 or greater, draw two cards.",
    ) parsesTo abilities(
        triggered(youCast(and(sub("Eldrazi"), creature, manaValue(Comparison.AtLeast, 7))), draw(2)),
    )

    // CR 201.2, 608.2c (the cards are counted after the first draw)
    @Test
    fun stocktakingSeason() = card(
        name = "Stocktaking Season",
        cost = "{1}{U}",
        type = "Sorcery",
        text = "Draw a card, then draw cards equal to the number of cards named Stocktaking Season in your graveyard.",
    ) parsesTo abilities(
        spell(draw(1), doing(Effect.Draw(Players.You, count(inYourGraveyard(ObjectFilter.Named("Stocktaking Season")))))),
    )

    // CR 700.4, 603.10a: any creature you control, itself included ("a creature")
    @Test
    fun hollowboughWatcher() = card(
        name = "Hollowbough Watcher",
        cost = "{4}{G}{G}",
        type = "Creature — Treefolk",
        pt = "6/6",
        text = "Whenever a creature you control with toughness 4 or greater dies, draw a card.",
    ) parsesTo abilities(
        triggered(dies(and(creature, you, ObjectFilter.Toughness(Comparison.AtLeast, n(4)))), draw(1)),
    )

    // CR 702.118, 118.12 (both "you may … If you do" are choices), 701.9a
    @Test
    fun quaysideLurker() = card(
        name = "Quayside Lurker",
        cost = "{1}{U}",
        type = "Creature — Human Horror",
        pt = "1/1",
        text = """
            Skulk (This creature can't be blocked by creatures with greater power.)
            Whenever this creature deals combat damage to a player, you may draw a card. If you do, discard a card.
            Whenever you discard a creature card, you may pay {2}. If you do, create a 3/2 colorless Eldrazi Horror creature token.
        """,
    ) parsesTo abilities(
        Keyword.Skulk,
        triggered(combatDamageToAPlayer,
            Step.Pay(steps = listOf(draw(1)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), discard(1))),
        triggered(on(EventPattern.Discard(players = PlayerFilter.You, cards = creature)),
            Step.Pay(manaCost("{2}"), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), create(eldraziHorror))),
    )

    // CR 701.12g, 702.3
    @Test
    fun oakOfDamnation() = card(
        name = "Oak of Damnation",
        cost = "{3}{B}",
        type = "Creature — Plant",
        pt = "0/13",
        text = """
            Defender
            {T}: Exchange target opponent's life total with this creature's toughness.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(cost(tap), doing(Effect.ExchangeLifeWithStat(Players.Target("opponent"), Objects.Self, NumericProperty.Toughness)),
            targets = listOf(targetOpponent)),
    )

    // CR 702.111, 118.3: the exiled card comes from the activating player's own graveyard (played in the scenarios)
    @Test
    fun gravesownYield() = card(
        name = "Gravesown Yield",
        cost = "{B}",
        type = "Enchantment",
        text = """
            Zombies you control have menace. (They can't be blocked except by two or more creatures.)
            {3}{B}, Exile a creature card from your graveyard: Create a 2/2 black Zombie creature token.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Menace), affects = Objects.Each(and(zombie, you))),
        activated(cost(mana("{3}{B}"), CostPart.Exile(CostObjects.Choose(creature, n(1)), from = Zone.Graveyard)),
            create(creatureToken("Zombie", listOf(Color.Black), 2, 2))),
    )

    // CR 604.2, 702.10
    @Test
    fun redKeepCrusader() = card(
        name = "Red Keep Crusader",
        cost = "{4}{B}",
        type = "Creature — Vampire Knight",
        pt = "4/3",
        text = """
            Lifelink
            This creature has haste as long as you control another Vampire.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        static(has(Keyword.Haste), condition = Condition.Exists(and(another, vampire, you), atLeast = 1)),
    )

    // CR 602.1a: everything before the colon is the cost
    @Test
    fun quietTheMind() = card(
        name = "Quiet the Mind",
        cost = "{1}{W}",
        type = "Enchantment",
        text = "{W}, Discard a card: You gain 3 life.",
    ) parsesTo abilities(
        activated(cost(mana("{W}"), discardACard), gainLife(3)),
    )

    // CR 701.20a, 701.20e, 401.4: looked at by you alone, the chosen Human revealed, the rest in the order you choose
    @Test
    fun dauntlessForerider() = card(
        name = "Dauntless Forerider",
        cost = "{3}{W}",
        type = "Creature — Human Scout",
        pt = "3/4",
        text = "When this creature enters, look at the top four cards of your library. You may reveal a Human card from among them and put it into " +
            "your hand. Put the rest on the bottom of your library in any order.",
    ) parsesTo abilities(
        triggered(entersSelf, *lookAndTake(4, human, 1, doing(Effect.Reveal(Objects.Bound("chosen"))), move(Objects.Bound("chosen"), Zone.Hand),
            randomOrder = false, seen = "seen", taken = "chosen")),
    )

    // CR 110.2a (under your control), 401.4 (a random order)
    @Test
    fun rallyTheOathsworn() = card(
        name = "Rally the Oathsworn",
        cost = "{4}{W}{W}",
        type = "Sorcery",
        text = "Look at the top seven cards of your library. Put up to two planeswalker cards from among them onto the battlefield. Put the rest on the " +
            "bottom of your library in a random order.",
    ) parsesTo abilities(
        spell(*lookAndTake(7, planeswalker, 2, move(Objects.Bound("picked"), Zone.Battlefield), randomOrder = true,
            seen = "looked", taken = "picked")),
    )

    // CR 508.5: the player that creature attacks
    @Test
    fun crusadeOfReprisal() = card(
        name = "Crusade of Reprisal",
        cost = "{3}{W}{B}",
        type = "Enchantment",
        text = "Whenever a creature you control attacks, defending player loses 1 life and you gain 1 life.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(creatureYouControl)), loseLife(1, Players.DefendingPlayerOf(Objects.EventObject(EventRole.Object))), gainLife(1)),
    )

    // CR 602.1a, 119.3: every player, you too
    @Test
    fun chapelPenitent() = card(
        name = "Chapel Penitent",
        cost = "{2}{B}",
        type = "Creature — Human Cleric",
        pt = "2/3",
        text = "{B}, {T}, Discard a card: Each player loses 2 life.",
    ) parsesTo abilities(
        activated(cost(mana("{B}"), tap, discardACard), loseLife(2, Players.Each(PlayerFilter.Any))),
    )

    // CR 113.6f, 603.2 (becoming the target), 109.5
    @Test
    fun undyingAffliction() = card(
        name = "Undying Affliction",
        cost = "{3}",
        type = "Creature — Eldrazi Horror",
        pt = "3/3",
        text = """
            You may cast this card from exile.
            When this creature becomes the target of a spell or ability an opponent controls, exile this creature.
        """,
    ) parsesTo abilities(
        static(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, holder = PlayerFilter.You)),
        triggered(on(EventPattern.BecomesTarget(ObjectFilter.Is(Objects.Self), by = opponents)), move(Objects.Self, Zone.Exile)),
    )
}
