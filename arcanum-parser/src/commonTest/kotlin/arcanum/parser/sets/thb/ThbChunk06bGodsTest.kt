package arcanum.parser.sets.thb

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** The THB Gods and the other conditions of chunk 06b. The invented names carry the oracle text of the real cards. */
class ThbChunk06bGodsTest {
    /** "As long as your devotion to [colors] is less than [n], [this] isn't a creature." (CR 700.5, 700.5a; layer 4, CR 613.1d) */
    private fun notACreatureUnlessDevotion(below: Int, vararg colors: Color) = static(Mechanic.SetTypes(remove = listOf(CardType.Creature)),
        condition = Condition.Compare(Value.Devotion(colors.toList(), Players.You), Comparison.Less, n(below)))

    // CR 700.5a (devotion to two colours), 603.10a (dies or is put into exile: looks back at the creature with its counter), 400.7 (that card)
    @Test
    fun pheralosDuskVeiled() = card(
        name = "Pheralos, Dusk-Veiled",
        cost = "{4}{W}{B}",
        type = "Legendary Enchantment Creature — God",
        pt = "4/7",
        text = """
            Indestructible
            As long as your devotion to white and black is less than seven, Pheralos isn't a creature.
            At the beginning of your end step, put a coin counter on another target creature.
            Whenever a creature with a coin counter on it dies or is put into exile, return that card to the battlefield under your control.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        notACreatureUnlessDevotion(7, Color.White, Color.Black),
        triggered(stepBegins(TurnStep.End, PlayerFilter.You), counters(target("creature"), kind = CounterKind.Named("coin")),
            targets = listOf(slot("creature", and(another, creature)))),
        run {
            val withCoin = and(creature, ObjectFilter.HasCounter(CounterKind.Named("coin"), atLeast = 1))
            triggered(Trigger.On(listOf(EventPattern.ZoneChange(withCoin, from = Zone.Battlefield, to = Zone.Graveyard),
                EventPattern.ZoneChange(withCoin, from = Zone.Battlefield, to = Zone.Exile))),
                move(Objects.EventObject(EventRole.After), Zone.Battlefield, controller = Players.You))
        },
    )

    // CR 700.5, 119.4 (pay life), 701.21a (sacrifice another creature as a cost)
    @Test
    fun morvainGraveHearted() = card(
        name = "Morvain, Grave-Hearted",
        cost = "{3}{B}",
        type = "Legendary Enchantment Creature — God",
        pt = "5/6",
        text = """
            Indestructible
            As long as your devotion to black is less than five, Morvain isn't a creature.
            Whenever another creature you control dies, you may pay 2 life. If you do, draw a card.
            {1}{B}, Sacrifice another creature: Target creature gets -2/-1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        notACreatureUnlessDevotion(5, Color.Black),
        triggered(on(EventPattern.ZoneChange(and(another, creature, you), from = Zone.Battlefield, to = Zone.Graveyard)),
            Step.Pay(Cost(listOf(CostPart.PayLife(n(2)))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), draw(1))),
        activated(cost(mana("{1}{B}"), sacrificeA(and(another, creature))), pump(target("creature"), -2, -1),
            targets = listOf(slot("creature", creature))),
    )

