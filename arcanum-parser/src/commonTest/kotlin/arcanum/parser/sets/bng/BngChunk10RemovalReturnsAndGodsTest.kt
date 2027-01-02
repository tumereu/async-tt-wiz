package arcanum.parser.sets.bng

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.EventPattern
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Born of the Gods chunk 10 (and 11's one card): removal, returns from the graveyard, draws and their limit, the library's top card, legends,
 * a prevention shield, searches, two Gods, and mana for a tapped creature. */
class BngChunk10RemovalReturnsAndGodsTest {
    /** "As long as your devotion to [colors] is less than seven, [this] isn't a creature." (CR 700.5, 700.5a; layer 4, CR 613.1d) */
    private fun notACreatureBelowSeven(vararg colors: Color): Ability = static(Mechanic.SetTypes(remove = listOf(CardType.Creature)),
        condition = Condition.Compare(Value.Devotion(colors.toList(), Players.You), Comparison.Less, n(7)))

    // ---- Destroy, exile

    // CR 115.1, 608.2b: untapped as it's targeted, and still as it resolves
    @Test
    fun snuffTheResting() = card(
        name = "Snuff the Resting",
        cost = "{1}{B}{B}",
        type = "Sorcery",
        text = "Destroy target untapped creature.",
    ) parsesTo abilities(
        spell(destroy(target("creature")), targets = listOf(slot("creature", and(not(tapped), creature)))),
    )

    // CR 603.3d: the target is mandatory, destroying it is optional
    @Test
    fun veilrenderWarrior() = card(
        name = "Veilrender Warrior",
        cost = "{3}{G}",
        type = "Creature — Human Warrior",
        pt = "2/1",
        text = "When this creature enters, you may destroy target Aura.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(destroy(target("Aura"))), Players.You), targets = listOf(slot("Aura", sub("Aura")))),
    )

    // CR 700.2: one or both modes, each with a target of its own
    @Test
    fun dawnRiteAndDuskRite() = card(
        name = "Dawn Rite and Dusk Rite",
        cost = "{2}{W}{W}",
        type = "Sorcery",
        text = """
            Choose one or both —
            • Return target enchantment card from your graveyard to your hand.
            • Destroy target enchantment.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(enchantment)))),
            mode(destroy(target("enchantment")), targets = listOf(slot("enchantment", enchantment))),
            min = 1, max = 2,
        ))),
    )

    // CR 111.10c
    @Test
    fun aurifyTheFallen() = card(
        name = "Aurify the Fallen",
        cost = "{3}{B}",
        type = "Sorcery",
        text = """Exile target creature. Create a Gold token. (It's an artifact with "Sacrifice this token: Add one mana of any color.")""",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Exile), create(TokenSpec.Predefined("Gold")), targets = listOf(slot("creature", creature))),
    )

    // ---- Draws

    // CR 700.5, 107.3i, 608.2h: one X, found once, whatever the draws change
    @Test
    fun titheOfTheNinthNight() = card(
        name = "Tithe of the Ninth Night",
        cost = "{4}{B}",
        type = "Sorcery",
        text = "You draw X cards and you lose X life, where X is your devotion to black. (Each {B} in the mana costs of permanents you control counts toward your devotion to black.)",
    ) parsesTo abilities(
        spell(
            Step.BindValue(Value.Devotion(listOf(Color.Black), Players.You), "X"),
            doing(Effect.Draw(Players.You, Value.Bound("X"))),
            doing(Effect.LoseLife(Players.You, Value.Bound("X"))),
        ),
    )

    // CR 121.2, 101.2: its controller too
    @Test
    fun wardenOfTheWindingHalls() = card(
        name = "Warden of the Winding Halls",
        cost = "{1}{W}",
        type = "Enchantment Creature — Spirit",
        pt = "3/1",
        text = "Each player can't draw more than one card each turn.",
    ) parsesTo abilities(
        playerStatic(Mechanic.MaxDrawsPerTurn(1), players = Players.Each(PlayerFilter.Any)),
    )

    // ---- The library

    // CR 401.5 (the revealed top card), 305.1 (only lands are played from there), 207.2c (landfall)
    @Test
    fun hearthgladeCourser() = card(
        name = "Hearthglade Courser",
        cost = "{1}{G}{G}",
        type = "Enchantment Creature — Centaur",
        pt = "2/4",
        text = """
            Play with the top card of your library revealed.
            You may play lands from the top of your library.
            Landfall — Whenever a land you control enters, you gain 1 life.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.MayLookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true), reveal = true)),
        static(Mechanic.MayPlay(Zone.Library, PlayKind.Land, topOnly = true, holder = PlayerFilter.You),
            affects = Objects.Each(and(inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You)))),
        triggered(landfall, gainLife(1), abilityWord = "Landfall"),
    )

    // CR 613.4c: the others are counted for each legend; CR 107.3a: X announced with the activation; CR 401.4: a random order
    @Test
    fun hallOfTheSevenChampions() = card(
        name = "Hall of the Seven Champions",
        cost = "{5}",
        type = "Legendary Artifact",
        text = """
            Each legendary creature you control gets +1/+1 for each other legendary creature you control.
            {X}, {T}: Look at the top X cards of your library. You may reveal a legendary creature card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
        """,
    ) parsesTo run {
        val others = count(and(not(ObjectFilter.Is(Objects.Affected)), legendary, creature, you))
        abilities(
            static(Mechanic.ModifyPowerToughness(others, others), affects = Objects.Each(and(legendary, creature, you))),
            Ability.Activated(cost(mana("{X}"), tap), Instructions(steps = listOf(
                doing(Effect.LookAt(Objects.LibraryCards(Players.You, Value.Announced("X"), fromTop = true), Players.You, bind = "seen")),
                Step.Choose(Choice.Objects(and(legendary, creature), n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
                doing(Effect.Reveal(Objects.Bound("chosen"))),
                move(Objects.Bound("chosen"), Zone.Hand),
                doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")),
                    Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            ), announced = listOf("X")), anyTime),
        )
    }

    // CR 701.23a, 701.20a (revealed), 701.24a
    @Test
    fun prayerForOmens() = card(
        name = "Prayer for Omens",
        cost = "{5}{W}",
        type = "Sorcery",
        text = "Search your library for up to two enchantment cards, reveal them, put them into your hand, then shuffle.",
    ) parsesTo abilities(
        spell(search(enchantment, max = 2, reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle),
    )

    // CR 701.24a, 400.3: into its owner's library
    @Test
    fun reweaveIntoAether() = card(
        name = "Reweave into Aether",
        cost = "{1}{G}",
        type = "Instant",
        text = "Choose target artifact or enchantment. Its owner shuffles it into their library.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Library), doing(Effect.Shuffle(Players.OwnerOf(target("permanent")))),
            targets = listOf(slot("permanent", or(artifact, enchantment)))),
    )

    // ---- Returns

    // CR 603.6a
    @Test
    fun relicwingGriffin() = card(
        name = "Relicwing Griffin",
        cost = "{3}{W}{W}",
        type = "Creature — Griffin",
        pt = "1/4",
        text = """
            Flying
            When this creature enters, return target enchantment card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(enchantment)))),
    )

    // CR 205.2b: a card that is both an enchantment and a creature
    @Test
    fun marshgateDredger() = card(
        name = "Marshgate Dredger",
        cost = "{2}{B}",
        type = "Creature — Zombie",
        pt = "2/2",
        text = """
            When this creature enters, return target enchantment creature card from your graveyard to your hand.
            {W}, Sacrifice this creature: Return target enchantment creature card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(enchantment, creature)))),
        activated(cost(mana("{W}"), sacrificeSelf), move(target("card"), Zone.Hand),
            targets = listOf(slot("card", inYourGraveyard(enchantment, creature)))),
    )

    // CR 508.3a
    @Test
    fun hushwingArbiter() = card(
        name = "Hushwing Arbiter",
        cost = "{5}{W}{W}",
        type = "Creature — Archon",
        pt = "4/6",
        text = """
            Flying
            Whenever this creature attacks, you may return target enchantment card from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf, Step.May(listOf(move(target("card"), Zone.Battlefield)), Players.You),
            targets = listOf(slot("card", inYourGraveyard(enchantment)))),
    )

    // CR 205.3m, 400.3: every creature but those of the four types, each to its owner's hand
    @Test
    fun surgeOfTheDeepKin() = card(
        name = "Surge of the Deep Kin",
        cost = "{2}{U}{U}",
        type = "Sorcery",
        text = "Return all creatures to their owners' hands except for Krakens, Leviathans, Octopuses, and Serpents.",
    ) parsesTo abilities(
        spell(move(Objects.Each(and(creature, not(or(sub("Kraken"), sub("Leviathan"), sub("Octopus"), sub("Serpent"))))), Zone.Hand)),
    )

    // ---- Combat, prevention, counters

    // CR 508.1d
    @Test
    fun rashwingZealot() = card(
        name = "Rashwing Zealot",
        cost = "{1}{R}",
        type = "Creature — Human Soldier",
        pt = "1/1",
        text = """
            Flying, haste
            This creature attacks each combat if able.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Haste,
        static(Mechanic.MustAttack()),
    )

    // CR 615.7: a shield of 7; CR 115.4: any target
    @Test
    fun holdTheThreshold() = card(
        name = "Hold the Threshold",
        cost = "{1}{W}",
        type = "Instant",
        text = "Prevent the next 7 damage that would be dealt to any target this turn.",
    ) parsesTo abilities(
        spell(doing(Effect.PreventDamage(toAny, n(7), from = ObjectFilter.Any, duration = Duration.EndOfTurn)), targets = listOf(anyTarget)),
    )

    // CR 614.1c; CR 608.2h: the sacrificed creature's toughness as it last existed
    @Test
    fun scourgeOfOakhollow() = card(
        name = "Scourge of Oakhollow",
        cost = "{2}{G}",
        type = "Creature — Hydra",
        pt = "0/0",
        text = """
            Trample
            This creature enters with two +1/+1 counters on it.
            {T}, Sacrifice another creature: Put a number of +1/+1 counters on this creature equal to the sacrificed creature's toughness.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1, n(2))))),
        activated(cost(tap, sacrificeA(and(another, creature), preBind = "sacrificed")),
            counters(Objects.Self, toughness(Objects.Bound("sacrificed")))),
    )

    // ---- Gods

    // CR 700.5a, 613.1d: below seven the creature type is removed; CR 601.2i, 205.3i: any card with the land type Forest or Plains
    @Test
    fun kallisteMotherOfHarvests() = card(
        name = "Kalliste, Mother of Harvests",
        cost = "{3}{G}{W}",
        type = "Legendary Enchantment Creature — God",
        pt = "6/7",
        text = """
            Indestructible
            As long as your devotion to green and white is less than seven, Kalliste isn't a creature.
            Whenever you cast a creature spell, you may search your library for a Forest or Plains card, put it onto the battlefield tapped, then shuffle.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        notACreatureBelowSeven(Color.Green, Color.White),
        triggered(youCast(creature), Step.May(listOf(
            search(or(sub("Forest"), sub("Plains"))),
            move(Objects.Bound("found"), Zone.Battlefield, tapped = true),
            shuffle,
        ), Players.You)),
    )

    // CR 700.5a, 613.1d; CR 608.2h: X is the target's power as the ability resolves
    @Test
    fun drakonLordOfRevels() = card(
        name = "Drakon, Lord of Revels",
        cost = "{3}{R}{G}",
        type = "Legendary Enchantment Creature — God",
        pt = "6/5",
        text = """
            Indestructible
            As long as your devotion to red and green is less than seven, Drakon isn't a creature.
            At the beginning of combat on your turn, another target creature you control gains haste and gets +X/+X until end of turn, where X is that creature's power.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        notACreatureBelowSeven(Color.Red, Color.Green),
        triggered(stepBegins(TurnStep.BeginningOfCombat, PlayerFilter.You),
            untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(power(target("creature")), power(target("creature"))), has(Keyword.Haste)),
            targets = listOf(slot("creature", and(another, creature, you)))),
    )

    // ---- Mana

    // CR 118.3, 605.1a: the cost taps an untapped creature of one's own ([CostPart.TapObjects] is about nothing else); CR 105.1: any of the five colors
    @Test
    fun meadowleafDrum() = card(
        name = "Meadowleaf Drum",
        cost = "{1}",
        type = "Artifact",
        text = "{T}, Tap an untapped creature you control: Add one mana of any color.",
    ) parsesTo abilities(
        activated(cost(tap, CostPart.TapObjects(CostObjects.Choose(creature, count = n(1)))),
            doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You))),
    )
}
