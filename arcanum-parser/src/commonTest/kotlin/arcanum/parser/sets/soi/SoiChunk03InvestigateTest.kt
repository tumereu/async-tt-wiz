package arcanum.parser.sets.soi

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.DamageOccurrence
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.KeywordActionKind
import arcanum.api.Layout
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Shadows over Innistrad chunk 03: investigate (CR 701.16a), several times over ("three times", "an additional time", "for each … exiled this way"),
 * with what its cards do around it: a source's damage to several creatures at once (CR 603.2c), Clues sacrificed this turn, permanents with a target's name
 * that its controller controls (CR 201.2a).
 */
class SoiChunk03InvestigateTest {
    private val clueText = "(Create a Clue token. It's an artifact with \"{2}, Sacrifice this token: Draw a card.\")"
    private val yourClue: ObjectFilter = and(sub("Clue"), you)
    /** "Whenever you sacrifice a Clue" */
    private val youSacrificeAClue: Trigger = on(EventPattern.Sacrifice(yourClue))
    private val eachEndStep: Trigger = stepBegins(TurnStep.End, PlayerFilter.Any)
    private fun youSacrificedThisTurn(atLeast: Int, filter: ObjectFilter): Condition =
        Condition.HappenedThisTurn(EventPattern.Sacrifice(filter), atLeast = atLeast, measure = Measure.Objects)
    /** "Whenever [source] deals damage to one or more [to]": once for all the damage that source deals to them at the same time (CR 510.2, 603.2c). */
    private fun dealsDamageToOneOrMore(source: ObjectFilter, to: RecipientFilter, combat: Boolean? = null): Trigger =
        on(EventPattern.Damage(source, to, combat = combat, per = DamageOccurrence.Source))
    private val self: ObjectFilter = ObjectFilter.Is(Objects.Self)

    // CR 510.2, 603.2c: one trigger for its damage to several creatures; CR 603.4: the intervening "if"; CR 701.21a: a Clue you sacrificed was yours
    @Test
    fun brackenfordPatrol() = card(
        name = "Brackenford Patrol",
        cost = "{3}{G}",
        type = "Creature — Human Warrior",
        pt = "3/3",
        text = """
            Whenever this creature deals damage to one or more creatures, investigate. $clueText
            At the beginning of each end step, if you sacrificed three or more Clues this turn, you may put a creature card from your hand onto the battlefield.
        """,
    ) parsesTo abilities(
        triggered(dealsDamageToOneOrMore(self, RecipientFilter(objects = creature)), investigate()),
        triggered(eachEndStep,
            Step.Choose(Choice.Objects(and(creature, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield),
            interveningIf = youSacrificedThisTurn(3, yourClue)),
    )

    // CR 701.6a (counter), 701.16a
    @Test
    fun confirmedMisgivings() = card(
        name = "Confirmed Misgivings",
        cost = "{3}{U}{U}",
        type = "Instant",
        text = """
            Counter target spell.
            Investigate three times. (To investigate, create a Clue token. It's an artifact with "{2}, Sacrifice this token: Draw a card.")
        """,
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), investigate(n(3)), targets = listOf(slot("spell", spellFilter))),
    )

    // CR 201.2a (the same name), 608.2h (the target's controller as it last existed), 608.2i (what each exiled creature was then), 701.16a (one after another)
    @Test
    fun verdictInGranite() {
        val creatureTarget = target("creature")
        val itsController = Players.ControllerOf(creatureTarget)
        card(
            name = "Verdict in Granite",
            cost = "{1}{W}",
            type = "Sorcery",
            text = "Exile target creature and all other creatures its controller controls with the same name as that creature. That player investigates for each nontoken creature exiled this way. $clueText",
        ) parsesTo abilities(
            spell(
                doing(Effect.Move(Objects.Union(listOf(creatureTarget, Objects.Each(and(not(ObjectFilter.Is(creatureTarget)), creature,
                    ObjectFilter.SameNameAs(creatureTarget), ObjectFilter.ControlledBy(PlayerFilter.Is(itsController)))))),
                    Destination(Zone.Exile), preBind = "exiled this way", arrivedOnly = true)),
                Step.Repeat(Value.Count(Objects.Where(Objects.Bound("exiled this way"), and(not(token), creature))),
                    listOf(Step.ForEach(Each.Players(itsController), "player", listOf(investigate()), together = true))),
                targets = listOf(slot("creature", creature)),
            ),
        )
    }

