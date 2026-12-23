package arcanum.parser.sets.rna

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** RNA chunk 06b: the unread wordings of the second half of chunk 06: each player's hand discarded for as many tokens, a permanent entering under an
 * opponent's control, a target and all others of its name exiled until this leaves, any number of creatures exiled until it leaves and counted,
 * a coin for each creature, half X rounded down, life for the creatures you controlled that were destroyed, and control of X targets. */
class RnaChunk06bEffectsTest {
    private val zombie = creatureToken("Zombie", listOf(Color.Black), 2, 2)
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private fun handOf(player: Players) = and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(player)))
    private val exiledWithIt = Value.Count(Objects.Where(Objects.Remembered("exiled"), inZone(Zone.Exile)))

    // CR 608.2e: every player discards at once, then every player creates tokens at once; "that many" is the number that player discarded
    // (CR 701.9a, 111.1)
    @Test
    fun rouseTheDeparted() = card(
        name = "Rouse the Departed",
        cost = "{3}{B}{B}",
        type = "Sorcery",
        text = "Each player discards all the cards in their hand, then creates that many 2/2 black Zombie creature tokens.",
    ) parsesTo abilities(
        spell(Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), "player", together = true, steps = listOf(
            doing(Effect.Discard(Players.Bound("player"), n(1), ObjectFilter.Any, objects = Objects.Each(handOf(Players.Bound("player"))),
                postBind = "discarded")),
            doing(Effect.CreateToken(zombie, Value.Count(Objects.Bound("discarded")), Players.Bound("player")))))),
    )

    // CR 614.12a: the opponent is chosen before it enters, by the player it would enter under the control of; CR 616.1b: a replacement changing
    // under whose control it enters applies first; CR 700.2 (modes chosen once each), 119.5 (life total becomes 4): "your upkeep" and "each
    // opponent" are its controller's
    @Test
    fun unwillingSpectators() = card(
        name = "Unwilling Spectators",
        cost = "{5}{B}{R}",
        type = "Enchantment",
        text = """
            This enchantment enters under the control of an opponent of your choice.
            At the beginning of your upkeep, choose one that hasn't been chosen —
            • Your life total becomes 4.
            • Discard your hand.
            • Each opponent creates five 2/2 black Zombie creature tokens.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(
            Modification.AsEnters(listOf(Step.Choose(Choice.Player(PlayerFilter.Opponent), bind = "chosen player", remember = true, chooser = Players.You))),
            Modification.EntersUnderControlOf(Players.Remembered("chosen player"))))),
        Ability.Triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), Instructions(modes = modes(
            mode(doing(Effect.SetLife(Players.You, n(4)))),
            mode(doing(Effect.Discard(Players.You, n(1), ObjectFilter.Any, objects = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))))),
            mode(doing(Effect.CreateToken(zombie, n(5), Players.Each(PlayerFilter.Opponent)))),
            onlyUnchosen = true,
        ))),
    )

    // CR 610.3: exiled until this creature leaves the battlefield, all of them returning then under their owners' control (CR 610.3c); CR 201.2
    // (the same name); "that player" is the target's controller (CR 608.2c); the target itself is exiled once
    @Test
    fun clerkOfCustody() = card(
        name = "Clerk of Custody",
        cost = "{1}{W}{U}",
        type = "Creature — Vedalken Wizard",
        pt = "1/3",
        text = "When this creature enters, exile target nonland permanent an opponent controls and all other nonland permanents that player controls with the same name as that permanent until this creature leaves the battlefield.",
    ) parsesTo abilities(
        triggered(entersSelf,
            doing(Effect.Move(Objects.Union(listOf(target("permanent"), Objects.Each(and(not(ObjectFilter.Is(target("permanent"))), nonland, permanentFilter,
                ObjectFilter.SameNameAs(target("permanent")), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.ControllerOf(target("permanent")))))))),
                Destination(Zone.Exile), untilLeaves = Objects.Self)),
            targets = listOf(slot("permanent", and(nonland, permanentFilter, opponents)))),
    )

    // CR 610.3 (until it leaves: "it" in its own enters trigger is this creature), 608.2d (any number chosen as it resolves, none allowed, not
    // targeted); CR 607.2a: the cards are linked to "each card exiled with it", counted by its static ability (layer 7c, CR 613.4c)
    @Test
    fun ploddingRampart() = card(
        name = "Plodding Rampart",
        cost = "{4}{W}",
        type = "Creature — Beast",
        pt = "4/5",
        text = """
            Vigilance
            When this creature enters, exile any number of other nontoken creatures you control until it leaves the battlefield.
            This creature gets +2/+2 for each card exiled with it.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(entersSelf,
            Step.Choose(Choice.Objects(and(another, not(token), creature, you), n(0), null), bind = "chosen", chooser = Players.You),
            doing(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Exile), untilLeaves = Objects.Self, postBind = "exiled")),
            doing(Effect.Remember("exiled", Objects.Bound("exiled")))),
        static(Mechanic.ModifyPowerToughness(Value.Times(exiledWithIt, 2), Value.Times(exiledWithIt, 2))),
    )

    // CR 705.2: these coins only come up heads or tails, nobody calls them or wins a flip; one coin for each creature that isn't a Demon, Devil, or
    // Imp, chosen as the ability resolves (CR 608.2c); those whose coin came up tails are destroyed at once after the flips (CR 701.8a)
    @Test
    fun gorvekTheRingmaster() = card(
        name = "Gorvek, the Ringmaster",
        cost = "{4}{B}{R}",
        type = "Legendary Creature — Demon",
        pt = "6/6",
        text = """
            Flying, trample
            When Gorvek enters, flip a coin for each creature that isn't a Demon, Devil, or Imp. Destroy each creature whose coin comes up tails.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Trample,
        triggered(entersSelf,
            Step.ForEach(Each.Objects(Objects.Each(and(creature, not(or(sub("Demon"), sub("Devil"), sub("Imp")))))), "creature", listOf(
                doing(Effect.FlipCoin(Players.You, bind = "flip", called = false)),
                Step.If(Condition.Not(Condition.WonFlip("flip")), listOf(Step.Bind(Objects.Bound("creature"), "destroyed"))))),
            destroy(Objects.Bound("destroyed"))),
    )

    // CR 107.3i: the cast trigger's X is the spell's; CR 107.1a: each half rounded down, as the card says; CR 107.3m: it enters with X counters
    @Test
    fun abyssalMedusoid() = card(
        name = "Abyssal Medusoid",
        cost = "{X}{G}{U}",
        type = "Creature — Jellyfish Hydra Beast",
        pt = "0/0",
        text = """
            When you cast this spell, you gain half X life and draw half X cards. Round down each time.
            Flying, trample
            This creature enters with X +1/+1 counters on it.
        """,
    ) parsesTo abilities(
        triggered(youCast(ObjectFilter.Is(Objects.Self)),
            doing(Effect.GainLife(Players.You, Value.Half(Value.CastX(Objects.Self), roundUp = false))),
            doing(Effect.Draw(Players.You, Value.Half(Value.CastX(Objects.Self), roundUp = false))),
            functionsIn = null),
        Keyword.Flying,
        Keyword.Trample,
        entersWith(p1p1, Value.CastX(Objects.Self)),
    )

    // CR 701.8a; CR 608.2h: the creatures destroyed are counted as they last existed on the battlefield, so "you controlled" is their controller
    // then; one that wasn't destroyed (indestructible) isn't counted
    @Test
    fun vorelsPurge() = card(
        name = "Vorel's Purge",
        cost = "{W}{W}{B}{B}",
        type = "Sorcery",
        text = "Destroy all creatures. You gain life equal to the number of creatures you controlled that were destroyed this way.",
    ) parsesTo abilities(
        spell(doing(Effect.Destroy(Objects.Each(creature), preBind = "destroyed")),
            doing(Effect.GainLife(Players.You, Value.Count(Objects.Where(Objects.Bound("destroyed"), and(creature, you)))))),
    )

    // CR 601.2c, 107.3a: exactly X targets, each a creature or planeswalker; CR 613.1b (layer 2): control with no end
    @Test
    fun crowdMesmerism() = card(
        name = "Crowd Mesmerism",
        cost = "{X}{X}{U}{U}{U}{U}",
        type = "Sorcery",
        text = "Gain control of X target creatures and/or planeswalkers.",
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("permanent")), Duration.Indefinitely)),
            targets = listOf(TargetSlot("permanent", TargetKind.Objects(or(creature, planeswalker)), min = Value.Announced("X"), max = Value.Announced("X"))),
            announced = listOf("X")),
    )
}
