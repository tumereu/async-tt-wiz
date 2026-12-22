package arcanum.parser.sets.war

import arcanum.api.Ability
import arcanum.api.Color
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Modes
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * War of the Spark chunk 02: proliferate (CR 701.34a) after a counter or an exile in the same sentence (CR 608.2c), twice in a row, as a
 * mode chosen up to four times (CR 700.2d), on landfall, cast, combat-damage, enters and dies triggers and on activated abilities; a token
 * that's all colors (CR 105.1, 111.3).
 */
class WarChunk02ProliferateTest {
    // CR 608.2c, 701.34a: the counter is put first, so the creature already has one to proliferate
    @Test
    fun valorInPeril() = card(
        name = "Valor in Peril",
        cost = "{2}{G}",
        type = "Sorcery",
        text = "Put a +1/+1 counter on target creature, then proliferate. $proliferateReminder",
    ) parsesTo abilities(
        spell(counters(target("creature")), proliferate, targets = listOf(slot("creature", creature))),
    )

    // CR 700.2d: exactly four modes, the same one as often as wanted; CR 105.1, 111.3: the Citizen token is all five colours
    @Test
    fun realmwideFestival() = card(
        name = "Realmwide Festival",
        cost = "{5}{G}{G}",
        type = "Sorcery",
        text = """
            Choose four. You may choose the same mode more than once.
            • Create a 2/2 Citizen creature token that's all colors.
            • Return target permanent card from your graveyard to your hand.
            • Proliferate. $proliferateReminder
            • You gain 4 life.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = Modes(
            listOf(
                mode(create(creatureToken("Citizen", listOf(Color.White, Color.Blue, Color.Black, Color.Red, Color.Green), 2, 2))),
                mode(move(target("card"), Zone.Hand), targets = listOf(slot("card", and(permanentCard, inZone(Zone.Graveyard),
                    ObjectFilter.OwnedBy(PlayerFilter.You))))),
                mode(proliferate),
                mode(gainLife(4)),
            ),
            min = 4, max = 4, repeatable = true, chooser = Players.You,
        ))),
    )

    // CR 701.34a, 608.2c: "proliferate, then proliferate again" is two proliferates, one after the other (as "proliferate twice")
    @Test
    fun vorleskApexSplice() = card(
        name = "Vorlesk, Apex Splice",
        cost = "{2}{G}{G}{U}",
        type = "Legendary Creature — Human Mutant",
        pt = "4/5",
        text = """
            Flying, trample
            When Vorlesk enters, put two +1/+1 counters on another target creature you control.
            When Vorlesk dies, proliferate, then proliferate again. (Choose any number of permanents and/or players, then give each another counter of each kind already there. Then do it again.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Trample,
        triggered(entersSelf, counters(target("creature"), 2), targets = listOf(slot("creature", and(another, creature, you)))),
        triggered(diesSelf, Step.Repeat(n(2), listOf(proliferate))),
    )

    // CR 701.34a
    @Test
    fun disputedScheme() = card(
        name = "Disputed Scheme",
        cost = "{1}{U}",
        type = "Sorcery",
        text = """
            Proliferate. $proliferateReminder
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(proliferate, draw(1)),
    )

    // CR 207.2c: an ability word; CR 701.34a
    @Test
    fun adaptationSage() = card(
        name = "Adaptation Sage",
        cost = "{2}{G}",
        type = "Creature — Elf Druid",
        pt = "3/2",
        text = "Landfall — Whenever a land you control enters, proliferate. $proliferateReminder",
    ) parsesTo abilities(
        triggered(landfall, proliferate, abilityWord = "Landfall"),
    )

    // CR 603.2, 701.34a
    @Test
    fun surgeChanneler() = card(
        name = "Surge Channeler",
        cost = "{2}{U}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = "Whenever you cast a noncreature spell, proliferate. $proliferateReminder",
    ) parsesTo abilities(
        triggered(youCast(noncreatureSpell), proliferate),
    )

    // CR 510.2, 701.34a: combat damage to a player or a planeswalker
    @Test
    fun thankfulWraith() = card(
        name = "Thankful Wraith",
        cost = "{1}{W}",
        type = "Creature — Spirit",
        pt = "1/1",
        text = """
            Flying
            Whenever this creature deals combat damage to a player or planeswalker, proliferate. $proliferateReminder
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(combatDamageToAPlayerOrPlaneswalker, proliferate),
    )

    // CR 510.2, 701.34a
    @Test
    fun guildbondInformer() = card(
        name = "Guildbond Informer",
        cost = "{2}{U}",
        type = "Creature — Faerie Rogue",
        pt = "1/1",
        text = """
            Flying
            Whenever this creature deals combat damage to a player or planeswalker, proliferate. $proliferateReminder
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(combatDamageToAPlayerOrPlaneswalker, proliferate),
    )

    // CR 602.1, 701.34a
    @Test
    fun golemsRedoubt() = card(
        name = "Golem's Redoubt",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {4}, {T}: Proliferate. $proliferateReminder
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(mana("{4}"), tap), proliferate),
    )

    // CR 603.6c, 701.34a
    @Test
    fun martyrOfTheBanner() = card(
        name = "Martyr of the Banner",
        cost = "{1}{W}",
        type = "Creature — Human Soldier",
        pt = "2/2",
        text = "When this creature dies, proliferate. $proliferateReminder",
    ) parsesTo abilities(
        triggered(diesSelf, proliferate),
    )

    // CR 602.1, 701.34a
    @Test
    fun merfolkCloudleaper() = card(
        name = "Merfolk Cloudleaper",
        cost = "{G}{U}",
        type = "Creature — Merfolk Mutant",
        pt = "1/1",
        text = """
            Flying
            When this creature enters, put a +1/+1 counter on target creature you control.
            {3}{G}{U}: Proliferate. $proliferateReminder
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, counters(target("creature")), targets = listOf(slot("creature", creatureYouControl))),
        activated(manaCost("{3}{G}{U}"), proliferate),
    )

    // CR 700.2: a modal enters trigger
    @Test
    fun pollenglowDruid() = card(
        name = "Pollenglow Druid",
        cost = "{1}{G}",
        type = "Creature — Elf Druid",
        pt = "1/1",
        text = """
            When this creature enters, choose one —
            • Put a +1/+1 counter on target creature.
            • Proliferate. $proliferateReminder
        """,
    ) parsesTo abilities(
        modalEnters(
            mode(counters(target("creature")), targets = listOf(slot("creature", creature))),
            mode(proliferate),
        ),
    )

    // CR 608.2c, 701.34a
    @Test
    fun wayfarersStrike() = card(
        name = "Wayfarer's Strike",
        cost = "{4}{W}",
        type = "Sorcery",
        text = "Exile target creature, then proliferate. $proliferateReminder",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Exile), proliferate, targets = listOf(slot("creature", creature))),
    )

    private val combatDamageToAPlayerOrPlaneswalker = on(EventPattern.Damage(source = ObjectFilter.Is(Objects.Self),
        to = RecipientFilter(objects = planeswalker, players = PlayerFilter.Any), combat = true))
}
