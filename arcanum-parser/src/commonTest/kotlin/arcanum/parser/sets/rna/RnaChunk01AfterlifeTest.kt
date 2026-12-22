package arcanum.parser.sets.rna

import arcanum.api.AbilityKind
import arcanum.api.CostChange
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** RNA chunk 01: Afterlife (CR 702.135) and the other abilities of the chunk's afterlife creatures. */
class RnaChunk01AfterlifeTest {
    private val spirit = creatureToken("Spirit", listOf(Color.White, Color.Black), 1, 1, abilities = listOf(Keyword.Flying))

    // CR 509.1a: one more creature to block than the rule's one; CR 702.135a
    @Test
    fun knightOfLaments() = card(
        name = "Knight of Laments", cost = "{4}{W}", type = "Creature — Human Knight", pt = "3/3",
        text = """
            This creature can block an additional creature each combat.
            Afterlife 1 (When this creature dies, create a 1/1 white and black Spirit creature token with flying.)
        """,
    ) parsesTo abilities(
        static(Mechanic.CanBlockAdditional(1)),
        Keyword.Afterlife(1),
    )

    // CR 601.2f: spells cost more only while it's your turn; CR 602.2a: an ability's controller is the player who activated it,
    // CR 602.2b: its cost rises the same way; CR 605.1a: mana abilities are activated abilities, kept out by "unless"
    @Test
    fun levyGatherer() = card(
        name = "Levy Gatherer", cost = "{1}{W}", type = "Creature — Human Soldier", pt = "2/1",
        text = """
            During your turn, spells your opponents cast cost {1} more to cast and abilities your opponents activate cost {1} more to activate unless they're mana abilities.
            Afterlife 1 (When this creature dies, create a 1/1 white and black Spirit creature token with flying.)
        """,
    ) parsesTo abilities(
        static(
            Mechanic.CostChange(and(spellFilter, opponents), CostChange.More(ManaCost.parse("{1}")!!, n(1))),
            Mechanic.CostChange(and(ObjectFilter.AbilityOf(kind = AbilityKind.Activated), not(ObjectFilter.AbilityOf(kind = AbilityKind.Mana)), opponents),
                CostChange.More(ManaCost.parse("{1}")!!, n(1))),
            condition = Condition.YourTurn,
        ),
        Keyword.Afterlife(1),
    )

    // CR 702.135a: afterlife 2 makes two Spirits
    @Test
    fun creditorsWagon() = card(
        name = "Creditors' Wagon", cost = "{5}{B}", type = "Creature — Thrull", pt = "5/3",
        text = "Afterlife 2 (When this creature dies, create two 1/1 white and black Spirit creature tokens with flying.)",
    ) parsesTo abilities(Keyword.Afterlife(2))

    // CR 702.20a, 702.135a
    @Test
    fun haughtyPlutocrat() = card(
        name = "Haughty Plutocrat", cost = "{W}{B}", type = "Creature — Human Cleric", pt = "2/1",
        text = """
            Vigilance
            Afterlife 1 (When this creature dies, create a 1/1 white and black Spirit creature token with flying.)
        """,
    ) parsesTo abilities(Keyword.Vigilance, Keyword.Afterlife(1))

    // CR 602.2, 601.2h: the sacrifice is part of the cost, of another creature that isn't a token (CR 111.1); CR 702.135a
    @Test
    fun knightOfTheFinalGasp() = card(
        name = "Knight of the Final Gasp", cost = "{5}{W}{B}", type = "Creature — Giant Knight", pt = "4/4",
        text = """
            {3}, Sacrifice another nontoken creature: Create a 1/1 white and black Spirit creature token with flying.
            Afterlife 3 (When this creature dies, create three 1/1 white and black Spirit creature tokens with flying.)
        """,
    ) parsesTo abilities(
        activated(cost(mana("{3}"), CostPart.Sacrifice(CostObjects.Choose(and(another, not(token), creature), count = n(1)))), create(spirit)),
        Keyword.Afterlife(3),
    )

    // CR 702.135a
    @Test
    fun acolyteOfIndenture() = card(
        name = "Acolyte of Indenture", cost = "{2}{W}", type = "Creature — Human Cleric", pt = "2/1",
        text = "Afterlife 2 (When this creature dies, create two 1/1 white and black Spirit creature tokens with flying.)",
    ) parsesTo abilities(Keyword.Afterlife(2))

