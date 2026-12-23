package arcanum.parser.sets.m19

import arcanum.api.AttackTarget
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Measure
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * M19 chunk 06: cards that create tokens. The cards are invented, with the real cards' oracle text.
 */
class M19Chunk06CreateTokenTest {
    private fun dies(filter: ObjectFilter) = on(EventPattern.ZoneChange(filter, from = Zone.Battlefield, to = Zone.Graveyard))
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val avatar = creatureToken("Avatar", listOf(Color.White), 4, 4, abilities = listOf(Keyword.Flying))
    private val zombie = creatureToken("Zombie", listOf(Color.Black), 2, 2)
    private val bat = creatureToken("Bat", listOf(Color.Black), 1, 1, abilities = listOf(Keyword.Flying))

    // CR 603.6c, 700.4 (dies), 118.12 (an optional cost: "you may sacrifice … If you do"), 701.9 + 603.4 (discarded by an opponent's
    // spell or ability, if you control a Plains)
    @Test
    fun ajanisLastStand() = card(
        name = "Pridewarden's Vigil",
        cost = "{2}{W}{W}",
        type = "Enchantment",
        text = """
            Whenever a creature or planeswalker you control dies, you may sacrifice this enchantment. If you do, create a 4/4 white Avatar creature token with flying.
            When a spell or ability an opponent controls causes you to discard this card, if you control a Plains, create a 4/4 white Avatar creature token with flying.
        """,
    ) parsesTo abilities(
        triggered(dies(and(or(creature, planeswalker), you)),
            Step.Pay(cost(sacrificeSelf), payer = Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), create(avatar))),
        triggered(on(EventPattern.Discard(ObjectFilter.Is(Objects.Self), PlayerFilter.You, causedBy = opponents)),
            create(avatar),
            interveningIf = Condition.Exists(and(sub("Plains"), you), 1)),
    )

    // CR 603.10a (leaving a graveyard looks back), 603.2c (one or more: once per event), 400.3 (your graveyard holds only your cards)
    @Test
    fun desecratedTomb() = card(
        name = "Haunted Ossuary Urn",
        cost = "{3}",
        type = "Artifact",
        text = "Whenever one or more creature cards leave your graveyard, create a 1/1 black Bat creature token with flying.",
    ) parsesTo abilities(
        triggered(arcanum.api.Trigger.On(EventPattern.ZoneChange(and(creature, ObjectFilter.OwnedBy(PlayerFilter.You)), from = Zone.Graveyard),
            oneOrMore = true), create(bat)),
    )

    // CR 700.4, 111.1
    @Test
    fun doomedDissenter() = card(
        name = "Forsaken Malcontent",
        cost = "{1}{B}",
        type = "Creature — Human",
        pt = "1/1",
        text = "When this creature dies, create a 2/2 black Zombie creature token.",
    ) parsesTo abilities(
        triggered(diesSelf, create(zombie)),
    )

    // CR 702.3 (defender), 111.4 (a token with an ability in quotes), 602.1
    @Test
    fun dragonEgg() = card(
        name = "Wyrmling Clutch",
        cost = "{2}{R}",
        type = "Creature — Dragon Egg",
        pt = "0/2",
        text = """
            Defender
            When this creature dies, create a 2/2 red Dragon creature token with flying and "{R}: This token gets +1/+0 until end of turn."
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        triggered(diesSelf, create(creatureToken("Dragon", listOf(Color.Red), 2, 2, abilities = listOf(Keyword.Flying,
            activated(cost(mana("{R}")), pump(Objects.Self, 1, 0)))), bind = "token")),
    )

    // CR 603.6a, 111.1
    @Test
    fun goblinInstigator() = card(
        name = "Goblin Ringrouser",
        cost = "{1}{R}",
        type = "Creature — Goblin Rogue",
        pt = "1/1",
        text = "When this creature enters, create a 1/1 red Goblin creature token.",
    ) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Goblin", listOf(Color.Red), 1, 1))),
    )

    // CR 602.1, 118.3 (exiling a card from your graveyard as a cost), 111.1 (a tapped token)
    @Test
    fun graveyardMarshal() = card(
        name = "Cryptyard Drillmaster",
        cost = "{B}{B}",
        type = "Creature — Zombie Soldier",
        pt = "3/2",
        text = "{2}{B}, Exile a creature card from your graveyard: Create a tapped 2/2 black Zombie creature token.",
    ) parsesTo abilities(
        activated(cost(mana("{2}{B}"), CostPart.Exile(CostObjects.Choose(creature, n(1)), from = Zone.Graveyard)),
            doing(Effect.CreateToken(zombie, n(1), Players.You, tapped = true))),
    )

    // CR 508.4 (put onto the battlefield attacking: its controller chooses what it attacks), 702.15 (lifelink)
    @Test
    fun leoninWarleader() = card(
        name = "Pridemane Warcaller",
        cost = "{2}{W}{W}",
        type = "Creature — Cat Soldier",
        pt = "4/4",
        text = "Whenever this creature attacks, create two 1/1 white Cat creature tokens with lifelink that are tapped and attacking.",
    ) parsesTo abilities(
        triggered(attacksSelf, doing(Effect.CreateToken(creatureToken("Cat", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Lifelink)),
            n(2), Players.You, tapped = true, attacking = AttackTarget.Chosen))),
    )

    // CR 700.4, 111.1 (a token isn't a nontoken creature)
    @Test
    fun openTheGraves() = card(
        name = "Unseal the Barrows",
        cost = "{3}{B}{B}",
        type = "Enchantment",
        text = "Whenever a nontoken creature you control dies, create a 2/2 black Zombie creature token.",
    ) parsesTo abilities(
        triggered(dies(and(not(token), creature, you)), create(zombie)),
    )

    // CR 603.4 (intervening if), 513.1 (each end step: every player's)
    @Test
    fun regalBloodlord() = card(
        name = "Sanguine Courtlord",
        cost = "{3}{W}{B}",
        type = "Creature — Vampire Soldier",
        pt = "2/4",
        text = """
            Flying
            At the beginning of each end step, if you gained life this turn, create a 1/1 black Bat creature token with flying.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any), create(bat),
            interveningIf = Condition.HappenedThisTurn(EventPattern.GainLife(PlayerFilter.You), atLeast = 1, measure = Measure.Events)),
    )

    // CR 603.4, 513.1, 611.2a (until end of turn), 702.15
    @Test
    fun resplendentAngel() = card(
        name = "Effulgent Cherub",
        cost = "{1}{W}{W}",
        type = "Creature — Angel",
        pt = "3/3",
        text = """
            Flying
            At the beginning of each end step, if you gained 5 or more life this turn, create a 4/4 white Angel creature token with flying and vigilance.
            {3}{W}{W}{W}: Until end of turn, this creature gets +2/+2 and gains lifelink.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any),
            create(creatureToken("Angel", listOf(Color.White), 4, 4, abilities = listOf(Keyword.Flying, Keyword.Vigilance))),
            interveningIf = Condition.HappenedThisTurn(EventPattern.GainLife(PlayerFilter.You), atLeast = 5, measure = Measure.Amount)),
        activated(cost(mana("{3}{W}{W}{W}")), pump(Objects.Self, 2, 2, has(Keyword.Lifelink))),
    )

    // CR 606.4 (loyalty abilities), 105.2c (a colorless token), 614.1a ("instead"), 114.1 (emblem), 110.4a (a permanent card is an artifact,
    // battle, creature, enchantment, land or planeswalker card), 701.23
    @Test
    fun tezzeretArtificeMaster() = card(
        name = "Velkarr, Gearwright Savant",
        cost = "{3}{U}{U}",
        type = "Legendary Planeswalker — Velkarr",
        loyalty = "5",
        text = """
            [+1]: Create a 1/1 colorless Thopter artifact creature token with flying.
            [0]: Draw a card. If you control three or more artifacts, draw two cards instead.
            [−9]: You get an emblem with "At the beginning of your end step, search your library for a permanent card, put it onto the battlefield, then shuffle."
        """,
    ) parsesTo abilities(
        loyalty(1, create(creatureToken("Thopter", emptyList(), 1, 1, abilities = listOf(Keyword.Flying),
            types = listOf(CardType.Artifact, CardType.Creature)))),
        loyalty(0, ifThen(Condition.Exists(and(artifact, you), 3), draw(2), otherwise = listOf(draw(1)))),
        loyalty(-9, doing(Effect.CreateEmblem(listOf(
            triggered(stepBegins(TurnStep.End, PlayerFilter.You), search(permanentCard), move(Objects.Bound("found"), Zone.Battlefield), shuffle)),
            Players.You))),
    )

    // CR 110.4a: a searched "permanent card" is one of the permanent types, not the battlefield category (it never matches in a library)
    @Test
    fun searchForAPermanentCardToHand() = card(
        name = "Gearwright's Requisition",
        cost = "{2}{U}",
        type = "Sorcery",
        text = "Search your library for a permanent card, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        spell(search(permanentCard, reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle),
    )

    // CR 115.1, 603.2 (becomes the target of a spell or ability an opponent controls), 611.2a
    @Test
    fun thornLieutenant() = card(
        name = "Briar Sergeant",
        cost = "{1}{G}",
        type = "Creature — Elf Warrior",
        pt = "2/3",
        text = """
            Whenever this creature becomes the target of a spell or ability an opponent controls, create a 1/1 green Elf Warrior creature token.
            {5}{G}: This creature gets +4/+4 until end of turn.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.BecomesTarget(ObjectFilter.Is(Objects.Self), opponents)), create(creatureToken("Elf Warrior", listOf(Color.Green), 1, 1))),
        activated(cost(mana("{5}{G}")), pump(Objects.Self, 4, 4)),
    )
}
