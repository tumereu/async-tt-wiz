package arcanum.parser.sets.ths

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.ObjectMark
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** THS chunk 05: monstrosity (CR 701.37), what happens as a creature becomes monstrous and what it is while it is. */
class ThsChunk05MonstrosityTest {
    private val self = Objects.Self
    private val monstrous = Condition.ObjectMatches(self, ObjectFilter.HasStatus(Status.Marked(ObjectMark.Monstrous)))
    private val becomesMonstrous: Trigger = on(EventPattern.GotMark(ObjectMark.Monstrous, ObjectFilter.Is(self)))

    private fun monstrosity(cost: String, count: Int) = activated(manaCost(cost), Step.Do(Effect.Action(KeywordAction.Monstrosity(n(count)))))
    private fun reminder(counters: String) = "(If this creature isn't monstrous, put $counters on it and it becomes monstrous.)"
    private val three = reminder("three +1/+1 counters")

    // ---- As long as it is monstrous (CR 611.3a)

    // CR 509.1b, 702.17b
    @Test
    fun hundredfoldWarder() = card(
        name = "Hundredfold Warder",
        cost = "{2}{W}{W}",
        type = "Creature — Giant",
        pt = "3/5",
        text = """
            Vigilance
            {3}{W}{W}{W}: Monstrosity 3. $three
            As long as this creature is monstrous, it has reach and can block an additional ninety-nine creatures each combat.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        monstrosity("{3}{W}{W}{W}", 3),
        static(has(Keyword.Reach), Mechanic.CanBlockAdditional(99), condition = monstrous),
    )

    // CR 702.3b
    @Test
    fun bronzeTitan() = card(
        name = "Bronze Titan of Meletis",
        cost = "{8}",
        type = "Artifact Creature — Golem",
        pt = "10/10",
        text = """
            Defender, indestructible
            {10}: Monstrosity 10. ${reminder("ten +1/+1 counters")}
            As long as this creature is monstrous, it has trample and can attack as though it didn't have defender.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        Keyword.Indestructible,
        monstrosity("{10}", 10),
        static(has(Keyword.Trample), Mechanic.CanAttackDespiteDefender, condition = monstrous),
    )

    @Test
    fun goldpeltLion() = card(
        name = "Goldpelt Lion",
        cost = "{G}{W}",
        type = "Creature — Cat",
        pt = "3/3",
        text = """
            {3}{G}{W}: Monstrosity 1. ${reminder("a +1/+1 counter")}
            As long as this creature is monstrous, it has hexproof and indestructible.
        """,
    ) parsesTo abilities(
        monstrosity("{3}{G}{W}", 1),
        static(has(Keyword.Hexproof, Keyword.Indestructible), condition = monstrous),
    )

