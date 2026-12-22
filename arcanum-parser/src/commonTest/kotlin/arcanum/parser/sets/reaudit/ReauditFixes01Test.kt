package arcanum.parser.sets.reaudit

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Re-audit fixes, batch 01 (push 2026-12-22): supported cards whose model a re-audit flagged, each checked against its oracle text and
 * the Comprehensive Rules. A misread's test fails before its fix; a false alarm's test shows the model right.
 */
class ReauditFixes01Test {
    private val spirit = creatureToken("Spirit", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Flying))

    // Old Man Willow: "another creature or a token": the token has an article of its own, so "another" belongs to "creature" only (rules
    // of English, CR 608.2c): a token copy of the card may sacrifice itself as "a token"
    @Test
    fun anotherCreatureOrATokenLeavesTheTokenUnqualified() = card(
        name = "Gnarlroot Elder Willow", cost = "{2}{B}{G}", type = "Legendary Creature — Treefolk", pt = "4/4",
        text = "Whenever Gnarlroot Elder Willow attacks, you may sacrifice another creature or a token. When you do, target creature an " +
            "opponent controls gets -2/-2 until end of turn.",
    ) parsesTo abilities(
        triggered(attacksSelf, Step.Pay(cost(sacrificeA(or(and(another, creature), token))), payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(doing(Effect.ReflexiveTrigger(Instructions(targets = listOf(slot("creature", creatureOpponentControls)),
                steps = listOf(pump(target("creature"), -2, -2)))))))),
    )

    // Kumena's Speaker's wording: "another Merfolk or an Island": this creature counts as "an Island" if it is one (CR 608.2c)
    @Test
    fun youControlAnotherMerfolkOrAnIsland() = card(
        name = "Marsh Pathspeaker", cost = "{G}", type = "Creature — Merfolk Shaman", pt = "1/1",
        text = "This creature gets +1/+1 as long as you control another Merfolk or an Island.",
    ) parsesTo abilities(
        static(pt(1, 1), condition = Condition.Exists(and(or(and(another, sub("Merfolk")), sub("Island")), you), atLeast = 1)),
    )

    // Mirkwood Bats: the token you create is the one you own, whoever controls it as it enters (CR 111.2); the token you sacrifice is one
    // you control (CR 701.21a)
    @Test
    fun youCreateATokenMeansYouOwnIt() = card(
        name = "Duskwing Colony", cost = "{3}{B}", type = "Creature — Bat", pt = "2/3",
        text = """
            Flying
            Whenever you create or sacrifice a token, each opponent loses 1 life.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(Trigger.On(listOf(EventPattern.CreateToken(ObjectFilter.OwnedBy(PlayerFilter.You)), EventPattern.Sacrifice(and(token, you)))),
            loseLife(1, Players.Each(PlayerFilter.Opponent))),
    )

    // Rosie Cotton's wording, a sibling: "Whenever you create a token" is a token you own (CR 111.2)
    @Test
    fun wheneverYouCreateATokenMeansYouOwnIt() = card(
        name = "Hearthside Gardener", cost = "{2}{W}", type = "Creature — Halfling Peasant", pt = "1/1",
        text = "Whenever you create a token, put a +1/+1 counter on target creature you control other than Hearthside Gardener.",
    ) parsesTo abilities(
        triggered(on(EventPattern.CreateToken(ObjectFilter.OwnedBy(PlayerFilter.You))), counters(target("creature")),
            targets = listOf(slot("creature", and(another, creature, you)))),
    )

    // Andúril: "If that creature is legendary": the attacker of the event, as it last existed if it left (CR 608.2h), not whatever the
    // Equipment is attached to as the ability resolves
    @Test
    fun thatCreatureIsTheAttacker() = card(
        name = "Flamebrand of the Westmarch", cost = "{3}", type = "Legendary Artifact — Equipment",
        text = """
            Equipped creature gets +3/+1.
            Whenever equipped creature attacks, create two tapped 1/1 white Spirit creature tokens with flying. If that creature is legendary, instead create two of those tokens that are tapped and attacking.
            Equip {2}
        """,
    ) parsesTo abilities(
        static(pt(3, 1), affects = equippedCreature),
        triggered(on(EventPattern.Attack(ObjectFilter.Is(equippedCreature))),
            Step.If(Condition.ObjectMatches(Objects.EventObject(EventRole.Object), legendary),
                then = listOf(doing(Effect.CreateToken(spirit, n(2), Players.You, tapped = true, attacking = AttackTarget.Chosen))),
                otherwise = listOf(doing(Effect.CreateToken(spirit, n(2), Players.You, tapped = true))))),
        equip("{2}"),
    )

    // Fecund Greenshell (false alarm): "Otherwise" follows "you may put it onto the battlefield tapped", so a declined land goes to the
    // hand like a nonland card (CR 608.2c, rules of English; rulings register, AFR)
    @Test
    fun otherwiseFollowsTheDeclinedPut() = card(
        name = "Mossback Broodshell", cost = "{3}{G}{G}", type = "Creature — Elemental Turtle", pt = "4/6",
        text = "When Mossback Broodshell enters, look at the top card of your library. If it's a land card, you may put it onto the " +
            "battlefield tapped. Otherwise, put it into your hand.",
    ) parsesTo abilities(
        triggered(entersSelf,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true), Players.You, bind = "seen")),
            Step.If(Condition.ObjectMatches(Objects.Bound("seen"), land),
                then = listOf(Step.Pay(steps = listOf(move(Objects.Bound("seen"), Zone.Battlefield, tapped = true)), payer = Players.You, bind = "optional"),
                    Step.If(Condition.Not(Condition.Did("optional")), then = listOf(move(Objects.Bound("seen"), Zone.Hand)))),
                otherwise = listOf(move(Objects.Bound("seen"), Zone.Hand)))),
    )

    // Locus of Enlightenment (false alarm): "an ability that isn't a mana ability" is the Activate pattern's default (manaAbilities = false,
    // CR 605.1a): activating a mana ability doesn't trigger it
    @Test
    fun activateTriggerLeavesOutManaAbilities() = card(
        name = "Gleaming Locus Engine", cost = "{3}", type = "Legendary Artifact",
        text = "Whenever you activate an ability that isn't a mana ability, copy it. You may choose new targets for the copy.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Activate(ObjectFilter.Any, PlayerFilter.You, manaAbilities = false)),
            doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), Players.You, newTargets = true))),
    )

    // Season of Gathering, Season of Loss: "Choose up to five {P} worth of modes": any number of modes within the limit, none included
    // (CR 700.2i, 107.1c)
    @Test
    fun pawprintModesMayBeNone() = card(
        name = "Season of Kindling", cost = "{3}{R}{R}", type = "Sorcery",
        text = """
            Choose up to five {P} worth of modes. You may choose the same mode more than once.
            {P} — Season of Kindling deals 1 damage to each opponent.
            {P}{P} — Draw a card.
            {P}{P}{P} — You gain 3 life.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = Modes(listOf(
            Mode(Instructions(steps = listOf(damage(1, eachOpponent))), pawprints = 1),
            Mode(Instructions(steps = listOf(draw(1))), pawprints = 2),
            Mode(Instructions(steps = listOf(gainLife(3))), pawprints = 3),
        ), min = 0, max = 5, repeatable = true, pawprintLimit = 5, chooser = Players.You))),
    )

    // Soul Snare: "attacking you or a planeswalker you control": a creature attacking you (no planeswalker or battle attacked) or a
    // planeswalker you control; a battle you protect is neither, though you are its defending player (CR 506.3, 508.1b, 508.5)
    @Test
    fun attackingYouOrYourPlaneswalkerLeavesOutBattles() = card(
        name = "Soul Tether R01", cost = "{W}", type = "Enchantment",
        text = "{W}, Sacrifice this enchantment: Exile target creature that's attacking you or a planeswalker you control.",
    ) parsesTo abilities(
        activated(cost(mana("{W}"), sacrificeSelf), move(target("permanent"), Zone.Exile),
            targets = listOf(slot("permanent", and(creature, attacking, ObjectFilter.Where(Condition.Or(listOf(
                Condition.And(listOf(Condition.PlayerMatches(Players.DefendingPlayerOf(Objects.Tested), PlayerFilter.You),
                    Condition.Compare(Value.Count(Objects.AttackedBy(Objects.Tested)), Comparison.Equal, n(0)))),
                Condition.Compare(Value.Count(Objects.Where(Objects.AttackedBy(Objects.Tested), and(ObjectFilter.Type(CardType.Planeswalker), you))),
                    Comparison.AtLeast, n(1))))))))),
    )

    // Galvanic Relay: "During your next turn, you may play that card": an effect of the resolving spell that applies all of your next turn
    // (CR 611.2a), not a delayed trigger at your upkeep (no "at"/"when", CR 603.7)
    @Test
    fun duringYourNextTurnIsAnEffectNotATrigger() = card(
        name = "Galvanic Conduit R01", cost = "{2}{R}", type = "Sorcery",
        text = """
            Exile the top card of your library. During your next turn, you may play that card.
            Storm (When you cast this spell, copy it for each spell cast before it this turn.)
        """,
    ) parsesTo abilities(
        spell(move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Zone.Exile, postBind = "exiled"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)), Affected.Objects(Objects.Bound("exiled")),
                Duration.DuringNextTurnOf(Players.You)))),
        Keyword.Storm,
    )

    // Fires of Mount Doom: "When you play a card this way": casting that card or playing it as a land from exile this turn (CR glossary
    // "Play", 603.7b), not its leaving exile in any way at any time
    @Test
    fun playACardThisWayIsACastOrLandPlayThisTurn() = card(
        name = "Emberpeak Furnace R01", cost = "{2}{R}", type = "Legendary Enchantment",
        text = "{2}{R}: Exile the top card of your library. You may play that card this turn. When you play a card this way, Emberpeak Furnace R01 " +
            "deals 2 damage to each player.",
    ) parsesTo abilities(
        activated(cost(mana("{2}{R}")),
            move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Zone.Exile, postBind = "exiled"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)), Affected.Objects(Objects.Bound("exiled")),
                Duration.EndOfTurn)),
            doing(Effect.CreateDelayedTrigger(Trigger.On(listOf(EventPattern.Cast(ObjectFilter.Is(Objects.Bound("exiled")), PlayerFilter.You, from = Zone.Exile),
                EventPattern.PlayLand(ObjectFilter.Is(Objects.Bound("exiled")), PlayerFilter.You, from = Zone.Exile))),
                Instructions(steps = listOf(damage(2, Recipients(players = Players.Each(PlayerFilter.Any))))), duration = Duration.EndOfTurn))),
    )
}
