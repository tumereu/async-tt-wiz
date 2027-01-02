package arcanum.parser.sets.avr

import arcanum.api.Ability
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whenThisEnters
import kotlin.test.Test

/** AVR chunk 11: destroying, discarding, a fight, indestructible for the others, life for creatures, landwalk and protection from a creature type. */
class AvrChunk11DestroyDiscardFightAndKeywordsTest {
    // CR 701.8a, 119.3
    @Test
    fun hexshatter() = card(
        name = "Hexshatter",
        cost = "{1}{W}",
        type = "Instant",
        text = "Destroy target enchantment. You gain 2 life.",
    ) parsesTo abilities(
        spell(destroy(target("enchantment")), gainLife(2), targets = listOf(slot("enchantment", enchantment))),
    )

    // CR 205.3m: "Humans" are any permanents with that creature type; 602.1a; the token is the destroyed creature's controller's
    @Test
    fun gibbetAtAlderHill() = card(
        name = "Gibbet at Alder Hill",
        cost = "{3}",
        type = "Artifact",
        text = "{3}, {T}, Tap three untapped Humans you control: Destroy target creature. Its controller creates a 1/1 white Spirit creature token with flying.",
    ) parsesTo abilities(
        activated(
            cost(mana("{3}"), tap, CostPart.TapObjects(CostObjects.Choose(sub("Human"), count = n(3)))),
            destroy(target("creature")),
            doing(Effect.CreateToken(creatureToken("Spirit", listOf(Color.White), 1, 1, listOf(Keyword.Flying)), n(1), Players.ControllerOf(target("creature")))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 115.1a
    @Test
    fun mortalWeakness() = card(
        name = "Mortal Weakness",
        cost = "{B}",
        type = "Instant",
        text = "Destroy target Human creature.",
    ) parsesTo abilities(
        spell(destroy(target("creature")), targets = listOf(slot("creature", and(sub("Human"), creature)))),
    )

    // CR 700.4, 603.3d
    @Test
    fun blightedCorpse() = card(
        name = "Blighted Corpse",
        cost = "{4}{B}",
        type = "Creature — Zombie",
        pt = "3/3",
        text = "When this creature dies, destroy target land.",
    ) parsesTo abilities(
        triggered(diesSelf, destroy(target("land")), targets = listOf(slot("land", land))),
    )

    // CR 700.2d: each mode once, up to all three
    @Test
    fun stormOfBriars() = card(
        name = "Storm of Briars",
        cost = "{4}{G}{G}",
        type = "Sorcery",
        text = """
            Choose one or more —
            • Destroy target artifact.
            • Destroy target enchantment.
            • Destroy target land.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
            mode(destroy(target("enchantment")), targets = listOf(slot("enchantment", enchantment))),
            mode(destroy(target("land")), targets = listOf(slot("land", land))),
            min = 1, max = 3))),
    )

    // CR 701.9a: every card in the hand
    @Test
    fun perilousBet() = card(
        name = "Perilous Bet",
        cost = "{1}{R}",
        type = "Instant",
        text = "Discard your hand, then draw two cards.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Discard(Players.You, n(1), ObjectFilter.Any, objects = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))))),
            draw(2),
        ),
    )

    // CR 701.9b, 119.3
    @Test
    fun anguishOfMind() = card(
        name = "Anguish of Mind",
        cost = "{3}{B}",
        type = "Sorcery",
        text = "Target player discards two cards and loses 2 life.",
    ) parsesTo abilities(
        spell(discard(2, Players.Target("player")), loseLife(2, Players.Target("player")), targets = listOf(targetPlayer)),
    )

    // CR 608.2c, 205.3m: any permanent that's a Demon
    @Test
    fun scrollOfOrmazul() = card(
        name = "Scroll of Ormazul",
        cost = "{1}",
        type = "Artifact",
        text = "{1}, Sacrifice this artifact: Target opponent discards a card. If you control a Demon, that player loses 3 life.",
    ) parsesTo abilities(
        activated(
            cost(mana("{1}"), sacrificeSelf),
            discard(1, Players.Target("opponent")),
            ifThen(Condition.Exists(and(sub("Demon"), you), atLeast = 1), loseLife(3, Players.Target("opponent"))),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 603.4: an "if" after the effect is no intervening one, it is checked as the ability resolves
    @Test
    fun reignOfMalice() = card(
        name = "Reign of Malice",
        cost = "{2}{B}",
        type = "Enchantment",
        text = "At the beginning of your upkeep, target opponent discards a card if you control the creature with the greatest power or tied for the greatest power.",
    ) parsesTo abilities(
        triggered(
            yourUpkeep,
            ifThen(
                Condition.Exists(and(creature, you, ObjectFilter.Power(Comparison.AtLeast,
                    Value.Of(NumericProperty.Power, Objects.Each(creature), Combine.Greatest))), atLeast = 1),
                discard(1, Players.Target("opponent")),
            ),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 701.14a, 115.3: two different targets
    @Test
    fun alderwoodTracker() = card(
        name = "Alderwood Tracker",
        cost = "{G}",
        type = "Creature — Human Shaman",
        pt = "1/1",
        text = "{1}{G}, {T}: Target creature you control fights another target creature.",
    ) parsesTo abilities(
        activated(
            cost(mana("{1}{G}"), tap),
            doing(Effect.Fight(target("creature"), target("other creature"))),
            targets = listOf(slot("creature", creatureYouControl),
                TargetSlot("other creature", TargetKind.Objects(creature), min = n(1), max = n(1), distinctFrom = listOf("creature"))),
        ),
    )

    // CR 702.12a, 611.3a
    @Test
    fun serevaneAngelOfFaith() = card(
        name = "Serevane, Angel of Faith",
        cost = "{5}{W}{W}{W}",
        type = "Legendary Creature — Angel",
        pt = "8/8",
        text = """
            Flying, vigilance, indestructible
            Other permanents you control have indestructible.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Vigilance,
        Keyword.Indestructible,
        static(has(Keyword.Indestructible), affects = Objects.Each(and(another, permanentFilter, you))),
    )

    // CR 608.2h: counted as the ability resolves, two life for each
    @Test
    fun dawnhostRedeemer() = card(
        name = "Dawnhost Redeemer",
        cost = "{4}{W}{W}",
        type = "Creature — Angel",
        pt = "4/4",
        text = """
            Flying
            When this creature enters, you gain 2 life for each other creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        whenThisEnters(doing(Effect.GainLife(Players.You, Value.Times(count(and(another, creature, you)), 2)))),
    )

    // CR 603.6a, 205.3m: any permanent that's an Angel
    @Test
    fun seraphRefuge() = card(
        name = "Seraph Refuge",
        cost = null,
        type = "Land",
        text = """
            When this land enters, you gain 1 life.
            Whenever an Angel you control enters, you gain 1 life.
            {T}: Add {C}.
        """,
    ) parsesTo abilities(
        whenThisEnters(gainLife(1)),
        triggered(enters(and(sub("Angel"), you)), gainLife(1)),
        addOne("{C}"),
    )

    // CR 702.14a
    @Test
    fun mirefenExplorer() = card(
        name = "Mirefen Explorer",
        cost = "{2}{W}",
        type = "Creature — Human Scout",
        pt = "2/3",
        text = "Swampwalk (This creature can't be blocked as long as defending player controls a Swamp.)",
    ) parsesTo abilities(
        Keyword.Landwalk(sub("Swamp"), printed = "Swampwalk"),
    )

    // CR 702.16a: a subtype: every source that's a Vampire, creature or not
    @Test
    fun duskhourDuelist() = card(
        name = "Duskhour Duelist",
        cost = "{W}",
        type = "Creature — Human Soldier",
        pt = "1/2",
        text = "Protection from Vampires",
    ) parsesTo abilities(
        Keyword.Protection(sub("Vampire")),
    )
}
