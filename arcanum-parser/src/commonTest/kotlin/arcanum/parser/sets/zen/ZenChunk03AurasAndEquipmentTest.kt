package arcanum.parser.sets.zen

import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Supertype
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** The ZEN Auras, Equipment and doubling cards, with invented names and the real cards' oracle text. */
class ZenChunk03AurasAndEquipmentTest {
    private val quest = CounterKind.Named("quest")
    private val equippedAttacks: Trigger = on(EventPattern.Attack(ObjectFilter.Is(equipped)))

    private fun aura(name: String, cost: String, text: String) = card(name = name, cost = cost, type = "Enchantment — Aura", text = text)
    private fun equipment(name: String, cost: String, text: String) = card(name = name, cost = cost, type = "Artifact — Equipment", text = text)

    // ---- Doubling

    // CR 701.10d, 303.4e: the life of the enchanted creature's controller, who need not be the Aura's
    @Test
    fun haloOfTheExalted() {
        val itsController = Players.ControllerOf(Objects.EventObject(EventRole.Source))
        aura("Halo of the Exalted", "{3}{W}{W}{W}", """
            Enchant creature
            Enchanted creature gets +3/+3.
            Whenever enchanted creature deals combat damage to a player, double its controller's life total.
        """) parsesTo abilities(
            enchant(creature),
            static(pt(3, 3), affects = enchanted),
            triggered(on(EventPattern.Damage(ObjectFilter.Is(enchanted), RecipientFilter(players = PlayerFilter.Any), combat = true)),
                doing(Effect.SetLife(itsController, Value.Times(Value.LifeOf(itsController), 2)))),
        )
    }

