package arcanum.parser.sets.ths

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whileExiled
import kotlin.test.Test

/** THS chunk 11: fate counters, cards revealed, a defined power, creatures tapped, four Gods, and permanents untapped. */
class ThsChunk11GodsCountersRevealsAndUntapsTest {
    private val otherCreaturesOfYours = Objects.Each(and(another, creature, you))
    private val blackDevotion: Value = Value.Devotion(listOf(Color.Black), Players.You)

    // CR 122.1, 400.7, 608.2h: back under its owner's control; the exiled creature's last controller draws
    @Test
    fun threeWeaversOfDoom() {
        val fate = CounterKind.Named("fate")
        val withFate = listOf(slot("creature", and(creature, ObjectFilter.HasCounter(fate, atLeast = 1))))
        card(
            name = "Three Weavers of Doom",
            cost = "{2}{W}{B}",
            type = "Legendary Creature — Human Wizard",
            pt = "3/3",
            text = """
                {1}, {T}: Put a fate counter on another target creature.
                {W}, {T}: Exile target creature that has a fate counter on it, then return it to the battlefield under its owner's control.
                {B}, {T}: Exile target creature that has a fate counter on it. Its controller draws two cards.
            """,
        ) parsesTo abilities(
            activated(cost(mana("{1}"), tap), counters(target("creature"), kind = fate), targets = listOf(slot("creature", and(another, creature)))),
            activated(cost(mana("{W}"), tap),
                move(target("creature"), Zone.Exile, postBind = "exiled"),
                move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))),
                targets = withFate),
            activated(cost(mana("{B}"), tap),
                move(target("creature"), Zone.Exile),
                draw(2, Players.ControllerOf(target("creature"))),
                targets = withFate),
        )
    }

    // CR 701.20a
    @Test
    fun audienceWithThePantheon() = card(
        name = "Audience with the Pantheon",
        cost = "{1}{G}",
        type = "Sorcery",
        text = "Reveal the top five cards of your library. You may put a creature or enchantment card from among them into your hand. Put the rest into your graveyard.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(5), fromTop = true), bind = "seen")),
            Step.Choose(Choice.Objects(or(creature, enchantment), n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Zone.Graveyard),
        ),
    )

    // CR 700.5, 701.9b: the player picks the cards to reveal, you pick the one discarded
    @Test
    fun whispererOfTheGraveGod() = card(
        name = "Whisperer of the Grave God",
        cost = "{2}{B}{B}",
        type = "Creature — Human Cleric",
        pt = "1/3",
        text = "When this creature enters, target player reveals a number of cards from their hand equal to your devotion to black. You choose one of them. That player discards that card. (Each {B} in the mana costs of permanents you control counts toward your devotion to black.)",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Choose(Choice.Objects(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player")))), blackDevotion, blackDevotion),
                bind = "revealed", chooser = Players.Target("player")),
            doing(Effect.Reveal(Objects.Bound("revealed"))),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
            doing(Effect.Discard(Players.Target("player"), n(1), ObjectFilter.Any, objects = Objects.Bound("chosen"))),
            targets = listOf(targetPlayer)),
    )

    // CR 400.7, 601.2a, 609.4b: cast from exile, with mana of any colour for that spell only
    @Test
    fun theftOfTheMind() {
        val theirs = ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent")))
        card(
            name = "Theft of the Mind",
            cost = "{3}{U}{B}",
            type = "Sorcery",
            text = "Target opponent reveals their hand. You choose a nonland card from that player's graveyard or hand and exile it. You may cast that card for as long as it remains exiled, and you may spend mana as though it were mana of any color to cast that spell.",
        ) parsesTo abilities(
            spell(
                doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), theirs)), bind = "revealed")),
                Step.Choose(Choice.Objects(nonland, n(1), n(1), from = Objects.Union(listOf(
                    Objects.Each(and(inZone(Zone.Graveyard), theirs)), Objects.Bound("revealed")))), bind = "chosen", chooser = Players.You),
                move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
                doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, holder = PlayerFilter.You, manaAsAnyColorOnly = true)),
                    Affected.Objects(whileExiled()), Duration.Indefinitely)),
                targets = listOf(targetOpponent),
            ),
        )
    }

    // CR 604.3, 208.2a: only the power is defined
    @Test
    fun runeheartChimera() = card(
        name = "Runeheart Chimera",
        cost = "{1}{U}{R}",
        type = "Creature — Chimera",
        pt = "*/3",
        text = """
            Flying, trample
            Runeheart Chimera's power is equal to the number of instant and sorcery cards in your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Trample,
        static(Mechanic.SetPowerToughness(count(inYourGraveyard(or(instant, sorcery))), null), characteristicDefining = true),
    )

    // CR 701.26a
    @Test
    fun wardenOfTheShiningCity() = card(
        name = "Warden of the Shining City",
        cost = "{3}{W}",
        type = "Creature — Human Cleric",
        pt = "1/2",
        text = "{T}: Tap target creature with power 3 or less.",
    ) parsesTo abilities(
        activated(cost(tap), tapIt(target("creature")), targets = listOf(slot("creature", and(creature, power(Comparison.AtMost, 3))))),
    )

    // CR 700.4: anyone's creature, but not itself
    @Test
    fun carrionFedSteed() = card(
        name = "Carrion-Fed Steed",
        cost = "{1}{B}",
        type = "Creature — Horse",
        pt = "2/2",
        text = "Whenever another creature dies, tap this creature.",
    ) parsesTo abilities(
        triggered(dies(and(another, creature)), tapIt(Objects.Self)),
    )

    // CR 603.5
    @Test
    fun leoninNetcaster() = card(
        name = "Leonin Netcaster",
        cost = "{1}{W}",
        type = "Creature — Cat Soldier",
        pt = "2/1",
        text = "When this creature enters, you may tap target creature.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(tapIt(target("creature"))), Players.You), targets = listOf(slot("creature", creature))),
    )

    // ---- Gods: under the threshold the creature type is taken away, not given (CR 700.5, 613.1d)

    // CR 119.7, 119.4
    @Test
    fun skotaiosGodOfTheGrave() = card(
        name = "Skotaios, God of the Grave",
        cost = "{3}{B}",
        type = "Legendary Enchantment Creature — God",
        pt = "5/7",
        text = """
            Indestructible
            As long as your devotion to black is less than five, Skotaios isn't a creature. (Each {B} in the mana costs of permanents you control counts toward your devotion to black.)
            Your opponents can't gain life.
            {1}{B}, Pay 2 life: Draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        notACreatureUnlessDevotion(5, Color.Black),
        playerStatic(Mechanic.CantGainLife, players = Players.Each(PlayerFilter.Opponent)),
        activated(cost(mana("{1}{B}"), CostPart.PayLife(n(2))), draw(1)),
    )

    // CR 702.20a, 111.4: the token is an enchantment too
    @Test
    fun phaidrosGodOfTheNoon() = card(
        name = "Phaidros, God of the Noon",
        cost = "{3}{W}",
        type = "Legendary Enchantment Creature — God",
        pt = "5/6",
        text = """
            Indestructible
            As long as your devotion to white is less than five, Phaidros isn't a creature. (Each {W} in the mana costs of permanents you control counts toward your devotion to white.)
            Other creatures you control have vigilance.
            {2}{W}{W}: Create a 2/1 white Cleric enchantment creature token.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        notACreatureUnlessDevotion(5, Color.White),
        static(has(Keyword.Vigilance), affects = otherCreaturesOfYours),
        activated(manaCost("{2}{W}{W}"),
            create(creatureToken("Cleric", listOf(Color.White), 2, 1, types = listOf(CardType.Enchantment, CardType.Creature)))),
    )

    // CR 702.19a, 611.2a
    @Test
    fun agroteraGodOfTheChase() = card(
        name = "Agrotera, God of the Chase",
        cost = "{3}{G}",
        type = "Legendary Enchantment Creature — God",
        pt = "6/6",
        text = """
            Indestructible
            As long as your devotion to green is less than five, Agrotera isn't a creature. (Each {G} in the mana costs of permanents you control counts toward your devotion to green.)
            Other creatures you control have trample.
            {3}{G}: Target creature gets +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        notACreatureUnlessDevotion(5, Color.Green),
        static(has(Keyword.Trample), affects = otherCreaturesOfYours),
        activated(manaCost("{3}{G}"), pump(target("creature"), 2, 2), targets = listOf(slot("creature", creature))),
    )

    // CR 603.6a, 611.2c
    @Test
    fun kaminosGodOfTheAnvil() = card(
        name = "Kaminos, God of the Anvil",
        cost = "{3}{R}",
        type = "Legendary Enchantment Creature — God",
        pt = "6/5",
        text = """
            Indestructible
            As long as your devotion to red is less than five, Kaminos isn't a creature.
            Whenever another creature you control enters, Kaminos deals 2 damage to each opponent.
            {2}{R}: Creatures you control get +1/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        notACreatureUnlessDevotion(5, Color.Red),
        triggered(enters(and(another, creature, you)), damage(2, eachOpponent)),
        activated(manaCost("{2}{R}"), pump(Objects.Each(creatureYouControl), 1, 0)),
    )

    // ---- Untapping

    // CR 702.8a, 701.26b
    @Test
    fun shoalbreachingHippocamp() = card(
        name = "Shoalbreaching Hippocamp",
        cost = "{3}{U}",
        type = "Creature — Horse Fish",
        pt = "3/2",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            When this creature enters, untap another target creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, untapIt(target("creature")), targets = listOf(slot("creature", and(another, creature, you)))),
    )

    // CR 701.26b: any land
    @Test
    fun wayfaringSatyr() = card(
        name = "Wayfaring Satyr",
        cost = "{1}{G}",
        type = "Creature — Satyr Druid",
        pt = "1/2",
        text = "{T}: Untap target land.",
    ) parsesTo abilities(
        activated(cost(tap), untapIt(target("land")), targets = listOf(slot("land", land))),
    )

    // CR 502.3, 702.8a
    @Test
    fun prophetOfTheTidegrove() = card(
        name = "Prophet of the Tidegrove",
        cost = "{3}{G}{U}",
        type = "Creature — Human Wizard",
        pt = "2/3",
        text = """
            Untap all creatures and lands you control during each other player's untap step.
            You may cast creature spells as though they had flash.
        """,
    ) parsesTo abilities(
        static(Mechanic.UntapsDuringOtherUntapSteps, affects = Objects.Each(and(or(creature, land), you))),
        playerStatic(Mechanic.CastAsThoughFlash(and(creature, spellFilter))),
    )
}
