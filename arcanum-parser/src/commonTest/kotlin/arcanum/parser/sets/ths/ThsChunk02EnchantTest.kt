package arcanum.parser.sets.ths

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** THS chunk 02: the Auras (CR 303.4, 702.5). The invented names carry the oracle text of the real cards. */
class ThsChunk02EnchantTest {
    /** The enchanted creature as the trigger's object ("it" of an attack trigger). */
    private val attacker = Objects.EventObject(EventRole.Object)

    /** "Whenever enchanted creature attacks, put a +1/+1 counter on it. Then if it has three or more +1/+1 counters on it, sacrifice this Aura." */
    private val counterThenSacrificeAtThree = triggered(
        on(EventPattern.Attack(ObjectFilter.Is(enchanted))),
        counters(attacker),
        ifThen(Condition.ObjectMatches(attacker, ObjectFilter.HasCounter(p1p1, atLeast = 3)), sacrificeIt),
    )
    private val sacrificed = on(EventPattern.Sacrifice(ObjectFilter.Is(Objects.Self)))
    private val whenThisEntersDraw = triggered(entersSelf, draw(1))

    // ---- When enchanted creature dies

    // CR 603.10a, 608.2h: the creature's controller as it last existed, not the Aura's (CR 303.4e)
    @Test
    fun loomAlreadyCut() = card(
        name = "Loom Already Cut",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, draw a card.
            When enchanted creature dies, its controller draws a card.
        """,
    ) parsesTo abilities(
        enchant(creature),
        whenThisEntersDraw,
        triggered(dies(ObjectFilter.Is(enchanted)), draw(1, Players.ControllerOf(Objects.EventObject(EventRole.Before)))),
    )

    // CR 400.7f, 400.7j, 603.7: "that creature" is the permanent the dead creature's card came back as; "this card" is the Aura's card in the graveyard
    @Test
    fun boonOfUndyingBreath() = card(
        name = "Boon of Undying Breath",
        cost = "{2}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When enchanted creature dies, return that card to the battlefield under its owner's control. Return this card to the battlefield attached to that creature at the beginning of the next end step.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(
            dies(ObjectFilter.Is(enchanted)),
            move(Objects.EventObject(EventRole.After), Zone.Battlefield, postBind = "returned", controller = Players.OwnerOf(Objects.EventObject(EventRole.After))),
            delayed(nextEndStep, doing(Effect.Move(Objects.SelfAfter,
                Destination(Zone.Battlefield, attachedTo = Recipients(objects = Objects.Bound("returned")))))),
        ),
    )

    // ---- What the enchanted permanent is or has

    // CR 305.7: the five types are added, nothing is replaced
    @Test
    fun arborQueensNearness() = card(
        name = "Arbor Queen's Nearness",
        cost = "{1}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant land
            When this Aura enters, draw a card.
            Enchanted land is every basic land type in addition to its other types.
        """,
    ) parsesTo abilities(
        enchant(land),
        whenThisEntersDraw,
        static(Mechanic.SetTypes(addSubtypes = listOf("Plains", "Island", "Swamp", "Mountain", "Forest").map { SubtypeRef.Literal(Subtype(it)) }), affects = enchanted),
    )

    // CR 509.1b, 701.22a
    @Test
    fun rivuletShape() = card(
        name = "Rivulet Shape",
        cost = "{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature can't be blocked.
            Whenever enchanted creature attacks, scry 1. (Look at the top card of your library. You may put that card on the bottom.)
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(Mechanic.CantBeBlocked, affects = enchanted),
        triggered(on(EventPattern.Attack(ObjectFilter.Is(enchanted))), scry(1)),
    )

    // CR 613.4c
    @Test
    fun markedByHelion() = card(
        name = "Marked by Helion",
        cost = "{1}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, draw a card.
            Enchanted creature gets +0/+2.
        """,
    ) parsesTo abilities(
        enchant(creature),
        whenThisEntersDraw,
        static(pt(0, 2), affects = enchanted),
    )

    // CR 613.4c
    @Test
    fun brandOfTheScourge() = card(
        name = "Brand of the Scourge",
        cost = "{1}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, draw a card.
            Enchanted creature gets +1/+0.
        """,
    ) parsesTo abilities(
        enchant(creature),
        whenThisEntersDraw,
        static(pt(1, 0), affects = enchanted),
    )

