package arcanum.parser.sets.rix

import arcanum.api.CardType
import arcanum.api.Condition
import arcanum.api.DamageTo
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Rivals of Ixalan (RIX) chunk 07: damage, destroying, discarding, untapping, drawing and gained abilities. The invented names
 * carry the oracle text of Fanatical Firebrand, Mutiny, Raging Regisaur, Reckless Rage, Shake the Foundations, Angrath's Fury,
 * Cleansing Ray, Dinosaur Hunter, Ravenous Chupacabra, Arterial Flow, Famished Paladin, Champion of Dusk, Seafloor Oracle,
 * Crashing Tide, Kitesail Corsair, Stampeding Horncrest and Sun-Crested Pterodon.
 */
class RixChunk07DamageDestroyDrawAbilitiesTest {
    /** "as long as you control a <type>" / "if you control a <type>" */
    private fun youControlA(type: String): Condition = Condition.Exists(and(sub(type), you), 1)
    private fun youControlAnother(type: String): Condition = Condition.Exists(and(another, sub(type), you), 1)

    // CR 602.2b, 702.10c (haste: its {T} ability at once), 120.3
    @Test
    fun rowdyFirebrand() = card(
        name = "Rowdy Firebrand",
        cost = "{R}",
        type = "Creature — Goblin Pirate",
        pt = "1/1",
        text = """
            Haste (This creature can attack and {T} as soon as it comes under your control.)
            {T}, Sacrifice this creature: It deals 1 damage to any target.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        activated(cost(tap, sacrificeSelf), damage(1, toAny), targets = listOf(anyTarget)),
    )

    // CR 115.1, 120.3: "that player" is the first target's controller, and the first target is the damage's source
    @Test
    fun decksideMutiny() = card(
        name = "Deckside Mutiny",
        cost = "{R}",
        type = "Sorcery",
        text = "Target creature an opponent controls deals damage equal to its power to another target creature that player controls.",
    ) parsesTo abilities(
        spell(damage(power(target("creature")), toObjects(target("second creature")), source = target("creature")),
            targets = listOf(
                slot("creature", creatureOpponentControls),
                TargetSlot("second creature",
                    TargetKind.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.ControllerOf(target("creature")))))),
                    min = n(1), max = n(1), distinctFrom = listOf("creature")),
            )),
    )

    // CR 508.1m, 120.3
    @Test
    fun snarlingRegisaur() = card(
        name = "Snarling Regisaur",
        cost = "{2}{R}{G}",
        type = "Creature — Dinosaur",
        pt = "4/4",
        text = "Whenever this creature attacks, it deals 1 damage to any target.",
    ) parsesTo abilities(
        triggered(attacksSelf, damage(1, toAny), targets = listOf(anyTarget)),
    )

    // CR 601.2c: both targets are needed; CR 608.2c: one instruction, so both are dealt damage at the same time
    @Test
    fun heedlessFury() = card(
        name = "Heedless Fury",
        cost = "{R}",
        type = "Instant",
        text = "Heedless Fury deals 4 damage to target creature you don't control and 2 damage to target creature you control.",
    ) parsesTo abilities(
        spell(
            doing(Effect.DealDamage(toObjects(target("creature")), n(4), Objects.Self,
                also = listOf(DamageTo(toObjects(target("second creature")), n(2))))),
            targets = listOf(slot("creature", and(creature, notYours)), slot("second creature", creatureYouControl))),
    )

    // CR 120.3, 702.9a, 121.1
    @Test
    fun rockTheFoundations() = card(
        name = "Rock the Foundations",
        cost = "{2}{R}",
        type = "Instant",
        text = """
            Rock the Foundations deals 1 damage to each creature without flying.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(damage(1, toObjects(Objects.Each(and(creature, not(kw(Keyword.Flying)))))), draw(1)),
    )

