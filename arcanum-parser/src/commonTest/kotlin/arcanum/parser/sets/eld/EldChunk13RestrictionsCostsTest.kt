package arcanum.parser.sets.eld

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ELD chunk 13: mana abilities (also restricted), additional costs, "can't attack/block/be blocked" lines, a cast limit, a copy trigger, cost reductions. */
class EldChunk13RestrictionsCostsTest {
    private val anyColor = Step.Do(Effect.AddMana(ManaProduction(anyOneColor(1)), Players.You))
    private val tapForAnyColor = activated(cost(tap), anyColor)
    private val knowledge = CounterKind.Named("knowledge")

    private fun lessIf(amount: String, condition: Condition) =
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse(amount)!!, n(1))), condition = condition)

    // CR 716.2 (Adventure), 106.1b (mana of any color), 605.1a (mana ability)
    @Test
    fun acolyteOfThorns() = cardFaces(Layout.Adventure,
        card(name = "Thornroot Acolyte", cost = "{2}{G}", type = "Creature — Elf Druid", pt = "2/3", text = "{T}: Add one mana of any color.",
        ) to abilities(tapForAnyColor),
        card(name = "Briar Ritual", cost = "{G}", type = "Sorcery — Adventure",
            text = "Add one mana of any color. (Then exile this card. You may cast the creature later from exile.)",
        ) to abilities(spell(anyColor)),
    )

    // CR 605.1a (two abilities), 602.5a (both need the artifact untapped), 701.26a (tap)
    @Test
    fun spinningWheel() = card(
        name = "Weaving Loom",
        cost = "{3}",
        type = "Artifact",
        text = """
            {T}: Add one mana of any color.
            {5}, {T}: Tap target creature.
        """,
    ) parsesTo abilities(
        tapForAnyColor,
        activated(cost(mana("{5}"), tap), tapIt(target("creature")), targets = listOf(slot("creature", creature))),
    )

    // CR 106.12 (spending mana only on certain spells), 205.3m (Knight), 301 (Equipment)
    @Test
    fun tournamentGrounds() = card(
        name = "Jousting Field",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {T}: Add {R}, {W}, or {B}. Spend this mana only to cast a Knight or Equipment spell.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1), listOf(Color.Red, Color.White, Color.Black).map { ColorRef.Literal(it) }),
            restriction = and(spellFilter, or(sub("Knight"), equipment))), Players.You))),
    )

    // CR 118.8 (additional cost), 701.21 (sacrifice), 608.2h (the sacrificed creature's last known power)
    @Test
    fun hurlSpell() = card(
        name = "Heave Ho",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Heave Ho deals damage equal to the sacrificed creature's power to any target.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature, preBind = "sacrificed")))),
        spell(damage(power(Objects.Bound("sacrificed")), toAny), targets = listOf(anyTarget)),
    )

    // CR 118.8 (additional cost), 701.9a (discard), 121.1
    @Test
    fun discardForCards() = card(
        name = "Gamble of Chances",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, discard a card.
            Draw two cards.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(discardACard))),
        spell(draw(2)),
    )

    // CR 716.2 (Adventure), 509.1b (can block only), 702.9 (flying), 702.8 (flash)
    @Test
    fun faerieThief() = cardFaces(Layout.Adventure,
        card(name = "Glimmer Thief", cost = "{1}{U}{U}", type = "Creature — Faerie Rogue", pt = "3/1", text = """
            Flash
            Flying
            This creature can block only creatures with flying.
        """) to abilities(
            Keyword.Flash,
            Keyword.Flying,
            static(Mechanic.CanBlockOnly(and(creature, ObjectFilter.HasKeyword(Keyword.Flying)))),
        ),
        card(name = "Snatch Away", cost = "{1}{U}", type = "Instant — Adventure",
            text = "Return target nonland permanent an opponent controls to its owner's hand. (Then exile this card. You may cast the creature later from exile.)",
        ) to abilities(
            spell(move(target("permanent"), Zone.Hand), targets = listOf(slot("permanent", and(nonland, permanentFilter, opponents)))),
        ),
    )

    // CR 716.2 (Adventure), 508.1c (can't attack unless), 111.1 (token)
    @Test
    fun beastWithHeart() = cardFaces(Layout.Adventure,
        card(name = "Tender Brute", cost = "{2}{G}", type = "Creature — Beast Noble", pt = "5/5",
            text = "This creature can't attack unless you control a 1/1 creature.",
        ) to abilities(
            static(Mechanic.CantAttack(), condition = Condition.Not(Condition.Exists(
                and(creature, ObjectFilter.Power(Comparison.Equal, Value.Fixed(1)), ObjectFilter.Toughness(Comparison.Equal, Value.Fixed(1)), you), atLeast = 1))),
        ),
        card(name = "Open Heart", cost = "{G}", type = "Sorcery — Adventure",
            text = "Create a 1/1 white Human creature token. (Then exile this card. You may cast the creature later from exile.)",
        ) to abilities(spell(create(creatureToken("Human", listOf(Color.White), 1, 1)))),
    )

    // CR 509.1b (can't be blocked by), 702.15 (lifelink)
    @Test
    fun princessLike() = card(
        name = "Cherished Maiden",
        cost = "{W}",
        type = "Creature — Human Noble",
        pt = "1/1",
        text = """
            Lifelink
            This creature can't be blocked by creatures with power 3 or greater.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        static(Mechanic.CantBeBlockedBy(and(creature, power(Comparison.AtLeast, 3)))),
    )

    // CR 509.1b (can't be blocked by), 205.3m (Knight, Wall)
    @Test
    fun smasherOfKnights() = card(
        name = "Wall Breaker",
        cost = "{R/G}{R/G}{R/G}{R/G}",
        type = "Creature — Giant",
        pt = "5/5",
        text = "This creature can't be blocked by Knights or Walls.",
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(or(sub("Knight"), sub("Wall")))),
    )

    // CR 716.2 (Adventure), 506.4 / 509.1 (can't block), 702.9
    @Test
    fun midnightKnight() = cardFaces(Layout.Adventure,
        card(name = "Dusk Knight", cost = "{1}{B}", type = "Creature — Human Knight", pt = "2/2", text = """
            Flying
            This creature can't block.
        """) to abilities(
            Keyword.Flying,
            static(Mechanic.CantBlock(ObjectFilter.Any)),
        ),
        card(name = "Change of Fate", cost = "{1}{B}", type = "Sorcery — Adventure",
            text = "Return target creature card from your graveyard to your hand. (Then exile this card. You may cast the creature later from exile.)",
        ) to abilities(spell(move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(creature))))),
    )

    // CR 716.2 (Adventure), 509.1 (can't block), 611.2c
    @Test
    fun rimrockLike() = cardFaces(Layout.Adventure,
        card(name = "Cliff Knight", cost = "{1}{R}", type = "Creature — Dwarf Knight", pt = "3/1", text = "This creature can't block.",
        ) to abilities(static(Mechanic.CantBlock(ObjectFilter.Any))),
        card(name = "Rock Surge", cost = "{R}", type = "Instant — Adventure",
            text = "Target creature gets +2/+0 until end of turn. (Then exile this card. You may cast the creature later from exile.)",
        ) to abilities(spell(pump(target("creature"), 2, 0), targets = listOf(slot("creature", creature)))),
    )

    // CR 101.2 (a restriction), 117.1, 601.2 (casting): the count is of noncreature spells cast this turn
    @Test
    fun silenceOfSpells() = card(
        name = "Hushing Chant",
        cost = "{W}",
        type = "Enchantment",
        text = "Each player can't cast more than one noncreature spell each turn.",
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.CantCast(noncreatureSpell)), affects = Affected.Players(Players.Each(PlayerFilter.Any)),
            condition = Condition.HappenedThisTurn(EventPattern.Cast(noncreatureSpell, PlayerFilter.Is(Players.Affected)), atLeast = 1, measure = Measure.Events)),
    )

    // CR 707.10 (copy a spell), 716.2 (Adventure spell is an instant or sorcery)
    @Test
    fun cloverOfCopies() = card(
        name = "Four-Leaf Charm",
        cost = "{2}",
        type = "Artifact",
        text = "Whenever you cast an Adventure instant or sorcery spell, copy it. You may choose new targets for the copy.",
    ) parsesTo abilities(
        triggered(youCast(and(or(instant, sorcery), sub("Adventure"))),
            doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), Players.You, newTargets = true))),
    )

    // CR 601.2f (cost reduction by a condition), 404.1 (graveyard), 121.1
    @Test
    fun intoTheTale() = card(
        name = "Down the Rabbit Hole",
        cost = "{5}{U}{U}",
        type = "Instant",
        text = """
            This spell costs {3} less to cast if an opponent has seven or more cards in their graveyard.
            Draw four cards.
        """,
    ) parsesTo abilities(
        lessIf("{3}", Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Where(Condition.Exists(
            and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Tested))), atLeast = 7)))), atLeast = 1)),
        spell(draw(4)),
    )

    // CR 601.2f, 115.1 (targets), 601.2c (a cost reduction depends on the chosen targets), 118.12a
    @Test
    fun disputeOfBlue() = card(
        name = "Mind Quarrel",
        cost = "{2}{U}",
        type = "Instant",
        text = """
            This spell costs {2} less to cast if it targets a blue spell.
            Counter target spell unless its controller pays {3}.
        """,
    ) parsesTo abilities(
        lessIf("{2}", Condition.ObjectMatches(target("spell"), ObjectFilter.OfColor(Color.Blue))),
        spell(Step.Pay(manaCost("{3}"), payer = Players.ControllerOf(target("spell")), bind = "paid"),
            Step.If(Condition.Not(Condition.Did("paid")), then = listOf(doing(Effect.Counter(target("spell"))))),
            targets = listOf(slot("spell", spellFilter))),
    )

    // CR 601.2f, 702.2 (deathtouch), 510.2 / 603.2 (combat damage trigger)
    @Test
    fun oakGuard() = card(
        name = "Greenwood Warden",
        cost = "{3}{G}",
        type = "Creature — Elf Warrior",
        pt = "2/3",
        text = """
            This spell costs {2} less to cast if an opponent controls a green permanent.
            Deathtouch
            Whenever this creature deals combat damage to a player, draw a card.
        """,
    ) parsesTo abilities(
        lessIf("{2}", Condition.Exists(and(ObjectFilter.OfColor(Color.Green), permanentFilter, opponents), atLeast = 1)),
        Keyword.Deathtouch,
        triggered(combatDamageToAPlayer, draw(1)),
    )

    // CR 601.2f (cost reduction per card), 614.1 (put it on the bottom instead), 701.17 / 400.7
    @Test
    fun cauldronOfAges() = card(
        name = "The Pot of Ages",
        cost = "{10}{B}{B}",
        type = "Legendary Artifact",
        text = """
            This spell costs {2} less to cast for each creature card in your graveyard.
            Whenever a creature you control dies, put it on the bottom of its owner's library.
            {2}{B}, {T}, Pay 2 life: Return target creature card from your graveyard to the battlefield. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{2}")!!, count(inYourGraveyard(creature))))),
        triggered(on(EventPattern.ZoneChange(and(creature, you), from = Zone.Battlefield, to = Zone.Graveyard)),
            Step.Do(Effect.Move(Objects.EventObject(EventRole.After), Destination(Zone.Library, libraryPosition = -1)))),
        activated(cost(mana("{2}{B}"), tap, CostPart.PayLife(n(2))),
            move(target("card"), Zone.Battlefield), targets = listOf(slot("card", inYourGraveyard(creature))), rules = asSorcery),
    )

    // CR 601.2f (X is the greatest power), 605.1a, 702.15, 603.6a, 122.1
    @Test
    fun henge() = card(
        name = "The Grand Hall",
        cost = "{7}{G}{G}",
        type = "Legendary Artifact",
        text = """
            This spell costs {X} less to cast, where X is the greatest power among creatures you control.
            {T}: Add {G}{G}. You gain 2 life.
            Whenever a nontoken creature you control enters, put a +1/+1 counter on it and draw a card.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{1}")!!,
            Value.Of(NumericProperty.Power, Objects.Each(creatureYouControl), Combine.Greatest)))),
        activated(cost(tap), add(ManaKind.Fixed(ManaCost.parse("{G}{G}")!!)), gainLife(2)),
        triggered(enters(and(not(token), creature, you)), counters(Objects.EventObject(EventRole.After)), draw(1)),
    )

    // CR 601.2f, 402.2 (no maximum hand size), 122.1, 603.2
    @Test
    fun mirrorOfKnowledge() = card(
        name = "The Looking Glass",
        cost = "{6}{U}{U}{U}",
        type = "Legendary Artifact",
        text = """
            This spell costs {1} less to cast for each instant and sorcery card in your graveyard.
            You have no maximum hand size.
            At the beginning of your upkeep, put a knowledge counter on The Looking Glass, then draw a card for each knowledge counter on The Looking Glass.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{1}")!!, count(inYourGraveyard(or(instant, sorcery)))))),
        playerStatic(Mechanic.NoMaximumHandSize),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), counters(Objects.Self, kind = knowledge),
            doing(Effect.Draw(Players.You, Value.Of(NumericProperty.Counters(knowledge), Objects.Self, Combine.Single)))),
    )
}
