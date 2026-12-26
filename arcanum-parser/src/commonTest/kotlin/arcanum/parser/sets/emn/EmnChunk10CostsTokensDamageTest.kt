package arcanum.parser.sets.emn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Eldritch Moon chunk 10: casting as though with flash, cost changes, countering, creature tokens and damage. */
class EmnChunk10CostsTokensDamageTest {
    private val spirit = creatureToken("Spirit", listOf(Color.White), 1, 1, listOf(Keyword.Flying))
    private fun attachesIt(toTarget: String) = doing(Effect.Attach(Objects.EventObject(EventRole.After), toObjects(target(toTarget))))
    /** Two tokens "that are tapped and attacking" (CR 508.4). */
    private fun createTwoAttacking(token: TokenSpec) =
        doing(Effect.CreateToken(token, n(2), Players.You, tapped = true, attacking = AttackTarget.Chosen))

    // ---- Costs and casting

    // CR 702.8a, 601.3b (as though it had flash); 608.2c: "it" is the Equipment that entered, not this enchantment
    @Test
    fun blessingOfTheArmory() = card(
        name = "Blessing of the Armory",
        cost = "{W}",
        type = "Enchantment",
        text = """
            You may cast Aura and Equipment spells as though they had flash.
            Whenever an Equipment you control enters, you may attach it to target creature you control.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.CastAsThoughFlash(and(or(sub("Aura"), equipment), spellFilter))),
        triggered(
            enters(and(equipment, you)),
            Step.May(listOf(attachesIt("creature")), Players.You),
            targets = listOf(slot("creature", creatureYouControl)),
        ),
    )

    // CR 608.2c: the same "it" without "you may", with "another" (an Equipment's own ability) and with another target
    @Test
    fun forgedLongspear() = card(
        name = "Forged Longspear",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Whenever another Equipment you control enters, attach it to target Human you control.
            Equip {3}
        """,
    ) parsesTo abilities(
        triggered(enters(and(another, equipment, you)), attachesIt("Human"), targets = listOf(slot("Human", and(sub("Human"), you)))),
        equip("{3}"),
    )

