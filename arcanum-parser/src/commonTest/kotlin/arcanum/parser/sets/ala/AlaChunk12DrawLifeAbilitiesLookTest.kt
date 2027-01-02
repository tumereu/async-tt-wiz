package arcanum.parser.sets.ala

import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Shards of Alara chunk 12: discarding, drawing, life, abilities from elsewhere, mountainwalk and the top of a library. */
class AlaChunk12DrawLifeAbilitiesLookTest {
    private val creatureSlot = slot("creature", creature)
    private val yourUpkeep: Trigger = stepBegins(TurnStep.Upkeep, PlayerFilter.You)
    private val yourEndStep: Trigger = stepBegins(TurnStep.End, PlayerFilter.You)
    private val strongCreature = and(creature, power(Comparison.AtLeast, 5))

    /** "if you control a creature with power 5 or greater" */
    private val ifYouControlAStrongCreature = Condition.Exists(and(creature, power(Comparison.AtLeast, 5), you), atLeast = 1)
    private val tapForColorless = activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{C}")!!)), Players.You)))
    private val targetPlayerLosesOne = loseLife(1, Players.Target("player"))

    private fun youMay(step: Step): Step = Step.May(listOf(step), player = Players.You)
    private fun biggerWithA(landType: String) = static(pt(1, 1), condition = Condition.Exists(and(sub(landType), you), atLeast = 1))

    // ---- Discarding and drawing

    // CR 503.1a, 701.9a
    @Test
    fun wilyMindbleeder() = card(
        name = "Wily Mindbleeder", cost = "{2}{B}", type = "Creature — Human Wizard", pt = "2/2",
        text = "At the beginning of your upkeep, each player discards a card.",
    ) parsesTo abilities(triggered(yourUpkeep, discard(1, Players.Each(PlayerFilter.Any))))

    // CR 603.4, 605.1a
    @Test
    fun drumbeatTracker() = card(
        name = "Drumbeat Tracker", cost = "{3}{G}", type = "Creature — Human Druid Warrior", pt = "2/2",
        text = """
            At the beginning of your end step, if you control a creature with power 5 or greater, you may draw a card.
            {T}: Add {C}.
        """,
    ) parsesTo abilities(triggered(yourEndStep, youMay(draw(1)), interveningIf = ifYouControlAStrongCreature), tapForColorless)

    // CR 608.2c, 509.1b
    @Test
    fun dregscapeBattlemage() = card(
        name = "Dregscape Battlemage", cost = "{2}{B}", type = "Creature — Human Wizard", pt = "2/2",
        text = """
            {U}, {T}: Draw a card, then discard a card.
            {R}, {T}: Target creature can't block this turn.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{U}"), tap), draw(1), discard(1)),
        activated(cost(mana("{R}"), tap), untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Any)), targets = listOf(creatureSlot)),
    )

    // ---- Abilities

    // CR 702.84a, 613.1f: given to the cards in the graveyard, where unearth works
    @Test
    fun kadrisTheUsurperKing() = card(
        name = "Kadris, the Usurper King", cost = "{3}{U}{B}{R}", type = "Legendary Creature — Zombie Warrior", pt = "5/5",
        text = "Each creature card in your graveyard has unearth {2}{B}. ({2}{B}: Return the card to the battlefield. The creature gains haste. " +
            "Exile it at the beginning of the next end step or if it would leave the battlefield. Unearth only as a sorcery.)",
    ) parsesTo abilities(static(has(Keyword.Unearth(manaCost("{2}{B}"))), affects = Objects.Each(inYourGraveyard(creature))))

    // CR 702.14a, 702.14c
    @Test
    fun goblinCragclimber() = card(
        name = "Goblin Cragclimber", cost = "{R}", type = "Creature — Goblin Scout", pt = "1/1",
        text = "Mountainwalk (This creature can't be blocked as long as defending player controls a Mountain.)",
    ) parsesTo abilities(Keyword.Landwalk(sub("Mountain"), printed = "Mountainwalk"))

    // CR 401.5, 613.1f, 201.5b. The audit's questions are false alarms: GainAbilitiesOf gives activated abilities only unless it says
    // `triggered`, and its abilities name "this object", whichever has them (both played in AlaChunk12DrawLifeAbilitiesLookScenariosTest)
    @Test
    fun knackThief() {
        val top = Objects.LibraryCards(Players.You, n(1), fromTop = true)
        card(
            name = "Knack Thief", cost = "{2}{U}", type = "Artifact Creature — Human Wizard", pt = "1/3",
            text = """
                Play with the top card of your library revealed.
                As long as the top card of your library is an artifact or creature card, this creature has all activated abilities of that card. (If any of the abilities use that card's name, use this creature's name instead.)
            """,
        ) parsesTo abilities(
            playerStatic(Mechanic.MayLookAt(top, reveal = true)),
            static(Mechanic.GainAbilitiesOf(top), condition = Condition.ObjectMatches(top, or(artifact, creature))),
        )
    }

    // ---- Life

    // CR 603.5
    @Test
    fun gravewatchGreeter() = card(
        name = "Gravewatch Greeter", cost = "{B}", type = "Creature — Human Shaman", pt = "1/1",
        text = "Whenever another creature dies, you may gain 1 life.",
    ) parsesTo abilities(triggered(dies(and(another, creature)), youMay(gainLife(1))))

    // CR 608.2c: one target does both
    @Test
    fun blessingOfTheAmesha() = card(
        name = "Blessing of the Amesha", cost = "{4}{W}{U}", type = "Sorcery",
        text = "Target player gains 7 life and draws two cards.",
    ) parsesTo abilities(spell(gainLife(7, Players.Target("player")), draw(2, Players.Target("player")), targets = listOf(targetPlayer)))

    // CR 608.2h
    @Test
    fun graceOfTheStrong() = card(
        name = "Grace of the Strong", cost = "{1}{W}", type = "Instant",
        text = "You gain life equal to target creature's power.",
    ) parsesTo abilities(spell(doing(Effect.GainLife(Players.You, power(target("creature")))), targets = listOf(creatureSlot)))

    // CR 608.2c, 608.2h: asked as the ability resolves, no intervening "if" (CR 603.4 wants it right after the event)
    @Test
    fun sphinxMagistrate() = card(
        name = "Sphinx Magistrate", cost = "{4}{W}{U}{U}{B}", type = "Artifact Creature — Sphinx", pt = "6/6",
        text = """
            Flying
            At the beginning of your end step, you gain 3 life if this creature is untapped. Otherwise, each opponent loses 3 life.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(yourEndStep, Step.If(
            Condition.ObjectMatches(Objects.Self, not(tapped)),
            then = listOf(gainLife(3)),
            otherwise = listOf(loseLife(3, Players.Each(PlayerFilter.Opponent))),
        )),
    )

