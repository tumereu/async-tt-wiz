package arcanum.parser.sets.grn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** GRN sweep: siblings of the set's parser fixes, each with an invented card: "it" in a trigger on several kinds of events, targets of a
 * creature type chosen as an ability is activated or a spell with one target is cast, and a plural target slot's name. */
class GrnSweepTest {
    private val anotherCreatureYouControl = and(another, creatureYouControl)
    private val enters = EventPattern.ZoneChange(anotherCreatureYouControl, to = Zone.Battlefield)
    private val dies = EventPattern.ZoneChange(anotherCreatureYouControl, from = Zone.Battlefield, to = Zone.Graveyard)
    private val chosenType = ObjectFilter.Sub(SubtypeRef.Chosen("type"))

    // CR 603.6a, 603.10a, 608.2h: like "that creature" of Pelt Collector's "enters or dies" (grn chunk 04), "its" is the object each move tests:
    // the creature that entered, or the one that died as it last existed on the battlefield (not the card in the graveyard)
    @Test
    fun entersOrDiesItsPowerIsTheMovedCreatures() = card(
        name = "Kinlight Ledger",
        cost = "{1}{G}",
        type = "Enchantment",
        text = "Whenever another creature you control enters or dies, you gain life equal to its power.",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(enters, dies)), Step.Do(Effect.GainLife(Players.You, power(Objects.EventObject(EventRole.Object))))),
    )

    // CR 603.2, 708.8: turning a permanent face up makes no new object, so the event has no "after" object: "it" is the object each event is
    // about, the permanent that entered or the one turned face up
    @Test
    fun entersOrTurnedFaceUpCounterGoesOnTheObjectOfEitherEvent() = card(
        name = "Gilded Inkwell Inquiry",
        cost = "{1}{W}",
        type = "Enchantment",
        text = "Whenever an artifact creature you control enters or is turned face up, put a +1/+1 counter on it.",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.ZoneChange(and(artifact, creatureYouControl), to = Zone.Battlefield),
            EventPattern.TurnedFaceUp(and(artifact, creatureYouControl)))), counters(Objects.EventObject(EventRole.Object))),
    )

    // CR 603.2, 508.1m: an attack makes no new object, so the attack event has no "after" object: "it" is the object each event is about,
    // the creature that entered or the one that attacked
    @Test
    fun entersOrAttacksCounterGoesOnTheObjectOfEitherEvent() = card(
        name = "Rallying Pack Standard",
        cost = "{2}{G}",
        type = "Enchantment",
        text = "Whenever another creature you control enters or attacks, put a +1/+1 counter on it.",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(enters, EventPattern.Attack(anotherCreatureYouControl))), counters(Objects.EventObject(EventRole.Object))),
    )

    // CR 602.2b, 601.2c: an activated ability's target "of the creature type of your choice" is of a type chosen as it is activated, before
    // its target (as Selective Snare's spell, grn fixes); CR 608.2b: checked again as it resolves
    @Test
    fun activatedTargetOfTheChosenType() = card(
        name = "Ossuary Kin-Bell",
        cost = "{2}",
        type = "Artifact",
        text = "{1}, {T}: Return target creature card of the creature type of your choice from your graveyard to your hand.",
    ) parsesTo abilities(
        Ability.Activated(cost(mana("{1}"), tap), Instructions(
            targets = listOf(slot("card", and(inYourGraveyard(creature), chosenType))),
            steps = listOf(move(target("card"), Zone.Hand)),
            announcedChoices = listOf(AnnouncedChoice(Choice.CreatureType, "type"))), anyTime),
    )

    // CR 601.2c: one target of a type chosen as the spell is cast (Selective Snare's wording with a single target)
    @Test
    fun spellWithOneTargetOfTheChosenType() = card(
        name = "Kinward Undertow",
        cost = "{1}{U}",
        type = "Instant",
        text = "Return target creature of the creature type of your choice to its owner's hand.",
    ) parsesTo abilities(
        Ability.Spell(Instructions(
            targets = listOf(slot("creature", and(creature, chosenType))),
            steps = listOf(move(target("creature"), Zone.Hand)),
            announcedChoices = listOf(AnnouncedChoice(Choice.CreatureType, "type")))),
    )

    // CR 601.2c, 115.1: exactly X targets; the slot is named for its noun, "permanents" (read before as "permanentss": only the phrase's
    // first word was made singular, mh2's rule)
    @Test
    fun xTargetNonlandPermanentsSlotName() = card(
        name = "Tidewrack Unmooring",
        cost = "{X}{U}{U}",
        type = "Sorcery",
        text = "Return X target nonland permanents to their owners' hands.",
    ) parsesTo abilities(
        Ability.Spell(Instructions(
            targets = listOf(TargetSlot("permanents", TargetKind.Objects(and(nonland, permanentFilter)), min = Value.Announced("X"), max = Value.Announced("X"))),
            steps = listOf(move(target("permanents"), Zone.Hand)),
            announced = listOf("X"))),
    )
}
