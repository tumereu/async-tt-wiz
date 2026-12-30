package arcanum.parser.sets.jou

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** JOU chunk 07: damage (CR 120), destruction (CR 701.8), a delayed sweep, granted keywords, a look at X cards and an artifact kept tapped. */
class JouChunk07DamageDestroyAndLooksTest {
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)
    private val playerOrPlaneswalker =
        TargetSlot("player or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Any), min = n(1), max = n(1))

    // CR 602.2b, 113.7a: the enchantment, sacrificed as a cost, is still the damage's source
    @Test
    fun fontOfCinders() = card(
        name = "Font of Cinders",
        cost = "{1}{R}",
        type = "Enchantment",
        text = "{3}{R}, Sacrifice this enchantment: It deals 5 damage to target player or planeswalker.",
    ) parsesTo abilities(
        activated(cost(mana("{3}{R}"), sacrificeSelf), damage(5, Recipients(target = "player or planeswalker")), targets = listOf(playerOrPlaneswalker)),
    )

    // CR 701.22d, 118.12
    @Test
    fun insightAndRuin() = card(
        name = "Insight and Ruin",
        cost = "{4}{R}",
        type = "Enchantment",
        text = "Whenever you scry, you may pay {2}. If you do, this enchantment deals 2 damage to any target.",
    ) parsesTo abilities(
        triggered(on(EventPattern.KeywordActionDone(KeywordActionKind.Scry, PlayerFilter.You)),
            Step.Pay(manaCost("{2}"), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), damage(2, toAny)), targets = listOf(anyTarget)),
    )

    // CR 205.3i, 608.2h
    @Test
    fun broodOfTheEmberPeak() = card(
        name = "Brood of the Ember Peak",
        cost = "{5}{R}{R}",
        type = "Creature — Dragon",
        pt = "5/5",
        text = """
            Flying
            When this creature enters, it deals damage to any target equal to the number of Mountains you control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, damage(count(and(sub("Mountain"), you)), toAny), targets = listOf(anyTarget)),
    )

    // CR 608.2c, 704.3: the creature is still there to be asked about, as state-based actions wait for the spell
    @Test
    fun fallingConstellation() = card(
        name = "Falling Constellation",
        cost = "{4}{R}",
        type = "Instant",
        text = "Falling Constellation deals 3 damage to target creature. If that creature is an enchantment, Falling Constellation deals 3 damage to that creature's controller.",
    ) parsesTo abilities(
        spell(
            damage(3, toObjects(target("creature"))),
            ifThen(Condition.ObjectMatches(target("creature"), enchantment), damage(3, Recipients(players = Players.ControllerOf(target("creature"))))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 603.7a, b
    @Test
    fun heraldOfTheFinalSky() = card(
        name = "Herald of the Final Sky",
        cost = "{7}{R}",
        type = "Creature — Giant",
        pt = "10/10",
        text = "When this creature dies, destroy all permanents at the beginning of the next end step.",
    ) parsesTo abilities(
        triggered(diesSelf,
            Step.Bind(Objects.EventObject(EventRole.After), "sacrificed"), // the dead creature's card, noted for a delayed trigger; unused here
            delayed(nextEndStep, destroy(Objects.Each(permanentFilter)))),
    )

    // CR 701.8a
    @Test
    fun blightUponTheFields() = card(
        name = "Blight upon the Fields",
        cost = "{3}{G}",
        type = "Sorcery",
        text = "Destroy target enchantment or land.",
    ) parsesTo abilities(spell(destroy(target("permanent")), targets = listOf(slot("permanent", or(enchantment, land)))))

    // CR 701.8a, 205.2a
    @Test
    fun snuffOutTheMortal() = card(
        name = "Snuff Out the Mortal",
        cost = "{4}{B}{B}",
        type = "Sorcery",
        text = "Destroy all nonenchantment creatures.",
    ) parsesTo abilities(spell(destroy(Objects.Each(and(not(enchantment), creature)))))

    // CR 303.4b: an enchanted creature is one an Aura is attached to
    @Test
    fun banquetOfNightmares() = card(
        name = "Banquet of Nightmares",
        cost = "{1}{B}",
        type = "Instant",
        text = "Destroy target enchanted creature or enchantment creature.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")),
            targets = listOf(slot("permanent", or(and(creature, ObjectFilter.Attached(attachments = sub("Aura"))), and(enchantment, creature))))),
    )

    // CR 701.8a, 701.19c
    @Test
    fun answerTheMighty() = card(
        name = "Answer the Mighty",
        cost = "{1}{W}",
        type = "Instant",
        text = "Destroy target creature with power 4 or greater. It can't be regenerated.",
    ) parsesTo abilities(
        spell(doing(Effect.Destroy(target("creature"), noRegeneration = true)),
            targets = listOf(slot("creature", and(creature, power(Comparison.AtLeast, 4))))),
    )

    // CR 601.2c: a target for each "target"
    @Test
    fun grudgefulStrike() = card(
        name = "Grudgeful Strike",
        cost = "{4}{B}{B}",
        type = "Sorcery",
        text = "Destroy target creature and target land.",
    ) parsesTo abilities(
        spell(destroy(Objects.Union(listOf(target("creature"), target("land")))), targets = listOf(slot("creature", creature), slot("land", land))),
    )

    // CR 503.1a, 121.1
    @Test
    fun lordOfTheLongBanquet() = card(
        name = "Lord of the Long Banquet",
        cost = "{1}{B}{B}",
        type = "Enchantment Creature — Demon",
        pt = "5/5",
        text = """
            Flying
            At the beginning of your upkeep, each opponent draws a card.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), draw(1, Players.Each(PlayerFilter.Opponent))),
    )

    // CR 604.1, 702.10b: itself too
    @Test
    fun tirelessStormEye() = card(
        name = "Tireless Storm-Eye",
        cost = "{4}{R}{R}",
        type = "Enchantment Creature — Cyclops",
        pt = "5/3",
        text = "Creatures you control have haste.",
    ) parsesTo abilities(static(has(Keyword.Haste), affects = Objects.Each(creatureYouControl)))

    // CR 604.1, 702.2b
    @Test
    fun stonegazeHerder() = card(
        name = "Stonegaze Herder",
        cost = "{2}{B}",
        type = "Creature — Minotaur Warrior",
        pt = "2/3",
        text = """
            Deathtouch
            Other Minotaur creatures you control have deathtouch.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        static(has(Keyword.Deathtouch), affects = Objects.Each(and(another, sub("Minotaur"), creature, you))),
    )

    // CR 701.20a, 401.4: the rest in any order
    @Test
    fun oakhollowWatchbeast() = card(
        name = "Oakhollow Watchbeast",
        cost = "{3}{G}{G}",
        type = "Creature — Beast",
        pt = "4/5",
        text = "When this creature enters, look at the top X cards of your library, where X is the number of Forests you control. " +
            "You may reveal a creature card from among them and put it into your hand. Put the rest on the bottom of your library in any order.",
    ) parsesTo abilities(
        triggered(entersSelf,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, count(and(sub("Forest"), you)), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(creature, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1)))),
    )

    // CR 502.3, 611.2b
    @Test
    fun exilesLodging() = card(
        name = "Exile's Lodging",
        cost = "{2}",
        type = "Artifact",
        text = """
            You may choose not to untap this artifact during your untap step.
            {6}, {T}: Tap target creature. It doesn't untap during its controller's untap step for as long as this artifact remains tapped.
        """,
    ) parsesTo abilities(
        static(Mechanic.MayChooseNotToUntap),
        activated(cost(mana("{6}"), tap),
            tapIt(target("creature")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                Duration.AsLongAs(Condition.ObjectMatches(Objects.Self, tapped)))),
            targets = listOf(slot("creature", creature))),
    )
}