    // CR 120.3, 603.2c (any source of yours, once for each and each opponent it damages); 701.10g, 614.1a (doubled for the rest of the turn)
    @Test
    fun cinderheartVigil() = card(
        name = "Cinderheart Vigil", cost = "{R}", type = "Enchantment",
        text = """
            Whenever a source you control deals damage to an opponent, you may put a quest counter on this enchantment.
            Remove four quest counters from this enchantment and sacrifice it: If any source you control would deal damage to a permanent or player this turn, it deals double that damage to that permanent or player instead.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(you, RecipientFilter(players = PlayerFilter.Opponent))),
            Step.May(listOf(counters(Objects.Self, 1, quest)), player = Players.You)),
        activated(cost(CostPart.RemoveCounters(quest, n(4), CostObjects.Self), sacrificeSelf),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(
                EventPattern.Damage(you, RecipientFilter(objects = permanentFilter, players = PlayerFilter.Any)),
                modify = listOf(Modification.MultiplyAmount(2)))), null, Duration.EndOfTurn))),
    )

    // ---- Auras

    // CR 113.10 (the creature's ability), 608.2c (in order: not a fight), 120.1
    @Test
    fun predatorsBidding() = aura("Predator's Bidding", "{3}{G}", """
        Enchant creature
        Enchanted creature has "{T}: This creature deals damage equal to its power to target creature. That creature deals damage equal to its power to this creature."
    """) parsesTo abilities(
        enchant(creature),
        static(has(activated(cost(tap),
            damage(power(Objects.Self), toObjects(target("creature"))),
            damage(power(target("creature")), toObjects(Objects.Self), source = target("creature")),
            targets = listOf(slot("creature", creature)))), affects = enchanted),
    )

    // CR 702.33d, 603.4 (kicked as it was cast), 201.2 (its own name), 613.4b
    @Test
    fun mammothGrowthform() = aura("Mammoth Growthform", "{3}{G}{G}", """
        Kicker {4} (You may pay an additional {4} as you cast this spell.)
        Enchant creature
        Enchanted creature has base power and toughness 8/8 and has trample.
        When this Aura enters, if it was kicked, you may search your library for a card named Mammoth Growthform, put it onto the battlefield, then shuffle.
    """) parsesTo abilities(
        kicker("{4}"),
        enchant(creature),
        static(Mechanic.SetPowerToughness(n(8), n(8)), has(Keyword.Trample), affects = enchanted),
        triggered(entersSelf,
            Step.May(listOf(search(ObjectFilter.Named("Mammoth Growthform")), move(Objects.Bound("found"), Zone.Battlefield), shuffle), player = Players.You),
            interveningIf = kicked),
    )

    // CR 613.4c, 702.10b
    @Test
    fun hobgoblinBattlePaint() = aura("Hobgoblin Battle Paint", "{1}{R}", """
        Enchant creature
        Enchanted creature gets +2/+2 and has haste.
    """) parsesTo abilities(enchant(creature), static(pt(2, 2), has(Keyword.Haste), affects = enchanted))

    // CR 603.2c; "it" is the creature dealt damage, not the Aura
    @Test
    fun fenrotCurse() = aura("Fenrot Curse", "{B}", """
        Enchant creature
        When enchanted creature is dealt damage, destroy it.
    """) parsesTo abilities(
        enchant(creature),
        triggered(on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(enchanted)), per = arcanum.api.DamageOccurrence.Recipient)),
            destroy(Objects.EventObject(EventRole.Object))),
    )

    // CR 613.4c, 702.9b
    @Test
    fun gullFeatherBlessing() = aura("Gull-Feather Blessing", "{1}{W}", """
        Enchant creature
        Enchanted creature gets +1/+2 and has flying.
    """) parsesTo abilities(enchant(creature), static(pt(1, 2), has(Keyword.Flying), affects = enchanted))

    // CR 502.3
    @Test
    fun leadenClutchCurse() = aura("Leaden Clutch Curse", "{2}{U}", """
        Enchant creature
        Enchanted creature doesn't untap during its controller's untap step.
    """) parsesTo abilities(enchant(creature), static(Mechanic.DoesntUntap, affects = enchanted))

    // CR 113.10 (the granted ability is the creature's), 701.19a
    @Test
    fun thornbackOutline() = aura("Thornback Outline", "{2}{G}", """
        Enchant creature
        Enchanted creature gets +2/+2 and has "{1}{G}: Regenerate this creature."
    """) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), has(activated(cost(mana("{1}{G}")), doing(Effect.Action(KeywordAction.Regenerate(Objects.Self))))), affects = enchanted),
    )

    // CR 305.7: its land types and their abilities are replaced
    @Test
    fun encroachingTides() = aura("Encroaching Tides", "{1}{U}", """
        Enchant land
        When this Aura enters, draw a card.
        Enchanted land is an Island.
    """) parsesTo abilities(
        enchant(land),
        triggered(entersSelf, draw(1)),
        static(Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Island"))), replaceSubtypes = true), affects = enchanted),
    )

    // ---- Equipment

    // CR 702.4b, 509.1c: "it" is the creature that attacked (its requirement outlives the Equipment)
    @Test
    fun trappersBarbedLine() = equipment("Trapper's Barbed Line", "{4}", """
        Equipped creature has double strike.
        Whenever equipped creature attacks, you may have target creature block it this turn if able.
        Equip {4}
    """) parsesTo abilities(
        static(has(Keyword.DoubleStrike), affects = equipped),
        triggered(equippedAttacks, Step.May(listOf(Step.Bind(Objects.EventObject(EventRole.Object), "attacker"),
            untilEndOfTurn(target("creature"), Mechanic.MustBlock(ObjectFilter.Is(Objects.Bound("attacker"))))), player = Players.You),
            targets = listOf(slot("creature", creature))),
        equip("{4}"),
    )

    // CR 207.2c, 603.2
    @Test
    fun spelunkersKit() = equipment("Spelunker's Kit", "{1}", """
        Landfall — Whenever a land you control enters, equipped creature gets +2/+2 until end of turn.
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
    """) parsesTo abilities(triggered(landfall, pump(equipped, 2, 2), abilityWord = "Landfall"), equip("{1}"))

    // CR 608.2c: "instead" replaces the one counter, judged as the ability resolves; any player's creature
    @Test
    fun edgeOfTheSanguineCourt() = equipment("Edge of the Sanguine Court", "{1}", """
        Whenever a creature dies, put a +1/+1 counter on equipped creature. If equipped creature is a Vampire, put two +1/+1 counters on it instead.
        Equip {1}
    """) parsesTo abilities(
        triggered(dies(creature), ifThen(Condition.ObjectMatches(equipped, sub("Vampire")), counters(equipped, 2), otherwise = listOf(counters(equipped)))),
        equip("{1}"),
    )

    // CR 509.1b; CR 113.10, 201.5a: the granted ability names the Equipment, sacrificed and the source of the damage
    @Test
    fun cinderpitchBrand() = equipment("Cinderpitch Brand", "{1}", """
        Equipped creature can't be blocked by Vampires or Zombies.
        Equipped creature has "{T}, Sacrifice Cinderpitch Brand: Cinderpitch Brand deals 2 damage to any target."
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
    """) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(or(sub("Vampire"), sub("Zombie"))), affects = equipped),
        static(has(activated(cost(tap, CostPart.Sacrifice(CostObjects.These(Objects.Granter))),
            damage(2, toAny, source = Objects.Granter), targets = listOf(anyTarget))), affects = equipped),
        equip("{1}"),
    )

    // CR 701.20e (looking shows it to you alone), 603.5
    @Test
    fun cartographersSpyglass() = equipment("Cartographer's Spyglass", "{1}", """
        Whenever equipped creature attacks, look at the top card of your library. If it's a land card, you may put it onto the battlefield tapped.
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
    """) parsesTo abilities(
        triggered(equippedAttacks,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true), players = Players.You, bind = "seen")),
            ifThen(Condition.ObjectMatches(Objects.Bound("seen"), land),
                Step.May(listOf(move(Objects.Bound("seen"), Zone.Battlefield, tapped = true)), player = Players.You))),
        equip("{1}"),
    )

    // CR 613.4c, 702.17b
    @Test
    fun gossamerSnare() = equipment("Gossamer Snare", "{0}", """
        Equipped creature gets +0/+2 and has reach. (It can block creatures with flying.)
        Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
    """) parsesTo abilities(static(pt(0, 2), has(Keyword.Reach), affects = equipped), equip("{2}"))

    // CR 702.14a, c
    @Test
    fun wayfarersBoots() = equipment("Wayfarer's Boots", "{2}", """
        Equipped creature has nonbasic landwalk. (It can't be blocked as long as defending player controls a nonbasic land.)
        Equip {2}
    """) parsesTo abilities(
        static(has(Keyword.Landwalk(and(not(ObjectFilter.Super(Supertype.Basic)), land), "nonbasic landwalk")), affects = equipped),
        equip("{2}"),
    )

    // CR 613.4c
    @Test
    fun brushcutterBlade() = equipment("Brushcutter Blade", "{1}", """
        Equipped creature gets +2/+1.
        Equip {2}
    """) parsesTo abilities(static(pt(2, 1), affects = equipped), equip("{2}"))
}
