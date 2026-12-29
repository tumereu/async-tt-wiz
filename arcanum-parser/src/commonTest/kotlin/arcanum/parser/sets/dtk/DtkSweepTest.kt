package arcanum.parser.sets.dtk

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DTK sweep: "that creature" after an earlier step of the same instructions put a creature onto the battlefield is that one (CR 608.2c), whatever the
 * trigger is about; a target named since is nearer. */
class DtkSweepTest {
    private val made = Objects.Bound("manifested")
    private fun manifest(action: KeywordAction): Step = doing(Effect.Action(action, bind = "manifested"))

    // CR 701.40a, 608.2c
    @Test
    fun theManifestedCreatureIsThatCreature() = card(name = "Gravebound Usher", cost = "{1}{G}", type = "Creature — Elf", pt = "2/2",
        text = "Whenever another creature you control dies, manifest the top card of your library. Put a +1/+1 counter on that creature.",
    ) parsesTo abilities(triggered(dies(and(another, creature, you)), manifest(KeywordAction.Manifest(n(1))), counters(made)))

    // CR 701.58a, 608.2c
    @Test
    fun theCloakedCreatureIsThatCreature() = card(name = "Gravebound Cutpurse", cost = "{1}{G}", type = "Creature — Elf", pt = "2/2",
        text = "Whenever another creature you control dies, cloak the top card of your library. That creature gains haste until end of turn.",
    ) parsesTo abilities(triggered(dies(and(another, creature, you)), manifest(KeywordAction.Cloak(n(1))), gains(made, Keyword.Haste)))

    // CR 701.3a, 608.2c: in one sentence too
    @Test
    fun theEquipmentGoesOntoTheManifestedCreature() = card(name = "Ambusher's Hook", cost = "{1}", type = "Artifact — Equipment",
        text = "Whenever a creature an opponent controls attacks, manifest the top card of your library, then attach this Equipment to that creature.",
    ) parsesTo abilities(triggered(on(arcanum.api.EventPattern.Attack(and(creature, opponents))), manifest(KeywordAction.Manifest(n(1))),
        doing(Effect.Attach(Objects.Self, Recipients(objects = made)))))

    // CR 608.2c, 122.1b: both kinds of counters go on the manifested creature, not on this enchantment
    @Test
    fun severalKindsOfCountersGoOnTheManifestedCreature() = card(name = "Basement Workshop", cost = "{3}{G}", type = "Enchantment",
        text = "When this enchantment enters, manifest dread, then put two +1/+1 counters and a trample counter on that creature.",
    ) parsesTo abilities(triggered(entersSelf, manifest(KeywordAction.ManifestDread(Players.You)), counters(made, 2),
        counters(made, 1, CounterKind.Keyword(Keyword.Trample))))

    // CR 608.2c: the target is named after the manifested creature, so "that creature" is the target
    @Test
    fun aTargetNamedSinceIsNearer() = card(name = "Dread Shackler", cost = "{3}{U}", type = "Creature — Human", pt = "2/2",
        text = "When this creature enters, manifest dread. Tap target creature an opponent controls. That creature doesn't untap during its controller's next untap step.",
    ) parsesTo abilities(triggered(entersSelf, manifest(KeywordAction.ManifestDread(Players.You)), doing(Effect.Tap(target("creature"))),
        doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
            Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creature"))))),
        targets = listOf(slot("creature", and(creature, opponents)))))

    // CR 608.2c, 400.7: the creature found, not the one that entered
    @Test
    fun theFoundCreatureIsThatCreature() = card(name = "Pack Beacon", cost = "{1}{G}", type = "Creature — Elf", pt = "2/2",
        text = "Whenever another creature you control enters, search your library for a creature card, put it onto the battlefield, then shuffle. " +
            "That creature gains haste until end of turn.",
    ) parsesTo abilities(triggered(enters(and(another, creature, you)), search(creature),
        move(Objects.Bound("found"), Zone.Battlefield, postBind = "put found"), shuffle, gains(Objects.Bound("put found"), Keyword.Haste)))

    // CR 608.2c, 400.7: the creature put there from the hand
    @Test
    fun theCreaturePutThereIsThatCreature() = card(name = "Pack Herald", cost = "{1}{G}", type = "Creature — Elf", pt = "2/2",
        text = "Whenever another creature you control dies, you may put a creature card from your hand onto the battlefield. That creature gains haste until end of turn.",
    ) parsesTo abilities(triggered(dies(and(another, creature, you)),
        Step.Choose(Choice.Objects(and(creature, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)), bind = "chosen", chooser = Players.You),
        move(Objects.Bound("chosen"), Zone.Battlefield, postBind = "put chosen"), gains(Objects.Bound("put chosen"), Keyword.Haste)))

    // CR 608.2c, 400.7: the creature returned after a target was exiled is the new object, neither the target left behind nor the creature that entered
    @Test
    fun theReturnedCreatureIsThatCreature() = card(name = "Pack Flicker", cost = "{1}{W}", type = "Creature — Elf", pt = "2/2",
        text = "Whenever another creature you control enters, exile target creature you control, then return that card to the battlefield under its owner's control. " +
            "Put a +1/+1 counter on that creature.",
    ) parsesTo abilities(triggered(enters(and(another, creature, you)), move(target("creature"), Zone.Exile, postBind = "exiled"),
        move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled")), postBind = "put exiled"),
        counters(Objects.Bound("put exiled")),
        targets = listOf(slot("creature", creatureYouControl))))

    // CR 608.2c: "it" is the creature manifested, "that creature" still the attacker
    @Test
    fun itAndThatCreatureAreTwo() = card(name = "Pack Ambush", cost = "{2}{G}", type = "Enchantment",
        text = "Whenever a creature an opponent controls attacks, manifest the top card of your library. Put a -1/-1 counter on it, then tap that creature.",
    ) parsesTo abilities(triggered(on(arcanum.api.EventPattern.Attack(and(creature, opponents))), manifest(KeywordAction.Manifest(n(1))),
        counters(made, 1, CounterKind.PowerToughness(-1, -1)), doing(Effect.Tap(Objects.EventObject(EventRole.Object)))))

    // ---- After a delayed trigger, or an action that may not happen

    // CR 603.7a, 608.2c: the creature gains haste as it comes back, not at once while it is in exile
    @Test
    fun whatTheReturnedCreatureGainsBelongsToTheDelayedTrigger() = card(name = "Pack Banisher", cost = "{3}{W}", type = "Creature — Human", pt = "2/2",
        text = "When this creature enters, exile target creature. Return that card to the battlefield under its owner's control at the beginning of the next end step. " +
            "That creature gains haste until end of turn.",
    ) parsesTo abilities(triggered(entersSelf, move(target("creature"), Zone.Exile, postBind = "exiled"),
        delayed(nextEndStep, move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled")), postBind = "returned"),
            gains(Objects.Bound("returned"), Keyword.Haste)),
        targets = listOf(slot("creature", creature))))

    // CR 603.12, 609.3, 701.9a: "when you do" needs a card discarded: with an empty hand it doesn't trigger
    @Test
    fun whenYouDoAfterADiscardNeedsOne() = card(name = "Reckless Bargain", cost = "{B}", type = "Sorcery",
        text = "Discard a card. When you do, each opponent loses 3 life.",
    ) parsesTo abilities(spell(doing(Effect.Discard(Players.You, n(1), ObjectFilter.Any, postBind = "done this way")),
        ifThen(Condition.NonEmpty("done this way"), reflexive(loseLife(3, Players.Each(PlayerFilter.Opponent))))))
}
