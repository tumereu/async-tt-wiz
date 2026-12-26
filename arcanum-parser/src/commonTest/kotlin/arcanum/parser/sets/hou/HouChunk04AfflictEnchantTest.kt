package arcanum.parser.sets.hou

import arcanum.api.AbilityKind
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * HOU chunk 04, afflict and Auras: the invented names carry the oracle text of Ammit Eternal, Eternal of Harsh Truths, Neheb, the Eternal,
 * Wildfire Eternal, Frontline Devastator, Khenra Eternal, Manticore Eternal, Merciless Eternal, Spellweaver Eternal, Desert's Hold, Fraying
 * Sanity, Overwhelming Splendor, Unquenchable Thirst, Saving Grace and Torment of Scarabs.
 */
class HouChunk04AfflictEnchantTest {
    /** "Whenever this creature attacks and isn't blocked": no creature is declared as a blocker for it (CR 509.3g). */
    private val attacksUnblocked = on(EventPattern.AttacksUnblocked(ObjectFilter.Is(Objects.Self)))

    /** "Enchant player" (CR 303.4a, 702.5a). */
    private val enchantPlayer = Keyword.Enchant(TargetKind.Players(PlayerFilter.Any))

    /** The player the Aura is attached to (CR 303.4e). */
    private val enchantedPlayer = Players.AttachedTo(Objects.Self)

    /** "if you control a Desert or there is a Desert card in your graveyard" (either one, CR 603.4). */
    private val desertCondition = Condition.Or(listOf(
        Condition.Exists(and(sub("Desert"), you), atLeast = 1),
        Condition.Exists(inYourGraveyard(sub("Desert")), atLeast = 1),
    ))

