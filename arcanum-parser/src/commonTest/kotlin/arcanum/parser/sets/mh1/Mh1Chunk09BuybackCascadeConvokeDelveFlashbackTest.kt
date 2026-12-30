package arcanum.parser.sets.mh1

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** MH1 chunk 09: buyback, cascade, convoke, delve, flashback and retrace. The test cards are invented: new names, the real cards' text. */
class Mh1Chunk09BuybackCascadeConvokeDelveFlashbackTest {
    private val sliver = sub("Sliver")
    private val eachPlayer = Players.Each(PlayerFilter.Any)

    // CR 702.27a (buyback is an additional cost)
    @Test
    fun verdantSurge() = card(
        name = "Verdant Surge", cost = "{G}", type = "Instant",
        text = """
            Buyback {4} (You may pay an additional {4} as you cast this spell. If you do, put this card into your hand as it resolves.)
            Target creature gets +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Buyback(cost(mana("{4}"))),
        spell(pump(target("creature"), 2, 2), targets = listOf(slot("creature", creature))),
    )

    // CR 702.27a
    @Test
    fun hopefulRecruits() = card(
        name = "Hopeful Recruits", cost = "{W}", type = "Instant",
        text = """
            Buyback {3} (You may pay an additional {3} as you cast this spell. If you do, put this card into your hand as it resolves.)
            Create a 1/1 white Soldier creature token.
        """,
    ) parsesTo abilities(
        Keyword.Buyback(cost(mana("{3}"))),
        spell(create(soldier)),
    )

    // CR 702.85a (cascade), 613.1f: a granted keyword applies to spells, and "you cast" restricts them to your own
    @Test
    fun theFirstSlither() = card(
        name = "The First Slither", cost = "{W}{U}{B}{R}{G}", type = "Legendary Creature — Sliver", pt = "7/7",
        text = """
            Cascade (When you cast this spell, exile cards from the top of your library until you exile a nonland card that costs less. You may cast it without paying its mana cost. Put the exiled cards on the bottom in a random order.)
            Sliver spells you cast have cascade.
        """,
    ) parsesTo abilities(
        Keyword.Cascade,
        static(has(Keyword.Cascade), affects = Objects.Each(and(sliver, spellFilter, ObjectFilter.WasCast(by = PlayerFilter.You)))),
    )

    // CR 702.85a, 702.81a (retrace)
    @Test
    fun chaosThroes() = card(
        name = "Chaos Throes", cost = "{3}{R}", type = "Sorcery",
        text = """
            Cascade (When you cast this spell, exile cards from the top of your library until you exile a nonland card that costs less. You may cast it without paying its mana cost. Put the exiled cards on the bottom in a random order.)
            Retrace (You may cast this card from your graveyard by discarding a land card in addition to paying its other costs.)
        """,
    ) parsesTo abilities(Keyword.Cascade, Keyword.Retrace)

    // CR 702.51a (convoke), 702.82 (devour)
    @Test
    fun feasterOfFolly() = card(
        name = "Feaster of Folly", cost = "{4}{B}{B}", type = "Creature — Demon", pt = "3/3",
        text = """
            Convoke (Your creatures can help cast this spell. Each creature you tap while casting this spell pays for {1} or one mana of that creature's color.)
            Flying
            Devour 2 (As this creature enters, you may sacrifice any number of creatures. It enters with twice that many +1/+1 counters on it.)
        """,
    ) parsesTo abilities(Keyword.Convoke, Keyword.Flying, Keyword.Devour(2))

    // CR 601.2f ("You can't spend mana" leaves convoke and delve to pay), 702.51a, 702.66a (delve), 117.9, 604.3 (cast from the graveyard)
    @Test
    fun hogaakRisenNecropolis() = card(
        name = "Hogaak, Risen Necropolis", cost = "{5}{B/G}{B/G}", type = "Legendary Creature — Avatar", pt = "8/8",
        text = """
            You can't spend mana to cast this spell.
            Convoke, delve (Each creature you tap while casting this spell pays for {1} or one mana of that creature's color. Each card you exile from your graveyard pays for {1}.)
            You may cast this card from your graveyard.
            Trample
        """,
    ) parsesTo abilities(
        static(Mechanic.CantSpendMana),
        Keyword.Convoke,
        Keyword.Delve,
        static(Mechanic.MayPlay(Zone.Graveyard, how = PlayKind.Cast, holder = PlayerFilter.You)),
        Keyword.Trample,
    )

    // CR 702.51a, 614.1c, 603.4 (an intervening "if": checked as it enters and as it resolves), 122.1
    @Test
    fun soulOfTheMartyrs() = card(
        name = "Soul of the Martyrs", cost = "{2}{W}", type = "Creature — Spirit Soldier", pt = "3/2",
        text = """
            Convoke (Your creatures can help cast this spell. Each creature you tap while casting this spell pays for {1} or one mana of that creature's color.)
            When this creature enters, if you control no tapped lands, put two +1/+1 counters on it.
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        triggered(entersSelf, counters(Objects.EventObject(EventRole.After), 2),
            interveningIf = Condition.Not(Condition.Exists(and(tapped, land, you), atLeast = 1))),
    )

    // CR 702.51a
    @Test
    fun mobbing() = card(
        name = "Mobbing", cost = "{4}{B}", type = "Instant",
        text = """
            Convoke (Your creatures can help cast this spell. Each creature you tap while casting this spell pays for {1} or one mana of that creature's color.)
            Destroy target creature.
        """,
    ) parsesTo abilities(Keyword.Convoke, spell(destroy(target("creature")), targets = listOf(slot("creature", creature))))

    // CR 702.66a (delve), 120.1
    @Test
    fun magmaSinkhole() = card(
        name = "Magma Sinkhole", cost = "{5}{R}", type = "Instant",
        text = """
            Delve (Each card you exile from your graveyard while casting this spell pays for {1}.)
            Magma Sinkhole deals 5 damage to target creature or planeswalker.
        """,
    ) parsesTo abilities(
        Keyword.Delve,
        spell(damage(5, toObjects(target("permanent"))),
            targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker))))),
    )

    // CR 702.34a, 118.3: the tapped creatures must be white and untapped, and are chosen from your own
    @Test
    fun flockScreech() = card(
        name = "Flock Screech", cost = "{2}{W}{W}", type = "Sorcery",
        text = """
            Create two 1/1 white Bird creature tokens with flying.
            Flashback—Tap three untapped white creatures you control. (You may cast this card from your graveyard for its flashback cost. Then exile it.)
        """,
    ) parsesTo abilities(
        spell(create(creatureToken("Bird", listOf(Color.White), 1, 1, listOf(Keyword.Flying)), n(2))),
        Keyword.Flashback(cost(CostPart.TapObjects(CostObjects.Choose(and(ObjectFilter.OfColor(Color.White), creature), n(3))))),
    )

    // CR 702.34a, 701.19 (shuffle), 121.1
    @Test
    fun echoOfEpochs() = card(
        name = "Echo of Epochs", cost = "{4}{U}{U}", type = "Sorcery",
        text = """
            Each player shuffles their hand and graveyard into their library, then draws seven cards.
            Flashback {2}{U} (You may cast this card from your graveyard for its flashback cost. Then exile it.)
        """,
    ) parsesTo abilities(
        spell(
            Step.Do(Effect.Move(
                Objects.Each(ObjectFilter.Or(listOf(ObjectFilter.InZone(Zone.Hand), ObjectFilter.InZone(Zone.Graveyard)))),
                to = Destination(Zone.Library),
            )),
            Step.Do(Effect.Shuffle(eachPlayer)),
            draw(7, eachPlayer),
        ),
        Keyword.Flashback(cost(mana("{2}{U}"))),
    )

    // CR 702.34a, 120.1
    @Test
    fun kindlingBolt() = card(
        name = "Kindling Bolt", cost = "{R}", type = "Sorcery",
        text = """
            Kindling Bolt deals 2 damage to any target.
            Flashback {4}{R} (You may cast this card from your graveyard for its flashback cost. Then exile it.)
        """,
    ) parsesTo abilities(
        spell(damage(2, toAny), targets = listOf(anyTarget)),
        Keyword.Flashback(cost(mana("{4}{R}"))),
    )

    // CR 702.34a, 118.3: a sacrifice cost needs a Mountain to sacrifice
    @Test
    fun tinderDart() = card(
        name = "Tinder Dart", cost = "{R}", type = "Instant",
        text = """
            Tinder Dart deals 1 damage to any target.
            Flashback—Sacrifice a Mountain. (You may cast this card from your graveyard for its flashback cost. Then exile it.)
        """,
    ) parsesTo abilities(
        spell(damage(1, toAny), targets = listOf(anyTarget)),
        Keyword.Flashback(cost(CostPart.Sacrifice(CostObjects.Choose(sub("Mountain"), n(1))))),
    )

    // CR 702.34a, 611.2a
    @Test
    fun rashCharge() = card(
        name = "Rash Charge", cost = "{R}", type = "Sorcery",
        text = """
            Target creature gets +3/+0 and gains haste until end of turn.
            Flashback {2}{R} (You may cast this card from your graveyard for its flashback cost. Then exile it.)
        """,
    ) parsesTo abilities(
        spell(pump(target("creature"), 3, 0, has(Keyword.Haste)), targets = listOf(slot("creature", creature))),
        Keyword.Flashback(cost(mana("{2}{R}"))),
    )

    // CR 702.34a, 701.22a (scry)
    @Test
    fun scourEveryOption() = card(
        name = "Scour Every Option", cost = "{1}{U}", type = "Sorcery",
        text = """
            Scry 2, then draw a card.
            Flashback {4}{U} (You may cast this card from your graveyard for its flashback cost. Then exile it.)
        """,
    ) parsesTo abilities(spell(scry(2), draw(1)), Keyword.Flashback(cost(mana("{4}{U}"))))

    // CR 702.34a: the flashback cost may be in other colours than the card's own
    @Test
    fun smitingSpiral() = card(
        name = "Smiting Spiral", cost = "{3}{B}", type = "Sorcery",
        text = """
            Smiting Spiral deals 3 damage to any target and you gain 3 life.
            Flashback {R}{W} (You may cast this card from your graveyard for its flashback cost. Then exile it.)
        """,
    ) parsesTo abilities(
        spell(damage(3, toAny), gainLife(3), targets = listOf(anyTarget)),
        Keyword.Flashback(cost(mana("{R}{W}"))),
    )
}
