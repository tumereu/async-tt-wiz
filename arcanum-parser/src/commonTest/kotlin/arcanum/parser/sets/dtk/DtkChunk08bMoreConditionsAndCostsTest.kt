package arcanum.parser.sets.dtk

import arcanum.api.Ability
import arcanum.api.AbilityKind
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.ObjectMark
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DTK chunk 08b: rebound for the next spell from your hand, a Dragon revealed or controlled asked by a trigger, mana for face-down cards, permanents that
 * can't be targeted this turn, tokens for each target destroyed, damage by a returned card's mana value, and a creature the size of the card it exiled. */
class DtkChunk08bMoreConditionsAndCostsTest {
    private val instantOrSorcery = or(instant, sorcery)
    private val flyingDragon = creatureToken("Dragon", listOf(Color.Red), 4, 4, abilities = listOf(Keyword.Flying))
    private val exiledCard = Objects.Remembered("exiled")

    // CR 606; CR 603.7b, 702.88a: once, for a spell cast from the hand; CR 114.2, 101.2: the emblem
    @Test
    fun sayraTranscended() = card(
        name = "Sayra Transcended",
        cost = "{2}{W}{U}",
        type = "Legendary Planeswalker — Narset",
        loyalty = "6",
        text = """
            [+1]: Look at the top card of your library. If it's a noncreature, nonland card, you may reveal it and put it into your hand.
            [−2]: When you next cast an instant or sorcery spell from your hand this turn, it gains rebound. (Exile the spell as it resolves. At the beginning of your next upkeep, you may cast that card from exile without paying its mana cost.)
            [−9]: You get an emblem with "Your opponents can't cast noncreature spells."
        """,
    ) parsesTo abilities(
        loyalty(1,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true), Players.You, bind = "seen")),
            ifThen(Condition.ObjectMatches(Objects.Bound("seen"), and(not(creature), nonland)), Step.May(listOf(
                doing(Effect.Reveal(Objects.Bound("seen"))),
                move(Objects.Bound("seen"), Zone.Hand),
            ), Players.You))),
        loyalty(-2, doing(Effect.CreateDelayedTrigger(
            on(EventPattern.Cast(and(instantOrSorcery, spellFilter, ObjectFilter.OwnedBy(PlayerFilter.You)), PlayerFilter.You, from = Zone.Hand)),
            Instructions(steps = listOf(doing(Effect.ApplyMechanics(listOf(has(Keyword.Rebound)), Affected.Objects(Objects.EventObject(EventRole.Object)),
                Duration.Indefinitely)))),
            Duration.EndOfTurn))),
        loyalty(-9, doing(Effect.CreateEmblem(listOf(playerStatic(Mechanic.CantCast(and(noncreatureSpell, spellFilter)), players = Players.Each(PlayerFilter.Opponent))),
            Players.You))),
    )

    // CR 603.4: the condition is an intervening "if" about the spell the creature was (CR 400.7d)
    @Test
    fun speakerOfStormscale() = card(
        name = "Speaker of Stormscale",
        cost = "{1}{W}",
        type = "Creature — Bird Monk",
        pt = "0/4",
        text = """
            As an additional cost to cast this spell, you may reveal a Dragon card from your hand.
            Defender, flying
            When this creature enters, if you revealed a Dragon card or controlled a Dragon as you cast this spell, draw a card.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(CostPart.Reveal(CostObjects.Choose(sub("Dragon"), n(1)))), optional = true)),
        Keyword.Defender,
        Keyword.Flying,
        triggered(entersSelf, draw(1), interveningIf = Condition.Or(listOf(
            Condition.Paid(null, times = 1, of = Objects.Self),
            Condition.AsCast(Condition.Exists(and(sub("Dragon"), you), atLeast = 1)),
        ))),
    )

    // CR 106.6, 701.40b (a manifested card's mana cost, not its disguise cost), 702.37b, e (megamorph costs are morph costs)
    @Test
    fun mistveilSchemer() = card(
        name = "Mistveil Schemer",
        cost = "{1}{U}",
        type = "Creature — Snake Wizard",
        pt = "0/4",
        text = "{T}: Add {C}. Spend this mana only to cast a face-down creature spell, pay a mana cost to turn a manifested creature face up, or pay a morph cost. (A megamorph cost is a morph cost.)",
    ) parsesTo abilities(
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{C}")!!), restriction = or(
            and(spellFilter, ObjectFilter.HasStatus(Status.FaceDown), creature),
            and(ObjectFilter.AbilityOf(kind = AbilityKind.TurnFaceUp, source = ObjectFilter.HasStatus(Status.Marked(ObjectMark.Manifested))),
                not(ObjectFilter.AbilityOf(keyword = Keyword.Disguise.Kind))),
            ObjectFilter.AbilityOf(kind = AbilityKind.TurnFaceUp, keyword = Keyword.Morph.Kind),
        )), Players.You))),
    )

    // CR 611.2c: every permanent you control as the turn goes on; only spells, not abilities
    @Test
    fun showOfMastery() = card(
        name = "Show of Mastery",
        cost = "{1}{G}",
        type = "Instant",
        text = """
            Choose one —
            • Destroy target blue or black noncreature permanent.
            • Permanents you control can't be the targets of blue or black spells your opponents control this turn.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(destroy(target("permanent")), targets = listOf(slot("permanent",
                and(or(ObjectFilter.OfColor(Color.Blue), ObjectFilter.OfColor(Color.Black)), not(creature), permanentFilter)))),
            mode(untilEndOfTurn(Objects.Each(and(permanentFilter, you)), Mechanic.CantBeTargeted(by =
                and(or(ObjectFilter.OfColor(Color.Blue), ObjectFilter.OfColor(Color.Black)), spellFilter, opponents)))),
        ))),
    )

    // CR 700.2b, 400.7, 110.2a
    @Test
    fun cloisterExemplars() = card(
        name = "Cloister Exemplars",
        cost = "{2}{W}{W}",
        type = "Creature — Human Monk",
        pt = "4/4",
        text = """
            Whenever you cast a noncreature spell, choose one —
            • Tap target creature.
            • This creature gains first strike and lifelink until end of turn.
            • Exile this creature, then return it to the battlefield tapped under its owner's control.
        """,
    ) parsesTo abilities(
        Ability.Triggered(youCast(noncreatureSpell), Instructions(modes = modes(
            mode(tapIt(target("creature")), targets = listOf(slot("creature", creature))),
            mode(gains(Objects.Self, Keyword.FirstStrike, Keyword.Lifelink)),
            mode(move(Objects.Self, Zone.Exile, postBind = "exiled"),
                move(Objects.Bound("exiled"), Zone.Battlefield, tapped = true, controller = Players.OwnerOf(Objects.Bound("exiled")))),
        ))),
    )

    // CR 608.2h, 701.8a: the last controller of each creature really destroyed
    @Test
    fun wyrmfallMetamorphosis() = card(
        name = "Wyrmfall Metamorphosis",
        cost = "{4}{R}{R}",
        type = "Sorcery",
        text = "Destroy any number of target creatures. For each creature destroyed this way, its controller creates a 4/4 red Dragon creature token with flying.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Destroy(target("creatures"), preBind = "destroyed")),
            Step.ForEach(Each.Objects(Objects.Bound("destroyed")), "creature",
                listOf(doing(Effect.CreateToken(flyingDragon, n(1), Players.ControllerOf(Objects.Bound("creature")))))),
            targets = listOf(slot("creatures", creature, min = 0, max = null))),
    )

    // CR 400.7j, 608.2h: "that card" is the returned card, found in the hand
    @Test
    fun magmaEpiphany() = card(
        name = "Magma Epiphany",
        cost = "{5}{R}{R}",
        type = "Sorcery",
        text = "Return target instant or sorcery card from your graveyard to your hand. Magma Epiphany deals damage equal to that card's mana value to each creature your opponents control. Exile Magma Epiphany.",
    ) parsesTo abilities(
        spell(
            move(target("card"), Zone.Hand, postBind = "returned"),
            damage(Value.Of(NumericProperty.ManaValue, Objects.Bound("returned"), Combine.Single), toObjects(Objects.Each(creatureOpponentControls))),
            move(Objects.Self, Zone.Exile),
            targets = listOf(slot("card", inYourGraveyard(instantOrSorcery)))),
    )

    // CR 614.1c, 607.2a, 604.3: linked to the card it exiled, for as long as that card is in exile (CR 400.7); CR 118.12: cast only if sacrificed
    @Test
    fun walkingGrimoire() = card(
        name = "Walking Grimoire",
        cost = "{3}{U}",
        type = "Creature — Avatar",
        pt = "*/*",
        text = """
            As this creature enters, exile an instant or sorcery card from your graveyard.
            Walking Grimoire's power and toughness are each equal to the exiled card's mana value.
            Whenever this creature deals combat damage, you may sacrifice it. If you do, you may cast the exiled card without paying its mana cost.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.AsEnters(listOf(
            Step.Pay(Cost(listOf(CostPart.Exile(CostObjects.Choose(inYourGraveyard(instantOrSorcery), count = n(1)), from = Zone.Graveyard,
                postBind = "exiled", remember = "exiled"))), payer = Players.You, mandatory = true, bind = "paid"),
        ))))),
        Value.Of(NumericProperty.ManaValue, Objects.Where(exiledCard, inZone(Zone.Exile)), Combine.Total).let {
            static(Mechanic.SetPowerToughness(it, it), characteristicDefining = true)
        },
        triggered(on(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(), combat = true, per = arcanum.api.DamageOccurrence.Source)),
            Step.Pay(steps = listOf(sacrificeIt), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), Step.May(listOf(doing(Effect.Cast(exiledCard, arcanum.api.PlayKind.Cast, withoutPaying = true, caster = Players.You))), Players.You))),
    )
}
