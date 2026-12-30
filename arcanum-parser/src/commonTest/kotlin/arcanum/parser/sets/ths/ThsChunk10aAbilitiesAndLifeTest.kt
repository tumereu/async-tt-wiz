package arcanum.parser.sets.ths

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** THS chunk 10a: abilities given to creatures you control, life gained and lost. */
class ThsChunk10aAbilitiesAndLifeTest {
    private val eachOfYours = Objects.Each(creatureYouControl)

    // ---- Abilities given

    // CR 702.10, 701.21a, 111.4, 205.1b: the token has all three card types
    @Test
    fun hammerOfTheForgeFather() = card(
        name = "Hammer of the Forge Father",
        cost = "{1}{R}{R}",
        type = "Legendary Enchantment Artifact",
        text = """
            Creatures you control have haste.
            {2}{R}, {T}, Sacrifice a land: Create a 3/3 colorless Golem enchantment artifact creature token.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Haste), affects = eachOfYours),
        activated(cost(mana("{2}{R}"), tap, sacrificeA(land)),
            create(creatureToken("Golem", emptyList(), 3, 3, types = listOf(CardType.Enchantment, CardType.Artifact, CardType.Creature)))),
    )

    // CR 508.3a, 603.2: "it" is the Minotaur that attacked
    @Test
    fun kragmoorWarcaller() = card(
        name = "Kragmoor Warcaller",
        cost = "{3}{B}{R}",
        type = "Creature — Minotaur Warrior",
        pt = "2/3",
        text = """
            Minotaur creatures you control have haste.
            Whenever a Minotaur you control attacks, it gets +2/+0 until end of turn.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Haste), affects = Objects.Each(and(sub("Minotaur"), creature, you))),
        triggered(on(EventPattern.Attack(and(sub("Minotaur"), you))), pump(Objects.EventObject(EventRole.Object), 2, 0)),
    )

    // CR 113.3b, 113.7: "this creature" is the Human that has the ability
    @Test
    fun titanOfUndyingFlame() = card(
        name = "Titan of Undying Flame",
        cost = "{5}{R}",
        type = "Creature — Giant",
        pt = "5/6",
        text = "Each Human creature you control has \"{R}, {T}: This creature deals 1 damage to any target.\"",
    ) parsesTo abilities(
        static(has(activated(cost(mana("{R}"), tap), damage(1, toAny), targets = listOf(anyTarget))),
            affects = Objects.Each(and(sub("Human"), creature, you))),
    )

    // CR 603.7a, 614.1a, 611.2a: haste and the replacement last as long as the creature is there; CR 602.5d: only as a sorcery
    @Test
    fun scourgeOfTheUnderworldsLord() {
        val returned = Objects.Bound("returned")
        card(
            name = "Scourge of the Underworld's Lord",
            cost = "{2}{B}{B}",
            type = "Legendary Enchantment Artifact",
            text = """
                Creatures you control have lifelink.
                {2}{B}{B}, {T}: Return target creature card from your graveyard to the battlefield. It gains haste. Exile it at the beginning of the next end step. If it would leave the battlefield, exile it instead of putting it anywhere else. Activate only as a sorcery.
            """,
        ) parsesTo abilities(
            static(has(Keyword.Lifelink), affects = eachOfYours),
            activated(cost(mana("{2}{B}{B}"), tap),
                move(target("card"), Zone.Battlefield, postBind = "returned"),
                doing(Effect.ApplyMechanics(listOf(has(Keyword.Haste)), Affected.Objects(returned), Duration.Indefinitely)),
                delayed(nextEndStep, move(returned, Zone.Exile, postBind = "exiled")),
                doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(
                    EventPattern.ZoneChange(ObjectFilter.Is(returned), from = Zone.Battlefield, notTo = Zone.Exile),
                    modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))), affects = null, duration = Duration.Indefinitely)),
                targets = listOf(slot("card", inYourGraveyard(creature))), rules = asSorcery),
        )
    }

    // ---- Life

    // CR 121.2: cards are drawn one at a time, so the ability triggers for each; CR 702.8a, 702.9, 702.19
    @Test
    fun dawnrimChimera() = card(
        name = "Dawnrim Chimera",
        cost = "{2}{G}{U}",
        type = "Creature — Chimera",
        pt = "3/2",
        text = """
            Flash
            Flying, trample
            Whenever you draw a card, you gain 1 life.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Flying,
        Keyword.Trample,
        triggered(on(EventPattern.Draw(PlayerFilter.You)), gainLife(1)),
    )

    // CR 603.4: an intervening "if"
    @Test
    fun lagonnaTrailElder() = card(
        name = "Lagonna-Trail Elder",
        cost = "{2}{W}",
        type = "Creature — Centaur Advisor",
        pt = "3/2",
        text = "When this creature enters, if you control an enchantment, you gain 3 life.",
    ) parsesTo abilities(
        triggered(entersSelf, gainLife(3), interveningIf = Condition.Exists(and(enchantment, you), atLeast = 1)),
    )

    // CR 700.5, 119.3
    @Test
    fun discipleOfTheGreenHuntress() = card(
        name = "Disciple of the Green Huntress",
        cost = "{2}{G}{G}",
        type = "Creature — Centaur Archer",
        pt = "3/3",
        text = "When this creature enters, you gain life equal to your devotion to green. (Each {G} in the mana costs of permanents you control counts toward your devotion to green.)",
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.GainLife(Players.You, Value.Devotion(listOf(Color.Green), Players.You)))),
    )

    // CR 119.3, 102.1: you too
    @Test
    fun bloodtitheHarpy() = card(
        name = "Bloodtithe Harpy",
        cost = "{2}{B}",
        type = "Creature — Harpy",
        pt = "2/1",
        text = """
            Flying
            When this creature enters, each player loses 1 life.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, loseLife(1, Players.Each(PlayerFilter.Any))),
    )
}
