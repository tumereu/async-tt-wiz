package arcanum.parser.sets.jou

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** JOU chunk 05a: Gods (devotion, CR 700.5), inspired (an ability word, CR 207.2c), and single cards' conditions and references. */
class JouChunk05aGodsAndConditionsTest {
    /** "As long as your devotion to [colors] is less than seven, [this] isn't a creature." (CR 700.5a; layer 4, CR 613.1d) */
    private fun notACreatureUnlessDevotion(vararg colors: Color) = static(Mechanic.SetTypes(remove = listOf(CardType.Creature)),
        condition = Condition.Compare(Value.Devotion(colors.toList(), Players.You), Comparison.Less, n(7)))
    /** "Inspired — Whenever this creature becomes untapped, [steps]" (CR 603.2e) */
    private fun inspired(vararg steps: Step, targets: List<TargetSlot> = emptyList()) =
        triggered(on(EventPattern.Untap(ObjectFilter.Is(Objects.Self))), *steps, targets = targets, abilityWord = "Inspired")
    private fun manaValueOf(objects: Objects): Value = Value.Of(NumericProperty.ManaValue, objects, Combine.Single)
    /** [steps] unless [payer] pays [cost] (CR 118.12a) */
    private fun unless(payer: Players, cost: Cost, vararg steps: Step): Array<Step> =
        arrayOf(Step.Pay(cost, payer = payer, bind = "paid"), ifThen(Condition.Not(Condition.Did("paid")), *steps))
    /** "Whenever another creature you own dies" */
    private val anotherYouOwnDies = dies(and(another, creature, ObjectFilter.OwnedBy(PlayerFilter.You)))

    // CR 601.2c, 701.12: "it" is the first target; any one opponent's permanent, a land too
    @Test
    fun latchQuickSwapper() = card(
        name = "Latch-Quick Swapper",
        cost = "{2}{U}",
        type = "Creature — Human Rogue",
        pt = "2/3",
        text = "Inspired — Whenever this creature becomes untapped, you may exchange control of target nonland permanent you control and target permanent an opponent controls that shares a card type with it.",
    ) parsesTo abilities(
        inspired(Step.May(listOf(doing(Effect.ExchangeControl(target("permanent"), target("second permanent")))), Players.You),
            targets = listOf(slot("permanent", and(nonland, permanentFilter, you)),
                slot("second permanent", and(permanentFilter, opponents, ObjectFilter.Shares(SharedQuality.CardType, target("permanent")))))),
    )

