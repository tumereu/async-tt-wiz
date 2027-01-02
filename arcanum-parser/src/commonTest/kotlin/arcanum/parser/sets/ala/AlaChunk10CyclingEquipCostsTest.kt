package arcanum.parser.sets.ala

import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Shards of Alara chunks 10 and 14: cycling and "When you cycle this card", Equipment, milling, costs and what may attack or be blocked. */
class AlaChunk10CyclingEquipCostsTest {
    private val creatureSlot = slot("creature", creature)
    private val attackingCreature = and(attacking, creature)
    private val equipped = Objects.AttachedTo(Objects.Self)
    private val charge = CounterKind.Named("charge")

    private fun cycling(text: String) = Keyword.Cycling(manaCost(text))

    /** "When you cycle this card, …" (CR 702.29c) */
    private fun whenCycled(step: Step, target: TargetSlot) =
        triggered(on(EventPattern.Cycle(ObjectFilter.Is(Objects.Self), PlayerFilter.You)), step, targets = listOf(target))

    private fun discardAtRandom(count: Int) = doing(Effect.Discard(Players.Target("player"), n(count), ObjectFilter.Any, random = true))

    // CR 702.29a, 702.29c, 611.2c
    @Test
    fun thunderousBellow() = card(
        name = "Thunderous Bellow", cost = "{1}{G}", type = "Instant",
        text = """
            Target creature gets +3/+3 until end of turn.
            Cycling {5}{R}{G}{W} ({5}{R}{G}{W}, Discard this card: Draw a card.)
            When you cycle this card, target creature gets +6/+6 until end of turn.
        """,
    ) parsesTo abilities(
        spell(pump(target("creature"), 3, 3), targets = listOf(creatureSlot)),
        cycling("{5}{R}{G}{W}"),
        whenCycled(pump(target("creature"), 6, 6), creatureSlot),
    )

    // CR 701.9b
    @Test
    fun thunderousWail() = card(
        name = "Thunderous Wail", cost = "{2}{B}", type = "Sorcery",
        text = """
            Target player discards a card at random.
            Cycling {5}{U}{B}{R} ({5}{U}{B}{R}, Discard this card: Draw a card.)
            When you cycle this card, target player discards two cards at random.
        """,
    ) parsesTo abilities(
        spell(discardAtRandom(1), targets = listOf(targetPlayer)),
        cycling("{5}{U}{B}{R}"),
        whenCycled(discardAtRandom(2), targetPlayer),
    )