    // CR 603.4: checked as it would trigger and as it resolves
    @Test
    fun acropolisBreaker() = card(
        name = "Acropolis Breaker",
        cost = "{2}{R}{G}",
        type = "Creature — Cyclops",
        pt = "4/4",
        text = """
            Trample, protection from enchantments
            {4}{R}{G}: Monstrosity 3. $three
            Whenever this creature deals combat damage to a player, if this creature is monstrous, destroy target enchantment that player controls.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        Keyword.Protection(from = enchantment),
        monstrosity("{4}{R}{G}", 3),
        triggered(combatDamageToAPlayer, destroy(target("enchantment")), interveningIf = monstrous,
            targets = listOf(slot("enchantment", and(enchantment, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.EventPlayer)))))),
    )

    // ---- As it becomes monstrous (CR 701.37a)

    // CR 701.37c: X as it became monstrous; CR 601.2d: divided as the trigger is put on the Stack; CR 608.2c, f: then each target, still legal, deals its
    // damage, all of them at once
    @Test
    fun skorathos() = card(
        name = "Skorathos, Devourer of Fields",
        cost = "{2}{G}{G}",
        type = "Legendary Creature — Hydra",
        pt = "5/5",
        text = """
            {X}{X}{G}: Monstrosity X. ${reminder("X +1/+1 counters")}
            When Skorathos becomes monstrous, it deals X damage divided as you choose among any number of target creatures your opponents control. Each of those creatures deals damage equal to its power to Skorathos.
        """,
    ) parsesTo abilities(
        Ability.Activated(manaCost("{X}{X}{G}"), Instructions(steps = listOf(Step.Do(Effect.Action(KeywordAction.Monstrosity(Value.Announced("X"))))),
            announced = listOf("X")), anyTime),
        triggered(becomesMonstrous,
            damage(Value.DividedShare, toObjects(target("creatures")), source = Objects.EventObject(EventRole.Object)),
            Step.ForEach(Each.Objects(target("creatures")), bind = "source", together = true, steps = listOf(
                damage(power(Objects.Bound("source")), toObjects(self), source = Objects.Bound("source")))),
            targets = listOf(TargetSlot("creatures", TargetKind.Objects(creatureOpponentControls), min = n(0), max = null, divided = Value.EventX))),
    )

    // CR 502.3, 611.2b
    @Test
    fun hullcrusherKraken() = card(
        name = "Hullcrusher Kraken",
        cost = "{4}{U}{U}",
        type = "Creature — Kraken",
        pt = "6/6",
        text = """
            {6}{U}{U}: Monstrosity 4. ${reminder("four +1/+1 counters")}
            When this creature becomes monstrous, tap up to four target creatures. Those creatures don't untap during their controllers' untap steps for as long as you control this creature.
        """,
    ) parsesTo abilities(
        monstrosity("{6}{U}{U}", 4),
        triggered(becomesMonstrous,
            tapIt(target("creatures")),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creatures")),
                Duration.AsLongAs(Condition.ObjectMatches(self, you)))),
            targets = listOf(slot("creatures", creature, min = 0, max = 4))),
    )

    // CR 608.2e: each opponent's own hand
    @Test
    fun cinderstormWyrm() {
        val player = Players.Bound("player")
        card(
            name = "Cinderstorm Wyrm",
            cost = "{3}{R}{R}",
            type = "Creature — Dragon",
            pt = "4/4",
            text = """
                Flying, haste, protection from white
                {5}{R}{R}: Monstrosity 3. $three
                When this creature becomes monstrous, it deals damage to each opponent equal to the number of cards in that player's hand.
            """,
        ) parsesTo abilities(
            Keyword.Flying,
            Keyword.Haste,
            Keyword.Protection(from = ObjectFilter.OfColor(ColorRef.Literal(Color.White))),
            monstrosity("{5}{R}{R}", 3),
            triggered(becomesMonstrous, Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), bind = "player", together = true, steps = listOf(
                damage(Value.HandSize(player), Recipients(players = player))))),
        )
    }

    @Test
    fun canopyTitan() = card(
        name = "Canopy Titan",
        cost = "{2}{G}{G}{G}",
        type = "Creature — Giant",
        pt = "6/6",
        text = """
            Reach
            {3}{G}{G}{G}: Monstrosity 3. $three
            When this creature becomes monstrous, destroy target creature with flying an opponent controls.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        monstrosity("{3}{G}{G}{G}", 3),
        triggered(becomesMonstrous, destroy(target("creature")), targets = listOf(slot("creature", and(creature, kw(Keyword.Flying.kind), opponents)))),
    )

