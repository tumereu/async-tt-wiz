package arcanum.parser.sets.stx

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Strixhaven chunk 02: learn (CR 701.48a), its replacement "if you would learn" (CR 614.1a), and the spells and creatures that carry it. */
class StxChunk02LearnTest {
    private val learn: Step = doing(Effect.Action(KeywordAction.Learn))
    private val isSelf: ObjectFilter = ObjectFilter.Is(Objects.Self)

    // CR 701.48a, 509.1c, 611.2a
    @Test
    fun academicDispute() = card(
        name = "Scholarly Quarrel", cost = "{R}", type = "Instant",
        text = """
            Target creature blocks this turn if able. You may have it gain reach until end of turn.
            Learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)
        """,
    ) parsesTo abilities(spell(
        untilEndOfTurn(target("creature"), Mechanic.MustBlock(ObjectFilter.Any)),
        Step.May(listOf(gains(target("creature"), Keyword.Reach)), Players.You),
        learn,
        targets = listOf(slot("creature", creature)),
    ))

    // CR 614.1a, 113.6, 701.48a: works from the graveyard; returning replaces the learning, which then doesn't happen
    @Test
    fun retrieverPhoenix() = card(
        name = "Fetching Firebird", cost = "{3}{R}", type = "Creature — Phoenix", pt = "2/2",
        text = """
            Flying, haste
            When this creature enters, if you cast it, learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)
            As long as this card is in your graveyard, if you would learn, you may instead return this card to the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Haste,
        triggered(entersSelf, learn, interveningIf = Condition.CastFrom(zone = null, of = Objects.Self, by = PlayerFilter.You)),
        Ability.Static(
            mechanics = listOf(Mechanic.Replacement(EventPattern.KeywordActionDone(KeywordActionKind.Learn, PlayerFilter.You),
                instead = Instructions(steps = listOf(move(Objects.Self, Zone.Battlefield, postBind = "returned"))), optional = true)),
            affects = Affected.Objects(Objects.Self),
            condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.InZone(Zone.Graveyard)),
            functionsIn = listOf(Zone.Graveyard),
        ),
    )

    // CR 613.4c
    @Test
    fun arcaneSubtraction() = card(
        name = "Arcane Reduction", cost = "{1}{U}", type = "Instant",
        text = """
            Target creature gets -4/-0 until end of turn.
            Learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)
        """,
    ) parsesTo abilities(spell(pump(target("creature"), -4, 0), learn, targets = listOf(slot("creature", creature))))

    // CR 119.1
    @Test
    fun cramSession() = card(
        name = "Cram Lesson", cost = "{1}{B/G}", type = "Sorcery",
        text = """
            You gain 4 life.
            Learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)
        """,
    ) parsesTo abilities(spell(gainLife(4), learn))

    // CR 115.1: a target that is a spell or a permanent; CR 202.3
    @Test
    fun divideByZero() = card(
        name = "Divide by One", cost = "{2}{U}", type = "Instant",
        text = """
            Return target spell or permanent with mana value 1 or greater to its owner's hand.
            Learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)
        """,
    ) parsesTo abilities(spell(
        move(target("permanent"), Zone.Hand),
        learn,
        targets = listOf(slot("permanent", and(or(spellFilter, permanentFilter), manaValue(Comparison.AtLeast, 1)))),
    ))

    // CR 603.2, 700.4, 701.48a
    @Test
    fun dreamStrix() = card(
        name = "Dream Hawk", cost = "{2}{U}", type = "Creature — Bird Illusion", pt = "3/2",
        text = """
            Flying
            When this creature becomes the target of a spell, sacrifice it.
            When this creature dies, learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.BecomesTarget(isSelf, by = spellFilter)), doing(Effect.Sacrifice(Objects.Self, by = Players.You))),
        triggered(diesSelf, learn),
    )

    // CR 613.4c, 702.19
    @Test
    fun enthusiasticStudy() = card(
        name = "Eager Lesson", cost = "{2}{R}", type = "Instant",
        text = """
            Target creature gets +3/+1 and gains trample until end of turn.
            Learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)
        """,
    ) parsesTo abilities(spell(pump(target("creature"), 3, 1, has(Keyword.Trample)), learn, targets = listOf(slot("creature", creature))))

    // CR 700.4, 701.48a
    @Test
    fun eyetwitch() = card(
        name = "Eyeflutter", cost = "{B}", type = "Creature — Eye Bat", pt = "1/1",
        text = """
            Flying
            When this creature dies, learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)
        """,
    ) parsesTo abilities(Keyword.Flying, triggered(diesSelf, learn))

    // CR 701.23, 701.24
    @Test
    fun fieldTrip() = card(
        name = "Forest Outing", cost = "{2}{G}", type = "Sorcery",
        text = """
            Search your library for a basic Forest card, put that card onto the battlefield tapped, then shuffle.
            Learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)
        """,
    ) parsesTo abilities(spell(
        search(and(ObjectFilter.Super(Supertype.Basic), sub("Forest"))),
        move(Objects.Bound("found"), Zone.Battlefield, tapped = true),
        shuffle,
        learn,
    ))

    // CR 603.7a: a delayed trigger for this turn, CR 122.1, 702.10
    @Test
    fun firstDayOfClass() = card(
        name = "Opening Lecture", cost = "{1}{R}", type = "Instant",
        text = """
            Whenever a creature you control enters this turn, put a +1/+1 counter on it and it gains haste until end of turn.
            Learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)
        """,
    ) parsesTo abilities(spell(
        Step.Do(Effect.CreateDelayedTrigger(enters(creatureYouControl), Instructions(steps = listOf(
            counters(Objects.EventObject(EventRole.After)),
            gains(Objects.EventObject(EventRole.After), Keyword.Haste),
        )), duration = Duration.EndOfTurn, repeats = true)),
        learn,
    ))

    // CR 603.2, 701.48a
    @Test
    fun gnarledProfessor() = card(
        name = "Gnarled Lecturer", cost = "{2}{G}{G}", type = "Creature — Treefolk Druid", pt = "5/4",
        text = """
            Trample
            When this creature enters, learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)
        """,
    ) parsesTo abilities(Keyword.Trample, triggered(entersSelf, learn))

    // CR 122.1
    @Test
    fun guidingVoice() = card(
        name = "Guiding Whisper", cost = "{W}", type = "Sorcery",
        text = """
            Put a +1/+1 counter on target creature.
            Learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)
        """,
    ) parsesTo abilities(spell(counters(target("creature")), learn, targets = listOf(slot("creature", creature))))

    // CR 111.1, 700.4
    @Test
    fun huntForSpecimens() = card(
        name = "Hunt for Samples", cost = "{1}{B}", type = "Sorcery",
        text = """
            Create a 1/1 black and green Pest creature token with "When this token dies, you gain 1 life."
            Learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)
        """,
    ) parsesTo abilities(spell(create(pest), learn))

    // CR 120.3
    @Test
    fun igneousInspiration() = card(
        name = "Igneous Insight", cost = "{2}{R}", type = "Sorcery",
        text = """
            Igneous Insight deals 3 damage to any target.
            Learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)
        """,
    ) parsesTo abilities(spell(damage(3, toAny), learn, targets = listOf(anyTarget)))

    // CR 602.1, 701.48a: the sacrifice is a cost
    @Test
    fun overgrownArch() = card(
        name = "Overgrown Vault", cost = "{1}{G}", type = "Creature — Plant Wall", pt = "0/4",
        text = """
            Defender
            {T}: You gain 1 life.
            {2}, Sacrifice this creature: Learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(cost(tap), gainLife(1)),
        activated(cost(mana("{2}"), sacrificeSelf), learn),
    )

    // CR 121.1
    @Test
    fun popQuiz() = card(
        name = "Pop Test", cost = "{2}{U}", type = "Instant",
        text = """
            Draw a card.
            Learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)
        """,
    ) parsesTo abilities(spell(draw(1), learn))

    // CR 603.2
    @Test
    fun professorOfSymbology() = card(
        name = "Professor of Glyphs", cost = "{1}{W}", type = "Creature — Kor Cleric", pt = "2/1",
        text = "When this creature enters, learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)",
    ) parsesTo abilities(triggered(entersSelf, learn))

    // CR 406.2: exile, from a graveyard; "up to one" target is optional
    @Test
    fun riseOfExtus() = card(
        name = "Rise of Exton", cost = "{4}{W/B}{W/B}", type = "Sorcery",
        text = """
            Exile target creature. Exile up to one target instant or sorcery card from a graveyard.
            Learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)
        """,
    ) parsesTo abilities(spell(
        move(target("creature"), Zone.Exile),
        move(target("card"), Zone.Exile, postBind = "exiled"),
        learn,
        targets = listOf(slot("creature", creature), slot("card", and(or(instant, sorcery), inZone(Zone.Graveyard)), min = 0)),
    ))

    // CR 603.2, 122.1, 701.26b
    @Test
    fun sparringRegimen() = card(
        name = "Sparring Routine", cost = "{2}{W}", type = "Enchantment",
        text = """
            When this enchantment enters, learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)
            Whenever you attack, put a +1/+1 counter on target attacking creature and untap it.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, learn),
        triggered(youAttack, counters(target("creature")), untapIt(target("creature")),
            targets = listOf(slot("creature", and(attacking, creature)))),
    )

    // CR 701.26a
    @Test
    fun studyBreak() = card(
        name = "Study Pause", cost = "{1}{W}", type = "Instant",
        text = """
            Tap up to two target creatures.
            Learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)
        """,
    ) parsesTo abilities(spell(tapIt(target("creatures")), learn, targets = listOf(slot("creatures", creature, min = 0, max = 2))))
}
