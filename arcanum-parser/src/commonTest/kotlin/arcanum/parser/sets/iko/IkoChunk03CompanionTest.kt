package arcanum.parser.sets.iko

import arcanum.api.AbilityKind
import arcanum.api.CardType
import arcanum.api.CardTypeRef
import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.DeckCondition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** IKO chunk 03: companion (CR 702.139). Invented names, the real cards' oracle text. */
class IkoChunk03CompanionTest {
    private val odd: Condition = Condition.Odd(Value.Of(NumericProperty.ManaValue, Objects.Tested, Combine.Single))
    private val oddManaValue: ObjectFilter = ObjectFilter.Where(odd)
    private val evenManaValue: ObjectFilter = ObjectFilter.Where(Condition.Not(odd))
    private fun companion(requirement: String, eachCard: ObjectFilter? = null, deck: DeckCondition? = null) = Keyword.CompanionAbility(requirement, eachCard, deck)

    // CR 702.139a: every card of the starting deck has an even mana value (zero is even); CR 701.17a: each player mills; CR 110.2a: put
    // onto the battlefield under your control, one if able (CR 609.3), from any player's milled cards (CR 400.7: the cards in graveyards)
    @Test
    fun thalassorDepthTyrant() = card(
        name = "Thalassor, Depth Tyrant",
        cost = "{4}{U/B}{U/B}",
        type = "Legendary Creature — Demon Kraken",
        pt = "6/6",
        text = """
            Companion — Your starting deck contains only cards with even mana values. (If this card is your chosen companion, you may put it into your hand from outside the game for {3} as a sorcery.)
            When Thalassor enters, each player mills four cards. Put a creature card with an even mana value from among the milled cards onto the battlefield under your control.
        """,
    ) parsesTo abilities(
        companion("Your starting deck contains only cards with even mana values.", and(cardFilter, evenManaValue)),
        triggered(entersSelf,
            mill(4, Players.Each(PlayerFilter.Any), postBind = "milled"),
            Step.Choose(Choice.Objects(and(creature, evenManaValue), n(1), n(1), from = Objects.Bound("milled")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield),
        ),
    )

    // CR 702.139a: no card with a mana symbol twice in its mana cost (CR 107.4); CR 106.6: mana that can't pay generic mana (CR 107.4b)
    @Test
    fun oronthalTheFountainhead() = card(
        name = "Oronthal, the Fountainhead",
        cost = "{4}{R/G}",
        type = "Legendary Creature — Elemental Elk",
        pt = "5/5",
        text = """
            Companion — No card in your starting deck has more than one of the same mana symbol in its mana cost. (If this card is your chosen companion, you may put it into your hand from outside the game for {3} as a sorcery.)
            {T}: Add {W}{U}{B}{R}{G}. This mana can't be spent to pay generic mana costs.
        """,
    ) parsesTo abilities(
        companion("No card in your starting deck has more than one of the same mana symbol in its mana cost.", not(ObjectFilter.RepeatedManaSymbol)),
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{W}{U}{B}{R}{G}")!!), notForGeneric = true,
            words = listOf("This mana can't be spent to pay generic mana costs.")), Players.You))),
    )

    // CR 702.139a: each creature card of the starting deck has one of the five creature types; CR 613.4c, 613.1f: the others of those types
    @Test
    fun mirevaleTheDenwarden() = card(
        name = "Mirevale, the Denwarden",
        cost = "{1}{G/W}{G/W}",
        type = "Legendary Creature — Cat Beast",
        pt = "3/2",
        text = """
            Companion — Each creature card in your starting deck is a Cat, Elemental, Nightmare, Dinosaur, or Beast card. (If this card is your chosen companion, you may put it into your hand from outside the game for {3} as a sorcery.)
            Vigilance
            Each other creature you control that's a Cat, Elemental, Nightmare, Dinosaur, or Beast gets +1/+1 and has vigilance.
        """,
    ) parsesTo abilities(
        companion("Each creature card in your starting deck is a Cat, Elemental, Nightmare, Dinosaur, or Beast card.",
            or(not(creature), or(sub("Cat"), sub("Elemental"), sub("Nightmare"), sub("Dinosaur"), sub("Beast")))),
        Keyword.Vigilance,
        static(pt(1, 1), has(Keyword.Vigilance),
            affects = Objects.Each(and(another, creature, you, or(sub("Cat"), sub("Elemental"), sub("Nightmare"), sub("Dinosaur"), sub("Beast"))))),
    )

    // CR 702.139a: only odd mana values and lands; CR 614.1a, 609.7: a source you control with an odd mana value deals double damage
    @Test
    fun skarrithTheGorepiercer() = card(
        name = "Skarrith, the Gorepiercer",
        cost = "{3}{B/R}{B/R}",
        type = "Legendary Creature — Hellion Horror",
        pt = "3/5",
        text = """
            Companion — Your starting deck contains only cards with odd mana values and land cards. (If this card is your chosen companion, you may put it into your hand from outside the game for {3} as a sorcery.)
            If a source you control with an odd mana value would deal damage to a permanent or player, it deals double that damage to that permanent or player instead.
        """,
    ) parsesTo abilities(
        companion("Your starting deck contains only cards with odd mana values and land cards.", or(and(cardFilter, oddManaValue), land)),
        static(Mechanic.Replacement(EventPattern.Damage(and(oddManaValue, you), RecipientFilter(objects = permanentFilter, players = PlayerFilter.Any)),
            modify = listOf(Modification.MultiplyAmount(2)))),
    )

    // CR 702.139a, 100.2a, b: a condition on the whole deck (twenty more than the minimum deck size); CR 603.7: the exiled cards return at the next end step (CR 400.7: new
    // objects), chosen as the ability resolves (not targeted, CR 115.1)
    @Test
    fun varnisCloudWanderer() = card(
        name = "Varnis, Cloud Wanderer",
        cost = "{3}{W/U}{W/U}",
        type = "Legendary Creature — Bird Serpent",
        pt = "4/5",
        text = """
            Companion — Your starting deck contains at least twenty cards more than the minimum deck size. (If this card is your chosen companion, you may put it into your hand from outside the game for {3} as a sorcery.)
            Flying
            When Varnis enters, exile any number of other nonland permanents you own and control. Return those cards to the battlefield at the beginning of the next end step.
        """,
    ) parsesTo abilities(
        companion("Your starting deck contains at least twenty cards more than the minimum deck size.", deck = DeckCondition.MoreThanMinimumSize(20)),
        Keyword.Flying,
        triggered(entersSelf,
            Step.Choose(Choice.Objects(and(another, nonland, permanentFilter, ObjectFilter.OwnedBy(PlayerFilter.You), you), n(0), null), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
            doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any), Instructions(steps = listOf(
                move(Objects.Bound("exiled"), Zone.Battlefield))))),
        ),
    )

    // CR 702.139a: every permanent card has an activated ability; CR 601.2f, 118.7: abilities you activate (CR 602.2) that aren't mana
    // abilities (CR 605.1a) cost {2} less, never below one mana
    @Test
    fun pelliwenTheFirstlight() = card(
        name = "Pelliwen, the Firstlight",
        cost = "{1}{R/W}{R/W}",
        type = "Legendary Creature — Elemental Fox",
        pt = "3/3",
        text = """
            Companion — Each permanent card in your starting deck has an activated ability. (If this card is your chosen companion, you may put it into your hand from outside the game for {3} as a sorcery.)
            Abilities you activate that aren't mana abilities cost {2} less to activate. This effect can't reduce the mana in that cost to less than one mana.
            {1}, {T}: Target creature can't block this turn.
        """,
    ) parsesTo abilities(
        companion("Each permanent card in your starting deck has an activated ability.", or(not(permanentCard), ObjectFilter.HasAbilityKind(AbilityKind.Activated))),
        static(Mechanic.CostChange(and(ObjectFilter.AbilityOf(kind = AbilityKind.Activated), not(ObjectFilter.AbilityOf(kind = AbilityKind.Mana)), you),
            CostChange.Less(ManaCost.parse("{2}")!!, n(1)), minimum = 1)),
        activated(cost(mana("{1}"), tap), untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Any)), targets = listOf(slot("creature", creature))),
    )

    // CR 702.139a: only mana value 3 or greater and lands; CR 121.1: a card for each other permanent you control with mana value 3 or greater
    @Test
    fun ombrosaurTheDeepsage() = card(
        name = "Ombrosaur, the Deepsage",
        cost = "{3}{G/U}{G/U}",
        type = "Legendary Creature — Dinosaur Hippo",
        pt = "5/4",
        text = """
            Companion — Your starting deck contains only cards with mana value 3 or greater and land cards. (If this card is your chosen companion, you may put it into your hand from outside the game for {3} as a sorcery.)
            When Ombrosaur enters, draw a card for each other permanent you control with mana value 3 or greater.
        """,
    ) parsesTo abilities(
        companion("Your starting deck contains only cards with mana value 3 or greater and land cards.",
            or(and(cardFilter, manaValue(Comparison.AtLeast, 3)), land)),
        triggered(entersSelf, doing(Effect.Draw(Players.You, count(and(another, permanentFilter, you, manaValue(Comparison.AtLeast, 3)))))),
    )

    // CR 702.139a, 201.2: a condition on the whole deck (different names); CR 603.4: "if you cast it" is checked as it triggers and
    // resolves; CR 707.10, 707.10c: the copy, new targets allowed
    @Test
    fun quilletTheSpellhound() = card(
        name = "Quillet, the Spellhound",
        cost = "{1}{U/R}{U/R}",
        type = "Legendary Creature — Elemental Otter",
        pt = "3/2",
        text = """
            Companion — Each nonland card in your starting deck has a different name. (If this card is your chosen companion, you may put it into your hand from outside the game for {3} as a sorcery.)
            Flash
            When Quillet enters, if you cast it, copy target instant or sorcery spell you control. You may choose new targets for the copy.
        """,
    ) parsesTo abilities(
        companion("Each nonland card in your starting deck has a different name.", deck = DeckCondition.DifferentNames(nonland)),
        Keyword.Flash,
        triggered(entersSelf,
            doing(Effect.CopySpell(target("spell"), newTargets = true, controller = Players.You)),
            targets = listOf(slot("spell", and(or(instant, sorcery), spellFilter, you))),
            interveningIf = Condition.CastFrom(null, Objects.Self, by = PlayerFilter.You)),
    )

    // CR 702.139a, 205.2a: a condition on the whole deck (one card type all its nonland cards share); CR 614.12, 607.2d: the card type chosen as it enters;
    // CR 601.2f: spells of that type cost {1} less
    @Test
    fun mossmawTheHoarder() = card(
        name = "Mossmaw, the Hoarder",
        cost = "{2}{B/G}{B/G}",
        type = "Legendary Creature — Ooze",
        pt = "4/5",
        text = """
            Companion — Each nonland card in your starting deck shares a card type. (If this card is your chosen companion, you may put it into your hand from outside the game for {3} as a sorcery.)
            As Mossmaw enters, choose a card type.
            Spells you cast of the chosen type cost {1} less to cast.
        """,
    ) parsesTo abilities(
        companion("Each nonland card in your starting deck shares a card type.", deck = DeckCondition.ShareACardType(nonland)),
        static(Mechanic.Replacement(EventPattern.ZoneChange(isSelf, to = Zone.Battlefield), modify = listOf(Modification.AsEnters(listOf(
            Step.Choose(Choice.CardType(), bind = "type", chooser = Players.You, remember = true)))))),
        static(Mechanic.CostChange(and(spellFilter, you, ObjectFilter.Type(CardTypeRef.Remembered("type"))), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
    )
}
