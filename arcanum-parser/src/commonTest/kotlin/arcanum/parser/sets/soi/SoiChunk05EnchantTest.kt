package arcanum.parser.sets.soi

import arcanum.api.Ability
import arcanum.api.AttackTarget
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Shadows over Innistrad chunk 05: Auras (CR 303.4), one of them a Curse (CR 702.5d) that a creature becomes as it dies, with spells that cost less
 * when they target the creature or the enchanted player (CR 601.2f).
 */
class SoiChunk05EnchantTest {
    /** "Spells [caster] cast that target … cost {1} less to cast.": once for the spell, whichever of its targets it is (CR 115.9b, 601.2f). */
    private fun costOneLess(caster: PlayerFilter, targeting: ObjectFilter.Targets): Ability = static(Mechanic.CostChange(
        and(spellFilter, ObjectFilter.ControlledBy(caster), targeting), CostChange.Less(ManaCost.parse("{1}")!!, n(1))))

    // CR 601.2f, 115.9b (spells that target it); 712.11a, 303.4b (it returns with its back face up, attached to the player the ability targets);
    // 400.7 (a new object); 119.3 (the player whose upkeep it is loses the life, the Curse's controller gains it)
    @Test
    fun blightedHagwife() = cardFaces(Layout.Transform,
        card(
            name = "Blighted Hagwife",
            cost = "{3}{B}",
            type = "Creature — Human Shaman",
            pt = "4/2",
            text = """
                Spells your opponents cast that target this creature cost {1} less to cast.
                When this creature dies, return it to the battlefield transformed under your control attached to target opponent.
            """,
        ) to abilities(
            costOneLess(PlayerFilter.Opponent, ObjectFilter.Targets(objects = Objects.Self)),
            triggered(diesSelf,
                doing(Effect.Move(Objects.SelfAfter, Destination(Zone.Battlefield, controller = Players.You,
                    attachedTo = Recipients(players = Players.Target("opponent")), transformed = true))),
                targets = listOf(targetOpponent)),
        ),
        card(
            name = "Creeping Misfortune",
            cost = null,
            type = "Enchantment — Aura Curse",
            text = """
                Enchant player
                Spells you cast that target enchanted player cost {1} less to cast.
                At the beginning of enchanted player's upkeep, that player loses 1 life and you gain 1 life.
            """,
            colorIndicator = "B",
        ) to abilities(
            enchantPlayer,
            costOneLess(PlayerFilter.You, ObjectFilter.Targets(players = enchantedPlayer)),
            triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Is(enchantedPlayer)), loseLife(1, Players.EventPlayer), gainLife(1)),
        ),
    )

    // CR 508.1c, 509.1b (can't attack, can't block), 701.27a (can't transform); 701.3a (attach), 602.5b (once each turn), 602.5d (as a sorcery)
    @Test
    fun shackledInMoonlight() = card(
        name = "Shackled in Moonlight",
        cost = "{2}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature can't attack, block, or transform.
            Sacrifice another permanent: Attach this Aura to target creature. Activate only as a sorcery and only once each turn.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), Mechanic.CantTransform, affects = enchanted),
        activated(cost(sacrificeA(and(another, permanentFilter))),
            doing(Effect.Attach(Objects.Self, Recipients(objects = target("creature")))),
            targets = listOf(slot("creature", creature)), rules = asSorcery.copy(perTurn = 1)),
    )

    // CR 613.4c
    @Test
    fun leadenShroud() = card(
        name = "Leaden Shroud",
        cost = "{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets -2/-2.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(-2, -2), affects = enchanted),
    )

    // CR 613.4c, 611.3a (the condition is about the enchanted creature, all the time), 702.19a
    @Test
    fun stablemastersLessons() = card(
        name = "Stablemaster's Lessons",
        cost = "{3}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +3/+3.
            As long as enchanted creature is a Human, it has trample.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(3, 3), affects = enchanted),
        static(has(Keyword.Trample), affects = enchanted, condition = Condition.ObjectMatches(enchanted, sub("Human"))),
    )

    // CR 602.1a (discarding is the cost), 400.3 (to its owner's hand); the ability is the Aura's (CR 303.4e)
    @Test
    fun phantomPinions() = card(
        name = "Phantom Pinions",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +1/+1 and has flying.
            Discard a card: Return enchanted creature to its owner's hand.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(1, 1), has(Keyword.Flying), affects = enchanted),
        activated(cost(discardACard), move(enchanted, Zone.Hand)),
    )

    // CR 113.6m (it moves this card out of the graveyard, so it works only there: the engine reads that from the effect), 303.4f, 602.5d
    @Test
    fun gryffRidersGrace() = card(
        name = "Gryff-Rider's Grace",
        cost = "{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +1/+0 and has flying.
            {3}{W}: Return this card from your graveyard to the battlefield attached to target creature. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(1, 0), has(Keyword.Flying), affects = enchanted),
        activated(manaCost("{3}{W}"),
            doing(Effect.Move(Objects.Self, Destination(Zone.Battlefield, attachedTo = Recipients(objects = target("creature"))))),
            targets = listOf(slot("creature", creature)), rules = asSorcery),
    )

    // CR 613.4c, 109.5 ("you" is the Aura's controller), 702.7a
    @Test
    fun stubbornHope() = card(
        name = "Stubborn Hope",
        cost = "{2}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +1/+1 for each creature you control.
            As long as enchanted creature is a Human, it has first strike.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(Mechanic.ModifyPowerToughness(count(creatureYouControl), count(creatureYouControl)), affects = enchanted),
        static(has(Keyword.FirstStrike), affects = enchanted, condition = Condition.ObjectMatches(enchanted, sub("Human"))),
    )

    // CR 508.4 (what the token attacks is its controller's choice), 511.2, 603.7b ("at end of combat" once)
    @Test
    fun litanyOfSaintVoren() = card(
        name = "Litany of Saint Voren",
        cost = "{1}{W}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature has "Whenever this creature attacks, create a 4/4 white Angel creature token with flying that's tapped and attacking. Exile that token at end of combat."
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(has(triggered(attacksSelf,
            Step.Do(Effect.CreateToken(creatureToken("Angel", listOf(Color.White), 4, 4, abilities = listOf(Keyword.Flying)), n(1), Players.You,
                tapped = true, attacking = AttackTarget.Chosen, bind = "token")),
            delayed(stepBegins(TurnStep.EndOfCombat, PlayerFilter.Any), move(Objects.Bound("token"), Zone.Exile)),
        )), affects = enchanted),
    )

    // CR 702.35a, 613.4c
    @Test
    fun witlessFury() = card(
        name = "Witless Fury",
        cost = "{1}{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+2.
            Madness {1}{R} (If you discard this card, discard it into exile. When you do, cast it for its madness cost or put it into your graveyard.)
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), affects = enchanted),
        Keyword.Madness(manaCost("{1}{R}")),
    )

    // CR 508.1d (a requirement), 603.10a (it looks back: the Aura may leave at the same time), 400.7, 712.11a
    @Test
    fun itchBeneathTheSkin() = cardFaces(Layout.Transform,
        card(
            name = "Itch Beneath the Skin",
            cost = "{R}",
            type = "Enchantment — Aura",
            text = """
                Enchant creature
                Enchanted creature attacks each combat if able.
                When enchanted creature dies, return this card to the battlefield transformed under your control.
            """,
        ) to abilities(
            enchant(creature),
            static(Mechanic.MustAttack(), affects = enchanted),
            triggered(dies(ObjectFilter.Is(enchanted)),
                doing(Effect.Move(Objects.SelfAfter, Destination(Zone.Battlefield, controller = Players.You, transformed = true)))),
        ),
        card(
            name = "Shed-Skin Horror",
            cost = null,
            type = "Creature — Insect Horror",
            pt = "3/4",
            colorIndicator = "R",
        ) to abilities(),
    )

    // CR 603.6a, 701.26a (tap), 502.3 (it doesn't untap in its controller's untap step)
    @Test
    fun pinnedByDreams() = card(
        name = "Pinned by Dreams",
        cost = "{3}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, tap enchanted creature.
            Enchanted creature doesn't untap during its controller's untap step.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, tapIt(enchanted)),
        static(Mechanic.DoesntUntap, affects = enchanted),
    )

    // CR 702.8a, 613.4c, 702.7a
    @Test
    fun bitterGrudge() = card(
        name = "Bitter Grudge",
        cost = "{3}{R}",
        type = "Enchantment — Aura",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            Enchant creature
            Enchanted creature gets +3/+0 and has first strike.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchant(creature),
        static(pt(3, 0), has(Keyword.FirstStrike), affects = enchanted),
    )

    // CR 701.16a (investigate), 605.1a (a mana ability the land has); "two mana of any one color" is one color chosen for both
    @Test
    fun strangerootGrove() = card(
        name = "Strangeroot Grove",
        cost = "{2}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant land
            When this Aura enters, investigate. (Create a Clue token. It's an artifact with "{2}, Sacrifice this token: Draw a card.")
            Enchanted land has "{T}: Add two mana of any one color."
        """,
    ) parsesTo abilities(
        enchant(land),
        triggered(entersSelf, investigate()),
        static(has(activated(cost(tap), Step.Do(Effect.AddMana(ManaProduction(anyOneColor(2)), Players.You)))), affects = enchanted),
    )
}
