package arcanum.parser.sets.afr

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AFR chunk 15: ward, can't be countered, tokens, destroy, doesn't untap, draw and abilities gained. Invented names, real oracle text. */
class AfrChunk15WardAndTokensTest {
    private val creatureDied = Condition.HappenedThisTurn(
        EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard), atLeast = 1, measure = Measure.Events)
    private fun ward(cost: String) = Keyword.Ward(manaCost(cost))

    // CR 702.21a (ward), 601.2f (cost reduction), 700.4 (died)
    @Test
    fun gorgingWorm() = card(
        name = "Gorging Worm",
        cost = "{5}{G}{G}",
        type = "Creature — Worm",
        pt = "8/7",
        text = """
            This spell costs {2} less to cast if a creature died this turn.
            Ward {2} (Whenever this creature becomes the target of a spell or ability an opponent controls, counter it unless that player pays {2}.)
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{2}")!!, n(1))), condition = creatureDied),
        ward("{2}"),
    )

    // CR 702.21a (ward with a discard cost), 510.2, 122.1 (that many counters)
    @Test
    fun eastmoorDespot() = card(
        name = "Eastmoor Despot",
        cost = "{3}{B}{B}",
        type = "Creature — Vampire",
        pt = "4/4",
        text = """
            Flying
            Ward—Discard a card. (Whenever this creature becomes the target of a spell or ability an opponent controls, counter it unless that player discards a card.)
            Whenever this creature deals combat damage to a player, put that many +1/+1 counters on it.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Ward(cost(discardACard)),
        triggered(combatDamageToAPlayer, counters(Objects.Self, Value.EventAmount)),
    )

    // CR 101.2 (can't be countered), 601.2d (divided damage)
    @Test
    fun arcaneDart() = card(
        name = "Arcane Dart",
        cost = "{1}{R}{R}",
        type = "Sorcery",
        text = """
            This spell can't be countered.
            Arcane Dart deals 3 damage divided as you choose among one, two, or three targets.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        spell(damage(Value.DividedShare, toAny), targets = listOf(TargetSlot("any", anyTarget.what, min = n(1), max = n(3), divided = n(3)))),
    )

    // CR 510.2 (combat damage to a player), 111.1 (token)
    @Test
    fun webbedStalker() = card(
        name = "Webbed Stalker",
        cost = "{4}{B}",
        type = "Creature — Elf Spider",
        pt = "4/3",
        text = """
            Reach
            Whenever this creature deals combat damage to a player, create a 2/1 black Spider creature token with reach and menace.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        triggered(combatDamageToAPlayer, create(creatureToken("Spider", listOf(Color.Black), 2, 1, abilities = listOf(Keyword.Reach, Keyword.Menace)))),
    )

    // CR 111.1 (token)
    @Test
    fun grovewatchRanger() = card(
        name = "Grovewatch Ranger",
        cost = "{4}{G}",
        type = "Creature — Human Elf Ranger",
        pt = "4/1",
        text = """
            Reach
            When this creature enters, create a 2/2 green Wolf creature token.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        triggered(entersSelf, create(creatureToken("Wolf", listOf(Color.Green), 2, 2))),
    )

    // CR 717.2 (Class levels), 508.3d (whenever you attack), 401.5 (look at the top card), 601.3 (cast from the library)
    @Test
    fun wardenClass() = card(
        name = "Warden Class",
        cost = "{1}{G}",
        type = "Enchantment — Class",
        text = """
            (Gain the next level as a sorcery to add its ability.)
            When this Class enters, create a 2/2 green Wolf creature token.
            {1}{G}: Level 2
            Whenever you attack, put a +1/+1 counter on target attacking creature.
            {3}{G}: Level 3
            You may look at the top card of your library any time.
            You may cast creature spells from the top of your library.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Wolf", listOf(Color.Green), 2, 2))),
        classLevel("{1}{G}", 2, triggered(youAttack, counters(target("creature")), targets = listOf(slot("creature", and(attacking, creature))))),
        classLevel("{3}{G}", 3,
            playerStatic(Mechanic.MayLookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true))),
            static(Mechanic.MayPlay(Zone.Library, PlayKind.Cast, topOnly = true, holder = PlayerFilter.You, resultingSpell = creature),
                affects = Objects.Each(and(inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You)))),
        ),
    )

    // CR 701.8 (destroy), 702.9 (flying)
    @Test
    fun pluckDown() = card(
        name = "Pluck Down",
        cost = "{1}{G}",
        type = "Instant",
        text = "Destroy target creature with flying.",
    ) parsesTo abilities(
        spell(destroy(target("creature")), targets = listOf(slot("creature", and(creature, kw(Keyword.Flying.kind))))),
    )

    // CR 701.8 (destroy), 205.3 (creature types)
    @Test
    fun wordOfRuin() = card(
        name = "Word of Ruin",
        cost = "{1}{B}",
        type = "Instant",
        text = "Destroy target non-Angel, non-Demon, non-Devil, non-Dragon creature.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")),
            targets = listOf(slot("permanent", and(not(sub("Angel")), not(sub("Demon")), not(sub("Devil")), not(sub("Dragon")), creature)))),
    )

    // CR 502.3 (untap step), 701.26 (untap), 119.1 (gain life)
    @Test
    fun lingeringBrute() = card(
        name = "Lingering Brute",
        cost = "{2}{G}",
        type = "Creature — Horror",
        pt = "4/5",
        text = """
            This creature doesn't untap during your untap step.
            Whenever you gain life, untap this creature.
        """,
    ) parsesTo abilities(
        static(Mechanic.DoesntUntap),
        triggered(on(EventPattern.GainLife(PlayerFilter.You)), untapIt(Objects.Self)),
    )

    // CR 121.1 (draw), 119.3 (lose life), 117.3 (optional payment)
    @Test
    fun eyeOfMordak() = card(
        name = "Eye of Mordak",
        cost = "{2}",
        type = "Legendary Artifact",
        text = """
            When Eye of Mordak enters, you draw a card and you lose 2 life.
            At the beginning of your upkeep, you may pay {2}. If you do, you draw a card and you lose 2 life.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, draw(1), loseLife(2)),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            Step.Pay(manaCost("{2}"), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), draw(1), loseLife(2))),
    )

    // CR 121.1, 120.2 (damage dealt to a creature)
    @Test
    fun driftingJelly() = card(
        name = "Drifting Jelly",
        cost = "{1}{W}",
        type = "Creature — Jellyfish",
        pt = "0/4",
        text = """
            Defender, flying
            Whenever this creature is dealt damage, you and target opponent each draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        Keyword.Flying,
        triggered(on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self)), per = DamageOccurrence.Recipient)),
            Step.Do(Effect.Draw(Players.Each(PlayerFilter.Or(listOf(PlayerFilter.You, PlayerFilter.Is(Players.Target("opponent"))))), n(1))), targets = listOf(targetOpponent)),
    )

    // CR 121.1, 701.17 (put a land onto the battlefield)
    @Test
    fun gretaThistledown() = card(
        name = "Greta Thistledown",
        cost = "{G}{U}",
        type = "Legendary Creature — Halfling Druid",
        pt = "0/4",
        text = "{2}{G}{U}: Draw a card. You may put a land card from your hand onto the battlefield.",
    ) parsesTo abilities(
        activated(cost(mana("{2}{G}{U}")), draw(1),
            Step.Choose(Choice.Objects(ObjectFilter.And(listOf(land, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield)),
    )

    // CR 106.3 (Treasure mana spent), 603.4 (intervening if)
    @Test
    fun paidHexblade() = card(
        name = "Paid Hexblade",
        cost = "{1}{B}",
        type = "Creature — Elf Warlock",
        pt = "2/2",
        text = "When this creature enters, if mana from a Treasure was spent to cast it, you draw a card and you lose 1 life.",
    ) parsesTo abilities(
        triggered(entersSelf, draw(1), loseLife(1),
            interveningIf = Condition.Compare(Value.ManaSpent(of = Objects.EventObject(EventRole.After), source = sub("Treasure")), Comparison.Greater, n(0))),
    )

    // CR 121.1, 202.3 (mana value), 404.1 (graveyard)
    @Test
    fun suddenRevelation() = card(
        name = "Sudden Revelation",
        cost = "{4}{U}{U}",
        type = "Instant",
        text = "Draw a card for each different mana value among nonland cards in your graveyard.",
    ) parsesTo abilities(
        spell(doing(Effect.Draw(Players.You, Value.CountDistinct(Objects.Each(and(nonland, inYourGraveyard())), SharedQuality.Number(NumericProperty.ManaValue))))),
    )

    // CR 702.110 (menace), 301.5 (equipped)
    @Test
    fun armorySergeant() = card(
        name = "Armory Sergeant",
        cost = "{1}{R}",
        type = "Creature — Orc Warrior",
        pt = "2/2",
        text = "As long as this creature is equipped, it has menace. (It can't be blocked except by two or more creatures.)",
    ) parsesTo abilities(
        static(has(Keyword.Menace), condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.Attached(attachments = equipment))),
    )

    // CR 309.7 (completed a dungeon), 702.4 (double strike)
    @Test
    fun murkStalker() = card(
        name = "Murk Stalker",
        cost = "{2}{W}",
        type = "Creature — Dwarf Ranger",
        pt = "2/3",
        text = "As long as you've completed a dungeon, this creature has double strike.",
    ) parsesTo abilities(
        static(has(Keyword.DoubleStrike), condition = completedADungeon),
    )

    // CR 702.21a, 702.10 (haste), 701.12 (fight), 603.4
    @Test
    fun theDevourer() = card(
        name = "The Devourer",
        cost = "{6}{G}{G}{G}",
        type = "Legendary Creature — Dinosaur",
        pt = "10/10",
        text = """
            The Devourer has haste and ward {10} as long as it was cast.
            Whenever The Devourer attacks, it fights target creature defending player controls.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Haste, ward("{10}")), condition = Condition.CastFrom(null, Objects.Self)),
        triggered(attacksSelf, Step.Do(Effect.Fight(Objects.Self, target("creature"))),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.DefendingPlayerOf(Objects.Self))))))),
    )
}
