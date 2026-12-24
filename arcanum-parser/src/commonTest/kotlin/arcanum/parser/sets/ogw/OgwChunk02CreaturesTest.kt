package arcanum.parser.sets.ogw

import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/*
 * OGW chunk 02, the creatures: a spell countered unless its controller discards, a revealed card that may go onto the battlefield, one change for this creature
 * and a group, a death replaced by exile and a token, copies of a revealed card, a creature that can't block just this one, the colours among a group, and
 * another creature's power and toughness as this one's base.
 */
class OgwChunk02CreaturesTest {
    private val revealed = Objects.Bound("revealed")
    /** "reveal the top card of your library" (CR 701.20a) */
    private val revealTopCard = doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed"))

    // CR 603.2, 115.1, 118.12a, 701.6a: the spell that made it a target is countered unless that spell's controller discards a card
    @Test
    fun realitySmasher() {
        val thatSpell = Objects.EventObject(EventRole.Source)
        card(
            name = "Axiom Breaker",
            cost = "{4}{C}",
            type = "Creature — Eldrazi",
            pt = "5/5",
            text = """
                ({C} represents colorless mana.)
                Trample, haste
                Whenever this creature becomes the target of a spell an opponent controls, counter that spell unless its controller discards a card.
            """,
        ) parsesTo abilities(
            Keyword.Trample,
            Keyword.Haste,
            triggered(on(EventPattern.BecomesTarget(ObjectFilter.Is(Objects.Self), by = and(spellFilter, opponents))),
                Step.Pay(cost(discardACard), payer = Players.ControllerOf(thatSpell), bind = "paid"),
                ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(thatSpell)))),
        )
    }

    // CR 603.10a, 701.20a, 110.4a (a permanent card), 202.3; CR 608.2c: "Otherwise" is for a card that doesn't fit and for one its player doesn't put there
    @Test
    fun matterReshaper() = card(
        name = "Substance Shifter",
        cost = "{2}{C}",
        type = "Creature — Eldrazi",
        pt = "3/2",
        text = """
            ({C} represents colorless mana.)
            When this creature dies, reveal the top card of your library. You may put that card onto the battlefield if it's a permanent card with mana value 3 or less. Otherwise, put that card into your hand.
        """,
    ) parsesTo abilities(
        triggered(diesSelf,
            revealTopCard,
            Step.If(Condition.ObjectMatches(revealed, and(permanentCard, manaValue(Comparison.AtMost, 3))),
                then = listOf(
                    Step.Pay(steps = listOf(move(revealed, Zone.Battlefield)), payer = Players.You, bind = "put"),
                    ifThen(Condition.Not(Condition.Did("put")), move(revealed, Zone.Hand))),
                otherwise = listOf(move(revealed, Zone.Hand)))),
    )

    // CR 611.3a, 613.4c: one static ability on this creature and the lands that are creatures, so an object that is both gets it once
    @Test
    fun sylvanAdvocate() = card(
        name = "Grovespeaker Envoy",
        cost = "{1}{G}",
        type = "Creature — Elf Druid Ally",
        pt = "2/3",
        text = """
            Vigilance
            As long as you control six or more lands, this creature and land creatures you control get +2/+2.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        static(pt(2, 2), affects = Objects.Union(listOf(Objects.Self, Objects.Each(and(land, creature, you)))),
            condition = Condition.Exists(and(land, you), atLeast = 6)),
    )

    // CR 614.1a, 614.6: dying is replaced by exile and a token; no card memory, since nothing here speaks of the cards exiled with it (CR 607.2a)
    @Test
    fun kalitas() = card(
        name = "Varkesh, Betrayer of Blood",
        cost = "{2}{B}{B}",
        type = "Legendary Creature — Vampire Warrior",
        pt = "3/4",
        text = """
            Lifelink
            If a nontoken creature an opponent controls would die, instead exile that card and create a 2/2 black Zombie creature token.
            {2}{B}, Sacrifice another Vampire or Zombie: Put two +1/+1 counters on Varkesh.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        static(Mechanic.Replacement(EventPattern.ZoneChange(and(not(token), creature, opponents), from = Zone.Battlefield, to = Zone.Graveyard),
            instead = Instructions(steps = listOf(
                move(Objects.EventObject(EventRole.Before), Zone.Exile),
                create(creatureToken("Zombie", listOf(Color.Black), 2, 2)))))),
        activated(cost(mana("{2}{B}"), sacrificeA(and(another, or(sub("Vampire"), sub("Zombie"))))), counters(Objects.Self, 2)),
    )

    // CR 608.2c: the copies only of a creature card, the bottom of the library for any card revealed; CR 707.2: the card's copiable values
    @Test
    fun deceiverOfForm() = card(
        name = "Semblance Weaver",
        cost = "{6}{C}",
        type = "Creature — Eldrazi",
        pt = "8/8",
        text = """
            ({C} represents colorless mana.)
            At the beginning of combat on your turn, reveal the top card of your library. If a creature card is revealed this way, you may have creatures you control other than this creature become copies of that card until end of turn. You may put that card on the bottom of your library.
        """,
    ) parsesTo abilities(
        triggered(beginningOfCombatOnYourTurn,
            revealTopCard,
            ifThen(Condition.ObjectMatches(revealed, creature),
                Step.May(listOf(untilEndOfTurn(Objects.Each(and(creature, you, another)), Mechanic.CopyOf(revealed))), Players.You)),
            Step.May(listOf(move(revealed, Zone.Library, position = -1)), Players.You)),
    )

    // CR 509.1b: a restriction on the target that names one attacker, this creature; it may block any other
    @Test
    fun kozileksPathfinder() = card(
        name = "Hushed Trailblazer",
        cost = "{6}",
        type = "Creature — Eldrazi",
        pt = "5/5",
        text = "{C}: Target creature can't block this creature this turn. ({C} represents colorless mana.)",
    ) parsesTo abilities(
        activated(cost(mana("{C}")), untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Is(Objects.Self))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 701.23a; CR 105.2, 608.2h: each colour among those same Allies once, counted as the ability resolves
    @Test
    fun generalTazri() {
        val allies = Objects.Each(and(sub("Ally"), creature, you))
        val colors = Value.CountDistinct(allies, SharedQuality.Color)
        card(
            name = "Marshal Ondra",
            cost = "{4}{W}",
            type = "Legendary Creature — Human Ally",
            pt = "3/4",
            text = """
                When Marshal Ondra enters, you may search your library for an Ally creature card, reveal it, put it into your hand, then shuffle.
                {W}{U}{B}{R}{G}: Ally creatures you control get +X/+X until end of turn, where X is the number of colors among those creatures.
            """,
        ) parsesTo abilities(
            triggered(entersSelf, Step.May(listOf(
                search(and(sub("Ally"), creature), reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle), Players.You)),
            activated(cost(mana("{W}{U}{B}{R}{G}")), untilEndOfTurn(allies, Mechanic.ModifyPowerToughness(colors, colors))),
        )
    }

    // CR 603.6a, 608.2h, 613.4b: its base power and toughness become the entering creature's, as they are when the ability resolves
    @Test
    fun eldraziMimic() {
        val thatCreature = Objects.EventObject(EventRole.After)
        card(
            name = "Aping Horror",
            cost = "{2}",
            type = "Creature — Eldrazi",
            pt = "2/1",
            text = "Whenever another colorless creature you control enters, you may have this creature's base power and toughness become equal to that creature's power and toughness until end of turn.",
        ) parsesTo abilities(
            triggered(enters(and(another, colorless, creature, you)),
                Step.May(listOf(untilEndOfTurn(Objects.Self, Mechanic.SetPowerToughness(power(thatCreature), toughness(thatCreature)))), Players.You)),
        )
    }
}
