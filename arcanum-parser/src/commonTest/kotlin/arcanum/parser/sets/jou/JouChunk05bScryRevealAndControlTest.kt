package arcanum.parser.sets.jou

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** JOU chunk 05b: scry with a reveal after it, a God that reveals the first card you draw on your turns (CR 603.11), a token as big as an exiled card, control of a
 * player's next turn (CR 724), damage prevented from one creature, and cards revealed by every player. */
class JouChunk05bScryRevealAndControlTest {
    private fun manaValueOf(objects: Objects): Value = Value.Of(NumericProperty.ManaValue, objects, Combine.Single)
    private val revealed: Objects = Objects.Bound("revealed")
    /** "reveal the top [count] cards of [whose] library" */
    private fun revealTop(count: Int = 1, bind: String = "revealed", whose: Players = Players.You): Step =
        doing(Effect.Reveal(Objects.LibraryCards(whose, n(count), fromTop = true), bind = bind))
    /** "Whenever you reveal a [cards] this way": linked to the static ability in its paragraph (CR 603.11, 607.2h) */
    private fun revealThisWay(cards: ObjectFilter): Trigger = on(EventPattern.Reveal(cards, PlayerFilter.You, thisWay = true))

    // CR 603.2e, 118.12, 111.10c
    @Test
    fun halvardTheCoinCursed() = card(
        name = "Halvard, the Coin-Cursed",
        cost = "{2}{B}{B}",
        type = "Legendary Creature — Human Noble",
        pt = "2/3",
        text = "Inspired — Whenever Halvard becomes untapped, you may exile target creature. If you do, create a Gold token. (It's an artifact with \"Sacrifice this token: Add one mana of any color.\")",
    ) parsesTo abilities(
        triggered(on(EventPattern.Untap(ObjectFilter.Is(Objects.Self))),
            Step.Pay(steps = listOf(move(target("creature"), Zone.Exile)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), create(TokenSpec.Predefined("Gold"))),
            targets = listOf(slot("creature", creature)), abilityWord = "Inspired"),
    )

    // CR 701.22a, 701.20a, 202.3: the card on top once the scry is done
    @Test
    fun readTheEntrails() = card(
        name = "Read the Entrails",
        cost = "{5}{U}",
        type = "Sorcery",
        text = "Scry 3, then reveal the top card of your library. Draw cards equal to that card's mana value. (To scry 3, look at the top three cards of your library, then put any number of them on the bottom and the rest on top in any order.)",
    ) parsesTo abilities(
        spell(scry(3), revealTop(), doing(Effect.Draw(Players.You, manaValueOf(revealed)))),
    )

    // CR 111.4: the tokens are enchantments too
    @Test
    fun musterOfHawks() = card(
        name = "Muster of Hawks",
        cost = "{4}{U}{U}",
        type = "Sorcery",
        text = "Create two 2/2 blue Bird enchantment creature tokens with flying. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(create(creatureToken("Bird", listOf(Color.Blue), 2, 2, listOf(Keyword.Flying), types = listOf(CardType.Enchantment, CardType.Creature)), n(2)), scry(1)),
    )

