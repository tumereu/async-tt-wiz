package arcanum.parser.sets.eld

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ELD chunk 05a: combat damage of your creatures that can't be prevented, tokens for each opponent, damage to a targeting spell's controller,
 * conditions on the defending player's hand, a card exiled from the defending player's library you may cast in a turn you attacked with a Rogue,
 * destroying the targets that are Walls, and creatures entering or dying that don't cause abilities to trigger. */
class EldChunk05aEffectsTest {
    private val opponentCount = Value.CountPlayers(Players.Each(PlayerFilter.Opponent))
    private val defendingPlayer = Players.DefendingPlayerOf(Objects.Self)

    // CR 702.20 (vigilance), 702.2 (deathtouch), 702.10 (haste), 509.1b (can't be blocked by), 615.12 (combat damage your creatures would deal
    // can't be prevented; the others' can), 603.2, 120.3: "that much" is the combat damage dealt, "that player controls" the opponent dealt it
    @Test
    fun hollowmereHound() = card(
        name = "Hollowmere Hound",
        cost = "{2}{G}{G}",
        type = "Legendary Creature — Beast",
        pt = "4/4",
        text = """
            Vigilance, deathtouch, haste
            Hollowmere Hound can't be blocked by creatures with power 2 or less.
            Combat damage that would be dealt by creatures you control can't be prevented.
            Whenever Hollowmere Hound deals combat damage to an opponent, it deals that much damage to target planeswalker that player controls.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        Keyword.Deathtouch,
        Keyword.Haste,
        static(Mechanic.CantBeBlockedBy(and(creature, power(Comparison.AtMost, 2)))),
        static(Mechanic.DamageCantBePrevented(EventPattern.Damage(creatureYouControl,
            RecipientFilter(objects = ObjectFilter.Any, players = PlayerFilter.Any), combat = true))),
        triggered(on(EventPattern.Damage(isSelf, RecipientFilter(players = PlayerFilter.Opponent), combat = true)),
            damage(Value.EventAmount, toObjects(target("planeswalker"))),
            targets = listOf(slot("planeswalker", and(ObjectFilter.Type(CardType.Planeswalker),
                ObjectFilter.ControlledBy(PlayerFilter.Is(Players.EventPlayer)))))),
    )

    // CR 111.1, 102.3: one Rat for each opponent of yours; 701.21a (sacrifice a creature as a cost), 613.4c
    @Test
    fun gnawingHexwife() = card(
        name = "Gnawing Hexwife",
        cost = "{3}{B}",
        type = "Creature — Human Warlock",
        pt = "2/2",
        text = """
            When this creature enters, create a number of 1/1 black Rat creature tokens equal to the number of opponents you have.
            {1}{B}, Sacrifice a creature: Target creature gets -2/-2 until end of turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Rat", listOf(Color.Black), 1, 1), count = opponentCount)),
        activated(cost(mana("{1}{B}"), sacrificeA(creature)), pump(target("creature"), -2, -2), targets = listOf(slot("creature", creature))),
    )

