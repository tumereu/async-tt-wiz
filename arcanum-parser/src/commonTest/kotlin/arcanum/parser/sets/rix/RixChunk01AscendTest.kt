package arcanum.parser.sets.rix

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.AttackTarget
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.SubtypeRef
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** The RIX ascend cards (chunk 01). The invented names carry the oracle text of the real cards. */
class RixChunk01AscendTest {
    private val ascendText = "Ascend (If you control ten or more permanents, you get the city's blessing for the rest of the game.)"
    private val chosenType: ObjectFilter = ObjectFilter.Sub(SubtypeRef.Remembered("type"))
    private val chosenTypeAsEnters = Ability.Static(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
        modify = listOf(Modification.AsEnters(listOf(Step.Choose(Choice.CreatureType, bind = "type", chooser = Players.You, remember = true)))))),
        affects = Affected.Objects(Objects.Self))
    /** "Each opponent sacrifices <n> creature(s) of their choice" (CR 701.21a, 101.4: each chooses, then all are sacrificed at once). */
    private fun eachOpponentSacrifices(bind: String, count: (ObjectFilter) -> Value): Step {
        val theirs = and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound(bind))))
        return Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), bind, steps = listOf(
            Step.Choose(Choice.Objects(theirs, count(theirs), count(theirs)), bind = "sacrificed", chooser = Players.Bound(bind)),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed")))), together = true)
    }

    // CR 702.131a, 608.2c, 608.2d: with the blessing, its controller chooses top of the owner's library or, declining, the owner's hand
    @Test
    fun expelFromOrazca() = card(
        name = "Cast Out of the Golden City",
        cost = "{1}{U}",
        type = "Instant",
        text = """
            $ascendText
            Return target nonland permanent to its owner's hand. If you have the city's blessing, you may put that permanent on top of its owner's library instead.
        """,
    ) parsesTo abilities(
        Keyword.Ascend,
        spell(
            ifThen(citysBlessing,
                Step.Pay(steps = listOf(move(target("permanent"), Zone.Library, position = 0)), payer = Players.You, bind = "paid"),
                ifThen(Condition.Not(Condition.Did("paid")), move(target("permanent"), Zone.Hand)),
                otherwise = listOf(move(target("permanent"), Zone.Hand))),
            targets = listOf(slot("permanent", and(nonland, permanentFilter))),
        ),
    )

    // CR 702.131a, 608.2c: with the blessing, only creatures the opponents control get -2/-2
    @Test
    fun goldenDemise() = card(
        name = "Gilded Doom",
        cost = "{1}{B}{B}",
        type = "Sorcery",
        text = """
            $ascendText
            All creatures get -2/-2 until end of turn. If you have the city's blessing, instead only creatures your opponents control get -2/-2 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Ascend,
        spell(ifThen(citysBlessing,
            untilEndOfTurn(Objects.Each(and(creature, opponents)), pt(-2, -2)),
            otherwise = listOf(untilEndOfTurn(Objects.Each(creature), pt(-2, -2))))),
    )

    // CR 702.131b, 608.2c: every player draws, or with the blessing only you
    @Test
    fun kumenasAwakening() = card(
        name = "Rousing of the Deep Seer",
        cost = "{2}{U}{U}",
        type = "Enchantment",
        text = """
            $ascendText
            At the beginning of your upkeep, each player draws a card. If you have the city's blessing, instead only you draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Ascend,
        triggered(yourUpkeep, ifThen(citysBlessing, draw(1), otherwise = listOf(draw(1, Players.Each(PlayerFilter.Any))))),
    )

    // CR 702.131a, 611.2c: the same creatures get +2/+2 instead of +1/+1 with the blessing
    @Test
    fun prideOfConquerors() = card(
        name = "Vanity of Victors",
        cost = "{1}{W}",
        type = "Instant",
        text = """
            $ascendText
            Creatures you control get +1/+1 until end of turn. If you have the city's blessing, those creatures get +2/+2 until end of turn instead.
        """,
    ) parsesTo abilities(
        Keyword.Ascend,
        spell(ifThen(citysBlessing,
            pump(Objects.Each(creatureYouControl), 2, 2),
            otherwise = listOf(pump(Objects.Each(creatureYouControl), 1, 1)))),
    )

    // CR 614.12, 205.3m (a creature type chosen as it enters), 611.3a: +1/+1 always, vigilance only while you have the blessing
    @Test
    fun radiantDestiny() = card(
        name = "Shining Fate",
        cost = "{2}{W}",
        type = "Enchantment",
        text = """
            $ascendText
            As this enchantment enters, choose a creature type.
            Creatures you control of the chosen type get +1/+1. As long as you have the city's blessing, they also have vigilance.
        """,
    ) parsesTo abilities(
        Keyword.Ascend,
        chosenTypeAsEnters,
        static(pt(1, 1), affects = Objects.Each(and(creature, you, chosenType))),
        static(has(Keyword.Vigilance), affects = Objects.Each(and(creature, you, chosenType)), condition = citysBlessing),
    )

    // CR 107.3f, 118.12 (X chosen as {X}{R} is paid), 508.4 (tapped and attacking), 603.7a (the delayed trigger about those tokens), 608.2c (the
    // blessing checked as it resolves)
    @Test
    fun tilonallisSummoner() = card(
        name = "Emberkin Caller",
        cost = "{1}{R}",
        type = "Creature — Human Shaman",
        pt = "1/1",
        text = """
            $ascendText
            Whenever this creature attacks, you may pay {X}{R}. If you do, create X 1/1 red Elemental creature tokens that are tapped and attacking. At the beginning of the next end step, exile those tokens unless you have the city's blessing.
        """,
    ) parsesTo abilities(
        Keyword.Ascend,
        triggered(attacksSelf,
            Step.Pay(manaCost("{X}{R}"), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"),
                doing(Effect.CreateToken(creatureToken("Elemental", listOf(Color.Red), 1, 1), Value.Announced(name = "X"), Players.You, tapped = true,
                    attacking = AttackTarget.Chosen, bind = "tokens")),
                doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any), Instructions(steps = listOf(
                    ifThen(Condition.Not(citysBlessing), move(Objects.Bound("tokens"), Zone.Exile)))))))),
    )

    // CR 601.2h, 602.5b (a cost putting it on the bottom of its owner's library, activated only with the blessing), 500.7 (an extra turn)
    @Test
    fun timestreamNavigator() = card(
        name = "Chronotide Pilot",
        cost = "{1}{U}",
        type = "Creature — Human Pirate Wizard",
        pt = "1/1",
        text = """
            $ascendText
            {2}{U}{U}, {T}, Put this creature on the bottom of its owner's library: Take an extra turn after this one. Activate only if you have the city's blessing.
        """,
    ) parsesTo abilities(
        Keyword.Ascend,
        activated(cost(mana("{2}{U}{U}"), tap, CostPart.PutOnBottomOfLibrary(CostObjects.Self, from = Zone.Battlefield)),
            doing(Effect.ExtraTurn(Players.You)), rules = onlyWithBlessing),
    )

    // CR 702.131a, 107.1a (half, rounded up, of what each opponent controls), 701.21a
    @Test
    fun vonasHunger() = card(
        name = "Bloodqueen's Craving",
        cost = "{2}{B}",
        type = "Instant",
        text = """
            $ascendText
            Each opponent sacrifices a creature of their choice. If you have the city's blessing, instead each opponent sacrifices half the creatures they control of their choice, rounded up.
        """,
    ) parsesTo abilities(
        Keyword.Ascend,
        spell(ifThen(citysBlessing,
            eachOpponentSacrifices("player") { theirs -> Value.Half(Value.Count(Objects.Each(theirs)), roundUp = true) },
            otherwise = listOf(eachOpponentSacrifices("opponent") { n(1) }))),
    )

    // CR 702.131b, 602.5b: the draw ability can be activated only while you have the city's blessing
    @Test
    fun archOfOrazca() = card(
        name = "Vault of Tzinkal",
        cost = null,
        type = "Land",
        text = """
            $ascendText
            {T}: Add {C}.
            {5}, {T}: Draw a card. Activate only if you have the city's blessing.
        """,
    ) parsesTo abilities(
        Keyword.Ascend,
        tapForColorless,
        activated(cost(mana("{5}"), tap), draw(1), rules = onlyWithBlessing),
    )

    // CR 603.4: the blessing is checked as the combat damage trigger triggers and as it resolves
    @Test
    fun deadeyeBrawler() = card(
        name = "Squinting Corsair",
        cost = "{2}{U}{B}",
        type = "Creature — Human Pirate",
        pt = "2/4",
        text = """
            Deathtouch
            $ascendText
            Whenever this creature deals combat damage to a player, if you have the city's blessing, draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        Keyword.Ascend,
        triggered(combatDamageToAPlayer, draw(1), interveningIf = citysBlessing),
    )

    // CR 702.131c, 611.3a: +2/+2 while you have the city's blessing
    @Test
    fun duskCharger() = card(
        name = "Gloam Courser",
        cost = "{3}{B}",
        type = "Creature — Horse",
        pt = "3/3",
        text = """
            $ascendText
            This creature gets +2/+2 as long as you have the city's blessing.
        """,
    ) parsesTo abilities(
        Keyword.Ascend,
        static(pt(2, 2), condition = citysBlessing),
    )

    // CR 603.4, 700.4: another creature of yours dying, with the blessing
    @Test
    fun mausoleumHarpy() = card(
        name = "Ossuary Harpy",
        cost = "{4}{B}",
        type = "Creature — Harpy",
        pt = "3/3",
        text = """
            Flying
            $ascendText
            Whenever another creature you control dies, if you have the city's blessing, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Ascend,
        triggered(dies(and(another, creature, you)), counters(Objects.Self), interveningIf = citysBlessing),
    )

    // CR 602.5b, 701.21a: a sacrifice cost, activated only with the blessing
    @Test
    fun orazcaRelic() = card(
        name = "Golden Idol of Zahl",
        cost = "{3}",
        type = "Artifact",
        text = """
            $ascendText
            {T}: Add {C}.
            {T}, Sacrifice this artifact: You gain 3 life and draw a card. Activate only if you have the city's blessing.
        """,
    ) parsesTo abilities(
        Keyword.Ascend,
        tapForColorless,
        activated(cost(tap, sacrificeSelf), gainLife(3), draw(1), rules = onlyWithBlessing),
    )

    // CR 603.4, 508.1m: the attack trigger needs the blessing; "it" is this creature
    @Test
    fun resplendentGriffin() = card(
        name = "Glittering Griffin",
        cost = "{1}{W}{U}",
        type = "Creature — Griffin",
        pt = "2/2",
        text = """
            Flying
            $ascendText
            Whenever this creature attacks, if you have the city's blessing, put a +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Ascend,
        triggered(attacksSelf, counters(Objects.Self), interveningIf = citysBlessing),
    )

    // CR 702.131a, 608.2c: the spell's ascend gives the blessing first, then three cards instead of two
    @Test
    fun secretsOfTheGoldenCity() = card(
        name = "Lore of the Gilded Spire",
        cost = "{1}{U}{U}",
        type = "Sorcery",
        text = """
            $ascendText
            Draw two cards. If you have the city's blessing, draw three cards instead.
        """,
    ) parsesTo abilities(
        Keyword.Ascend,
        spell(ifThen(citysBlessing, draw(3), otherwise = listOf(draw(2)))),
    )

    // CR 702.9, 611.3a: flying while you have the blessing
    @Test
    fun skymarcherAspirant() = card(
        name = "Sunclimber Hopeful",
        cost = "{W}",
        type = "Creature — Vampire Soldier",
        pt = "2/1",
        text = """
            $ascendText
            This creature has flying as long as you have the city's blessing.
        """,
    ) parsesTo abilities(
        Keyword.Ascend,
        static(has(Keyword.Flying), condition = citysBlessing),
    )

    // CR 702.11, 509.1b: hexproof and unblockable, both while you have the blessing
    @Test
    fun slipperyScoundrel() = card(
        name = "Greased Rapscallion",
        cost = "{2}{U}",
        type = "Creature — Human Pirate",
        pt = "2/2",
        text = """
            $ascendText
            As long as you have the city's blessing, this creature has hexproof and can't be blocked.
        """,
    ) parsesTo abilities(
        Keyword.Ascend,
        static(has(Keyword.Hexproof), Mechanic.CantBeBlocked, condition = citysBlessing),
    )

    // CR 611.3a: +3/+0 while you have the blessing
    @Test
    fun snubhornSentry() = card(
        name = "Bluntcrest Watcher",
        cost = "{W}",
        type = "Creature — Dinosaur",
        pt = "0/3",
        text = """
            $ascendText
            This creature gets +3/+0 as long as you have the city's blessing.
        """,
    ) parsesTo abilities(
        Keyword.Ascend,
        static(pt(3, 0), condition = citysBlessing),
    )

    // CR 611.3a: +1/+1 while you have the blessing
    @Test
    fun spireWinder() = card(
        name = "Tower Coiler",
        cost = "{3}{U}",
        type = "Creature — Snake",
        pt = "2/3",
        text = """
            Flying
            $ascendText
            This creature gets +1/+1 as long as you have the city's blessing.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Ascend,
        static(pt(1, 1), condition = citysBlessing),
    )

    // CR 702.4: double strike while you have the blessing
    @Test
    fun stormFleetSwashbuckler() = card(
        name = "Squall Fleet Duelist",
        cost = "{1}{R}",
        type = "Creature — Human Pirate",
        pt = "2/2",
        text = """
            $ascendText
            This creature has double strike as long as you have the city's blessing.
        """,
    ) parsesTo abilities(
        Keyword.Ascend,
        static(has(Keyword.DoubleStrike), condition = citysBlessing),
    )

    // CR 503.1 (each player's upkeep), 611.3a: Saprolings you control get +2/+2 with the blessing
    @Test
    fun tendershootDryad() = card(
        name = "Sapling Mother Dryad",
        cost = "{4}{G}",
        type = "Creature — Dryad",
        pt = "2/2",
        text = """
            $ascendText
            At the beginning of each upkeep, create a 1/1 green Saproling creature token.
            Saprolings you control get +2/+2 as long as you have the city's blessing.
        """,
    ) parsesTo abilities(
        Keyword.Ascend,
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Any), create(creatureToken("Saproling", listOf(arcanum.api.Color.Green), 1, 1))),
        static(pt(2, 2), affects = Objects.Each(and(sub("Saproling"), you)), condition = citysBlessing),
    )

    // CR 603.4, 701.20a, 608.2h: the revealed card's mana value, lost by each opponent and gained once by you
    // CR 107.3i, 608.2h: one X, found once: it is named before the first instruction with it
    @Test
    fun twilightProphet() = card(
        name = "Dusk Oracle of Torrezon",
        cost = "{2}{B}{B}",
        type = "Creature — Vampire Cleric",
        pt = "2/4",
        text = """
            Flying
            $ascendText
            At the beginning of your upkeep, if you have the city's blessing, reveal the top card of your library and put it into your hand. Each opponent loses X life and you gain X life, where X is that card's mana value.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Ascend,
        triggered(
            yourUpkeep,
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
            move(Objects.Bound("revealed"), Zone.Hand),
            Step.BindValue(Value.Of(NumericProperty.ManaValue, Objects.Bound("revealed"), Combine.Single), "X"),
            doing(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), Value.Bound("X"))),
            doing(Effect.GainLife(Players.You, Value.Bound("X"))),
            interveningIf = citysBlessing,
        ),
    )

    // CR 305.2 (an additional land), 508.1c, 509.1b: it can't attack or block while you don't have the blessing
    @Test
    fun waywardSwordtooth() = card(
        name = "Roving Bladefang",
        cost = "{2}{G}",
        type = "Creature — Dinosaur",
        pt = "5/5",
        text = """
            $ascendText
            You may play an additional land on each of your turns.
            This creature can't attack or block unless you have the city's blessing.
        """,
    ) parsesTo abilities(
        Keyword.Ascend,
        playerStatic(Mechanic.ExtraLandPlays(1)),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), condition = Condition.Not(citysBlessing)),
    )

    // CR 107.3f, 118.12, 107.3m (found with Tilonalli's Summoner): "you may pay {X}" in an enters trigger of a card without X in its costs: X
    // is chosen as {X} is paid on resolution, not the X of the spell it was (that read X as 0: no {X} paid, no card drawn)
    @Test
    fun anEntersTriggersPayXIsChosenAsItIsPaid() = card(
        name = "Coinpurse Sprite",
        cost = "{1}{U}",
        type = "Creature — Faerie",
        pt = "1/1",
        text = "When this creature enters, you may pay {X}. If you do, draw X cards.",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Pay(manaCost("{X}"), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), doing(Effect.Draw(Players.You, Value.Announced(name = "X"))))),
    )
}
