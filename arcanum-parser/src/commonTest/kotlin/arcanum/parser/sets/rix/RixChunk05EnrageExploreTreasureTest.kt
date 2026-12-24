package arcanum.parser.sets.rix

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.DamageOccurrence
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TokenSpec
import arcanum.api.Trigger
import arcanum.api.Zone
import arcanum.api.Affected
import arcanum.api.Duration
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Rivals of Ixalan (RIX) chunk 05: Enrage, explore and Treasure. The invented names carry the oracle text of Cacophodon, Frilled
 * Deathspitter, Imperial Ceratops, Needletooth Raptor, Overgrown Armasaur, Polyraptor, Siegehorn Ceratops, Silverclad Ferocidons,
 * Trapjaw Tyrant, Enter the Unknown, Jadelight Ranger, Path of Discovery, Tomb Robber, Hornswoggle and Pirate's Pillage.
 */
class RixChunk05EnrageExploreTreasureTest {
    /** Enrage — "Whenever this creature is dealt damage": one trigger per damage event it is dealt (CR 207.2c, 603.2c, 120.3). */
    private val enrage: Trigger =
        on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self)), per = DamageOccurrence.Recipient))
    private fun enraged(vararg steps: Step, targets: List<TargetSlot> = emptyList()) =
        triggered(enrage, *steps, targets = targets, abilityWord = "Enrage")
    private fun explore(objects: Objects): Step = Step.Do(Effect.Action(KeywordAction.Explore(objects)))
    private val exploreReminder = "(Reveal the top card of your library. Put that card into your hand if it's a land. Otherwise, put a +1/+1 " +
        "counter on the creature, then put the card back or put it into your graveyard.)"
    private val targetOpposingCreature = listOf(slot("creature", creatureOpponentControls))

    // CR 207.2c, 701.26b (untap target permanent)
    @Test
    fun rousingBellowsaur() = card(
        name = "Rousing Bellowsaur",
        cost = "{3}{G}",
        type = "Creature — Dinosaur",
        pt = "2/5",
        text = "Enrage — Whenever this creature is dealt damage, untap target permanent.",
    ) parsesTo abilities(
        enraged(untapIt(target("permanent")), targets = listOf(slot("permanent", permanentFilter))),
    )

    // CR 115.4 ("target opponent or planeswalker": a player or a planeswalker), 120.3
    @Test
    fun crestedVenomspitter() = card(
        name = "Crested Venomspitter",
        cost = "{2}{R}",
        type = "Creature — Dinosaur",
        pt = "3/2",
        text = "Enrage — Whenever this creature is dealt damage, it deals 2 damage to target opponent or planeswalker.",
    ) parsesTo abilities(
        enraged(damage(2, Recipients(target = "opponent or planeswalker")),
            targets = listOf(TargetSlot("opponent or planeswalker", TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Opponent),
                min = n(1), max = n(1)))),
    )

    // CR 207.2c, 119.1 (life gain)
    @Test
    fun gildedHornfrill() = card(
        name = "Gilded Hornfrill",
        cost = "{4}{W}",
        type = "Creature — Dinosaur",
        pt = "3/5",
        text = "Enrage — Whenever this creature is dealt damage, you gain 2 life.",
    ) parsesTo abilities(
        enraged(gainLife(2)),
    )

    // CR 120.3, 115.1 (a target creature an opponent controls)
    @Test
    fun barbtoothStalker() = card(
        name = "Barbtooth Stalker",
        cost = "{3}{R}",
        type = "Creature — Dinosaur",
        pt = "2/2",
        text = "Enrage — Whenever this creature is dealt damage, it deals 5 damage to target creature an opponent controls.",
    ) parsesTo abilities(
        enraged(damage(5, toObjects(target("creature"))), targets = targetOpposingCreature),
    )

    // CR 111.1, 111.4 (a defined creature token)
    @Test
    fun mossbackPlodder() = card(
        name = "Mossback Plodder",
        cost = "{3}{G}{G}",
        type = "Creature — Dinosaur",
        pt = "4/4",
        text = "Enrage — Whenever this creature is dealt damage, create a 1/1 green Saproling creature token.",
    ) parsesTo abilities(
        enraged(create(creatureToken("Saproling", listOf(Color.Green), 1, 1))),
    )

    // CR 707.2, 111.10 (a token copy of this creature; it has Enrage too)
    @Test
    fun endlessClawpack() = card(
        name = "Endless Clawpack",
        cost = "{6}{G}{G}",
        type = "Creature — Dinosaur",
        pt = "5/5",
        text = "Enrage — Whenever this creature is dealt damage, create a token that's a copy of this creature.",
    ) parsesTo abilities(
        enraged(create(TokenSpec.CopyOf(Objects.Self))),
    )

    // CR 122.1, 704.5g: the counters go on the creature dealt the damage (this one); it must survive the damage to get them
    @Test
    fun rampartHorncrest() = card(
        name = "Rampart Horncrest",
        cost = "{G}{W}",
        type = "Creature — Dinosaur",
        pt = "2/2",
        text = "Enrage — Whenever this creature is dealt damage, put two +1/+1 counters on it. (It must survive the damage to get the counters.)",
    ) parsesTo abilities(
        enraged(counters(Objects.EventObject(EventRole.Object), 2)),
    )

    // CR 701.21a, 101.4 (each opponent chooses one of their permanents, all are sacrificed at once)
    @Test
    fun ironhideTyrannos() = card(
        name = "Ironhide Tyrannos",
        cost = "{5}{R}{R}",
        type = "Creature — Dinosaur",
        pt = "8/5",
        text = "Enrage — Whenever this creature is dealt damage, each opponent sacrifices a permanent of their choice.",
    ) parsesTo abilities(
        enraged(Step.ForEach(arcanum.api.Each.Players(Players.Each(PlayerFilter.Opponent)), bind = "opponent", together = true, steps = listOf(
            Step.Choose(arcanum.api.Choice.Objects(and(permanentFilter, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("opponent")))), n(1), n(1)),
                bind = "sacrificed", chooser = Players.Bound("opponent")),
            Step.Do(Effect.Sacrifice(Objects.Bound("sacrificed")))))),
    )

    // CR 610.3: exiled until this creature leaves the battlefield
    @Test
    fun snapmawWarden() = card(
        name = "Snapmaw Warden",
        cost = "{3}{W}{W}",
        type = "Creature — Dinosaur",
        pt = "5/5",
        text = "Enrage — Whenever this creature is dealt damage, exile target creature an opponent controls until this creature leaves the battlefield.",
    ) parsesTo abilities(
        enraged(Step.Do(Effect.Move(target("creature"), Destination(Zone.Exile), untilLeaves = Objects.Self)), targets = targetOpposingCreature),
    )

    // CR 701.44a (explore), 305.2 (an additional land play this turn)
    @Test
    fun intoTheVerdantDeep() = card(
        name = "Into the Verdant Deep",
        cost = "{G}",
        type = "Sorcery",
        text = """
            Target creature you control explores. $exploreReminder
            You may play an additional land this turn.
        """,
    ) parsesTo abilities(
        spell(
            explore(target("creature")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.ExtraLandPlays(1)), Affected.Players(Players.You), Duration.EndOfTurn)),
            targets = listOf(slot("creature", creatureYouControl)),
        ),
    )

    // CR 701.44a, 701.44b: it explores, then explores again
    @Test
    fun emeraldTrailseeker() = card(
        name = "Emerald Trailseeker",
        cost = "{1}{G}{G}",
        type = "Creature — Merfolk Scout Ranger",
        pt = "2/1",
        text = "When this creature enters, it explores, then it explores again. (Reveal the top card of your library. Put that card into your hand " +
            "if it's a land. Otherwise, put a +1/+1 counter on this creature, then put the card back or put it into your graveyard. Then repeat this process.)",
    ) parsesTo abilities(
        triggered(entersSelf, Step.Repeat(n(2), listOf(explore(Objects.Self)))),
    )

    // CR 701.44a, 603.6a: the creature that entered explores
    @Test
    fun trailOfWonders() = card(
        name = "Trail of Wonders",
        cost = "{3}{G}",
        type = "Enchantment",
        text = "Whenever a creature you control enters, it explores. $exploreReminder",
    ) parsesTo abilities(
        triggered(enters(creatureYouControl), explore(Objects.EventObject(EventRole.After))),
    )

    // CR 702.111a (menace), 602.1, 701.44a
    @Test
    fun cryptPilferer() = card(
        name = "Crypt Pilferer",
        cost = "{2}{B}",
        type = "Creature — Human Pirate",
        pt = "1/1",
        text = """
            Menace
            {1}, Discard a card: This creature explores. $exploreReminder
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        activated(cost(mana("{1}"), discardACard), explore(Objects.Self)),
    )

    // CR 701.6a, 111.10a: counter, then you create a Treasure
    @Test
    fun bamboozlingGambit() = card(
        name = "Bamboozling Gambit",
        cost = "{2}{U}",
        type = "Instant",
        text = "Counter target creature spell. You create a Treasure token. (It's an artifact with \"{T}, Sacrifice this token: Add one mana of any color.\")",
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), createTreasure(), targets = listOf(slot("spell", and(creature, spellFilter)))),
    )

    // CR 601.2f, 118.8a (discard as an additional cost), 111.10a
    @Test
    fun corsairsPlunder() = card(
        name = "Corsair's Plunder",
        cost = "{3}{R}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, discard a card.
            Draw two cards and create two Treasure tokens. (They're artifacts with "{T}, Sacrifice this token: Add one mana of any color.")
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(discardACard))),
        spell(draw(2), createTreasure(n(2))),
    )
}