    // CR 603.4, 603.5
    @Test
    fun sunpetalTender() = card(
        name = "Sunpetal Tender", cost = "{2}{W}", type = "Creature — Human Druid Wizard", pt = "1/1",
        text = """
            At the beginning of your end step, if you control a creature with power 5 or greater, you may gain 2 life.
            {T}: Add {C}.
        """,
    ) parsesTo abilities(triggered(yourEndStep, youMay(gainLife(2)), interveningIf = ifYouControlAStrongCreature), tapForColorless)

    // CR 602.1, 119.3
    @Test
    fun wildfireBattlemage() = card(
        name = "Wildfire Battlemage", cost = "{2}{R}", type = "Creature — Human Shaman", pt = "2/2",
        text = """
            {B}, {T}: Target player loses 1 life.
            {G}, {T}: Create a 1/1 green Saproling creature token.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{B}"), tap), targetPlayerLosesOne, targets = listOf(targetPlayer)),
        activated(cost(mana("{G}"), tap), create(saproling)),
    )

    // CR 119.3: a loss, not damage
    @Test
    fun obsidianChalice() = card(
        name = "Obsidian Chalice", cost = "{2}{B}", type = "Artifact",
        text = "{T}: Target player loses 1 life.",
    ) parsesTo abilities(activated(cost(tap), targetPlayerLosesOne, targets = listOf(targetPlayer)))

    // ---- Looking, and power and toughness

    // CR 401.4. The audit's question is a false alarm: a Move to a library without `randomOrder` lets the player arrange the cards, as "in
    // any order" says (played in AlaChunk12DrawLifeAbilitiesLookScenariosTest)
    @Test
    fun miraelTheBeastcaller() = card(
        name = "Mirael the Beastcaller", cost = "{R}{G}{W}", type = "Legendary Creature — Elf Shaman", pt = "2/3",
        text = "{3}{R}{G}{W}, {T}: Look at the top five cards of your library. You may put a creature card with power 5 or greater from among them onto the battlefield. " +
            "Put the rest on the bottom of your library in any order.",
    ) parsesTo abilities(
        activated(cost(mana("{3}{R}{G}{W}"), tap),
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(5), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(strongCreature, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Zone.Library, position = -1)),
    )

    // CR 611.3a, 613.4c: two abilities, each with its own condition
    @Test
    fun feralNacatl() = card(
        name = "Feral Nacatl", cost = "{G}", type = "Creature — Cat Warrior", pt = "1/1",
        text = """
            This creature gets +1/+1 as long as you control a Mountain.
            This creature gets +1/+1 as long as you control a Plains.
        """,
    ) parsesTo abilities(biggerWithA("Mountain"), biggerWithA("Plains"))
}
