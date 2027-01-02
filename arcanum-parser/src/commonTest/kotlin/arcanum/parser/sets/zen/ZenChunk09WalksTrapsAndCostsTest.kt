package arcanum.parser.sets.zen

import arcanum.api.Ability
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** The ZEN cards with landwalk, protection, a land as an additional cost, two Traps and attaching, with invented names and the real cards' oracle text. */
class ZenChunk09WalksTrapsAndCostsTest {
    /** "Islandwalk", … (CR 702.14a) */
    private fun walk(land: String): Keyword = Keyword.Landwalk(sub(land), "${land}walk")

    /** "As an additional cost to cast this spell, sacrifice a land." (CR 118.8, 601.2b) */
    private val sacrificeALand: Ability = static(Mechanic.AdditionalCost(cost = cost(sacrificeA(land))))

    // CR 702.14c
    @Test
    fun tidecreepStalkers() = card(
        name = "Tidecreep Stalkers", cost = "{3}{U}", type = "Creature — Merfolk Scout", pt = "2/3",
        text = """
            Islandwalk (This creature can't be blocked as long as defending player controls an Island.)
            {2}{U}: Tap target creature without flying.
        """,
    ) parsesTo abilities(
        walk("Island"),
        activated(manaCost("{2}{U}"), tapIt(target("creature")), targets = listOf(slot("creature", and(creature, not(kw(Keyword.Flying.kind)))))),
    )

    // CR 702.14c, 701.19a
    @Test
    fun brookConstrictor() = card(
        name = "Brook Constrictor", cost = "{1}{G}", type = "Creature — Snake", pt = "2/1",
        text = """
            Islandwalk (This creature can't be blocked as long as defending player controls an Island.)
            {G}: Regenerate this creature.
        """,
    ) parsesTo abilities(
        walk("Island"),
        activated(manaCost("{G}"), doing(Effect.Action(KeywordAction.Regenerate(Objects.Self)))),
    )

    // CR 702.14c
    @Test
    fun mirefenTatters() = card(
        name = "Mirefen Tatters", cost = "{4}{B}", type = "Creature — Wraith", pt = "4/2",
        text = "Swampwalk (This creature can't be blocked as long as defending player controls a Swamp.)",
    ) parsesTo abilities(walk("Swamp"))

    // CR 702.14c
    @Test
    fun craglineThreader() = card(
        name = "Cragline Threader", cost = "{1}{W}", type = "Creature — Kor Scout", pt = "2/1",
        text = "Mountainwalk (This creature can't be blocked as long as defending player controls a Mountain.)",
    ) parsesTo abilities(walk("Mountain"))

    // CR 702.14c
    @Test
    fun oldwoodFarguide() = card(
        name = "Oldwood Farguide", cost = "{4}{G}", type = "Creature — Elemental", pt = "3/3",
        text = "Forestwalk (This creature can't be blocked as long as defending player controls a Forest.)",
    ) parsesTo abilities(walk("Forest"))

    // CR 702.16a, 603.3d: any black permanent, your own too
    @Test
    fun steadfastLightbringer() = card(
        name = "Steadfast Lightbringer", cost = "{W}{W}{W}", type = "Creature — Kor Cleric", pt = "2/2",
        text = """
            Protection from black
            When this creature enters, exile target black permanent.
        """,
    ) parsesTo abilities(
        Keyword.Protection(ObjectFilter.OfColor(Color.Black)),
        triggered(entersSelf, move(target("permanent"), Zone.Exile), targets = listOf(slot("permanent", and(ObjectFilter.OfColor(Color.Black), permanentFilter)))),
    )

    // CR 702.16a, 608.2h (Vampires of any card type, this one too), 119.3: what every opponent together lost
    @Test
    fun vaelTirBloodwitch() = card(
        name = "Vael-Tir Bloodwitch", cost = "{3}{B}{B}", type = "Creature — Vampire Shaman", pt = "4/4",
        text = """
            Flying, protection from white
            When this creature enters, each opponent loses life equal to the number of Vampires you control. You gain life equal to the life lost this way.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Protection(ObjectFilter.OfColor(Color.White)),
        triggered(entersSelf,
            doing(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), count(and(sub("Vampire"), you)), bind = "lost")),
            doing(Effect.GainLife(Players.You, Value.Bound("lost")))),
    )

    // CR 118.8, 701.23a: untapped
    @Test
    fun furrowing() = card(
        name = "Furrowing", cost = "{2}{G}", type = "Instant",
        text = """
            As an additional cost to cast this spell, sacrifice a land.
            Search your library for up to two basic land cards, put them onto the battlefield, then shuffle.
        """,
    ) parsesTo abilities(
        sacrificeALand,
        spell(search(basicLand(), max = 2), move(Objects.Bound("found"), Zone.Battlefield), shuffle),
    )

    // CR 118.8, 120.1
    @Test
    fun lavaCleft() = card(
        name = "Lava Cleft", cost = "{2}{R}", type = "Sorcery",
        text = """
            As an additional cost to cast this spell, sacrifice a land.
            Lava Cleft deals 5 damage to target creature.
        """,
    ) parsesTo abilities(
        sacrificeALand,
        spell(damage(5, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
    )

    // CR 118.9, 601.2i (one opponent cast them all), 601.2c ("any number": none too)
    @Test
    fun thoughtshatterTrap() = card(
        name = "Thoughtshatter Trap", cost = "{2}{U}{U}", type = "Instant — Trap",
        text = """
            If an opponent cast three or more spells this turn, you may pay {0} rather than pay this spell's mana cost.
            Exile any number of target spells.
        """,
    ) parsesTo abilities(
        trapCost(oneOpponentDid(3, EventPattern.Cast(ObjectFilter.Any, oneOpponent), Measure.Events), "{0}"),
        spell(move(target("spells"), Zone.Exile, postBind = "exiled"), targets = listOf(slot("spells", and(spellFilter), min = 0, max = null))),
    )

    // CR 118.9, 119.3
    @Test
    fun leechthornTrap() = card(
        name = "Leechthorn Trap", cost = "{5}{B}{B}", type = "Instant — Trap",
        text = """
            If an opponent gained life this turn, you may pay {B} rather than pay this spell's mana cost.
            Target player loses 5 life and you gain 5 life.
        """,
    ) parsesTo abilities(
        trapCost(happenedThisTurn(EventPattern.GainLife(PlayerFilter.Opponent)), "{B}"),
        spell(loseLife(5, Players.Target("player")), gainLife(5), targets = listOf(targetPlayer)),
    )

    // CR 603.3d, 603.5, 701.3a: two targets, chosen as the ability goes on the Stack; the "may" as it resolves
    @Test
    fun skyropeOutfitter() = card(
        name = "Skyrope Outfitter", cost = "{W}{W}", type = "Creature — Kor Soldier", pt = "2/2",
        text = "When this creature enters, you may attach target Equipment you control to target creature you control.",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.May(listOf(doing(Effect.Attach(target("Equipment"), Recipients(objects = target("creature"))))), player = Players.You),
            targets = listOf(slot("Equipment", and(equipment, you)), slot("creature", creatureYouControl))),
    )

    // CR 509.1b, 611.3a
    @Test
    fun witlessHusk() = card(
        name = "Witless Husk", cost = "{2}{B}", type = "Creature — Zombie", pt = "2/2",
        text = "This creature can't block unless you control a Vampire.",
    ) parsesTo abilities(
        static(Mechanic.CantBlock(ObjectFilter.Any), condition = Condition.Not(Condition.Exists(and(sub("Vampire"), you), atLeast = 1))),
    )
}
