package arcanum.parser.sets.avr

import arcanum.api.Ability
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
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
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AVR chunk 10: restrictions on blocking, sacrifices and costs, counterspells, creature tokens and damage. */
class AvrChunk10BlocksTokensAndDamageTest {
    private val lessPower: ObjectFilter = and(creature, ObjectFilter.Power(Comparison.Less, power(Objects.Self)))
    private val playerOrPlaneswalker = TargetSlot("player or planeswalker",
        TargetKind.Either(ObjectFilter.Type(arcanum.api.CardType.Planeswalker), PlayerFilter.Any), min = n(1), max = n(1))
    private val toPlayerOrPlaneswalker = Recipients(target = "player or planeswalker")

    // CR 509.1b
    @Test
    fun boltSlipSeeker() = card(
        name = "Bolt-Slip Seeker",
        cost = "{1}{U}{U}",
        type = "Creature — Spirit",
        pt = "3/1",
        text = "This creature can't be blocked.",
    ) parsesTo abilities(static(Mechanic.CantBeBlocked))

    // CR 509.1b
    @Test
    fun ashbrakeWolf() = card(
        name = "Ashbrake Wolf",
        cost = "{1}{G}",
        type = "Creature — Wolf",
        pt = "2/1",
        text = "Creatures with power less than this creature's power can't block it.",
    ) parsesTo abilities(static(Mechanic.CantBeBlockedBy(lessPower)))

