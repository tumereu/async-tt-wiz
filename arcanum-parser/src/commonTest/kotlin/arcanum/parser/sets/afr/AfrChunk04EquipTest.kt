package arcanum.parser.sets.afr

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TokenSpec
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * AFR chunk 04: Equipment. The test cards are invented: new names, the real cards' exact oracle text with the new names. Equip is
 * the keyword (CR 702.6a: "Attach to target creature you control. Activate only as a sorcery." comes with it).
 */
class AfrChunk04EquipTest {

    private val equipped = Objects.AttachedTo(Objects.Self)
    private fun equip(cost: String) = Keyword.Equip(manaCost(cost))
    private fun equipment(vararg mechanics: Mechanic) = static(*mechanics, affects = equipped)
    private fun ward(cost: String) = Keyword.Ward(manaCost(cost))
    private val equippedAttacks = on(EventPattern.Attack(ObjectFilter.Is(equipped)))
    private val attachToTarget = Step.Do(Effect.Attach(Objects.Self, Recipients(objects = target("creature"))))
    private val entersAttach = triggered(entersSelf, attachToTarget, targets = listOf(slot("creature", creatureYouControl)))
    private val handSize = Value.HandSize(Players.You)

    // CR 702.6a, 301.5
    @Test
    fun blessedCudgel() = card(
        name = "Blessed Cudgel",
        cost = "{1}{W}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+2.
            Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        equipment(pt(2, 2)),
        equip("{3}"),
    )

    // CR 702.10 (haste), 613.1f
    @Test
    fun sprintersSandals() = card(
        name = "Sprinter's Sandals",
        cost = "{R}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+0 and has haste.
            Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        equipment(pt(1, 0), has(Keyword.Haste)),
        equip("{1}"),
    )

    // CR 508.1m, 701.49a (venture)
    @Test
    fun spelunkersLantern() = card(
        name = "Spelunker's Lantern",
        cost = "{1}{W}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+1.
            Whenever equipped creature attacks, venture into the dungeon. (Enter the first room or advance to the next room.)
            Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        equipment(pt(1, 1)),
        triggered(equippedAttacks, venture),
        equip("{3}"),
    )

    // CR 702.8a (flash), 701.3a (attach)
    @Test
    fun fencersQuickblade() = card(
        name = "Fencer's Quickblade",
        cost = "{R}",
        type = "Artifact — Equipment",
        text = """
            Flash
            When this Equipment enters, attach it to target creature you control.
            Equipped creature gets +2/+0.
            Equip {4} ({4}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        entersAttach,
        equipment(pt(2, 0)),
        equip("{4}"),
    )

    @Test
    fun hewingGreatblade() = card(
        name = "Hewing Greatblade",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +4/+0.
            Equip {5} ({5}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        equipment(pt(4, 0)),
        equip("{5}"),
    )

    // CR 702.21a (ward), 602.5b ("Activate only once each turn" after the equip cost)
    @Test
    fun tannedJerkin() = card(
        name = "Tanned Jerkin",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +0/+1 and has ward {1}. (Whenever equipped creature becomes the target of a spell or ability an opponent controls, counter it unless that player pays {1}.)
            Equip {0}. Activate only once each turn.
        """,
    ) parsesTo abilities(
        equipment(pt(0, 1), has(ward("{1}"))),
        Keyword.Equip(manaCost("{0}"), perTurn = 1),
    )

