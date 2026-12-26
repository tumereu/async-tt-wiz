package arcanum.parser.sets.emn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Eldritch Moon chunk 08: Auras (CR 303.4, 702.5) and modal spells with escalate (CR 702.120). */
class EmnChunk08EnchantEscalateTest {
    private val escalateText = "(Pay this cost for each mode chosen beyond the first.)"
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val creatureSlot = slot("creature", creature)
    private fun escalate(cost: String) = Keyword.Escalate(manaCost(cost))
    private fun creaturesOf(player: String) =
        Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target(player)))))
    private fun modalSpell(vararg options: Mode) = Ability.Spell(Instructions(modes = modes(*options, min = 1, max = options.size)))

    // ---- Auras

    // CR 613.4c
    @Test
    fun boonOfTheHollowTide() = card(
        name = "Boon of the Hollow Tide",
        cost = "{2}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +3/-3.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(3, -3), affects = enchanted),
    )

    // CR 508.1c, 509.1b; 608.2h (what it enchanted as it was sacrificed)
    @Test
    fun gaggingFetters() = card(
        name = "Gagging Fetters",
        cost = "{2}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature can't attack or block.
            {3}{W}{W}, Sacrifice this Aura: Exile enchanted creature.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), affects = enchanted),
        activated(cost(mana("{3}{W}{W}"), sacrificeSelf), move(enchanted, Zone.Exile)),
    )

    // CR 610.3
    @Test
    fun creedUnshaken() = card(
        name = "Creed Unshaken",
        cost = "{3}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature you control
            When this Aura enters, exile target creature an opponent controls until this Aura leaves the battlefield.
            Enchanted creature gets +2/+2.
        """,
    ) parsesTo abilities(
        enchant(creatureYouControl),
        triggered(entersSelf, doing(Effect.Move(target("creature"), Destination(Zone.Exile), untilLeaves = Objects.Self)),
            targets = listOf(slot("creature", creatureOpponentControls))),
        static(pt(2, 2), affects = enchanted),
    )

    // CR 205.1a: no new subtype is named, so replaceSubtypes replaces none and a land keeps its land types (as
    // EmnChunk08EnchantScenariosTest plays); 613.1d-f
    @Test
    fun buriedInTheMoonstone() = card(
        name = "Buried in the Moonstone",
        cost = "{2}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature, land, or planeswalker
            Enchanted permanent is a colorless land with "{T}: Add {C}" and loses all other card types and abilities.
        """,
    ) parsesTo abilities(
        enchant(or(creature, land, planeswalker)),
        static(
            Mechanic.SetTypes(add = listOf(CardType.Land), replaceTypes = true, replaceSubtypes = true),
            Mechanic.SetColors(emptyList()),
            Mechanic.LoseAbilities(),
            has(addOne("{C}")),
            affects = enchanted,
        ),
    )

    // CR 613.1f, 613.4c; "this creature" is the one that has the ability
    @Test
    fun vestmentOfTheLunarChoir() = card(
        name = "Vestment of the Lunar Choir",
        cost = "{1}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+2 and has "{1}, Sacrifice a permanent: This creature gains flying until end of turn."
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), has(activated(cost(mana("{1}"), sacrificeA(permanentFilter)), gains(Objects.Self, Keyword.Flying))), affects = enchanted),
    )

    // CR 702.10, 602.1a
    @Test
    fun oracularFever() = card(
        name = "Oracular Fever",
        cost = "{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature has haste and "{T}, Discard a card: Draw a card."
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(has(Keyword.Haste, activated(cost(tap, discardACard), draw(1))), affects = enchanted),
    )

    // CR 702.8a, 613.4c
    @Test
    fun suddenDevolution() = card(
        name = "Sudden Devolution",
        cost = "{U}",
        type = "Enchantment — Aura",
        text = """
            Flash
            Enchant creature
            Enchanted creature gets -X/-0, where X is the number of cards in your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchant(creature),
        static(Mechanic.ModifyPowerToughness(Value.Times(count(inYourGraveyard(cardFilter)), -1), n(0)), affects = enchanted),
    )

    // CR 603.6a, 111.3
    @Test
    fun bondOfTheWolfpack() = card(
        name = "Bond of the Wolfpack",
        cost = "{4}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, create a 2/2 green Wolf creature token.
            Enchanted creature gets +2/+2.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, create(creatureToken("Wolf", listOf(Color.Green), 2, 2))),
        static(pt(2, 2), affects = enchanted),
    )

    // ---- Escalate

    // CR 702.120a, 700.2; 701.21a (the opponent chooses among their own attacking creatures)
    @Test
    fun hallowedCompact() = card(
        name = "Hallowed Compact",
        cost = "{1}{W}",
        type = "Instant",
        text = """
            Escalate {2} $escalateText
            Choose one or more —
            • Target player gains 4 life.
            • Untap up to two target creatures.
            • Target opponent sacrifices an attacking creature of their choice.
        """,
    ) parsesTo abilities(
        escalate("{2}"),
        modalSpell(
            mode(gainLife(4, Players.Target("player")), targets = listOf(targetPlayer)),
            mode(untapIt(target("creature")), targets = listOf(slot("creature", creature, min = 0, max = 2))),
            mode(*sacrificesOfTheirChoice(Players.Target("opponent"), 1, and(attacking, creature)), targets = listOf(targetOpponent)),
        ),
    )

    // CR 702.120a, 611.2c
    @Test
    fun loanedGrace() = card(
        name = "Loaned Grace",
        cost = "{2}{W}",
        type = "Instant",
        text = """
            Escalate {1}{W} $escalateText
            Choose one or both —
            • Creatures you control get +2/+0 until end of turn.
            • Creatures you control get +0/+2 until end of turn.
        """,
    ) parsesTo abilities(
        escalate("{1}{W}"),
        modalSpell(
            mode(pump(Objects.Each(creatureYouControl), 2, 0)),
            mode(pump(Objects.Each(creatureYouControl), 0, 2)),
        ),
    )

    // CR 702.120a; 700.2c (each mode has its own target)
    @Test
    fun loanedSpite() = card(
        name = "Loaned Spite",
        cost = "{R}",
        type = "Instant",
        text = """
            Escalate {3} $escalateText
            Choose one or both —
            • Target creature gets +3/+0 until end of turn.
            • Target creature gains first strike until end of turn.
        """,
    ) parsesTo abilities(
        escalate("{3}"),
        modalSpell(
            mode(pump(target("creature"), 3, 0), targets = listOf(creatureSlot)),
            mode(gains(target("creature"), Keyword.FirstStrike), targets = listOf(creatureSlot)),
        ),
    )

    // CR 702.120a, 700.2c
    @Test
    fun loanedMalice() = card(
        name = "Loaned Malice",
        cost = "{B}",
        type = "Instant",
        text = """
            Escalate {2} $escalateText
            Choose one or both —
            • Target creature gets +1/+1 until end of turn.
            • Target creature gets -1/-1 until end of turn.
        """,
    ) parsesTo abilities(
        escalate("{2}"),
        modalSpell(
            mode(pump(target("creature"), 1, 1), targets = listOf(creatureSlot)),
            mode(pump(target("creature"), -1, -1), targets = listOf(creatureSlot)),
        ),
    )

    // CR 702.120a (a cost that isn't mana); 701.20a (the revealed hand is what "it" is)
    @Test
    fun sharedCruelty() = card(
        name = "Shared Cruelty",
        cost = "{1}{B}",
        type = "Sorcery",
        text = """
            Escalate—Discard a card. $escalateText
            Choose one or more —
            • Target opponent reveals their hand. You choose an instant or sorcery card from it. That player discards that card.
            • Target creature gets -2/-2 until end of turn.
            • Target opponent loses 2 life and you gain 2 life.
        """,
    ) parsesTo abilities(
        Keyword.Escalate(cost(discardACard)),
        modalSpell(
            mode(
                doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "revealed")),
                Step.Choose(Choice.Objects(or(instant, sorcery), n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
                doing(Effect.Discard(Players.Target("opponent"), n(1), ObjectFilter.Any, objects = Objects.Bound("chosen"))),
                targets = listOf(targetOpponent),
            ),
            mode(pump(target("creature"), -2, -2), targets = listOf(creatureSlot)),
            mode(loseLife(2, Players.Target("opponent")), gainLife(2), targets = listOf(targetOpponent)),
        ),
    )

    // CR 702.120a; 701.9: Discard.objects are the cards discarded, the whole hand whatever its count says (as
    // EmnChunk08EscalateScenariosTest plays), and "that many" counts them
    @Test
    fun sharedDefiance() = card(
        name = "Shared Defiance",
        cost = "{1}{R}{R}",
        type = "Sorcery",
        text = """
            Escalate {1} $escalateText
            Choose one or more —
            • Target player discards all the cards in their hand, then draws that many cards.
            • Shared Defiance deals 4 damage to target creature.
            • Shared Defiance deals 3 damage to target opponent or planeswalker.
        """,
    ) parsesTo abilities(
        escalate("{1}"),
        modalSpell(
            mode(
                doing(Effect.Discard(Players.Target("player"), n(1), ObjectFilter.Any,
                    objects = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player"))))), postBind = "discarded")),
                doing(Effect.Draw(Players.Target("player"), Value.Count(Objects.Bound("discarded")))),
                targets = listOf(targetPlayer),
            ),
            mode(damage(4, toObjects(target("creature"))), targets = listOf(creatureSlot)),
            mode(damage(3, Recipients(target = "opponent or planeswalker")), targets = listOf(TargetSlot("opponent or planeswalker",
                TargetKind.Either(planeswalker, PlayerFilter.Opponent), min = n(1), max = n(1)))),
        ),
    )

    // CR 702.120a, 701.26a: tapping a creature is the escalate cost (without {T}, so a creature that just came may be tapped, CR 302.6)
    @Test
    fun sharedLabor() = card(
        name = "Shared Labor",
        cost = "{1}{W}{W}",
        type = "Sorcery",
        text = """
            Escalate—Tap an untapped creature you control. $escalateText
            Choose one or more —
            • Destroy target creature with power 4 or greater.
            • Destroy target enchantment.
            • Put a +1/+1 counter on each creature target player controls.
        """,
    ) parsesTo abilities(
        Keyword.Escalate(cost(CostPart.TapObjects(CostObjects.Choose(creature, count = n(1))))),
        modalSpell(
            mode(destroy(target("creature")), targets = listOf(slot("creature", and(creature, power(Comparison.AtLeast, 4))))),
            mode(destroy(target("enchantment")), targets = listOf(slot("enchantment", enchantment))),
            mode(counters(creaturesOf("player")), targets = listOf(targetPlayer)),
        ),
    )

    // CR 702.120a; 115.1 (the player is the target, not the creatures)
    @Test
    fun untamedCompact() = card(
        name = "Untamed Compact",
        cost = "{2}{R}",
        type = "Instant",
        text = """
            Escalate {1} $escalateText
            Choose one or more —
            • Creatures target player controls gain trample until end of turn.
            • Untamed Compact deals 2 damage to target creature.
            • Untamed Compact deals 1 damage to each creature target opponent controls.
        """,
    ) parsesTo abilities(
        escalate("{1}"),
        modalSpell(
            mode(gains(creaturesOf("player"), Keyword.Trample), targets = listOf(targetPlayer)),
            mode(damage(2, toObjects(target("creature"))), targets = listOf(creatureSlot)),
            mode(damage(1, toObjects(creaturesOf("opponent"))), targets = listOf(targetOpponent)),
        ),
    )
}
