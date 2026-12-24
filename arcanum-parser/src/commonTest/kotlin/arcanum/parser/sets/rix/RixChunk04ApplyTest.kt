package arcanum.parser.sets.rix

import arcanum.api.Ability
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Rivals of Ixalan (RIX) chunk 04: "until end of turn" pumps and grants. The invented names carry the oracle text of Aggressive Urge,
 * Buccaneer's Bravado, Dire Fleet Poisoner, Jadecraft Artisan, Kumena, Tyrant of Orazca, Majestic Heliopterus, Swift Warden, Voracious
 * Vampire, Vraska, Scheming Gorgon and Warkite Marauder.
 */
class RixChunk04ApplyTest {
    private val targetCreature = listOf(slot("creature", creature))

    // CR 611.2a: the pump lasts until end of turn; the draw is a second instruction of the same spell (CR 608.2c)
    @Test
    fun verdantUrging() = card(
        name = "Verdant Urging",
        cost = "{1}{G}",
        type = "Instant",
        text = """
            Target creature gets +1/+1 until end of turn.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(pump(target("creature"), 1, 1), draw(1), targets = targetCreature),
    )

    // CR 700.2: each mode has its own target; "target Pirate" is a permanent with that creature type (CR 205.3m)
    @Test
    fun corsairsDaring() = card(
        name = "Corsair's Daring",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            Choose one —
            • Target creature gets +1/+1 and gains first strike until end of turn.
            • Target Pirate gets +1/+1 and gains double strike until end of turn.
        """,
    ) parsesTo abilities(
        modal(
            mode(pump(target("creature"), 1, 1, has(Keyword.FirstStrike)), targets = targetCreature),
            mode(pump(target("Pirate"), 1, 1, has(Keyword.DoubleStrike)), targets = listOf(slot("Pirate", sub("Pirate")))),
        ),
    )

