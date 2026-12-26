package arcanum.parser.sets.dom

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Dominaria chunk 13: blocking restrictions (CR 509.1b), flash permissions (CR 601.3b), copying a spell (CR 707.10),
 * cost reductions (CR 601.2f), counterspells (CR 701.6a), damage as though unblocked (CR 510.1c) and destroy (CR 701.8a).
 */
class DomChunk13EvasionCostsAndRemovalTest {
    private val historic = or(artifact, legendary, sub("Saga"))
    private fun less(n: Int) = CostChange.Less(ManaCost.parse("{$n}")!!, n(1))
    private fun selfCostChange(change: CostChange) = Mechanic.CostChange(ObjectFilter.Is(Objects.Self), change)
    private val ifYouControlAWizard = Condition.Exists(and(sub("Wizard"), you), atLeast = 1)
    private val spellSlot = slot("spell", spellFilter)

    // CR 509.1b: a blocking restriction on the creatures that may block it
    @Test
    fun steelLeafChampion() = card(
        name = "Ironbark Paladin",
        cost = "{G}{G}{G}",
        type = "Creature — Elf Knight",
        pt = "5/4",
        text = "This creature can't be blocked by creatures with power 2 or less.",
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(and(creature, power(Comparison.AtMost, 2)))),
    )

    // CR 509.1a: it can't be declared as a blocker
    @Test
    fun aesthirGlider() = card(
        name = "Brassfeather Glider",
        cost = "{3}",
        type = "Artifact Creature — Bird Construct",
        pt = "2/1",
        text = """
            Flying
            This creature can't block.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CantBlock(ObjectFilter.Any)),
    )

    // CR 601.3b, 700.6: historic spells may be cast any time an instant could
    @Test
    fun raffCapashenShipsMage() = card(
        name = "Ralda Vesk, Skyship Mage",
        cost = "{2}{W}{U}",
        type = "Legendary Creature — Human Wizard",
        pt = "3/3",
        text = """
            Flash
            Flying
            You may cast historic spells as though they had flash. (Artifacts, legendaries, and Sagas are historic.)
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Flying,
        Ability.Static(listOf(Mechanic.CastAsThoughFlash(and(historic, spellFilter))), affects = Affected.Players(Players.You)),
    )

    // CR 707.10, 707.10c: a copy of a spell you control, with new targets if you like; CR 613.4c: other Wizards get +1/+1
    @Test
    fun naruMehaMasterWizard() = card(
        name = "Oru Meka, Mirror Wizard",
        cost = "{2}{U}{U}",
        type = "Legendary Creature — Human Wizard",
        pt = "3/3",
        text = """
            Flash
            When Oru Meka enters, copy target instant or sorcery spell you control. You may choose new targets for the copy.
            Other Wizards you control get +1/+1.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf,
            doing(Effect.CopySpell(target("spell"), newTargets = true, controller = Players.You)),
            targets = listOf(slot("spell", and(or(instant, sorcery), spellFilter, you)))),
        static(pt(1, 1), affects = Objects.Each(and(another, sub("Wizard"), you))),
    )

    // CR 601.2f: {1} less while you control a Wizard; CR 115.1: an opponent's creature returns to its owner's hand
    @Test
    fun academyJourneymage() = card(
        name = "Academy Wayfarer",
        cost = "{4}{U}",
        type = "Creature — Human Wizard",
        pt = "3/2",
        text = """
            This spell costs {1} less to cast if you control a Wizard.
            When this creature enters, return target creature an opponent controls to its owner's hand.
        """,
    ) parsesTo abilities(
        static(selfCostChange(less(1)), condition = ifYouControlAWizard),
        triggered(entersSelf, move(target("creature"), Zone.Hand), targets = listOf(slot("creature", and(creature, opponents)))),
    )

    // CR 601.2f: both Aura spells and Equipment spells you cast
    @Test
    fun danithaCapashenParagon() = card(
        name = "Velia Corran, Paragon",
        cost = "{2}{W}",
        type = "Legendary Creature — Human Knight",
        pt = "2/2",
        text = """
            First strike, vigilance, lifelink
            Aura and Equipment spells you cast cost {1} less to cast.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        Keyword.Vigilance,
        Keyword.Lifelink,
        static(Mechanic.CostChange(and(or(sub("Aura"), equipment), spellFilter, you), less(1))),
    )

    // CR 601.2f: Goblin spells you cast; CR 613.1f: every Goblin you control has haste, this one included
    @Test
    fun goblinWarchief() = card(
        name = "Goblin Rallylord",
        cost = "{1}{R}{R}",
        type = "Creature — Goblin Warrior",
        pt = "2/2",
        text = """
            Goblin spells you cast cost {1} less to cast.
            Goblins you control have haste.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(sub("Goblin"), spellFilter, you), less(1))),
        static(has(Keyword.Haste), affects = Objects.Each(and(sub("Goblin"), you))),
    )

    // CR 601.2f, 700.6: historic spells you cast
    @Test
    fun jhoirasFamiliar() = card(
        name = "Artificer's Wingling",
        cost = "{4}",
        type = "Artifact Creature — Bird",
        pt = "2/2",
        text = """
            Flying
            Historic spells you cast cost {1} less to cast. (Artifacts, legendaries, and Sagas are historic.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CostChange(and(historic, spellFilter, you), less(1))),
    )

    // CR 601.2f: {2} less while you control a Wizard; CR 115.4: any target
    @Test
    fun wizardsLightning() = card(
        name = "Wizard's Thunderbolt",
        cost = "{2}{R}",
        type = "Instant",
        text = """
            This spell costs {2} less to cast if you control a Wizard.
            Wizard's Thunderbolt deals 3 damage to any target.
        """,
    ) parsesTo abilities(
        static(selfCostChange(less(2)), condition = ifYouControlAWizard),
        spell(damage(3, toAny), targets = listOf(anyTarget)),
    )

    // CR 601.2f, 701.6a: any spell
    @Test
    fun wizardsRetort() = card(
        name = "Wizard's Rebuttal",
        cost = "{1}{U}{U}",
        type = "Instant",
        text = """
            This spell costs {1} less to cast if you control a Wizard.
            Counter target spell.
        """,
    ) parsesTo abilities(
        static(selfCostChange(less(1)), condition = ifYouControlAWizard),
        spell(doing(Effect.Counter(target("spell"))), targets = listOf(spellSlot)),
    )

    // CR 701.6a; CR 701.26b: "up to three lands" are chosen as it resolves, not targeted
    @Test
    fun unwind() = card(
        name = "Rewound Moment",
        cost = "{2}{U}",
        type = "Instant",
        text = "Counter target noncreature spell. Untap up to three lands.",
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))),
            Step.Choose(Choice.Objects(land, n(0), n(3)), bind = "untapped", chooser = Players.You),
            untapIt(Objects.Bound("untapped")),
            targets = listOf(slot("spell", and(noncreatureSpell, spellFilter)))),
    )

    // CR 510.1c: its controller may have it assign all its combat damage to what it attacks (audit: the engine offers the
    // choice, see DomChunk13EvasionCostsAndRemovalScenariosTest)
    @Test
    fun thornElemental() = card(
        name = "Briarback Elemental",
        cost = "{5}{G}{G}",
        type = "Creature — Elemental",
        pt = "7/7",
        text = "You may have this creature assign its combat damage as though it weren't blocked.",
    ) parsesTo abilities(
        static(Mechanic.AssignsDamageAsThoughUnblocked),
    )

    // CR 701.8a; CR 305.4: putting a land onto the battlefield isn't playing it
    @Test
    fun brokenBond() = card(
        name = "Sundered Pact",
        cost = "{1}{G}",
        type = "Sorcery",
        text = "Destroy target artifact or enchantment. You may put a land card from your hand onto the battlefield.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")),
            Step.Choose(Choice.Objects(and(land, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield),
            targets = listOf(slot("permanent", or(artifact, enchantment)))),
    )

    // CR 701.8a, 205.4a: a legendary creature isn't a legal target
    @Test
    fun castDown() = card(
        name = "Thrown Down",
        cost = "{1}{B}",
        type = "Instant",
        text = "Destroy target nonlegendary creature.",
    ) parsesTo abilities(
        spell(destroy(target("creature")), targets = listOf(slot("creature", and(not(legendary), creature)))),
    )

    // CR 701.8a, 509.1a: two target slots, the second up to two creatures
    @Test
    fun seismicShift() = card(
        name = "Tectonic Lurch",
        cost = "{3}{R}",
        type = "Sorcery",
        text = "Destroy target land. Up to two target creatures can't block this turn.",
    ) parsesTo abilities(
        spell(destroy(target("land")),
            untilEndOfTurn(target("creatures"), Mechanic.CantBlock(ObjectFilter.Any)),
            targets = listOf(slot("land", land), slot("creatures", creature, min = 0, max = 2))),
    )
}