    // CR 118.12, 202.3, 608.2h: the discarded card's mana value; any card is found, a land too
    @Test
    fun acolyteOfSwitchedPages() = card(
        name = "Acolyte of Switched Pages",
        cost = "{U}{B}",
        type = "Creature — Human Rogue",
        pt = "1/3",
        text = "Inspired — Whenever this creature becomes untapped, you may discard a nonland card. If you do, search your library for a card with the same mana value as that card, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        inspired(
            Step.Pay(cost(CostPart.Discard(CostObjects.Choose(nonland, count = n(1)), preBind = "discarded")), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"),
                search(and(cardFilter, ObjectFilter.ManaValue(Comparison.Equal, manaValueOf(Objects.Bound("discarded")))), reveal = true),
                move(Objects.Bound("found"), Zone.Hand),
                shuffle)),
    )

    // CR 115.4, 601.2c, 202.3: the target chosen on casting, before the card is known
    @Test
    fun riddleOfEmbers() = card(
        name = "Riddle of Embers",
        cost = "{3}{R}{R}",
        type = "Instant",
        text = "Choose any target. Scry 3, then reveal the top card of your library. Riddle of Embers deals damage equal to that card's mana value to that permanent or player.",
    ) parsesTo abilities(
        spell(scry(3), doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
            damage(manaValueOf(Objects.Bound("revealed")), toAny), targets = listOf(anyTarget)),
    )

    // CR 400.7j, 108.2b, 201.2a, 608.2h: the card in exile is or isn't a God card; its last controller's zones; the shuffle only with the search
    @Test
    fun unmakeTheDivine() {
        val player = Players.ControllerOf(target("enchantment"))
        val theirs = and(ObjectFilter.OwnedBy(PlayerFilter.Is(player)), or(inZone(Zone.Graveyard), inZone(Zone.Hand), inZone(Zone.Library)))
        card(
            name = "Unmake the Divine",
            cost = "{1}{W}",
            type = "Instant",
            text = "Exile target enchantment. If the exiled card is a God card, search its controller's graveyard, hand, and library for any number of cards with the same name as that card and exile them. Then that player shuffles.",
        ) parsesTo abilities(
            spell(move(target("enchantment"), Zone.Exile, postBind = "exiled"),
                ifThen(Condition.ObjectMatches(Objects.Bound("exiled"), and(sub("God"), cardFilter)),
                    doing(Effect.Search(player, ObjectFilter.SameNameAs(Objects.Bound("exiled")), max = count(theirs), zones = listOf(Zone.Graveyard, Zone.Hand, Zone.Library),
                        bind = "found", searcher = Players.You, min = n(0))),
                    move(Objects.Bound("found"), Zone.Exile),
                    doing(Effect.Shuffle(player))),
                targets = listOf(slot("enchantment", enchantment))),
        )
    }

    // CR 402.2, 106.1b, 106.4, 614.1a: colorless is no color
    @Test
    fun thalvornGodOfFarEdges() = card(
        name = "Thalvorn, God of Far Edges",
        cost = "{3}{G}{U}",
        type = "Legendary Enchantment Creature — God",
        pt = "4/7",
        text = """
            Indestructible
            As long as your devotion to green and blue is less than seven, Thalvorn isn't a creature.
            You have no maximum hand size.
            If you would lose unspent mana, that mana becomes colorless instead.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        notACreatureUnlessDevotion(Color.Green, Color.Blue),
        playerStatic(Mechanic.NoMaximumHandSize),
        playerStatic(Mechanic.UnspentManaBecomes(null)),
    )

    // CR 118.12a, 603.3d, 108.3: you own it, whoever controlled it; the target opponent may pay
    @Test
    fun oskarrinGodOfFerries() = card(
        name = "Oskarrin, God of Ferries",
        cost = "{1}{W}{B}",
        type = "Legendary Enchantment Creature — God",
        pt = "5/4",
        text = """
            Indestructible
            As long as your devotion to white and black is less than seven, Oskarrin isn't a creature.
            Whenever another creature you own dies, return it to your hand unless target opponent pays 3 life.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        notACreatureUnlessDevotion(Color.White, Color.Black),
        triggered(anotherYouOwnDies, *unless(Players.Target("opponent"), cost(CostPart.PayLife(n(3))), move(Objects.EventObject(EventRole.After), Zone.Hand)),
            targets = listOf(targetOpponent)),
    )

    // CR 508.1c, 508.5, 303.4b: an enchanted permanent has an Aura attached, whoever controls it
    @Test
    fun shrinebreakerOctopus() {
        val without = PlayerFilter.Where(Condition.Not(Condition.Exists(and(
            or(enchantment, and(permanentFilter, ObjectFilter.Attached(attachments = sub("Aura")))), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Tested))), atLeast = 1)))
        card(
            name = "Shrinebreaker Octopus",
            cost = "{5}{U}",
            type = "Creature — Octopus",
            pt = "5/5",
            text = "This creature can't attack unless defending player controls an enchantment or an enchanted permanent.",
        ) parsesTo abilities(
            static(Mechanic.CantAttack(Recipients(
                objects = Objects.Each(or(and(ObjectFilter.Type(CardType.Planeswalker), ObjectFilter.ControlledBy(without)),
                    and(ObjectFilter.Type(CardType.Battle), ObjectFilter.ProtectedBy(without)))),
                players = Players.Each(without)))),
        )
    }

    // CR 108.3, 111.2: the owner of the exiled card creates the token
    @Test
    fun velassaGodOfVenoms() = card(
        name = "Velassa, God of Venoms",
        cost = "{1}{B}{G}",
        type = "Legendary Enchantment Creature — God",
        pt = "5/5",
        text = """
            Indestructible
            As long as your devotion to black and green is less than seven, Velassa isn't a creature.
            {B}{G}: Exile target creature card from a graveyard. Its owner creates a 1/1 black and green Snake enchantment creature token with deathtouch.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        notACreatureUnlessDevotion(Color.Black, Color.Green),
        activated(cost(mana("{B}{G}")), move(target("card"), Zone.Exile, postBind = "exiled"),
            doing(Effect.CreateToken(creatureToken("Snake", listOf(Color.Black, Color.Green), 1, 1, abilities = listOf(Keyword.Deathtouch),
                types = listOf(CardType.Enchantment, CardType.Creature)), n(1), Players.OwnerOf(target("card")))),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard))))),
    )
}