    // CR 113.10, 201.5: "this creature" in the granted ability is the creature that has it
    @Test
    fun wyrmhideMantle() = card(
        name = "Wyrmhide Mantle",
        cost = "{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, draw a card.
            Enchanted creature has "{R}: This creature gets +1/+0 until end of turn."
        """,
    ) parsesTo abilities(
        enchant(creature),
        whenThisEntersDraw,
        static(has(activated(manaCost("{R}"), pump(Objects.Self, 1, 0))), affects = enchanted),
    )

    // CR 702.8a, 613.4c
    @Test
    fun thicketbornInvocation() = card(
        name = "Thicketborn Invocation",
        cost = "{2}{G}",
        type = "Enchantment — Aura",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            Enchant creature
            Enchanted creature gets +2/+2.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchant(creature),
        static(pt(2, 2), affects = enchanted),
    )

    // CR 702.19, 702.10
    @Test
    fun heraldsSwiftness() = card(
        name = "Herald's Swiftness",
        cost = "{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature has trample and haste.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(has(Keyword.Trample, Keyword.Haste), affects = enchanted),
    )

    // CR 602.5, 605.1a: mana abilities are activated abilities, so they are covered
    @Test
    fun addersCaress() = card(
        name = "Adder's Caress",
        cost = "{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets -1/-1, and its activated abilities can't be activated.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(-1, -1), Mechanic.CantBeActivated(manaAbilities = true), affects = enchanted),
    )

    // CR 702.5a (only a Mountain its controller controls), 610.3
    @Test
    fun shackledToTheCrag() = card(
        name = "Shackled to the Crag",
        cost = "{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant Mountain you control
            When this Aura enters, exile target creature an opponent controls until this Aura leaves the battlefield. (That creature returns under its owner's control.)
        """,
    ) parsesTo abilities(
        enchant(and(sub("Mountain"), you)),
        triggered(entersSelf, doing(Effect.Move(target("creature"), Destination(Zone.Exile), untilLeaves = Objects.Self)),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // ---- The Trials: a counter at each attack, sacrificed at three (CR 608.2c: "it" is the creature; CR 603.2, 701.21a: then their own trigger)

    // CR 701.9b
    @Test
    fun trialOfErebron() = card(
        name = "Trial of Erebron",
        cost = "{1}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Whenever enchanted creature attacks, put a +1/+1 counter on it. Then if it has three or more +1/+1 counters on it, sacrifice this Aura.
            When you sacrifice this Aura, target player discards two cards.
        """,
    ) parsesTo abilities(
        enchant(creature),
        counterThenSacrificeAtThree,
        triggered(sacrificed, discard(2, Players.Target("player")), targets = listOf(targetPlayer)),
    )

    // CR 119.3
    @Test
    fun trialOfHelion() = card(
        name = "Trial of Helion",
        cost = "{1}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Whenever enchanted creature attacks, put a +1/+1 counter on it. Then if it has three or more +1/+1 counters on it, sacrifice this Aura.
            When you sacrifice this Aura, you gain 10 life.
        """,
    ) parsesTo abilities(
        enchant(creature),
        counterThenSacrificeAtThree,
        triggered(sacrificed, gainLife(10)),
    )

    // CR 701.23b
    @Test
    fun trialOfNylessa() = card(
        name = "Trial of Nylessa",
        cost = "{1}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Whenever enchanted creature attacks, put a +1/+1 counter on it. Then if it has three or more +1/+1 counters on it, sacrifice this Aura.
            When you sacrifice this Aura, search your library for up to two basic land cards, put them onto the battlefield tapped, then shuffle.
        """,
    ) parsesTo abilities(
        enchant(creature),
        counterThenSacrificeAtThree,
        triggered(sacrificed, search(basicLand(), max = 2), move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle),
    )

    // CR 115.4, 113.7a: the Aura is the source, as it last existed
    @Test
    fun trialOfPyrrhon() = card(
        name = "Trial of Pyrrhon",
        cost = "{1}{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Whenever enchanted creature attacks, put a +1/+1 counter on it. Then if it has three or more +1/+1 counters on it, sacrifice this Aura.
            When you sacrifice this Aura, it deals 3 damage to any target.
        """,
    ) parsesTo abilities(
        enchant(creature),
        counterThenSacrificeAtThree,
        triggered(sacrificed, damage(3, toAny), targets = listOf(anyTarget)),
    )

    // CR 121.2
    @Test
    fun trialOfThalassia() = card(
        name = "Trial of Thalassia",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Whenever enchanted creature attacks, put a +1/+1 counter on it. Then if it has three or more +1/+1 counters on it, sacrifice this Aura.
            When you sacrifice this Aura, draw two cards.
        """,
    ) parsesTo abilities(
        enchant(creature),
        counterThenSacrificeAtThree,
        triggered(sacrificed, draw(2)),
    )
}