    // CR 602.1a, 701.22a
    @Test
    fun glimmertideUrchin() = card(
        name = "Glimmertide Urchin",
        cost = "{1}{U}",
        type = "Creature — Starfish",
        pt = "0/3",
        text = "{T}: Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(activated(cost(tap), scry(1)))

    // CR 608.2h: counted as the damage is dealt
    @Test
    fun maliceOfKarth() = card(
        name = "Malice of Karth",
        cost = "{R}",
        type = "Sorcery",
        text = "Malice of Karth deals damage to target creature equal to the number of instant and sorcery cards in your graveyard. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(damage(count(inYourGraveyard(or(instant, sorcery))), toObjects(target("creature"))), scry(1), targets = listOf(slot("creature", creature))),
    )

    // CR 107.3i, 202.3, 611.2: X is the revealed card's mana value
    @Test
    fun riftpealChimera() = card(
        name = "Riftpeal Chimera",
        cost = "{2}{U}{R}",
        type = "Creature — Chimera",
        pt = "2/3",
        text = """
            Flying
            {2}{U}{R}: Scry 1, then reveal the top card of your library. This creature gets +X/+0 until end of turn, where X is that card's mana value. (To scry 1, look at the top card of your library, then you may put that card on the bottom.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(manaCost("{2}{U}{R}"), scry(1), revealTop(), untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(manaValueOf(revealed), n(0)))),
    )

    // CR 614.1c, 603.6a, 106.1
    @Test
    fun shrinesOfTwoColors() {
        for ((name, a, b) in listOf(Triple("Shrine of Insight's Dawn", "U", "R"), Triple("Shrine of Withered Vines", "B", "G"))) card(
            name = name,
            cost = null,
            type = "Land",
            text = """
                This land enters tapped.
                When this land enters, scry 1. (Look at the top card of your library. You may put that card on the bottom.)
                {T}: Add {$a} or {$b}.
            """,
        ) parsesTo abilities(entersTapped, triggered(entersSelf, scry(1)), addEither(a, b))
    }

    // CR 111.3, 400.7j, 608.2h: the token's own power and toughness, read from the card in exile as it is created
    @Test
    fun ritesOfTheBorrowed() = card(
        name = "Rites of the Borrowed",
        cost = "{3}{B}",
        type = "Instant",
        text = "Exile target creature card from your graveyard. Create a black Zombie creature token. Its power is equal to that card's power and its toughness is equal to that card's toughness.",
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Exile, postBind = "exiled"),
            create(TokenSpec.Defined(FaceDefinition(name = "Zombie Token", colorIndicator = listOf(Color.Black), types = listOf(CardType.Creature),
                subtypes = listOf(Subtype("Zombie")), power = PrintedNumber.X, toughness = PrintedNumber.X), power = power(Objects.Bound("exiled")), toughness = toughness(Objects.Bound("exiled")))),
            targets = listOf(slot("card", inYourGraveyard(creature)))),
    )

    // CR 724.1, 724.9: any player, yourself too
    @Test
    fun direstNightmares() = card(
        name = "Direst Nightmares",
        cost = "{7}{B}",
        type = "Sorcery",
        text = "You control target player during that player's next turn. Exile Direst Nightmares. (You see all cards that player could see and make all decisions for them.)",
    ) parsesTo abilities(
        spell(doing(Effect.ControlNextTurn(Players.Target("player"), Players.You)), move(Objects.Self, Zone.Exile), targets = listOf(targetPlayer)),
    )

    // CR 615.1, 120.1: all damage, but only from the target to this creature
    @Test
    fun steadfastRuneguard() = card(
        name = "Steadfast Runeguard",
        cost = "{1}{W}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = "{4}{W}: Prevent all damage that would be dealt to this creature by target creature this turn.",
    ) parsesTo abilities(
        activated(manaCost("{4}{W}"), doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Is(target("creature")),
            RecipientFilter(objects = ObjectFilter.Is(Objects.Self))))), null, Duration.EndOfTurn)), targets = listOf(slot("creature", creature))),
    )

    // CR 608.2d: none at all is allowed too
    @Test
    fun selvarunsWisdom() = card(
        name = "Selvarun's Wisdom",
        cost = "{2}{G}",
        type = "Sorcery",
        text = "Reveal the top six cards of your library. Put up to three enchantment cards from among them into your hand and the rest of the revealed cards into your graveyard.",
    ) parsesTo abilities(
        spell(revealTop(6, bind = "seen"),
            Step.Choose(Choice.Objects(enchantment, n(0), n(3), from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
            move(Objects.Bound("kept"), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("kept")), Zone.Graveyard)),
    )

    // CR 608.2c, 608.2d, 118.12: one choice, yours, for all the cards
    @Test
    fun mistcurrentSeer() {
        val everyone = Players.Each(PlayerFilter.Any)
        card(
            name = "Mistcurrent Seer",
            cost = "{U}",
            type = "Creature — Merfolk Wizard",
            pt = "1/1",
            text = "{U}, {T}: Each player reveals the top card of their library. You may put the revealed cards into their owners' graveyards. If you don't, each player draws a card.",
        ) parsesTo abilities(
            activated(cost(mana("{U}"), tap),
                revealTop(whose = everyone),
                Step.Pay(steps = listOf(move(revealed, Zone.Graveyard)), payer = Players.You, bind = "put"),
                ifThen(Condition.Not(Condition.Did("put")), draw(1, everyone))),
        )
    }

    // CR 701.20a, 121.1, 603.11, 607.2h: no choice, only on your own turns; both triggers see only this ability's reveals; CR 700.5a
    @Test
    fun orvakosGodOfThunderheads() = card(
        name = "Orvakos, God of Thunderheads",
        cost = "{3}{U}{R}",
        type = "Legendary Enchantment Creature — God",
        pt = "6/5",
        text = """
            Indestructible
            As long as your devotion to blue and red is less than seven, Orvakos isn't a creature.
            Reveal the first card you draw on each of your turns. Whenever you reveal a land card this way, draw a card. Whenever you reveal a nonland card this way, Orvakos deals 3 damage to any target.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        static(Mechanic.SetTypes(remove = listOf(CardType.Creature)),
            condition = Condition.Compare(Value.Devotion(listOf(Color.Blue, Color.Red), Players.You), Comparison.Less, n(7))),
        playerStatic(Mechanic.RevealFirstDraw(mandatory = true, yourTurnsOnly = true)),
        triggered(revealThisWay(land), draw(1)),
        triggered(revealThisWay(nonland), damage(3, toAny), targets = listOf(anyTarget)),
    )

    // CR 603.2, 202.3: whoever casts it, this creature's controller too
    @Test
    fun specterOfTheWildFeast() = card(
        name = "Specter of the Wild Feast",
        cost = "{R}{R}",
        type = "Enchantment Creature — Spirit",
        pt = "2/2",
        text = "Whenever a player casts a spell with mana value 3 or less, this creature deals 2 damage to that player.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Cast(and(spellFilter, manaValue(Comparison.AtMost, 3)), PlayerFilter.Any)), damage(2, Recipients(players = Players.EventPlayer))),
    )
}
