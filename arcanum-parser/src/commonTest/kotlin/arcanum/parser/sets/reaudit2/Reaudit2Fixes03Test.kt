package arcanum.parser.sets.reaudit2

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Re-audit fixes, lane 2 batch 03 (push 2026-12-22): supported cards whose model a re-audit flagged, each checked against its oracle text
 * and the Comprehensive Rules. Each test here fails before its fix; the false alarms are shown by the scenarios. The cards are invented: new
 * names, the real cards' oracle text.
 */
class Reaudit2Fixes03Test {
    private val plan: CounterKind = CounterKind.Named("plan")

    // Brineborn Cutthroat: "during an opponent's turn" is a turn whose active player is an opponent, not merely another player's turn: a turn
    // going on after its player left the game has no active player (CR 800.4j), and a teammate is no opponent (CR 102.3)
    @Test
    fun castDuringAnOpponentsTurn() = card(
        name = "Wavecut Raider R03", cost = "{1}{U}", type = "Creature — Merfolk Pirate", pt = "2/1",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            Whenever you cast a spell during an opponent's turn, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(youCast(ObjectFilter.Any), counters(Objects.Self), triggersOnlyIf = Condition.PlayerMatches(Players.Active, PlayerFilter.Opponent)),
    )

    // Call the Spirit Dragons: "If you put +1/+1 counters on five Dragons this way" counts the Dragons a counter was put on, not those chosen:
    // a counter that can't be put isn't put this way (CR 609.3); one Dragon of two colours given two counters is one Dragon
    @Test
    fun fiveDragonsGivenCountersThisWay() {
        val colors = listOf(Color.White to "dragon-white", Color.Blue to "dragon-blue", Color.Black to "dragon-black", Color.Red to "dragon-red",
            Color.Green to "dragon-green")
        card(
            name = "Rally the Wyrm Spirits R03", cost = "{W}{U}{B}{R}{G}", type = "Enchantment",
            text = """
                Dragons you control have indestructible.
                At the beginning of your upkeep, for each color, put a +1/+1 counter on a Dragon you control of that color. If you put +1/+1 counters on five Dragons this way, you win the game.
            """,
        ) parsesTo abilities(
            static(has(Keyword.Indestructible), affects = Objects.Each(and(sub("Dragon"), you))),
            triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
                *colors.flatMap { (color, name) -> listOf(
                    Step.Choose(Choice.Objects(and(sub("Dragon"), you, ObjectFilter.OfColor(ColorRef.Literal(color))), n(1), n(1)), bind = name,
                        chooser = Players.You),
                    Step.Do(Effect.PutCounters(Objects.Bound(name), p1p1, n(1), postBind = "$name-got"))) }.toTypedArray(),
                Step.If(Condition.Compare(Value.Count(Objects.Union(colors.map { Objects.Bound("${it.second}-got") })), Comparison.AtLeast, n(5)),
                    then = listOf(doing(Effect.WinGame(Players.You))))),
        )
    }

    // Cut Short: a permanent "that was activated this turn" was the source of any ability activated this turn, a mana ability too
    // (CR 700.10), not only of a loyalty ability (CR 606.3)
    @Test
    fun planeswalkerThatWasActivatedThisTurn() = card(
        name = "Curtail Stroke R03", cost = "{2}{W}", type = "Instant",
        text = """
            Convoke (Your creatures can help cast this spell. Each creature you tap while casting this spell pays for {1} or one mana of that creature's color.)
            Destroy target planeswalker that was activated this turn or tapped creature.
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        spell(destroy(target("permanent")), targets = listOf(slot("permanent", or(
            and(ObjectFilter.Type(CardType.Planeswalker), ObjectFilter.ThisTurn(EventPattern.Activate(ObjectFilter.Any, PlayerFilter.Any, manaAbilities = true),
                role = EventRole.Source)),
            and(tapped, creature),
        )))),
    )

    // Death Baron: "Skeletons you control and other Zombies you control get +1/+1 and have deathtouch" is one static ability over both groups,
    // so a creature in both (a Skeleton Zombie, a changeling, CR 702.73a) gets +1/+1 once (CR 604.2, 611.3a)
    @Test
    fun twoGroupsOneStaticAbility() = card(
        name = "Ossuary Baron R03", cost = "{1}{B}{B}", type = "Creature — Zombie Wizard", pt = "2/2",
        text = "Skeletons you control and other Zombies you control get +1/+1 and have deathtouch. (Any amount of damage they deal to a creature is enough to destroy it.)",
    ) parsesTo abilities(
        static(pt(1, 1), has(Keyword.Deathtouch), affects = Objects.Each(or(and(sub("Skeleton"), you), and(another, sub("Zombie"), you)))),
    )

    // Debris Field Crusher: the lines after a station symbol, up to the next one, are printed in its striation: part of the station symbol's
    // static ability (CR 722.2, 722.2b); only an ability not preceded by a station symbol is treated normally (CR 722.4)
    @Test
    fun abilityPrintedInAStriation() = card(
        name = "Salvage Hauler R03", cost = "{4}{R}", type = "Artifact — Spacecraft", pt = "1/5",
        text = """
            When this Spacecraft enters, it deals 3 damage to any target.
            Station (Tap another creature you control: Put charge counters equal to its power on this Spacecraft. Station only as a sorcery. It's an artifact creature at 8+.)
            8+ | Flying
            {1}{R}: This Spacecraft gets +2/+0 until end of turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, damage(3, toAny), targets = listOf(anyTarget)),
        Keyword.Station,
        station(8, Keyword.Flying, activated(cost(mana("{1}{R}")), pump(Objects.Self, 2, 0)), pt = "1/5"),
    )

    // S.S. Botany Bay, a sibling: a striation with a line that can't be read stays printed text as a whole, and its P/T box is part of it,
    // never the card's power and toughness (CR 722.2b, 208.3), also when no station reminder names the striation
    @Test
    fun anUnreadStriationKeepsItsPtBox() = card(
        name = "Drift Barge R03", cost = "{3}{B}", type = "Artifact — Spacecraft", pt = "3/5",
        text = """
            Station (Tap another creature you control: Put charge counters equal to its power on this Spacecraft. Station only as a sorcery.)
            8+ | Flying
            Whenever this Spacecraft deals combat damage to a player, return each creature card you own exiled with it to the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Station,
        Ability.Unparsed("8+ | Flying\nWhenever this Spacecraft deals combat damage to a player, return each creature card you own exiled with it to the battlefield."),
    )

    // Doc Aurlock, Grizzled Genius: "Spells you cast from your graveyard" are cards you own (a card is only ever in its owner's graveyard,
    // CR 400.3), not those you cast from another player's graveyard; "from exile" is any card cast from exile
    @Test
    fun spellsCastFromYourGraveyardAreYourCards() = card(
        name = "Doc Bramblewit R03", cost = "{G}{U}", type = "Legendary Creature — Bear Druid", pt = "2/3",
        text = """
            Spells you cast from your graveyard or from exile cost {2} less to cast.
            Plotting cards from your hand costs {2} less.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(spellFilter, you, or(and(ObjectFilter.WasCast(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You)),
            ObjectFilter.WasCast(Zone.Exile))), CostChange.Less(ManaCost.parse("{2}")!!, n(1)))),
        static(Mechanic.CostChange(and(ObjectFilter.AbilityOf(source = ObjectFilter.InZone(Zone.Hand), keyword = Keyword.Plot.Kind), you),
            CostChange.Less(ManaCost.parse("{2}")!!, n(1)))),
    )

    // Doom Reigns Supreme: "sacrifice it. When you do, …": the reflexive trigger only if it was sacrificed: not once it left the battlefield or
    // another player controls it (CR 603.12, 701.21a)
    @Test
    fun sacrificeItWhenYouDo() = card(
        name = "Doom Ascendant R03", cost = "{1}{B}", type = "Enchantment — Plan",
        text = """
            Whenever a Villain you control enters, each opponent loses 1 life and you gain 1 life. Put a plan counter on this enchantment.
            When the fifth plan counter is put on this enchantment, sacrifice it. When you do, target opponent exiles the top five cards of their library. You may cast up to two spells from among the exiled cards without paying their mana costs.
        """,
    ) parsesTo abilities(
        triggered(enters(and(sub("Villain"), you)), loseLife(1, Players.Each(PlayerFilter.Opponent)), gainLife(1), counters(Objects.Self, kind = plan)),
        triggered(on(EventPattern.CountersPut(ObjectFilter.Is(Objects.Self), plan, reaching = 5)),
            Step.Do(Effect.Sacrifice(Objects.Self, postBind = "done this way", by = Players.You)),
            Step.If(Condition.NonEmpty("done this way"), then = listOf(reflexive(
                move(Objects.LibraryCards(Players.Target("opponent"), n(5), fromTop = true), Zone.Exile, postBind = "exiled"),
                Step.Choose(Choice.Objects(nonland, n(0), n(2), from = Objects.Bound("exiled")), bind = "chosen", chooser = Players.You),
                Step.ForEach(Each.Objects(Objects.Bound("chosen")), "card", listOf(
                    Step.Do(Effect.Cast(Objects.Bound("card"), PlayKind.Cast, withoutPaying = true, caster = Players.You)))),
                targets = listOf(targetOpponent))))),
    )

    // Red Hulk, a sibling: "put a +1/+1 counter on him. When you do, …": the reflexive trigger only if the counter was put, none on a
    // creature that left the battlefield (CR 603.12, 609.3)
    @Test
    fun putACounterWhenYouDo() = card(
        name = "Crimson Ragebeast R03", cost = "{4}{R}{R}", type = "Legendary Creature — Gamma Berserker Villain", pt = "6/7",
        text = """
            Reach, trample
            Enrage — Whenever Crimson Ragebeast R03 is dealt damage, put a +1/+1 counter on him. When you do, he deals damage equal to the number of +1/+1 counters on him to any other target.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        Keyword.Trample,
        triggered(on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self)), per = DamageOccurrence.Recipient)),
            Step.Do(Effect.PutCounters(Objects.EventObject(EventRole.Object), p1p1, n(1), postBind = "done this way")),
            Step.If(Condition.NonEmpty("done this way"), then = listOf(reflexive(
                damage(Value.Of(NumericProperty.Counters(p1p1), Objects.Self, Combine.Single), toAny),
                targets = listOf(anyTarget.copy(what = TargetKind.Either(and(or(creature, ObjectFilter.Type(CardType.Planeswalker),
                    ObjectFilter.Type(CardType.Battle)), another), PlayerFilter.Any)))))),
            abilityWord = "Enrage"),
    )

    // Quandrix, the Proof, a sibling of Doc Aurlock: "spells you cast from your hand" are cards you own (CR 400.3)
    @Test
    fun spellsCastFromYourHandAreYourCards() = card(
        name = "Grove Theorem R03", cost = "{4}{G}{U}", type = "Legendary Creature — Elder Dragon", pt = "6/6",
        text = "Instant and sorcery spells you cast from your hand have cascade.",
    ) parsesTo abilities(
        static(has(Keyword.Cascade), affects = Objects.Each(and(or(instant, sorcery), spellFilter, you, ObjectFilter.WasCast(from = Zone.Hand),
            ObjectFilter.OwnedBy(PlayerFilter.You)))),
    )
}
