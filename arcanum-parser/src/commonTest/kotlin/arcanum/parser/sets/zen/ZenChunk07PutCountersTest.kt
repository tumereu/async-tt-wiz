package arcanum.parser.sets.zen

import arcanum.api.Ability
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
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

/** The ZEN cards that put counters (CR 122.1) on themselves or on Allies, with invented names and the real cards' oracle text. */
class ZenChunk07PutCountersTest {
    private val quest = CounterKind.Named("quest")
    private val ally = sub("Ally")

    /** "you may put …" (CR 603.5, 608.2d) */
    private fun mayPut(counters: Step): Step = Step.May(listOf(counters), player = Players.You)
    private val mayPutQuest: Step = mayPut(counters(Objects.Self, 1, quest))
    /** "Remove N quest counters from this enchantment and sacrifice it" (CR 602.1a) */
    private fun questCost(amount: Int) = cost(CostPart.RemoveCounters(quest, n(amount), CostObjects.Self), sacrificeSelf)

    /** "Whenever this creature or another Ally you control enters, you may put …" (CR 603.2: one ability, this creature's own entering too) */
    private fun onAlly(counters: Step): Ability = triggered(enters(or(ObjectFilter.Is(Objects.Self), and(another, ally, you))), mayPut(counters))
    private val growsWithAllies = "Whenever this creature or another Ally you control enters, you may put a +1/+1 counter on this creature."

