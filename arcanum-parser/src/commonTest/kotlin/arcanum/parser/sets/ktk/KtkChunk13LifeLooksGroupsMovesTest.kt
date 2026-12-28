package arcanum.parser.sets.ktk

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** KTK chunk 13: life gained and lost, looks at the top cards, creatures changed as a group, and cards moved between zones. */
class KtkChunk13LifeLooksGroupsMovesTest {
    private val toughDies = dies(and(creature, you, ObjectFilter.Toughness(Comparison.AtLeast, n(4))))
    private val x = Value.Announced("X")

    /** Look at the top four, [kept] of them into your hand and the rest into your graveyard. */
    private fun lookAtFour(kept: Int): Array<Step> = arrayOf(
        doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(4), fromTop = true), Players.You, bind = "looked")),
        Step.Choose(Choice.Objects(ObjectFilter.Any, n(kept), n(kept), from = Objects.Bound("looked")), bind = "picked", chooser = Players.You),
        move(Objects.Bound("picked"), Zone.Hand),
        move(Objects.Except(Objects.Bound("looked"), Objects.Bound("picked")), Zone.Graveyard),
    )

    // CR 603.10a
    @Test
    fun mirebroodFlayer() = card(
        name = "Mirebrood Flayer", cost = "{3}{G}", type = "Creature — Snake Shaman", pt = "3/4",
        text = "Whenever a creature you control with toughness 4 or greater dies, you gain 4 life.",
    ) parsesTo abilities(triggered(toughDies, gainLife(4)))

    // CR 608.2c
    @Test
    fun gallingDisclosure() = card(
        name = "Galling Disclosure", cost = "{3}{B}", type = "Sorcery",
        text = "Look at the top four cards of your library. Put two of them into your hand and the rest into your graveyard. You lose 2 life.",
    ) parsesTo abilities(spell(*lookAtFour(kept = 2), loseLife(2)))

    // CR 603.6a
    @Test
    fun mirebroodSoothsayer() = card(
        name = "Mirebrood Soothsayer", cost = "{2}{B}{G}{U}", type = "Creature — Snake Shaman", pt = "2/5",
        text = "When this creature enters, look at the top four cards of your library. Put one of them into your hand and the rest into your graveyard.",
    ) parsesTo abilities(triggered(entersSelf, *lookAtFour(kept = 1)))

    // CR 702.3b, 602.1a
    @Test
    fun bowmensRampart() = card(
        name = "Bowmen's Rampart", cost = "{1}{G}", type = "Creature — Wall", pt = "0/5",
        text = """
            Defender
            {1}{B}, {T}: Each opponent loses 1 life.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(cost(mana("{1}{B}"), tap), loseLife(1, Players.Each(PlayerFilter.Opponent))),
    )

    // CR 603.10a, 119.3
    @Test
    fun ghoulbloomLeech() = card(
        name = "Ghoulbloom Leech", cost = "{2}{B}", type = "Creature — Vampire", pt = "2/2",
        text = """
            Whenever a creature you control with toughness 4 or greater dies, each opponent loses 2 life and you gain 2 life.
            {2}{B}, Sacrifice another creature: Put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        triggered(toughDies, loseLife(2, Players.Each(PlayerFilter.Opponent)), gainLife(2)),
        activated(cost(mana("{2}{B}"), sacrificeA(and(another, creature))), counters(Objects.Self)),
    )

    // CR 613.4c
    @Test
    fun captainOfTheBlade() = card(
        name = "Captain of the Blade", cost = "{W}{B}", type = "Creature — Human Warrior", pt = "3/2",
        text = "Other Warrior creatures you control get +1/+0.",
    ) parsesTo abilities(static(pt(1, 0), affects = Objects.Each(and(another, sub("Warrior"), creature, you))))

    // CR 613.4c
    @Test
    fun captainOfTheShield() = card(
        name = "Captain of the Shield", cost = "{W}{B}", type = "Creature — Human Warrior", pt = "2/3",
        text = "Other Warrior creatures you control get +0/+1.",
    ) parsesTo abilities(static(pt(0, 1), affects = Objects.Each(and(another, sub("Warrior"), creature, you))))

    // CR 613.4c
    @Test
    fun sentinelsOfTheZephyr() {
        val others = count(and(another, creature, you, withP1p1))
        card(
            name = "Sentinels of the Zephyr", cost = "{3}{W}", type = "Creature — Bird Soldier", pt = "3/4",
            text = """
                Flying
                This creature gets +1/+1 for each other creature you control with a +1/+1 counter on it.
                {3}{W}: Put a +1/+1 counter on target creature.
            """,
        ) parsesTo abilities(
            Keyword.Flying,
            static(Mechanic.ModifyPowerToughness(others, others)),
            activated(cost(mana("{3}{W}")), counters(target("creature")), targets = listOf(slot("creature", creature))),
        )
    }

    // CR 109.2: a Warrior is any permanent with that subtype; CR 118.12
    @Test
    fun reaversPlunder() = card(
        name = "Reavers' Plunder", cost = "{3}{B}", type = "Enchantment",
        text = """
            Creatures you control get +1/+0.
            Whenever a Warrior you control deals combat damage to a player, you may pay 1 life. If you do, draw a card.
        """,
    ) parsesTo abilities(
        static(pt(1, 0), affects = Objects.Each(creatureYouControl)),
        triggered(on(EventPattern.Damage(and(sub("Warrior"), you), RecipientFilter(players = PlayerFilter.Any), combat = true)),
            Step.Pay(cost(CostPart.PayLife(n(1))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), draw(1))),
    )

    // CR 110.5, 708.8
    @Test
    fun hiddenDesigns() = card(
        name = "Hidden Designs", cost = "{G}{U}", type = "Enchantment",
        text = """
            Face-down creatures you control get +0/+1.
            Whenever a permanent you control is turned face up, draw a card.
        """,
    ) parsesTo abilities(
        static(pt(0, 1), affects = Objects.Each(and(ObjectFilter.HasStatus(Status.FaceDown), creature, you))),
        triggered(on(EventPattern.TurnedFaceUp(and(permanentFilter, you))), draw(1)),
    )

    // CR 700.2, 601.2d
    @Test
    fun dunescaleCharm() = card(
        name = "Dunescale Charm", cost = "{W}{B}{G}", type = "Instant",
        text = """
            Choose one —
            • Exile target creature with power 3 or greater.
            • You draw two cards and you lose 2 life.
            • Distribute two +1/+1 counters among one or two target creatures.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(move(target("creature"), Zone.Exile), targets = listOf(slot("creature", and(creature, power(Comparison.AtLeast, 3))))),
            mode(draw(2), loseLife(2)),
            mode(counters(target("creatures"), Value.DividedShare), targets = listOf(slot("creatures", creature, max = 2).copy(divided = n(2)))),
        ))),
    )

    // CR 701.24a, 602.1a
    @Test
    fun skullRepository() = card(
        name = "Skull Repository", cost = "{2}", type = "Artifact",
        text = "{2}, Exile this artifact: Target player shuffles their graveyard into their library. Draw a card.",
    ) parsesTo abilities(
        activated(cost(mana("{2}"), CostPart.Exile(CostObjects.Self, from = Zone.Battlefield)),
            move(Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player"))))), Zone.Library),
            doing(Effect.Shuffle(Players.Target("player"))),
            draw(1),
            targets = listOf(targetPlayer)),
    )

    // CR 115.1a
    @Test
    fun strikeFromMemory() = card(
        name = "Strike from Memory", cost = "{W}", type = "Instant",
        text = "Exile target enchantment.",
    ) parsesTo abilities(spell(move(target("enchantment"), Zone.Exile), targets = listOf(slot("enchantment", enchantment))))

    // CR 700.2, 401.3
    @Test
    fun windmonkCharm() = card(
        name = "Windmonk Charm", cost = "{U}{R}{W}", type = "Instant",
        text = """
            Choose one —
            • Put target creature on top of its owner's library.
            • Windmonk Charm deals 4 damage to target opponent or planeswalker.
            • Creatures you control get +1/+1 and gain lifelink until end of turn.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(move(target("creature"), Zone.Library, position = 0), targets = listOf(slot("creature", creature))),
            mode(damage(4, Recipients(target = "opponent or planeswalker")), targets = listOf(TargetSlot("opponent or planeswalker",
                TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Opponent), min = n(1), max = n(1)))),
            mode(pump(Objects.Each(creatureYouControl), 1, 1, has(Keyword.Lifelink))),
        ))),
    )

    // CR 610.3
    @Test
    fun stasisMeadow() = card(
        name = "Stasis Meadow", cost = "{1}{W}", type = "Enchantment",
        text = "When this enchantment enters, you may exile target creature with toughness 3 or greater until this enchantment leaves the battlefield. " +
            "(That creature returns under its owner's control.)",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.May(listOf(doing(Effect.Move(target("creature"), Destination(Zone.Exile), untilLeaves = Objects.Self))), player = Players.You),
            targets = listOf(slot("creature", and(creature, ObjectFilter.Toughness(Comparison.AtLeast, n(3)))))),
    )

    // CR 107.3a, 601.3e, 608.2g: each spell's mana value is judged as it is cast
    @Test
    fun ruinousOpulence() = card(
        name = "Ruinous Opulence", cost = "{X}{B}{G}{U}", type = "Sorcery",
        text = "Target opponent exiles the top X cards of their library. You may cast any number of spells with mana value X or less from among them " +
            "without paying their mana costs.",
    ) parsesTo abilities(
        spell(
            move(Objects.LibraryCards(Players.Target("opponent"), x, fromTop = true), Zone.Exile, postBind = "exiled"),
            doing(Effect.Cast(Objects.Bound("exiled"), PlayKind.Cast, withoutPaying = true, caster = Players.You, anyNumber = true,
                resultingSpell = ObjectFilter.ManaValue(Comparison.AtMost, x))),
            targets = listOf(targetOpponent), announced = listOf("X")),
    )

    // CR 603.3d, 404.1
    @Test
    fun keeperOfTheGaze() = card(
        name = "Keeper of the Gaze", cost = "{2}{U}{R}{W}", type = "Creature — Djinn Wizard", pt = "3/3",
        text = "When this creature enters, return target noncreature, nonland card from your graveyard to your hand.",
    ) parsesTo abilities(
        triggered(entersSelf, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(not(creature), nonland)))),
    )

    // CR 115.6, 400.3
    @Test
    fun twinEddies() = card(
        name = "Twin Eddies", cost = "{4}{U}{U}", type = "Instant",
        text = "Return up to two target creatures to their owners' hands.",
    ) parsesTo abilities(spell(move(target("creatures"), Zone.Hand), targets = listOf(slot("creatures", creature, min = 0, max = 2))))
}
