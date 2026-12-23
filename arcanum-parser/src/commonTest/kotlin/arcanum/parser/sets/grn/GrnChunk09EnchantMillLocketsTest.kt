package arcanum.parser.sets.grn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** GRN chunk 09: Auras (enchant creature or land; pumps, can't block, can't attack, no untap, no activated abilities, a granted
 * mana ability), mill (a cast trigger targeting a player, each opponent, an activated ability), a graveyard shuffled back, and
 * the five Lockets (a mana ability and a hybrid-cost draw sharing one {T}). */
class GrnChunk09EnchantMillLocketsTest {
    private val eachOpp = Players.Each(PlayerFilter.Opponent)

    // CR 303.4a (enchant), 702.20a (vigilance), 613.4c
    @Test
    fun candlelightVigil() = card(
        name = "Lanternwatch Vow",
        cost = "{3}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +3/+2 and has vigilance.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(3, 2), has(Keyword.Vigilance), affects = enchanted),
    )

    // CR 702.8a (flash), 303.4a, 502.3 (doesn't untap)
    @Test
    fun captureSphere() = card(
        name = "Tidelock Orb",
        cost = "{3}{U}",
        type = "Enchantment — Aura",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            Enchant creature
            When this Aura enters, tap enchanted creature.
            Enchanted creature doesn't untap during its controller's untap step.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchant(creature),
        triggered(entersSelf, tapIt(enchanted)),
        static(Mechanic.DoesntUntap, affects = enchanted),
    )

    // CR 303.4a, 613.4c, 704.5f (a 2/2 dies with toughness 0)
    @Test
    fun deadWeight() = card(
        name = "Plumbweight Curse",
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

    /** Audit (unsure) "cant-be-activated(true)": a false alarm. `manaAbilities = true` means the prohibition covers its mana
     * abilities too: the text names all of its activated abilities and mana abilities are activated abilities (CR 605.1a);
     * only "unless they're mana abilities" leaves them out (Mediator's Detention, NEO chunk 06). Played in
     * GrnChunk09EnchantMillLocketsScenariosTest. */
    // CR 509.1a (can't block), 602.5 (can't be activated), 605.1a
    @Test
    fun demotion() = card(
        name = "Stripped of Rank",
        cost = "{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature can't block, and its activated abilities can't be activated.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(Mechanic.CantBlock(ObjectFilter.Any), Mechanic.CantBeActivated(manaAbilities = true), affects = enchanted),
    )

    // CR 508.1c, 509.1a
    @Test
    fun luminousBonds() = card(
        name = "Glowing Manacles",
        cost = "{2}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature can't attack or block.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), affects = enchanted),
    )

    // CR 613.4c, 509.1a
    @Test
    fun maniacalRage() = card(
        name = "Seething Madness",
        cost = "{1}{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+2 and can't block.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), Mechanic.CantBlock(ObjectFilter.Any), affects = enchanted),
    )

    // CR 303.4a (enchant land: any player's), 613.1f (the granted mana ability), 605.1a; the land's controller activates it (CR 602.2)
    @Test
    fun urbanUtopia() = card(
        name = "Garden District Bloom",
        cost = "{1}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant land
            When this Aura enters, draw a card.
            Enchanted land has "{T}: Add one mana of any color."
        """,
    ) parsesTo abilities(
        enchant(land),
        triggered(entersSelf, draw(1)),
        static(has(activated(cost(tap), add(ManaKind.Choose(n(1))))), affects = enchanted),
    )

    // CR 601.2i, 603.2 (the cast trigger resolves before the spell), 701.17a (mill), 105.2 (blue spell)
    @Test
    fun drownedSecrets() = card(
        name = "Sunken Whispers",
        cost = "{1}{U}",
        type = "Enchantment",
        text = "Whenever you cast a blue spell, target player mills two cards.",
    ) parsesTo abilities(
        triggered(youCast(ObjectFilter.OfColor(Color.Blue)), mill(2, Players.Target("player")), targets = listOf(targetPlayer)),
    )

    // CR 120.3 (damage to each opponent), 701.9a (discard), 701.17a (mill); each opponent in APNAP order (CR 101.4)
    @Test
    fun viciousRumors() = card(
        name = "Spiteful Gossip",
        cost = "{B}",
        type = "Sorcery",
        text = "Spiteful Gossip deals 1 damage to each opponent. Each opponent discards a card, then mills a card. You gain 1 life.",
    ) parsesTo abilities(
        spell(damage(1, eachOpponent), discard(1, eachOpp), mill(1, eachOpp), gainLife(1)),
    )

    // CR 701.17a; CR 701.24a (shuffle cards into a library: they move, then it is shuffled), 115.6 (up to five: zero is legal),
    // 602.2b (exiling it is part of the cost)
    @Test
    fun wandOfVertebrae() = card(
        name = "Rod of Knuckles",
        cost = "{1}",
        type = "Artifact",
        text = """
            {T}: Mill a card.
            {2}, {T}, Exile this artifact: Shuffle up to five target cards from your graveyard into your library.
        """,
    ) parsesTo abilities(
        activated(cost(tap), mill(1)),
        activated(cost(mana("{2}"), tap, CostPart.Exile(CostObjects.Self, from = Zone.Battlefield)),
            move(target("cards"), Zone.Library), shuffle,
            targets = listOf(slot("cards", inYourGraveyard(cardFilter), min = 0, max = 5))),
    )

    /** The Lockets: a mana ability and a hybrid-cost draw that both need {T} (CR 107.4e hybrid, 605.1a, 602.2b). */
    private fun locket(name: String, a: String, b: String) = card(
        name = name,
        cost = "{3}",
        type = "Artifact",
        text = """
            {T}: Add {$a} or {$b}.
            {$a/$b}{$a/$b}{$a/$b}{$a/$b}, {T}, Sacrifice this artifact: Draw two cards.
        """,
    ) parsesTo abilities(
        addEither(a, b),
        activated(cost(mana("{$a/$b}{$a/$b}{$a/$b}{$a/$b}"), tap, sacrificeSelf), draw(2)),
    )

    // CR 107.4e, 605.1a
    @Test
    fun borosLocket() = locket("Flamesun Pendant", "R", "W")

    // CR 107.4e, 605.1a
    @Test
    fun dimirLocket() = locket("Tidegrave Pendant", "U", "B")

    // CR 107.4e, 605.1a
    @Test
    fun golgariLocket() = locket("Rotbloom Pendant", "B", "G")

    // CR 107.4e, 605.1a
    @Test
    fun izzetLocket() = locket("Stormcoil Pendant", "U", "R")

    // CR 107.4e, 605.1a
    @Test
    fun selesnyaLocket() = locket("Meadowlight Pendant", "G", "W")
}
