package arcanum.parser.sets.emn

import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Eldritch Moon chunk 01: the delirium cards (an ability word, CR 207.2c), whose condition counts the card types among cards in your
 * graveyard (CR 205.2a): on a static ability, a cost reduction, an activation restriction (CR 602.1b), an intervening "if" (CR 603.4) and a
 * spell's "instead" (CR 608.2c).
 */
class EmnChunk01DeliriumTest {
    private fun discardAtRandom(count: Int): Step = doing(Effect.Discard(Players.Target("opponent"), n(count), ObjectFilter.Any, random = true))

    /** "This spell costs {2} less to cast if …" (CR 601.2f). */
    private val costsTwoLess = static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{2}")!!, n(1))),
        condition = delirium, abilityWord = "Delirium")

    // CR 608.2c: two cards instead of the one, from the same opponent; CR 701.9b: a random discard
    @Test
    fun murmursBeneathTheMoor() = card(
        name = "Murmurs Beneath the Moor",
        cost = "{1}{B}",
        type = "Sorcery",
        text = """
            Target opponent discards a card at random.
            Delirium — If there are four or more card types among cards in your graveyard, that player discards two cards at random instead.
        """,
    ) parsesTo abilities(
        spell(
            ifThen(delirium, discardAtRandom(2), otherwise = listOf(discardAtRandom(1))),
            targets = listOf(targetOpponent),
        ).copy(abilityWord = "Delirium"),
    )

    // CR 613.4c, 613.1f
    @Test
    fun backwaterHoldouts() = card(
        name = "Backwater Holdouts",
        cost = "{3}{G}",
        type = "Creature — Human Warrior",
        pt = "4/3",
        text = "Delirium — This creature gets +1/+1 and has trample as long as there are four or more card types among cards in your graveyard.",
    ) parsesTo abilities(
        static(pt(1, 1), has(Keyword.Trample), condition = delirium, abilityWord = "Delirium"),
    )

    // CR 602.1b, 602.5: the activation restriction; CR 115.6: each "up to one" may have no target
    @Test
    fun witheredFieldWard() = card(
        name = "Withered Field Ward",
        cost = "{G}",
        type = "Enchantment",
        text = """
            At the beginning of your upkeep, you may mill a card.
            Delirium — {2}{G}, Sacrifice this enchantment: Return up to one target creature card and up to one target land card from your graveyard to your hand. Activate only if there are four or more card types among cards in your graveyard.
        """,
    ) parsesTo abilities(
        triggered(yourUpkeep, Step.May(listOf(mill(1)), player = Players.You)),
        activated(
            cost(mana("{2}{G}"), sacrificeSelf),
            doing(Effect.Move(Objects.Union(listOf(target("creature card"), target("land card"))), Destination(Zone.Hand))),
            targets = listOf(slot("creature card", inYourGraveyard(creature), min = 0), slot("land card", inYourGraveyard(land), min = 0)),
            rules = anyTime.copy(condition = delirium),
            abilityWord = "Delirium",
        ),
    )

    // CR 700.4 (dies), 111.3 (the token's characteristics; colorless, CR 105.2c)
    @Test
    fun frayedWatchman() = card(
        name = "Frayed Watchman",
        cost = "{2}{W}",
        type = "Creature — Human Soldier",
        pt = "1/2",
        text = """
            When this creature dies, create a 3/2 colorless Eldrazi Horror creature token.
            Delirium — This creature gets +3/+0 as long as there are four or more card types among cards in your graveyard.
        """,
    ) parsesTo abilities(
        triggered(diesSelf, create(eldraziHorror)),
        static(pt(3, 0), condition = delirium, abilityWord = "Delirium"),
    )

    // CR 601.2f
    @Test
    fun gloamReveler() = card(
        name = "Gloam Reveler",
        cost = "{5}{B}{B}",
        type = "Creature — Vampire",
        pt = "4/5",
        text = """
            Delirium — This spell costs {2} less to cast if there are four or more card types among cards in your graveyard.
            Flying
        """,
    ) parsesTo abilities(
        costsTwoLess,
        Keyword.Flying,
    )

    // CR 603.4, 701.27a: transform at your upkeep only with delirium; back face CR 613.1f (it's an Eldrazi itself), 602.1a, 701.21a
    @Test
    fun purgerOfGuilt() = cardFaces(Layout.Transform,
        card(
            name = "Purger of Guilt",
            cost = "{2}{W}",
            type = "Creature — Human Cleric",
            pt = "0/3",
            text = """
                When this creature enters, you may sacrifice another permanent. If you do, create a 3/2 colorless Eldrazi Horror creature token.
                Delirium — At the beginning of your upkeep, if there are four or more card types among cards in your graveyard, transform this creature.
            """,
        ) to abilities(
            triggered(
                entersSelf,
                Step.Pay(cost(sacrificeA(and(another, permanentFilter))), payer = Players.You, bind = "paid"),
                ifThen(Condition.Did("paid"), create(eldraziHorror)),
            ),
            triggered(yourUpkeep, transformSelf, interveningIf = delirium, abilityWord = "Delirium"),
        ),
        card(
            name = "Purger of Bodies",
            cost = null,
            type = "Creature — Eldrazi Horror",
            pt = "3/5",
            text = """
                Eldrazi you control have vigilance.
                {2}, {T}, Sacrifice a non-Eldrazi creature: Create a 3/2 colorless Eldrazi Horror creature token.
            """,
        ) to abilities(
            static(has(Keyword.Vigilance), affects = Objects.Each(and(sub("Eldrazi"), you))),
            activated(cost(mana("{2}"), tap, sacrificeA(and(not(sub("Eldrazi")), creature))), create(eldraziHorror)),
        ),
    )

    // CR 702.3b: a creature with defender can't attack; this one can as though it hadn't it
    @Test
    fun spiritOfTheEmptyWatch() = card(
        name = "Spirit of the Empty Watch",
        cost = "{1}{W}",
        type = "Creature — Spirit Cleric",
        pt = "2/3",
        text = """
            Defender, flying
            Delirium — This creature can attack as though it didn't have defender as long as there are four or more card types among cards in your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        Keyword.Flying,
        static(Mechanic.CanAttackDespiteDefender, condition = delirium, abilityWord = "Delirium"),
    )

    // CR 613.4c
    @Test
    fun twistrootDryad() = card(
        name = "Twistroot Dryad",
        cost = "{G}",
        type = "Creature — Dryad Horror",
        pt = "1/1",
        text = """
            Deathtouch
            Delirium — This creature gets +2/+2 as long as there are four or more card types among cards in your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        static(pt(2, 2), condition = delirium, abilityWord = "Delirium"),
    )

    // CR 510.3a, 701.25a
    @Test
    fun marshSkinner() = card(
        name = "Marsh Skinner",
        cost = "{B}{G}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = """
            Trample
            Whenever this creature deals combat damage to a player, surveil 3. (Look at the top three cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)
            Delirium — This creature gets +2/+2 as long as there are four or more card types among cards in your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(combatDamageToAPlayer, surveil(3)),
        static(pt(2, 2), condition = delirium, abilityWord = "Delirium"),
    )

    // CR 603.4 (the intervening "if"), 201.5c (a legendary creature's short name), 608.2h (Spiders counted as the ability resolves)
    @Test
    fun velkanahCryptweaver() = card(
        name = "Velkanah, Cryptweaver",
        cost = "{4}{G}",
        type = "Legendary Creature — Spider",
        pt = "3/5",
        text = """
            Reach
            Delirium — When Velkanah enters, if there are four or more card types among cards in your graveyard, create three 1/2 green Spider creature tokens with reach.
            {6}{B}: Target opponent loses 1 life for each Spider you control.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        triggered(
            entersSelf,
            create(creatureToken("Spider", listOf(Color.Green), 1, 2, abilities = listOf(Keyword.Reach)), count = n(3)),
            interveningIf = delirium,
            abilityWord = "Delirium",
        ),
        activated(
            cost(mana("{6}{B}")),
            doing(Effect.LoseLife(Players.Target("opponent"), count(and(sub("Spider"), you)))),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 603.4, 509.1b, 611.2c: a rule for every creature with power 2 or less, whoever controls it, not a fixed set
    @Test
    fun weepbramble() = card(
        name = "Weepbramble",
        cost = "{1}{B}{G}",
        type = "Creature — Plant Skeleton",
        pt = "3/2",
        text = """
            Haste
            Delirium — When this creature enters, if there are four or more card types among cards in your graveyard, creatures with power 2 or less can't block this turn.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(
            entersSelf,
            untilEndOfTurn(Objects.Each(and(creature, power(Comparison.AtMost, 2))), Mechanic.CantBlock(ObjectFilter.Any)),
            interveningIf = delirium,
            abilityWord = "Delirium",
        ),
    )

    // CR 601.2f, 121.2
    @Test
    fun ransackTheWorkshop() = card(
        name = "Ransack the Workshop",
        cost = "{4}{U}{U}",
        type = "Instant",
        text = """
            Delirium — This spell costs {2} less to cast if there are four or more card types among cards in your graveyard.
            Draw three cards.
        """,
    ) parsesTo abilities(
        costsTwoLess,
        spell(draw(3)),
    )

    // CR 303.4a (enchant), 613.4c: +2/+2 besides the +1/+1, by the Aura's controller's graveyard (CR 109.5)
    @Test
    fun uncannyGraft() = card(
        name = "Uncanny Graft",
        cost = "{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +1/+1.
            Delirium — Enchanted creature gets an additional +2/+2 as long as there are four or more card types among cards in your graveyard.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(1, 1), affects = enchanted),
        static(pt(2, 2), affects = enchanted, condition = delirium, abilityWord = "Delirium"),
    )

    // CR 613.4c, 613.1f, 702.111b
    @Test
    fun churchyardCurs() = card(
        name = "Churchyard Curs",
        cost = "{2}{B}",
        type = "Creature — Zombie Dog",
        pt = "3/2",
        text = "Delirium — This creature gets +1/+1 and has menace as long as there are four or more card types among cards in your graveyard. " +
            "(A creature with menace can't be blocked except by two or more creatures.)",
    ) parsesTo abilities(
        static(pt(1, 1), has(Keyword.Menace), condition = delirium, abilityWord = "Delirium"),
    )
}
