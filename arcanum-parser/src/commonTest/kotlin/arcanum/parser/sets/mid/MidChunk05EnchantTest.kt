package arcanum.parser.sets.mid

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** MID chunk 05: Auras (CR 303.4), Curses (an Aura that enchants a player, CR 303.4e). Invented names, the real cards' oracle text. */
class MidChunk05EnchantTest {
    private val enchantedPlayer = Players.AttachedTo(Objects.Self)
    private val enchantPlayer = Keyword.Enchant(TargetKind.Players(PlayerFilter.Any))

    // CR 603.2 (checked as the spell is cast or copied), 601.2i, 707.10 (a copy of a spell is not cast); "them" is the enchanted player
    @Test
    fun curseOfBrokenOath() = card(
        name = "Curse of Broken Oath",
        cost = "{1}{R}",
        type = "Enchantment — Aura Curse",
        text = """
            Enchant player
            Whenever enchanted player casts a spell other than the first spell they cast each turn or copies a spell, this Aura deals 2 damage to them.
        """,
    ) parsesTo abilities(
        enchantPlayer,
        triggered(Trigger.On(listOf(
            EventPattern.Cast(not(ObjectFilter.NthSpellThisTurn(ObjectFilter.Any, 1)), PlayerFilter.Is(enchantedPlayer)),
            EventPattern.Copy(ObjectFilter.Any, PlayerFilter.Is(enchantedPlayer)))),
            damage(2, Recipients(players = Players.EventPlayer))),
    )

    private val enchantCreature = Keyword.Enchant(TargetKind.Objects(creature))
    private val chosenName = ObjectFilter.RememberedName("name")
    private val enchantedPlayerFilter = PlayerFilter.Is(enchantedPlayer)

