package arcanum.parser.sets.ori

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.thisWay
import kotlin.test.Test

/** Magic Origins chunk 04: discards and life lost by a number, choices made for every player, names chosen from revealed hands, and triggers on
 * other players' cards and permanents. */
class OriChunk04DiscardLifeAndTriggersTest {
    private val eachPlayer = Each.Players(Players.Each(PlayerFilter.Any))
    private val thePlayer = Players.Bound("player")
    private val theirs = ObjectFilter.ControlledBy(PlayerFilter.Is(thePlayer))
    private val ownedByThem = ObjectFilter.OwnedBy(PlayerFilter.Is(thePlayer))

    // CR 601.2h (the additional cost), 608.2h (the sacrificed creature's power as it last existed)
    @Test
    fun anguishedMusings() = card(
        name = "Anguished Musings",
        cost = "{2}{B}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Target player discards a number of cards equal to the sacrificed creature's power.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature, preBind = "sacrificed")))),
        spell(doing(Effect.Discard(Players.Target("player"), power(Objects.Bound("sacrificed")), ObjectFilter.Any)), targets = listOf(targetPlayer)),
    )

    // CR 603.2, 119.3: the damaged player's loss, counted in your own graveyard as the ability resolves (CR 608.2h)
    @Test
    fun cairnbladeRaider() = card(
        name = "Cairnblade Raider",
        cost = "{2}{B}",
        type = "Creature — Human Warrior",
        pt = "1/4",
        text = """
            Deathtouch (Any amount of damage this deals to a creature is enough to destroy it.)
            Whenever this creature deals combat damage to a player, that player loses life equal to the number of creature cards in your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        triggered(combatDamageToAPlayer, doing(Effect.LoseLife(Players.EventPlayer, count(inYourGraveyard(creature))))),
    )

    // CR 102.3, 608.2h: only the opponents with no Elf as the ability resolves
    @Test
    fun briarbowStalker() = card(
        name = "Briarbow Stalker",
        cost = "{B}",
        type = "Creature — Elf Archer",
        pt = "1/2",
        text = "Whenever this creature attacks, each opponent who doesn't control an Elf loses 1 life.",
    ) parsesTo abilities(
        triggered(attacksSelf, loseLife(1, Players.Each(PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Where(
            Condition.Not(Condition.Exists(and(sub("Elf"), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Tested))), atLeast = 1)))))))),
    )

    // CR 101.4, 608.2d (you choose, for each player in turn order), 701.21a (each player sacrifices their own, all at once); a land may be chosen as
    // the artifact or creature, but no land is sacrificed
    @Test
    fun ruinousHubris() = card(
        name = "Ruinous Hubris",
        cost = "{3}{W}{W}",
        type = "Sorcery",
        text = "For each player, you choose from among the permanents that player controls an artifact, a creature, an enchantment, and a planeswalker. " +
            "Then each player sacrifices all other nonland permanents they control.",
    ) parsesTo abilities(
        spell(Step.ForEach(eachPlayer, "player", together = true,
            steps = listOf("an artifact" to artifact, "a creature" to creature, "an enchantment" to enchantment,
                "a planeswalker" to ObjectFilter.Type(CardType.Planeswalker)).map { (said, type) ->
                Step.Choose(Choice.Objects(and(type, permanentFilter, theirs), n(1), n(1)), bind = "kept ${said.substringAfter(' ')}", chooser = Players.You,
                    text = "Choose $said from among the permanents they control.", they = thePlayer)
            } + doing(Effect.Sacrifice(Objects.Except(Objects.Each(and(nonland, permanentFilter, theirs)),
                Objects.Union(listOf("artifact", "creature", "enchantment", "planeswalker").map { Objects.Bound("kept $it") })))))),
    )

    // CR 614.1c, 614.12 (done as it enters), 607.2d (the name kept for the other ability), 201.4b, 101.2
    @Test
    fun vathessar() = card(
        name = "Vathessar, Grand Arbiter",
        cost = "{5}{U}{U}",
        type = "Legendary Creature — Sphinx",
        pt = "5/5",
        text = """
            Flying
            As Vathessar enters, each opponent reveals their hand. You choose the name of a nonland card revealed this way.
            Your opponents can't cast spells with the chosen name (as long as this creature is on the battlefield).
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.AsEnters(listOf(
            doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Opponent))), bind = "revealed")),
            Step.Choose(Choice.CardName(nonland, from = Objects.Bound("revealed")), bind = "name", chooser = Players.You, remember = true,
                text = "Choose the name of a nonland card revealed this way.")))))),
        playerStatic(Mechanic.CantCast(ObjectFilter.RememberedName("name")), players = Players.Each(PlayerFilter.Opponent)),
    )

    // CR 608.2c, 608.2e, 701.24a, 121.1: hands and permanents by owner, all at once; each draws what they shuffled in; CR 101.4 (lands put at once)
    @Test
    fun theLastDaybreak() = card(
        name = "The Last Daybreak",
        cost = "{6}{G}{G}{G}",
        type = "Sorcery",
        text = "Each player shuffles all cards from their hand and all permanents they own into their library, then draws that many cards. " +
            "Each player may put any number of land cards from their hand onto the battlefield. Exile The Last Daybreak.",
    ) parsesTo abilities(
        spell(
            Step.ForEach(eachPlayer, "player", together = true, steps = listOf(
                move(Objects.Each(and(or(inZone(Zone.Hand), permanentFilter), ownedByThem)), Zone.Library, postBind = "shuffled").thisWay(),
                doing(Effect.Shuffle(thePlayer)),
                doing(Effect.Draw(thePlayer, Value.Count(Objects.Bound("shuffled")))))),
            Step.ForEach(eachPlayer, "player", together = true, steps = listOf(
                Step.Choose(Choice.Objects(and(land, inZone(Zone.Hand), ownedByThem), n(0), null), bind = "chosen", chooser = thePlayer),
                move(Objects.Bound("chosen"), Zone.Battlefield))),
            move(Objects.Self, Zone.Exile)),
    )

    // CR 507.1 (each opponent's own turn), 603.3d; "that player" is the one whose turn it is
    @Test
    fun wardenOfTheEndlessVigil() = card(
        name = "Warden of the Endless Vigil",
        cost = "{5}{W}",
        type = "Creature — Giant Soldier",
        pt = "4/6",
        text = """
            Vigilance (Attacking doesn't cause this creature to tap.)
            At the beginning of combat on each opponent's turn, tap target creature that player controls.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(stepBegins(TurnStep.BeginningOfCombat, PlayerFilter.Opponent), tapIt(target("creature")),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.EventPlayer)))))),
    )

    // CR 603.7b-c (a delayed trigger that triggers each time this turn), 603.10a (the creature and its controller as it last existed)
    @Test
    fun kissOfNightbane() {
        val that = target("creature")
        card(
            name = "Kiss of Nightbane",
            cost = "{B}",
            type = "Instant",
            text = "Target creature you control gets +1/+0 and gains deathtouch until end of turn. Whenever a creature dealt damage by that creature dies this " +
                "turn, its controller loses 2 life. (Any amount of damage a creature with deathtouch deals to a creature is enough to destroy it.)",
        ) parsesTo abilities(
            spell(
                pump(that, 1, 0, has(Keyword.Deathtouch)),
                doing(Effect.CreateDelayedTrigger(
                    dies(and(creature, ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Is(that), RecipientFilter()), role = EventRole.Object))),
                    Instructions(steps = listOf(loseLife(2, Players.ControllerOf(Objects.EventObject(EventRole.Before))))),
                    duration = Duration.EndOfTurn, repeats = true)),
                targets = listOf(slot("creature", creatureYouControl))),
        )
    }

    // CR 603.10a (looks back at the card in the graveyard), 400.3 (an opponent's graveyard holds the cards they own), 113.6m (works in the graveyard)
    @Test
    fun orsasColossus() = card(
        name = "Orsa's Colossus",
        cost = "{1}{B}{B}{B}",
        type = "Creature — Giant",
        pt = "5/5",
        text = """
            As long as your opponents control no creatures, this creature has indestructible. (Damage and effects that say "destroy" don't destroy it.)
            Whenever a creature card leaves an opponent's graveyard, you may discard a card. If you do, return this card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Indestructible), condition = Condition.Not(Condition.Exists(creatureOpponentControls, atLeast = 1))),
        triggered(on(EventPattern.ZoneChange(and(creature, cardFilter, ObjectFilter.OwnedBy(PlayerFilter.Opponent)), from = Zone.Graveyard)),
            Step.Pay(cost(discardACard), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), move(Objects.Self, Zone.Hand)),
            functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 102.1, 108.3: any player but you, a teammate too; whoever controls the permanent, a token included (CR 111.2)
    @Test
    fun ghorvane() = card(
        name = "Ghorvane, Soul Miser",
        cost = "{4}{B}{B}",
        type = "Legendary Creature — Demon",
        pt = "6/6",
        text = """
            Flying
            Whenever a permanent owned by another player is put into a graveyard from the battlefield, you draw a card and you lose 1 life.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(dies(and(permanentFilter, not(ObjectFilter.OwnedBy(PlayerFilter.You)))), draw(1), loseLife(1)),
    )
}
