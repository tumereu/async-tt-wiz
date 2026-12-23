package arcanum.parser.sets.dom

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.CountersToPut
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Dominaria chunk 04: types added and set by resolving effects (CR 205.1b, 611.2c, 613.1d), cards cast from exile and graveyards
 * (CR 601.3, 607.2a), choices made as an ability resolves, at random or by an opponent (CR 608.2d), prevention from a chosen source (CR 609.7a,
 * 615.7), a player who can't lose (CR 104.3b) and hexproof players (CR 702.11c).
 */
class DomChunk04EffectsTest {
    private val sagaReminder = "(As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)"
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val notYours = ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))
    private val inYourHand = and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))
    /** "historic": artifacts, legendaries and Sagas (CR 700.6). */
    private val historic = or(artifact, legendary, sub("Saga"))
    private fun chosen() = Objects.Bound("chosen")
    /** "a source of your choice": a permanent, a spell on the Stack, a face-up object in the command zone or an object something waiting
     * refers to (CR 609.7a). */
    private val sourceOfYourChoice = Choice.Objects(or(inZone(Zone.Battlefield), and(inZone(Zone.Stack), spellFilter), inZone(Zone.Command)), n(1), n(1), orReferredTo = true)

    // CR 611.2c: the artifacts controlled as chapter III resolves; CR 205.1b: "artifact creatures" keeps their other types; CR 613.4b: base 5/5
    @Test
    fun theRelicUprising() = card(
        name = "The Relic Uprising",
        cost = "{3}{U}",
        type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I, II — Look at the top five cards of your library. You may reveal an artifact card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
            III — Artifacts you control become artifact creatures with base power and toughness 5/5 until end of turn.
        """,
    ) parsesTo abilities(
        chapters(listOf(1, 2),
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(5), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(artifact, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(chosen())),
            move(chosen(), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), chosen()), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
        chapter(3, untilEndOfTurn(Objects.Each(and(artifact, you)),
            Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature)), Mechanic.SetPowerToughness(n(5), n(5)))),
    )

    // CR 205.1b: "becomes an artifact in addition to its other types" for as long as it stays (CR 611.2a); CR 115.6: up to one target
    @Test
    fun scripturesOfTheMachineChoir() = card(
        name = "Scriptures of the Machine Choir",
        cost = "{2}{B}{B}",
        type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I — Put a +1/+1 counter on up to one target creature. That creature becomes an artifact in addition to its other types.
            II — Destroy all nonartifact creatures.
            III — Exile all opponents' graveyards.
        """,
    ) parsesTo abilities(
        chapter(1,
            counters(target("creature")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.SetTypes(add = listOf(CardType.Artifact))), Affected.Objects(target("creature")), Duration.Indefinitely)),
            targets = listOf(slot("creature", creature, min = 0))),
        chapter(2, destroy(Objects.Each(and(not(artifact), creature)))),
        chapter(3, doing(Effect.Move(Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Opponent))), Destination(Zone.Exile)))),
    )

    // CR 607.2a: the cards its own abilities exiled; CR 601.3: spells cast from exile with normal timing, no land played
    @Test
    fun vessaKeeperOfRelics() = card(
        name = "Vessa, Keeper of Relics",
        cost = "{1}{U}{B}",
        type = "Legendary Creature — Human Artificer",
        pt = "2/2",
        text = """
            When Vessa enters, you may exile target historic card from your graveyard. (Artifacts, legendaries, and Sagas are historic.)
            You may cast spells from among cards exiled with Vessa.
            {4}, {T}: Exile the top card of your library.
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.May(listOf(
                doing(Effect.Move(target("card"), Destination(Zone.Exile), postBind = "exiled")),
                doing(Effect.Remember("exiled", Objects.Bound("exiled")))), Players.You),
            targets = listOf(slot("card", inYourGraveyard(historic)))),
        Ability.Static(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, holder = PlayerFilter.You)), affects = Affected.Objects(Objects.Remembered("exiled"))),
        activated(cost(mana("{4}"), tap),
            doing(Effect.Move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Destination(Zone.Exile), postBind = "exiled")),
            doing(Effect.Remember("exiled", Objects.Bound("exiled")))),
    )

    // CR 601.3: a permission to cast it from each of two zones (one ability)
    @Test
    fun grizzikTheUndying() = card(
        name = "Grizzik, the Undying",
        cost = "{1}{R}{R}",
        type = "Legendary Creature — Goblin",
        pt = "2/1",
        text = "You may cast this card from your graveyard or from exile.",
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Cast, holder = PlayerFilter.You), Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, holder = PlayerFilter.You)),
            affects = Affected.Objects(Objects.Self)),
    )

    // CR 608.2d: four permanents chosen as it resolves (all of them when fewer); CR 603.4: the condition again on resolution; CR 608.2c: "those
    // permanents" are the ones the condition counts
    @Test
    fun scattershotBarrage() = card(
        name = "Scattershot Barrage",
        cost = "{5}{R}",
        type = "Enchantment",
        text = """
            When this enchantment enters, choose four nonenchantment permanents you don't control and put an aim counter on each of them.
            At the beginning of your end step, if two or more permanents you don't control have an aim counter on them, destroy one of those permanents at random.
        """,
    ) parsesTo run {
        val aim = CounterKind.Named("aim")
        val aimed = and(permanentFilter, notYours, ObjectFilter.HasCounter(aim, atLeast = 1))
        abilities(
            triggered(entersSelf,
                Step.Choose(Choice.Objects(and(not(enchantment), permanentFilter, notYours), n(4), n(4)), bind = "chosen", chooser = Players.You),
                counters(chosen(), 1, aim)),
            triggered(stepBegins(TurnStep.End, PlayerFilter.You),
                destroy(Objects.Random(Objects.Each(aimed), n(1))),
                interveningIf = Condition.Exists(aimed, atLeast = 2)),
        )
    }

    // CR 608.2d: the opponent chooses as it resolves (with several, the controller picks which one, as for Wake to Slaughter); CR 122.1: the silver
    // counter goes with the card into exile; CR 613.4c: the Construct counts artifacts
    @Test
    fun teodorHeirOfRelics() = card(
        name = "Teodor, Heir of Relics",
        cost = "{4}",
        type = "Legendary Planeswalker — Karn",
        loyalty = "5",
        text = """
            [+1]: Reveal the top two cards of your library. An opponent chooses one of them. Put that card into your hand and exile the other with a silver counter on it.
            [−1]: Put a card you own with a silver counter on it from exile into your hand.
            [−2]: Create a 0/0 colorless Construct artifact creature token with "This token gets +1/+1 for each artifact you control."
        """,
    ) parsesTo run {
        val silver = CounterKind.Named("silver")
        val artifacts = count(and(artifact, you))
        abilities(
            loyalty(1,
                doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(2), fromTop = true), bind = "revealed")),
                Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen",
                    chooser = Players.Each(PlayerFilter.Opponent)),
                move(chosen(), Zone.Hand),
                doing(Effect.Move(Objects.Except(Objects.Bound("revealed"), chosen()), Destination(Zone.Exile, counters = listOf(CountersToPut(silver, n(1))))))),
            loyalty(-1,
                Step.Choose(Choice.Objects(and(cardFilter, ObjectFilter.OwnedBy(PlayerFilter.You), ObjectFilter.HasCounter(silver, atLeast = 1), inZone(Zone.Exile)),
                    n(1), n(1)), bind = "chosen", chooser = Players.You),
                move(chosen(), Zone.Hand)),
            loyalty(-2, create(creatureToken("Construct", emptyList(), 0, 0, types = listOf(CardType.Artifact, CardType.Creature),
                abilities = listOf(static(Mechanic.ModifyPowerToughness(artifacts, artifacts)))))),
        )
    }

    // CR 205.4e: a legendary sorcery's own restriction; "nonland permanents that aren't legendary" are the nonlegendary ones (CR 205.4a)
    @Test
    fun sovereignsPurgingLight() = card(
        name = "Sovereign's Purging Light",
        cost = "{4}{W}",
        type = "Legendary Sorcery",
        text = """
            (You may cast a legendary sorcery only if you control a legendary creature or planeswalker.)
            Exile all nonland permanents that aren't legendary.
        """,
    ) parsesTo abilities(
        spell(doing(Effect.Move(Objects.Each(and(not(legendary), not(land), permanentFilter)), Destination(Zone.Exile)))),
    )

    // CR 702.4a: double strike for the creatures that have first strike (CR 613.8a: after an effect that grants it)
    @Test
    fun amaraPrideOfTheLance() = card(
        name = "Amara, Pride of the Lance",
        cost = "{3}{W}",
        type = "Legendary Creature — Human Knight",
        pt = "2/2",
        text = """
            Double strike
            Creatures you control with first strike have double strike.
        """,
    ) parsesTo abilities(
        Keyword.DoubleStrike,
        static(has(Keyword.DoubleStrike), affects = Objects.Each(and(creature, you, kw(Keyword.FirstStrike.kind)))),
    )

    // CR 613.4c: its own Auras and Equipment, counted continuously
    @Test
    fun heraldOfTheBlazingArms() = card(
        name = "Herald of the Blazing Arms",
        cost = "{1}{R}",
        type = "Creature — Human Warrior",
        pt = "1/1",
        text = """
            Trample
            This creature gets +2/+2 for each Aura and Equipment attached to it.
        """,
    ) parsesTo run {
        val twice = Value.Times(Value.Count(Objects.AttachmentsOf(Objects.Self, or(sub("Aura"), sub("Equipment")))), 2)
        abilities(Keyword.Trample, static(Mechanic.ModifyPowerToughness(twice, twice)))
    }

    // CR 106.6: restricted mana; CR 701.9a: up to three discarded, then as many drawn; CR 114.2, 601.3, 614.1a: the emblem's permission and its
    // replacement for the spells cast with it
    @Test
    fun serisVandar() = card(
        name = "Seris Vandar",
        cost = "{2}{R}{R}{R}",
        type = "Legendary Planeswalker — Jaya",
        loyalty = "5",
        text = """
            [+1]: Add {R}{R}{R}. Spend this mana only to cast instant or sorcery spells.
            [+1]: Discard up to three cards, then draw that many cards.
            [−8]: You get an emblem with "You may cast instant and sorcery spells from your graveyard. If a spell cast this way would be put into your graveyard, exile it instead."
        """,
    ) parsesTo abilities(
        loyalty(1, doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{R}{R}{R}")!!), restriction = and(spellFilter, or(instant, sorcery))), Players.You))),
        loyalty(1,
            Step.Choose(Choice.Objects(inYourHand, n(0), n(3)), bind = "chosen", chooser = Players.You),
            doing(Effect.Discard(Players.You, n(3), ObjectFilter.Any, objects = chosen())),
            doing(Effect.Draw(Players.You, Value.Count(chosen())))),
        loyalty(-8, doing(Effect.CreateEmblem(listOf(Ability.Static(listOf(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Cast, holder = PlayerFilter.You,
            resultingSpell = or(instant, sorcery), then = Destination(Zone.Exile), thenInsteadOf = Zone.Graveyard)),
            affects = Affected.Objects(Objects.Each(inYourGraveyard())))), players = Players.You))),
    )

    // CR 104.3b: it can't lose; CR 119.3, 603.2: one trigger per life-loss event, as many objects exiled as life lost (all of them when fewer, CR
    // 609.3); CR 603.6c, 104.3e: leaves the battlefield, then its controller loses
    @Test
    fun masteryOfTheUndyingThrone() = card(
        name = "Mastery of the Undying Throne",
        cost = "{3}{B}{B}{B}",
        type = "Legendary Enchantment",
        text = """
            Hexproof
            You can't lose the game.
            Whenever you gain life, draw that many cards.
            Whenever you lose life, for each 1 life you lost, exile a permanent you control or a card from your hand or graveyard.
            When Mastery of the Undying Throne leaves the battlefield, you lose the game.
        """,
    ) parsesTo abilities(
        Keyword.Hexproof,
        playerStatic(Mechanic.CantLoseGame),
        triggered(on(EventPattern.GainLife(PlayerFilter.You)), doing(Effect.Draw(Players.You, Value.EventAmount))),
        triggered(on(EventPattern.LoseLife(PlayerFilter.You)),
            Step.Choose(Choice.Objects(or(and(permanentFilter, you), inYourHand, inYourGraveyard()), Value.EventAmount, Value.EventAmount), bind = "chosen",
                chooser = Players.You),
            move(chosen(), Zone.Exile)),
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield)), doing(Effect.LoseGame(Players.You))),
    )

    // CR 702.11c: a player with hexproof; CR 702.11b: the planeswalkers and the other creatures (one ability over both groups)
    @Test
    fun ovalaVoiceOfShelter() = card(
        name = "Ovala, Voice of Shelter",
        cost = "{3}{W}",
        type = "Legendary Creature — Angel",
        pt = "3/4",
        text = """
            Flying
            You, planeswalkers you control, and other creatures you control have hexproof.
            {4}{G}{G}: Put a +1/+1 counter on each creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Ability.Static(listOf(Mechanic.CantBeTargeted(by = ObjectFilter.ControlledBy(PlayerFilter.Opponent), hexproof = true)), affects = Affected.Players(Players.You)),
        static(has(Keyword.Hexproof), affects = Objects.Each(or(and(planeswalker, you), and(another, creature, you)))),
        activated(cost(mana("{4}{G}{G}")), counters(Objects.Each(and(creature, you)))),
    )

    // CR 609.7a: the source chosen as it resolves; CR 615.7: a shield of 3 for the target, only against that source
    @Test
    fun soothingGrace() = card(
        name = "Soothing Grace",
        cost = "{W}",
        type = "Instant",
        text = "Prevent the next 3 damage that would be dealt to any target this turn by a source of your choice. You gain 3 life.",
    ) parsesTo abilities(
        spell(
            Step.Choose(sourceOfYourChoice, bind = "source", chooser = Players.You),
            doing(Effect.PreventDamage(toAny, n(3), from = ObjectFilter.Is(Objects.Bound("source")), duration = Duration.EndOfTurn)),
            gainLife(3),
            targets = listOf(anyTarget)),
    )

    // CR 115.1, 608.2b: a target with the greatest power among the creatures you control (any of the tied ones), checked again on resolution
    @Test
    fun triumphOfTheVanguard() = card(
        name = "Triumph of the Vanguard",
        cost = "{1}{W}",
        type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I, II — Put a +1/+1 counter on target creature you control with the greatest power.
            III — Target creature you control with the greatest power gains flying, first strike, and lifelink until end of turn.
        """,
    ) parsesTo run {
        val yours = and(creature, you)
        val greatest = slot("creature", and(yours, ObjectFilter.Power(Comparison.AtLeast, Value.Of(NumericProperty.Power, Objects.Each(yours), Combine.Greatest))))
        abilities(
            chapters(listOf(1, 2), counters(target("creature")), targets = listOf(greatest)),
            chapter(3, gains(target("creature"), Keyword.Flying, Keyword.FirstStrike, Keyword.Lifelink), targets = listOf(greatest)),
        )
    }

    // CR 115.6: each target up to one; CR 110.2: under your control; CR 608.2n: the spell exiles itself instead of going to the graveyard
    @Test
    fun sovereignsProfaneTithe() = card(
        name = "Sovereign's Profane Tithe",
        cost = "{4}{B}",
        type = "Legendary Sorcery",
        text = """
            (You may cast a legendary sorcery only if you control a legendary creature or planeswalker.)
            Put up to one target creature or planeswalker card from a graveyard onto the battlefield under your control. Destroy up to one target creature or planeswalker. Exile Sovereign's Profane Tithe.
        """,
    ) parsesTo abilities(
        spell(
            move(target("card"), Zone.Battlefield, controller = Players.You),
            destroy(target("permanent")),
            move(Objects.Self, Zone.Exile),
            targets = listOf(slot("card", and(or(creature, planeswalker), inZone(Zone.Graveyard)), min = 0),
                slot("permanent", or(creature, planeswalker), min = 0))),
    )
}
