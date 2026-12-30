package arcanum.parser.sets.jou

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** JOU chunk 04: bestow (CR 702.103), doubled counters and damage, Equipment, and heroic (an ability word, CR 207.2c). */
class JouChunk04BestowDoubleEquipHeroicTest {
    /** "Bestow [mana]" */
    private fun bestow(mana: String) = Keyword.Bestow(manaCost(mana))
    private fun equip(mana: String) = Keyword.Equip(manaCost(mana))
    /** "Equipped creature" */
    private val equipped = enchanted
    /** "Heroic — Whenever you cast a spell that targets this creature, [steps]" (CR 603.2, 601.2c) */
    private fun heroic(vararg steps: Step, targets: List<TargetSlot> = emptyList()) =
        triggered(youCast(ObjectFilter.Targets(Objects.Self)), *steps, targets = targets, abilityWord = "Heroic")
    private fun creatureOf(subtype: String) = "Enchantment Creature — $subtype"

    // CR 506.5, 508.1c: the restriction is the creature's own, then the enchanted creature's
    @Test
    fun eyelessPugilist() = card(
        name = "Eyeless Pugilist",
        cost = "{1}{W}",
        type = creatureOf("Human Warrior"),
        pt = "3/2",
        text = """
            Bestow {4}{W} (If you cast this card for its bestow cost, it's an Aura spell with enchant creature. It becomes a creature again if it's not attached.)
            This creature can't attack alone.
            Enchanted creature gets +3/+2 and can't attack alone.
        """,
    ) parsesTo abilities(
        bestow("{4}{W}"),
        static(Mechanic.CantAttackAlone),
        static(pt(3, 2), Mechanic.CantAttackAlone, affects = enchanted),
    )

    // CR 509.1c: a requirement to block, none to attack
    @Test
    fun quillspine() = card(
        name = "Quillspine",
        cost = "{2}{G}",
        type = creatureOf("Beast"),
        pt = "4/1",
        text = """
            Bestow {4}{G} (If you cast this card for its bestow cost, it's an Aura spell with enchant creature. It becomes a creature again if it's not attached.)
            This creature blocks each combat if able.
            Enchanted creature gets +4/+1 and blocks each combat if able.
        """,
    ) parsesTo abilities(
        bestow("{4}{G}"),
        static(Mechanic.MustBlock(ObjectFilter.Any)),
        static(pt(4, 1), Mechanic.MustBlock(ObjectFilter.Any), affects = enchanted),
    )

    // CR 115.1, 701.21a: "this permanent" is the Aura too while it is bestowed; the quoted ability is the enchanted creature's own
    @Test
    fun glassyNautiloid() {
        val sacrificedOnceTargeted = triggered(on(EventPattern.BecomesTarget(ObjectFilter.Is(Objects.Self), by = ObjectFilter.Any)), sacrificeIt)
        card(
            name = "Glassy Nautiloid",
            cost = "{2}{U}",
            type = creatureOf("Nautilus"),
            pt = "4/4",
            text = """
                Bestow {3}{U}{U} (If you cast this card for its bestow cost, it's an Aura spell with enchant creature. It becomes a creature again if it's not attached.)
                When this permanent becomes the target of a spell or ability, sacrifice it.
                Enchanted creature gets +4/+4 and has "When this creature becomes the target of a spell or ability, sacrifice it."
            """,
        ) parsesTo abilities(
            bestow("{3}{U}{U}"),
            sacrificedOnceTargeted,
            static(pt(4, 4), has(sacrificedOnceTargeted), affects = enchanted),
        )
    }

    // CR 509.1b
    @Test
    fun knottedScarhorn() = card(
        name = "Knotted Scarhorn",
        cost = "{B}",
        type = creatureOf("Minotaur"),
        pt = "2/1",
        text = """
            Bestow {3}{B} (If you cast this card for its bestow cost, it's an Aura spell with enchant creature. It becomes a creature again if it's not attached.)
            This creature can't block.
            Enchanted creature gets +2/+1 and can't block.
        """,
    ) parsesTo abilities(
        bestow("{3}{B}"),
        static(Mechanic.CantBlock(attackers = ObjectFilter.Any)),
        static(pt(2, 1), Mechanic.CantBlock(attackers = ObjectFilter.Any), affects = enchanted),
    )

    // CR 613.1b: control of the enchanted creature
    @Test
    fun lullingSiren() = card(
        name = "Lulling Siren",
        cost = "{U}",
        type = creatureOf("Siren"),
        pt = "1/1",
        text = """
            Bestow {5}{U}{U} (If you cast this card for its bestow cost, it's an Aura spell with enchant creature. It becomes a creature again if it's not attached.)
            Flying
            You control enchanted creature.
            Enchanted creature gets +1/+1 and has flying.
        """,
    ) parsesTo abilities(
        bestow("{5}{U}{U}"),
        Keyword.Flying,
        static(Mechanic.ControlledBy(Players.You), affects = enchanted),
        static(pt(1, 1), has(Keyword.Flying), affects = enchanted),
    )

