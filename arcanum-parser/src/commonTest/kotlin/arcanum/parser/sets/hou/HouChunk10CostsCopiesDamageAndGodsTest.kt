package arcanum.parser.sets.hou

import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.CopyException
import arcanum.api.CostChange
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Hour of Devastation chunk 10: a block restriction, copying a spell, cost reductions, a counterspell mode, a token copy, two Gods that come back
 * to hand, spells against one planeswalker type, damage, and drawing with a discard that returning a land avoids. */
class HouChunk10CostsCopiesDamageAndGodsTest {
    private val red = ObjectFilter.OfColor(ColorRef.Literal(Color.Red))
    private val green = ObjectFilter.OfColor(ColorRef.Literal(Color.Green))

    /** "If you do" after an optional cost paid as the ability resolves (CR 118.12). */
    private fun ifPaid(vararg then: Step) = ifThen(Condition.Did("paid"), *then)

    /** "When <this> dies, return it to its owner's hand at the beginning of the next end step." (CR 603.7a, 603.7c) */
    private val returnsToHandAtEndStep = triggered(diesSelf,
        Step.Bind(Objects.EventObject(EventRole.After), "sacrificed"),
        doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any),
            Instructions(steps = listOf(move(Objects.Bound("sacrificed"), Zone.Hand))))))

    // CR 509.1b, 611.3a
    @Test
    fun marrowCleaver() = card(
        name = "Marrow Cleaver",
        cost = "{2}{B}",
        type = "Creature — Zombie Minotaur",
        pt = "3/3",
        text = "This creature can't block unless you control another Zombie.",
    ) parsesTo abilities(
        static(Mechanic.CantBlock(ObjectFilter.Any), condition = Condition.Not(Condition.Exists(and(another, sub("Zombie"), you), atLeast = 1))),
    )

    // CR 603.5 (may), 707.10, 707.10c (new targets)
    @Test
    fun swarmIntelligence() = card(
        name = "Mirrored Intellect",
        cost = "{6}{U}",
        type = "Enchantment",
        text = "Whenever you cast an instant or sorcery spell, you may copy that spell. You may choose new targets for the copy.",
    ) parsesTo abilities(
        triggered(youCast(or(instant, sorcery)),
            Step.May(listOf(doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), Players.You, newTargets = true))), player = Players.You)),
    )

    // CR 601.2f; "on the battlefield": whoever controls them
    @Test
    fun hourOfRevelation() = card(
        name = "Hour of Unveiling",
        cost = "{3}{W}{W}{W}",
        type = "Sorcery",
        text = """
            This spell costs {3} less to cast if there are ten or more nonland permanents on the battlefield.
            Destroy all nonland permanents.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{3}")!!, n(1))),
            condition = Condition.Exists(and(nonland, permanentFilter), atLeast = 10)),
        spell(destroy(Objects.Each(and(nonland, permanentFilter)))),
    )

    // CR 601.2f, 603.6a (itself too), 701.20a, 700.3 (piles)
    @Test
    fun uneshCriosphinxSovereign() = card(
        name = "Umbrel, Riddle Sovereign",
        cost = "{4}{U}{U}",
        type = "Legendary Creature — Sphinx",
        pt = "4/4",
        text = """
            Flying
            Sphinx spells you cast cost {2} less to cast.
            Whenever Umbrel or another Sphinx you control enters, reveal the top four cards of your library. An opponent separates those cards into two piles. Put one pile into your hand and the other into your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CostChange(and(sub("Sphinx"), spellFilter, you), CostChange.Less(ManaCost.parse("{2}")!!, n(1)))),
        triggered(enters(or(ObjectFilter.Is(Objects.Self), and(another, sub("Sphinx"), you))),
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(4), fromTop = true), bind = "seen")),
            Step.Choose(Choice.Player(PlayerFilter.Opponent), bind = "opponent", chooser = Players.You),
            doing(Effect.SeparatePiles(Objects.Bound("seen"), separator = Players.Bound("opponent"), chooser = Players.You,
                chosenBind = "chosen pile", otherBind = "other pile")),
            move(Objects.Bound("chosen pile"), Zone.Hand),
            move(Objects.Bound("other pile"), Zone.Graveyard)),
    )

    // CR 700.2a, 118.12a (unless), 401.4 (any order)
    @Test
    fun supremeWill() = card(
        name = "Paramount Will",
        cost = "{2}{U}",
        type = "Instant",
        text = """
            Choose one —
            • Counter target spell unless its controller pays {3}.
            • Look at the top four cards of your library. Put one of them into your hand and the rest on the bottom of your library in any order.
        """,
    ) parsesTo abilities(
        modal(
            mode(
                Step.Pay(manaCost("{3}"), payer = Players.ControllerOf(target("spell")), bind = "paid"),
                ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(target("spell")))),
                targets = listOf(slot("spell", spellFilter)),
            ),
            mode(
                doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(4), fromTop = true), players = Players.You, bind = "seen")),
                Step.Choose(Choice.Objects(ObjectFilter.Any, min = n(1), max = n(1), from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
                move(Objects.Bound("kept"), Zone.Hand),
                doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("kept")), Destination(Zone.Library, libraryPosition = -1))),
            ),
        ),
    )

    // CR 400.7 ("that card" is the card in exile), 707.2, 707.9b (the exceptions are copiable, the Zombie type replaces the others, CR 205.1a); "It gains haste": the token, not the card
    @Test
    fun godPharaohsGift() = card(
        name = "Boon of the God-King",
        cost = "{7}",
        type = "Artifact",
        text = "At the beginning of combat on your turn, you may exile a creature card from your graveyard. If you do, create a token that's a copy of that card, except it's a 4/4 black Zombie. It gains haste until end of turn.",
    ) parsesTo abilities(
        triggered(beginningOfCombatOnYourTurn,
            Step.Pay(cost(CostPart.Exile(CostObjects.Choose(creature, n(1)), from = Zone.Graveyard, postBind = "exiled")), payer = Players.You, bind = "paid"),
            ifPaid(
                create(TokenSpec.CopyOf(Objects.Bound("exiled"), except = listOf(
                    CopyException.PowerToughness(4, 4),
                    CopyException.Colors(listOf(ColorRef.Literal(Color.Black))),
                    CopyException.Types(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Zombie"))), replaceSubtypes = true),
                )), bind = "token"),
                gains(Objects.Bound("token"), Keyword.Haste))),
    )

    // CR 121.2 (one trigger a card), 603.7c
    @Test
    fun theLocustGod() = card(
        name = "The Swarm Deity",
        cost = "{4}{U}{R}",
        type = "Legendary Creature — God",
        pt = "4/4",
        text = """
            Flying
            Whenever you draw a card, create a 1/1 blue and red Insect creature token with flying and haste.
            {2}{U}{R}: Draw a card, then discard a card.
            When The Swarm Deity dies, return it to its owner's hand at the beginning of the next end step.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.Draw(PlayerFilter.You)),
            create(creatureToken("Insect", listOf(Color.Blue, Color.Red), 1, 1, abilities = listOf(Keyword.Flying, Keyword.Haste)))),
        activated(cost(mana("{2}{U}{R}")), draw(1), discard(1)),
        returnsToHandAtEndStep,
    )

    // CR 700.2a, 120.3e, 701.8a
    @Test
    fun abrade() = card(
        name = "Scour Away",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            Choose one —
            • Scour Away deals 3 damage to target creature.
            • Destroy target artifact.
        """,
    ) parsesTo abilities(
        modal(
            mode(damage(3, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
        ),
    )

    // CR 115.1, 608.2c, 118.12
    @Test
    fun chandrasDefeat() = card(
        name = "Fall of the Firebrand",
        cost = "{R}",
        type = "Instant",
        text = "Fall of the Firebrand deals 5 damage to target red creature or red planeswalker. If that permanent is a Chandra planeswalker, you may discard a card. If you do, draw a card.",
    ) parsesTo abilities(
        spell(
            damage(5, toObjects(target("permanent"))),
            ifThen(Condition.ObjectMatches(target("permanent"), and(sub("Chandra"), planeswalker)),
                Step.Pay(cost(discardACard), payer = Players.You, bind = "paid"),
                ifPaid(draw(1))),
            targets = listOf(slot("permanent", or(and(red, creature), and(red, planeswalker)))),
        ),
    )

    // CR 120.3e; "each other creature": yours too
    @Test
    fun chaosMaw() = card(
        name = "Rift Gorger",
        cost = "{5}{R}{R}",
        type = "Creature — Hellion",
        pt = "6/6",
        text = "When this creature enters, it deals 3 damage to each other creature.",
    ) parsesTo abilities(
        triggered(entersSelf, damage(3, toObjects(Objects.Each(and(another, creature))))),
    )

    // CR 115.1c: an opponent, or any planeswalker
    @Test
    fun zealotOfTheGodPharaoh() = card(
        name = "Devotee of the God-King",
        cost = "{3}{R}",
        type = "Creature — Minotaur Archer",
        pt = "4/3",
        text = "{4}{R}: This creature deals 2 damage to target opponent or planeswalker.",
    ) parsesTo abilities(
        activated(cost(mana("{4}{R}")), damage(2, Recipients(target = "opponent or planeswalker")),
            targets = listOf(TargetSlot("opponent or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Opponent), min = n(1), max = n(1)))),
    )

    // CR 115.1, 608.2h (the permanent as it last existed); "green" says nothing of the Forest
    @Test
    fun nissasDefeat() = card(
        name = "Fall of the Worldwaker",
        cost = "{2}{G}",
        type = "Sorcery",
        text = "Destroy target Forest, green enchantment, or green planeswalker. If that permanent was a Nissa planeswalker, draw a card.",
    ) parsesTo abilities(
        spell(
            destroy(target("permanent")),
            ifThen(Condition.ObjectMatches(target("permanent"), and(sub("Nissa"), planeswalker)), draw(1)),
            targets = listOf(slot("permanent", or(sub("Forest"), and(green, enchantment), and(green, planeswalker)))),
        ),
    )

    // CR 603.3d (the target is chosen as the trigger goes on the Stack), 118.12
    @Test
    fun waspOfTheBitterEnd() = card(
        name = "Gnat of the Bleak End",
        cost = "{1}{B}",
        type = "Creature — Insect Horror",
        pt = "2/1",
        text = """
            Flying
            Whenever you cast a Bolas planeswalker spell, you may sacrifice this creature. If you do, destroy target creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(youCast(and(sub("Bolas"), planeswalker)),
            Step.Pay(cost(sacrificeSelf), payer = Players.You, bind = "paid"),
            ifPaid(destroy(target("creature"))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 603.10a (the creature as it last existed, whoever controlled it), 603.7c
    @Test
    fun theScorpionGod() = card(
        name = "The Stinger Deity",
        cost = "{3}{B}{R}",
        type = "Legendary Creature — God",
        pt = "6/5",
        text = """
            Whenever a creature with a -1/-1 counter on it dies, draw a card.
            {1}{B}{R}: Put a -1/-1 counter on another target creature.
            When The Stinger Deity dies, return it to its owner's hand at the beginning of the next end step.
        """,
    ) parsesTo abilities(
        triggered(dies(and(creature, ObjectFilter.HasCounter(m1m1, atLeast = 1))), draw(1)),
        activated(cost(mana("{1}{B}{R}")), counters(target("creature"), kind = m1m1), targets = listOf(slot("creature", and(another, creature)))),
        returnsToHandAtEndStep,
    )

    // CR 118.12a: returning the land is chosen as the spell resolves, after the draw
    @Test
    fun tragicLesson() = card(
        name = "Woeful Lesson",
        cost = "{2}{U}",
        type = "Instant",
        text = "Draw two cards. Then discard a card unless you return a land you control to its owner's hand.",
    ) parsesTo abilities(
        spell(
            draw(2),
            Step.Pay(cost(CostPart.ReturnToHand(CostObjects.Choose(and(land, you), count = n(1)))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), discard(1)),
        ),
    )
}
