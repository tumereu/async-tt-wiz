package arcanum.parser.sets.rna

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** RNA chunk 04: adapt (CR 701.46) and addendum (an ability word, CR 207.2c: "If you cast this spell during your main phase", 505.1), with the
 * other abilities of the chunk's cards. */
class RnaChunk04AdaptAddendumTest {
    /** "this creature has a +1/+1 counter on it" */
    private val hasP1p1Counter = Condition.ObjectMatches(Objects.Self, withP1p1Counter)
    private val eachPlayer = Players.Each(PlayerFilter.Any)

    // CR 106.7: one mana of a type a land you control could produce; CR 605.1a, 605.3b: a mana ability, its amount read as it resolves:
    // three of that one type instead while this creature has a +1/+1 counter; CR 701.46a
    @Test
    fun hatcheryDruid() = card(
        name = "Hatchery Druid", cost = "{1}{G}", type = "Creature — Elf Druid", pt = "0/2",
        text = """
            {T}: Add one mana of any type that a land you control could produce. If this creature has a +1/+1 counter on it, add three mana of that type instead.
            {3}{G}{G}: Adapt 3. (If this creature has no +1/+1 counters on it, put three +1/+1 counters on it.)
        """,
    ) parsesTo abilities(
        activated(cost(tap), add(ManaKind.AsCouldProduce(and(land, you), Value.If(hasP1p1Counter, n(3), n(1))))),
        adapt("{3}{G}{G}", 3),
    )

    // CR 701.46a; CR 122.6, 603.2c: one trigger for the counters one event puts; CR 121.1, 701.9a: draw, then discard
    @Test
    fun trenchBiomancer() = card(
        name = "Trench Biomancer", cost = "{U}", type = "Creature — Merfolk Wizard Mutant", pt = "1/1",
        text = """
            {1}{U}: Adapt 1. (If this creature has no +1/+1 counters on it, put a +1/+1 counter on it.)
            Whenever one or more +1/+1 counters are put on this creature, draw a card, then discard a card.
        """,
    ) parsesTo abilities(
        adapt("{1}{U}", 1),
        triggered(countersPutOnSelf, draw(1), discard(1)),
    )

    // CR 701.46a; CR 701.23a (a search for a card by name), 701.24a: "you may" covers the whole search, so declining shuffles nothing
    @Test
    fun broodVatGuardian() = card(
        name = "Brood-Vat Guardian", cost = "{1}{G}", type = "Creature — Elf Crab Warrior", pt = "2/2",
        text = """
            {2}{G}: Adapt 2. (If this creature has no +1/+1 counters on it, put two +1/+1 counters on it.)
            Whenever one or more +1/+1 counters are put on this creature, you may search your library for a card named Brood-Vat Guardian, reveal it, put it into your hand, then shuffle.
        """,
    ) parsesTo abilities(
        adapt("{2}{G}", 2),
        triggered(countersPutOnSelf, Step.May(listOf(
            search(ObjectFilter.Named("Brood-Vat Guardian"), reveal = true),
            move(Objects.Bound("found"), Zone.Hand),
            shuffle,
        ), Players.You)),
    )