    // CR 508.3a (once for each attacker), 611.3a
    @Test
    fun packleadersRising() = card(
        name = "Packleader's Rising", cost = "{2}{G}", type = "Enchantment",
        text = """
            Whenever a creature you control attacks, you may put a quest counter on this enchantment.
            As long as this enchantment has seven or more quest counters on it, creatures you control get +5/+5.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(creatureYouControl)), mayPutQuest),
        static(pt(5, 5), affects = Objects.Each(creatureYouControl), condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(quest, atLeast = 7))),
    )

    // CR 702.7, 702.20
    @Test
    fun saltcliffBlademaster() = card(
        name = "Saltcliff Blademaster", cost = "{W}{W}", type = "Creature — Human Soldier Ally", pt = "1/1",
        text = "First strike, vigilance\n$growsWithAllies",
    ) parsesTo abilities(Keyword.FirstStrike, Keyword.Vigilance, onAlly(counters(Objects.Self)))

    // "each Ally creature you control": this creature too, and no Ally that isn't a creature
    @Test
    fun gorrundWarcaller() = card(
        name = "Gorrund Warcaller", cost = "{4}{R}", type = "Creature — Minotaur Warrior Ally", pt = "3/3",
        text = "Whenever this creature or another Ally you control enters, you may put a +1/+1 counter on each Ally creature you control.",
    ) parsesTo abilities(onAlly(counters(Objects.Each(and(ally, creature, you)))))

    // CR 702.3
    @Test
    fun saltcliffWardmate() = card(
        name = "Saltcliff Wardmate", cost = "{2}{W}", type = "Creature — Kor Soldier Ally", pt = "0/3",
        text = "Defender\n$growsWithAllies",
    ) parsesTo abilities(Keyword.Defender, onAlly(counters(Objects.Self)))

    @Test
    fun dunmireSellBlade() = card(
        name = "Dunmire Sell-Blade", cost = "{3}{B}", type = "Creature — Human Warrior Ally", pt = "2/2",
        text = growsWithAllies,
    ) parsesTo abilities(onAlly(counters(Objects.Self)))

    @Test
    fun vaelOrrinPathfinder() = card(
        name = "Vael-Orrin Pathfinder", cost = "{1}{G}", type = "Creature — Human Warrior Ally", pt = "1/1",
        text = growsWithAllies,
    ) parsesTo abilities(onAlly(counters(Objects.Self)))

    // CR 702.10
    @Test
    fun crackjawGrunts() = card(
        name = "Crackjaw Grunts", cost = "{4}{R}", type = "Creature — Goblin Warrior Ally", pt = "2/2",
        text = "Haste\n$growsWithAllies",
    ) parsesTo abilities(Keyword.Haste, onAlly(counters(Objects.Self)))

    // CR 702.9
    @Test
    fun stormcragRaptor() = card(
        name = "Stormcrag Raptor", cost = "{2}{U}", type = "Creature — Bird Ally", pt = "1/1",
        text = "Flying\n$growsWithAllies",
    ) parsesTo abilities(Keyword.Flying, onAlly(counters(Objects.Self)))

    // CR 603.2: the name and the counters are judged as the spell is cast, no intervening "if"; CR 707.10
    @Test
    fun cinderscribeAscension() = card(
        name = "Cinderscribe Ascension", cost = "{1}{R}", type = "Enchantment",
        text = """
            Whenever you cast an instant or sorcery spell that has the same name as a card in your graveyard, you may put a quest counter on this enchantment.
            Whenever you cast an instant or sorcery spell while this enchantment has two or more quest counters on it, you may copy that spell. You may choose new targets for the copy.
        """,
    ) parsesTo abilities(
        triggered(youCast(and(or(instant, sorcery), spellFilter, ObjectFilter.SameNameAs(Objects.Each(inYourGraveyard())))), mayPutQuest),
        triggered(youCast(or(instant, sorcery)),
            Step.May(listOf(doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), Players.You, newTargets = true))), player = Players.You),
            triggersOnlyIf = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(quest, atLeast = 2))),
    )

    // CR 404.2 (your graveyard gets the cards you own), 111.1 (a token isn't a card), 701.24
    @Test
    fun questForDrownedSecrets() = card(
        name = "Quest for Drowned Secrets", cost = "{U}", type = "Enchantment",
        text = """
            Whenever a card is put into your graveyard from anywhere, you may put a quest counter on this enchantment.
            Remove five quest counters from this enchantment and sacrifice it: Target player shuffles their graveyard into their library.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.ZoneChange(and(cardFilter, cardFilter, ObjectFilter.OwnedBy(PlayerFilter.You)), to = Zone.Graveyard)), mayPutQuest),
        activated(questCost(5),
            move(Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player"))))), Zone.Library),
            doing(Effect.Shuffle(Players.Target("player"))),
            targets = listOf(targetPlayer)),
    )

    // CR 510.2, 603.2c: once for each creature dealt the damage
    @Test
    fun questForTheRuneblades() = card(
        name = "Quest for the Runeblades", cost = "{1}{G}", type = "Enchantment",
        text = """
            Whenever a creature you control deals combat damage to a creature, you may put a quest counter on this enchantment.
            Remove a quest counter from this enchantment and sacrifice it: Put four +1/+1 counters on target creature.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(creatureYouControl, RecipientFilter(objects = creature), combat = true)), mayPutQuest),
        activated(questCost(1), counters(target("creature"), 4), targets = listOf(slot("creature", creature))),
    )

    // CR 700.4: any player's creature, a token too; CR 111.4
    @Test
    fun questForTheBarrowlord() = card(
        name = "Quest for the Barrowlord", cost = "{B}", type = "Enchantment",
        text = """
            Whenever a creature dies, you may put a quest counter on this enchantment.
            Remove three quest counters from this enchantment and sacrifice it: Create a 5/5 black Zombie Giant creature token.
        """,
    ) parsesTo abilities(
        triggered(dies(creature), mayPutQuest),
        activated(questCost(3), create(creatureToken("Zombie Giant", listOf(Color.Black), 5, 5))),
    )

    // CR 603.4
    @Test
    fun carapaceMob() = card(
        name = "Carapace Mob", cost = "{G}", type = "Creature — Insect", pt = "1/1",
        text = "At the beginning of your upkeep, if you control five or more lands, put four +1/+1 counters on this creature.",
    ) parsesTo abilities(
        triggered(yourUpkeep, counters(Objects.Self, 4), interveningIf = Condition.Exists(and(land, you), atLeast = 5)),
    )
}
