package arcanum.parser.sets.rna

import arcanum.api.AbilityKind
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TokenSpec
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** RNA chunk 13: spells that can't be countered or can't be cast, a permanent that is all colours, a targeting tax, counterspells (of a
 * creature spell, of any spell from an enters trigger, of an ability), tokens (Oozes, Humans for multicolored spells, Illusions with a block
 * trigger, a copy, Thopters), combat damage by toughness, a planeswalker's turn-long trigger, and destroy spells. */
class RnaChunk13CountersCastingDestroyTest {
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val creatureSpell = and(creature, spellFilter)
    private fun ooze() = creatureToken("Ooze", listOf(Color.Green), 2, 2)

    // ---- Can't be countered, can't cast, colours, cost change

    // CR 101.3: the spell can be targeted but isn't countered; CR 702.136a (riot), granted to nontoken creatures
    @Test
    fun rhythmOfTheWild() = card(
        name = "Rna13 Cadence of the Untamed", cost = "{1}{R}{G}", type = "Enchantment",
        text = """
            Creature spells you control can't be countered.
            Nontoken creatures you control have riot. (They enter with your choice of a +1/+1 counter or haste.)
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered, affects = Objects.Each(and(creature, spellFilter, you))),
        static(has(Keyword.Riot), affects = Objects.Each(and(not(token), creature, you))),
    )

    // CR 101.2: each opponent can't cast them, the count being that player's own lands; CR 603.4, 601.2h: counter a spell with no mana spent
    @Test
    fun laviniaAzoriusRenegade() = card(
        name = "Rna13 Severine, Azorius Dissident", cost = "{W}{U}", type = "Legendary Creature — Human Soldier", pt = "2/2",
        text = """
            Each opponent can't cast noncreature spells with mana value greater than the number of lands that player controls.
            Whenever an opponent casts a spell, if no mana was spent to cast it, counter that spell.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.CantCast(and(noncreatureSpell, spellFilter,
            ObjectFilter.ManaValue(Comparison.Greater, count(and(land, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Affected))))))),
            players = Players.Each(PlayerFilter.Opponent)),
        triggered(on(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.Opponent)),
            doing(Effect.Counter(Objects.EventObject(EventRole.Object))),
            interveningIf = Condition.Compare(Value.ManaSpent(of = Objects.EventObject(EventRole.Object)), Comparison.Equal, n(0))),
    )

    // CR 101.2 (can't cast); CR 605.1b, 106.12: a triggered mana ability adding one more mana of a type the land produced
    @Test
    fun nikyaOfTheOldWays() = card(
        name = "Rna13 Ruvaka of the Elder Paths", cost = "{3}{R}{G}", type = "Legendary Creature — Centaur Druid", pt = "5/5",
        text = """
            You can't cast noncreature spells.
            Whenever you tap a land for mana, add one mana of any type that land produced.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.CantCast(and(noncreatureSpell, spellFilter))),
        triggered(on(EventPattern.Tap(and(land, you), forMana = true)), doing(Effect.AddMana(ManaProduction(ManaKind.SameAsProduced(n(1))), Players.You))),
    )

    // CR 105.2, 604.3: a characteristic-defining ability setting all five colours; CR 702.11d (hexproof from monocolored)
    @Test
    fun sphinxOfTheGuildpact() = card(
        name = "Rna13 Sphinx of the Accord", cost = "{7}", type = "Artifact Creature — Sphinx", pt = "5/5",
        text = """
            Rna13 Sphinx of the Accord is all colors.
            Flying
            Hexproof from monocolored (This creature can't be the target of monocolored spells or abilities your opponents control.)
        """,
    ) parsesTo abilities(
        static(Mechanic.SetColors(Color.all.map { ColorRef.Literal(it) }), characteristicDefining = true),
        Keyword.Flying,
        Keyword.HexproofFrom(from = ObjectFilter.Monocolored),
    )

    // CR 601.2f: only spells (not abilities) of opponents that target it
    @Test
    fun sphinxOfNewPrahv() = card(
        name = "Rna13 Sphinx of Prahv Spires", cost = "{W}{W}{U}{U}", type = "Creature — Sphinx", pt = "4/3",
        text = """
            Flying, vigilance
            Spells your opponents cast that target this creature cost {2} more to cast.
        """,
    ) parsesTo abilities(
        Keyword.Flying, Keyword.Vigilance,
        static(Mechanic.CostChange(and(spellFilter, opponents, ObjectFilter.Targets(objects = Objects.Self)), CostChange.More(ManaCost.parse("{2}")!!, n(1)))),
    )

    // ---- Counter

    // CR 701.6a (counter), 122.1 (counters), 115.1 ("up to one" target may be none)
    @Test
    fun essenceCapture() = card(
        name = "Rna13 Essence Seizure", cost = "{U}{U}", type = "Instant",
        text = "Counter target creature spell. Put a +1/+1 counter on up to one target creature you control.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Counter(target("spell"))),
            counters(target("creature")),
            targets = listOf(slot("spell", creatureSpell), slot("creature", creatureYouControl, min = 0)),
        ),
    )

    // CR 702.8a (flash), 603.1, 701.6a: the target is chosen as the trigger is put on the Stack; countering is optional
    @Test
    fun frilledMystic() = card(
        name = "Rna13 Frilled Oracle", cost = "{G}{G}{U}{U}", type = "Creature — Elf Lizard Wizard", pt = "3/2",
        text = """
            Flash
            When this creature enters, you may counter target spell.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, Step.May(listOf(doing(Effect.Counter(target("spell")))), player = Players.You),
            targets = listOf(slot("spell", spellFilter))),
    )

    // CR 709.1 (split card); CR 701.6b: an activated or triggered ability on the Stack can be countered (CR 605.3b: not a mana ability);
    // CR 707.2: a token copy of a creature you control
    @Test
    fun repudiateReplicate() = cardFaces(
        Layout.Split,
        card(name = "Rna13 Disavow", cost = "{G/U}{G/U}", type = "Instant",
            text = "Counter target activated or triggered ability. (Mana abilities can't be targeted.)") to abilities(
            spell(doing(Effect.Counter(target("ability"))), targets = listOf(slot("ability", or(
                and(ObjectFilter.Category(ObjectCategory.StackAbility), ObjectFilter.AbilityOf(kind = AbilityKind.Activated)),
                and(ObjectFilter.Category(ObjectCategory.StackAbility), ObjectFilter.AbilityOf(kind = AbilityKind.Triggered)),
            )))),
        ),
        card(name = "Rna13 Duplicate", cost = "{1}{G}{U}", type = "Sorcery",
            text = "Create a token that's a copy of target creature you control.") to abilities(
            spell(create(TokenSpec.CopyOf(target("creature"))), targets = listOf(slot("creature", creatureYouControl))),
        ),
    )

    // ---- Create token

    // CR 111.1 (tokens); CR 513.1a: counters on each Ooze you control as your end step begins, tokens included
    @Test
    fun biogenicOoze() = card(
        name = "Rna13 Vatborn Ooze", cost = "{3}{G}{G}", type = "Creature — Ooze", pt = "2/2",
        text = """
            When this creature enters, create a 2/2 green Ooze creature token.
            At the beginning of your end step, put a +1/+1 counter on each Ooze you control.
            {1}{G}{G}{G}: Create a 2/2 green Ooze creature token.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(ooze())),
        triggered(stepBegins(TurnStep.End, PlayerFilter.You), counters(Objects.Each(and(sub("Ooze"), you)))),
        activated(manaCost("{1}{G}{G}{G}"), create(ooze())),
    )

    // CR 105.2c (multicolored), 601.2i: triggers as the spell becomes cast
    @Test
    fun heroOfPrecinctOne() = card(
        name = "Rna13 Champion of Precinct Two", cost = "{1}{W}", type = "Creature — Human Warrior", pt = "2/2",
        text = "Whenever you cast a multicolored spell, create a 1/1 white Human creature token.",
    ) parsesTo abilities(
        triggered(youCast(ObjectFilter.Multicolored), create(creatureToken("Human", listOf(Color.White), 1, 1))),
    )

    // CR 111.1: tokens with a triggered ability; CR 509.3c: once per creature blocked; CR 502.3: its controller's next untap step;
    // CR 604.1: hexproof while you control an Illusion
    @Test
    fun mesmerizingBenthid() = card(
        name = "Rna13 Beguiling Benthid", cost = "{3}{U}{U}", type = "Creature — Octopus", pt = "4/5",
        text = """
            When this creature enters, create two 0/2 blue Illusion creature tokens with "Whenever this token blocks a creature, that creature doesn't untap during its controller's next untap step."
            This creature has hexproof as long as you control an Illusion.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Illusion", listOf(Color.Blue), 0, 2, abilities = listOf(
            triggered(on(EventPattern.Block(ObjectFilter.Is(Objects.Self), creature, perAttacker = true)),
                doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), arcanum.api.Affected.Objects(Objects.EventObject(EventRole.OtherCombatant)),
                    Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(Objects.EventObject(EventRole.OtherCombatant)))))),
        )), count = n(2))),
        static(has(Keyword.Hexproof), condition = Condition.Exists(and(sub("Illusion"), you), atLeast = 1)),
    )

    // ---- Damage by toughness, delayed trigger

    // CR 510.1a: combat damage equal to toughness rather than power; CR 702.3b: defenders may attack; CR 701.26 (untap)
    @Test
    fun highAlert() = card(
        name = "Rna13 Raised Vigil", cost = "{1}{W}{U}", type = "Enchantment",
        text = """
            Each creature you control assigns combat damage equal to its toughness rather than its power.
            Creatures you control can attack as though they didn't have defender.
            {2}{W}{U}: Untap target creature.
        """,
    ) parsesTo abilities(
        static(Mechanic.AssignsDamageByToughness, affects = Objects.Each(creatureYouControl)),
        static(Mechanic.CanAttackDespiteDefender, affects = Objects.Each(creatureYouControl)),
        activated(manaCost("{2}{W}{U}"), untapIt(target("creature")), targets = listOf(slot("creature", creature))),
    )

    // CR 603.7a, 603.7c: a delayed trigger lasting the turn, once for each creature that deals combat damage to a player (CR 603.2c);
    // CR 603.7d: its source is the planeswalker; CR 401.5: the rest to the bottom in a random order
    @Test
    fun dovinGrandArbiter() = card(
        name = "Rna13 Dovrin, High Adjudicator", cost = "{1}{W}{U}", type = "Legendary Planeswalker — Dovin", loyalty = "3",
        text = """
            [+1]: Until end of turn, whenever a creature you control deals combat damage to a player, put a loyalty counter on Rna13 Dovrin, High Adjudicator.
            [−1]: Create a 1/1 colorless Thopter artifact creature token with flying. You gain 1 life.
            [−7]: Look at the top ten cards of your library. Put three of them into your hand and the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        loyalty(1, doing(Effect.CreateDelayedTrigger(
            on(EventPattern.Damage(creatureYouControl, RecipientFilter(players = PlayerFilter.Any), combat = true)),
            arcanum.api.Instructions(steps = listOf(counters(Objects.Self, kind = CounterKind.Loyalty))),
            Duration.EndOfTurn, repeats = true))),
        loyalty(-1,
            create(creatureToken("Thopter", emptyList(), 1, 1, abilities = listOf(Keyword.Flying), types = listOf(CardType.Artifact, CardType.Creature))),
            gainLife(1)),
        loyalty(-7,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(10), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(arcanum.api.Choice.Objects(ObjectFilter.Any, n(3), n(3), from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
            move(Objects.Bound("kept"), Zone.Hand),
            Step.Do(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("kept")),
                arcanum.api.Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
    )

    // ---- Destroy

    // CR 701.8a (destroy); CR 115.1: one target of any of three card types
    @Test
    fun bedevil() = card(
        name = "Rna13 Maledict", cost = "{B}{B}{R}", type = "Instant",
        text = "Destroy target artifact, creature, or planeswalker.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")), targets = listOf(slot("permanent", or(artifact, creature, planeswalker)))),
    )

    // CR 701.8a; CR 608.2h: "that creature's controller" is its controller as it last existed on the battlefield
    @Test
    fun consignToThePit() = card(
        name = "Rna13 Consign to the Abyss", cost = "{5}{B}", type = "Sorcery",
        text = "Destroy target creature. Rna13 Consign to the Abyss deals 2 damage to that creature's controller.",
    ) parsesTo abilities(
        spell(
            destroy(target("creature")),
            damage(2, Recipients(players = Players.ControllerOf(target("creature")))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 700.2 (modal spells): each mode's own target
    @Test
    fun deface() = card(
        name = "Rna13 Scour the Ward", cost = "{R}", type = "Sorcery",
        text = """
            Choose one —
            • Destroy target artifact.
            • Destroy target creature with defender.
        """,
    ) parsesTo abilities(
        modal(
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
            mode(destroy(target("creature")), targets = listOf(slot("creature", and(creature, kw(Keyword.Defender.kind))))),
        ),
    )

    // CR 701.8a, 120.3: the target (any player's) is destroyed, then 1 damage to each flier opponents control
    @Test
    fun sagittarsVolley() = card(
        name = "Rna13 Sagittars' Barrage", cost = "{2}{G}", type = "Instant",
        text = "Destroy target creature with flying. Rna13 Sagittars' Barrage deals 1 damage to each creature with flying your opponents control.",
    ) parsesTo abilities(
        spell(
            destroy(target("creature")),
            damage(1, toObjects(Objects.Each(and(creature, kw(Keyword.Flying.kind), opponents)))),
            targets = listOf(slot("creature", and(creature, kw(Keyword.Flying.kind)))),
        ),
    )
}
