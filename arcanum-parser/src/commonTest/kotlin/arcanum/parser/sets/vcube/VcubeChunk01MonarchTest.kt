package arcanum.parser.sets.vcube

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** VCUBE chunk 01: the monarch and other player states. Invented names, the cards' exact oracle text. */
class VcubeChunk01MonarchTest {
    private val monarch = PlayerFilter.Has(Designation.Monarch)
    private val becomeMonarch = doing(Effect.GiveDesignation(Players.You, Designation.Monarch))
    private val experience = CounterKind.Named("experience")

    // CR 726.1, 610.3: until an opponent becomes the monarch, not until this creature leaves
    @Test
    fun oublietteSteward() = card(
        name = "Oubliette Steward",
        cost = "{2}{W}{W}",
        type = "Creature — Human Soldier",
        pt = "2/2",
        text = """
            When this creature enters, you become the monarch.
            When this creature enters, exile target creature an opponent controls until an opponent becomes the monarch.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, becomeMonarch),
        triggered(entersSelf,
            doing(Effect.Move(target("creature"), Destination(Zone.Exile), untilEvent = EventPattern.BecomesMonarch(PlayerFilter.Opponent))),
            targets = listOf(slot("creature", and(creature, opponents)))),
    )

    // CR 603.4: "if you're the monarch"; the token as its reminder text defines it
    @Test
    fun marzipDuchessOfSugar() = card(
        name = "Marzip, Duchess of Sugar",
        cost = "{6}",
        type = "Legendary Artifact Creature — Food Noble",
        pt = "6/4",
        text = """
            When Marzip enters, you become the monarch.
            {2}, {T}, Sacrifice Marzip: You gain 6 life.
            At the beginning of each upkeep, if you're the monarch, create a Crumbrute token. (It's a {1} 1/1 Food Golem artifact creature with haste, "{1}: This token can't be blocked this turn except by creatures with haste," and "{2}, {T}, Sacrifice this token: You gain 3 life.")
        """,
    ) parsesTo abilities(
        triggered(entersSelf, becomeMonarch),
        activated(cost(mana("{2}"), tap, sacrificeSelf), gainLife(6)),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Any),
            doing(Effect.CreateToken(TokenSpec.Defined(FaceDefinition(
                name = "Crumbrute",
                manaCost = ManaCost.parse("{1}"),
                types = listOf(CardType.Artifact, CardType.Creature),
                subtypes = listOf(Subtype("Food"), Subtype("Golem")),
                power = PrintedNumber.Fixed(1),
                toughness = PrintedNumber.Fixed(1),
                abilities = listOf(
                    Keyword.Haste,
                    activated(cost(mana("{1}")), untilEndOfTurn(Objects.Self,
                        Mechanic.CanBeBlockedOnlyBy(ObjectFilter.HasKeyword(Keyword.Haste)))),
                    activated(cost(mana("{2}"), tap, sacrificeSelf), gainLife(3)),
                ),
            )), n(1), Players.You, bind = "created")),
            interveningIf = Condition.PlayerMatches(Players.You, monarch)),
    )

    // CR 603.7b-c: a delayed trigger about the creature targeted, each time it attacks the monarch this turn
    @Test
    fun adannaSpearOfTheCrown() = card(
        name = "Adanna, Spear of the Crown",
        cost = "{2}{G}{W}",
        type = "Legendary Creature — Human Warrior",
        pt = "3/3",
        text = """
            When Adanna enters, you become the monarch.
            At the beginning of combat on your turn, put a +1/+1 counter on target creature. Whenever that creature attacks the monarch this turn, it gains double strike and trample until end of turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, becomeMonarch),
        triggered(beginningOfCombatOnYourTurn,
            counters(target("creature")),
            doing(Effect.CreateDelayedTrigger(
                on(EventPattern.Attack(ObjectFilter.Is(target("creature")), target = RecipientFilter(players = monarch))),
                Instructions(steps = listOf(gains(Objects.EventObject(EventRole.Object), Keyword.DoubleStrike, Keyword.Trample))),
                duration = Duration.EndOfTurn, repeats = true)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 603.7b, 603.2c
    @Test
    fun rideForTheBanner() = card(
        name = "Ride for the Banner!",
        cost = "{X}{R}{W}",
        type = "Sorcery",
        text = """
            Create X 2/2 red Human Knight creature tokens with trample and haste.
            Whenever one or more creatures you control deal combat damage to one or more players this turn, you become the monarch.
        """,
    ) parsesTo abilities(
        spell(create(creatureToken("Human Knight", listOf(Color.Red), 2, 2, listOf(Keyword.Trample, Keyword.Haste)), Value.Announced("X")), doing(Effect.CreateDelayedTrigger(
            Trigger.On(EventPattern.Damage(and(creature, you), RecipientFilter(players = PlayerFilter.Any), combat = true), oneOrMore = true),
            Instructions(steps = listOf(becomeMonarch)), duration = Duration.EndOfTurn, repeats = true)), announced = listOf("X")),
    )

    // CR 122.1, 508.4
    @Test
    fun solvarraEmberOfDawn() = card(
        name = "Solvarra, Ember of Dawn",
        cost = "{3}{R}{W}",
        type = "Legendary Creature — Phoenix",
        pt = "3/3",
        text = """
            Flying, lifelink, haste
            Whenever Solvarra attacks, you get an experience counter. Then create a 2/2 red Rebel creature token that's tapped and attacking for each experience counter you have.
            {2}{R}{W}, Tap an untapped Rebel you control: Return this card from your graveyard to the battlefield tapped.
        """,
    ) parsesTo abilities(
        Keyword.Flying, Keyword.Lifelink, Keyword.Haste,
        triggered(attacksSelf,
            doing(Effect.GivePlayerCounters(Players.You, experience, n(1))),
            doing(Effect.CreateToken(creatureToken("Rebel", listOf(Color.Red), 2, 2), Value.PlayerCounters(Players.You, experience), Players.You,
                tapped = true, attacking = AttackTarget.Chosen))),
        activated(cost(mana("{2}{R}{W}"), CostPart.TapObjects(CostObjects.Choose(sub("Rebel"), count = n(1)))),
            move(Objects.Self, Zone.Battlefield, tapped = true, postBind = "returned")),
    )

    // CR 509.3g, 506.2: attackers of you, not of your planeswalkers; the attacking player draws and takes it
    @Test
    fun enviedDiadem() = card(
        name = "Envied Diadem",
        cost = "{6}",
        type = "Artifact",
        text = """
            When this artifact enters, draw three cards.
            {T}: Add three mana of any one color.
            Whenever one or more creatures an opponent controls attack you and aren't blocked, that player draws three cards and gains control of this artifact. Untap it.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, draw(3)),
        activated(cost(tap), add(arcanum.parser.cube.anyOneColor(3))),
        triggered(Trigger.On(EventPattern.AttacksUnblocked(and(creature, opponents), target = RecipientFilter(players = PlayerFilter.You)), oneOrMore = true),
            draw(3, Players.Active),
            doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.Active)), Affected.Objects(Objects.Self), Duration.Indefinitely)),
            untapIt(Objects.Self)),
    )

    // CR 603.12, 508.5
    @Test
    fun openhandedLooter() = card(
        name = "Openhanded Looter",
        cost = "{1}{R}",
        type = "Creature — Human Rogue",
        pt = "2/2",
        text = """
            Menace
            At the beginning of your upkeep, you may create a Treasure token. When you do, target opponent creates a tapped Treasure token.
            Whenever this creature attacks, it deals damage to defending player equal to the number of artifacts they control.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(yourUpkeep,
            Step.May(listOf(create(treasure, bind = "done this way"), ifThen(Condition.NonEmpty("done this way"), reflexive(
                doing(Effect.CreateToken(treasure, n(1), Players.Target("opponent"), tapped = true)), targets = listOf(targetOpponent)))), Players.You)),
        triggered(attacksSelf,
            damage(count(and(artifact, defendingOf(Objects.Self))), Recipients(players = Players.DefendingPlayerOf(Objects.Self)))),
    )

    // CR 702.124k: choose a Background matters only in Commander
    @Test
    fun rukkBoneBrightZealot() = card(
        name = "Rukk, Bone-Bright Zealot",
        cost = "{2}{R}",
        type = "Legendary Creature — Goblin Shaman",
        pt = "2/2",
        text = """
            Whenever you attack, you may sacrifice another creature or an artifact. If you do, create a 4/1 black Skeleton creature token with menace that's tapped and attacking. (It can't be blocked except by two or more creatures.)
            Choose a Background (You can have a Background as a second commander.)
        """,
    ) parsesTo abilities(
        triggered(youAttack,
            Step.Pay(cost(sacrificeA(or(and(another, creature), artifact))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), doing(Effect.CreateToken(creatureToken("Skeleton", listOf(Color.Black), 4, 1, listOf(Keyword.Menace)), n(1), Players.You,
                tapped = true, attacking = AttackTarget.Chosen)))),
        Keyword.ChooseABackground,
    )

    // CR 107.3f: X is how many Myr are tapped as it resolves
    @Test
    fun myrSiegeglobe() {
        val x = Value.Count(Objects.Bound("tapped"))
        val attacker = Objects.EventObject(EventRole.Object)
        card(
            name = "Myr Siegeglobe",
            cost = "{7}",
            type = "Artifact Creature — Myr Construct",
            pt = "4/7",
            text = """
                When this creature enters, create four 1/1 colorless Myr artifact creature tokens.
                Whenever this creature attacks, you may tap X untapped Myr you control. If you do, this creature gets +X/+0 until end of turn and deals X damage to the player or planeswalker it's attacking.
            """,
        ) parsesTo abilities(
            triggered(entersSelf, create(creatureToken("Myr", emptyList(), 1, 1, types = listOf(CardType.Artifact, CardType.Creature)), n(4))),
            triggered(attacksSelf,
                Step.Choose(Choice.Objects(and(not(tapped), sub("Myr"), you), n(0), null), bind = "tapped", chooser = Players.You),
                tapIt(Objects.Bound("tapped")),
                ifThen(Condition.NonEmpty("tapped"),
                    untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(x, n(0))),
                    damage(x, Recipients(players = Players.AttackedBy(attacker), objects = Objects.Where(Objects.AttackedBy(attacker), planeswalker))))),
        )
    }

    // CR 702.156a
    @Test
    fun brawnyHare() = card(
        name = "Brawny Hare",
        cost = "{X}{1}{W}",
        type = "Creature — Rabbit Warrior",
        pt = "1/2",
        text = """
            Ravenous (This creature enters with X +1/+1 counters on it. If X is 5 or more, draw a card when it enters.)
            Whenever this creature attacks, create a number of 1/1 white Rabbit creature tokens equal to this creature's power.
        """,
    ) parsesTo abilities(
        Keyword.Ravenous,
        triggered(attacksSelf, create(creatureToken("Rabbit", listOf(Color.White), 1, 1), power(Objects.Self))),
    )

    // CR 508.1d: that player, not a planeswalker of theirs; "for each card type" is fixed as it resolves (CR 608.2h)
    @Test
    fun bruinAbomination() {
        val types = Value.CountDistinct(Objects.Each(inYourGraveyard(cardFilter)), SharedQuality.CardType)
        card(
            name = "Bruin Abomination",
            cost = "{2}{G}",
            type = "Creature — Bear Mutant",
            pt = "3/3",
            text = """
                Trample
                At the beginning of combat on your turn, mill a card and choose an opponent at random. This creature attacks that player this combat if able. Until end of turn, this creature gains indestructible and gets +1/+1 for each card type among cards in your graveyard.
            """,
        ) parsesTo abilities(
            Keyword.Trample,
            triggered(beginningOfCombatOnYourTurn,
                mill(1),
                Step.Choose(Choice.Player(PlayerFilter.Opponent), bind = "random opponent", chooser = Players.You, atRandom = true),
                doing(Effect.ApplyMechanics(listOf(Mechanic.MustAttack(Recipients(players = Players.Bound("random opponent")))),
                    Affected.Objects(Objects.Self), Duration.EndOfCombat)),
                untilEndOfTurn(Objects.Self, has(Keyword.Indestructible), Mechanic.ModifyPowerToughness(types, types))),
        )
    }

    // CR 611.2c, 406.3
    @Test
    fun showstopperVela() = card(
        name = "Showstopper Vela",
        cost = "{3}{R}",
        type = "Legendary Creature — Human Warlock",
        pt = "3/3",
        text = """
            Haste
            When Showstopper Vela enters, creatures target player controls can't block this turn.
            At the beginning of your upkeep, exile the top card of your library face down. You may look at and play that card this turn.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(entersSelf,
            untilEndOfTurn(Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player"))))), Mechanic.CantBlock(ObjectFilter.Any)),
            targets = listOf(targetPlayer)),
        triggered(yourUpkeep,
            doing(Effect.Move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Destination(Zone.Exile, faceDown = true), postBind = "exiled")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayLookAt(Objects.Bound("exiled"))), Affected.Players(Players.You), Duration.Indefinitely)),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)), Affected.Objects(Objects.Bound("exiled")),
                Duration.EndOfTurn))),
    )
}
