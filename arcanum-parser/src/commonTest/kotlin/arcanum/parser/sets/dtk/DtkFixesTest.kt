package arcanum.parser.sets.dtk

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.KeywordKind
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.thisWay
import kotlin.test.Test
import kotlin.test.assertEquals

/** DTK fixes: other sets' cards that read since the set's wordings (a creature put in for a turn, permanents turned face down, names repeated), and what
 * blitz and evoke cost you pay. */
class DtkFixesTest {
    private fun haste(objects: Objects): Step =
        doing(Effect.ApplyMechanics(listOf(has(Keyword.Haste)), Affected.Objects(objects), Duration.Indefinitely))

    // CR 603.7a, 603.12: the card is put into the library as the delayed trigger resolves, so "when you do" is about that, not about making the trigger;
    // CR 603.7c: only while it is still on the battlefield
    @Test
    fun whenYouDoAfterADelayedTriggerBelongsToIt() = card(
        name = "Harbor Survey Skiff",
        cost = "{6}",
        type = "Artifact Creature — Construct",
        pt = "4/4",
        text = "Landfall — Whenever a land you control enters, you may put a creature card from your hand onto the battlefield. That creature gains haste. " +
            "At the beginning of the next end step, put it on the bottom of your library. When you do, draw a card.",
    ) parsesTo abilities(
        triggered(enters(and(land, you)),
            Step.Choose(Choice.Objects(and(creature, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield, postBind = "put chosen"),
            haste(Objects.Bound("put chosen")),
            delayed(nextEndStep,
                doing(Effect.Move(Objects.Where(Objects.Bound("put chosen"), inZone(Zone.Battlefield)), Destination(Zone.Library, libraryPosition = -1),
                    postBind = "done this way")).thisWay(),
                ifThen(Condition.NonEmpty("done this way"), reflexive(draw(1)))),
            abilityWord = "Landfall"),
    )

    // CR 611.2a, 608.2c: "that creature" is the permanent the target became, with haste for as long as it stays
    @Test
    fun theReturnedCreatureGainsHaste() = card(
        name = "Call the Fallen King",
        cost = "{1}{B}",
        type = "Instant — Arcane",
        text = """
            Return target legendary creature card from your graveyard to the battlefield. That creature gains haste. Exile it at the beginning of the next end step.
            Splice onto Arcane {2}{B} (As you cast an Arcane spell, you may reveal this card from your hand and pay its splice cost. If you do, add this card's effects to that spell.)
        """,
    ) parsesTo abilities(
        spell(
            move(target("card"), Zone.Battlefield, postBind = "moved-card"),
            haste(Objects.Bound("moved-card")),
            delayed(nextEndStep, move(Objects.Bound("moved-card"), Zone.Exile, postBind = "exiled")),
            targets = listOf(slot("card", inYourGraveyard(legendary, creature)))),
        Keyword.Splice(sub("Arcane"), manaCost("{2}{B}")),
    )

    // CR 608.2c, 701.21a: "that creature" and "it" are the revealed card once it is on the battlefield
    @Test
    fun theRevealedCreatureGainsHaste() = card(
        name = "Rite of Fleeting Embers",
        cost = "{3}{R/G}",
        type = "Enchantment",
        text = "{2}{R/G}: Reveal the top card of your library. If it isn't a creature card, put it into your graveyard. Otherwise, put that card onto the battlefield. " +
            "That creature gains haste. Sacrifice it at the beginning of the next end step.",
    ) parsesTo abilities(
        activated(manaCost("{2}{R/G}"),
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
            ifThen(Condition.ObjectMatches(Objects.Bound("revealed"), not(creature)), move(Objects.Bound("revealed"), Zone.Graveyard),
                otherwise = listOf(move(Objects.Bound("revealed"), Zone.Battlefield))),
            haste(Objects.Bound("revealed")),
            delayed(nextEndStep, doing(Effect.Sacrifice(Objects.Bound("revealed"), by = Players.You)))),
    )

    // CR 603.2, 603.4: the name and the counters are part of what triggers, looked at as the spell is cast, no intervening "if"
    @Test
    fun aSpellNamedLikeACardInYourGraveyard() = card(
        name = "Echoing Ascent",
        cost = "{1}{R}",
        type = "Enchantment",
        text = """
            Whenever you cast an instant or sorcery spell that has the same name as a card in your graveyard, you may put a quest counter on this enchantment.
            Whenever you cast an instant or sorcery spell while this enchantment has two or more quest counters on it, you may copy that spell. You may choose new targets for the copy.
        """,
    ) parsesTo abilities(
        triggered(youCast(and(or(instant, sorcery), spellFilter, ObjectFilter.SameNameAs(Objects.Each(inYourGraveyard())))),
            Step.May(listOf(counters(Objects.Self, kind = CounterKind.Named("quest"))), player = Players.You)),
        triggered(youCast(or(instant, sorcery)),
            Step.May(listOf(doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), Players.You, newTargets = true))), player = Players.You),
            triggersOnlyIf = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(CounterKind.Named("quest"), atLeast = 2))),
    )

    // CR 705.2, 708.2a
    @Test
    fun turnedFaceDownByALostFlip() = card(
        name = "Moody Ravager",
        cost = "{6}{R}",
        type = "Creature — Beast",
        pt = "5/5",
        text = """
            At the beginning of your upkeep, flip a coin. If you lose the flip, turn this creature face down.
            Morph {5}{R} (You may cast this card face down as a 2/2 creature for {3}. Turn it face up any time for its morph cost.)
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            doing(Effect.FlipCoin(Players.You, bind = "flip")),
            ifThen(Condition.Not(Condition.WonFlip("flip")), doing(Effect.TurnFaceDown(Objects.Self)))),
        Keyword.Morph(manaCost("{5}{R}")),
    )

    // CR 602.1, 708.2a
    @Test
    fun turnsItselfFaceDown() = card(
        name = "Wall of Half-Truths",
        cost = "{1}{U}",
        type = "Creature — Wall",
        pt = "0/5",
        text = """
            Defender (This creature can't attack.)
            {3}: Turn this creature face down.
            Morph {U} (You may cast this card face down as a 2/2 creature for {3}. Turn it face up any time for its morph cost.)
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(manaCost("{3}"), doing(Effect.TurnFaceDown(Objects.Self))),
        Keyword.Morph(manaCost("{U}")),
    )

    /** "[Keyword] costs you pay cost {2} less." (CR 118.9d, 601.2f): the spells you cast for that keyword's cost. */
    private fun twoLess(keyword: KeywordKind) = static(Mechanic.CostChange(and(spellFilter, ObjectFilter.WasPaid(keyword, times = 1), you),
        CostChange.Less(ManaCost.parse("{2}")!!, n(1))))

    // CR 118.9d, 601.2f, 702.152a
    @Test
    fun blitzCostsYouPayCostLess() = card(
        name = "Alley Foreman",
        cost = "{2}{R}",
        type = "Creature — Devil Citizen",
        pt = "2/2",
        text = """
            Blitz costs you pay cost {2} less (as long as this creature is on the battlefield).
            Blitz {2}{R}
        """,
    ) parsesTo abilities(twoLess(Keyword.Blitz.Kind), Keyword.Blitz(manaCost("{2}{R}")))

    // CR 118.9d, 601.2f, 702.74a
    @Test
    fun evokeCostsYouPayCostLess() = card(
        name = "Tidal Herald",
        cost = "{2}{U}",
        type = "Creature — Merfolk Wizard",
        pt = "2/2",
        text = "Evoke costs you pay cost {2} less.",
    ) parsesTo abilities(twoLess(Keyword.Evoke.Kind))

    // ---- "Those creatures" after an instruction that counted them (CR 608.2c, 608.2h): named before it, whatever it does with the number

    private val those = Objects.Bound("those")
    private fun thoseAre(filter: ObjectFilter): Step = Step.Bind(Objects.Each(filter), "those")
    private val withCounter = and(creatureYouControl, ObjectFilter.HasCounter(p1p1, 1))

    @Test
    fun thoseCreaturesAreTheOnesTheDrawCounted() = card(
        name = "Muster the Tended",
        cost = "{2}{G}",
        type = "Instant",
        text = "Draw a card for each creature you control with a +1/+1 counter on it. Those creatures gain indestructible until end of turn.",
    ) parsesTo abilities(
        spell(thoseAre(withCounter), doing(Effect.Draw(Players.You, count(withCounter))), gains(those, Keyword.Indestructible)),
    )

    @Test
    fun thoseCreaturesAreTheOnesTheLifeGainCounted() = card(
        name = "Ledger of Kind Deeds",
        cost = "{2}{W}",
        type = "Instant",
        text = "You gain 1 life for each creature you control with a +1/+1 counter on it. Those creatures get +1/+1 and gain trample until end of turn.",
    ) parsesTo abilities(
        spell(thoseAre(withCounter), doing(Effect.GainLife(Players.You, count(withCounter))), pump(those, 1, 1, has(Keyword.Trample))),
    )

    @Test
    fun thoseCreaturesAreTheOnesTheDamageCounted() = card(
        name = "Volley of the Vanguard",
        cost = "{2}{R}",
        type = "Instant",
        text = "This spell deals damage to target opponent equal to the number of attacking creatures you control. Those creatures gain lifelink until end of turn.",
    ) parsesTo abilities(
        spell(thoseAre(and(attacking, creatureYouControl)), damage(count(and(attacking, creatureYouControl)), Recipients(players = Players.Target("opponent"))),
            gains(those, Keyword.Lifelink), targets = listOf(targetOpponent)),
    )

    @Test
    fun thoseCreaturesAreTheOnesTheTokensAreFor() = card(
        name = "Spoils for the Host",
        cost = "{2}{R}",
        type = "Sorcery",
        text = "Create a Treasure token for each creature you control. Those creatures gain haste until end of turn.",
    ) parsesTo abilities(
        spell(thoseAre(creatureYouControl), createTreasure(count(creatureYouControl)), gains(those, Keyword.Haste)),
    )

    @Test
    fun thoseTokensAreTheOnesTheDrawCounted() = card(
        name = "Roll Call of Tokens",
        cost = "{2}{U}",
        type = "Sorcery",
        text = "Draw a card for each creature token you control. Those tokens gain flying until end of turn. Untap those creatures.",
    ) parsesTo abilities(
        spell(thoseAre(and(creature, token, you)), doing(Effect.Draw(Players.You, count(and(creature, token, you)))), gains(those, Keyword.Flying), untapIt(those)),
    )

    @Test
    fun thosePermanentsAreTheOnesCountedAndCanBeUntapped() = card(
        name = "Rest for the Weary Host",
        cost = "{2}{W}",
        type = "Sorcery",
        text = "You gain 1 life for each tapped artifact you control. Untap those permanents.",
    ) parsesTo abilities(
        spell(thoseAre(and(tapped, artifact, you)), doing(Effect.GainLife(Players.You, count(and(tapped, artifact, you)))), untapIt(those)),
    )

    // CR 608.2c: "those creatures" could be the creatures created too: not read, never guessed
    @Test
    fun thoseCreaturesAfterCreatureTokensAreNotGuessed() {
        val text = "Create a 1/1 white Soldier creature token for each creature you control. Those creatures gain haste until end of turn."
        assertEquals(listOf<Ability>(Ability.Unparsed(text)), OracleParser.parse(OracleCard("Census of the Forge", "{2}{W}", "Sorcery", text)).abilities)
    }

    // ---- One "where X is ..." for several instructions: X is named before the first of them (CR 107.3i, 608.2h)

    private val x = Value.Bound("X")
    private fun xIs(value: Value): Step = Step.BindValue(value, "X")

    @Test
    fun xOfSeveralInstructionsIsCountedOnce() = card(
        name = "Pact of the Mustered",
        cost = "{0}",
        type = "Sorcery",
        text = "You draw X cards and you lose X life, where X is the number of creatures you control.",
    ) parsesTo abilities(
        spell(xIs(count(creatureYouControl)), doing(Effect.Draw(Players.You, x)), doing(Effect.LoseLife(Players.You, x))),
    )

    @Test
    fun xThatIsCardsInAGraveyardIsCountedOnce() = card(
        name = "Dirge of the Buried",
        cost = "{0}",
        type = "Sorcery",
        text = "You draw X cards and you gain X life, where X is the number of creature cards in your graveyard.",
    ) parsesTo abilities(
        spell(xIs(count(and(creature, inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You)))),
            doing(Effect.Draw(Players.You, x)), doing(Effect.GainLife(Players.You, x))),
    )

    @Test
    fun xThatIsAPowerIsFoundOnce() = card(
        name = "Ode to the Mightiest",
        cost = "{0}",
        type = "Sorcery",
        text = "You draw X cards and you gain X life, where X is the greatest power among creatures you control.",
    ) parsesTo abilities(
        spell(xIs(Value.Of(NumericProperty.Power, Objects.Each(creatureYouControl), Combine.Greatest)),
            doing(Effect.Draw(Players.You, x)), doing(Effect.GainLife(Players.You, x))),
    )

    // CR 603.7c: what a delayed trigger does finds its X as that trigger resolves
    @Test
    fun xOfADelayedTriggerIsNamedInIt() = card(
        name = "Omen of the Mustered",
        cost = "{0}",
        type = "Sorcery",
        text = "At the beginning of the next end step, you draw X cards and you lose X life, where X is the number of creatures you control.",
    ) parsesTo abilities(
        spell(doing(Effect.CreateDelayedTrigger(Trigger.On(EventPattern.StepBegins(TurnStep.End, PlayerFilter.Any)), Instructions(steps = listOf(
            xIs(count(creatureYouControl)), doing(Effect.Draw(Players.You, x)), doing(Effect.LoseLife(Players.You, x))))))),
    )

    // CR 608.2h: one instruction finds its number as it is followed: nothing to name
    @Test
    fun xOfOneInstructionNamesNothing() = card(
        name = "Census of the Mustered",
        cost = "{0}",
        type = "Sorcery",
        text = "You draw X cards, where X is the number of creatures you control.",
    ) parsesTo abilities(
        spell(doing(Effect.Draw(Players.You, count(creatureYouControl)))),
    )
}