    // CR 601.2f, 205.2a: one card with two types counts for both; 724.1, 500.7: the controlled turn, then an extra one
    @Test
    fun ulgorothTheForetoldRuin() = card(
        name = "Ulgoroth, the Foretold Ruin",
        cost = "{13}",
        type = "Legendary Creature — Eldrazi",
        pt = "13/13",
        text = """
            This spell costs {1} less to cast for each card type among cards in your graveyard.
            When you cast this spell, you gain control of target opponent during that player's next turn. After that turn, that player takes an extra turn.
            Flying, trample, protection from instants
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{1}")!!,
            Value.CountDistinct(Objects.Each(inYourGraveyard(cardFilter)), SharedQuality.CardType)))),
        triggered(
            youCast(ObjectFilter.Is(Objects.Self)),
            doing(Effect.ControlNextTurn(Players.Target("opponent"), Players.You, thenExtraTurn = true)),
            targets = listOf(targetOpponent),
        ),
        Keyword.Flying,
        Keyword.Trample,
        Keyword.Protection(instant),
    )

    // CR 601.2f: an increase, for your own spells only
    @Test
    fun wraithStuffedScarecrow() = card(
        name = "Wraith-Stuffed Scarecrow",
        cost = "{4}",
        type = "Artifact Creature — Scarecrow",
        pt = "4/4",
        text = "Creature spells you cast cost {1} more to cast.",
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(creature, spellFilter, you), CostChange.More(ManaCost.parse("{1}")!!, n(1)))),
    )

    // CR 115.9b: "that targets a permanent you control", at least one of its targets
    @Test
    fun wardensRebuff() = card(
        name = "Warden's Rebuff",
        cost = "{U}",
        type = "Instant",
        text = "Counter target spell that targets a permanent you control.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Counter(target("spell"))),
            targets = listOf(slot("spell", and(spellFilter, ObjectFilter.Targets(objects = Objects.Each(and(permanentFilter, you)))))),
        ),
    )

    // ---- Tokens

    // CR 602.1a: three costs; 302.6: tapping untapped Zombies isn't the {T} symbol
    @Test
    fun vaultcracker() = card(
        name = "Vaultcracker",
        cost = "{B}",
        type = "Creature — Zombie",
        pt = "1/1",
        text = """
            {1}{B}, {T}, Discard a card: Create a 2/2 black Zombie creature token.
            Tap three untapped Zombies you control: You draw a card and lose 1 life.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}{B}"), tap, discardACard), create(creatureToken("Zombie", listOf(Color.Black), 2, 2))),
        activated(cost(CostPart.TapObjects(CostObjects.Choose(sub("Zombie"), count = n(3)))), draw(1), loseLife(1)),
    )

    // CR 111.3, 105.2c: a colorless token
    @Test
    fun illuminedRaver() = card(
        name = "Illumined Raver",
        cost = "{3}{U}",
        type = "Creature — Human",
        pt = "0/2",
        text = "When this creature enters, create a 3/2 colorless Eldrazi Horror creature token.",
    ) parsesTo abilities(
        triggered(entersSelf, create(eldraziHorror)),
    )

    // CR 508.4 (tokens put onto the battlefield attacking), 713.1 (a meld card and the permanent it melds into)
    @Test
    fun dunmereGarrison() = cardFaces(
        Layout.Meld("Dunmere Battlements"),
        card(
            name = "Dunmere Garrison",
            cost = "{2}{R}",
            type = "Creature — Human Soldier",
            pt = "2/3",
            text = """
                Whenever this creature attacks, create two 1/1 red Human creature tokens that are tapped and attacking.
                (Melds with Dunmere Battlements.)
            """,
        ) to abilities(
            triggered(attacksSelf, createTwoAttacking(creatureToken("Human", listOf(Color.Red), 1, 1))),
        ),
        card(
            name = "Dunmere, the Crawling Borough",
            cost = null,
            type = "Legendary Creature — Eldrazi Ooze",
            pt = "7/4",
            text = """
                Trample, haste
                Whenever Dunmere attacks, create two 3/2 colorless Eldrazi Horror creature tokens that are tapped and attacking.
            """,
        ) to abilities(
            Keyword.Trample,
            Keyword.Haste,
            triggered(attacksSelf, createTwoAttacking(eldraziHorror)),
        ),
    )

    // CR 113.6m: moving its own card from the graveyard, the second ability functions there; 701.9a (discard two as a cost)
    @Test
    fun restlessCadaver() = card(
        name = "Restless Cadaver",
        cost = "{3}{B}",
        type = "Creature — Zombie",
        pt = "2/2",
        text = """
            When this creature enters, create a 1/1 white Spirit creature token with flying.
            {1}{B}, Discard two cards: Return this card from your graveyard to the battlefield tapped.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(spirit)),
        activated(
            cost(mana("{1}{B}"), CostPart.Discard(CostObjects.Choose(cardFilter, count = n(2)))),
            move(Objects.Self, Zone.Battlefield, tapped = true, postBind = "returned"),
        ),
    )

    // CR 608.2c
    @Test
    fun phantomReserves() = card(
        name = "Phantom Reserves",
        cost = "{3}{W}",
        type = "Sorcery",
        text = "Create two 1/1 white Spirit creature tokens with flying. You gain 2 life.",
    ) parsesTo abilities(
        spell(create(spirit, n(2)), gainLife(2)),
    )

    // CR 111.3, 602.1a
    @Test
    fun dunmereStandardBearer() = card(
        name = "Dunmere Standard Bearer",
        cost = "{W}",
        type = "Creature — Human Soldier",
        pt = "1/1",
        text = "{1}{W}, {T}, Discard a card: Create a 1/1 white Human Soldier creature token.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{W}"), tap, discardACard), create(creatureToken("Human Soldier", listOf(Color.White), 1, 1))),
    )

    // ---- Damage

    // CR 201.2, 608.2h: the cards of that name are counted as it resolves
    @Test
    fun voltaicBarrage() = card(
        name = "Voltaic Barrage",
        cost = "{R}",
        type = "Instant",
        text = "Voltaic Barrage deals X damage to target creature, where X is 2 plus the number of cards named Voltaic Barrage in your graveyard.",
    ) parsesTo abilities(
        spell(
            damage(Value.Sum(listOf(n(2), count(inYourGraveyard(ObjectFilter.Named("Voltaic Barrage"))))), toObjects(target("creature"))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 111.3, 113.1a: "It has …" defines the token's own ability
    @Test
    fun kindleTrouble() = card(
        name = "Kindle Trouble",
        cost = "{2}{R}",
        type = "Sorcery",
        text = "Kindle Trouble deals 1 damage to any target. Create a 1/1 red Devil creature token. It has \"When this token dies, it deals 1 damage to any target.\"",
    ) parsesTo abilities(
        spell(
            damage(1, toAny),
            create(creatureToken("Devil", listOf(Color.Red), 1, 1, listOf(triggered(diesSelf, damage(1, toAny), targets = listOf(anyTarget))))),
            targets = listOf(anyTarget),
        ),
    )

    // CR 601.2d: divided as the spell is cast, among any number of targets
    @Test
    fun creepingWildfire() = card(
        name = "Creeping Wildfire",
        cost = "{6}{R}",
        type = "Instant",
        text = "Creeping Wildfire deals 6 damage divided as you choose among any number of target creatures.",
    ) parsesTo abilities(
        spell(
            damage(Value.DividedShare, toObjects(target("creatures"))),
            targets = listOf(slot("creatures", creature, min = 0, max = null).copy(divided = n(6))),
        ),
    )

    // CR 115.1a (an opponent or a planeswalker), 608.2h (Vampires counted as it resolves)
    @Test
    fun crimsonBanquet() = card(
        name = "Crimson Banquet",
        cost = "{2}{R}",
        type = "Sorcery",
        text = """
            Crimson Banquet deals damage to target opponent or planeswalker equal to the number of Vampires you control.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(
            damage(count(and(sub("Vampire"), you)), Recipients(target = "opponent or planeswalker")),
            draw(1),
            targets = listOf(TargetSlot("opponent or planeswalker", TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Opponent),
                min = n(1), max = n(1))),
        ),
    )

    // CR 603.2, 701.26b
    @Test
    fun furnaceAlchemist() = card(
        name = "Furnace Alchemist",
        cost = "{1}{R}",
        type = "Creature — Human Shaman",
        pt = "0/3",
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

    // CR 603.2, 603.3d
    @Test
    fun spinnerOfSparks() = card(
        name = "Spinner of Sparks",
        cost = "{2}{R}",
        type = "Creature — Human Shaman",
        pt = "1/4",
        text = """
            Reach (This creature can block creatures with flying.)
            Whenever you cast an instant or sorcery spell, this creature deals 1 damage to target creature an opponent controls.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        triggered(youCast(or(instant, sorcery)), damage(1, toObjects(target("creature"))), targets = listOf(slot("creature", creatureOpponentControls))),
    )
}
