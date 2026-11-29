package arcanum.parser.sets.afr

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Mode
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * AFR chunk 02: modal spells and triggers with named modes (flavor words, CR 207.2d), "choose target …" and die rolls with results tables
 * (CR 706.3). The test cards are invented: new names, the real cards' exact oracle text with the new names.
 */
class AfrChunk02ChoicesAndRollsTest {

    private fun modal(vararg options: Mode) = Ability.Spell(Instructions(modes = modes(*options)))
    private fun modalEnters(vararg options: Mode) = Ability.Triggered(entersSelf, Instructions(modes = modes(*options)))
    private val roll = doing(Effect.RollDie(20, 1, Players.You, bind = "roll"))
    private fun rolled(comparison: Comparison, n: Int) = Condition.Compare(Value.Bound("roll"), comparison, n(n))
    /** CR 706.3a: "N1—N2 | …" is "If the result was in this range, …". */
    private fun results(low: Int, high: Int, vararg then: Step) =
        Step.If(Condition.And(listOf(rolled(Comparison.AtLeast, low), rolled(Comparison.AtMost, high))), then.toList())
    private fun result(exactly: Int, vararg then: Step) = Step.If(rolled(Comparison.Equal, exactly), then.toList())
    private val creatureAnOpponentControls = slot("creature", creatureOpponentControls)
    private val yourCreatures = Objects.Each(creatureYouControl)

