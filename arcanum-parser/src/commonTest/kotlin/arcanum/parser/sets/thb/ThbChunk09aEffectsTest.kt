package arcanum.parser.sets.thb

import arcanum.api.*
import arcanum.parser.cube.*
import arcanum.parser.cube.thisWay
import kotlin.test.Test

/** Chunk 09a: a creature bringing back what it exiled when it dies, Auras returned onto creatures for a turn, a sacrifice forced by combat
 * damage, a search for differently named creatures, a counterspell for every spell and ability of the opponents, a Saga tapping an opponent's
 * board and a Demigod counting devotion. The invented names carry the oracle text of the real cards. */
class ThbChunk09aEffectsTest {
    // CR 607.2a (linked abilities: the cards the attack trigger exiled); 603.10a (a dies trigger); 110.2a (onto the battlefield under the
    // control of the player putting them there: this creature's controller)
    @Test
    fun gravewardenSentry() = card(
        name = "Gravewarden Sentry",
        cost = "{3}{B}{B}",
        type = "Creature — Skeleton Soldier",
        pt = "4/5",
        text = """
            Whenever this creature attacks, exile target creature card from your graveyard.
            When this creature dies, put all cards exiled with it onto the battlefield.
        """,
    ) parsesTo abilities(
        triggered(attacksSelf, move(target("card"), Zone.Exile, postBind = "exiled"),
            Step.Do(Effect.Remember("exiled", Objects.Bound("exiled"))),
            targets = listOf(slot("card", inYourGraveyard(creature)))),
        triggered(diesSelf, move(Objects.Remembered("exiled"), Zone.Battlefield)),
    )