    // CR 700.5, 119.9 (whenever you gain life)
    @Test
    fun solenneDawnCrowned() = card(
        name = "Solenne, Dawn-Crowned",
        cost = "{2}{W}",
        type = "Legendary Enchantment Creature — God",
        pt = "5/5",
        text = """
            Indestructible
            As long as your devotion to white is less than five, Solenne isn't a creature.
            Whenever you gain life, put a +1/+1 counter on target creature or enchantment you control.
            {1}{W}: Another target creature gains lifelink until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        notACreatureUnlessDevotion(5, Color.White),
        triggered(on(EventPattern.GainLife(PlayerFilter.You)), counters(target("permanent")),
            targets = listOf(slot("permanent", and(or(creature, enchantment), you)))),
        activated(manaCost("{1}{W}"), gains(target("creature"), Keyword.Lifelink), targets = listOf(slot("creature", and(another, creature)))),
    )

    // CR 700.5a, 505.1a (the first main phase is the precombat main phase), 608.2c (otherwise)
    @Test
    fun moirathGodOfThreads() = card(
        name = "Moirath, God of Threads",
        cost = "{1}{R}{G}",
        type = "Legendary Enchantment Creature — God",
        pt = "4/5",
        text = """
            Indestructible
            As long as your devotion to red and green is less than seven, Moirath isn't a creature.
            At the beginning of your first main phase, exile target card from a graveyard. If it was a land card, add {R} or {G}. Otherwise, you gain 2 life and Moirath deals 2 damage to each opponent.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        notACreatureUnlessDevotion(7, Color.Red, Color.Green),
        triggered(stepBegins(TurnStep.PrecombatMain, PlayerFilter.You),
            move(target("card"), Zone.Exile, postBind = "exiled"),
            ifThen(Condition.ObjectMatches(Objects.Bound("exiled"), land),
                add(ManaKind.Choose(n(1), listOf(ColorRef.Literal(Color.Red), ColorRef.Literal(Color.Green)))),
                otherwise = listOf(gainLife(2), damage(2, eachOpponent))),
            targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard))))),
    )

    // CR 700.5, 601.2f (creature spells cost {1} less), 701.20a (reveal)
    @Test
    fun thessalyFarSighted() = card(
        name = "Thessaly, Far-Sighted",
        cost = "{3}{G}",
        type = "Legendary Enchantment Creature — God",
        pt = "5/6",
        text = """
            Indestructible
            As long as your devotion to green is less than five, Thessaly isn't a creature.
            Creature spells you cast cost {1} less to cast.
            {2}{G}: Reveal the top card of your library. If it's a creature card, put it into your hand. Otherwise, you may put it into your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        notACreatureUnlessDevotion(5, Color.Green),
        static(Mechanic.CostChange(and(creature, spellFilter, you), arcanum.api.CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
        activated(manaCost("{2}{G}"),
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
            ifThen(Condition.ObjectMatches(Objects.Bound("revealed"), creature), move(Objects.Bound("revealed"), Zone.Hand),
                otherwise = listOf(Step.May(listOf(move(Objects.Bound("revealed"), Zone.Graveyard)), Players.You)))),
    )

    // CR 700.5, 702.10 (haste), 603.7 (the delayed sacrifice of the creature put onto the battlefield)
    @Test
    fun ignarosForgeBlooded() = card(
        name = "Ignaros, Forge-Blooded",
        cost = "{4}{R}",
        type = "Legendary Enchantment Creature — God",
        pt = "7/6",
        text = """
            Indestructible
            As long as your devotion to red is less than five, Ignaros isn't a creature.
            Other creatures you control have haste.
            {2}{R}: You may put a red creature card or an artifact creature card from your hand onto the battlefield. Sacrifice it at the beginning of the next end step.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        notACreatureUnlessDevotion(5, Color.Red),
        static(has(Keyword.Haste), affects = Objects.Each(and(another, creature, you))),
        activated(manaCost("{2}{R}"),
            Step.Choose(Choice.Objects(and(or(and(ObjectFilter.OfColor(ColorRef.Literal(Color.Red)), creature), and(artifact, creature)),
                inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield, postBind = "returned"),
            doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any),
                Instructions(steps = listOf(doing(Effect.Sacrifice(Objects.Bound("returned"), by = Players.You))))))),
    )

    // CR 404.1 (each player has their own graveyard: "a single graveyard" is any one of them), 611.3a
    @Test
    fun dreamerInDepths() = card(
        name = "Dreamer in Depths",
        cost = "{2}{U}",
        type = "Creature — Nightmare Merfolk",
        pt = "1/4",
        text = """
            This creature gets +3/+0 as long as there are ten or more cards in a single graveyard.
            This creature can't be blocked as long as you control an Ashiok planeswalker.
        """,
    ) parsesTo abilities(
        static(pt(3, 0), condition = Condition.PlayerExists(PlayerFilter.Where(Condition.Exists(
            and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Tested))), atLeast = 10)), atLeast = 1)),
        static(Mechanic.CantBeBlocked, condition = Condition.Exists(and(sub("Ashiok"), ObjectFilter.Type(CardType.Planeswalker), you), atLeast = 1)),
    )

    // CR 700.5, 400.7 (the exiled card returns as a new object), 603.3d (up to one target: none is allowed)
    @Test
    fun pelagiaTideDwelling() = card(
        name = "Pelagia, Tide-Dwelling",
        cost = "{3}{U}",
        type = "Legendary Enchantment Creature — God",
        pt = "6/5",
        text = """
            Indestructible
            As long as your devotion to blue is less than five, Pelagia isn't a creature.
            At the beginning of your end step, exile up to one other target creature you control, then return that card to the battlefield under your control.
            {3}{U}: Tap another target creature.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        notACreatureUnlessDevotion(5, Color.Blue),
        triggered(stepBegins(TurnStep.End, PlayerFilter.You),
            move(target("creature"), Zone.Exile, postBind = "exiled"),
            move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.You),
            targets = listOf(slot("creature", and(another, creature, you), min = 0))),
        activated(manaCost("{3}{U}"), tapIt(target("creature")), targets = listOf(slot("creature", and(another, creature)))),
    )

    // CR 303.4 (an enchanted creature: one with an Aura attached), 702.11a, 702.12a; "it" is the target as the spell resolves (CR 608.2h)
    @Test
    fun amaranthsFavor() = card(
        name = "Amaranth's Favor",
        cost = "{W}",
        type = "Instant",
        text = """Target creature gets +2/+2 until end of turn. If it's an enchanted creature or enchantment creature, it also gains hexproof and indestructible until end of turn. (It can't be the target of spells or abilities your opponents control. Damage and effects that say "destroy" don't destroy it.)""",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 2),
            ifThen(Condition.ObjectMatches(target("creature"), or(and(creature, ObjectFilter.Attached(attachments = sub("Aura"))), and(enchantment, creature))),
                gains(target("creature"), Keyword.Hexproof, Keyword.Indestructible)),
            targets = listOf(slot("creature", creature))),
    )
}