    // CR 508.1d
    @Test
    fun phobossWarhound() = card(
        name = "Phobos's Warhound",
        cost = "{1}{R}",
        type = creatureOf("Dog"),
        pt = "2/2",
        text = """
            Bestow {2}{R} (If you cast this card for its bestow cost, it's an Aura spell with enchant creature. It becomes a creature again if it's not attached.)
            This creature attacks each combat if able.
            Enchanted creature gets +2/+2 and attacks each combat if able.
        """,
    ) parsesTo abilities(
        bestow("{2}{R}"),
        static(Mechanic.MustAttack()),
        static(pt(2, 2), Mechanic.MustAttack(), affects = enchanted),
    )

    // CR 115.6 (none may be chosen), 701.10e: each of them gets as many as it has
    @Test
    fun fellowshipOfChampions() = card(
        name = "Fellowship of Champions",
        cost = "{1}{G}",
        type = "Instant",
        text = """
            Strive — This spell costs {1}{G} more to cast for each target beyond the first.
            Choose any number of target creatures. Double the number of +1/+1 counters on each of them.
        """,
    ) parsesTo abilities(
        strive("{1}{G}"),
        spell(doing(Effect.Action(KeywordAction.Double(Doubled.Counters(target("creatures"), p1p1)))), targets = listOf(anyCreatures)),
    )

    // CR 614.1a, 701.10g: anybody's source, any permanent or player
    @Test
    fun edictOfTheWarringTwins() = card(
        name = "Edict of the Warring Twins",
        cost = "{3}{R}{R}",
        type = "Enchantment",
        text = """
            Flash
            If a source would deal damage to a permanent or player, it deals double that damage to that permanent or player instead.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        static(Mechanic.Replacement(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = permanentFilter, players = PlayerFilter.Any)),
            modify = listOf(Modification.MultiplyAmount(2)))),
    )

    // CR 509.3a, 509.3e (one trigger however many there are), 608.2d and 115.10a (chosen as it resolves, no target), 607.2a (linked), 201.2a
    // CR 607.2a: "a card exiled with" refers only to cards in the exile zone
    @Test
    fun heavenlent() = card(
        name = "Heavenlent",
        cost = "{1}{W}{W}",
        type = "Legendary Artifact — Equipment",
        text = """
            Equipped creature gets +3/+3.
            Whenever equipped creature blocks or becomes blocked by one or more creatures, you may exile one of those creatures.
            Your opponents can't cast spells with the same name as a card exiled with Heavenlent.
            Equip {3}
        """,
    ) parsesTo abilities(
        static(pt(3, 3), affects = equipped),
        triggered(
            Trigger.On(listOf(EventPattern.Block(ObjectFilter.Is(equipped), attacker = creature), EventPattern.BecomesBlocked(ObjectFilter.Is(equipped), creature))),
            Step.Choose(Choice.Objects(inZone(Zone.Battlefield), n(0), n(1), from = Objects.EventObject(EventRole.OtherCombatant)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Exile, postBind = "linked-exiled"),
            doing(Effect.Remember("exiled", Objects.Bound("linked-exiled"))),
        ),
        playerStatic(Mechanic.CantCast(and(spellFilter, ObjectFilter.SameNameAs(Objects.Where(Objects.Remembered("exiled"), ObjectFilter.InZone(Zone.Exile))))), players = Players.Each(PlayerFilter.Opponent)),
        equip("{3}"),
    )

    // CR 508.3a: "it" is the attacking creature
    @Test
    fun armoryOfNikaia() = card(
        name = "Armory of Nikaia",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Whenever equipped creature attacks, put a +1/+1 counter on it.
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(ObjectFilter.Is(equipped))), counters(Objects.EventObject(EventRole.Object))),
        equip("{2}"),
    )

    @Test
    fun chariotOfTriumph() = card(
        name = "Chariot of Triumph",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature has first strike, trample, and haste.
            Equip {1}
        """,
    ) parsesTo abilities(
        static(has(Keyword.FirstStrike, Keyword.Trample, Keyword.Haste), affects = equipped),
        equip("{1}"),
    )

