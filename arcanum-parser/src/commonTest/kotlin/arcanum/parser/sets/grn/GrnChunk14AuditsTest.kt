package arcanum.parser.sets.grn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** GRN chunk 14: three cards a separate read doubted, each read right: 1 damage to each creature your opponents control and a "can't
 * block this turn" that, changing no characteristics, keeps applying to creatures that come under an opponent's control later (CR
 * 611.2c); each player's sacrifice of a creature or planeswalker of their choice and a discard for each player who can't (CR 701.21a,
 * 101.3); a copy for each other instant and sorcery spell you've cast before it this turn (CR 702.40a, 707.10c). */
class GrnChunk14AuditsTest {
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)

    // CR 120.3 (damage to each), 509.1a; CR 611.2c: "can't block" modifies the rules, not characteristics or control, so its creatures
    // are judged as the turn goes on (the engine locks only layer mechanics' objects)
    @Test
    fun cosmotronicWave() = card(
        name = "Ionflare Ripple",
        cost = "{3}{R}",
        type = "Sorcery",
        text = "Ionflare Ripple deals 1 damage to each creature your opponents control. Creatures your opponents control can't block this turn.",
    ) parsesTo abilities(
        spell(
            damage(1, toObjects(Objects.Each(creatureOpponentControls))),
            untilEndOfTurn(Objects.Each(creatureOpponentControls), Mechanic.CantBlock(attackers = ObjectFilter.Any)),
        ),
    )

    // CR 101.4 (each player chooses, in APNAP order), 701.21a, 101.3: "who can't" is a player who chose nothing: one with no creature or
    // planeswalker they can sacrifice is offered none (the engine leaves out permanents that can't be sacrificed), so their choice is empty
    @Test
    fun plaguecrafter() = card(
        name = "Blightwright Adept",
        cost = "{2}{B}",
        type = "Creature — Human Shaman",
        pt = "3/2",
        text = "When this creature enters, each player sacrifices a creature or planeswalker of their choice. Each player who can't discards a card.",
    ) parsesTo abilities(
        triggered(entersSelf, Players.Bound("player").let { player ->
            Step.ForEach(arcanum.api.Each.Players(Players.Each(PlayerFilter.Any)), bind = "player", together = true, steps = listOf(
                Step.Choose(Choice.Objects(and(or(creature, planeswalker), ObjectFilter.ControlledBy(PlayerFilter.Is(player))), n(1), n(1)),
                    bind = "sacrificed", chooser = player),
                Step.Do(Effect.Sacrifice(Objects.Bound("sacrificed"))),
                ifThen(Condition.Not(Condition.NonEmpty("sacrificed")), discard(1, player)),
            ))
        }),
    )

    // CR 702.40a (counted as storm counts: spells cast this turn before it), 707.10, 707.10c (new targets): only instants and sorceries,
    // and only yours
    @Test
    fun thousandYearStorm() = card(
        name = "Aeonfold Tempest",
        cost = "{4}{U}{R}",
        type = "Enchantment",
        text = "Whenever you cast an instant or sorcery spell, copy it for each other instant and sorcery spell you've cast before it this turn. You may choose new targets for the copies.",
    ) parsesTo abilities(
        triggered(youCast(or(instant, sorcery)), Step.Repeat(
            Value.SpellsCastBefore(Objects.EventObject(EventRole.Object), spells = or(instant, sorcery), caster = PlayerFilter.You),
            listOf(doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), controller = Players.You, newTargets = true))),
        )),
    )
}
