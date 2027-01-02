package arcanum.parser.sets.ala

import arcanum.api.Ability
import arcanum.api.ActivationRules
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.Timing
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.allOf
import arcanum.parser.cube.card
import arcanum.parser.cube.drawCards
import arcanum.parser.cube.objectSlot
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * ALA chunk 02a: the exact oracle text of Qasali Ambusher, Immortal Coil, Windwright Mage, Lich's Mirror, Prince of Thralls and Sigil Blessing, with
 * invented names.
 */
class AlaChunk02aConditionsTest {
    private val creature = ObjectFilter.Type(CardType.Creature)
    private val you = ObjectFilter.ControlledBy(PlayerFilter.You)
    private val inGraveyard = ObjectFilter.InZone(Zone.Graveyard)
    private val owned = ObjectFilter.OwnedBy(PlayerFilter.You)

    private fun static(vararg mechanics: Mechanic, condition: Condition? = null) =
        Ability.Static(mechanics.toList(), affects = Affected.Objects(Objects.Self), condition = condition)

    private fun triggered(trigger: Trigger, vararg steps: Step) = Ability.Triggered(trigger, Instructions(steps = steps.toList()))

    private fun exists(filter: ObjectFilter) = Condition.Exists(filter, atLeast = 1)

    private fun youControlA(subtype: String) = exists(allOf(ObjectFilter.Sub(Subtype(subtype)), you))

    private fun pump(objects: Objects, by: Int): Step =
        Step.Do(Effect.ApplyMechanics(listOf(Mechanic.ModifyPowerToughness(Value.Fixed(by), Value.Fixed(by))), Affected.Objects(objects), Duration.EndOfTurn))

    // CR 118.9 (one alternative cost: nothing), 601.3c (the flash belongs to casting it that way, not to its mana cost), 506.3 (attacking you, not a
    // planeswalker or battle), 305.6 (the land types)
    @Test
    fun ivywallAmbusher() = card(
        name = "Ivywall Ambusher",
        cost = "{1}{G}{W}",
        type = "Creature — Cat Warrior",
        pt = "2/3",
        text = """
            Reach
            If a creature is attacking you and you control a Forest and a Plains, you may cast this creature without paying its mana cost and as though it had flash.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        static(
            Mechanic.AlternativeCost(cost = Cost(emptyList()), withoutPaying = true, flash = true),
            condition = Condition.And(listOf(
                exists(allOf(creature, ObjectFilter.HasStatus(Status.Attacking),
                    ObjectFilter.Where(Condition.PlayerMatches(Players.AttackedBy(Objects.Tested), PlayerFilter.You)))),
                Condition.And(listOf(youControlA("Forest"), youControlA("Plains"))),
            )),
        ),
    )

    // CR 615.1a, 615.5 (the exile counts the damage prevented), 608.2d (the cards are chosen, not targeted), 603.8 (a state trigger), 104.3e
    @Test
    fun coilOfWaningDays() = card(
        name = "Coil of Waning Days",
        cost = "{2}{B}{B}",
        type = "Artifact",
        text = """
            {T}, Exile two cards from your graveyard: Draw a card.
            If damage would be dealt to you, prevent that damage. Exile a card from your graveyard for each 1 damage prevented this way.
            When there are no cards in your graveyard, you lose the game.
        """,
    ) parsesTo abilities(
        Ability.Activated(
            cost = Cost(listOf(CostPart.TapSelf, CostPart.Exile(CostObjects.Choose(ObjectFilter.Category(ObjectCategory.Card),
                count = Value.Fixed(2)), from = Zone.Graveyard))),
            instructions = Instructions(steps = listOf(drawCards(1))),
            rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You),
        ),
        static(Mechanic.Prevention(
            EventPattern.Damage(ObjectFilter.Any, RecipientFilter(players = PlayerFilter.You)),
            additional = Instructions(steps = listOf(
                Step.Choose(Choice.Objects(allOf(ObjectFilter.Category(ObjectCategory.Card), inGraveyard, owned), Value.Bound("prevented"), Value.Bound("prevented")),
                    bind = "chosen", chooser = Players.You),
                Step.Do(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Exile))),
            )),
            bind = "prevented",
        )),
        triggered(Trigger.State(Condition.Not(exists(allOf(inGraveyard, owned)))), Step.Do(Effect.LoseGame(Players.You))),
    )

    // CR 611.3a (not locked in), 205.2b (an artifact creature card is an artifact card), 404.1 (your graveyard holds cards you own)
    @Test
    fun galewrightSavant() = card(
        name = "Galewright Savant",
        cost = "{W}{U}{B}",
        type = "Artifact Creature — Human Wizard",
        pt = "2/2",
        text = """
            Lifelink (Damage dealt by this creature also causes you to gain that much life.)
            This creature has flying as long as an artifact card is in your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        static(Mechanic.GainAbilities(listOf(Keyword.Flying)),
            condition = exists(allOf(ObjectFilter.Type(CardType.Artifact), inGraveyard, owned))),
    )

