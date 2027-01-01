package arcanum.parser.sets.m13

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.DamageOccurrence
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2013 chunk 02, second part: whole hands, a counted life total, a player chosen as a permanent enters, and spells cast from another's cards. */
class M13Chunk02bSpellsAndEffectsTest {
    private val instantOrSorcery = or(instant, sorcery)
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private fun handOf(player: Players) = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(player))))

    // CR 701.9a: every card of the hand, with nothing to choose
    @Test
    fun hollowRecall() {
        for (words in listOf("their hand", "all the cards in their hand")) card(
            name = "Hollow Recall",
            cost = "{5}{B}{B}",
            type = "Sorcery",
            text = "Target player discards $words.",
        ) parsesTo abilities(
            spell(doing(Effect.Discard(Players.Target("player"), n(1), ObjectFilter.Any, objects = handOf(Players.Target("player")))), targets = listOf(targetPlayer)),
        )
    }

    // CR 119.5, 608.2h: the number is counted as the ability resolves
    @Test
    fun tallyOfAges() = card(
        name = "Tally of Ages",
        cost = "{5}{W}{W}",
        type = "Enchantment",
        text = "At the beginning of your upkeep, count the number of permanents you control. Your life total becomes that number.",
    ) parsesTo abilities(
        triggered(yourUpkeep, doing(Effect.SetLife(Players.You, count(and(permanentFilter, you))))),
    )

    // CR 107.3a, 120.3c: one damage event for creatures without flying and planeswalkers
    @Test
    fun scorchfieldTremor() = card(
        name = "Scorchfield Tremor",
        cost = "{X}{R}{R}",
        type = "Instant",
        text = "Scorchfield Tremor deals X damage to each creature without flying and each planeswalker.",
    ) parsesTo abilities(
        spell(damage(Value.Announced("X"), toObjects(Objects.Each(or(and(creature, not(kw(Keyword.Flying))), planeswalker)))), announced = listOf("X")),
    )

    // CR 115.1, 608.2c: one player, the one targeted or the targeted planeswalker's controller, discards and then sacrifices
    @Test
    fun varkhulElderTyrant() {
        val either = "player or planeswalker"
        val player = Players.Each(PlayerFilter.Or(listOf(PlayerFilter.Is(Players.Target(either)), PlayerFilter.Is(Players.ControllerOf(target(either))))))
        card(
            name = "Varkhul, Elder Tyrant",
            cost = "{4}{U}{B}{B}{R}",
            type = "Legendary Planeswalker — Bolas",
            loyalty = "5",
            text = """
                [+3]: Destroy target noncreature permanent.
                [−2]: Gain control of target creature.
                [−9]: Varkhul deals 7 damage to target player or planeswalker. That player or that planeswalker's controller discards seven cards, then sacrifices seven permanents of their choice.
            """,
        ) parsesTo abilities(
            loyalty(3, destroy(target("permanent")), targets = listOf(slot("permanent", and(not(creature), permanentFilter)))),
            loyalty(-2, doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("creature")), Duration.Indefinitely)),
                targets = listOf(slot("creature", creature))),
            loyalty(-9,
                damage(7, Recipients(target = either)),
                discard(7, player),
                Step.Choose(Choice.Objects(and(permanentFilter, ObjectFilter.ControlledBy(PlayerFilter.Is(player))), n(7), n(7)), bind = "sacrificed", chooser = player),
                doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
                targets = listOf(TargetSlot(either, TargetKind.Either(planeswalker, PlayerFilter.Any), min = n(1), max = n(1)))),
        )
    }

    // CR 608.2g, 601.3e: at most one, judged by the spell it becomes, cast by the creature's controller
    @Test
    fun emberclawMindthief() = card(
        name = "Emberclaw Mindthief",
        cost = "{4}{R}",
        type = "Creature — Lizard Shaman",
        pt = "2/2",
        text = "When this creature enters, target opponent reveals their hand. You may cast an instant or sorcery spell from among those cards without paying its mana cost.",
    ) parsesTo abilities(
        triggered(entersSelf,
            doing(Effect.Reveal(handOf(Players.Target("opponent")), bind = "revealed")),
            doing(Effect.Cast(Objects.Bound("revealed"), PlayKind.Cast, withoutPaying = true, caster = Players.You, upTo = 1, resultingSpell = instantOrSorcery)),
            targets = listOf(targetOpponent)),
    )

    // CR 614.12a, 607.2d: the player is chosen before it enters and is the one the other ability means
    @Test
    fun strawboundEffigy() {
        for ((words, who) in listOf("a player" to PlayerFilter.Any, "an opponent" to PlayerFilter.Opponent)) card(
            name = "Strawbound Effigy",
            cost = "{5}",
            type = "Artifact Creature — Construct",
            pt = "0/1",
            text = """
                Indestructible
                As this creature enters, choose $words.
                Whenever this creature is dealt damage, it deals that much damage to the chosen player.
                {T}: This creature deals 1 damage to itself.
            """,
        ) parsesTo abilities(
            Keyword.Indestructible,
            static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(
                Modification.AsEnters(listOf(Step.Choose(Choice.Player(who), bind = "chosen player", remember = true, chooser = Players.You)))))),
            triggered(on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self)), per = DamageOccurrence.Recipient)),
                damage(Value.EventAmount, Recipients(players = Players.Remembered("chosen player")))),
            activated(cost(tap), damage(1, toObjects(Objects.Self))),
        )
    }

    // CR 707.12, 608.2g: the copies are cast as the spell resolves, with no "you may"; CR 608.2c: then it exiles itself
    @Test
    fun runeweaveDuet() = card(
        name = "Runeweave Duet",
        cost = "{5}{U}",
        type = "Sorcery",
        text = "Exile target instant or sorcery card from your graveyard and target instant or sorcery card from an opponent's graveyard. Copy those cards. " +
            "Cast the copies if able without paying their mana costs. Exile Runeweave Duet.",
    ) parsesTo abilities(
        spell(
            move(Objects.Union(listOf(target("card"), target("permanent"))), Zone.Exile, postBind = "exiled"),
            doing(Effect.CopyCard(Objects.Bound("exiled"), Players.You, bind = "copies")),
            doing(Effect.Cast(Objects.Bound("copies"), PlayKind.Cast, withoutPaying = true, caster = Players.You)),
            move(Objects.Self, Zone.Exile),
            targets = listOf(
                slot("card", inYourGraveyard(instantOrSorcery)),
                slot("permanent", and(instantOrSorcery, inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Opponent)))),
        ),
    )
}