    // CR 702.3b (defender), 701.46a; CR 611.3a: it may attack only while it has a +1/+1 counter
    @Test
    fun scuttlesnapper() = card(
        name = "Scuttlesnapper", cost = "{4}{G/U}{G/U}", type = "Creature — Crab Turtle Crocodile", pt = "6/6",
        text = """
            Defender
            {6}{G/U}{G/U}: Adapt 3. (If this creature has no +1/+1 counters on it, put three +1/+1 counters on it.)
            As long as this creature has a +1/+1 counter on it, it can attack as though it didn't have defender.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        adapt("{6}{G/U}{G/U}", 3),
        static(Mechanic.CanAttackDespiteDefender, condition = hasP1p1Counter),
    )

    // CR 701.46a; CR 701.26a (tap), 502.3: it doesn't untap during its own controller's next untap step
    @Test
    fun krakenshark() = card(
        name = "Krakenshark", cost = "{2}{G}{U}", type = "Creature — Shark Octopus Crab", pt = "4/4",
        text = """
            {2}{G}{U}: Adapt 1. (If this creature has no +1/+1 counters on it, put a +1/+1 counter on it.)
            Whenever one or more +1/+1 counters are put on this creature, tap target creature an opponent controls. That creature doesn't untap during its controller's next untap step.
        """,
    ) parsesTo abilities(
        adapt("{2}{G}{U}", 1),
        triggered(countersPutOnSelf,
            tapIt(target("creature")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creature"))))),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 701.46a; CR 613.1f: flying for each creature you control while it has a +1/+1 counter
    @Test
    fun raywingSpy() = card(
        name = "Raywing Spy", cost = "{3}{U}", type = "Creature — Vedalken Rogue Mutant", pt = "2/3",
        text = """
            {5}{U}: Adapt 2. (If this creature has no +1/+1 counters on it, put two +1/+1 counters on it.)
            Each creature you control with a +1/+1 counter on it has flying.
        """,
    ) parsesTo abilities(
        adapt("{5}{U}", 2),
        static(has(Keyword.Flying), affects = Objects.Each(and(creature, you, withP1p1Counter))),
    )

    // CR 701.46a; CR 702.19 (trample), 613.1f
    @Test
    fun trollbloodWarden() = card(
        name = "Trollblood Warden", cost = "{4}{G}", type = "Creature — Troll Frog Warrior", pt = "5/5",
        text = """
            {2}{G}: Adapt 2. (If this creature has no +1/+1 counters on it, put two +1/+1 counters on it.)
            Each creature you control with a +1/+1 counter on it has trample.
        """,
    ) parsesTo abilities(
        adapt("{2}{G}", 2),
        static(has(Keyword.Trample), affects = Objects.Each(and(creature, you, withP1p1Counter))),
    )

    // CR 603.4: the intervening if ("another": a creature other than this one); CR 701.46a; CR 702.19
    @Test
    fun zevaniaUtopianOrator() = card(
        name = "Zevania, Utopian Orator", cost = "{2}{G}{U}", type = "Legendary Creature — Merfolk Wizard", pt = "4/4",
        text = """
            When Zevania enters, if you control another creature with a +1/+1 counter on it, draw a card.
            {4}{G}{U}: Adapt 4. (If this creature has no +1/+1 counters on it, put four +1/+1 counters on it.)
            Each creature you control with a +1/+1 counter on it has trample.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, draw(1), interveningIf = Condition.Exists(and(another, creature, withP1p1Counter, you), atLeast = 1)),
        adapt("{4}{G}{U}", 4),
        static(has(Keyword.Trample), affects = Objects.Each(and(creature, you, withP1p1Counter))),
    )

    // CR 702.8a (flash), 303.4a; CR 207.2c, 505.1, 603.4: the enters trigger asks whether the Aura's spell was cast during your main phase
    // (information about the spell it was, CR 400.7d, 601.2i)
    @Test
    fun wardensSigil() = card(
        name = "Warden's Sigil", cost = "{1}{W}", type = "Enchantment — Aura",
        text = """
            Flash
            Enchant creature
            Enchanted creature gets +1/+2 and has vigilance.
            Addendum — When this Aura enters, if you cast it during your main phase, enchanted creature gains lifelink until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchant(creature),
        static(pt(1, 2), has(Keyword.Vigilance), affects = enchanted),
        triggered(entersSelf, gains(enchanted, Keyword.Lifelink), interveningIf = addendum, abilityWord = "Addendum"),
    )

    // CR 207.2c: the addendum paragraph is a second spell ability of the same spell: with its only target illegal, none of it happens (CR 608.2b)
    @Test
    fun constablesRebuke() = card(
        name = "Constable's Rebuke", cost = "{2}{U}", type = "Instant",
        text = """
            Return target creature to its owner's hand.
            Addendum — If you cast this spell during your main phase, draw a card.
        """,
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Hand), targets = listOf(slot("creature", creature))),
        spell(ifThen(addendum, draw(1))).copy(abilityWord = "Addendum"),
    )

    // CR 207.2c, 505.1; "that creature": the spell's target (CR 608.2c)
    @Test
    fun constablesZeal() = card(
        name = "Constable's Zeal", cost = "{W}", type = "Instant",
        text = """
            Target creature gets +2/+2 until end of turn.
            Addendum — If you cast this spell during your main phase, that creature gains flying until end of turn.
        """,
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 2, 2),
            ifThen(addendum, gains(target("creature"), Keyword.Flying)),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 207.2c; "that creature"/"it": the spell's target; CR 502.3: not untapped during its controller's next untap step
    @Test
    fun writOfRestraint() = card(
        name = "Writ of Restraint", cost = "{2}{U}", type = "Instant",
        text = """
            Target creature gets -4/-0 until end of turn.
            Draw a card.
            Addendum — If you cast this spell during your main phase, tap that creature and it doesn't untap during its controller's next untap step.
        """,
    ) parsesTo abilities(
        spell(
            pump(target("creature"), -4, 0),
            draw(1),
            ifThen(addendum,
                tapIt(target("creature")),
                doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                    Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creature"))))),
            ),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 701.24a (shuffle), 121.1; CR 608.2n: the spell exiles itself instead of going to the graveyard; CR 207.2c: the addendum puts a
    // permanent card (CR 110.4b) from the hand drawn by then
    @Test
    fun crisisMandate() = card(
        name = "Crisis Mandate", cost = "{5}{W}{U}", type = "Instant",
        text = """
            Each player shuffles their hand and graveyard into their library, then draws seven cards. Exile Crisis Mandate.
            Addendum — If you cast this spell during your main phase, you may put a permanent card with mana value 7 or less from your hand onto the battlefield.
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.Move(Objects.Each(or(inZone(Zone.Hand), inZone(Zone.Graveyard))), to = Destination(Zone.Library))),
            doing(Effect.Shuffle(eachPlayer)),
            draw(7, eachPlayer),
            move(Objects.Self, Zone.Exile),
        ),
        spell(ifThen(addendum,
            Step.Choose(Choice.Objects(and(permanentCard, manaValue(Comparison.AtMost, 7), inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)),
                n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield),
        )).copy(abilityWord = "Addendum"),
    )

    // CR 207.2c: "instead" replaces the paragraph before when cast during your main phase; CR 701.22a: scry 3 before the draw
    @Test
    fun augursForesight() = card(
        name = "Augur's Foresight", cost = "{3}{U}{U}", type = "Instant",
        text = """
            Draw three cards.
            Addendum — If you cast this spell during your main phase, instead scry 3, then draw three cards.
        """,
    ) parsesTo abilities(
        spell(ifThen(addendum, scry(3), draw(3), otherwise = listOf(draw(3)))).copy(abilityWord = "Addendum"),
    )

    // CR 207.2c; CR 121.1, 119.1
    @Test
    fun sphinxsCounsel() = card(
        name = "Sphinx's Counsel", cost = "{2}{W}{U}", type = "Instant",
        text = """
            Draw two cards.
            Addendum — If you cast this spell during your main phase, you gain 2 life.
        """,
    ) parsesTo abilities(
        spell(draw(2)),
        spell(ifThen(addendum, gainLife(2))).copy(abilityWord = "Addendum"),
    )

    // CR 207.2c: "it deals 5 damage instead": the same damage to the same target, another amount
    @Test
    fun swiftSentence() = card(
        name = "Swift Sentence", cost = "{1}{W}", type = "Instant",
        text = """
            Swift Sentence deals 3 damage to target tapped creature.
            Addendum — If you cast this spell during your main phase, it deals 5 damage instead.
        """,
    ) parsesTo abilities(
        spell(
            ifThen(addendum, damage(5, Recipients(target("creature"))), otherwise = listOf(damage(3, Recipients(target("creature"))))),
            targets = listOf(slot("creature", and(tapped, creature))),
        ).copy(abilityWord = "Addendum"),
    )

    // CR 207.2c; "those creatures": the creatures the first paragraph gave indestructible (CR 608.2c)
    @Test
    fun unbendingFormation() = card(
        name = "Unbending Formation", cost = "{2}{W}", type = "Instant",
        text = """
            Creatures you control gain indestructible until end of turn.
            Addendum — If you cast this spell during your main phase, put a +1/+1 counter on each of those creatures and they gain vigilance until end of turn.
        """,
    ) parsesTo abilities(
        spell(
            gains(Objects.Each(creatureYouControl), Keyword.Indestructible),
            ifThen(addendum, counters(Objects.Each(creatureYouControl)), gains(Objects.Each(creatureYouControl), Keyword.Vigilance)),
        ),
    )
}
