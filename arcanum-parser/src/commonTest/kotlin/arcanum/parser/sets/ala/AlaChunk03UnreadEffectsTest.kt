package arcanum.parser.sets.ala

import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.CopyException
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Shards of Alara chunk 03, first half: a three-coloured token, damage redirected to this creature, a creature hitting back, a life lost with a hand
 * revealed, counters for the life gained, a hasty token copy that sacrifices itself, a process repeated as often as its player wants. */
class AlaChunk03UnreadEffectsTest {
    // CR 111.3, 105.2b: the colours named after the token are its colours
    @Test
    fun sireOfThornfang() = card(
        name = "Sire of Thornfang",
        cost = "{4}{R}{G}{G}{W}",
        type = "Creature — Beast",
        pt = "8/8",
        text = """
            Vigilance
            {T}: Create an 8/8 Beast creature token that's red, green, and white.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        activated(cost(tap), create(creatureToken("Beast", listOf(Color.Red, Color.Green, Color.White), 8, 8))),
    )

    // CR 614.1a, 614.9
    @Test
    fun zenithwingSeraph() = card(
        name = "Zenithwing Seraph",
        cost = "{4}{G}{W}{W}{U}",
        type = "Creature — Angel",
        pt = "5/8",
        text = """
            Flying
            Shroud (This creature can't be the target of spells or abilities.)
            All damage that would be dealt to you is dealt to this creature instead.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Shroud,
        static(Mechanic.Replacement(
            event = EventPattern.Damage(source = ObjectFilter.Any, to = RecipientFilter(players = PlayerFilter.You)),
            modify = listOf(Modification.ChangeRecipient(Recipients(objects = Objects.Self))),
        )),
    )

    // CR 120.2b, 608.2c: two damage instructions in order, the second from the target; not a fight (CR 701.14)
    @Test
    fun gorgetFiend() = card(
        name = "Gorget Fiend",
        cost = "{4}{B}{B}",
        type = "Creature — Vampire",
        pt = "4/4",
        text = """
            Flying
            {R}, {T}: This creature deals damage equal to its power to target creature. That creature deals damage equal to its power to this creature.
            Whenever a creature dealt damage by this creature this turn dies, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{R}"), tap),
            damage(power(Objects.Self), toObjects(target("creature"))),
            damage(power(target("creature")), toObjects(Objects.Self), source = target("creature")),
            targets = listOf(slot("creature", creature))),
        triggered(dies(and(creature, ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter()), role = EventRole.Object))),
            counters(Objects.Self)),
    )

    // CR 701.20a, 119.3: one target, who loses the life first (CR 608.2c)
    @Test
    fun mindpickAgent() = card(
        name = "Mindpick Agent",
        cost = "{U}{B}",
        type = "Artifact Creature — Human Rogue",
        pt = "1/1",
        text = "{U}{B}, {T}: Target player loses 1 life and reveals their hand.",
    ) parsesTo abilities(
        activated(cost(mana("{U}{B}"), tap),
            loseLife(1, Players.Target("player")),
            doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player"))))), bind = "revealed")),
            targets = listOf(targetPlayer)),
    )

    // CR 119.9, 118.12: as many counters as that event gained life, put at once
    @Test
    fun fontOfThriving() = card(
        name = "Font of Thriving",
        cost = "{3}{W}",
        type = "Enchantment",
        text = "Whenever you gain life, you may pay {1}{W}. If you do, put a +1/+1 counter on target creature for each 1 life you gained.",
    ) parsesTo abilities(
        triggered(on(EventPattern.GainLife(PlayerFilter.You)),
            Step.Pay(manaCost("{1}{W}"), payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(counters(target("creature"), Value.EventAmount))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 707.2, 707.9a: haste and the sacrifice are the token's own, at the beginning of any player's end step
    @Test
    fun henchmanMirror() = card(
        name = "Henchman Mirror",
        cost = "{5}",
        type = "Artifact",
        text = "Whenever a nontoken creature you control enters, you may pay {2}. If you do, create a token that's a copy of that creature, " +
            "except it has haste and \"At the beginning of the end step, sacrifice this permanent.\"",
    ) parsesTo abilities(
        triggered(enters(and(not(token), creature, you)),
            Step.Pay(manaCost("{2}"), payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(create(TokenSpec.CopyOf(Objects.EventObject(EventRole.After), listOf(CopyException.AddAbilities(listOf(
                Keyword.Haste,
                triggered(stepBegins(TurnStep.End, PlayerFilter.Any), doing(Effect.Sacrifice(Objects.Self, by = Players.You))),
            )))))))),
    )

    // CR 608.2c, 608.2d: the process once, then again each time its player says so, while there is a card to reveal
    @Test
    fun bottomlessCraving() {
        val once = listOf(
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
            move(Objects.Bound("revealed"), Zone.Hand),
            doing(Effect.LoseLife(Players.You, Value.Of(NumericProperty.ManaValue, Objects.Bound("revealed"), Combine.Single))),
        )
        val cardLeft = Condition.Exists(and(inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You)), atLeast = 1)
        card(
            name = "Bottomless Craving",
            cost = "{3}{B}{B}",
            type = "Instant",
            text = "Reveal the top card of your library and put that card into your hand. You lose life equal to its mana value. You may repeat this process " +
                "any number of times.",
        ) parsesTo abilities(
            spell(*once.toTypedArray(),
                Step.RepeatWhile(listOf(Step.If(cardLeft, then = listOf(Step.Pay(steps = once, payer = Players.You, bind = "again")))),
                    Condition.And(listOf(cardLeft, Condition.Did("again"))))),
        )
    }
}
