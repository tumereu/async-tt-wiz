package arcanum.parser.sets.m19

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.RecipientFilter
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.api.Choice
import arcanum.parser.cube.abilities
import arcanum.parser.cube.atOnce
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Chunk 10 of M19: damage, destroy, discard and draw. */
class M19Chunk10DamageDestroyDiscardDrawTest {
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val playerOrPlaneswalker = TargetSlot("player or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Any), min = n(1), max = n(1))
    private fun colored(color: Color) = ObjectFilter.OfColor(ColorRef.Literal(color))

    /** "Look at the top five cards of your library. You may reveal a [color] card from among them and put it into your hand. Put the rest on
     * the bottom of your library in a random order." */
    private fun lookFiveForA(filter: ObjectFilter) = arrayOf(
        doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(5), fromTop = true), Players.You, bind = "seen")),
        Step.Choose(Choice.Objects(filter, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
        doing(Effect.Reveal(Objects.Bound("chosen"))),
        move(Objects.Bound("chosen"), Zone.Hand),
        doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
    )

    // CR 107.3 (X), 101.2 (can't be countered), 615.12 (the damage can't be prevented, whatever it is dealt to: the empty recipient filter
    // matches every recipient; audit false alarm)
    @Test
    fun hollowpyreBlast() = card(
        name = "Hollowpyre Blast", cost = "{X}{R}", type = "Sorcery",
        text = """
            Hollowpyre Blast deals X damage to any target.
            If X is 5 or more, this spell can't be countered and the damage can't be prevented.
        """,
    ) parsesTo abilities(
        spell(damage(Value.Announced(name = "X"), toAny), targets = listOf(anyTarget), announced = listOf("X")),
        static(
            Mechanic.CantBeCountered,
            Mechanic.DamageCantBePrevented(EventPattern.Damage(source = ObjectFilter.Is(Objects.Self), to = RecipientFilter())),
            condition = Condition.Compare(Value.CastX(of = Objects.Self), Comparison.AtLeast, n(5)),
        ),
    )

    // CR 602.2 (tap and sacrifice as costs), 608.2h (the sacrificed artifact deals the damage, as it last existed)
    @Test
    fun volatileContraption() = card(
        name = "Volatile Contraption", cost = "{1}", type = "Artifact",
        text = "{3}, {T}, Sacrifice this artifact: It deals 2 damage to any target.",
    ) parsesTo abilities(
        activated(cost(mana("{3}"), tap, sacrificeSelf), damage(2, toAny), targets = listOf(anyTarget)),
    )

    // CR 115.1 (a target player or planeswalker), 120.3
    @Test
    fun cinderMaul() = card(
        name = "Cinder Maul", cost = "{4}{R}", type = "Sorcery",
        text = "Cinder Maul deals 5 damage to target player or planeswalker.",
    ) parsesTo abilities(
        spell(damage(5, Recipients(target = "player or planeswalker")), targets = listOf(playerOrPlaneswalker)),
    )

    // CR 115.1, 120.3: the targeted player and each creature that player controls
    @Test
    fun branchingSpark() = card(
        name = "Branching Spark", cost = "{3}{R}", type = "Instant",
        text = "Branching Spark deals 3 damage to target player and 1 damage to each creature that player controls.",
    ) parsesTo abilities(
        spell(
            atOnce(damage(3, Recipients(players = Players.Target("player"))),
                damage(1, toObjects(Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player")))))))),
            targets = listOf(targetPlayer),
        ),
    )

    // CR 120.3; 701.20a (reveal), 401.4 (a random order)
    @Test
    fun wyrmseersBreath() = card(
        name = "Wyrmseer's Breath", cost = "{3}{R}{R}", type = "Sorcery",
        text = """
            Wyrmseer's Breath deals 3 damage to any target.
            Look at the top five cards of your library. You may reveal a red card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        spell(damage(3, toAny), *lookFiveForA(colored(Color.Red)), targets = listOf(anyTarget)),
    )

    // CR 602.1, 603.2 (activating an ability is an event; a Sarkhan planeswalker's loyalty abilities are no mana abilities, CR 605.1a)
    @Test
    fun emberhideWhelp() = card(
        name = "Emberhide Whelp", cost = "{2}{R}", type = "Creature — Dragon", pt = "2/2",
        text = """
            Flying
            Whenever you activate an ability of a Sarkhan planeswalker, this creature deals 1 damage to any target.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.Activate(and(sub("Sarkhan"), planeswalker, permanentFilter), PlayerFilter.You, manaAbilities = true)),
            damage(1, toAny), targets = listOf(anyTarget)),
    )

    // CR 606.3 (loyalty abilities), 120.3 (each opponent and each creature they control), 701.23a (any number of Dragon creature cards)
    @Test
    fun sarkhanCinderheart() = card(
        name = "Sarkhan, Cinderheart", cost = "{4}{R}{R}", type = "Legendary Planeswalker — Sarkhan", loyalty = "5",
        text = """
            [+2]: Sarkhan deals 1 damage to each opponent and each creature your opponents control.
            [−3]: Sarkhan deals 4 damage to target player or planeswalker.
            [−9]: Search your library for any number of Dragon creature cards, put them onto the battlefield, then shuffle.
        """,
    ) parsesTo abilities(
        loyalty(2, damage(1, Recipients(objects = Objects.Each(creatureOpponentControls), players = Players.Each(PlayerFilter.Opponent)))),
        loyalty(-3, damage(4, Recipients(target = "player or planeswalker")), targets = listOf(playerOrPlaneswalker)),
        loyalty(-9,
            doing(Effect.Search(Players.You, and(sub("Dragon"), creature),
                max = Value.Count(Objects.Each(and(sub("Dragon"), creature, inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You)))),
                zones = listOf(Zone.Library), bind = "found", searcher = Players.You)),
            move(Objects.Bound("found"), Zone.Battlefield),
            shuffle,
        ),
    )

    // CR 120.3; 113.6m (a trigger that works from the graveyard), 118.12 (you may pay; if you do)
    @Test
    fun spatEmber() = card(
        name = "Spat Ember", cost = "{2}{R}", type = "Instant",
        text = """
            Spat Ember deals 4 damage to target creature.
            Whenever a Dragon you control enters, you may pay {R}. If you do, return this card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        spell(damage(4, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
        triggered(enters(and(sub("Dragon"), you)), Step.Pay(cost(mana("{R}")), payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(move(Objects.Self, Zone.Hand))), functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 700.2 (choose one), 701.8 (destroy all)
    @Test
    fun purgingDawn() = card(
        name = "Purging Dawn", cost = "{3}{W}{W}", type = "Sorcery",
        text = """
            Choose one —
            • Destroy all creatures.
            • Destroy all artifacts and enchantments.
        """,
    ) parsesTo abilities(
        modal(
            mode(destroy(Objects.Each(creature))),
            mode(destroy(Objects.Each(or(artifact, enchantment)))),
        ),
    )

    // CR 701.8, 509.1b; 611.2c (no characteristics change: the creatures without flying are judged as the turn goes on)
    @Test
    fun faultlineHeave() = card(
        name = "Faultline Heave", cost = "{3}{R}", type = "Sorcery",
        text = "Destroy target land. Creatures without flying can't block this turn.",
    ) parsesTo abilities(
        spell(destroy(target("land")), untilEndOfTurn(Objects.Each(and(creature, not(kw(Keyword.Flying)))), Mechanic.CantBlock(attackers = ObjectFilter.Any)),
            targets = listOf(slot("land", land))),
    )

    // CR 701.9 (discard), 603.2 (each discarded card is an event), 119.3
    @Test
    fun grimSpecter() = card(
        name = "Grim Specter", cost = "{3}{B}", type = "Creature — Specter", pt = "1/3",
        text = """
            Flying
            When this creature enters, target opponent discards a card.
            Whenever an opponent discards a card, that player loses 2 life.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, discard(1, Players.Target("opponent")), targets = listOf(targetOpponent)),
        triggered(on(EventPattern.Discard(ObjectFilter.Any, PlayerFilter.Opponent)), loseLife(2, Players.EventPlayer)),
    )

    // CR 701.9; 701.20a, 401.4
    @Test
    fun plunderedThoughts() = card(
        name = "Plundered Thoughts", cost = "{3}{B}", type = "Sorcery",
        text = """
            Target opponent discards a card.
            Look at the top five cards of your library. You may reveal a black card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        spell(discard(1, Players.Target("opponent")), *lookFiveForA(colored(Color.Black)), targets = listOf(targetOpponent)),
    )

    // CR 701.9, 121.1
    @Test
    fun mindleechSymbiote() = card(
        name = "Mindleech Symbiote", cost = "{4}{U}{B}", type = "Creature — Nightmare Horror", pt = "3/3",
        text = """
            Flying
            When this creature enters, target opponent discards a card and you draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, discard(1, Players.Target("opponent")), draw(1), targets = listOf(targetOpponent)),
    )

    // CR 603.4 (an intervening "if" clause), 503.1 (upkeep)
    @Test
    fun toweringGrandeur() = card(
        name = "Towering Grandeur", cost = "{2}{G}", type = "Enchantment",
        text = "At the beginning of your upkeep, if you control a creature with power 4 or greater, draw a card.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), draw(1),
            interveningIf = Condition.Exists(and(creature, power(Comparison.AtLeast, 4), you), atLeast = 1)),
    )

    // CR 602.2 (both abilities cost {T}), 701.9
    @Test
    fun scornfulPyromancer() = card(
        name = "Scornful Pyromancer", cost = "{1}{R}", type = "Creature — Human Wizard", pt = "2/2",
        text = """
            {R}, {T}, Discard a card: Draw a card.
            {2}{R}, {T}, Sacrifice this creature: It deals 4 damage to target creature.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{R}"), tap, discardACard), draw(1)),
        activated(cost(mana("{2}{R}"), tap, sacrificeSelf), damage(4, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
    )

    // CR 121.1, 119.3; 104.2b (you win), 603.4, 201.2 (Demons with different names)
    @Test
    fun infernalCovenant() = card(
        name = "Infernal Covenant", cost = "{3}{B}{B}", type = "Enchantment",
        text = """
            When this enchantment enters, you draw four cards and you lose 4 life.
            At the beginning of your upkeep, if you control four or more Demons with different names, you win the game.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, draw(4), loseLife(4)),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), doing(Effect.WinGame(Players.You)),
            interveningIf = Condition.Compare(Value.CountDiffering(Objects.Each(and(sub("Demon"), you)), SharedQuality.Name), Comparison.AtLeast, n(4))),
    )

    // CR 121.1, 202.3 (mana value); the greatest among them
    @Test
    fun unionWithTheEngine() = card(
        name = "Union with the Engine", cost = "{3}{U}", type = "Sorcery",
        text = "Draw cards equal to the greatest mana value among artifacts you control.",
    ) parsesTo abilities(
        spell(doing(Effect.Draw(Players.You, Value.Of(NumericProperty.ManaValue, Objects.Each(and(artifact, you)), Combine.Greatest)))),
    )

    // CR 606.3; 118.12 (you may discard; if you do), 605.1a (a loyalty ability is no mana ability), 106.6 (restricted mana), 111.1
    @Test
    fun sarkhanAshenWyrmcaller() = card(
        name = "Sarkhan, Ashen Wyrmcaller", cost = "{1}{R}{R}", type = "Legendary Planeswalker — Sarkhan", loyalty = "3",
        text = """
            [+1]: You may discard a card. If you do, draw a card.
            [+1]: Add two mana in any combination of colors. Spend this mana only to cast Dragon spells.
            [−7]: Create four 5/5 red Dragon creature tokens with flying.
        """,
    ) parsesTo abilities(
        loyalty(1, Step.Pay(cost(discardACard), payer = Players.You, bind = "paid"), Step.If(Condition.Did("paid"), then = listOf(draw(1)))),
        loyalty(1, doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(2), combination = true), restriction = and(spellFilter, sub("Dragon"))), Players.You))),
        loyalty(-7, create(creatureToken("Dragon", listOf(Color.Red), 5, 5, listOf(Keyword.Flying)), n(4))),
    )

    // CR 601.2i, 603.2 (casting an enchantment spell)
    @Test
    fun satyrCharmweaver() = card(
        name = "Satyr Charmweaver", cost = "{1}{G}{W}", type = "Creature — Satyr Druid", pt = "2/2",
        text = "Whenever you cast an enchantment spell, draw a card.",
    ) parsesTo abilities(
        triggered(youCast(enchantment), draw(1)),
    )

    // CR 603.4 (an intervening "if" clause on an enters trigger)
    @Test
    fun studentOfConstellations() = card(
        name = "Student of Constellations", cost = "{3}{U}", type = "Creature — Human Artificer", pt = "3/2",
        text = "When this creature enters, if you control an artifact, draw a card.",
    ) parsesTo abilities(
        triggered(entersSelf, draw(1), interveningIf = Condition.Exists(and(artifact, you), atLeast = 1)),
    )

    // CR 508.1, 603.2 (any creature with flying attacking, any player's); 603.5 (may)
    @Test
    fun skyreaderSphinx() = card(
        name = "Skyreader Sphinx", cost = "{5}{U}{U}", type = "Creature — Sphinx", pt = "3/7",
        text = """
            Flying
            Whenever a creature with flying attacks, you may draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.Attack(and(creature, kw(Keyword.Flying)))), Step.May(listOf(draw(1)), Players.You)),
    )
}