    // CR 701.8a, 120.3, 701.23a (the library is shuffled only if it was searched)
    @Test
    fun varkassFury() = card(
        name = "Varkas's Fury",
        cost = "{3}{B}{R}",
        type = "Sorcery",
        text = "Destroy target creature. Varkas's Fury deals 3 damage to target player or planeswalker. You may search your library and/or graveyard for a card named Varkas, Horned Buccaneer, reveal it, and put it into your hand. If you search your library this way, shuffle.",
    ) parsesTo abilities(
        spell(
            destroy(target("creature")),
            damage(3, toAny.copy(target = "player or planeswalker")),
            Step.May(listOf(
                doing(Effect.Search(Players.You, ObjectFilter.Named("Varkas, Horned Buccaneer"), max = n(1), reveal = true,
                    zones = listOf(Zone.Library, Zone.Graveyard), bind = "found", searcher = Players.You, zonesChosen = true)),
                move(Objects.Bound("found"), Zone.Hand),
                ifThen(Condition.Searched("found", Zone.Library), shuffle),
            ), player = Players.You),
            targets = listOf(
                slot("creature", creature),
                TargetSlot("player or planeswalker", TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Any),
                    min = n(1), max = n(1)),
            )),
    )

    // CR 700.2, 701.8a; CR 109.2: "Vampire" is a Vampire permanent
    @Test
    fun purgingRay() = card(
        name = "Purging Ray",
        cost = "{1}{W}",
        type = "Sorcery",
        text = """
            Choose one —
            • Destroy target Vampire.
            • Destroy target enchantment.
        """,
    ) parsesTo abilities(
        modal(
            mode(destroy(target("Vampire")), targets = listOf(slot("Vampire", sub("Vampire")))),
            mode(destroy(target("enchantment")), targets = listOf(slot("enchantment", enchantment))),
        ),
    )

    // CR 603.2, 701.8a: any damage, combat or not
    @Test
    fun saurianHunter() = card(
        name = "Saurian Hunter",
        cost = "{1}{B}",
        type = "Creature — Human Pirate",
        pt = "2/2",
        text = "Whenever this creature deals damage to a Dinosaur, destroy that creature.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(source = ObjectFilter.Is(Objects.Self), to = RecipientFilter(sub("Dinosaur")))),
            destroy(Objects.EventObject(EventRole.Object))),
    )

    // CR 603.6a, 701.8a
    @Test
    fun gluttonousChupacabra() = card(
        name = "Gluttonous Chupacabra",
        cost = "{2}{B}{B}",
        type = "Creature — Beast Horror",
        pt = "2/2",
        text = "When this creature enters, destroy target creature an opponent controls.",
    ) parsesTo abilities(
        triggered(entersSelf, destroy(target("creature")), targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 701.9, 608.2c (the condition is checked after the discard), 119.3
    @Test
    fun venousFlow() = card(
        name = "Venous Flow",
        cost = "{1}{B}{B}",
        type = "Sorcery",
        text = "Each opponent discards two cards. If you control a Vampire, each opponent loses 2 life and you gain 2 life.",
    ) parsesTo abilities(
        spell(
            discard(2, Players.Each(PlayerFilter.Opponent)),
            ifThen(youControlA("Vampire"), loseLife(2, Players.Each(PlayerFilter.Opponent)), gainLife(2)),
        ),
    )

    // CR 502.3, 603.2
    @Test
    fun starvingPaladin() = card(
        name = "Starving Paladin",
        cost = "{1}{W}",
        type = "Creature — Vampire Knight",
        pt = "3/3",
        text = """
            This creature doesn't untap during your untap step.
            Whenever you gain life, untap this creature.
        """,
    ) parsesTo abilities(
        static(Mechanic.DoesntUntap),
        triggered(on(EventPattern.GainLife(PlayerFilter.You)), untapIt(Objects.Self)),
    )

    // CR 603.6a, 107.3i, 608.2h
    // CR 107.3i, 608.2h: one X, counted once: what it counts is named before the first instruction with it
    @Test
    fun championOfNightfall() = card(
        name = "Champion of Nightfall",
        cost = "{3}{B}{B}",
        type = "Creature — Vampire Knight",
        pt = "4/4",
        text = "When this creature enters, you draw X cards and you lose X life, where X is the number of Vampires you control.",
    ) parsesTo abilities(
        Value.Count(Objects.Bound("counted")).let { x ->
            triggered(entersSelf, Step.Bind(Objects.Each(and(sub("Vampire"), you)), "counted"), doing(Effect.Draw(Players.You, x)), doing(Effect.LoseLife(Players.You, x)))
        },
    )

    // CR 510.2, 603.2c: one trigger for each Merfolk that dealt damage
    @Test
    fun abyssalReefOracle() = card(
        name = "Abyssal Reef Oracle",
        cost = "{2}{U}{U}",
        type = "Creature — Merfolk Wizard",
        pt = "2/3",
        text = "Whenever a Merfolk you control deals combat damage to a player, draw a card.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(and(sub("Merfolk"), you), RecipientFilter(players = PlayerFilter.Any), combat = true)), draw(1)),
    )

    // CR 702.8a, 601.3e, 400.3, 121.1
    @Test
    fun breakingTide() = card(
        name = "Breaking Tide",
        cost = "{2}{U}",
        type = "Sorcery",
        text = """
            This spell has flash as long as you control a Merfolk.
            Return target creature to its owner's hand.
            Draw a card.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Flash), condition = youControlA("Merfolk")),
        spell(move(target("creature"), Zone.Hand), draw(1), targets = listOf(slot("creature", creature))),
    )

    // CR 611.3a, 508.1k
    @Test
    fun topsailCorsair() = card(
        name = "Topsail Corsair",
        cost = "{1}{U}",
        type = "Creature — Human Pirate",
        pt = "2/1",
        text = "This creature has flying as long as it's attacking.",
    ) parsesTo abilities(
        static(has(Keyword.Flying), condition = Condition.ObjectMatches(Objects.Self, attacking)),
    )

    // CR 611.3a, 702.10b
    @Test
    fun chargingHorncrest() = card(
        name = "Charging Horncrest",
        cost = "{4}{R}",
        type = "Creature — Dinosaur",
        pt = "4/4",
        text = "This creature has haste as long as you control another Dinosaur.",
    ) parsesTo abilities(
        static(has(Keyword.Haste), condition = youControlAnother("Dinosaur")),
    )

    // CR 611.3a, 702.20b
    @Test
    fun sunlitPterodon() = card(
        name = "Sunlit Pterodon",
        cost = "{4}{W}",
        type = "Creature — Dinosaur",
        pt = "2/5",
        text = """
            Flying
            This creature has vigilance as long as you control another Dinosaur.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(has(Keyword.Vigilance), condition = youControlAnother("Dinosaur")),
    )
}