    // CR 702.2b, 702.135a
    @Test
    fun syndicateBonebreaker() = card(
        name = "Syndicate Bonebreaker", cost = "{1}{B}", type = "Creature — Human Rogue", pt = "1/2",
        text = """
            Deathtouch
            Afterlife 1 (When this creature dies, create a 1/1 white and black Spirit creature token with flying.)
        """,
    ) parsesTo abilities(Keyword.Deathtouch, Keyword.Afterlife(1))

    // CR 510.2, 603.2: "that player" is the player dealt the combat damage, who chooses the card (CR 701.9b); CR 702.135a
    @Test
    fun basilicaExtortioners() = card(
        name = "Basilica Extortioners", cost = "{4}{B}", type = "Creature — Human Rogue", pt = "3/2",
        text = """
            Whenever this creature deals combat damage to a player, that player discards a card.
            Afterlife 2 (When this creature dies, create two 1/1 white and black Spirit creature tokens with flying.)
        """,
    ) parsesTo abilities(
        triggered(combatDamageToAPlayer, discard(1, players = Players.EventPlayer)),
        Keyword.Afterlife(2),
    )

    // CR 602.2, 611.2a: each ability grants its keyword until end of turn; CR 702.20a, 702.2b, 702.135a
    @Test
    fun angelOfTheLedger() = card(
        name = "Angel of the Ledger", cost = "{2}{W}{B}", type = "Creature — Angel", pt = "4/3",
        text = """
            Flying
            {W}: This creature gains vigilance until end of turn.
            {B}: This creature gains deathtouch until end of turn.
            Afterlife 2 (When this creature dies, create two 1/1 white and black Spirit creature tokens with flying.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(manaCost("{W}"), gains(Objects.Self, Keyword.Vigilance)),
        activated(manaCost("{B}"), gains(Objects.Self, Keyword.Deathtouch)),
        Keyword.Afterlife(2),
    )

    // CR 702.9a, 702.135a
    @Test
    fun courierOfDebts() = card(
        name = "Courier of Debts", cost = "{3}{W}", type = "Creature — Bird", pt = "2/3",
        text = """
            Flying
            Afterlife 1 (When this creature dies, create a 1/1 white and black Spirit creature token with flying.)
        """,
    ) parsesTo abilities(Keyword.Flying, Keyword.Afterlife(1))

    // ---- Siblings of the chunk's wordings (invented cards, other cards' oracle wordings)

    // CR 509.1a, 611.2a: the extra block for this turn only
    @Test
    fun gatehouseLookout() = card(
        name = "Gatehouse Lookout", cost = "{3}{W}", type = "Creature — Human Soldier", pt = "4/4",
        text = "{2}: This creature can block an additional creature this turn.",
    ) parsesTo abilities(
        activated(manaCost("{2}"), untilEndOfTurn(Objects.Self, Mechanic.CanBlockAdditional(1))),
    )

    // CR 509.1a, 613.4c: both predicates of the equipped creature; CR 702.6a
    @Test
    fun bulwarkBuckler() = card(
        name = "Bulwark Buckler", cost = "{2}", type = "Artifact — Equipment",
        text = """
            Equipped creature gets +0/+3 and can block an additional creature each combat.
            Equip {3}
        """,
    ) parsesTo abilities(
        static(pt(0, 3), Mechanic.CanBlockAdditional(1), affects = equippedCreature),
        equip("{3}"),
    )

    // CR 509.1a: a number of additional creatures
    @Test
    fun watchfulHundred() = card(
        name = "Watchful Hundred", cost = "{4}{G}", type = "Creature — Spider", pt = "3/5",
        text = """
            Reach
            This creature can block an additional seven creatures each combat.
        """,
    ) parsesTo abilities(Keyword.Reach, static(Mechanic.CanBlockAdditional(7)))

    // CR 602.2b, 601.2f: every player's activated abilities, CR 605.1a: but not mana abilities
    @Test
    fun dampeningLattice() = card(
        name = "Dampening Lattice", cost = "{1}{W}", type = "Enchantment",
        text = "Activated abilities cost {2} more to activate unless they're mana abilities.",
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(ObjectFilter.AbilityOf(kind = AbilityKind.Activated), not(ObjectFilter.AbilityOf(kind = AbilityKind.Mana))),
            CostChange.More(ManaCost.parse("{2}")!!, n(1)))),
    )

    // CR 509.1a, 611.2a; CR 115.1: a targeted creature
    @Test
    fun standAgainstMany() = card(
        name = "Stand Against Many", cost = "{W}", type = "Instant",
        text = "Target creature can block any number of creatures this turn.",
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), Mechanic.CanBlockAnyNumber), targets = listOf(slot("creature", creature))),
    )
}
