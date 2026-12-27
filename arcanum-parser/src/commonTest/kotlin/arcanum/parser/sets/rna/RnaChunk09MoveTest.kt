package arcanum.parser.sets.rna

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.thisWay
import kotlin.test.Test

/** RNA chunk 09: moves between zones: exiles by power, from a graveyard (with life if you do, by the graveyard's owner's choice, from a single
 * graveyard), a flicker returning under its owner's control with first strike, a graveyard shuffled into its library, a library's top and
 * bottom, returns to hand, a one-or-both modal spell, two split cards and a planeswalker whose ultimate gains the number it was told to deal.
 * Junktroller and Warrant // Warden have the very wording of RVR's tested lookalikes (RvrChunk07MoveTest), Kaya's of RvrChunk03. */
class RnaChunk09MoveTest {
    private val theirs = ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player")))

    // CR 115.1, 208.1: a target creature with power 4 or greater; CR 701.13a: exiled
    @Test
    fun bringToTrial() = card(
        name = "Tribunal Summons",
        cost = "{2}{W}",
        type = "Sorcery",
        text = "Exile target creature with power 4 or greater.",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Exile), targets = listOf(slot("creature", and(creature, power(Comparison.AtLeast, 4))))),
    )

    // CR 603.6a (enters trigger), 608.2c ("If you do": the optional exile happened), 701.13a
    @Test
    fun carrionImp() = card(
        name = "Gravepicker Imp",
        cost = "{3}{B}",
        type = "Creature — Imp",
        pt = "2/3",
        text = """
            Flying
            When this creature enters, you may exile target creature card from a graveyard. If you do, you gain 2 life.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf,
            Step.Pay(null, listOf(Step.Do(Effect.Move(target("card"), Destination(Zone.Exile), postBind = "exiled"))), Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), gainLife(2)),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard))))),
    )

    // CR 701.24a: that player's graveyard into their own library, then shuffled; CR 608.2c: then you draw (from the shuffled library if you
    // targeted yourself)
    @Test
    fun clearTheMind() = card(
        name = "Memory Rinse",
        cost = "{2}{U}",
        type = "Sorcery",
        text = """
            Target player shuffles their graveyard into their library.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(
            move(Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player"))))), Zone.Library),
            doing(Effect.Shuffle(Players.Target("player"))),
            draw(1),
            targets = listOf(targetPlayer),
        ),
    )

    // CR 709.1 (two halves); CR 701.21a: the target player sacrifices one of their creatures with the greatest power (they choose among ties,
    // CR 608.2d); CR 608.2h: "its power" is that creature's as it last existed on the battlefield, not this spell's (audit: was this spell's)
    @Test
    fun consecrateConsume() = cardFaces(
        Layout.Split,
        card(
            name = "Grave Blessing",
            cost = "{1}{W/B}",
            type = "Instant",
            text = """
                Exile target card from a graveyard.
                Draw a card.
            """,
        ) to abilities(
            spell(move(target("card"), Zone.Exile, postBind = "exiled"), draw(1), targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard))))),
        ),
        card(
            name = "Engorge",
            cost = "{2}{W}{B}",
            type = "Sorcery",
            text = "Target player sacrifices a creature with the greatest power among creatures they control. You gain life equal to its power.",
        ) to abilities(
            spell(
                Step.Choose(Choice.Objects(and(creature, theirs, ObjectFilter.Power(Comparison.Equal,
                    Value.Of(NumericProperty.Power, Objects.Each(and(creature, theirs)), Combine.Greatest))), n(1), n(1)),
                    bind = "sacrificed", chooser = Players.Target("player")),
                Step.Do(Effect.Sacrifice(Objects.Bound("sacrificed"))),
                doing(Effect.GainLife(Players.You, power(Objects.Bound("sacrificed")))),
                targets = listOf(targetPlayer),
            ),
        ),
    )

    // CR 115.1, 208.1: a target creature with power 3 or less; CR 701.13a
    @Test
    fun grotesqueDemise() = card(
        name = "Hideous Unmaking",
        cost = "{2}{B}",
        type = "Instant",
        text = "Exile target creature with power 3 or less.",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Exile), targets = listOf(slot("creature", and(creature, power(Comparison.AtMost, 3))))),
    )

    // CR 702.3b (defender); CR 400.3: the bottom of its owner's library
    @Test
    fun junktroller() = card(
        name = "Scrapheap Sentry",
        cost = "{4}",
        type = "Artifact Creature — Golem",
        pt = "0/6",
        text = """
            Defender
            {T}: Put target card from a graveyard on the bottom of its owner's library.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(cost(tap), move(target("card"), Zone.Library, position = -1), targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard))))),
    )

    // CR 400.7: the returned card is a new object, under its owner's control (CR 110.2), and "It" is that new permanent (CR 611.2c)
    @Test
    fun justiciarsPortal() = card(
        name = "Arbiter's Gateway",
        cost = "{1}{W}",
        type = "Instant",
        text = "Exile target creature you control, then return that card to the battlefield under its owner's control. It gains first strike until end of turn.",
    ) parsesTo abilities(
        spell(
            move(target("creature"), Zone.Exile, postBind = "exiled"),
            doing(Effect.Move(Objects.Bound("exiled"), Destination(Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))), postBind = "put exiled")),
            gains(Objects.Bound("put exiled"), Keyword.FirstStrike),
            targets = listOf(slot("creature", creatureYouControl)),
        ),
    )

    // CR 606.3 (loyalty abilities); CR 115.1b, 115.3 (up to two targets in a single graveyard); CR 608.2c: what the exile moved is counted after
    // it; CR 120.3: damage equal to the cards that player owns in exile; CR 608.2h: "that much" life is that number as the damage determined it,
    // even if more or less damage is dealt (the card's ruling; was the damage actually dealt)
    @Test
    fun kayaOrzhovUsurper() = card(
        name = "Vessa, Orzhov Claimant",
        cost = "{1}{W}{B}",
        type = "Legendary Planeswalker — Kaya",
        loyalty = "3",
        text = """
            [+1]: Exile up to two target cards from a single graveyard. You gain 2 life if at least one creature card was exiled this way.
            [−1]: Exile target nonland permanent with mana value 1 or less.
            [−5]: Vessa deals damage to target player equal to the number of cards that player owns in exile and you gain that much life.
        """,
    ) parsesTo abilities(
        loyalty(1,
            move(target("card"), Zone.Exile, postBind = "exiled").thisWay(),
            ifThen(Condition.Compare(Value.Count(Objects.Where(Objects.Bound("exiled"), creature)), Comparison.AtLeast, n(1)), gainLife(2)),
            targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard)), min = 0, max = 2).copy(sameOwner = true)),
        ),
        loyalty(-1, move(target("permanent"), Zone.Exile),
            targets = listOf(slot("permanent", and(nonland, permanentFilter, manaValue(Comparison.AtMost, 1))))),
        loyalty(-5,
            doing(Effect.DealDamage(Recipients(players = Players.Target("player")),
                Value.Count(Objects.Each(and(inZone(Zone.Exile), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player")))))), Objects.Self,
                amountBind = "damage")),
            doing(Effect.GainLife(Players.You, Value.Bound("damage"))),
            targets = listOf(targetPlayer),
        ),
    )

    // CR 110.4a: permanent cards (any permanent type, lands included); CR 115.1b: up to two targets
    @Test
    fun regenesis() = card(
        name = "Rootbound Return",
        cost = "{3}{G}{G}",
        type = "Instant",
        text = "Return up to two target permanent cards from your graveyard to your hand.",
    ) parsesTo abilities(
        spell(move(target("cards"), Zone.Hand), targets = listOf(slot("cards", inYourGraveyard(permanentCard), min = 0, max = 2))),
    )

    // CR 608.2d: the target player chooses which card of their graveyard is exiled (not a target); CR 602.2 (a sacrifice cost)
    @Test
    fun scrabblingClaws() = card(
        name = "Raking Talons",
        cost = "{1}",
        type = "Artifact",
        text = """
            {T}: Target player exiles a card from their graveyard.
            {1}, Sacrifice this artifact: Exile target card from a graveyard. Draw a card.
        """,
    ) parsesTo abilities(
        activated(cost(tap),
            Step.Choose(Choice.Objects(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player")))), n(1), n(1)),
                bind = "chosen", chooser = Players.Target("player")),
            move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
            targets = listOf(targetPlayer)),
        activated(cost(mana("{1}"), sacrificeSelf),
            move(target("card"), Zone.Exile, postBind = "exiled"),
            draw(1),
            targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard))))),
    )

    // CR 700.2 (choose one or both, each mode with its own target, CR 115.3), 400.3 (the top of its owner's library, its owner's hand)
    @Test
    fun swirlingTorrent() = card(
        name = "Churning Undertow",
        cost = "{5}{U}",
        type = "Sorcery",
        text = """
            Choose one or both —
            • Put target creature on top of its owner's library.
            • Return target creature to its owner's hand.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(move(target("creature"), Zone.Library, position = 0), targets = listOf(slot("creature", creature))),
            mode(move(target("creature"), Zone.Hand), targets = listOf(slot("creature", creature))),
            min = 1, max = 2))),
    )

    // CR 709.1 (two halves); CR 400.3 (the top of its owner's library); CR 111.1, 105.2 (a white and blue token)
    @Test
    fun warrantWarden() = cardFaces(
        Layout.Split,
        card(
            name = "Detain Order",
            cost = "{W/U}{W/U}",
            type = "Instant",
            text = "Put target attacking or blocking creature on top of its owner's library.",
        ) to abilities(spell(move(target("creature"), Zone.Library, position = 0),
            targets = listOf(slot("creature", and(or(attacking, ObjectFilter.HasStatus(Status.Blocking)), creature))))),
        card(
            name = "Watch Sphinx",
            cost = "{3}{W}{U}",
            type = "Sorcery",
            text = "Create a 4/4 white and blue Sphinx creature token with flying and vigilance.",
        ) to abilities(spell(create(creatureToken("Sphinx", listOf(Color.White, Color.Blue), 4, 4, listOf(Keyword.Flying, Keyword.Vigilance))))),
    )
}
