package arcanum.parser.sets.afr

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * AFR chunk 03: Treasure makers, die rolls that make Treasures, a Treasure-token replacement and counters for Treasure mana. The test cards
 * are invented: new names, the real cards' exact oracle text with the new names.
 */
class AfrChunk03TreasureTest {

    private val found = Objects.Bound("found")
    private val opponentsLose2 = loseLife(2, Players.Each(PlayerFilter.Opponent))
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val treasureMana = Value.ManaSpent(of = Objects.ThisAbility, source = sub("Treasure"))

    // CR 706.3a, b (the roll and its results table are one ability); CR 207.2d (Circle of Death is a flavor word)
    @Test
    fun heraldicDoomcaller() = card(
        name = "Heraldic Doomcaller",
        cost = "{4}{B}",
        type = "Creature — Human Warlock",
        pt = "4/4",
        text = """
            Circle of Death — {5}{B}: Roll a d20.
            1—9 | Each opponent loses 2 life.
            10—19 | Each opponent loses 2 life and you gain 2 life.
            20 | Each opponent loses 2 life and you gain 2 life. Create two Treasure tokens. (They're artifacts with "{T}, Sacrifice this token: Add one mana of any color.")
        """,
    ) parsesTo abilities(
        activated(manaCost("{5}{B}"), roll,
            results(1, 9, opponentsLose2),
            results(10, 19, opponentsLose2, gainLife(2)),
            result(20, opponentsLose2, gainLife(2), createTreasure(n(2))),
            abilityWord = "Circle of Death"),
    )

    // CR 508.1m (attack trigger), 706.3a
    @Test
    fun hoardingHillbrute() = card(
        name = "Hoarding Hillbrute",
        cost = "{3}{R}",
        type = "Creature — Ogre",
        pt = "3/3",
        text = """
            Whenever this creature attacks, roll a d20.
            1—9 | Create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
            10—19 | Create two Treasure tokens.
            20 | Create three Treasure tokens.
        """,
    ) parsesTo abilities(
        triggered(attacksSelf, roll,
            results(1, 9, createTreasure()),
            results(10, 19, createTreasure(n(2))),
            result(20, createTreasure(n(3)))),
    )