    // CR 604.3 (characteristic-defining), 508.1m (attack trigger), 111.1, 102.3: one Knight for each opponent of yours
    @Test
    fun argentwingCompany() = card(
        name = "Argentwing Company",
        cost = "{5}{W}",
        type = "Creature — Human Knight",
        pt = "*/*",
        text = """
            Flying, vigilance
            Argentwing Company's power and toughness are each equal to the number of creatures you control.
            Whenever this creature attacks, create a number of 2/2 white Knight creature tokens with vigilance equal to the number of opponents you have.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Vigilance,
        static(Mechanic.SetPowerToughness(count(creatureYouControl), count(creatureYouControl)), characteristicDefining = true),
        triggered(attacksSelf, create(creatureToken("Knight", listOf(Color.White), 2, 2, abilities = listOf(Keyword.Vigilance)), count = opponentCount)),
    )

    // CR 115.10 (a spell targets it), 603.2: the damage goes to the controller of the spell that targeted it; 715.3 (Adventure), 615.12 (damage
    // can't be prevented this turn)
    @Test
    fun cragbreakerOgre() = cardFaces(Layout.Adventure,
        card(name = "Cragbreaker Ogre", cost = "{2}{R}", type = "Creature — Giant", pt = "4/3",
            text = "Whenever this creature becomes the target of a spell, this creature deals 2 damage to that spell's controller.",
        ) to abilities(
            triggered(on(EventPattern.BecomesTarget(isSelf, by = spellFilter)),
                damage(2, Recipients(players = Players.ControllerOf(Objects.EventObject(EventRole.Source))))),
        ),
        card(name = "Pebble Crush", cost = "{1}{R}", type = "Instant — Adventure",
            text = "Damage can't be prevented this turn. Pebble Crush deals 2 damage to any target.",
        ) to abilities(
            spell(
                doing(Effect.ApplyMechanics(listOf(Mechanic.DamageCantBePrevented(EventPattern.Damage(ObjectFilter.Any, RecipientFilter()))), null,
                    Duration.EndOfTurn)),
                damage(2, toAny),
                targets = listOf(anyTarget)),
        ),
    )

    // CR 603.4 (intervening if), 508.5 (defending player: the player this creature attacks), 702.9 (flying); 715.3, 701.9a (discard)
    @Test
    fun duskReaver() = cardFaces(Layout.Adventure,
        card(name = "Dusk Reaver", cost = "{5}{B}{B}", type = "Creature — Specter", pt = "4/5",
            text = "Whenever this creature attacks, if defending player has two or fewer cards in hand, it gains flying until end of turn.",
        ) to abilities(
            triggered(attacksSelf, gains(Objects.Self, Keyword.Flying),
                interveningIf = Condition.Compare(Value.HandSize(defendingPlayer), Comparison.AtMost, n(2))),
        ),
        card(name = "Reap Dread", cost = "{3}{B}", type = "Sorcery — Adventure",
            text = "Target opponent discards two cards. (Then exile this card. You may cast the creature later from exile.)",
        ) to abilities(spell(discard(2, Players.Target("opponent")), targets = listOf(targetOpponent))),
    )

    // CR 603.4, 508.5: only if the player this creature attacks has more cards in hand than you; "their library" is that player's. The card may be
    // cast, with mana spent as though it were mana of any color (CR 609.4b), only during turns you declared a Rogue as an attacker (CR 508.1a), as
    // long as it stays in exile (CR 400.7)
    @Test
    fun purseCutter() = card(
        name = "Purse Cutter",
        cost = "{1}{R}",
        type = "Creature — Human Archer Rogue",
        pt = "2/2",
        text = """
            Reach, haste
            Whenever this creature attacks, if defending player has more cards in hand than you, exile the top card of their library. During any turn you attacked with a Rogue, you may cast that card and you may spend mana as though it were mana of any color to cast that spell.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        Keyword.Haste,
        triggered(attacksSelf,
            move(Objects.LibraryCards(defendingPlayer, n(1), fromTop = true), Zone.Exile, postBind = "exiled"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, holder = PlayerFilter.You,
                condition = Condition.HappenedThisTurn(EventPattern.Attack(and(sub("Rogue"), you)), atLeast = 1, measure = Measure.Events),
                manaAsAnyColorOnly = true)), Affected.Objects(Objects.Bound("exiled")), Duration.Indefinitely)),
            interveningIf = Condition.Compare(Value.HandSize(defendingPlayer), Comparison.Greater, Value.HandSize(Players.You))),
    )

    // CR 509.1b (can't block), 115.1 (up to three targets), 701.8a: of those targets, only the Walls are destroyed (CR 608.2b)
    @Test
    fun toppleTheCottage() = card(
        name = "Topple the Cottage",
        cost = "{2}{R}",
        type = "Sorcery",
        text = "Up to three target creatures can't block this turn. Destroy any of them that are Walls.",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("creatures"), Mechanic.CantBlock(ObjectFilter.Any)),
            destroy(Objects.Where(target("creatures"), sub("Wall"))),
            targets = listOf(slot("creatures", creature, min = 0, max = 3))),
    )

    // CR 603.2, 700.4 (dies): neither a creature entering nor a creature dying triggers abilities; 702.9, 702.15
    @Test
    fun stillwingSprite() = card(
        name = "Stillwing Sprite",
        cost = "{1}{W}",
        type = "Creature — Faerie",
        pt = "1/2",
        text = """
            Flying, lifelink
            Creatures entering or dying don't cause abilities to trigger.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Lifelink,
        static(
            Mechanic.EventDoesntTrigger(EventPattern.ZoneChange(creature, to = Zone.Battlefield), null),
            Mechanic.EventDoesntTrigger(EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard), null)),
    )
}
