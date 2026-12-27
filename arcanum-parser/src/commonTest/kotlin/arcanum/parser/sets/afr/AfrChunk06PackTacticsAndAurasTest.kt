package arcanum.parser.sets.afr

import arcanum.api.AttackTarget
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

class AfrChunk06PackTacticsAndAurasTest {
    private fun doubled(objects: Objects) = untilEndOfTurn(objects, Mechanic.ModifyPowerToughness(power(objects), toughness(objects), multiplied = true))

    // CR 700.2 (modes; mode names are flavor words), 701.10b (doubling is +X/+X, X as it resolves)
    @Test
    fun pickYourBlade() = card(
        name = "Pick Your Blade",
        cost = "{2}{G}",
        type = "Instant",
        text = """
            Choose one —
            • Two-Weapon Fighting — Double target creature's power and toughness until end of turn.
            • Archery — This spell deals 5 damage to target creature with flying.
        """,
    ) parsesTo abilities(
        modal(
            mode(doubled(target("creature")), targets = listOf(slot("creature", creature))),
            mode(damage(5, toObjects(target("creature"))), targets = listOf(slot("creature", and(creature, kw(Keyword.Flying.kind))))),
        ),
    )

    // CR 603.4 (pack tactics is an intervening if, the total power as attackers were declared, CR 508.1k); CR 701.10b
    @Test
    fun vargTulFangOfThePack() = card(
        name = "Varg Tul, Fang of the Pack",
        cost = "{R}{G}",
        type = "Legendary Creature — Gnoll",
        pt = "2/2",
        text = """
            Pack tactics — Whenever Varg Tul attacks, if you attacked with creatures with total power 6 or greater this combat, attacking creatures get +1/+0 until end of turn.
            {2}{R}{G}: Double Varg Tul's power and toughness until end of turn.
        """,
    ) parsesTo abilities(
        packTactics(pump(Objects.Each(and(attacking, creature)), 1, 0)),
        activated(cost(mana("{2}{R}{G}")), doubled(Objects.Self)),
    )

