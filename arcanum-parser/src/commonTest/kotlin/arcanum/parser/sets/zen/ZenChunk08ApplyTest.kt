package arcanum.parser.sets.zen

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** The ZEN cards that change creatures until end of turn, and a fog, with invented names and the real cards' oracle text. */
class ZenChunk08ApplyTest {
    private val ally = sub("Ally")
    private val theCreature = slot("creature", creature)

    /** "Whenever this creature or another Ally you control enters, …" (CR 603.2: one ability, this creature's own entering too) */
    private fun onAlly(vararg steps: Step): Ability = triggered(enters(or(ObjectFilter.Is(Objects.Self), and(another, ally, you))), *steps)

    /** "you may have Ally creatures you control gain …" (CR 603.5, 608.2d, 611.2c) */
    private fun alliesMayGain(keyword: Keyword): Ability =
        onAlly(Step.May(listOf(gains(Objects.Each(and(ally, creature, you)), keyword)), player = Players.You))

    /** +1/+1 for each Forest you control, a nonbasic one too (CR 305.6, 608.2h). */
    private val perForest: Mechanic = count(and(sub("Forest"), you)).let { Mechanic.ModifyPowerToughness(it, it) }

    // CR 602.1a
    @Test
    fun galecallerAdept() = card(
        name = "Galecaller Adept", cost = "{U}", type = "Creature — Merfolk Wizard", pt = "1/1",
        text = "{1}{U}, {T}: Target creature gains flying until end of turn.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{U}"), tap), gains(target("creature"), Keyword.Flying), targets = listOf(theCreature)),
    )

    // CR 702.7
    @Test
    fun crestfallBerserker() = card(
        name = "Crestfall Berserker", cost = "{1}{R}", type = "Creature — Human Berserker Ally", pt = "2/1",
        text = "Whenever this creature or another Ally you control enters, you may have Ally creatures you control gain first strike until end of turn.",
    ) parsesTo abilities(alliesMayGain(Keyword.FirstStrike))

    // CR 702.20
    @Test
    fun thornsongBard() = card(
        name = "Thornsong Bard", cost = "{3}{G}", type = "Creature — Elf Rogue Bard Ally", pt = "1/4",
        text = "Whenever this creature or another Ally you control enters, you may have Ally creatures you control gain vigilance until end of turn.",
    ) parsesTo abilities(alliesMayGain(Keyword.Vigilance))

    // CR 702.9
    @Test
    fun saltsprayAerialist() = card(
        name = "Saltspray Aerialist", cost = "{4}{U}", type = "Creature — Merfolk Wizard Ally", pt = "2/3",
        text = "Whenever this creature or another Ally you control enters, you may have Ally creatures you control gain flying until end of turn.",
    ) parsesTo abilities(alliesMayGain(Keyword.Flying))

    // CR 608.2c, 608.2d: the choosing is optional and "if you do" asks about it; "Allies", not only creatures; CR 702.16a
    @Test
    fun kethraEvangel() = card(
        name = "Kethra Evangel", cost = "{2}{W}", type = "Creature — Human Cleric Ally", pt = "2/3",
        text = "Whenever this creature or another Ally you control enters, you may choose a color. If you do, Allies you control gain protection from the chosen color until end of turn.",
    ) parsesTo abilities(
        onAlly(
            Step.Pay(steps = listOf(Step.Choose(Choice.Color(), bind = "color", chooser = Players.You)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"),
                gains(Objects.Each(and(ally, you)), Keyword.Protection(ObjectFilter.OfColor(ColorRef.Chosen("color"))))),
        ),
    )

    // CR 608.2h
    @Test
    fun bellowOfTheThicket() = card(
        name = "Bellow of the Thicket", cost = "{G}", type = "Instant",
        text = "Target creature gets +1/+1 until end of turn for each Forest you control.",
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), perForest), targets = listOf(theCreature)),
    )

    // CR 615.1a, 609.7b: to anyone and anything (no recipient named)
    @Test
    fun brambletangle() = card(
        name = "Brambletangle", cost = "{1}{G}", type = "Instant",
        text = "Prevent all combat damage that would be dealt this turn by creatures without trample.",
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(
            listOf(Mechanic.Prevention(EventPattern.Damage(and(creature, not(kw(Keyword.Trample.kind))), RecipientFilter(), combat = true))),
            null, Duration.EndOfTurn))),
    )

    // CR 508.3a, 608.2h
    @Test
    fun rootgnawLarva() = card(
        name = "Rootgnaw Larva", cost = "{3}{G}", type = "Creature — Beast", pt = "2/2",
        text = "Whenever this creature attacks, it gets +1/+1 until end of turn for each Forest you control.",
    ) parsesTo abilities(
        triggered(attacksSelf, untilEndOfTurn(Objects.Self, perForest)),
    )

    // CR 601.2c: exactly two, both yours
    @Test
    fun zephyrborneCharge() = card(
        name = "Zephyrborne Charge", cost = "{2}{W}{W}", type = "Sorcery",
        text = "Two target creatures you control each get +2/+2 and gain flying until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("creatures"), 2, 2, has(Keyword.Flying)), targets = listOf(slot("creatures", creatureYouControl, min = 2, max = 2))),
    )

    // ---- "the chosen color" of a color chosen as the same ability resolves, not one a permanent remembers (CR 608.2c, 608.2d; 607.2d)

    private val chooseColor: Step = Step.Choose(Choice.Color(), bind = "color", chooser = Players.You)
    private val ofChosenColor: ObjectFilter = ObjectFilter.OfColor(ColorRef.Chosen("color"))

    @Test
    fun verdigrisMantra() = card(
        name = "Verdigris Mantra", cost = "{3}{W}", type = "Instant",
        text = "Choose a color. All creatures gain protection from the chosen color until end of turn.",
    ) parsesTo abilities(
        spell(chooseColor, gains(Objects.Each(creature), Keyword.Protection(ofChosenColor))),
    )

    @Test
    fun suddenReckoningOfHues() = card(
        name = "Sudden Reckoning of Hues", cost = "{X}{3}{R}", type = "Sorcery",
        text = "Choose a color. Sudden Reckoning of Hues deals X damage to each creature of the chosen color.",
    ) parsesTo abilities(
        spell(chooseColor, damage(Value.Announced("X"), toObjects(Objects.Each(and(creature, ofChosenColor)))), announced = listOf("X")),
    )

    // CR 614.6: the cards that really were exiled
    @Test
    fun nythessaDuskRegent() = card(
        name = "Nythessa, Dusk Regent", cost = "{3}{U/B}{U/B}{U/B}", type = "Legendary Creature — Faerie Wizard", pt = "5/5",
        text = """
            Flying
            {X}{U/B}: Choose a color. Target opponent exiles the top X cards of their library. For each card of the chosen color exiled this way, create a 1/1 blue and black Faerie Rogue creature token with flying.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Ability.Activated(manaCost("{X}{U/B}"), Instructions(
            targets = listOf(targetOpponent),
            steps = listOf(
                chooseColor,
                doing(Effect.Move(Objects.LibraryCards(Players.Target("opponent"), Value.Announced("X"), fromTop = true), Destination(Zone.Exile),
                    postBind = "exiled", arrivedOnly = true)),
                create(creatureToken("Faerie Rogue", listOf(Color.Blue, Color.Black), 1, 1, listOf(Keyword.Flying)),
                    Value.Count(Objects.Where(Objects.Bound("exiled"), and(cardFilter, ofChosenColor)))),
            ),
            announced = listOf("X"),
        ), anyTime),
    )
}
