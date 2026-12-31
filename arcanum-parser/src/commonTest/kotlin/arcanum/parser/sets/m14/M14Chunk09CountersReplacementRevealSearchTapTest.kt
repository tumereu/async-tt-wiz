package arcanum.parser.sets.m14

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Doubled
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.SubtypeRef
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2014 chunk 09: putting counters, replacements, revealing, sacrificing, searching, defining power and toughness, and tapping. */
class M14Chunk09CountersReplacementRevealSearchTapTest {
    private val charge = CounterKind.Named("charge")
    private val wish = CounterKind.Named("wish")
    private val chargesOnThis: Value = Value.Of(NumericProperty.Counters(charge), Objects.Self, Combine.Single)
    private val enteringSelf = EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield)
    private val chosenType: ObjectFilter = ObjectFilter.Sub(SubtypeRef.Remembered("type"))
    private fun color(color: Color): ObjectFilter = ObjectFilter.OfColor(color)
    private fun entersWith(count: Int, kind: CounterKind) = static(Mechanic.Replacement(enteringSelf, modify = listOf(Modification.EntersWithCounters(kind, n(count)))))
    private fun handOf(player: PlayerFilter) = and(inZone(Zone.Hand), ObjectFilter.OwnedBy(player))

    // CR 603.3d, 513.1
    @Test
    fun hornbeastDrover() = card(
        name = "Hornbeast Drover",
        cost = "{2}{G}",
        type = "Creature — Elf Shaman",
        pt = "2/3",
        text = "At the beginning of your end step, put a +1/+1 counter on target Beast creature you control.",
    ) parsesTo abilities(
        triggered(yourEndStep, counters(target("creature")), targets = listOf(slot("creature", and(sub("Beast"), creature, you)))),
    )

    // CR 119.9, 702.15b
    @Test
    fun archangelOfDawnmere() = card(
        name = "Archangel of Dawnmere",
        cost = "{3}{W}{W}",
        type = "Creature — Angel",
        pt = "3/4",
        text = """
            Flying
            Lifelink (Damage dealt by this creature also causes you to gain that much life.)
            Whenever you gain life, put a +1/+1 counter on each creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Lifelink,
        triggered(on(EventPattern.GainLife(PlayerFilter.You)), counters(Objects.Each(creatureYouControl))),
    )

    // CR 603.6a, 603.5
    @Test
    fun vowOfTheElderGrove() = card(
        name = "Vow of the Elder Grove",
        cost = "{2}{G}",
        type = "Enchantment",
        text = "Whenever this enchantment or another enchantment you control enters, you may put a +1/+1 counter on target creature.",
    ) parsesTo abilities(
        triggered(enters(or(ObjectFilter.Is(Objects.Self), and(another, enchantment, you))),
            Step.May(listOf(counters(target("creature"))), Players.You), targets = listOf(slot("creature", creature))),
    )

    // CR 202.3, 608.2h: the counters as the Bomb last had them
    @Test
    fun notchedBomb() = card(
        name = "Notched Bomb",
        cost = "{2}",
        type = "Artifact",
        text = """
            {T}: Put a charge counter on this artifact.
            {T}, Sacrifice this artifact: Destroy each nonland permanent with mana value equal to the number of charge counters on this artifact.
        """,
    ) parsesTo abilities(
        activated(cost(tap), counters(Objects.Self, 1, charge)),
        activated(cost(tap, sacrificeSelf), destroy(Objects.Each(and(nonland, permanentFilter, ObjectFilter.ManaValue(Comparison.Equal, chargesOnThis))))),
    )

    // CR 601.2i, 603.2: during your turn is part of the trigger event
    @Test
    fun hexhideWolf() = card(
        name = "Hexhide Wolf",
        cost = "{1}{G}{G}",
        type = "Creature — Wolf",
        pt = "3/3",
        text = """
            Hexproof (This creature can't be the target of spells or abilities your opponents control.)
            Whenever an opponent casts a blue or black spell during your turn, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Hexproof,
        triggered(on(EventPattern.Cast(or(color(Color.Blue), color(Color.Black)), PlayerFilter.Opponent)), counters(Objects.Self),
            triggersOnlyIf = Condition.YourTurn),
    )

    // CR 707.5, 614.1c
    @Test
    fun mimicOfManyFaces() = card(
        name = "Mimic of Many Faces",
        cost = "{3}{U}",
        type = "Creature — Shapeshifter",
        pt = "0/0",
        text = "You may have this creature enter as a copy of any creature on the battlefield.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(enteringSelf, modify = listOf(Modification.EntersAsCopy(of = creature, optional = true)))),
    )

    // CR 607.2d, 614.1c, 601.2i, 613.4c
    @Test
    fun gateOfFates() = card(
        name = "Gate of Fates",
        cost = "{4}",
        type = "Artifact",
        text = """
            As this artifact enters, choose a creature type.
            Whenever you cast a spell of the chosen type, put a charge counter on this artifact.
            Creatures you control of the chosen type get +1/+1 for each charge counter on this artifact.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(enteringSelf, modify = listOf(Modification.AsEnters(listOf(
            Step.Choose(Choice.CreatureType, bind = "type", remember = true, chooser = Players.You)))))),
        triggered(youCast(chosenType), counters(Objects.Self, 1, charge)),
        static(Mechanic.ModifyPowerToughness(chargesOnThis, chargesOnThis), affects = Objects.Each(and(creature, you, chosenType))),
    )

    // CR 614.1d
    @Test
    fun commandingRegent() = card(
        name = "Commanding Regent",
        cost = "{1}{W}",
        type = "Creature — Human Noble",
        pt = "2/1",
        text = "Creatures your opponents control enter tapped.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(creatureOpponentControls, to = Zone.Battlefield), modify = listOf(Modification.EntersTapped))),
    )

    // CR 614.1c, 701.10e
    @Test
    fun verdantHydra() = card(
        name = "Verdant Hydra",
        cost = "{3}{G}{G}",
        type = "Creature — Hydra",
        pt = "0/0",
        text = """
            Trample
            This creature enters with four +1/+1 counters on it.
            Whenever this creature attacks, double the number of +1/+1 counters on each creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        entersWith(4, p1p1),
        triggered(attacksSelf, doing(Effect.Action(KeywordAction.Double(Doubled.Counters(Objects.Each(creatureYouControl), p1p1))))),
    )

    // CR 614.1a, 109.5: a red instant or sorcery spell, or a red planeswalker, either controlled by you
    @Test
    fun emberfistGauntlet() = card(
        name = "Emberfist Gauntlet",
        cost = "{5}",
        type = "Artifact",
        text = "If a red instant or sorcery spell you control or a red planeswalker you control would deal damage to a permanent or player, " +
            "it deals that much damage plus 2 to that permanent or player instead.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(
            EventPattern.Damage(and(or(
                and(or(and(color(Color.Red), instant, spellFilter), and(color(Color.Red), sorcery, spellFilter)), you),
                and(color(Color.Red), ObjectFilter.Type(CardType.Planeswalker)),
            ), you), RecipientFilter()),
            modify = listOf(Modification.AddAmount(n(2))))),
    )

    // CR 614.1c, 602.1a, 701.23
    @Test
    fun ringOfThriceWishing() = card(
        name = "Ring of Thrice Wishing",
        cost = "{5}",
        type = "Artifact",
        text = """
            This artifact enters with three wish counters on it.
            {5}, {T}, Remove a wish counter from this artifact: Search your library for a card, put that card into your hand, then shuffle.
        """,
    ) parsesTo abilities(
        entersWith(3, wish),
        activated(cost(mana("{5}"), tap, CostPart.RemoveCounters(wish, amount = n(1), from = CostObjects.Self)),
            search(cardFilter), move(Objects.Bound("found"), Zone.Hand), shuffle),
    )

    // CR 606.4, 701.20a, 114.1
    @Test
    fun sorrelVoiceOfBeasts() = card(
        name = "Sorrel, Voice of Beasts",
        cost = "{4}{G}{G}",
        type = "Legendary Planeswalker — Garruk",
        loyalty = "4",
        text = """
            [+1]: Reveal the top five cards of your library. Put all creature cards revealed this way into your hand and the rest on the bottom of your library in any order.
            [−3]: You may put a green creature card from your hand onto the battlefield.
            [−7]: You get an emblem with "Whenever you cast a creature spell, you may search your library for a creature card, put it onto the battlefield, then shuffle."
        """,
    ) parsesTo abilities(
        loyalty(1,
            doing(Effect.Reveal(Objects.LibraryCards(of = Players.You, count = n(5), fromTop = true), bind = "seen")),
            move(Objects.Where(Objects.Bound("seen"), creature), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Where(Objects.Bound("seen"), creature)), Zone.Library, position = -1)),
        loyalty(-3,
            Step.Choose(Choice.Objects(filter = and(color(Color.Green), creature, handOf(PlayerFilter.You)), min = n(0), max = n(1)),
                bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield)),
        loyalty(-7, doing(Effect.CreateEmblem(listOf(
            triggered(youCast(creature),
                Step.May(listOf(search(creature), move(Objects.Bound("found"), Zone.Battlefield), shuffle), player = Players.You))), Players.You))),
    )

    // CR 701.20a, 608.2d: you choose, and must when there is one
    @Test
    fun gravebaneGhoul() = card(
        name = "Gravebane Ghoul",
        cost = "{1}{B}{B}",
        type = "Creature — Zombie Warrior",
        pt = "3/1",
        text = """
            Intimidate (This creature can't be blocked except by artifact creatures and/or creatures that share a color with it.)
            When this creature enters, target opponent reveals their hand. You choose a green or white creature card from it and exile that card.
        """,
    ) parsesTo abilities(
        Keyword.Intimidate,
        triggered(entersSelf,
            doing(Effect.Reveal(Objects.Each(handOf(PlayerFilter.Is(Players.Target("opponent")))), bind = "revealed")),
            Step.Choose(Choice.Objects(and(or(color(Color.Green), color(Color.White)), creature), n(1), n(1), from = Objects.Bound("revealed")),
                bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
            targets = listOf(targetOpponent)),
    )

    // CR 701.21a: the targeted player chooses, among creatures of theirs that attack or block
    @Test
    fun heavenlyFlare() = card(
        name = "Heavenly Flare",
        cost = "{W}{W}",
        type = "Instant",
        text = "Target player sacrifices an attacking or blocking creature of their choice.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Objects(and(or(attacking, ObjectFilter.HasStatus(Status.Blocking)), creature,
                ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player")))), n(1), n(1)), bind = "sacrificed", chooser = Players.Target("player")),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            targets = listOf(targetPlayer)),
    )

    // CR 701.23a, 201.4: one card, with either name
    @Test
    fun fenbrewHag() = card(
        name = "Fenbrew Hag",
        cost = "{3}{B}",
        type = "Creature — Human Warlock",
        pt = "1/3",
        text = "{2}, {T}: Search your library for a card named Pustulent Eft or Seething Cauldron, put it onto the battlefield tapped, then shuffle.",
    ) parsesTo abilities(
        activated(cost(mana("{2}"), tap),
            search(or(ObjectFilter.Named("Pustulent Eft"), ObjectFilter.Named("Seething Cauldron"))),
            move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle),
    )

    // CR 604.3, 613.4a
    @Test
    fun dreadCourser() = card(
        name = "Dread Courser",
        cost = "{5}{B}",
        type = "Creature — Nightmare Horse",
        pt = "*/*",
        text = """
            Flying (This creature can't be blocked except by creatures with flying or reach.)
            Dread Courser's power and toughness are each equal to the number of Swamps you control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.SetPowerToughness(count(and(sub("Swamp"), you)), count(and(sub("Swamp"), you))), characteristicDefining = true),
    )

    // CR 601.2c
    @Test
    fun zephyrAttendant() = card(
        name = "Zephyr Attendant",
        cost = "{4}{U}",
        type = "Creature — Elemental",
        pt = "4/3",
        text = """
            Flying
            {2}{U}: Tap target creature with flying.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(manaCost("{2}{U}"), tapIt(target("creature")), targets = listOf(slot("creature", and(creature, kw(Keyword.Flying.kind))))),
    )

    // CR 608.2d, 608.2c
    @Test
    fun piousSummons() = card(
        name = "Pious Summons",
        cost = "{6}{W}",
        type = "Sorcery",
        text = "Tap any number of untapped creatures you control. Create a 4/4 white Angel creature token with flying for each creature tapped this way.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Objects(and(not(tapped), creature, you), min = n(0), max = null), bind = "tapped", chooser = Players.You),
            tapIt(Objects.Bound("tapped")),
            create(creatureToken("Angel", listOf(Color.White), 4, 4, abilities = listOf(Keyword.Flying)), Value.Count(Objects.Bound("tapped")))),
    )

    // CR 611.2b, 302.6
    @Test
    fun tideshackleMage() = card(
        name = "Tideshackle Mage",
        cost = "{U}{U}",
        type = "Creature — Merfolk Wizard",
        pt = "2/2",
        text = "When this creature enters, tap target red or green creature an opponent controls. " +
            "That creature doesn't untap during its controller's untap step for as long as you control this creature.",
    ) parsesTo abilities(
        triggered(entersSelf, tapIt(target("permanent")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("permanent")), Duration.AsLongAs(Condition.ObjectMatches(Objects.Self, you)))),
            targets = listOf(slot("permanent", and(or(color(Color.Red), color(Color.Green)), creature, opponents)))),
    )
}