    @Test
    fun templarsBuckler() = card(
        name = "Templar's Buckler",
        cost = "{1}{W}",
        type = "Artifact — Equipment",
        text = """
            Flash
            When this Equipment enters, attach it to target creature you control.
            Equipped creature gets +0/+2.
            Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        entersAttach,
        equipment(pt(0, 2)),
        equip("{3}"),
    )

    // CR 702.17 (reach)
    @Test
    fun wardensRecurve() = card(
        name = "Warden's Recurve",
        cost = "{1}{G}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+1 and has reach.
            Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        equipment(pt(2, 1), has(Keyword.Reach)),
        equip("{3}"),
    )

    // CR 506.2 (defending player), 506.5 (attacks alone); "it" is the attacking creature (CR 608.2c)
    @Test
    fun gravetendersCharm() = card(
        name = "Gravetender's Charm",
        cost = "{B}",
        type = "Artifact — Equipment",
        text = """
            Whenever equipped creature attacks, it gains deathtouch until end of turn.
            Whenever equipped creature attacks alone, defending player loses 2 life and you gain 2 life.
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        triggered(equippedAttacks, gains(Objects.EventObject(EventRole.Object), Keyword.Deathtouch)),
        triggered(on(EventPattern.Attack(ObjectFilter.Is(equipped), alone = true)),
            loseLife(2, Players.DefendingPlayerOf(Objects.EventObject(EventRole.Object))), gainLife(2)),
        equip("{2}"),
    )