    // CR 205.1a (a Treasure artifact: its card types and subtypes replaced, no longer a creature), 613.1d, 613.1f (it loses its other
    // abilities and has the quoted one), 303.4
    @Test
    fun lesserConfinement() = card(
        name = "Lesser Confinement",
        cost = "{2}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant nonland permanent
            Enchanted permanent is a Treasure artifact with "{T}, Sacrifice this artifact: Add one mana of any color," and it loses all other abilities. (If it was a creature, it's no longer a creature.)
        """,
    ) parsesTo abilities(
        enchant(and(nonland, permanentFilter)),
        static(
            Mechanic.SetTypes(add = listOf(CardType.Artifact), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Treasure"))), replaceTypes = true,
                replaceSubtypes = true),
            Mechanic.LoseAbilities(),
            has(activated(cost(tap, sacrificeSelf), doing(Effect.AddMana(ManaProduction(anyOneColor(1)), Players.You)))),
            affects = enchanted,
        ),
    )

    // CR 611.3a ("instead as long as": the -5/-5 while you've completed a dungeon, the -2/-2 otherwise), 309.7, 701.49
    @Test
    fun sheerPlunge() = card(
        name = "Sheer Plunge",
        cost = "{2}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, venture into the dungeon. (Enter the first room or advance to the next room.)
            Enchanted creature gets -2/-2. It gets -5/-5 instead as long as you've completed a dungeon.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, venture),
        static(pt(-2, -2), affects = enchanted, condition = Condition.Not(completedADungeon)),
        static(pt(-5, -5), affects = enchanted, condition = completedADungeon),
    )

    // CR 603.4 (intervening if on the enchanted creature; "it" is that creature), 613.1f, 502.3
    @Test
    fun beamOfRime() = card(
        name = "Beam of Rime",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Flash
            Enchant creature
            When this Aura enters, if enchanted creature is red, tap it.
            As long as enchanted creature is red, it loses all abilities.
            Enchanted creature doesn't untap during its controller's untap step.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchant(creature),
        triggered(entersSelf, tapIt(enchanted), interveningIf = Condition.ObjectMatches(enchanted, ObjectFilter.OfColor(Color.Red))),
        static(Mechanic.LoseAbilities(), affects = enchanted, condition = Condition.ObjectMatches(enchanted, ObjectFilter.OfColor(Color.Red))),
        static(Mechanic.DoesntUntap, affects = enchanted),
    )

    // CR 502.3
    @Test
    fun spellboundSlumber() = card(
        name = "Spellbound Slumber",
        cost = "{1}{U}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, tap enchanted creature.
            Enchanted creature doesn't untap during its controller's untap step.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, tapIt(enchanted)),
        static(Mechanic.DoesntUntap, affects = enchanted),
    )

    // CR 701.49a, 605.1a (the granted mana ability)
    @Test
    fun seekTheTrail() = card(
        name = "Seek the Trail",
        cost = "{2}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant land
            When this Aura enters, venture into the dungeon. (Enter the first room or advance to the next room.)
            Enchanted land has "{T}: Add {G}{G}."
        """,
    ) parsesTo abilities(
        enchant(land),
        triggered(entersSelf, venture),
        static(has(activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{G}{G}")!!)), Players.You)))),
            affects = enchanted),
    )

    // CR 702.9a, 510.3a (the granted trigger is the creature's), 701.49a
    @Test
    fun soarCharm() = card(
        name = "Soar Charm",
        cost = "{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature has flying and "Whenever this creature deals combat damage to a player, venture into the dungeon." (Enter the first room or advance to the next room.)
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(has(Keyword.Flying, triggered(combatDamageToAPlayer, venture)), affects = enchanted),
    )

    // CR 701.17a (that player mills), 603.2 ("that player" is the player dealt damage), 508.1, 509.1b
    @Test
    fun brindleOfSaltmarshGate() = card(
        name = "Brindle of Saltmarsh Gate",
        cost = "{U}{B}",
        type = "Legendary Creature — Human Elf Rogue",
        pt = "1/3",
        text = """
            Whenever Brindle deals combat damage to a player, that player loses 1 life and mills a card, then you gain 1 life and scry 1.
            Whenever you attack, you may pay {2}. If you do, target creature can't be blocked this turn.
        """,
    ) parsesTo abilities(
        triggered(combatDamageToAPlayer, loseLife(1, Players.EventPlayer), mill(1, Players.EventPlayer), gainLife(1), scry(1)),
        triggered(youAttack,
            Step.Pay(cost = cost(mana("{2}")), payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(untilEndOfTurn(target("creature"), Mechanic.CantBeBlocked))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 701.9a, 701.17a, 119.3
    @Test
    fun fiendlordsGrasp() = card(
        name = "Fiendlord's Grasp",
        cost = "{2}{B}",
        type = "Sorcery",
        text = "Target opponent discards two cards, mills two cards, and loses 2 life. (To mill a card, a player puts the top card of their library into their graveyard.)",
    ) parsesTo abilities(
        spell(discard(2, Players.Target("opponent")), mill(2, Players.Target("opponent")), loseLife(2, Players.Target("opponent")),
            targets = listOf(targetOpponent)),
    )

    // CR 603.4, 508.4 (the token is attacking but was never declared)
    @Test
    fun warhootGoblin() = card(
        name = "Warhoot Goblin",
        cost = "{1}{R}",
        type = "Creature — Goblin",
        pt = "2/2",
        text = """
            {1}{R}: Goblins you control get +1/+0 and gain haste until end of turn.
            Pack tactics — Whenever this creature attacks, if you attacked with creatures with total power 6 or greater this combat, create a 1/1 red Goblin creature token that's tapped and attacking.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}{R}")), pump(Objects.Each(and(sub("Goblin"), you)), 1, 0, Mechanic.GainAbilities(listOf(Keyword.Haste)))),
        packTactics(doing(Effect.CreateToken(creatureToken("Goblin", listOf(Color.Red), 1, 1), n(1), Players.You, tapped = true,
            attacking = AttackTarget.Chosen))),
    )

    // CR 603.4, 122.1a
    @Test
    fun gnollStalker() = card(
        name = "Gnoll Stalker",
        cost = "{1}{G}",
        type = "Creature — Gnoll",
        pt = "2/2",
        text = "Pack tactics — Whenever this creature attacks, if you attacked with creatures with total power 6 or greater this combat, put a +1/+1 counter on this creature.",
    ) parsesTo abilities(
        packTactics(counters(Objects.Self)),
    )

    // CR 603.4, 702.7a
    @Test
    fun hobgoblinSergeant() = card(
        name = "Hobgoblin Sergeant",
        cost = "{1}{R}",
        type = "Creature — Goblin Barbarian",
        pt = "3/1",
        text = "Pack tactics — Whenever this creature attacks, if you attacked with creatures with total power 6 or greater this combat, this creature gains first strike until end of turn.",
    ) parsesTo abilities(
        packTactics(gains(Objects.Self, Keyword.FirstStrike)),
    )

    // CR 603.4, 701.49a
    @Test
    fun boldWayfarer() = card(
        name = "Bold Wayfarer",
        cost = "{1}{G}",
        type = "Creature — Orc Ranger",
        pt = "2/3",
        text = """
            Reach
            Pack tactics — Whenever this creature attacks, if you attacked with creatures with total power 6 or greater this combat, venture into the dungeon. (Enter the first room or advance to the next room.)
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        packTactics(venture),
    )

    // CR 603.4, 508.4 (put onto the battlefield attacking)
    @Test
    fun lackeyOfTheGreat() = card(
        name = "Lackey of the Great",
        cost = "{R}",
        type = "Creature — Kobold",
        pt = "0/1",
        text = """
            Menace
            Pack tactics — Whenever this creature attacks, if you attacked with creatures with total power 6 or greater this combat, you may put a Dragon creature card from your hand onto the battlefield tapped and attacking.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        packTactics(
            Step.Choose(Choice.Objects(and(sub("Dragon"), creature, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)),
                bind = "chosen", chooser = Players.You),
            doing(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Battlefield, tapped = true, attacking = AttackTarget.Chosen))),
        ),
    )

    // CR 603.4, 603.12 (reflexive trigger), 608.2h (the sacrificed creature's power as it last existed)
    @Test
    fun lionClanHunter() = card(
        name = "Lion-Clan Hunter",
        cost = "{3}{R}{R}",
        type = "Creature — Human Barbarian",
        pt = "4/4",
        text = """
            Trample
            Pack tactics — Whenever this creature attacks, if you attacked with creatures with total power 6 or greater this combat, you may sacrifice another creature. When you do, this creature deals damage equal to the sacrificed creature's power to target creature.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        packTactics(
            Step.Pay(cost(sacrificeA(and(another, creature), preBind = "sacrificed")), payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(reflexive(damage(power(Objects.Bound("sacrificed")), toObjects(target("creature"))),
                targets = listOf(slot("creature", creature))))),
        ),
    )

    // CR 603.4; 613.4b (base power and toughness), 205.1a ("is a Werewolf" replaces its creature types)
    @Test
    fun werewolfPackAlpha() = card(
        name = "Werewolf Pack Alpha",
        cost = "{G}{G}",
        type = "Creature — Human Werewolf",
        pt = "3/3",
        text = """
            Pack tactics — Whenever this creature attacks, if you attacked with creatures with total power 6 or greater this combat, draw a card.
            {3}{G}: Until end of turn, this creature has base power and toughness 5/3, gains trample, and is a Werewolf.
        """,
    ) parsesTo abilities(
        packTactics(draw(1)),
        activated(cost(mana("{3}{G}")), untilEndOfTurn(Objects.Self, Mechanic.SetPowerToughness(n(5), n(3)),
            Mechanic.GainAbilities(listOf(Keyword.Trample)), Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Werewolf"))),
                replaceSubtypes = true))),
    )
}
