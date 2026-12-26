package arcanum.parser.sets.stx

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.atOnce
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.sets.mkm.counterUnless
import kotlin.test.Test

class StxChunk13CounterDamageDestroyDiscardDrawGainTest {
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)

    // CR 118.12 (pays or is countered), 701.6a, 614.1a / 614.6 (exile in place of the graveyard)
    @Test
    fun rebuff() = card(
        name = "Rebuff Notion", cost = "{1}{U}", type = "Instant",
        text = "Counter target creature or planeswalker spell unless its controller pays {3}. If that spell is countered this way, exile it instead of putting it into its owner's graveyard.",
    ) parsesTo abilities(
        spell(*counterUnless("{3}").toTypedArray(), targets = listOf(slot("spell", and(or(creature, planeswalker), spellFilter))),
            replacements = listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(target("spell")), from = Zone.Stack, to = Zone.Graveyard),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile)))))),
    )

    // CR 118.12, 100.2a (any number of copies in a deck), 120.3 (damage to each opponent), 701.19 (search, then shuffle)
    @Test
    fun dragonsApproach() = card(
        name = "Wyrm's Descent", cost = "{2}{R}", type = "Sorcery",
        text = """
            Wyrm's Descent deals 3 damage to each opponent. You may exile this spell and four cards named Wyrm's Descent from your graveyard. If you do, search your library for a Dragon creature card, put it onto the battlefield, then shuffle.
            A deck can have any number of cards named Wyrm's Descent.
        """,
    ) parsesTo abilities(
        spell(damage(3, eachOpponent),
            Step.Pay(cost(CostPart.Exile(CostObjects.Self, from = Zone.Stack),
                // CR 118.1, 608.2f: one instruction, so all are exiled at once
                CostPart.Exile(CostObjects.Choose(and(ObjectFilter.Named("Wyrm's Descent"), ObjectFilter.InZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You)), n(4)),
                    from = Zone.Graveyard, together = true)), payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(
                Step.Do(Effect.Search(Players.You, and(sub("Dragon"), creature), n(1), zones = listOf(Zone.Library), bind = "found", searcher = Players.You)),
                move(Objects.Bound("found"), Zone.Battlefield),
                Step.Do(Effect.Shuffle(Players.You))))),
        static(Mechanic.AnyNumberInDeck),
    )

    // CR 115.3 (the second "any other target" differs from the first), 120.3, 106.1 (mana added in the spell's resolution)
    @Test
    fun explosiveWelcome() = card(
        name = "Blasting Greeting", cost = "{7}{R}", type = "Instant",
        text = "Blasting Greeting deals 5 damage to any target and 3 damage to any other target. Add {R}{R}{R}.",
    ) parsesTo abilities(
        spell(atOnce(damage(5, toAny), damage(3, Recipients(target = "other"))),
            doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{R}{R}{R}")!!)), Players.You)),
            targets = listOf(anyTarget, anyTarget.copy(name = "other", distinctFrom = listOf("any")))),
    )

    // CR 603.10 (a batch trigger: one or more cards leaving), 120.3
    @Test
    fun fumingEffigy() = card(
        name = "Smoking Idol", cost = "{3}{R}", type = "Creature — Spirit", pt = "4/3",
        text = "Whenever one or more cards leave your graveyard, this creature deals 1 damage to each opponent.",
    ) parsesTo abilities(
        triggered(leaveYourGraveyard, damage(1, eachOpponent)),
    )

    // CR 700.2 (modes), 120.3, 701.8a
    @Test
    fun ripApart() = card(
        name = "Rift Asunder", cost = "{R}{W}", type = "Sorcery",
        text = """
            Choose one —
            • Rift Asunder deals 3 damage to target creature or planeswalker.
            • Destroy target artifact or enchantment.
        """,
    ) parsesTo abilities(
        modal(
            mode(damage(3, toObjects(target("permanent"))), targets = listOf(slot("permanent", or(creature, planeswalker)))),
            mode(destroy(target("permanent")), targets = listOf(slot("permanent", or(artifact, enchantment)))),
        ),
    )

    // CR 700.2, 115.4 (any target), 701.8a
    @Test
    fun startFromScratch() = card(
        name = "Begin Afresh Now", cost = "{2}{R}", type = "Sorcery — Lesson",
        text = """
            Choose one —
            • Begin Afresh Now deals 1 damage to any target.
            • Destroy target artifact.
        """,
    ) parsesTo abilities(
        modal(
            mode(damage(1, toAny), targets = listOf(anyTarget)),
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
        ),
    )

    // CR 700.2, 702.9 (flying), 120.3, 701.8a
    @Test
    fun tangletrap() = card(
        name = "Snarevine", cost = "{1}{G}", type = "Instant",
        text = """
            Choose one —
            • Snarevine deals 5 damage to target creature with flying.
            • Destroy target artifact.
        """,
    ) parsesTo abilities(
        modal(
            mode(damage(5, toObjects(target("creature"))), targets = listOf(slot("creature", and(creature, kw(Keyword.Flying))))),
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
        ),
    )

    // CR 701.8a, 115.1
    @Test
    fun fracture() = card(
        name = "Sunder Relic", cost = "{W}{B}", type = "Instant",
        text = "Destroy target artifact, enchantment, or planeswalker.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")), targets = listOf(slot("permanent", or(artifact, enchantment, planeswalker)))),
    )

    // CR 603.7c (a delayed trigger for each block this turn), 509.1, 119.3
    @Test
    fun mageHuntersOnslaught() = card(
        name = "Warden Purge", cost = "{2}{B}{B}", type = "Sorcery",
        text = """
            Destroy target creature or planeswalker.
            Whenever a creature blocks this turn, its controller loses 1 life.
        """,
    ) parsesTo abilities(
        spell(destroy(target("permanent")),
            doing(Effect.CreateDelayedTrigger(
                trigger = on(EventPattern.Block(creature, ObjectFilter.Any)),
                instructions = Instructions(steps = listOf(loseLife(1, Players.ControllerOf(Objects.EventObject(EventRole.Object))))),
                duration = Duration.EndOfTurn,
                repeats = true,
            )),
            targets = listOf(slot("permanent", or(creature, planeswalker)))),
    )

    // CR 701.9 (discard), 608.2c ("that many" is the number discarded), 111.1 (the token), 404.1 (the graveyard)
    @Test
    fun illuminateHistory() = card(
        name = "Kindle the Past", cost = "{2}{R}{R}", type = "Sorcery — Lesson",
        text = "Discard any number of cards, then draw that many cards. Then if there are seven or more cards in your graveyard, create a 3/2 red and white Spirit creature token.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Objects(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.You))), n(0), null), bind = "chosen", chooser = Players.You),
            doing(Effect.Discard(Players.You, n(1), ObjectFilter.Any, objects = Objects.Bound("chosen"), postBind = "discarded")),
            doing(Effect.Draw(Players.You, Value.Count(Objects.Bound("discarded")))),
            ifThen(Condition.Exists(inYourGraveyard(), atLeast = 7),
                create(creatureToken("Spirit", listOf(Color.Red, Color.White), 3, 2)))),
    )

    // CR 701.7 (draw), 305.4 (put onto the battlefield, not played)
    @Test
    fun eurekaMoment() = card(
        name = "Gleam of Insight", cost = "{2}{G}{U}", type = "Instant",
        text = "Draw two cards. You may put a land card from your hand onto the battlefield.",
    ) parsesTo abilities(
        spell(draw(2),
            Step.Choose(Choice.Objects(and(land, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield)),
    )

    // CR 701.9 (discard), 608.2c
    @Test
    fun practicalResearch() = card(
        name = "Applied Study", cost = "{3}{U}{R}", type = "Instant",
        text = "Draw four cards. Then discard two cards unless you discard an instant or sorcery card.",
    ) parsesTo abilities(
        spell(draw(4),
            Step.Pay(cost(CostPart.Discard(CostObjects.Choose(or(instant, sorcery), count = n(1)))), payer = Players.You, bind = "paid"),
            Step.If(Condition.Not(Condition.Did("paid")), then = listOf(discard(2)))),
    )

    // CR 603.4 (intervening if), 603.10a (the creature as it last existed), 122.1a (+1/+1 counter)
    @Test
    fun promisingDuskmage() = card(
        name = "Hopeful Hexer", cost = "{2}{B}", type = "Creature — Human Warlock", pt = "2/3",
        text = "When this creature dies, if it had a +1/+1 counter on it, draw a card.",
    ) parsesTo abilities(
        triggered(diesSelf, draw(1),
            interveningIf = Condition.ObjectMatches(Objects.EventObject(EventRole.Before), ObjectFilter.HasCounter(p1p1, 1))),
    )

    // CR 611.3, 506.4 (attacking creatures), 702.4 (double strike)
    @Test
    fun bladeHistorian() = card(
        name = "Edge Chronicler", cost = "{R/W}{R/W}{R/W}{R/W}", type = "Creature — Human Cleric", pt = "2/3",
        text = "Attacking creatures you control have double strike.",
    ) parsesTo abilities(
        static(has(Keyword.DoubleStrike), affects = Objects.Each(and(attacking, creature, you))),
    )

    // CR 702.15 (lifelink), 611.3 (a static ability that applies only during your turn)
    @Test
    fun leechFanatic() = card(
        name = "Siphon Zealot", cost = "{1}{B}", type = "Creature — Human Warlock", pt = "2/2",
        text = "During your turn, this creature has lifelink.",
    ) parsesTo abilities(
        static(has(Keyword.Lifelink), condition = Condition.YourTurn),
    )
}
