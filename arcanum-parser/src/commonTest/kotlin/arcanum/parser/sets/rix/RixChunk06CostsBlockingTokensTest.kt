package arcanum.parser.sets.rix

import arcanum.api.Combine
import arcanum.api.Color
import arcanum.api.Cost
import arcanum.api.CostChange
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Rivals of Ixalan (RIX) chunk 06: mana, additional and changed costs, blocking restrictions and tokens. The invented names carry
 * the oracle text of Atzocan Seer, Daring Buccaneer, Sadistic Skymarcher, Silvergill Adept, Thunderherd Migration, Mist-Cloaked
 * Herald, Storm Fleet Sprinter, Giltgrove Stalker, River Darter, Nezahal, Primal Tide, Ghalta, Primal Hunger, Knight of the
 * Stampede, Aquatic Incursion, Crested Herdcaller, Jungleborn Pioneer, Martyr of Dusk and Rekindling Phoenix.
 */
class RixChunk06CostsBlockingTokensTest {
    /** "As an additional cost to cast this spell, reveal a <type> card from your hand or pay {N}." (CR 601.2b, 601.2f, 118.8) */
    private fun revealOrPay(type: String, mana: String): arcanum.api.Ability = static(Mechanic.AdditionalCost(cost = cost(CostPart.OneOf(listOf(
        cost(CostPart.Reveal(CostObjects.Choose(sub(type), count = n(1)))),
        cost(mana(mana)),
    )))))
    private val merfolkWithHexproof = creatureToken("Merfolk", listOf(Color.Blue), 1, 1, abilities = listOf(Keyword.Hexproof))
    private val drawACard: Step = Step.Do(Effect.Draw(Players.You, n(1)))

    // CR 106.7 (one mana of any color), 701.21a (sacrifice is a cost), 115.1 (a target card in your graveyard)
    @Test
    fun atzocanSeer() = card(
        name = "Seer of the Herdlands",
        cost = "{1}{G}{W}",
        type = "Creature — Human Druid",
        pt = "2/3",
        text = """
            {T}: Add one mana of any color.
            Sacrifice this creature: Return target Dinosaur card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        activated(cost(tap), add(anyOneColor(1))),
        activated(cost(sacrificeSelf), move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(sub("Dinosaur"))))),
    )

    // CR 601.2b, 601.2f: the caster chooses to reveal a Pirate card from their hand or to pay {2} more
    @Test
    fun daringBuccaneer() = card(
        name = "Brash Corsair",
        cost = "{R}",
        type = "Creature — Human Pirate",
        pt = "2/2",
        text = "As an additional cost to cast this spell, reveal a Pirate card from your hand or pay {2}.",
    ) parsesTo abilities(
        revealOrPay("Pirate", "{2}"),
    )

    // CR 601.2b, 702.9a, 702.15a
    @Test
    fun sadisticSkymarcher() = card(
        name = "Cruel Skymarcher",
        cost = "{2}{B}",
        type = "Creature — Vampire Soldier",
        pt = "2/2",
        text = """
            As an additional cost to cast this spell, reveal a Vampire card from your hand or pay {1}.
            Flying, lifelink
        """,
    ) parsesTo abilities(
        revealOrPay("Vampire", "{1}"),
        Keyword.Flying,
        Keyword.Lifelink,
    )

    // CR 601.2b, 603.6a (an enters trigger)
    @Test
    fun silvergillAdept() = card(
        name = "Gillwise Adept",
        cost = "{1}{U}",
        type = "Creature — Merfolk Wizard",
        pt = "2/1",
        text = """
            As an additional cost to cast this spell, reveal a Merfolk card from your hand or pay {3}.
            When this creature enters, draw a card.
        """,
    ) parsesTo abilities(
        revealOrPay("Merfolk", "{3}"),
        triggered(entersSelf, drawACard),
    )

    // CR 601.2b, 701.23a (search), 701.24a (shuffle)
    @Test
    fun thunderherdMigration() = card(
        name = "Herdcall Migration",
        cost = "{1}{G}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, reveal a Dinosaur card from your hand or pay {1}.
            Search your library for a basic land card, put it onto the battlefield tapped, then shuffle.
        """,
    ) parsesTo abilities(
        revealOrPay("Dinosaur", "{1}"),
        spell(search(basicLand()), move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle),
    )