    // CR 603.2: the first investigation of the turn only; the additional one is the ability's own
    @Test
    fun erdmoorLamplighter() = card(
        name = "Erdmoor Lamplighter",
        cost = "{1}{U}",
        type = "Creature — Spirit",
        pt = "1/3",
        text = """
            Flying
            Whenever you investigate for the first time each turn, investigate an additional time.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(Trigger.On(listOf(EventPattern.KeywordActionDone(KeywordActionKind.Investigate, PlayerFilter.You)), nthThisTurn = 1), investigate()),
    )

    // CR 202.3 (mana value of a spell), 601.2i
    @Test
    fun bygonePrelate() = card(
        name = "Bygone Prelate",
        cost = "{2}{W}",
        type = "Creature — Spirit Cleric",
        pt = "2/3",
        text = """
            Flying
            Whenever you cast a creature spell with mana value 3 or less, investigate. $clueText
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(youCast(and(creature, manaValue(Comparison.AtMost, 3))), investigate()),
    )

    // CR 700.4, 603.10a
    @Test
    fun byroadMessenger() = card(
        name = "Byroad Messenger",
        cost = "{2}{G}",
        type = "Creature — Human Scout",
        pt = "3/2",
        text = "When this creature dies, investigate. $clueText",
    ) parsesTo abilities(triggered(diesSelf, investigate()))