    // CR 614.1a (the loss replaced), 108.3 (permanents you own, whoever controls them), 701.24a, 119.5
    @Test
    fun mirrorOfSecondDawns() = card(
        name = "Mirror of Second Dawns",
        cost = "{5}",
        type = "Artifact",
        text = "If you would lose the game, instead shuffle your hand, your graveyard, and all permanents you own into your library, then draw seven cards " +
            "and your life total becomes 20.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.LoseGame(PlayerFilter.You), instead = Instructions(steps = listOf(
            Step.Do(Effect.Move(Objects.Each(allOf(ObjectFilter.Or(listOf(ObjectFilter.InZone(Zone.Hand), inGraveyard,
                ObjectFilter.Category(ObjectCategory.Permanent))), owned)), Destination(Zone.Library))),
            Step.Do(Effect.Shuffle(Players.You)),
            drawCards(7),
            Step.Do(Effect.SetLife(Players.You, Value.Fixed(20))),
        )))),
    )

    // CR 118.12a (that opponent may pay as it resolves), 603.10a (who controlled the permanent last), 110.2a (under your control)
    @Test
    fun titheArchfiend() = card(
        name = "Tithe Archfiend",
        cost = "{4}{U}{B}{B}{R}",
        type = "Creature — Demon",
        pt = "7/7",
        text = "Whenever a permanent an opponent controls is put into a graveyard, put that card onto the battlefield under your control unless that " +
            "opponent pays 3 life.",
    ) parsesTo abilities(
        triggered(
            Trigger.On(EventPattern.ZoneChange(allOf(ObjectFilter.Category(ObjectCategory.Permanent), ObjectFilter.ControlledBy(PlayerFilter.Opponent)),
                from = Zone.Battlefield, to = Zone.Graveyard)),
            Step.Pay(Cost(listOf(CostPart.PayLife(Value.Fixed(3)))), payer = Players.EventPlayer, bind = "paid"),
            Step.If(Condition.Not(Condition.Did("paid")), then = listOf(
                Step.Do(Effect.Move(Objects.EventObject(EventRole.After), Destination(Zone.Battlefield, controller = Players.You))))),
        ),
    )

    // CR 611.2c, 613.4c; the duration covers both halves, and "other" is other than the target (CR 608.2c)
    @Test
    fun crestBenediction() = card(
        name = "Crest Benediction",
        cost = "{G}{W}",
        type = "Instant",
        text = "Until end of turn, target creature you control gets +3/+3 and other creatures you control get +1/+1.",
    ) parsesTo abilities(
        Ability.Spell(Instructions(
            targets = listOf(objectSlot("creature", allOf(creature, you))),
            steps = listOf(
                pump(Objects.Target("creature"), 3),
                pump(Objects.Each(allOf(ObjectFilter.Not(ObjectFilter.Is(Objects.Target("creature"))), creature, you)), 1),
            ),
        )),
    )
}
