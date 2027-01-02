package arcanum.parser.sets.mid

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.atOnce
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** MID chunk 14: token creation, damage and a delayed trigger. Invented names, the real cards' oracle text. */
class MidChunk14TokensDamageDelayedTest {
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val decayedZombie = creatureToken("Zombie", listOf(Color.Black), 2, 2, abilities = listOf(Keyword.Decayed))
    private val opponentLostLife = Condition.HappenedThisTurn(EventPattern.LoseLife(PlayerFilter.Opponent), atLeast = 1, measure = Measure.Events)
    private val thatCreature = Objects.EventObject(EventRole.Object)
    private fun exileIfItWouldDie(slot: String) = Step.Do(Effect.ApplyMechanics(
        listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Target(slot)), from = Zone.Battlefield, to = Zone.Graveyard),
            modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))),
        affects = null, duration = Duration.EndOfTurn,
    ))

    // CR 603.4 (intervening if), 111.1
    @Test
    fun gloomwingWhisperer() = card(
        name = "Gloomwing Whisperer", cost = "{3}{B}", type = "Creature — Vampire", pt = "4/2",
        text = "When this creature enters, if an opponent lost life this turn, create a 1/1 black Bat creature token with flying.",
    ) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Bat", listOf(Color.Black), 1, 1, listOf(Keyword.Flying))), interveningIf = opponentLostLife),
    )

    // CR 700.4 (dies), 111.1
    @Test
    fun nestwardenWeaver() = card(
        name = "Nestwarden Weaver", cost = "{3}{G}", type = "Creature — Spider", pt = "2/4",
        text = """
            Reach
            When this creature dies, create a 1/2 green Spider creature token with reach.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        triggered(diesSelf, create(creatureToken("Spider", listOf(Color.Green), 1, 2, listOf(Keyword.Reach)))),
    )

    // CR 111.1
    @Test
    fun dawnbrightCathars() = card(
        name = "Dawnbright Cathars", cost = "{3}{W}", type = "Creature — Human Knight", pt = "3/3",
        text = "When this creature enters, create a 1/1 white Human creature token.",
    ) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Human", listOf(Color.White), 1, 1))),
    )

    // CR 603.12 (reflexive trigger: "When you do"), 702.147a (decayed), 115.1d (up to two targets)
    @Test
    fun graveyardHorde() = card(
        name = "Graveyard Horde", cost = "{4}{B}", type = "Creature — Zombie", pt = "3/4",
        text = "When this creature enters, create two 2/2 black Zombie creature tokens with decayed. When you do, exile up to two target cards from graveyards. (A creature with decayed can't block. When it attacks, sacrifice it at end of combat.)",
    ) parsesTo abilities(
        triggered(entersSelf, create(decayedZombie, n(2), bind = "done this way"),
            ifThen(Condition.NonEmpty("done this way"), reflexive(move(target("cards"), Zone.Exile),
                targets = listOf(slot("cards", ObjectFilter.And(listOf(cardFilter, ObjectFilter.InZone(Zone.Graveyard))), min = 0, max = 2))))),
    )

    // CR 702.147a (decayed)
    @Test
    fun wraithAbomination() = card(
        name = "Wraith Abomination", cost = "{2}{U}", type = "Creature — Zombie Bird", pt = "2/2",
        text = """
            Flying
            When this creature enters, create a 2/2 black Zombie creature token with decayed. (It can't block. When it attacks, sacrifice it at end of combat.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, create(decayedZombie)),
    )

    // CR 702.2 (deathtouch), 700.4, 702.147a
    @Test
    fun rottingHusk() = card(
        name = "Rotting Husk", cost = "{2}{B}", type = "Creature — Zombie", pt = "2/2",
        text = """
            Deathtouch
            When this creature dies, create a 2/2 black Zombie creature token with decayed. (It can't block. When it attacks, sacrifice it at end of combat.)
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        triggered(diesSelf, create(decayedZombie)),
    )

    // CR 111.2 (each opponent creates and controls the token), 603.10a-style leaves-battlefield not involved; 700.4: an opponent's creature dies
    @Test
    fun tormentorSpecialist() = card(
        name = "Tormentor Specialist", cost = "{1}{B}", type = "Creature — Vampire Warrior", pt = "3/3",
        text = """
            When this creature enters, each opponent creates a 1/1 white Human creature token.
            Whenever a creature an opponent controls dies, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.CreateToken(creatureToken("Human", listOf(Color.White), 1, 1), n(1), Players.Each(PlayerFilter.Opponent)))),
        triggered(dies(creatureOpponentControls), counters(Objects.Self)),
    )

    // CR 700.2 (modes), 120.3, 111.1, 603.2, 613.1 (haste until end of turn for the tokens just created)
    @Test
    fun razeTheManor() = card(
        name = "Raze the Manor", cost = "{3}{R}{R}", type = "Sorcery",
        text = """
            Choose one —
            • Raze the Manor deals 5 damage to each creature and each planeswalker.
            • Create three 1/1 red Devil creature tokens with "When this token dies, it deals 1 damage to any target." They gain haste until end of turn.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(damage(5, toObjects(Objects.Each(or(creature, planeswalker))))),
            mode(
                create(creatureToken("Devil", listOf(Color.Red), 1, 1, listOf(triggered(diesSelf, damage(1, toAny), targets = listOf(anyTarget)))), n(3), bind = "tokens"),
                gains(Objects.Bound("tokens"), Keyword.Haste),
            ),
        ))),
    )

    // CR 120.3, 119.3 (damage to the controller), 614.1a (exile instead of dying)
    @Test
    fun scorchTheCursed() = card(
        name = "Scorch the Cursed", cost = "{4}{R}", type = "Instant",
        text = "Scorch the Cursed deals 5 damage to target creature and 2 damage to that creature's controller. If that creature would die this turn, exile it instead.",
    ) parsesTo abilities(
        spell(
            atOnce(damage(5, toObjects(target("creature"))), damage(2, Recipients(players = Players.ControllerOf(target("creature"))))),
            exileIfItWouldDie("creature"),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 700.2, 120.3, 701.9 (discard), 701.8 (draw); "up to two" chooses 0..2 and draws as many as were discarded
    @Test
    fun pyreOfRelease() = card(
        name = "Pyre of Release", cost = "{1}{R}", type = "Instant",
        text = """
            Choose one —
            • Pyre of Release deals 3 damage to target creature or planeswalker.
            • Discard up to two cards, then draw that many cards.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(damage(3, toObjects(target("permanent"))), targets = listOf(slot("permanent", or(creature, planeswalker)))),
            mode(
                Step.Choose(Choice.Objects(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(2)), bind = "chosen", chooser = Players.You),
                doing(Effect.Discard(Players.You, n(2), ObjectFilter.Any, objects = Objects.Bound("chosen"))),
                doing(Effect.Draw(Players.You, Value.Count(Objects.Bound("chosen")))),
            ),
        ))),
    )

    // CR 508.1, 508.5 (defending player)
    @Test
    fun gashingPerforator() = card(
        name = "Gashing Perforator", cost = "{1}{R}", type = "Creature — Vampire", pt = "2/1",
        text = "Whenever this creature attacks, it deals 1 damage to defending player.",
    ) parsesTo abilities(
        triggered(attacksSelf, damage(1, Recipients(players = Players.DefendingPlayerOf(thatCreature)))),
    )

    // CR 120.3, 508.5, 608.2c (the replaced amount is 2 for a Zombie)
    @Test
    fun cleansingWyrm() = card(
        name = "Cleansing Wyrm", cost = "{3}{R}{R}", type = "Creature — Dragon", pt = "4/3",
        text = """
            Flying
            Whenever this creature attacks, it deals 1 damage to target creature defending player controls. If that creature is a Zombie, this creature deals 2 damage to it instead.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf,
            ifThen(Condition.ObjectMatches(target("creature"), sub("Zombie")),
                damage(2, toObjects(target("creature"))),
                otherwise = listOf(damage(1, toObjects(target("creature"))))),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.DefendingPlayerOf(Objects.Self))))))),
    )

    // CR 602.2 (tap ability), 603.2 (cast trigger), 701.26b (untap)
    @Test
    fun voltaicAlchemist() = card(
        name = "Voltaic Alchemist", cost = "{1}{R}", type = "Creature — Human Shaman", pt = "0/3",
        text = """
            Defender
            {T}: This creature deals 1 damage to each opponent.
            Whenever you cast an instant or sorcery spell, untap this creature.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(cost(tap), damage(1, eachOpponent)),
        triggered(youCast(or(instant, sorcery)), untapIt(Objects.Self)),
    )

    // CR 603.4, 120.3, 700.2 (X is the Vampires you control)
    @Test
    fun nightwatchAmbusher() = card(
        name = "Nightwatch Ambusher", cost = "{2}{R}", type = "Creature — Vampire Archer", pt = "2/2",
        text = "When this creature enters, if an opponent lost life this turn, it deals X damage to up to one target creature or planeswalker, where X is the number of Vampires you control.",
    ) parsesTo abilities(
        triggered(entersSelf, damage(count(and(sub("Vampire"), you)), toObjects(target("permanent"))),
            targets = listOf(slot("permanent", or(creature, planeswalker), min = 0)), interveningIf = opponentLostLife),
    )

    // CR 603.7 (delayed trigger), 700.4, 614.1a, 603.10
    @Test
    fun lysaHiddenArchangel() = card(
        name = "Lysa, Hidden Archangel", cost = "{2}{W}{W}{B}", type = "Legendary Creature — Angel", pt = "4/5",
        text = """
            Flying, lifelink
            Whenever another nontoken creature you control dies, return that card to its owner's hand at the beginning of the next end step.
            If a creature an opponent controls would die, exile it instead.
        """,
    ) parsesTo abilities(
        Keyword.Flying, Keyword.Lifelink,
        triggered(dies(and(another, not(token), creature, you)),
            Step.Bind(Objects.EventObject(EventRole.After), "sacrificed"),
            delayed(stepBegins(TurnStep.End, PlayerFilter.Any), move(Objects.Bound("sacrificed"), Zone.Hand))),
        static(Mechanic.Replacement(EventPattern.ZoneChange(creatureOpponentControls, from = Zone.Battlefield, to = Zone.Graveyard),
            modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))),
    )
}
