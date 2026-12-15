package arcanum.parser.sets.thb

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** Chunk 08a: damage to up to three targets that then can't block, an increase to devotion, block triggers that draw for or exile the
 * blocker, an opponent exiling a card you reveal and casting it, an exile until a target enchantment leaves, a Saga exiling an opponent's
 * graveyard, and a creature returning as an Aura. The invented names carry the oracle text of the real cards. */
class ThbChunk08aEffectsTest {
    // CR 120.3 (1 damage to each), 115.1 + 601.2c (up to three targets); 608.2b + 509.1b (the targets still legal can't block this turn)
    @Test
    fun shroudOfCinders() = card(
        name = "Shroud of Cinders",
        cost = "{3}{R}",
        type = "Sorcery",
        text = "Shroud of Cinders deals 1 damage to each of up to three target creatures. Those creatures can't block this turn.",
    ) parsesTo abilities(
        spell(
            damage(1, toObjects(target("creatures"))),
            untilEndOfTurn(target("creatures"), Mechanic.CantBlock(attackers = ObjectFilter.Any)),
            targets = listOf(slot("creatures", creature, min = 0, max = 3)),
        ),
    )

    // CR 700.5a (an effect that modifies devotion), 605.1a (a mana ability), 608.2c (the condition checked as it resolves: a God, a Demigod,
    // or a legendary enchantment you control)
    @Test
    fun shrineOfThePantheon() = card(
        name = "Shrine of the Pantheon",
        cost = "{3}",
        type = "Artifact",
        text = """
            Your devotion to each color and each combination of colors is increased by one.
            {T}: Add one mana of any color. If you control a God, a Demigod, or a legendary enchantment, you gain 1 life.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.DevotionIncrease(1)),
        activated(cost(tap),
            add(anyOneColor(1)),
            Step.If(Condition.Exists(and(or(sub("God"), sub("Demigod"), and(legendary, enchantment)), you), atLeast = 1), then = listOf(gainLife(1)))),
    )

    // CR 509.1c (a requirement to block), 509.3c (once for each blocking creature), 608.2h (that creature's controller)
    @Test
    fun nessianTusker() = card(
        name = "Nessian Tusker",
        cost = "{3}{G}{G}",
        type = "Creature — Boar",
        pt = "10/6",
        text = """
            All creatures able to block this creature do so.
            Whenever this creature becomes blocked by a creature, that creature's controller draws a card.
        """,
    ) parsesTo abilities(
        static(Mechanic.MustBlock(ObjectFilter.Is(Objects.Self)), affects = Objects.Each(creature)),
        triggered(on(EventPattern.BecomesBlocked(ObjectFilter.Is(Objects.Self), creature, perBlocker = true)),
            draw(1, Players.ControllerOf(Objects.EventObject(EventRole.OtherCombatant)))),
    )

    // CR 701.20a (reveal), 608.2c (you choose the opponent, who chooses the card), 608.2g + 601.2 (that opponent may cast it as this resolves)
    @Test
    fun lureOfTheUnseen() = card(
        name = "Lure of the Unseen",
        cost = "{3}{B}{R}",
        type = "Sorcery",
        text = "Reveal the top six cards of your library. An opponent exiles a nonland card from among them, then you put the rest into your hand. That opponent may cast the exiled card without paying its mana cost.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(6), fromTop = true), bind = "revealed")),
            Step.Choose(Choice.Player(PlayerFilter.Opponent), bind = "opponent", chooser = Players.You),
            Step.Choose(Choice.Objects(nonland, n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.Bound("opponent")),
            move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
            move(Objects.Except(Objects.Bound("revealed"), Objects.Bound("exiled")), Zone.Hand),
            Step.May(listOf(doing(Effect.Cast(Objects.Bound("exiled"), PlayKind.Cast, withoutPaying = true, caster = Players.Bound("opponent")))),
                player = Players.Bound("opponent")),
        ),
    )

    // CR 606.3 (loyalty abilities); 610.3 + 610.3a (exiled until the target enchantment leaves; nothing exiled if it already left), 115.1
    // (two targets); 701.20a (reveal), 401.4 (the rest on the bottom in a random order)
    @Test
    fun kalixWeaverOfFate() = card(
        name = "Kalix, Weaver of Fate",
        cost = "{2}{G}{W}",
        type = "Legendary Planeswalker — Calix",
        loyalty = "4",
        text = """
            [+1]: Look at the top four cards of your library. You may reveal an enchantment card from among them and put that card into your hand. Put the rest on the bottom of your library in a random order.
            [−3]: Exile target creature or enchantment you don't control until target enchantment you control leaves the battlefield.
            [−7]: Return all enchantment cards from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        loyalty(1,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(4), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(enchantment, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            Step.Do(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
        loyalty(-3,
            Step.Do(Effect.Move(target("permanent"), Destination(Zone.Exile), untilLeaves = target("enchantment"))),
            targets = listOf(slot("permanent", and(or(creature, enchantment), ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))),
                slot("enchantment", and(enchantment, you)))),
        loyalty(-7, move(Objects.Each(inYourGraveyard(enchantment)), Zone.Battlefield)),
    )

    // CR 714.2b (chapter abilities); 701.20a + 701.9b (a chosen card discarded); 406.2 (the target opponent's graveyard exiled)
    @Test
    fun dreadOfTheChampion() = card(
        name = "Dread of the Champion",
        cost = "{2}{B}",
        type = "Enchantment — Saga",
        text = """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
            I — Destroy target creature an opponent controls with power 2 or less.
            II — Target opponent reveals their hand. You choose a noncreature, nonland card from it. That player discards that card.
            III — Exile target opponent's graveyard.
        """,
    ) parsesTo abilities(
        chapter(1, destroy(target("creature")),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Opponent), power(Comparison.AtMost, 2))))),
        chapter(2,
            doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "revealed")),
            Step.Choose(Choice.Objects(and(not(creature), nonland), n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
            doing(Effect.Discard(Players.Target("opponent"), n(1), ObjectFilter.Any, objects = Objects.Bound("chosen"))),
            targets = listOf(targetOpponent)),
        chapter(3,
            move(Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), Zone.Exile),
            targets = listOf(targetOpponent)),
    )

    // CR 509.3c (once for each blocking creature), 610.3 (exiled until this creature leaves the battlefield), 506.4 (removed from combat)
    @Test
    fun graspingTitan() = card(
        name = "Grasping Titan",
        cost = "{5}{W}",
        type = "Creature — Giant",
        pt = "5/7",
        text = """
            Vigilance
            Whenever this creature becomes blocked by a creature, exile that creature until this creature leaves the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(on(EventPattern.BecomesBlocked(ObjectFilter.Is(Objects.Self), creature, perBlocker = true)),
            Step.Do(Effect.Move(Objects.EventObject(EventRole.OtherCombatant), Destination(Zone.Exile), untilLeaves = Objects.Self))),
    )

    // CR 603.6c + 603.10a (dies trigger), 400.7 (the card in the graveyard returns); 205.1a (only an Aura enchantment), 613.1f + 613.7 (it loses
    // its other abilities, keeping the two it gains), 303.4f (attached as it enters to a creature its controller controls)
    @Test
    fun bronzewardLion() = card(
        name = "Bronzeward Lion",
        cost = "{G}{W}",
        type = "Creature — Cat",
        pt = "3/3",
        text = """
            {G}{W}: This creature gains indestructible until end of turn.
            When this creature dies, return it to the battlefield. It's an Aura enchantment with enchant creature you control and "{G}{W}: Enchanted creature gains indestructible until end of turn," and it loses all other abilities.
        """,
    ) parsesTo abilities(
        activated(manaCost("{G}{W}"), gains(Objects.Self, Keyword.Indestructible)),
        triggered(diesSelf, Step.Do(Effect.Move(Objects.EventObject(EventRole.After), Destination(Zone.Battlefield, entersAs = listOf(
            Mechanic.SetTypes(add = listOf(CardType.Enchantment), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Aura"))), replaceTypes = true,
                replaceSubtypes = true),
            Mechanic.LoseAbilities(),
            has(enchant(creatureYouControl),
                activated(manaCost("{G}{W}"), gains(Objects.AttachedTo(Objects.Self), Keyword.Indestructible))),
        ))))),
    )
}
