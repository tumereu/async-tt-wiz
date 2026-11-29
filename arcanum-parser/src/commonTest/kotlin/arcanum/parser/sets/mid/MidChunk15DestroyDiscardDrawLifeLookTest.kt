package arcanum.parser.sets.mid

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** MID chunk 15: destroy, discard, draw, gained abilities, life gain and loss, and looking at the top of the library. Invented names, the real cards' oracle text. */
class MidChunk15DestroyDiscardDrawLifeLookTest {
    private val flying = ObjectFilter.HasKeyword(Keyword.Flying)
    private val opponentLostLife = Condition.HappenedThisTurn(EventPattern.LoseLife(PlayerFilter.Opponent), atLeast = 1, measure = Measure.Events)
    private fun choiceSpell(vararg options: Mode) = Ability.Spell(Instructions(modes = modes(*options)))
    private fun opponentHasMore(of: (PlayerFilter) -> Value) = Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent,
        PlayerFilter.Where(Condition.Compare(of(PlayerFilter.Is(Players.Tested)), Comparison.Greater, of(PlayerFilter.You))))), atLeast = 1)

    // CR 702.9 (flying), 701.8: destroy
    @Test
    fun defenestrateMid() = card(
        name = "Cast From the Tower", cost = "{2}{B}", type = "Instant", text = "Destroy target creature without flying.",
    ) parsesTo abilities(
        Ability.Spell(Instructions(targets = listOf(slot("creature", and(creature, not(flying)))), steps = listOf(destroy(target("creature"))))),
    )

    // CR 701.8, 119.3
    @Test
    fun infernalGraspMid() = card(
        name = "Hellish Clutch", cost = "{1}{B}", type = "Instant", text = "Destroy target creature. You lose 2 life.",
    ) parsesTo abilities(
        Ability.Spell(Instructions(targets = listOf(slot("creature", creature)), steps = listOf(destroy(target("creature")), loseLife(2)))),
    )

    // CR 702.9, 701.8
    @Test
    fun plummetMid() = card(
        name = "Bring Down the Flyer", cost = "{1}{G}", type = "Instant", text = "Destroy target creature with flying.",
    ) parsesTo abilities(
        Ability.Spell(Instructions(targets = listOf(slot("creature", and(creature, flying))), steps = listOf(destroy(target("creature"))))),
    )

    // CR 700.2 (modal spell), 701.8, 611.2a, 508.1 (attacking creature)
    @Test
    fun razeTheEffigy() = card(
        name = "Smash the Idol", cost = "{R}", type = "Instant", text = """
            Choose one —
            • Destroy target artifact.
            • Target attacking creature gets +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        choiceSpell(
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
            mode(pump(target("creature"), 2, 2), targets = listOf(slot("creature", and(attacking, creature)))),
        ),
    )

    // CR 700.2, 701.8, 406.2 (exile from a graveyard)
    @Test
    fun returnToNature() = card(
        name = "Back to the Wild", cost = "{1}{G}", type = "Instant", text = """
            Choose one —
            • Destroy target artifact.
            • Destroy target enchantment.
            • Exile target card from a graveyard.
        """,
    ) parsesTo abilities(
        choiceSpell(
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
            mode(destroy(target("enchantment")), targets = listOf(slot("enchantment", enchantment))),
            mode(move(target("card"), Zone.Exile, postBind = "exiled"), targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard))))),
        ),
    )

    // CR 208.1: toughness comparison
    @Test
    fun sungoldBarrage() = card(
        name = "Gilded Volley", cost = "{2}{W}", type = "Instant", text = "Destroy target creature with toughness 4 or greater.",
    ) parsesTo abilities(
        Ability.Spell(Instructions(targets = listOf(slot("creature", and(creature, ObjectFilter.Toughness(Comparison.AtLeast, n(4))))),
            steps = listOf(destroy(target("creature"))))),
    )

    // CR 701.9 (discard), 111.1, 702.147a (decayed)
    @Test
    fun noWayOut() = card(
        name = "No Escape Route", cost = "{2}{B}", type = "Sorcery",
        text = "Target opponent discards two cards. You create a 2/2 black Zombie creature token with decayed. (It can't block. When it attacks, sacrifice it at end of combat.)",
    ) parsesTo abilities(
        Ability.Spell(Instructions(targets = listOf(targetOpponent), steps = listOf(
            discard(2, Players.Target("opponent")),
            create(creatureToken("Zombie", listOf(Color.Black), 2, 2, abilities = listOf(Keyword.Decayed))),
        ))),
    )

    // CR 602.5 (activation condition), 118.8 (costs), 701.9, 121.1
    @Test
    fun falkenrathPitFighter() = card(
        name = "Bloodpit Brawler", cost = "{R}", type = "Creature — Vampire Warrior", pt = "2/1",
        text = "{1}{R}, Discard a card, Sacrifice a Vampire: Draw two cards. Activate only if an opponent lost life this turn.",
    ) parsesTo abilities(
        Ability.Activated(cost(mana("{1}{R}"), discardACard, sacrificeA(sub("Vampire"))), Instructions(steps = listOf(draw(2))),
            ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You, condition = opponentLostLife)),
    )

    // CR 603.2c: one trigger for one or more creatures; CR 603.4: once each turn
    @Test
    fun morbidOpportunist() = card(
        name = "Grim Scavenger", cost = "{2}{B}", type = "Creature — Human Rogue", pt = "1/3",
        text = "Whenever one or more other creatures die, draw a card. This ability triggers only once each turn.",
    ) parsesTo abilities(
        triggered(Trigger.On(EventPattern.ZoneChange(and(another, creature), from = Zone.Battlefield, to = Zone.Graveyard), oneOrMore = true),
            draw(1), perTurn = 1),
    )

    // CR 700.4 (dies), 121.1, 119.3
    @Test
    fun noviceOccultist() = card(
        name = "Apprentice Mystic", cost = "{1}{B}", type = "Creature — Human Wizard", pt = "1/2",
        text = "When this creature dies, you draw a card and you lose 1 life.",
    ) parsesTo abilities(
        triggered(diesSelf, draw(1), loseLife(1)),
    )

    // CR 613.1f, 702.2 (deathtouch), 702.11 (hexproof), 701.26 (untap); tapped and untapped are statuses
    @Test
    fun sarythTheVipersFang() = card(
        name = "Saryth, the Serpent's Tooth", cost = "{2}{G}{G}", type = "Legendary Creature — Human Warlock", pt = "3/4",
        text = """
            Other tapped creatures you control have deathtouch.
            Other untapped creatures you control have hexproof.
            {1}, {T}: Untap another target creature or land you control.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Deathtouch), affects = Objects.Each(and(another, tapped, creature, you))),
        static(has(Keyword.Hexproof), affects = Objects.Each(and(another, not(tapped), creature, you))),
        activated(cost(mana("{1}"), tap), untapIt(target("permanent")),
            targets = listOf(slot("permanent", and(another, or(creature, land), you)))),
    )

    // CR 611.3a, 702.7 (first strike), 508.1k
    @Test
    fun voldarenStinger() = card(
        name = "Crimson Sting", cost = "{R}", type = "Creature — Vampire Warrior", pt = "1/1",
        text = """
            This creature has first strike as long as it's attacking.
            {2}{R}: This creature gets +2/+0 until end of turn.
        """,
    ) parsesTo abilities(
        static(has(Keyword.FirstStrike), condition = Condition.ObjectMatches(Objects.Self, attacking)),
        activated(cost(mana("{2}{R}")), pump(Objects.Self, 2, 0)),
    )

    // CR 119.1, 111.1, 121.1: each condition is checked as the spell resolves, in order (CR 608.2c)
    @Test
    fun sunsetRevelry() = card(
        name = "Dusk Festival", cost = "{1}{W}", type = "Sorcery", text = """
            If an opponent has more life than you, you gain 4 life.
            If an opponent controls more creatures than you, create two 1/1 white Human creature tokens.
            If an opponent has more cards in hand than you, draw a card.
        """,
    ) parsesTo abilities(
        spell(
            Step.If(Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Life(Comparison.Greater, Value.LifeOf(Players.You)))), atLeast = 1),
                then = listOf(gainLife(4))),
            Step.If(opponentHasMore { p -> Value.Count(Objects.Each(and(creature, ObjectFilter.ControlledBy(p)))) },
                then = listOf(create(creatureToken("Human", listOf(Color.White), 1, 1), n(2)))),
            Step.If(Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Where(Condition.Compare(Value.HandSize(Players.Tested),
                Comparison.Greater, Value.HandSize(Players.You))))), atLeast = 1), then = listOf(draw(1))),
        ),
    )

    // CR 701.20 (look at the top cards), 701.9
    @Test
    fun organHoarder() = card(
        name = "Cadaver Reaper Mage", cost = "{3}{U}", type = "Creature — Zombie", pt = "3/2",
        text = "When this creature enters, look at the top three cards of your library, then put one of them into your hand and the rest into your graveyard.",
    ) parsesTo abilities(
        triggered(entersSelf,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(3), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
            move(Objects.Bound("kept"), Zone.Hand), move(Objects.Except(Objects.Bound("seen"), Objects.Bound("kept")), Zone.Graveyard)),
    )

    // CR 603.4 (intervening if), 119.3, 119.1
    @Test
    fun arrogantOutlaw() = card(
        name = "Brazen Brigand", cost = "{2}{B}", type = "Creature — Vampire Noble", pt = "3/2",
        text = "When this creature enters, if an opponent lost life this turn, each opponent loses 2 life and you gain 2 life.",
    ) parsesTo abilities(
        triggered(entersSelf, loseLife(2, Players.Each(PlayerFilter.Opponent)), gainLife(2), interveningIf = opponentLostLife),
    )
}