    // CR 701.23a (search), 400.7 ("that card" is the card put into the hand), 122.1 (named counters); the mana value read as the ability
    // resolves, from this artifact as it last existed if it left (CR 608.2h)
    @Test
    fun luteOfTheWanderingChoir() = card(
        name = "Lute of the Wandering Choir",
        cost = "{G}",
        type = "Legendary Artifact",
        text = """
            At the beginning of your upkeep, you may put a harmony counter on Lute of the Wandering Choir.
            {3}{G}, {T}: Search your library for a creature card with mana value equal to the number of harmony counters on Lute of the Wandering Choir, reveal it, and put it into your hand. If that card is legendary, create a Treasure token. Then shuffle.
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            Step.May(listOf(counters(Objects.Self, kind = CounterKind.Named("harmony"))), player = Players.You)),
        activated(cost(mana("{3}{G}"), tap),
            search(and(creature, ObjectFilter.ManaValue(Comparison.Equal,
                Value.Of(NumericProperty.Counters(CounterKind.Named("harmony")), Objects.Self, Combine.Single))), reveal = true),
            move(found, Zone.Hand),
            ifThen(Condition.ObjectMatches(found, legendary), createTreasure()),
            shuffle),
    )

    // CR 614.1c (enters with counters), 106.3 (mana from a Treasure, judged by its source), 400.7d (the permanent keeps its spell's
    // mana-spent information)
    @Test
    fun vessraGildedMuralist() = card(
        name = "Vessra, Gilded Muralist",
        cost = "{B}{R}",
        type = "Legendary Creature — Human Elf Bard",
        pt = "1/2",
        text = """
            When Vessra enters, create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
            Other creatures you control enter with an additional +1/+1 counter on them for each mana from a Treasure spent to cast them.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, createTreasure()),
        static(Mechanic.Replacement(EventPattern.ZoneChange(and(another, creature, you), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1,
                Value.ManaSpent(of = Objects.EventObject(EventRole.After), source = sub("Treasure")))))),
    )

    // CR 700.2 (modal trigger), 207.2d (the modes' names are flavor words)
    @Test
    fun cofferSmashingBrute() = card(
        name = "Coffer-Smashing Brute",
        cost = "{2}{R}",
        type = "Creature — Dwarf Barbarian",
        pt = "2/2",
        text = """
            When this creature enters, choose one —
            • Smash the Chest — Destroy target artifact.
            • Pry It Open — Create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
        """,
    ) parsesTo abilities(
        modalEnters(
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
            mode(createTreasure()),
        ),
    )

    // CR 115.1 (the target is chosen as the ability is activated), 706.3a; CR 608.2h: the sacrificed artifact deals the damage as it last existed
    @Test
    fun barbedPitSnare() = card(
        name = "Barbed Pit Snare",
        cost = "{1}",
        type = "Artifact",
        text = """
            Flash
            {5}, {T}, Sacrifice this artifact: Choose target creature, then roll a d20.
            1—9 | This artifact deals 5 damage to that creature.
            10—20 | This artifact deals 5 damage to that creature. Create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        activated(cost(mana("{5}"), tap, sacrificeSelf), roll,
            results(1, 9, damage(5, toObjects(target("creature")))),
            results(10, 20, damage(5, toObjects(target("creature"))), createTreasure()),
            targets = listOf(slot("creature", creature))),
    )

    // CR 706.3a; CR 207.2d (Trapped! is a flavor word); CR 701.23a; CR 608.2c: "Otherwise" after "you may put it onto the battlefield" is
    // every card not put there: one that isn't an artifact card, and a declined artifact card (rulings register, afr fixes)
    @Test
    fun gildedStrongbox() = card(
        name = "Gilded Strongbox",
        cost = "{3}",
        type = "Artifact",
        text = """
            {4}, Sacrifice this artifact: Roll a d20.
            1 | Trapped! — You lose 3 life.
            2—9 | Create five Treasure tokens.
            10—19 | You gain 3 life and draw three cards.
            20 | Search your library for a card. If it's an artifact card, you may put it onto the battlefield. Otherwise, put that card into your hand. Then shuffle.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{4}"), sacrificeSelf), roll,
            result(1, loseLife(3)),
            results(2, 9, createTreasure(n(5))),
            results(10, 19, gainLife(3), draw(3)),
            result(20, search(cardFilter),
                ifThen(Condition.ObjectMatches(found, artifact),
                    Step.Pay(cost = null, steps = listOf(move(found, Zone.Battlefield)), payer = Players.You, mandatory = false, bind = "put"),
                    Step.If(Condition.Not(Condition.Did("put")), then = listOf(move(found, Zone.Hand))),
                    otherwise = listOf(move(found, Zone.Hand))),
                shuffle)),
    )

    // CR 614.1a (a replacement of the creating event), 616.1 (once per event: one more Treasure however many are created)
    @Test
    fun hoardGnawingElemental() = card(
        name = "Hoard-Gnawing Elemental",
        cost = "{2}{R}",
        type = "Creature — Elemental",
        pt = "3/2",
        text = "If you would create one or more Treasure tokens, instead create those tokens plus an additional Treasure token.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.CreateToken(and(sub("Treasure"), ObjectFilter.OwnedBy(PlayerFilter.You))), modify = listOf(Modification.AlsoCreate(treasure, n(1))))),
    )

    // CR 700.2, 207.2d; CR 701.49a (venture)
    @Test
    fun youUncoverAHexedRelic() = card(
        name = "You Uncover a Hexed Relic",
        cost = "{1}{G}",
        type = "Sorcery",
        text = """
            Choose one —
            • Smash It — Destroy target artifact.
            • Lift the Curse — Destroy target enchantment.
            • Steal Its Eyes — Create a Treasure token and venture into the dungeon. (Enter the first room or advance to the next room.)
        """,
    ) parsesTo abilities(
        modal(
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
            mode(destroy(target("enchantment")), targets = listOf(slot("enchantment", enchantment))),
            mode(createTreasure(), venture),
        ),
    )

    // CR 601.2b, h (an additional cost)
    @Test
    fun lethalQuarrel() = card(
        name = "Lethal Quarrel",
        cost = "{1}{B}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, sacrifice an artifact or creature.
            Draw two cards and create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(or(artifact, creature))))),
        spell(draw(2), createTreasure()),
    )

    // CR 119.4 (paying life), 602.2b and 106.3 (mana from a Treasure spent to activate this ability)
    @Test
    fun oathbrokenKnight() = card(
        name = "Oathbroken Knight",
        cost = "{B}",
        type = "Creature — Human Knight",
        pt = "1/1",
        text = """
            Menace
            {1}{B}, {T}, Pay 1 life: Create a Treasure token.
            {2}{B}: Target creature gets +2/+0 until end of turn. If mana from a Treasure was spent to activate this ability, that creature also gains deathtouch until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        activated(cost(mana("{1}{B}"), tap, CostPart.PayLife(n(1))), createTreasure()),
        activated(manaCost("{2}{B}"),
            pump(target("creature"), 2, 0),
            ifThen(Condition.Compare(treasureMana, Comparison.Greater, n(0)), gains(target("creature"), Keyword.Deathtouch)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 701.8a (destroy), 111.1 (create a token)
    @Test
    fun bleakReward() = card(
        name = "Bleak Reward",
        cost = "{2}{B}{B}",
        type = "Sorcery",
        text = "Destroy target creature or planeswalker. Create a Treasure token. (It's an artifact with \"{T}, Sacrifice this token: Add one mana of any color.\")",
    ) parsesTo abilities(
        spell(destroy(target("permanent")), createTreasure(), targets = listOf(slot("permanent", or(creature, planeswalker)))),
    )

    // CR 115.4 (any target), 120.3
    @Test
    fun makeshiftArmaments() = card(
        name = "Makeshift Armaments",
        cost = "{2}{R}",
        type = "Sorcery",
        text = "Makeshift Armaments deals 2 damage to any target. Create a Treasure token. (It's an artifact with \"{T}, Sacrifice this token: Add one mana of any color.\")",
    ) parsesTo abilities(
        spell(damage(2, toAny), createTreasure(), targets = listOf(anyTarget)),
    )

    // CR 603.2c (each creature's combat damage to each player is its own event), 510.2; "that many" is the damage dealt
    @Test
    fun elderBonecruncher() = card(
        name = "Elder Bonecruncher",
        cost = "{5}{G}{G}",
        type = "Legendary Creature — Dragon",
        pt = "7/7",
        text = """
            Flying
            Whenever a creature you control deals combat damage to a player, create that many Treasure tokens.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.Damage(creatureYouControl, RecipientFilter(players = PlayerFilter.Any), combat = true)), createTreasure(Value.EventAmount)),
    )

    // CR 700.2 (a modal dies trigger), 603.10a
    @Test
    fun lurchingGhastling() = card(
        name = "Lurching Ghastling",
        cost = "{B}",
        type = "Creature — Zombie",
        pt = "1/1",
        text = """
            When this creature dies, choose one —
            • Target creature an opponent controls gets -1/-1 until end of turn.
            • Create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
        """,
    ) parsesTo abilities(
        modalTriggered(diesSelf,
            mode(pump(target("creature"), -1, -1), targets = listOf(slot("creature", creatureOpponentControls))),
            mode(createTreasure()),
        ),
    )

    // CR 602.2b, 601.2h (one sacrifice: another creature or a Treasure)
    @Test
    fun undercityFence() = card(
        name = "Undercity Fence",
        cost = "{2}{B}",
        type = "Creature — Dwarf Citizen",
        pt = "1/4",
        text = """
            When this creature enters, create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
            {1}{B}, Sacrifice another creature or a Treasure: Draw a card.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, createTreasure()),
        // reaudit: "another" belongs to "creature" only, "a Treasure" has its own article (CR 608.2c)
        activated(cost(mana("{1}{B}"), sacrificeA(or(and(another, creature), sub("Treasure")))), draw(1)),
    )

    // CR 107.3f, 601.2b (X announced, paid twice)
    @Test
    fun coinVaultRuins() = card(
        name = "Coin Vault Ruins",
        cost = null,
        type = "Artifact Land",
        text = """
            {T}: Add {C}.
            {X}{X}, {T}, Sacrifice this land: Create X Treasure tokens.
        """,
    ) parsesTo abilities(
        tapForColorless,
        Ability.Activated(cost(mana("{X}{X}"), tap, sacrificeSelf), Instructions(steps = listOf(createTreasure(Value.Announced("X"))), announced = listOf("X")),
            anyTime),
    )

    // CR 608.2c: "that card" is the target card returned, not this creature (found on the way: read as this creature by afr chunk 03's
    // "that card is" before this fix)
    @Test
    fun burrowScavengers() = card(
        name = "Burrow Scavengers",
        cost = "{3}{B}",
        type = "Creature — Goblin Rogue",
        pt = "3/3",
        text = "When this creature enters, return target creature card from your graveyard to your hand. If that card is a Goblin card, this creature gains haste until end of turn.",
    ) parsesTo abilities(
        triggered(entersSelf, move(target("card"), Zone.Hand),
            ifThen(Condition.ObjectMatches(target("card"), sub("Goblin")), gains(Objects.Self, Keyword.Haste)),
            targets = listOf(slot("card", inYourGraveyard(creature)))),
    )

    // CR 601.2b, h (an additional cost)
    @Test
    fun suddenFortune() = card(
        name = "Sudden Fortune",
        cost = "{2}{R}{R}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, discard a card.
            Draw two cards and create two Treasure tokens. (They're artifacts with "{T}, Sacrifice this token: Add one mana of any color.")
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(discardACard))),
        spell(draw(2), createTreasure(n(2))),
    )
}