    // CR 115.6: "up to two" may be none
    @Test
    fun thunderousHush() = card(
        name = "Thunderous Hush", cost = "{3}{W}", type = "Instant",
        text = """
            Exile target attacking creature.
            Cycling {5}{G}{W}{U} ({5}{G}{W}{U}, Discard this card: Draw a card.)
            When you cycle this card, exile up to two target attacking creatures.
        """,
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Exile), targets = listOf(slot("creature", attackingCreature))),
        cycling("{5}{G}{W}{U}"),
        whenCycled(move(target("creatures"), Zone.Exile, postBind = "exiled"), slot("creatures", attackingCreature, min = 0, max = 2)),
    )

    // CR 201.5, 115.4: "it" is this card, wherever it went
    @Test
    fun thunderousCrash() = card(
        name = "Thunderous Crash", cost = "{2}{R}", type = "Instant",
        text = """
            Thunderous Crash deals 3 damage to any target.
            Cycling {5}{B}{R}{G} ({5}{B}{R}{G}, Discard this card: Draw a card.)
            When you cycle this card, it deals 6 damage to any target.
        """,
    ) parsesTo abilities(
        spell(damage(3, toAny), targets = listOf(anyTarget)),
        cycling("{5}{B}{R}{G}"),
        whenCycled(damage(6, toAny), anyTarget),
    )

    // CR 601.2c: exactly two different permanents
    @Test
    fun thunderousSwell() = card(
        name = "Thunderous Swell", cost = "{2}{U}", type = "Instant",
        text = """
            Return target permanent to its owner's hand.
            Cycling {5}{W}{U}{B} ({5}{W}{U}{B}, Discard this card: Draw a card.)
            When you cycle this card, return two target permanents to their owners' hands.
        """,
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Hand), targets = listOf(slot("permanent", permanentFilter))),
        cycling("{5}{W}{U}{B}"),
        whenCycled(move(target("permanents"), Zone.Hand), slot("permanents", permanentFilter, min = 2, max = 2)),
    )

    // CR 303.4a, 702.19a
    @Test
    fun raveningPelt() = card(
        name = "Ravening Pelt", cost = "{2}{G}", type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +1/+0 and has trample.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(1, 0), has(Keyword.Trample), affects = enchanted),
        cycling("{2}"),
    )

    // CR 702.29a, 702.84a
    @Test
    fun marrowhaulBrute() = card(
        name = "Marrowhaul Brute", cost = "{3}{B}", type = "Creature — Zombie Ogre Warrior", pt = "3/3",
        text = """
            Cycling {2} ({2}, Discard this card: Draw a card.)
            Unearth {1}{B} ({1}{B}: Return this card from your graveyard to the battlefield. It gains haste. Exile it at the beginning of the next end step or if it would leave the battlefield. Unearth only as a sorcery.)
        """,
    ) parsesTo abilities(cycling("{2}"), Keyword.Unearth(manaCost("{1}{B}")))

    // CR 615.1: all combat damage, whoever or whatever deals it and would be dealt it: no source, no recipient is singled out
    @Test
    fun hymnOfStayedBlades() = card(
        name = "Hymn of Stayed Blades", cost = "{1}{W}", type = "Instant",
        text = """
            Prevent all combat damage that would be dealt this turn.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(), combat = true))),
            null, Duration.EndOfTurn))),
        cycling("{2}"),
    )

    // CR 107.1a, 702.2a, 702.6a: "that player" is the one dealt the damage
    @Test
    fun deathknellBarb() = card(
        name = "Deathknell Barb", cost = "{3}", type = "Artifact — Equipment",
        text = """
            Equipped creature has deathtouch.
            Whenever equipped creature deals combat damage to a player, that player loses half their life, rounded up.
            Equip {3}
        """,
    ) parsesTo abilities(
        static(has(Keyword.Deathtouch), affects = equipped),
        triggered(on(EventPattern.Damage(ObjectFilter.Is(equipped), RecipientFilter(players = PlayerFilter.Any), combat = true)),
            doing(Effect.LoseLife(Players.EventPlayer, Value.Half(Value.LifeOf(Players.EventPlayer), roundUp = true)))),
        Keyword.Equip(manaCost("{3}")),
    )

    // CR 107.3m, 702.6a, 118.3: the equip cost takes the counter from this Equipment itself (`from` = Self)
    @Test
    fun bladeOfWaningHonors() = card(
        name = "Blade of Waning Honors", cost = "{X}", type = "Artifact — Equipment",
        text = """
            This Equipment enters with X charge counters on it.
            Equipped creature gets +1/+1 for each charge counter on this Equipment.
            Equip—Remove a charge counter from this Equipment.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(charge, Value.CastX(Objects.Self))))),
        Value.Of(NumericProperty.Counters(charge), Objects.Self, Combine.Single).let { counters ->
            static(Mechanic.ModifyPowerToughness(counters, counters), affects = equipped)
        },
        Keyword.Equip(cost(CostPart.RemoveCounters(charge, n(1), from = CostObjects.Self))),
    )

    // CR 701.17a: the player who cast the spell mills
    @Test
    fun creepingAmnesia() = card(
        name = "Creeping Amnesia", cost = "{1}{U}{U}", type = "Enchantment",
        text = "Whenever an opponent casts a spell, that player mills two cards.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.Opponent)), mill(2, Players.EventPlayer)),
    )

    // CR 118.9, 113.6m: paid with the payer's own artifacts and graveyard; any three artifact cards, this one not ruled out
    @Test
    fun scrapheapTitan() = card(
        name = "Scrapheap Titan", cost = "{4}{B}{B}", type = "Artifact Creature — Golem", pt = "6/4",
        text = """
            You may sacrifice three artifacts rather than pay this spell's mana cost.
            Exile three artifact cards from your graveyard: Return this card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        static(Mechanic.AlternativeCost(cost = cost(CostPart.Sacrifice(CostObjects.Choose(artifact, count = n(3)))))),
        activated(cost(CostPart.Exile(CostObjects.Choose(artifact, count = n(3)), from = Zone.Graveyard)),
            move(Objects.Self, Zone.Hand), functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 508.1c
    @Test
    fun platedSeawyrm() = card(
        name = "Plated Seawyrm", cost = "{5}{U}", type = "Artifact Creature — Serpent", pt = "4/5",
        text = "This creature can't attack unless you control another artifact.",
    ) parsesTo abilities(
        static(Mechanic.CantAttack(), condition = Condition.Not(Condition.Exists(and(another, artifact, you), atLeast = 1))),
    )

    // CR 509.1b
    @Test
    fun vaelishProwler() = card(
        name = "Vaelish Prowler", cost = "{G}{U}", type = "Creature — Human Rogue", pt = "2/2",
        text = "This creature can't be blocked.",
    ) parsesTo abilities(static(Mechanic.CantBeBlocked))
}