    // CR 607.2d (the name chosen as it enters), 601.2f (more to cast: only the enchanted player's spells), 701.21a (a sacrifice; "If you do" only when
    // it was sacrificed), 303.4e
    @Test
    fun curseOfHushedWords() = card(
        name = "Curse of Hushed Words",
        cost = "{W}",
        type = "Enchantment — Aura Curse",
        text = """
            Enchant player
            As this Aura enters, choose a card name.
            Spells with the chosen name enchanted player casts cost {2} more to cast.
            Whenever enchanted player casts a spell with the chosen name, you may sacrifice this Aura. If you do, draw a card.
        """,
    ) parsesTo abilities(
        enchantPlayer,
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.AsEnters(listOf(
            Step.Choose(Choice.CardName(ObjectFilter.Any), bind = "name", chooser = Players.You, remember = true)))))),
        static(Mechanic.CostChange(and(spellFilter, chosenName, ObjectFilter.ControlledBy(enchantedPlayerFilter)),
            CostChange.More(ManaCost.parse("{2}")!!, n(1)))),
        triggered(on(EventPattern.Cast(and(spellFilter, chosenName), enchantedPlayerFilter)),
            Step.Pay(cost(sacrificeSelf), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), draw(1))),
    )

    // CR 303.4e, 608.2b (any number of targets: the Aura's player can't be one), 608.2h (the number of Curses counted as it resolves), 121.1
    @Test
    fun curseOfWatchfulEyes() = card(
        name = "Curse of Watchful Eyes",
        cost = "{4}{U}",
        type = "Enchantment — Aura Curse",
        text = """
            Enchant player
            At the beginning of enchanted player's upkeep, any number of target players other than that player each draw cards equal to the number of Curses attached to that player.
        """,
    ) parsesTo abilities(
        enchantPlayer,
        triggered(stepBegins(TurnStep.Upkeep, enchantedPlayerFilter),
            Step.Do(Effect.Draw(Players.Target("players"), count(and(sub("Curse"), ObjectFilter.Attached(toPlayers = enchantedPlayer))))),
            targets = listOf(TargetSlot("players", TargetKind.Players(PlayerFilter.Not(enchantedPlayerFilter)), min = n(0), max = null))),
    )

    // CR 701.21a (they sacrifice only what they control), 712.14a (returns transformed), 303.4f (attached to the target it returns attached to),
    // 603.10a (dies: a new object, CR 400.7)
    @Test
    fun grimStalker() = cardFaces(Layout.Transform,
        card(
            name = "Grim Stalker",
            cost = "{1}{B}",
            type = "Creature — Human Rogue",
            pt = "2/1",
            text = """
                This creature can't block.
                When this creature dies, return it to the battlefield transformed under your control attached to target creature or planeswalker an opponent controls.
            """,
        ) to abilities(
            static(Mechanic.CantBlock(ObjectFilter.Any)),
            triggered(diesSelf,
                Step.Do(Effect.Move(Objects.SelfAfter, Destination(Zone.Battlefield, controller = Players.You,
                    attachedTo = Recipients(objects = target("permanent")), transformed = true))),
                targets = listOf(slot("permanent", and(or(creature, ObjectFilter.Type(CardType.Planeswalker)), opponents)))),
        ),
        card(
            name = "Strangling Noose",
            cost = null,
            type = "Enchantment — Aura",
            colorIndicator = "B",
            text = """
                Enchant creature or planeswalker an opponent controls
                At the beginning of your upkeep, enchanted permanent's controller sacrifices a nonland permanent of their choice, then that player loses 1 life.
            """,
        ) to abilities(
            Keyword.Enchant(TargetKind.Objects(and(or(creature, ObjectFilter.Type(CardType.Planeswalker)), opponents))),
            triggered(yourUpkeep,
                Step.ForEach(Each.Players(Players.ControllerOf(enchanted)), bind = "player", together = true, steps = listOf(
                    Step.Choose(Choice.Objects(and(nonland, permanentFilter, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("player")))), n(1), n(1)),
                        bind = "sacrificed", chooser = Players.Bound("player")),
                    doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
                    loseLife(1, Players.Bound("player"))))),
        ),
    )

    // CR 613.1b (control), 702.20 (vigilance), 603.1 (the granted ability triggers for its controller: the enchanted creature's)
    @Test
    fun hearthsideCall() = card(
        name = "Hearthside Call",
        cost = "{2}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature has vigilance and "At the beginning of your end step, create a 1/1 white Human creature token."
        """,
    ) parsesTo abilities(
        enchantCreature,
        static(has(Keyword.Vigilance, triggered(yourEndStep, create(creatureToken("Human", listOf(Color.White), 1, 1)))), affects = enchanted),
    )

    // CR 118.8 (additional cost), 701.21a (sacrifice a creature the caster controls: the cost can only choose among them), 303.4, 613.1b
    @Test
    fun stolenFace() = card(
        name = "Stolen Face",
        cost = "{2}{U}{U}",
        type = "Enchantment — Aura",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Enchant creature
            You control enchanted creature.
            Enchanted creature gets +1/+1.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature)))), affects = Affected.Objects(Objects.Self)),
        enchantCreature,
        static(Mechanic.ControlledBy(Players.You), affects = enchanted),
        static(pt(1, 1), affects = enchanted),
    )

    // CR 603.4 (intervening if: enchanted creature as the Aura enters), 702.8 (flash)
    @Test
    fun wolfsheadHowl() = card(
        name = "Wolfshead Howl",
        cost = "{2}{G}",
        type = "Enchantment — Aura",
        text = """
            Flash
            Enchant creature
            When this Aura enters, if enchanted creature is a Wolf or Werewolf, untap that creature.
            Enchanted creature gets +2/+2 and has vigilance.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchantCreature,
        triggered(entersSelf, untapIt(enchanted), interveningIf = Condition.ObjectMatches(enchanted, or(sub("Wolf"), sub("Werewolf")))),
        static(pt(2, 2), has(Keyword.Vigilance), affects = enchanted),
    )

    // CR 613.4c (+2/-2: toughness 0 or less puts it in the graveyard, CR 704.5f)
    @Test
    fun burningBrand() = card(
        name = "Burning Brand",
        cost = "{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/-2.
        """,
    ) parsesTo abilities(
        enchantCreature,
        static(pt(2, -2), affects = enchanted),
    )

    // CR 603.4 (five or more cards in your graveyard as the Aura enters), 502.3 (doesn't untap during its controller's untap step)
    @Test
    fun lockedInTheCrypt() = card(
        name = "Locked in the Crypt",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, if there are five or more cards in your graveyard, tap enchanted creature.
            Enchanted creature doesn't untap during its controller's untap step.
        """,
    ) parsesTo abilities(
        enchantCreature,
        triggered(entersSelf, doing(Effect.Tap(enchanted)),
            interveningIf = Condition.Exists(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You)), atLeast = 5)),
        static(Mechanic.DoesntUntap, affects = enchanted),
    )

    // CR 603.10a (dies: looks back at the creature, its power as it last existed), 701.20 (look at the top X cards), 508.1; the granted ability triggers
    // for each other creature that dies
    @Test
    fun feedingGrowth() = card(
        name = "Feeding Growth",
        cost = "{1}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature has "Whenever another creature dies, put a +1/+1 counter on this creature."
            When enchanted creature dies, look at the top X cards of your library, where X is its power. Put one of those cards into your hand and the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        enchantCreature,
        static(has(triggered(dies(and(another, creature)), doing(Effect.PutCounters(Objects.Self, p1p1, n(1))))), affects = enchanted),
        triggered(dies(ObjectFilter.Is(enchanted)),
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, Value.Of(NumericProperty.Power, Objects.EventObject(EventRole.Before), Combine.Single), fromTop = true),
                players = Players.You, bind = "looked")),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("looked")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("looked"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
    )
}
