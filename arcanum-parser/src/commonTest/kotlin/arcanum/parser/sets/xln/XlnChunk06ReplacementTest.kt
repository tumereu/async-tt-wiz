package arcanum.parser.sets.xln

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.SubtypeRef
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** XLN chunk 06: replacements: a damage doubler, entering tapped (check lands, tapped dual lands, opponents' creatures), entering with
 * counters, a creature type chosen as it enters (added types, restricted mana) and a card name chosen as it enters. */
class XlnChunk06ReplacementTest {
    private val enteringSelf = EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield)
    /** "As this <permanent> enters, choose a creature type." (CR 614.1c, 614.12a; the choice is kept on it, CR 607.2d) */
    private val chooseACreatureType = static(Mechanic.Replacement(enteringSelf, modify = listOf(Modification.AsEnters(listOf(
        Step.Choose(Choice.CreatureType, bind = "type", remember = true, chooser = Players.You))))))
    /** "{T}: Add one mana of any color. Spend this mana only to cast a creature spell of the chosen type." (CR 106.6) */
    private val anyColorForTheChosenType = activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1)),
        restriction = and(spellFilter, creature, ObjectFilter.Sub(SubtypeRef.Remembered("type")))), Players.You)))
    /** Every zone but the battlefield, where a card "you own that isn't on the battlefield" can be: the stack too, a spell being a card
     * there (CR 112.1); a copy of a spell isn't a card (CR 112.1a, 707.10). */
    private val offTheBattlefield = ObjectFilter.Or(listOf(Zone.Hand, Zone.Library, Zone.Graveyard, Zone.Exile, Zone.Stack, Zone.Command).map(::inZone))

    /** A check land: "This land enters tapped unless you control a(n) [a] or a(n) [b]." (a land of either subtype, basic or not, CR 205.3i;
     * checked as it would enter, CR 614.12) and "{T}: Add {[x]} or {[y]}." */
    private fun checkLand(name: String, a: String, b: String, x: String, y: String) = card(
        name = name,
        cost = null,
        type = "Land",
        text = """
            This land enters tapped unless you control ${article(a)} $a or ${article(b)} $b.
            {T}: Add {$x} or {$y}.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.Replacement(enteringSelf, modify = listOf(Modification.EntersTapped))), affects = Affected.Objects(Objects.Self),
            condition = Condition.Not(Condition.Exists(and(or(sub(a), sub(b)), you), atLeast = 1))),
        addEither(x, y),
    )
    private fun article(word: String) = if (word.first() in "AEIOU") "an" else "a"

    /** A tapped dual land: "This land enters tapped." (CR 614.1d) and "{T}: Add {[x]} or {[y]}." */
    private fun tappedDual(name: String, x: String, y: String) = card(
        name = name,
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {$x} or {$y}.
        """,
    ) parsesTo abilities(
        entersTapped,
        addEither(x, y),
    )

    // CR 614.1a (a replacement that doubles damage), 609.7 (any source you control: a permanent or a spell), 120.3
    @Test
    fun angrathsMarauders() = card(
        name = "Doublefire Reavers",
        cost = "{5}{R}{R}",
        type = "Creature — Human Pirate",
        pt = "4/4",
        text = "If a source you control would deal damage to a permanent or player, it deals double that damage to that permanent or player instead.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.Damage(you, RecipientFilter(objects = permanentFilter, players = PlayerFilter.Any)),
            modify = listOf(Modification.MultiplyAmount(2)))),
    )

    /** Audit (incorrect) of "creature cards you own that aren't on the battlefield": the stack was missing; master's reaudit2 fix 05 added it
     * (a card you own cast by another player, Reaudit2Fixes05ScenariosTest). The types are added, the others kept: XlnChunk06 scenarios. */
    // CR 614.1c, 614.12a, 607.2d (the chosen type), 205.1b ("in addition to their other types"), 112.1 (a spell is a card on the stack)
    @Test
    fun arcaneAdaptation() = card(
        name = "Mutable Lineage",
        cost = "{2}{U}",
        type = "Enchantment",
        text = """
            As this enchantment enters, choose a creature type.
            Creatures you control are the chosen type in addition to their other types. The same is true for creature spells you control and creature cards you own that aren't on the battlefield.
        """,
    ) parsesTo abilities(
        chooseACreatureType,
        static(Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Remembered("type"))), affects = Objects.Union(listOf(
            Objects.Each(creatureYouControl),
            Objects.Each(and(creature, spellFilter, you)),
            Objects.Each(and(creature, ObjectFilter.OwnedBy(PlayerFilter.You), offTheBattlefield, cardFilter)),
        ))),
    )

    /** "for each creature that died this turn" counts the creatures, several dying at once each one (inr chunk 07 counted the events). */
    // CR 702.8a (flash), 614.1c (enters with counters, counted as it enters), 700.4 (dies: each creature put into a graveyard from the battlefield)
    @Test
    fun bloodcrazedPaladin() = card(
        name = "Gorebound Templar",
        cost = "{1}{B}",
        type = "Creature — Vampire Knight",
        pt = "1/1",
        text = """
            Flash
            This creature enters with a +1/+1 counter on it for each creature that died this turn.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        entersWith(p1p1, Value.EventsThisTurn(EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard), Measure.Objects)),
    )

    // CR 614.1d, 614.12, 106.1a
    @Test
    fun dragonskullSummit() = checkLand("Cinderskull Heights", "Swamp", "Mountain", "B", "R")

    // CR 614.1d, 614.12, 106.1a
    @Test
    fun drownedCatacomb() = checkLand("Tidecrypt Ossuary", "Island", "Swamp", "U", "B")

    // CR 614.1d, 614.12, 106.1a
    @Test
    fun glacialFortress() = checkLand("Frostwall Bastion", "Plains", "Island", "W", "U")

    // CR 702.9a (flying), 614.1d (creatures entering under an opponent's control, judged as they would exist on the battlefield, CR 614.12)
    @Test
    fun kinjallisSunwing() = card(
        name = "Dawnwing Sentinel",
        cost = "{2}{W}",
        type = "Creature — Dinosaur",
        pt = "2/3",
        text = """
            Flying
            Creatures your opponents control enter tapped.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.Replacement(EventPattern.ZoneChange(and(creature, opponents), to = Zone.Battlefield), modify = listOf(Modification.EntersTapped))),
    )

    // CR 614.1c, 614.12a, 607.2d (the chosen type), 106.6 (a spending restriction)
    @Test
    fun pillarOfOrigins() = card(
        name = "Obelisk of Lineage",
        cost = "{2}",
        type = "Artifact",
        text = """
            As this artifact enters, choose a creature type.
            {T}: Add one mana of any color. Spend this mana only to cast a creature spell of the chosen type.
        """,
    ) parsesTo abilities(
        chooseACreatureType,
        anyColorForTheChosenType,
    )

    // CR 614.1d, 614.12, 106.1a
    @Test
    fun rootboundCrag() = checkLand("Rootlocked Bluff", "Mountain", "Forest", "R", "G")

    /** Audit (unsure) of `cant-be-activated(false)`: a false alarm, [Mechanic.CantBeActivated.manaAbilities] false keeps mana abilities
     * ("unless they're mana abilities"), LciChunk16 lensStopsOnlyTheNonManaAbilities plays it; the sources are in every zone (cycling from a
     * hand too: XlnChunk06 scenarios). */
    // CR 614.1c, 614.12a (as it enters), 201.3 (any card name), 607.2d, 602.5 (can't be activated), 605.1a (mana abilities)
    @Test
    fun sorcerousSpyglass() = card(
        name = "Seer's Looking Glass",
        cost = "{2}",
        type = "Artifact",
        text = """
            As this artifact enters, look at an opponent's hand, then choose any card name.
            Activated abilities of sources with the chosen name can't be activated unless they're mana abilities.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(enteringSelf, modify = listOf(Modification.AsEnters(listOf(
            Step.Choose(Choice.Player(PlayerFilter.Opponent), bind = "opponent", chooser = Players.You),
            doing(Effect.LookAt(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Bound("opponent"))))), Players.You)),
            Step.Choose(Choice.CardName(ObjectFilter.Any), bind = "name", chooser = Players.You, remember = true),
        ))))),
        static(Mechanic.CantBeActivated(manaAbilities = false), affects = Objects.Each(and(ObjectFilter.RememberedName("name"),
            ObjectFilter.Or(listOf(Zone.Battlefield, Zone.Hand, Zone.Library, Zone.Graveyard, Zone.Exile, Zone.Stack, Zone.Command).map(::inZone))))),
    )

    // CR 614.1d, 106.1a
    @Test
    fun stoneQuarry() = tappedDual("Shale Quarry", "R", "W")

    // CR 614.1d, 614.12, 106.1a
    @Test
    fun sunpetalGrove() = checkLand("Bloomlight Glade", "Forest", "Plains", "G", "W")

    // CR 614.1c, 614.12a, 607.2d (the chosen type), 106.6 (a spending restriction on one of its two mana abilities only)
    @Test
    fun unclaimedTerritory() = card(
        name = "Contested Frontier",
        cost = null,
        type = "Land",
        text = """
            As this land enters, choose a creature type.
            {T}: Add {C}.
            {T}: Add one mana of any color. Spend this mana only to cast a creature spell of the chosen type.
        """,
    ) parsesTo abilities(
        chooseACreatureType,
        tapForColorless,
        anyColorForTheChosenType,
    )

    // CR 614.1d, 106.1a
    @Test
    fun woodlandStream() = tappedDual("Mossy Brook", "G", "U")
}