    // CR 601.2c, 601.2f: each creature the spell targets counts once, however many times it is a target (CR 115.3); players and other objects don't
    @Test
    fun warfieldThaumaturge() = card(
        name = "Warfield Thaumaturge",
        cost = "{1}{U}",
        type = "Creature — Human Wizard",
        pt = "2/1",
        text = """
            Each instant and sorcery spell you cast costs {1} less to cast for each creature it targets.
            Heroic — Whenever you cast a spell that targets this creature, this creature gains hexproof until end of turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(or(instant, sorcery), spellFilter, you),
            CostChange.Less(ManaCost.parse("{1}")!!, count(and(creature, ObjectFilter.TargetedBy(Objects.Tested)))))),
        heroic(gains(Objects.Self, Keyword.Hexproof)),
    )

    // CR 602.2b, 601.2h (removed as the cost), 500.7: a turn for each whole five
    @Test
    fun sageOfEpochs() = card(
        name = "Sage of Epochs",
        cost = "{1}{U}",
        type = "Creature — Human Wizard",
        pt = "1/1",
        text = """
            Heroic — Whenever you cast a spell that targets this creature, put a +1/+1 counter on it.
            Remove all +1/+1 counters from this creature: For each five counters removed this way, take an extra turn after this one.
        """,
    ) parsesTo abilities(
        heroic(counters(Objects.Self)),
        activated(
            cost(CostPart.RemoveCounters(p1p1, Value.Of(NumericProperty.Counters(p1p1), Objects.Self, Combine.Single), CostObjects.Self, bind = "removed")),
            Step.Repeat(Value.Quotient(Value.Bound("removed"), 5), listOf(doing(Effect.ExtraTurn(Players.You)))),
        ),
    )

    // CR 702.13
    @Test
    fun oreskanLineCleaver() = card(
        name = "Oreskan Line Cleaver",
        cost = "{2}{R}",
        type = "Creature — Human Warrior",
        pt = "2/1",
        text = "Heroic — Whenever you cast a spell that targets this creature, this creature gets +2/+0 and gains intimidate until end of turn. (It can't be blocked except by artifact creatures and/or creatures that share a color with it.)",
    ) parsesTo abilities(heroic(pump(Objects.Self, 2, 0, has(Keyword.Intimidate))))

    // CR 122.6, 603.2c: only counters being put on it, one trigger for each
    @Test
    fun gorecrazedHoplite() = card(
        name = "Gorecrazed Hoplite",
        cost = "{1}{B}",
        type = "Creature — Human Soldier",
        pt = "2/1",
        text = """
            Heroic — Whenever you cast a spell that targets this creature, put a +1/+1 counter on it.
            Whenever a +1/+1 counter is put on this creature, remove a +1/+1 counter from target creature an opponent controls.
        """,
    ) parsesTo abilities(
        heroic(counters(Objects.Self)),
        triggered(on(EventPattern.CountersPut(ObjectFilter.Is(Objects.Self), p1p1)), doing(Effect.RemoveCounters(target("creature"), p1p1, n(1))),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    @Test
    fun leoninIdolbreaker() = card(
        name = "Leonin Idolbreaker",
        cost = "{3}{W}",
        type = "Creature — Cat Monk",
        pt = "3/2",
        text = "Heroic — Whenever you cast a spell that targets this creature, destroy target enchantment creature an opponent controls.",
    ) parsesTo abilities(heroic(destroy(target("creature")), targets = listOf(slot("creature", and(enchantment, creature, opponents)))))

    @Test
    fun pheresBandRumblehoof() = card(
        name = "Pheres-Band Rumblehoof",
        cost = "{4}{G}",
        type = "Creature — Centaur Warrior",
        pt = "3/4",
        text = "Heroic — Whenever you cast a spell that targets this creature, put two +1/+1 counters on this creature.",
    ) parsesTo abilities(heroic(counters(Objects.Self, 2)))

    @Test
    fun tethmosHierophant() = card(
        name = "Tethmos Hierophant",
        cost = "{2}{W}",
        type = "Creature — Cat Cleric",
        pt = "2/3",
        text = "Heroic — Whenever you cast a spell that targets this creature, return target creature card with mana value 2 or less from your graveyard to the battlefield.",
    ) parsesTo abilities(heroic(move(target("card"), Zone.Battlefield), targets = listOf(slot("card", and(creature, manaValue(Comparison.AtMost, 2), *yourGraveyard.toTypedArray())))))

    @Test
    fun tritonOutriders() = card(
        name = "Triton Outriders",
        cost = "{3}{U}",
        type = "Creature — Merfolk Soldier",
        pt = "2/4",
        text = "Heroic — Whenever you cast a spell that targets this creature, you may return target enchantment to its owner's hand.",
    ) parsesTo abilities(heroic(Step.May(listOf(move(target("enchantment"), Zone.Hand)), Players.You), targets = listOf(slot("enchantment", enchantment))))
}