    // CR 609.3: a player with fewer lands sacrifices all of them
    @Test
    fun slagGulper() {
        val player = Players.Bound("player")
        card(
            name = "Slag Gulper",
            cost = "{2}{R}{R}",
            type = "Creature — Elemental",
            pt = "4/5",
            text = """
                {5}{R}{R}: Monstrosity 3. $three
                When this creature becomes monstrous, each player sacrifices three lands of their choice.
            """,
        ) parsesTo abilities(
            monstrosity("{5}{R}{R}", 3),
            triggered(becomesMonstrous, Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), bind = "player", together = true, steps = listOf(
                Step.Choose(arcanum.api.Choice.Objects(and(land, ObjectFilter.ControlledBy(PlayerFilter.Is(player))), n(3), n(3)), bind = "sacrificed", chooser = player),
                Step.Do(Effect.Sacrifice(Objects.Bound("sacrificed")))))),
        )
    }

    @Test
    fun drymedusa() = card(
        name = "Drymedusa the Merciless",
        cost = "{4}{B}{B}",
        type = "Legendary Creature — Gorgon",
        pt = "4/6",
        text = """
            Deathtouch
            {6}{B}{B}: Monstrosity 3. $three
            When Drymedusa becomes monstrous, destroy all non-Gorgon creatures.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        monstrosity("{6}{B}{B}", 3),
        triggered(becomesMonstrous, destroy(Objects.Each(and(not(sub("Gorgon")), creature)))),
    )

    @Test
    fun statuaryGorgon() = card(
        name = "Statuary Gorgon",
        cost = "{3}{B}{B}",
        type = "Creature — Gorgon",
        pt = "2/5",
        text = """
            Deathtouch
            {5}{B}{B}: Monstrosity 1. ${reminder("a +1/+1 counter")}
            When this creature becomes monstrous, destroy target non-Gorgon creature an opponent controls.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        monstrosity("{5}{B}{B}", 1),
        triggered(becomesMonstrous, destroy(target("creature")), targets = listOf(slot("creature", and(not(sub("Gorgon")), creature, opponents)))),
    )

    // CR 305.7, 205.1b: it keeps its other types, for good (CR 611.2a)
    @Test
    fun straitlockLeviathan() {
        val withoutIsland = PlayerFilter.Where(Condition.Not(Condition.Exists(and(sub("Island"), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Tested))), atLeast = 1)))
        card(
            name = "Straitlock Leviathan",
            cost = "{3}{U}{U}",
            type = "Creature — Octopus",
            pt = "5/5",
            text = """
                This creature can't attack unless defending player controls an Island.
                {5}{U}{U}: Monstrosity 3. $three
                When this creature becomes monstrous, target land becomes an Island in addition to its other types.
            """,
        ) parsesTo abilities(
            // CR 506.2, 508.1b: a player without one, their planeswalkers, the battles they protect
            static(Mechanic.CantAttack(Recipients(
                objects = Objects.Each(or(and(ObjectFilter.Type(CardType.Planeswalker), ObjectFilter.ControlledBy(withoutIsland)),
                    and(ObjectFilter.Type(CardType.Battle), ObjectFilter.ProtectedBy(withoutIsland)))),
                players = Players.Each(withoutIsland)))),
            monstrosity("{5}{U}{U}", 3),
            triggered(becomesMonstrous, Step.Do(Effect.ApplyMechanics(listOf(Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Island"))))),
                Affected.Objects(target("land")), Duration.Indefinitely)), targets = listOf(slot("land", land))),
        )
    }

    // CR 611.2c: the creatures there as it resolves
    @Test
    fun faultlineGiant() = card(
        name = "Faultline Giant",
        cost = "{3}{R}{R}",
        type = "Creature — Giant",
        pt = "5/4",
        text = """
            {6}{R}{R}: Monstrosity 3. $three
            When this creature becomes monstrous, creatures without flying your opponents control can't block this turn.
        """,
    ) parsesTo abilities(
        monstrosity("{6}{R}{R}", 3),
        triggered(becomesMonstrous, untilEndOfTurn(Objects.Each(and(creature, not(kw(Keyword.Flying.kind)), opponents)), Mechanic.CantBlock(ObjectFilter.Any))),
    )

    // CR 601.2f, 602.2b: both costs counted as each is determined
    @Test
    fun barrowPython() {
        val creatureCards = count(inYourGraveyard(creature))
        card(
            name = "Barrow Python",
            cost = "{4}{G}{G}",
            type = "Creature — Snake",
            pt = "5/5",
            text = """
                This spell costs {1} less to cast for each creature card in your graveyard.
                {7}{G}{G}: Monstrosity 5. This ability costs {1} less to activate for each creature card in your graveyard. ${reminder("five +1/+1 counters")}
            """,
        ) parsesTo abilities(
            static(Mechanic.CostChange(ObjectFilter.Is(self), CostChange.Less(ManaCost.parse("{1}")!!, creatureCards))),
            activated(manaCost("{7}{G}{G}"), Step.Do(Effect.Action(KeywordAction.Monstrosity(n(5)))), rules = anyTime.copy(costChange = CostChange.Less(ManaCost.parse("{1}")!!, creatureCards))),
        )
    }
}