    // CR 701.21a, 101.2
    @Test
    fun ysoldeHostOfEgrets() = card(
        name = "Ysolde, Host of Egrets",
        cost = "{2}{G}{W}{W}",
        type = "Legendary Creature — Angel",
        pt = "5/5",
        text = """
            Flying, hexproof
            Spells and abilities your opponents control can't cause you to sacrifice permanents.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Hexproof,
        static(Mechanic.CantBeSacrificedBy(PlayerFilter.Opponent), affects = Objects.Each(and(permanentFilter, you))),
    )

    // CR 509.1b
    @Test
    fun canopyPassage() = card(
        name = "Canopy Passage",
        cost = "{1}{G}",
        type = "Enchantment",
        text = "Creatures with flying can't block creatures you control.",
    ) parsesTo abilities(
        static(Mechanic.CantBlock(creatureYouControl), affects = Objects.Each(and(creature, kw(Keyword.Flying)))),
    )

    // CR 509.1b, 603.6a
    @Test
    fun championOfAmbermoor() = card(
        name = "Champion of Ambermoor",
        cost = "{1}{G}{G}",
        type = "Creature — Human Warrior",
        pt = "1/1",
        text = """
            Creatures with power less than this creature's power can't block creatures you control.
            Whenever another creature you control enters, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBlock(creatureYouControl), affects = Objects.Each(lessPower)),
        triggered(enters(and(another, creature, you)), counters(Objects.Self)),
    )

    // CR 509.1b
    @Test
    fun harriedGhoul() = card(
        name = "Harried Ghoul",
        cost = "{B}",
        type = "Creature — Zombie",
        pt = "1/2",
        text = "This creature can't block Humans.",
    ) parsesTo abilities(static(Mechanic.CantBlock(sub("Human"))))

    // CR 601.2f: every player's spells
    @Test
    fun mysticFracas() = card(
        name = "Mystic Fracas",
        cost = "{4}{U}",
        type = "Enchantment",
        text = "Instant and sorcery spells cost {2} less to cast.",
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(or(instant, sorcery), spellFilter), CostChange.Less(ManaCost.parse("{2}")!!, n(1)))),
    )

    // CR 701.6a, 608.2c
    @Test
    fun phantomSnatch() = card(
        name = "Phantom Snatch",
        cost = "{2}{U}{U}",
        type = "Instant",
        text = "Counter target creature spell. Create a 1/1 blue Spirit creature token with flying.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Counter(target("spell"))),
            create(creatureToken("Spirit", listOf(Color.Blue), 1, 1, listOf(Keyword.Flying))),
            targets = listOf(slot("spell", and(creature, spellFilter))),
        ),
    )

    // CR 603.4
    @Test
    fun infernalAscent() = card(
        name = "Infernal Ascent",
        cost = "{3}{B}{B}",
        type = "Enchantment",
        text = "At the beginning of your end step, if you control exactly one creature, create a 5/5 black Demon creature token with flying.",
    ) parsesTo abilities(
        triggered(
            yourEndStep,
            create(creatureToken("Demon", listOf(Color.Black), 5, 5, listOf(Keyword.Flying))),
            interveningIf = Condition.Compare(count(creatureYouControl), Comparison.Equal, n(1)),
        ),
    )

    // CR 603.7c
    @Test
    fun roofersUprising() = card(
        name = "Roofers' Uprising",
        cost = "{2}{R}",
        type = "Sorcery",
        text = "Create three 1/1 red Human creature tokens with haste. Sacrifice those tokens at the beginning of the next end step.",
    ) parsesTo abilities(
        spell(
            create(creatureToken("Human", listOf(Color.Red), 1, 1, listOf(Keyword.Haste)), n(3), bind = "tokens"),
            delayed(nextEndStep, doing(Effect.Sacrifice(Objects.Bound("tokens"), by = Players.You))),
        ),
    )

    // CR 601.2d, 603.3d
    @Test
    fun packOfFiends() = card(
        name = "Pack of Fiends",
        cost = "{5}{R}",
        type = "Creature — Devil",
        pt = "3/3",
        text = "When this creature dies, it deals 3 damage divided as you choose among one, two, or three targets.",
    ) parsesTo abilities(
        triggered(diesSelf, damage(Value.DividedShare, toAny), targets = listOf(TargetSlot("any", anyTarget.what, min = n(1), max = n(3), divided = n(3)))),
    )

    // CR 205.3m: "Humans" are permanents with that type
    @Test
    fun alderGrumblers() = card(
        name = "Alder Grumblers",
        cost = "{2}{R}",
        type = "Creature — Human Warrior",
        pt = "3/1",
        text = "When this creature enters, it deals damage to target player or planeswalker equal to the number of Humans you control.",
    ) parsesTo abilities(
        triggered(entersSelf, damage(count(and(sub("Human"), you)), toPlayerOrPlaneswalker), targets = listOf(playerOrPlaneswalker)),
    )

    // CR 602.1a
    @Test
    fun searingImp() = card(
        name = "Searing Imp",
        cost = "{1}{R}",
        type = "Creature — Devil",
        pt = "1/1",
        text = "{2}{R}: This creature deals 1 damage to target player or planeswalker.",
    ) parsesTo abilities(
        activated(manaCost("{2}{R}"), damage(1, toPlayerOrPlaneswalker), targets = listOf(playerOrPlaneswalker)),
    )

    // CR 509.3d: once for each creature that blocks it
    @Test
    fun copsewoodSentry() = card(
        name = "Copsewood Sentry",
        cost = "{R}",
        type = "Creature — Human Warrior",
        pt = "1/1",
        text = "Whenever this creature becomes blocked by a creature, this creature deals 1 damage to that creature.",
    ) parsesTo abilities(
        triggered(
            on(EventPattern.BecomesBlocked(ObjectFilter.Is(Objects.Self), creature, perBlocker = true)),
            damage(1, toObjects(Objects.EventObject(EventRole.OtherCombatant))),
        ),
    )

    // CR 700.2a
    @Test
    fun skybolt() = card(
        name = "Skybolt",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            Choose one —
            • Skybolt deals 3 damage to target player or planeswalker.
            • Skybolt deals 4 damage to target creature with flying.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(damage(3, toPlayerOrPlaneswalker), targets = listOf(playerOrPlaneswalker)),
            mode(damage(4, toObjects(target("creature"))), targets = listOf(slot("creature", and(creature, kw(Keyword.Flying))))),
        ))),
    )

    // CR 118.12, 101.4: each opponent is asked in turn until one has it done; saying so is what "does" means, whatever then becomes of the damage
    @Test
    fun vexatiousImp() = card(
        name = "Vexatious Imp",
        cost = "{R}",
        type = "Creature — Devil",
        pt = "4/3",
        text = "When this creature enters, any opponent may have it deal 4 damage to them. If a player does, sacrifice this creature.",
    ) parsesTo abilities(
        triggered(
            entersSelf,
            Step.Pay(
                steps = listOf(damage(4, Recipients(players = Players.Bound("payer")))),
                payer = Players.Each(PlayerFilter.Opponent),
                bind = "had",
                payerBind = "payer",
            ),
            ifThen(Condition.Did("had"), sacrificeIt),
        ),
    )

    // CR 603.6a
    @Test
    fun watchmansJustice() = card(
        name = "Watchman's Justice",
        cost = "{3}{R}",
        type = "Enchantment",
        text = "Whenever a Human you control enters, this enchantment deals 1 damage to any target.",
    ) parsesTo abilities(
        triggered(enters(and(sub("Human"), you)), damage(1, toAny), targets = listOf(anyTarget)),
    )
}