    // CR 702.130a (afflict: "Whenever this creature becomes blocked, defending player loses 3 life"), 601.2 (an opponent casts a spell), 122.1
    // (-1/-1 counters), 510.2 (combat damage to a player); "it" is this creature, whose -1/-1 counters, all of them, are removed (CR 122.1a)
    @Test
    fun devourerEternal() = card(
        name = "Devourer Eternal",
        cost = "{2}{B}",
        type = "Creature — Zombie Crocodile Demon",
        pt = "5/5",
        text = """
            Afflict 3 (Whenever this creature becomes blocked, defending player loses 3 life.)
            Whenever an opponent casts a spell, put a -1/-1 counter on this creature.
            Whenever this creature deals combat damage to a player, remove all -1/-1 counters from it.
        """,
    ) parsesTo abilities(
        Keyword.Afflict(3),
        triggered(on(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.Opponent)), counters(Objects.Self, 1, m1m1)),
        triggered(combatDamageToAPlayer,
            doing(Effect.RemoveCounters(Objects.Self, m1m1, Value.Of(NumericProperty.Counters(m1m1), Objects.Self, Combine.Single), bind = "removed"))),
    )

    // CR 702.130a, 509.3g (attacks and isn't blocked: no blockers declared for it), 121.1
    @Test
    fun eternalOfBitterLessons() = card(
        name = "Eternal of Bitter Lessons",
        cost = "{2}{U}",
        type = "Creature — Zombie Cleric",
        pt = "1/3",
        text = """
            Afflict 2 (Whenever this creature becomes blocked, defending player loses 2 life.)
            Whenever this creature attacks and isn't blocked, draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Afflict(2),
        triggered(attacksUnblocked, draw(1)),
    )

    // CR 702.130a, 505.1a (each of your postcombat main phases), 106.1, 119.3: one {R} for each 1 life all your opponents together have lost this
    // turn, counted as the ability resolves (CR 608.2h)
    @Test
    fun kheratTheUndying() = card(
        name = "Kherat, the Undying",
        cost = "{3}{R}{R}",
        type = "Legendary Creature — Zombie Minotaur Warrior",
        pt = "4/6",
        text = """
            Afflict 3 (Whenever this creature becomes blocked, defending player loses 3 life.)
            At the beginning of each of your postcombat main phases, add {R} for each 1 life your opponents have lost this turn.
        """,
    ) parsesTo abilities(
        Keyword.Afflict(3),
        triggered(stepBegins(TurnStep.PostcombatMain, PlayerFilter.You),
            add(ManaKind.Fixed(ManaCost.parse("{R}")!!, times = Value.EventsThisTurn(EventPattern.LoseLife(PlayerFilter.Opponent), Measure.Amount)))),
    )

    // CR 702.130a, 509.3g, 601.2a, 118.9 (cast without paying its mana cost while the ability resolves, timing ignored, CR 608.2g)
    @Test
    fun emberstormEternal() = card(
        name = "Emberstorm Eternal",
        cost = "{3}{R}",
        type = "Creature — Zombie Jackal Cleric",
        pt = "1/4",
        text = """
            Afflict 4 (Whenever this creature becomes blocked, defending player loses 4 life.)
            Whenever this creature attacks and isn't blocked, you may cast an instant or sorcery spell from your hand without paying its mana cost.
        """,
    ) parsesTo abilities(
        Keyword.Afflict(4),
        triggered(attacksUnblocked,
            doing(Effect.Cast(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))), PlayKind.Cast, withoutPaying = true,
                caster = Players.You, resultingSpell = or(instant, sorcery), upTo = 1))),
    )

    // CR 702.130a, 602.1 (an activated ability), 611.2a (until end of turn)
    @Test
    fun vanguardRavager() = card(
        name = "Vanguard Ravager",
        cost = "{3}{R}",
        type = "Creature — Zombie Minotaur Warrior",
        pt = "3/3",
        text = """
            Afflict 2 (Whenever this creature becomes blocked, defending player loses 2 life.)
            {1}{R}: This creature gets +1/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Afflict(2),
        activated(cost(mana("{1}{R}")), pump(Objects.Self, 1, 0)),
    )

    // CR 702.130a (afflict 1: one life when it becomes blocked)
    @Test
    fun jackalEternal() = card(
        name = "Jackal Eternal",
        cost = "{1}{B}",
        type = "Creature — Zombie Jackal Warrior",
        pt = "2/2",
        text = "Afflict 1 (Whenever this creature becomes blocked, defending player loses 1 life.)",
    ) parsesTo abilities(
        Keyword.Afflict(1),
    )

    // CR 702.130a, 508.1d (attacks each combat if able: an attack requirement)
    @Test
    fun chimeraEternal() = card(
        name = "Chimera Eternal",
        cost = "{3}{R}{R}",
        type = "Creature — Zombie Manticore",
        pt = "5/4",
        text = """
            Afflict 3 (Whenever this creature becomes blocked, defending player loses 3 life.)
            This creature attacks each combat if able.
        """,
    ) parsesTo abilities(
        Keyword.Afflict(3),
        static(Mechanic.MustAttack()),
    )

    // CR 702.130a, 602.1, 701.9a (discarding a card as a cost, CR 601.2h)
    @Test
    fun pitilessEternal() = card(
        name = "Pitiless Eternal",
        cost = "{2}{B}",
        type = "Creature — Zombie Cleric",
        pt = "2/2",
        text = """
            Afflict 2 (Whenever this creature becomes blocked, defending player loses 2 life.)
            {2}{B}, Discard a card: This creature gets +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Afflict(2),
        activated(cost(mana("{2}{B}"), discardACard), pump(Objects.Self, 2, 2)),
    )

    // CR 702.108a (prowess), 702.130a
    @Test
    fun runeweaverEternal() = card(
        name = "Runeweaver Eternal",
        cost = "{1}{U}",
        type = "Creature — Zombie Snake Wizard",
        pt = "2/1",
        text = """
            Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)
            Afflict 2 (Whenever this creature becomes blocked, defending player loses 2 life.)
        """,
    ) parsesTo abilities(
        Keyword.Prowess,
        Keyword.Afflict(2),
    )

    // CR 303.4a (enchant creature), 603.4 (an intervening if: a Desert you control, or a Desert card in your graveyard, as it triggers and as it
    // resolves), 508.1c / 509.1b (can't attack or block), 602.5 (its activated abilities can't be activated, mana abilities included)
    @Test
    fun dunesGrip() = card(
        name = "Dune's Grip",
        cost = "{2}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, if you control a Desert or there is a Desert card in your graveyard, you gain 3 life.
            Enchanted creature can't attack or block, and its activated abilities can't be activated.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, gainLife(3), interveningIf = desertCondition),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), Mechanic.CantBeActivated(manaAbilities = true), affects = enchanted),
    )

    // CR 303.4a, 303.4e (enchant player: the player it's attached to), 513.1 (each end step, every player's), 701.17a (mill); X is the number of cards
    // put into that player's graveyard this turn from any zone: cards go to their owner's graveyard (CR 400.3), a token isn't a card (CR 111.1), each
    // card once as the object it became (CR 400.7), counted as the ability resolves (CR 608.2h)
    @Test
    fun unravelingMind() = card(
        name = "Unraveling Mind",
        cost = "{2}{U}",
        type = "Enchantment — Aura Curse",
        text = """
            Enchant player
            At the beginning of each end step, enchanted player mills X cards, where X is the number of cards put into their graveyard from anywhere this turn.
        """,
    ) parsesTo abilities(
        enchantPlayer,
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any),
            doing(Effect.Mill(enchantedPlayer, Value.EventsThisTurn(EventPattern.ZoneChange(
                and(cardFilter, ObjectFilter.OwnedBy(PlayerFilter.Is(enchantedPlayer))), to = Zone.Graveyard), Measure.Objects)))),
    )

    // CR 303.4e; 613.1f (layer 6: lose all abilities), 613.4b (layer 7b: base power and toughness 1/1), each creature the enchanted player controls,
    // ones that come later too (CR 611.3a); 602.5, 605.1a, 606.3: that player can't activate any ability but mana abilities and loyalty abilities
    @Test
    fun crushingRadiance() = card(
        name = "Crushing Radiance",
        cost = "{6}{W}{W}",
        type = "Enchantment — Aura Curse",
        text = """
            Enchant player
            Creatures enchanted player controls lose all abilities and have base power and toughness 1/1.
            Enchanted player can't activate abilities that aren't mana abilities or loyalty abilities.
        """,
    ) parsesTo abilities(
        enchantPlayer,
        static(Mechanic.LoseAbilities(), Mechanic.SetPowerToughness(n(1), n(1)),
            affects = Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(enchantedPlayer))))),
        playerStatic(Mechanic.CantActivate(ObjectFilter.Not(ObjectFilter.Or(listOf(ObjectFilter.AbilityOf(kind = AbilityKind.Mana),
            ObjectFilter.AbilityOf(kind = AbilityKind.Loyalty))))), players = enchantedPlayer),
    )

    // CR 303.4a, 603.4 (intervening if), 701.26a (tap), 502.3 (doesn't untap during its controller's untap step)
    @Test
    fun endlessDrought() = card(
        name = "Endless Drought",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, if you control a Desert or there is a Desert card in your graveyard, tap enchanted creature.
            Enchanted creature doesn't untap during its controller's untap step.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, tapIt(enchanted), interveningIf = desertCondition),
        static(Mechanic.DoesntUntap, affects = enchanted),
    )

    // CR 702.8a (flash), 303.4a (enchant creature you control), 614.9 (a redirection, to you as well), 608.2h (the creature enchanted as the
    // ability resolves, fixed then), 611.2a (this turn), 613.4c (+0/+3)
    @Test
    fun guardingMercy() = card(
        name = "Guarding Mercy",
        cost = "{1}{W}",
        type = "Enchantment — Aura",
        text = """
            Flash
            Enchant creature you control
            When this Aura enters, all damage that would be dealt this turn to you and permanents you control is dealt to enchanted creature instead.
            Enchanted creature gets +0/+3.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchant(and(creature, you)),
        triggered(entersSelf,
            Step.Bind(enchanted, "redirectedTo"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(
                EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = and(permanentFilter, you), players = PlayerFilter.You)),
                modify = listOf(Modification.ChangeRecipient(Recipients(objects = Objects.Bound("redirectedTo")))))), null, Duration.EndOfTurn))),
        static(pt(0, 3), affects = enchanted),
    )

    // CR 303.4e (the enchanted player's upkeep, CR 503.1), 118.12a ("unless": that player may sacrifice a nonland permanent or discard a card, else
    // loses 3 life), 701.21a, 701.9a
    @Test
    fun plagueOfBeetles() = card(
        name = "Plague of Beetles",
        cost = "{3}{B}",
        type = "Enchantment — Aura Curse",
        text = """
            Enchant player
            At the beginning of enchanted player's upkeep, that player loses 3 life unless they sacrifice a nonland permanent of their choice or discard a card.
        """,
    ) parsesTo abilities(
        enchantPlayer,
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Is(enchantedPlayer)),
            Step.Pay(Cost(listOf(CostPart.OneOf(listOf(
                Cost(listOf(CostPart.Sacrifice(CostObjects.Choose(and(nonland, permanentFilter), count = n(1))))),
                Cost(listOf(discardACard)))))), bind = "paid", payer = Players.EventPlayer),
            Step.If(Condition.Not(Condition.Did("paid")), then = listOf(loseLife(3, Players.EventPlayer)))),
    )
}