    // CR 706.3a, b: the roll, its modifiers and its results table are one ability; CR 608.2b: the target, chosen as it triggers
    @Test
    fun psionicSpellweaver() = card(
        name = "Psionic Spellweaver",
        cost = "{4}{U}",
        type = "Creature — Human Elf Shaman Sorcerer",
        pt = "3/4",
        text = """
            Psionic Spells — When this creature enters, choose target instant or sorcery card in your graveyard, then roll a d20.
            1—9 | You may put that card on top of your library.
            10—20 | Return that card to your hand.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, roll,
            results(1, 9, Step.May(listOf(move(target("card"), Zone.Library, position = 0)), player = Players.You)),
            results(10, 20, move(target("card"), Zone.Hand)),
            targets = listOf(slot("card", inYourGraveyard(or(instant, sorcery)))), abilityWord = "Psionic Spells"),
    )

    // CR 700.2; CR 701.21a: each opponent sacrifices one of their choice
    @Test
    fun glaringEyetyrant() = card(
        name = "Glaring Eyetyrant",
        cost = "{4}{B}{B}",
        type = "Creature — Beholder",
        pt = "6/5",
        text = """
            When this creature enters, choose one —
            • Antimagic Cone — Each opponent sacrifices an enchantment of their choice.
            • Fear Ray — Creatures you control gain menace until end of turn. (A creature with menace can't be blocked except by two or more creatures.)
        """,
    ) parsesTo abilities(
        modalEnters(
            mode(Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", listOf(
                Step.Choose(Choice.Objects(and(enchantment, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("opponent")))), n(1), n(1)),
                    bind = "sacrificed", chooser = Players.Bound("opponent")),
                doing(Effect.Sacrifice(Objects.Bound("sacrificed")))), together = true)),
            mode(gains(yourCreatures, Keyword.Menace)),
        ),
    )

    // CR 400.7, 608.2c: the exiled card, checked in exile ("a card with flash"); CR 608.2b: "Otherwise" is the other branch
    @Test
    fun probeForSnares() = card(
        name = "Probe for Snares",
        cost = "{1}{B}",
        type = "Sorcery",
        text = "Target opponent reveals their hand. You choose a nonland card from it. Exile that card. If an instant card or a card with flash is exiled this way, they lose 1 life. Otherwise, you lose 1 life.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "revealed")),
            Step.Choose(Choice.Objects(nonland, n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
            ifThen(Condition.Compare(Value.Count(Objects.Where(Objects.Bound("exiled"),
                    and(or(instant, and(cardFilter, kw(Keyword.Flash.kind))), inZone(Zone.Exile)))), Comparison.AtLeast, n(1)),
                loseLife(1, Players.Target("opponent")),
                otherwise = listOf(loseLife(1))),
            targets = listOf(targetOpponent)),
    )

    // CR 700.2
    @Test
    fun daybreakAcolyte() = card(
        name = "Daybreak Acolyte",
        cost = "{1}{W}",
        type = "Creature — Human Cleric",
        pt = "1/3",
        text = """
            When this creature enters, choose one —
            • Cure Wounds — You gain 2 life.
            • Dispel Magic — Destroy target enchantment.
            • Gentle Repose — Exile target card from a graveyard.
        """,
    ) parsesTo abilities(
        modalEnters(
            mode(gainLife(2)),
            mode(destroy(target("enchantment")), targets = listOf(slot("enchantment", enchantment))),
            mode(move(target("card"), Zone.Exile, postBind = "exiled"), targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard))))),
        ),
    )

    // CR 700.2
    @Test
    fun rousingMinstrel() = card(
        name = "Rousing Minstrel",
        cost = "{3}{G}",
        type = "Creature — Elf Bard",
        pt = "3/3",
        text = """
            When this creature enters, choose one —
            • Bardic Inspiration — Target creature gets +2/+2 until end of turn.
            • Song of Rest — You gain 3 life.
        """,
    ) parsesTo abilities(
        modalEnters(
            mode(pump(target("creature"), 2, 2), targets = listOf(slot("creature", creature))),
            mode(gainLife(3)),
        ),
    )

    // CR 107.3m: X in this permanent's enters trigger, its modes too, is the X it was cast with; CR 601.2c: "up to X" targets with a total
    // mana value; CR 400.7: "they" are the returned permanents
    @Test
    fun vorcathLordOfUndeath() {
        val x = Value.CastX(Objects.Self)
        val minusX = Value.Times(x, -1)
        card(
            name = "Vorcath, Lord of Undeath",
            cost = "{X}{2}{B}{R}",
            type = "Legendary Creature — Demon",
            pt = "5/3",
            text = """
                Flying, trample
                When Vorcath enters, choose one —
                • Each other creature gets -X/-X until end of turn. You lose X life.
                • Return up to X target creature cards with total mana value X or less from your graveyard to the battlefield. They gain haste until end of turn.
            """,
        ) parsesTo abilities(
            Keyword.Flying,
            Keyword.Trample,
            modalEnters(
                mode(untilEndOfTurn(Objects.Each(and(another, creature)), Mechanic.ModifyPowerToughness(minusX, minusX)),
                    doing(Effect.LoseLife(Players.You, x))),
                mode(move(target("cards"), Zone.Battlefield, postBind = "moved-cards"),
                    gains(Objects.Bound("moved-cards"), Keyword.Haste),
                    targets = listOf(TargetSlot("cards", TargetKind.Objects(inYourGraveyard(creature)), min = n(0), max = x,
                        totalAtMost = Choice.TotalLimit(arcanum.api.NumericProperty.ManaValue, x)))),
            ),
        )
    }

    // CR 706.3a: a single number and ranges; CR 608.2d: its owner chooses top or bottom; CR 611.2a: control until the end of your next turn
    @Test
    fun giftOfCoercion() = card(
        name = "Gift of Coercion",
        cost = "{2}{U}",
        type = "Sorcery",
        text = """
            Choose target creature an opponent controls, then roll a d20.
            1—9 | Return it to its owner's hand.
            10—19 | Its owner puts it on their choice of the top or bottom of their library.
            20 | Gain control of it until the end of your next turn.
        """,
    ) parsesTo abilities(
        spell(roll,
            results(1, 9, move(target("creature"), Zone.Hand)),
            results(10, 19,
                Step.Choose(Choice.Option(listOf("top", "bottom")), bind = "position", chooser = Players.OwnerOf(target("creature"))),
                ifThen(Condition.Chose("position", "top"), move(target("creature"), Zone.Library, position = 0),
                    otherwise = listOf(move(target("creature"), Zone.Library, position = -1)))),
            result(20, untilEndOfYourNextTurn(target("creature"), Mechanic.ControlledBy(Players.You))),
            targets = listOf(creatureAnOpponentControls)),
    )

    // CR 706.3a; CR 502.3: it doesn't untap during its controller's next untap step
    @Test
    fun heirOfTheFrozenHells() = card(
        name = "Heir of the Frozen Hells",
        cost = "{2}{U}",
        type = "Creature — Tiefling Shaman",
        pt = "2/1",
        text = """
            Flash
            Cone of Cold — When this creature enters, choose target creature an opponent controls, then roll a d20.
            1—9 | Tap that creature.
            10—20 | Tap that creature. It doesn't untap during its controller's next untap step.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, roll,
            results(1, 9, tapIt(target("creature"))),
            results(10, 20, tapIt(target("creature")),
                doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                    Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creature")))))),
            targets = listOf(creatureAnOpponentControls), abilityWord = "Cone of Cold"),
    )

    // CR 107.1a: half, rounded up; CR 608.2d: the spell's controller chooses which
    @Test
    fun scatterTheCompany() {
        val theirs = and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player"))))
        val half = Value.Half(count(theirs), roundUp = true)
        card(
            name = "Scatter the Company",
            cost = "{3}{U}{U}",
            type = "Sorcery",
            text = "Choose target player. Return half the creatures they control to their owner's hand, rounded up.",
        ) parsesTo abilities(
            spell(
                Step.Choose(Choice.Objects(theirs, half, half), bind = "chosen", chooser = Players.You),
                move(Objects.Bound("chosen"), Zone.Hand),
                targets = listOf(targetPlayer)),
        )
    }

    // CR 700.2; CR 205.1b: "becomes that creature type" replaces its creature types; CR 613.1d, f, 613.4b: types, abilities, base P/T
    @Test
    fun beastForm() {
        fun shape(p: Int, t: Int, type: String, keyword: Ability) = mode(
            untilEndOfTurn(target("creature"), Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype(type))), replaceSubtypes = true),
                Mechanic.SetPowerToughness(n(p), n(t)), has(keyword)),
            targets = listOf(slot("creature", creatureYouControl)))
        card(
            name = "Beast Form",
            cost = "{G}",
            type = "Instant",
            text = """
                Choose one. Until end of turn, target creature you control has that base power and toughness, becomes that creature type, and gains that ability.
                • 1/3 Turtle with hexproof.
                • 1/5 Spider with reach.
                • 3/3 Elephant with trample.
            """,
        ) parsesTo abilities(
            modal(shape(1, 3, "Turtle", Keyword.Hexproof), shape(1, 5, "Spider", Keyword.Reach), shape(3, 3, "Elephant", Keyword.Trample)),
        )
    }

    // CR 101.2: that player can't cast spells; CR 305.1, 601.2a: you may play the top card of their library (whichever card is on top),
    // CR 609.4b: spending mana as though it were mana of any color
    @Test
    fun zanthraxGuildOverlord() {
        val opponent = Players.Target("opponent")
        card(
            name = "Zanthrax, Guild Overlord",
            cost = "{4}{U}{B}",
            type = "Legendary Creature — Beholder",
            pt = "5/6",
            text = "At the beginning of your upkeep, choose target opponent. Until end of turn, that player can't cast spells, you may look at the top card of their library any time, you may play the top card of their library, and you may spend mana as though it were mana of any color to cast spells this way.",
        ) parsesTo abilities(
            triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
                doing(Effect.ApplyMechanics(listOf(Mechanic.CantCast(ObjectFilter.Any)), Affected.Players(opponent), Duration.EndOfTurn)),
                doing(Effect.ApplyMechanics(listOf(Mechanic.MayLookAt(Objects.LibraryCards(opponent, n(1), fromTop = true))), Affected.Players(Players.You),
                    Duration.EndOfTurn)),
                untilEndOfTurn(Objects.Each(and(inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.Is(opponent)))),
                    Mechanic.MayPlay(Zone.Library, PlayKind.Play, topOnly = true, holder = PlayerFilter.You, manaAsAnyColorOnly = true)),
                targets = listOf(targetOpponent)),
        )
    }

    // CR 700.2
    @Test
    fun youReachAStream() = card(
        name = "You Reach a Stream",
        cost = "{1}{U}",
        type = "Instant",
        text = """
            Choose one —
            • Fight the Current — Return target nonland permanent to its owner's hand.
            • Find a Crossing — Target creature gets +1/+0 until end of turn and can't be blocked this turn.
        """,
    ) parsesTo abilities(
        modal(
            mode(move(target("permanent"), Zone.Hand), targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
            mode(pump(target("creature"), 1, 0, Mechanic.CantBeBlocked), targets = listOf(slot("creature", creature))),
        ),
    )

    // CR 700.2
    @Test
    fun youStumbleOnTheHyenaDen() = card(
        name = "You Stumble on the Hyena Den",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            Choose one —
            • Intimidate Them — Up to two target creatures can't block this turn.
            • Fend Them Off — Target creature gets +3/+1 until end of turn.
        """,
    ) parsesTo abilities(
        modal(
            mode(untilEndOfTurn(target("creatures"), Mechanic.CantBlock(ObjectFilter.Any)), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
            mode(pump(target("creature"), 3, 1), targets = listOf(slot("creature", creature))),
        ),
    )

    // CR 700.2; CR 609.4b: any colour of mana pays for the spell cast this way
    @Test
    fun youDiscoverSomeCaptives() = card(
        name = "You Discover Some Captives",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            Choose one —
            • Break Their Chains — Destroy target artifact.
            • Interrogate Them — Exile the top three cards of target opponent's library. Choose one of them. Until the end of your next turn, you may play that card, and you may spend mana as though it were mana of any color to cast it.
        """,
    ) parsesTo abilities(
        modal(
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
            mode(move(Objects.LibraryCards(Players.Target("opponent"), n(3), fromTop = true), Zone.Exile, postBind = "exiled"),
                Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("exiled")), bind = "chosen", chooser = Players.You),
                untilEndOfYourNextTurn(Objects.Bound("chosen"), Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You, manaAsAnyColorOnly = true)),
                targets = listOf(targetOpponent)),
        ),
    )

    // CR 700.2
    @Test
    fun youUncoverTheSchemersDen() = card(
        name = "You Uncover the Schemers' Den",
        cost = "{1}{U}{U}",
        type = "Instant",
        text = """
            Choose one —
            • Foil Their Scheme — Counter target spell.
            • Learn Their Secrets — Draw two cards, then discard two cards.
        """,
    ) parsesTo abilities(
        modal(
            mode(doing(Effect.Counter(target("spell"))), targets = listOf(slot("spell", spellFilter))),
            mode(draw(2), discard(2)),
        ),
    )

    // CR 700.2; CR 701.23a: search, reveal, then shuffle
    @Test
    fun youWanderIntoAClearing() = card(
        name = "You Wander Into a Clearing",
        cost = "{2}{G}",
        type = "Instant",
        text = """
            Choose one —
            • Journey On — Search your library for up to two basic land cards, reveal them, put them into your hand, then shuffle.
            • Make Camp — Return target permanent card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        modal(
            mode(search(basicLand(), max = 2, reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle),
            mode(move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(permanentCard)))),
        ),
    )

    // CR 700.2
    @Test
    fun youHearNoisesAtNight() = card(
        name = "You Hear Noises at Night",
        cost = "{1}{W}",
        type = "Instant",
        text = """
            Choose one —
            • Rouse the Party — Creatures you control get +1/+1 until end of turn.
            • Set Off Traps — This spell deals 5 damage to target attacking creature.
        """,
    ) parsesTo abilities(
        modal(
            mode(pump(yourCreatures, 1, 1)),
            mode(damage(5, toObjects(target("creature"))), targets = listOf(slot("creature", and(attacking, creature)))),
        ),
    )

    // CR 700.2; CR 401.4: the rest on the bottom in a random order
    @Test
    fun youGatherAtAnInn() = card(
        name = "You Gather at an Inn",
        cost = "{2}{G}{G}",
        type = "Sorcery",
        text = """
            Choose one —
            • Form a Party — Look at the top five cards of your library. You may reveal any number of creature cards from among them and put them into your hand. Put the rest on the bottom of your library in a random order.
            • Start a Brawl — Creatures you control get +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        modal(
            mode(doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(5), fromTop = true), Players.You, bind = "seen")),
                Step.Choose(Choice.Objects(creature, n(0), null, from = Objects.Bound("seen")), bind = "revealed", chooser = Players.You),
                doing(Effect.Reveal(Objects.Bound("revealed"))),
                move(Objects.Bound("revealed"), Zone.Hand),
                doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("revealed")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
            mode(pump(yourCreatures, 2, 2)),
        ),
    )

    // CR 700.2
    @Test
    fun youSpotASentryComing() = card(
        name = "You Spot a Sentry Coming",
        cost = "{U}",
        type = "Instant",
        text = """
            Choose one —
            • Distract the Guard — Tap target creature.
            • Hide — Target creature you control gains hexproof until end of turn. (It can't be the target of spells or abilities your opponents control.)
        """,
    ) parsesTo abilities(
        modal(
            mode(tapIt(target("creature")), targets = listOf(slot("creature", creature))),
            mode(gains(target("creature"), Keyword.Hexproof), targets = listOf(slot("creature", creatureYouControl))),
        ),
    )

    // CR 700.2; CR 111.1
    @Test
    fun youSpyTwoGoblins() = card(
        name = "You Spy Two Goblins",
        cost = "{2}{R}",
        type = "Instant",
        text = """
            Choose one —
            • Charge Them — Creatures you control get +2/+0 until end of turn.
            • Befriend Them — Create two 1/1 red Goblin creature tokens.
        """,
    ) parsesTo abilities(
        modal(
            mode(pump(yourCreatures, 2, 0)),
            mode(create(creatureToken("Goblin", listOf(Color.Red), 1, 1), n(2))),
        ),
    )

    // CR 700.2
    @Test
    fun youreWaylaidOnThePath() = card(
        name = "You're Waylaid on the Path",
        cost = "{W}",
        type = "Instant",
        text = """
            Choose one —
            • Make a Retreat — Return target creature you control to its owner's hand.
            • Stand and Fight — Target creature gets +1/+3 until end of turn.
        """,
    ) parsesTo abilities(
        modal(
            mode(move(target("creature"), Zone.Hand), targets = listOf(slot("creature", creatureYouControl))),
            mode(pump(target("creature"), 1, 3), targets = listOf(slot("creature", creature))),
        ),
    )

    private fun untilEndOfYourNextTurn(objects: Objects, vararg mechanics: Mechanic): Step =
        doing(Effect.ApplyMechanics(mechanics.toList(), Affected.Objects(objects), Duration.UntilEndOfYourNextTurn))
}
