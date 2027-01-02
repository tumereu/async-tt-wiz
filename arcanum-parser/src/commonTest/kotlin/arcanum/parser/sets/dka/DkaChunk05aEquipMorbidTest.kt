package arcanum.parser.sets.dka

import arcanum.api.Affected
import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DKA chunk 05a: Equipment (CR 301.5) and morbid (an ability word, CR 207.2c: "a creature died this turn", CR 700.4). */
class DkaChunk05aEquipMorbidTest {
    private val human = sub("Human")
    private val creatureDied: Condition =
        Condition.HappenedThisTurn(EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard), atLeast = 1, measure = Measure.Events)

    // ---- Equipment

    // CR 701.3d, 608.2c: this Equipment is unattached and "it", this Equipment too and not the creature that dealt the damage, transforms;
    // CR 104.3: any player losing, its controller's opponent or not
    @Test
    fun malgrath() = cardFaces(Layout.Transform,
        card(
            name = "Malgrath, the Fettered Edge",
            cost = "{7}",
            type = "Legendary Artifact — Equipment",
            text = """
                Equipped creature gets +1/+0.
                When equipped creature deals combat damage to a player, unattach Malgrath, then transform it.
                Equip {1}
            """,
        ) to abilities(
            static(pt(1, 0), affects = equipped),
            triggered(on(EventPattern.Damage(ObjectFilter.Is(equipped), RecipientFilter(players = PlayerFilter.Any), combat = true)),
                doing(Effect.Unattach(Objects.Self)), transformSelf),
            equip("{1}"),
        ),
        card(
            name = "Malgrath Unchained",
            cost = null,
            type = "Legendary Creature — Demon",
            pt = "13/13",
            colorIndicator = "B",
            text = """
                Flying, intimidate, trample (A creature with intimidate can't be blocked except by artifact creatures and/or creatures that share a color with it.)
                Whenever a player loses the game, put thirteen +1/+1 counters on Malgrath Unchained.
            """,
        ) to abilities(
            Keyword.Flying,
            Keyword.Intimidate,
            Keyword.Trample,
            triggered(on(EventPattern.LoseGame(PlayerFilter.Any)), counters(Objects.Self, 13)),
        ),
    )

    // CR 104.3, 102.2: only an opponent's loss
    @Test
    fun mournersTally() = card(
        name = "Mourner's Tally",
        cost = "{1}{B}",
        type = "Enchantment",
        text = "Whenever an opponent loses the game, draw a card.",
    ) parsesTo abilities(
        triggered(on(EventPattern.LoseGame(PlayerFilter.Opponent)), draw(1)),
    )

    // CR 603.4, 603.10a: whether it was a Human is judged by the creature as it last was on the battlefield
    @Test
    fun pilgrimsTorc() = card(
        name = "Pilgrim's Torc",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+0 and has vigilance.
            Whenever equipped creature dies, if it was a Human, create a 1/1 white Spirit creature token with flying.
            Equip {2}
        """,
    ) parsesTo abilities(
        static(pt(1, 0), has(Keyword.Vigilance), affects = equipped),
        triggered(dies(ObjectFilter.Is(equipped)), create(creatureToken("Spirit", listOf(Color.White), 1, 1, listOf(Keyword.Flying))),
            interveningIf = Condition.ObjectMatches(Objects.EventObject(EventRole.Before), human)),
        equip("{2}"),
    )

    // CR 702.13a
    @Test
    fun hangmansCowl() = card(
        name = "Hangman's Cowl",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature has intimidate. (This creature can't be blocked except by artifact creatures and/or creatures that share a color with it.)
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(has(Keyword.Intimidate), affects = equipped),
        equip("{2}"),
    )

    // CR 611.3a, 613.4c: the additional +1/+1 is a second modification, on top of the first
    @Test
    fun ironboundMaul() = card(
        name = "Ironbound Maul",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+1.
            As long as equipped creature is a Human, it gets an additional +1/+1.
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = equipped),
        static(pt(1, 1), affects = equipped, condition = Condition.ObjectMatches(equipped, human)),
        equip("{2}"),
    )

    // CR 113.10: two abilities, in each of which "this creature" is the equipped creature that has it
    @Test
    fun moonstalkersQuiver() = card(
        name = "Moonstalker's Quiver",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature has "{T}: This creature deals 1 damage to any target" and "{T}: This creature deals 3 damage to target Werewolf creature."
            Equip {5}
        """,
    ) parsesTo abilities(
        static(
            has(activated(cost(tap), damage(1, toAny), targets = listOf(anyTarget))),
            has(activated(cost(tap), damage(3, toObjects(target("creature"))), targets = listOf(slot("creature", and(sub("Werewolf"), creature))))),
            affects = equipped,
        ),
        equip("{5}"),
    )

    // ---- Morbid

    // CR 608.2c: with a death the whole first instruction is replaced; CR 701.9b: you choose both cards, of any kind, in one choice, and that player,
    // the one target, discards them together
    @Test
    fun ghastlyInquest() = card(
        name = "Ghastly Inquest",
        cost = "{2}{B}{B}",
        type = "Sorcery",
        text = """
            Target player discards two cards.
            Morbid — If a creature died this turn, instead that player reveals their hand, you choose two cards from it, then that player discards those cards.
        """,
    ) parsesTo abilities(
        spell(
            ifThen(creatureDied,
                doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player"))))), bind = "revealed")),
                Step.Choose(Choice.Objects(cardFilter, n(2), n(2), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
                doing(Effect.Discard(Players.Target("player"), n(2), ObjectFilter.Any, objects = Objects.Bound("chosen"))),
                otherwise = listOf(discard(2, Players.Target("player")))),
            targets = listOf(targetPlayer),
        ).copy(abilityWord = "Morbid"),
    )

    // CR 614.1c
    @Test
    fun gravegorgeWurm() = card(
        name = "Gravegorge Wurm",
        cost = "{5}{G}",
        type = "Creature — Wurm",
        pt = "4/4",
        text = """
            Trample
            Morbid — This creature enters with four +1/+1 counters on it if a creature died this turn.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        Ability.Static(
            mechanics = listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
                modify = listOf(Modification.EntersWithCounters(p1p1, n(4))))),
            affects = Affected.Objects(Objects.Self),
            condition = creatureDied,
            abilityWord = "Morbid",
        ),
    )

    // CR 608.2c: three counters instead of the one, not as well; the same target
    @Test
    fun hungerOfTheDen() = card(
        name = "Hunger of the Den",
        cost = "{G}",
        type = "Instant",
        text = """
            Put a +1/+1 counter on target creature.
            Morbid — Put three +1/+1 counters on that creature instead if a creature died this turn.
        """,
    ) parsesTo abilities(
        spell(
            ifThen(creatureDied, counters(target("creature"), 3), otherwise = listOf(counters(target("creature"), 1))),
            targets = listOf(slot("creature", creature)),
        ).copy(abilityWord = "Morbid"),
    )

    // CR 608.2c: -13/-13 instead of -1/-1
    @Test
    fun fatalMisstep() = card(
        name = "Fatal Misstep",
        cost = "{B}",
        type = "Instant",
        text = """
            Target creature gets -1/-1 until end of turn.
            Morbid — That creature gets -13/-13 until end of turn instead if a creature died this turn.
        """,
    ) parsesTo abilities(
        spell(
            ifThen(creatureDied, pump(target("creature"), -13, -13), otherwise = listOf(pump(target("creature"), -1, -1))),
            targets = listOf(slot("creature", creature)),
        ).copy(abilityWord = "Morbid"),
    )

    // CR 603.4: an intervening "if"; any creature may be the target, this one included
    @Test
    fun briarwoodBear() = card(
        name = "Briarwood Bear",
        cost = "{2}{G}",
        type = "Creature — Bear",
        pt = "2/2",
        text = "Morbid — When this creature enters, if a creature died this turn, put two +1/+1 counters on target creature.",
    ) parsesTo abilities(
        triggered(entersSelf, counters(target("creature"), 2), targets = listOf(slot("creature", creature)), interveningIf = creatureDied, abilityWord = "Morbid"),
    )

    // CR 603.4
    @Test
    fun gravePiper() = card(
        name = "Gravesong Piper",
        cost = "{2}{B}",
        type = "Creature — Human Shaman",
        pt = "2/2",
        text = "Morbid — When this creature enters, if a creature died this turn, create a 2/2 black Zombie creature token.",
    ) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Zombie", listOf(Color.Black), 2, 2)), interveningIf = creatureDied, abilityWord = "Morbid"),
    )
}