    // CR 113.10, 603.12 (a reflexive trigger only if the Equipment was sacrificed); "Backup Stiletto" in the granted ability is the
    // Equipment, "this creature" the creature that has it
    @Test
    fun backupStiletto() = card(
        name = "Backup Stiletto",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+0 and has "Whenever this creature attacks, you may sacrifice Backup Stiletto. When you do, this creature deals 1 damage to any target."
            Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        equipment(pt(1, 0), has(triggered(attacksSelf,
            Step.Pay(cost(CostPart.Sacrifice(CostObjects.These(Objects.Granter))), payer = Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), reflexive(damage(1, toAny), targets = listOf(anyTarget)))))),
        equip("{1}"),
    )

    // CR 509.1b, 611.3a: "its power" is the equipped creature's, checked as blockers are declared (audit: not the Equipment's)
    @Test
    fun burglarsPicks() = card(
        name = "Burglar's Picks",
        cost = "{1}{B}",
        type = "Artifact — Equipment",
        text = """
            When this Equipment enters, create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
            Equipped creature can't be blocked as long as its power is 3 or less.
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        triggered(entersSelf, createTreasure()),
        static(Mechanic.CantBeBlocked, affects = equipped, condition = Condition.ObjectMatches(equipped, power(Comparison.AtMost, 3))),
        equip("{2}"),
    )

    // CR 702.2 (deathtouch), 104.3a (a player who loses the game); the gained trigger is the Equipment's, "that player" the damaged one
    @Test
    fun snickerSnackBlade() = card(
        name = "Snicker-Snack Blade",
        cost = "{B}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+0 and has deathtouch.
            {5}{B}{B}{B}: Until end of turn, this Equipment gains "Whenever equipped creature deals combat damage to a player, that player loses the game."
            Equip {B}{B}
        """,
    ) parsesTo abilities(
        equipment(pt(2, 0), has(Keyword.Deathtouch)),
        activated(cost(mana("{5}{B}{B}{B}")), gains(Objects.Self,
            triggered(on(EventPattern.Damage(ObjectFilter.Is(equipped), RecipientFilter(players = PlayerFilter.Any), combat = true)),
                doing(Effect.LoseGame(Players.EventPlayer))))),
        equip("{B}{B}"),
    )

    // CR 205.1b: a "[creature type] artifact creature" keeps its other subtypes, so "it isn't an Equipment" takes that one away (CR
    // 205.1a); the choice is made as it resolves (CR 608.2d), and the change lasts indefinitely (CR 611.2a)
    @Test
    fun waltzingSaber() = card(
        name = "Waltzing Saber",
        cost = "{1}{W}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+1.
            When equipped creature dies, you may have this Equipment become a 2/1 Construct artifact creature with flying and ward {1}. If you do, it isn't an Equipment.
            Equip {1}
        """,
    ) parsesTo abilities(
        equipment(pt(2, 1)),
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(equipped), from = Zone.Battlefield, to = Zone.Graveyard)),
            Step.May(listOf(doing(Effect.ApplyMechanics(listOf(
                Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Construct"))),
                    replaceSubtypes = true, removeSubtypes = listOf(SubtypeRef.Literal(Subtype("Equipment")))),
                Mechanic.SetPowerToughness(n(2), n(1)),
                has(Keyword.Flying, ward("{1}"))),
                arcanum.api.Affected.Objects(Objects.Self), Duration.Indefinitely))), Players.You)),
        equip("{1}"),
    )

    // CR 706.3a (the results table), 701.3a: the Equipment is attached to the token made by the same result
    @Test
    fun goblinSpikeflail() = card(
        name = "Goblin Spikeflail",
        cost = "{1}{R}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+0 and has trample.
            Equip {1}{R}
            When this Equipment enters, roll a d20.
            1—9 | Create a 1/1 red Goblin creature token.
            10—20 | Create a 1/1 red Goblin creature token, then attach this Equipment to it.
        """,
    ) parsesTo abilities(
        equipment(pt(1, 0), has(Keyword.Trample)),
        equip("{1}{R}"),
        triggered(entersSelf, roll,
            results(1, 9, create(creatureToken("Goblin", listOf(Color.Red), 1, 1))),
            results(10, 20, create(creatureToken("Goblin", listOf(Color.Red), 1, 1), bind = "token"),
                doing(Effect.Attach(Objects.Self, Recipients(objects = Objects.Bound("token")))))),
    )

    // CR 608.2d: one creature, the equipped one or one you control named Vecna, chosen as it resolves (no target); X is counted then
    // (CR 608.2h). CR 601.2f, 602.2b: the life paid is counted as the equip cost is determined
    @Test
    fun graspOfTheLich() = card(
        name = "Grasp of the Lich",
        cost = "{3}",
        type = "Legendary Artifact — Equipment",
        text = """
            At the beginning of combat on your turn, equipped creature or a creature you control named Vecna gets +X/+X until end of turn, where X is the number of cards in your hand.
            Equip—Pay 1 life for each card in your hand.
            Equip {2}
        """,
    ) parsesTo abilities(
        triggered(beginningOfCombatOnYourTurn,
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1),
                from = Objects.Union(listOf(equipped, Objects.Each(and(creature, you, ObjectFilter.Named("Vecna")))))), bind = "chosen",
                chooser = Players.You),
            untilEndOfTurn(Objects.Bound("chosen"), Mechanic.ModifyPowerToughness(count(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))),
                count(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))))),
        Keyword.Equip(cost(CostPart.PayLife(handSize))),
        equip("{2}"),
    )

    // CR 601.2f: the equip cost is reduced by {1} for each other Equipment you control
    @Test
    fun scaleHauberk() = card(
        name = "Scale Hauberk",
        cost = "{2}{W}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +3/+3 and has ward {1}. (Whenever equipped creature becomes the target of a spell or ability an opponent controls, counter it unless that player pays {1}.)
            Equip {3}. This ability costs {1} less to activate for each other Equipment you control. ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        equipment(pt(3, 3), has(ward("{1}"))),
        Keyword.Equip(manaCost("{3}"), costChange = CostChange.Less(ManaCost.parse("{1}")!!, count(and(another, equipment, you)))),
    )

    // CR 207.2c (Invoke Duplicity is a flavor word), 707.2 (the token copies the creature), 701.21a (only if you control the Equipment)
    @Test
    fun mimicsAmulet() = card(
        name = "Mimic's Amulet",
        cost = "{U}",
        type = "Artifact — Equipment",
        text = """
            Invoke Duplicity — Equipped creature gets +1/+1 and has "Whenever this creature deals combat damage to a player, you may sacrifice Mimic's Amulet. If you do, create a token that's a copy of this creature."
            Equip {2}
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(pt(1, 1), has(triggered(combatDamageToAPlayer,
            Step.Pay(cost(CostPart.Sacrifice(CostObjects.These(Objects.Granter))), payer = Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), create(TokenSpec.CopyOf(Objects.Self)))))),
            affects = arcanum.api.Affected.Objects(equipped), abilityWord = "Invoke Duplicity"),
        equip("{2}"),
    )
}