    // CR 303.4f (an Aura put onto the battlefield without being cast: its controller chooses what it enchants, among what it can legally
    // enchant, CR 303.4d), 608.2c (none of it targets: chosen as it resolves), 603.7 (the delayed end-step trigger), 614.1a + 400.7 (the
    // replacement covers the permanents the cards became)
    @Test
    fun tempestAuraspeaker() = card(
        name = "Tempest Auraspeaker",
        cost = "{2}{R}",
        type = "Creature — Human Shaman",
        pt = "3/2",
        text = """
            Haste
            When this creature enters, return any number of Aura cards from your graveyard to the battlefield attached to creatures you control. Exile those Auras at the beginning of your next end step. If those Auras would leave the battlefield, exile them instead of putting them anywhere else.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(entersSelf,
            Step.Choose(Choice.Objects(inYourGraveyard(sub("Aura")), n(0), null), bind = "chosen", chooser = Players.You),
            Step.ForEach(Each.Objects(Objects.Bound("chosen")), bind = "aura", together = true, steps = listOf(
                Step.Choose(Choice.Objects(and(creatureYouControl, ObjectFilter.AttachableBy(Objects.Bound("aura"))), n(1), n(1)), bind = "host",
                    chooser = Players.You),
                ifThen(Condition.NonEmpty("host"), Step.Do(Effect.Move(Objects.Bound("aura"),
                    Destination(Zone.Battlefield, attachedTo = Recipients(objects = Objects.Bound("host"))), postBind = "returned"))))),
            Step.Do(Effect.CreateDelayedTrigger(on(EventPattern.StepBegins(TurnStep.End, PlayerFilter.You)),
                Instructions(steps = listOf(move(Objects.Bound("returned"), Zone.Exile))))),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.Replacement(
                EventPattern.ZoneChange(ObjectFilter.Is(Objects.Bound("returned")), from = Zone.Battlefield, notTo = Zone.Exile),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))), null, Duration.Indefinitely))),
    )

    // CR 510.3a + 603.2 (combat damage to a player); 608.2c ("that player": the damaged player), 701.21a (they choose what to sacrifice)
    @Test
    fun demonOfAbhorrence() = card(
        name = "Demon of Abhorrence",
        cost = "{5}{B}{B}",
        type = "Creature — Demon",
        pt = "7/7",
        text = """
            Flying, trample
            Whenever this creature deals combat damage to a player, that player sacrifices a creature of their choice.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Trample,
        triggered(combatDamageToAPlayer,
            Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.EventPlayer))), n(1), n(1)), bind = "sacrificed",
                chooser = Players.EventPlayer),
            Step.Do(Effect.Sacrifice(Objects.Bound("sacrificed")))),
    )

    // CR 701.23a (search), 701.23d (up to four: any number up to four), 201.2 (different names), 701.24a (shuffle)
    @Test
    fun hornblastRallyingCry() = card(
        name = "Hornblast Rallying Cry",
        cost = "{5}{R}{R}{R}",
        type = "Sorcery",
        text = "Search your library for up to four Minotaur creature cards with different names, put them onto the battlefield, then shuffle.",
    ) parsesTo abilities(
        spell(
            Step.Do(Effect.Search(Players.You, and(sub("Minotaur"), creature), max = n(4), reveal = false, zones = listOf(Zone.Library),
                differentNames = true, bind = "found", searcher = Players.You)),
            move(Objects.Bound("found"), Zone.Battlefield),
            shuffle),
    )

    // CR 701.6a (counter), 118.12a (unless its controller pays: each controller decides for each of their spells and abilities); 101.4, 608.2e
    // (together: the controllers decide in turn order, then the unpaid ones are countered at once); 115.1 (no targets); 113.1c (abilities on
    // the Stack)
    @Test
    fun cycloneRefusal() = card(
        name = "Cyclone Refusal",
        cost = "{2}{U}",
        type = "Instant",
        text = "For each spell and ability your opponents control, counter it unless its controller pays {4}.",
    ) parsesTo abilities(
        spell(Step.ForEach(Each.Objects(Objects.Each(and(or(spellFilter, ObjectFilter.Category(ObjectCategory.StackAbility)), opponents))), bind = "it",
            steps = listOf(
                Step.Pay(manaCost("{4}"), payer = Players.ControllerOf(Objects.Bound("it")), bind = "paid"),
                ifThen(Condition.Not(Condition.Did("paid")), Step.Do(Effect.Counter(Objects.Bound("it"))))), together = true)),
    )

    // CR 714.2b (chapter abilities); 115.1 (target opponent), 701.26a (tap); 502.3 + 611.2 (each tapped permanent skips its own controller's next
    // untap step); 613.1b (gain control, no end), 701.26b (untap)
    @Test
    fun nerissaHumblesTheDeep() = card(
        name = "Nerissa Humbles the Deep",
        cost = "{5}{U}{U}",
        type = "Enchantment — Saga",
        text = """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
            I — Create an 8/8 blue Kraken creature token with hexproof.
            II — Tap all nonland permanents target opponent controls. They don't untap during their controller's next untap step.
            III — Gain control of target permanent an opponent controls. Untap it.
        """,
    ) parsesTo abilities(
        chapter(1, create(creatureToken("Kraken", listOf(Color.Blue), 8, 8, listOf(Keyword.Hexproof)))),
        chapter(2,
            Step.Bind(Objects.Each(and(nonland, permanentFilter, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent"))))), "tapped"),
            tapIt(Objects.Bound("tapped")),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(Objects.Bound("tapped")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(Objects.Bound("tapped"))))),
            targets = listOf(targetOpponent)),
        chapter(3,
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("permanent")), Duration.Indefinitely)),
            untapIt(target("permanent")),
            targets = listOf(slot("permanent", and(permanentFilter, opponents)))),
    )

    // CR 604.3, 208.2a (a characteristic-defining toughness), 700.5 (devotion to black); 115.1 (up to two targets in any graveyards), 608.2c
    // (life for each creature card exiled this way)
    @Test
    fun velkarisRisenFromDust() = card(
        name = "Velkaris, Risen from Dust",
        cost = "{B}{B}",
        type = "Legendary Enchantment Creature — Demigod",
        pt = "2/*",
        text = """
            Velkaris's toughness is equal to your devotion to black. (Each {B} in the mana costs of permanents you control counts toward your devotion to black.)
            {1}{B}: Exile up to two target cards from graveyards. You gain 1 life for each creature card exiled this way.
        """,
    ) parsesTo abilities(
        static(Mechanic.SetPowerToughness(null, Value.Devotion(listOf(Color.Black), players = Players.You)), characteristicDefining = true),
        activated(manaCost("{1}{B}"),
            move(target("cards"), Zone.Exile, postBind = "exiled").thisWay(),
            Step.Do(Effect.GainLife(Players.You, Value.Count(Objects.Where(Objects.Bound("exiled"), creature)))),
            targets = listOf(slot("cards", and(cardFilter, inZone(Zone.Graveyard)), min = 0, max = 2))),
    )
}
