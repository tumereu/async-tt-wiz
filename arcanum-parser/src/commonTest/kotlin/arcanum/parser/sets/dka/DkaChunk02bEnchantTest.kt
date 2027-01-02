package arcanum.parser.sets.dka

import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.DamageOccurrence
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DKA chunk 02b: Auras on creatures (CR 303.4, 702.5a), and a creature that becomes one. */
class DkaChunk02bEnchantTest {
    private val seen: Objects = Objects.Bound("seen")
    private val chosen: Objects = Objects.Bound("chosen")

    // CR 608.2c-d: one choice to look, then none or one creature card; CR 401.4: the rest in an order of the player's choice, also when none is put
    @Test
    fun hailTheBrethren() = card(
        name = "Hail the Brethren",
        cost = "{3}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            At the beginning of your upkeep, you may look at the top five cards of your library. If you do, you may put a creature card that shares a creature type with enchanted creature from among them onto the battlefield, then you put the rest of those cards on the bottom of your library in any order.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(yourUpkeep, Step.May(listOf(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(5), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(and(creature, ObjectFilter.Shares(SharedQuality.CreatureType, enchanted)), n(0), n(1), from = seen),
                bind = "chosen", chooser = Players.You),
            doing(Effect.Move(chosen, Destination(Zone.Battlefield))),
            doing(Effect.Move(Objects.Except(seen, chosen), Destination(Zone.Library, libraryPosition = -1))),
        ), player = Players.You)),
    )

    // CR 603.2c: once for all the damage dealt at one time; CR 608.2c: "it" and "its" are the creature, not the Aura
    @Test
    fun bitterReflections() = card(
        name = "Bitter Reflections",
        cost = "{1}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Whenever enchanted creature is dealt damage, it deals that much damage to its controller.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(enchanted)), per = DamageOccurrence.Recipient)),
            damage(Value.EventAmount, Recipients(players = Players.ControllerOf(Objects.EventObject(EventRole.Object))),
                source = Objects.EventObject(EventRole.Object))),
    )

    // CR 602.2: the Aura's own ability, so its controller's
    @Test
    fun weightOfRemorse() = card(
        name = "Weight of Remorse",
        cost = "{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            {1}: Tap enchanted creature.
        """,
    ) parsesTo abilities(
        enchant(creature),
        activated(manaCost("{1}"), tapIt(enchanted)),
    )

    // CR 613.4c
    @Test
    fun dirgeOfTheDrownedCoast() = card(
        name = "Dirge of the Drowned Coast",
        cost = "{2}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets -13/-0.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(-13, 0), affects = enchanted),
    )

    // CR 509.3a: once for the creature blocking
    @Test
    fun grovesBlessing() = card(
        name = "Blessing of the Gray Grove",
        cost = "{2}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Whenever enchanted creature blocks, you gain 3 life.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(on(EventPattern.Block(ObjectFilter.Is(enchanted), ObjectFilter.Any)), gainLife(3)),
    )

    // CR 608.2c: attached only if it transformed; CR 109.5: the back face's "you" is the Aura's controller
    @Test
    fun hollowTrespasser() = cardFaces(Layout.Transform,
        card(
            name = "Hollow Trespasser",
            cost = "{3}{U}{U}",
            type = "Creature — Spirit",
            pt = "1/3",
            text = """
                Flying
                When this creature deals combat damage to a player, you may transform it. If you do, attach it to target creature that player controls.
            """,
        ) to abilities(
            Keyword.Flying,
            triggered(
                combatDamageToAPlayer,
                Step.Pay(steps = listOf(transformSelf), payer = Players.You, bind = "paid"),
                ifThen(Condition.Did("paid"), doing(Effect.Attach(Objects.Self, Recipients(target("creature"))))),
                targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.EventPlayer))))),
            ),
        ),
        card(
            name = "Hollow Occupation",
            cost = null,
            type = "Enchantment — Aura",
            text = """
                Enchant creature
                You control enchanted creature.
            """,
            colorIndicator = "U",
        ) to abilities(
            enchant(creature),
            static(Mechanic.ControlledBy(Players.You), affects = enchanted),
        ),
    )

    // CR 113.3, 702.8a: the granted ability is the creature's, so "this creature" is it
    @Test
    fun spursOfTheCrimsonKeep() = card(
        name = "Spurs of the Crimson Keep",
        cost = "{1}{R}",
        type = "Enchantment — Aura",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            Enchant creature
            Enchanted creature has "{1}{R}: This creature gets +2/+0 until end of turn."
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchant(creature),
        static(has(activated(manaCost("{1}{R}"), pump(Objects.Self, 2, 0))), affects = enchanted),
    )
}