    // CR 702.8a (flash), 702.2a (deathtouch), 506.4 (an attacking creature): only an attacking Pirate you control can be the target
    @Test
    fun bilgewaterVenomer() = card(
        name = "Bilgewater Venomer",
        cost = "{1}{B}",
        type = "Creature — Human Pirate",
        pt = "2/2",
        text = """
            Flash
            Deathtouch
            When this creature enters, target attacking Pirate you control gets +1/+1 and gains deathtouch until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Deathtouch,
        triggered(entersSelf, pump(target("Pirate"), 1, 1, has(Keyword.Deathtouch)),
            targets = listOf(slot("Pirate", and(attacking, sub("Pirate"), you)))),
    )

    // CR 603.6a: an enters trigger that may target any creature
    @Test
    fun jadeleafSculptor() = card(
        name = "Jadeleaf Sculptor",
        cost = "{3}{G}",
        type = "Creature — Merfolk Shaman",
        pt = "3/3",
        text = "When this creature enters, target creature gets +2/+2 until end of turn.",
    ) parsesTo abilities(
        triggered(entersSelf, pump(target("creature"), 2, 2), targets = targetCreature),
    )

    // CR 602.1a, 302.6: tapping untapped Merfolk is a cost without {T}, so summoning-sick ones may pay it; "another" excludes this
    // creature from the first cost only, the other two may tap it too
    @Test
    fun kalumetDespotOfTheTides() = card(
        name = "Kalumet, Despot of the Tides",
        cost = "{1}{G}{U}",
        type = "Legendary Creature — Merfolk Shaman",
        pt = "2/4",
        text = """
            Tap another untapped Merfolk you control: Kalumet can't be blocked this turn.
            Tap three untapped Merfolk you control: Draw a card.
            Tap five untapped Merfolk you control: Put a +1/+1 counter on each Merfolk you control.
        """,
    ) parsesTo abilities(
        activated(cost(CostPart.TapObjects(CostObjects.Choose(and(another, sub("Merfolk")), count = n(1)))),
            untilEndOfTurn(Objects.Self, Mechanic.CantBeBlocked)),
        activated(cost(CostPart.TapObjects(CostObjects.Choose(sub("Merfolk"), count = n(3)))), draw(1)),
        activated(cost(CostPart.TapObjects(CostObjects.Choose(sub("Merfolk"), count = n(5)))),
            counters(Objects.Each(and(sub("Merfolk"), you)), 1)),
    )

    // CR 508.1m, 603.2: an attack trigger; "another target" can't be this creature (CR 115.3)
    @Test
    fun regalSkyglider() = card(
        name = "Regal Skyglider",
        cost = "{3}{W}",
        type = "Creature — Dinosaur",
        pt = "2/2",
        text = """
            Flying
            Whenever this creature attacks, another target Dinosaur you control gains flying until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf, gains(target("Dinosaur"), Keyword.Flying), targets = listOf(slot("Dinosaur", and(another, sub("Dinosaur"), you)))),
    )

    // CR 702.11a: hexproof for the turn; the trigger may target this Merfolk itself
    @Test
    fun nimbleTidewarden() = card(
        name = "Nimble Tidewarden",
        cost = "{1}{G}{G}",
        type = "Creature — Merfolk Warrior",
        pt = "3/3",
        text = """
            Flash
            When this creature enters, target Merfolk you control gains hexproof until end of turn. (It can't be the target of spells or abilities your opponents control.)
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, gains(target("Merfolk"), Keyword.Hexproof), targets = listOf(slot("Merfolk", and(sub("Merfolk"), you)))),
    )

    // CR 702.110a: menace granted with the pump, both until end of turn
    @Test
    fun raveningBloodknight() = card(
        name = "Ravening Bloodknight",
        cost = "{2}{B}",
        type = "Creature — Vampire Knight",
        pt = "2/2",
        text = """
            Menace
            When this creature enters, target Vampire you control gets +1/+1 and gains menace until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(entersSelf, pump(target("Vampire"), 1, 1, has(Keyword.Menace)), targets = listOf(slot("Vampire", and(sub("Vampire"), you)))),
    )

    // CR 606.4 (loyalty abilities); 611.2c: "Until end of turn, creatures you control gain ..." affects the creatures there as it
    // resolves; the quoted trigger is each creature's own, "that player" the damaged opponent (CR 104.3a, 603.2)
    @Test
    fun vessikaVenomousSchemer() = card(
        name = "Vessika, Venomous Schemer",
        cost = "{4}{B}{B}",
        type = "Legendary Planeswalker — Vraska",
        loyalty = "5",
        text = """
            [+2]: Creatures you control get +1/+0 until end of turn.
            [−3]: Destroy target creature.
            [−10]: Until end of turn, creatures you control gain deathtouch and "Whenever this creature deals damage to an opponent, that player loses the game."
        """,
    ) parsesTo abilities(
        loyalty(2, pump(Objects.Each(creatureYouControl), 1, 0)),
        loyalty(-3, destroy(target("creature")), targets = targetCreature),
        loyalty(-10, gains(Objects.Each(creatureYouControl),
            Keyword.Deathtouch,
            Ability.Triggered(on(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(players = PlayerFilter.Opponent))),
                Instructions(steps = listOf(doing(Effect.LoseGame(Players.EventPlayer))))),
        )),
    )

    // CR 508.5: "defending player" is the player this creature attacks; CR 613.1f, 613.4b: abilities lost and base 0/1 for the turn
    @Test
    fun gustkiteRaider() = card(
        name = "Gustkite Raider",
        cost = "{1}{U}",
        type = "Creature — Human Pirate",
        pt = "2/1",
        text = """
            Flying
            Whenever this creature attacks, target creature defending player controls loses all abilities and has base power and toughness 0/1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf, untilEndOfTurn(target("creature"), Mechanic.LoseAbilities(), Mechanic.SetPowerToughness(n(0), n(1))),
            targets = listOf(slot("creature", and(creature, defendingOf(Objects.Self))))),
    )
}