    // CR 608.2c (in the order written: the new Clue counts), 608.2h (counted once, as it resolves)
    @Test
    fun faceTheUnexplained() = card(
        name = "Face the Unexplained",
        cost = "{G}",
        type = "Instant",
        text = "Investigate, then target creature gets +1/+1 until end of turn for each Clue you control. $clueText",
    ) parsesTo abilities(
        spell(investigate(), untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(count(yourClue), count(yourClue))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 701.27a (transform), 712.6d (each face its own abilities), 702.108a (prowess), 510.2
    @Test
    fun recklessSleuth() = cardFaces(Layout.Transform,
        card(
            name = "Reckless Sleuth",
            cost = "{1}{U}",
            type = "Creature — Human Rogue",
            pt = "2/1",
            text = "When you sacrifice a Clue, transform this creature.",
        ) to abilities(
            triggered(youSacrificeAClue, transformSelf),
        ),
        card(
            name = "Keeper of Crushing Truths",
            cost = null,
            type = "Creature — Human Wizard",
            pt = "3/2",
            text = """
                Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)
                Whenever this creature deals combat damage to a player, investigate. $clueText
            """,
            colorIndicator = "U",
        ) to abilities(
            Keyword.Prowess,
            triggered(combatDamageToAPlayer, investigate()),
        ),
    )

    // CR 115.6 (up to two: also none), 701.26a
    @Test
    fun unmaskTheWicked() = card(
        name = "Unmask the Wicked",
        cost = "{1}{W}",
        type = "Instant",
        text = """
            Tap up to two target creatures.
            Investigate. $clueText
        """,
    ) parsesTo abilities(
        spell(tapIt(target("creatures")), investigate(), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )

    // CR 603.6a, 701.21a, 701.17a (mill)
    @Test
    fun fadingRecollections() = card(
        name = "Fading Recollections",
        cost = "{2}{U}",
        type = "Enchantment",
        text = """
            When this enchantment enters, investigate. $clueText
            Whenever you sacrifice a Clue, target player mills three cards.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, investigate()),
        triggered(youSacrificeAClue, mill(3, Players.Target("player")), targets = listOf(targetPlayer)),
    )

    // CR 400.3 (its owner's library)
    @Test
    fun vanishedOvernight() = card(
        name = "Vanished Overnight",
        cost = "{4}{U}",
        type = "Sorcery",
        text = """
            Put target permanent on top of its owner's library.
            Investigate. $clueText
        """,
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Library, position = 0), investigate(), targets = listOf(slot("permanent", permanentFilter))),
    )

    // CR 208.1, 701.8a; the card prints no space before its reminder text (CR 207.2)
    @Test
    fun humiliateTheBrute() = card(
        name = "Humiliate the Brute",
        cost = "{4}{W}",
        type = "Instant",
        text = """
            Destroy target creature with power 4 or greater.
            Investigate.$clueText
        """,
    ) parsesTo abilities(
        spell(destroy(target("creature")), investigate(), targets = listOf(slot("creature", and(creature, power(Comparison.AtLeast, 4))))),
    )

    // CR 613.4c, 514.2
    @Test
    fun adeptsScrutiny() = card(
        name = "Adept's Scrutiny",
        cost = "{1}{U}",
        type = "Instant",
        text = """
            Target creature gets -4/-0 until end of turn.
            Investigate. $clueText
        """,
    ) parsesTo abilities(
        spell(pump(target("creature"), -4, 0), investigate(), targets = listOf(slot("creature", creature))),
    )

    // CR 605.1a (a mana ability), 602.2
    @Test
    fun inspectorsLens() = card(
        name = "Inspector's Lens",
        cost = "{3}",
        type = "Artifact",
        text = """
            {T}: Add {C}.
            {4}, {T}: Investigate. $clueText
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(mana("{4}"), tap), investigate()),
    )

    // CR 603.2c, 510.2 (once for each player dealt damage); CR 602.2b, 118.3: the card exiled from your graveyard is part of the cost
    @Test
    fun openInquiry() = card(
        name = "Open Inquiry",
        cost = "{1}{U}",
        type = "Enchantment",
        text = """
            Whenever one or more creatures you control deal combat damage to a player, investigate. $clueText
            {1}{G}, Exile a creature card from your graveyard: Investigate. You gain 2 life.
        """,
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.Damage(creatureYouControl, RecipientFilter(players = PlayerFilter.Any), combat = true)), oneOrMore = true,
            batchPerPlayer = true), investigate()),
        activated(cost(mana("{1}{G}"), CostPart.Exile(CostObjects.Choose(creature, count = n(1)), from = Zone.Graveyard)), investigate(), gainLife(2)),
    )

    // CR 701.26a, 502.3: its controller's next untap step, whoever that is by then
    @Test
    fun pushForAnswers() = card(
        name = "Push for Answers",
        cost = "{1}{U}",
        type = "Sorcery",
        text = """
            Tap target creature. It doesn't untap during its controller's next untap step.
            Investigate. $clueText
        """,
    ) parsesTo abilities(
        spell(tapIt(target("creature")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creature"))))),
            investigate(), targets = listOf(slot("creature", creature))),
    )

    // CR 701.8a
    @Test
    fun grubOut() = card(
        name = "Grub Out",
        cost = "{2}{G}",
        type = "Sorcery",
        text = """
            Destroy target artifact or enchantment.
            Investigate. $clueText
        """,
    ) parsesTo abilities(
        spell(destroy(target("permanent")), investigate(), targets = listOf(slot("permanent", or(artifact, enchantment)))),
    )

    // CR 613.4c, 702.12b
    @Test
    fun outlastTheNight() = card(
        name = "Outlast the Night",
        cost = "{2}{W}",
        type = "Instant",
        text = """
            Target creature gets +1/+0 and gains indestructible until end of turn. (Damage and effects that say "destroy" don't destroy it.)
            Investigate. $clueText
        """,
    ) parsesTo abilities(
        spell(pump(target("creature"), 1, 0, has(Keyword.Indestructible)), investigate(), targets = listOf(slot("creature", creature))),
    )

    // CR 701.21a (three of your own Clues as a cost), 701.23d: a search for "a card" must find one: no minimum said is as many as the maximum
    @Test
    fun moonfolkJournal() = card(
        name = "Moonfolk Journal",
        cost = "{5}",
        type = "Legendary Artifact — Book",
        text = """
            At the beginning of your upkeep, investigate. $clueText
            {T}, Sacrifice three Clues: Search your library for a card, put that card into your hand, then shuffle.
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), investigate()),
        activated(cost(tap, CostPart.Sacrifice(CostObjects.Choose(sub("Clue"), count = n(3)))),
            search(cardFilter), move(Objects.Bound("found"), Zone.Hand), shuffle),
    )

    // CR 207.2c (landfall), 122.1
    @Test
    fun tirelessStalker() = card(
        name = "Tireless Stalker",
        cost = "{2}{G}",
        type = "Creature — Human Scout",
        pt = "3/2",
        text = """
            Landfall — Whenever a land you control enters, investigate. $clueText
            Whenever you sacrifice a Clue, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        triggered(landfall, investigate(), abilityWord = "Landfall"),
        triggered(youSacrificeAClue, counters(Objects.Self)),
    )

    // CR 601.2i
    @Test
    fun trailOfHints() = card(
        name = "Trail of Hints",
        cost = "{2}{U}",
        type = "Enchantment",
        text = "Whenever you cast an instant or sorcery spell, investigate. $clueText",
    ) parsesTo abilities(triggered(youCast(or(instant, sorcery)), investigate()))

    // CR 700.4, 111.1 (a token is no card, but a nontoken creature is any other)
    @Test
    fun ulvenmoorMysteries() = card(
        name = "Ulvenmoor Mysteries",
        cost = "{2}{G}",
        type = "Enchantment",
        text = """
            Whenever a nontoken creature you control dies, investigate. $clueText
            Whenever you sacrifice a Clue, create a 1/1 white Human Soldier creature token.
        """,
    ) parsesTo abilities(
        triggered(dies(and(not(token), creature, you)), investigate()),
        triggered(youSacrificeAClue, create(creatureToken("Human Soldier", listOf(Color.White), 1, 1))),
    )

    // ---- The same wordings with other words

    // CR 107.3a (X announced as the spell is cast), 608.2h (X defined by the text: worked out as the ability resolves), 608.2c ("that many": the damage dealt)
    @Test
    fun investigateSeveralTimes() {
        card(name = "Casework Backlog", cost = "{X}{U}", type = "Instant", text = "Investigate X times. $clueText") parsesTo
            abilities(spell(investigate(Value.Announced("X")), announced = listOf("X")))
        card(
            name = "Backlog Archivist", cost = "{3}{U}", type = "Creature — Spirit Detective", pt = "2/2",
            text = """
                When this creature enters, investigate X times, where X is the number of opponents you have. $clueText
                Whenever this creature deals combat damage to a player, investigate that many times.
            """,
        ) parsesTo abilities(
            triggered(entersSelf, investigate(Value.CountPlayers(Players.Each(PlayerFilter.Opponent)))),
            triggered(combatDamageToAPlayer, investigate(Value.EventAmount)),
        )
    }

    // CR 701.8b: only what was destroyed counts, as it was then (CR 608.2i); "investigate for each" is you
    @Test
    fun investigateForEachDestroyedThisWay() = card(
        name = "Sweep of the Old Quarter", cost = "{3}{W}{W}", type = "Sorcery",
        text = "Destroy all creatures. Investigate for each nontoken creature destroyed this way. $clueText",
    ) parsesTo abilities(spell(
        doing(Effect.Destroy(Objects.Each(creature), preBind = "destroyed this way")),
        investigate(Value.Count(Objects.Where(Objects.Bound("destroyed this way"), and(not(token), creature)))),
    ))

    // CR 603.2c: "one or more" sources are one batch, however many players or permanents they deal damage to; one source's damage to several is one
    // occurrence; "it" is that source, not those dealt damage (CR 608.2c). CR 120.7: a source is whatever object deals the damage
    @Test
    fun damageToOneOrMore() {
        card(
            name = "Quarter Watch Sergeant", cost = "{2}{G}", type = "Creature — Human Warrior", pt = "2/2",
            text = """
                Whenever this creature deals combat damage to one or more blocking creatures, put a +1/+1 counter on it.
                Whenever one or more creatures you control deal combat damage to one or more players, proliferate.
            """,
        ) parsesTo abilities(
            triggered(dealsDamageToOneOrMore(self, RecipientFilter(objects = and(ObjectFilter.HasStatus(Status.Blocking), creature)), combat = true), counters(Objects.Self)),
            triggered(Trigger.On(listOf(EventPattern.Damage(creatureYouControl, RecipientFilter(players = PlayerFilter.Any), combat = true)), oneOrMore = true),
                doing(Effect.Action(KeywordAction.Proliferate))),
        )
        card(
            name = "Ember Quarter Zealot", cost = "{2}{R}", type = "Creature — Human Warrior", pt = "2/2",
            text = """
                Whenever a red source you control deals damage to one or more permanents and/or players, put a +1/+1 counter on this creature.
                Whenever a source you control deals noncombat damage to one or more of your opponents, you gain 1 life.
                Whenever another creature you control deals damage to one or more creatures, untap it.
            """,
        ) parsesTo abilities(
            triggered(dealsDamageToOneOrMore(and(ObjectFilter.OfColor(Color.Red), you),
                RecipientFilter(objects = permanentFilter, players = PlayerFilter.Any)), counters(Objects.Self)),
            triggered(dealsDamageToOneOrMore(you, RecipientFilter(players = PlayerFilter.Opponent), combat = false), gainLife(1)),
            triggered(dealsDamageToOneOrMore(and(another, creature, you), RecipientFilter(objects = creature)), untapIt(Objects.EventObject(EventRole.Source))),
        )
    }

    // CR 603.4, 701.21a: permanents of any kind; each sacrificed one counts, whether they were sacrificed at once or not
    @Test
    fun sacrificedNThisTurn() = card(
        name = "Quarter Cellar Keeper", cost = "{1}{B}", type = "Creature — Human Rogue", pt = "1/3",
        text = """
            At the beginning of your end step, if you've sacrificed two or more permanents this turn, draw a card.
            {T}: Draw a card. Activate only if you sacrificed three or more Clues this turn.
        """,
    ) parsesTo abilities(
        triggered(yourEndStep, draw(1), interveningIf = youSacrificedThisTurn(2, you)),
        activated(cost(tap), draw(1), rules = anyTime.copy(condition = youSacrificedThisTurn(3, yourClue))),
    )
}