    // CR 509.1b: no creature can block it
    @Test
    fun mistCloakedHerald() = card(
        name = "Mistveil Herald",
        cost = "{U}",
        type = "Creature — Merfolk Warrior",
        pt = "1/1",
        text = "This creature can't be blocked.",
    ) parsesTo abilities(
        static(Mechanic.CantBeBlocked),
    )

    // CR 702.10a, 509.1b
    @Test
    fun stormFleetSprinter() = card(
        name = "Stormwake Sprinter",
        cost = "{1}{U}{R}",
        type = "Creature — Human Pirate",
        pt = "2/2",
        text = """
            Haste
            This creature can't be blocked.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        static(Mechanic.CantBeBlocked),
    )

    // CR 509.1b: the restriction is on the would-be blockers' power
    @Test
    fun giltgroveStalker() = card(
        name = "Gladegrove Stalker",
        cost = "{1}{G}",
        type = "Creature — Merfolk Warrior",
        pt = "2/1",
        text = "This creature can't be blocked by creatures with power 2 or less.",
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(and(creature, power(arcanum.api.Comparison.AtMost, 2)))),
    )

    // CR 509.1b, 205.3m (Dinosaur is a creature type)
    @Test
    fun riverDarter() = card(
        name = "Current Darter",
        cost = "{2}{U}",
        type = "Creature — Merfolk Warrior",
        pt = "2/3",
        text = "This creature can't be blocked by Dinosaurs.",
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(sub("Dinosaur"))),
    )

    // CR 101.2 (can't be countered), 402.2 (no maximum hand size), 603.2 (an opponent's noncreature spell is cast), 602.1a
    // (discard three cards as the cost), 603.7a, 603.7b (a delayed trigger, once: back tapped under its owner's control)
    @Test
    fun nezahalPrimalTide() = card(
        name = "Nezahal, Tide Everlasting",
        cost = "{5}{U}{U}",
        type = "Legendary Creature — Elder Dinosaur",
        pt = "7/7",
        text = """
            This spell can't be countered.
            You have no maximum hand size.
            Whenever an opponent casts a noncreature spell, draw a card.
            Discard three cards: Exile Nezahal. Return it to the battlefield tapped under its owner's control at the beginning of the next end step.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        playerStatic(Mechanic.NoMaximumHandSize),
        triggered(Trigger.On(EventPattern.Cast(noncreatureSpell, PlayerFilter.Opponent)), drawACard),
        activated(
            cost(CostPart.Discard(CostObjects.Choose(cardFilter, count = n(3)))),
            move(Objects.Self, Zone.Exile, postBind = "exiled"),
            Step.Do(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any), Instructions(steps = listOf(
                move(Objects.Bound("exiled"), Zone.Battlefield, tapped = true, controller = Players.OwnerOf(Objects.Bound("exiled"))),
            )))),
        ),
    )

    // CR 601.2f, 107.3: X is the total power of your creatures as the cost is determined; CR 702.19b
    @Test
    fun ghaltaPrimalHunger() = card(
        name = "Elder Hungerclaw",
        cost = "{10}{G}{G}",
        type = "Legendary Creature — Elder Dinosaur",
        pt = "12/12",
        text = """
            This spell costs {X} less to cast, where X is the total power of creatures you control.
            Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self),
            CostChange.Less(ManaCost.parse("{1}")!!, Value.Of(NumericProperty.Power, Objects.Each(and(creature, you)), Combine.Total)))),
        Keyword.Trample,
    )

    // CR 601.2f: Dinosaur spells you cast cost {2} less (generic mana only, CR 118.7)
    @Test
    fun knightOfTheStampede() = card(
        name = "Knight of the Herd Charge",
        cost = "{3}{G}",
        type = "Creature — Human Knight",
        pt = "2/4",
        text = "Dinosaur spells you cast cost {2} less to cast.",
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(sub("Dinosaur"), spellFilter, you), CostChange.Less(ManaCost.parse("{2}")!!, n(1)))),
    )

    // CR 111.1, 702.11b (the tokens have hexproof), 509.1b (target Merfolk can't be blocked this turn)
    @Test
    fun aquaticIncursion() = card(
        name = "Tidal Incursion",
        cost = "{3}{U}",
        type = "Enchantment",
        text = """
            When this enchantment enters, create two 1/1 blue Merfolk creature tokens with hexproof. (They can't be the targets of spells or abilities your opponents control.)
            {3}{U}: Target Merfolk can't be blocked this turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(merfolkWithHexproof, n(2))),
        activated(cost(mana("{3}{U}")), untilEndOfTurn(target("Merfolk"), Mechanic.CantBeBlocked), targets = listOf(slot("Merfolk", sub("Merfolk")))),
    )

    // CR 111.1, 702.19b (the token has trample)
    @Test
    fun crestedHerdcaller() = card(
        name = "Crested Herdbellower",
        cost = "{3}{G}{G}",
        type = "Creature — Dinosaur",
        pt = "3/3",
        text = """
            Trample
            When this creature enters, create a 3/3 green Dinosaur creature token with trample.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(entersSelf, create(creatureToken("Dinosaur", listOf(Color.Green), 3, 3, abilities = listOf(Keyword.Trample)))),
    )

    // CR 111.1, 702.11b
    @Test
    fun jungleBornPioneer() = card(
        name = "Junglewalk Pioneer",
        cost = "{2}{G}",
        type = "Creature — Merfolk Scout",
        pt = "2/2",
        text = "When this creature enters, create a 1/1 blue Merfolk creature token with hexproof. (It can't be the target of spells or abilities your opponents control.)",
    ) parsesTo abilities(
        triggered(entersSelf, create(merfolkWithHexproof)),
    )

    // CR 603.6c, 603.10a (a dies trigger), 111.1, 702.15a
    @Test
    fun martyrOfDusk() = card(
        name = "Martyr of the Dusk Watch",
        cost = "{1}{W}",
        type = "Creature — Vampire Soldier",
        pt = "2/1",
        text = "When this creature dies, create a 1/1 white Vampire creature token with lifelink.",
    ) parsesTo abilities(
        triggered(diesSelf, create(creatureToken("Vampire", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Lifelink)))),
    )

    // CR 111.1, 113.1 (the token's quoted triggered ability), 201.2 (a card with that name), 115.1, 701.21a, 110.2 (the token's
    // controller puts the card onto the battlefield), 611.2a (it gains haste until end of turn)
    @Test
    fun rekindlingPhoenix() = card(
        name = "Rekindling Firebird",
        cost = "{2}{R}{R}",
        type = "Creature — Phoenix",
        pt = "4/3",
        text = """
            Flying
            When this creature dies, create a 0/1 red Elemental creature token with "At the beginning of your upkeep, sacrifice this token and return target card named Rekindling Firebird from your graveyard to the battlefield. It gains haste until end of turn."
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(diesSelf, create(creatureToken("Elemental", listOf(Color.Red), 0, 1, abilities = listOf(
            triggered(yourUpkeep,
                sacrificeThis,
                move(target("card"), Zone.Battlefield, postBind = "moved-card"),
                gains(Objects.Bound("moved-card"), Keyword.Haste),
                targets = listOf(slot("card", inYourGraveyard(ObjectFilter.Named("Rekindling Firebird")))),
            ),
        )))),
    )
}
