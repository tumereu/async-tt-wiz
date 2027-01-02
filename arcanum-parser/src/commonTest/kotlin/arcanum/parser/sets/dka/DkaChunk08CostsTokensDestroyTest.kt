package arcanum.parser.sets.dka

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.atOnce
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DKA chunk 08: restrictions, changed costs, and cards that counter, make tokens, deal damage or destroy. */
class DkaChunk08CostsTokensDestroyTest {
    private val human = sub("Human")
    private val spirit = creatureToken("Spirit", listOf(Color.White), 1, 1, listOf(Keyword.Flying))

    // ---- Restrictions and costs

    // CR 509.1b, 601.3, 113.6b: the permission works from the graveyard
    @Test
    fun barrowcreeper() = card(
        name = "Barrowcreeper",
        cost = "{B}",
        type = "Creature — Zombie",
        pt = "2/1",
        text = """
            This creature can't block.
            You may cast this card from your graveyard as long as you control a Zombie.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBlock(attackers = ObjectFilter.Any)),
        static(Mechanic.MayPlay(Zone.Graveyard, how = PlayKind.Cast, holder = PlayerFilter.You),
            condition = Condition.Exists(and(sub("Zombie"), you), atLeast = 1)),
    )

    // CR 614.17, 601.3: every player's graveyard and library
    @Test
    fun cageOfTheRestless() = card(
        name = "Cage of the Restless",
        cost = "{1}",
        type = "Artifact",
        text = """
            Creature cards in graveyards and libraries can't enter the battlefield.
            Players can't cast spells from graveyards or libraries.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantEnterBattlefield, affects = Objects.Each(and(creature, or(inZone(Zone.Graveyard), inZone(Zone.Library))))),
        playerStatic(Mechanic.CantCast(and(spellFilter, or(inZone(Zone.Graveyard), inZone(Zone.Library)))), players = Players.Each(PlayerFilter.Any)),
    )

    // CR 601.2f
    @Test
    fun corpsewoodColossus() = card(
        name = "Corpsewood Colossus",
        cost = "{7}{G}",
        type = "Creature — Zombie Treefolk",
        pt = "10/10",
        text = "This spell costs {1} less to cast for each creature card in your graveyard.",
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{1}")!!, count(inYourGraveyard(creature))))),
    )

    // CR 601.2f: every player's spells, its controller's too; CR 702.7
    @Test
    fun marenWardenOfTheVale() = card(
        name = "Maren, Warden of the Vale",
        cost = "{1}{W}",
        type = "Legendary Creature — Human Soldier",
        pt = "2/1",
        text = """
            First strike
            Noncreature spells cost {1} more to cast.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        static(Mechanic.CostChange(what = and(not(creature), spellFilter), change = CostChange.More(ManaCost.parse("{1}")!!, times = n(1)))),
    )

    // CR 701.6a, 608.2c: one spell, its two lines in order
    @Test
    fun marrowToCinders() = card(
        name = "Marrow to Cinders",
        cost = "{2}{U}{U}",
        type = "Instant",
        text = """
            Counter target creature spell.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), draw(1), targets = listOf(slot("spell", and(creature, spellFilter)))),
    )

    // ---- Tokens (CR 111.1)

    // CR 700.4, 702.15
    @Test
    fun lanternOrderInquisitor() = card(
        name = "Lantern-Order Inquisitor",
        cost = "{3}{W}",
        type = "Creature — Human Cleric",
        pt = "2/2",
        text = """
            Lifelink (Damage dealt by this creature also causes you to gain that much life.)
            When this creature dies, create a 1/1 white Spirit creature token with flying.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        triggered(diesSelf, create(spirit)),
    )

    // CR 118.12: an optional payment as it resolves; CR 608.2h: X is the toughness it had on the battlefield (audit, unsure: a false alarm,
    // "sacrificed" is the permanent as it last existed there)
    @Test
    fun fodderForThePack() = card(
        name = "Fodder for the Pack",
        cost = "{5}{G}",
        type = "Enchantment",
        text = "At the beginning of your end step, you may sacrifice a nontoken creature. If you do, create X 2/2 green Wolf creature tokens, where X is the sacrificed creature's toughness.",
    ) parsesTo abilities(
        triggered(yourEndStep,
            Step.Pay(cost(sacrificeA(and(not(token), creature), preBind = "sacrificed")), payer = Players.You, bind = "paid", mandatory = false),
            ifThen(Condition.Did("paid"), create(wolf, toughness(Objects.Bound("sacrificed"))))),
    )

    // CR 602.2b (audit, unsure: a false alarm, a cost's graveyard is its payer's own); CR 608.2c: the token is there for the counters
    @Test
    fun stitchruneAdept() = card(
        name = "Stitchrune Adept",
        cost = "{2}{U}{U}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = "{2}{U}, {T}, Exile a creature card from your graveyard: Create a 2/2 black Zombie creature token, then put a +1/+1 counter on each Zombie creature you control.",
    ) parsesTo abilities(
        activated(cost(mana("{2}{U}"), tap, CostPart.Exile(CostObjects.Choose(creature, count = n(1)), from = Zone.Graveyard)),
            create(creatureToken("Zombie", listOf(Color.Black), 2, 2)),
            counters(Objects.Each(and(sub("Zombie"), creature, you)))),
    )

    // CR 700.4, 205.3
    @Test
    fun dirgeAngel() = card(
        name = "Dirge Angel",
        cost = "{5}{W}",
        type = "Creature — Angel",
        pt = "5/5",
        text = """
            Flying
            Whenever another non-Spirit creature you control dies, create a 1/1 white Spirit creature token with flying.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(dies(and(another, not(sub("Spirit")), creature, you)), create(spirit)),
    )

    // ---- Damage (CR 120.1)

    // CR 608.2f: one instruction, both damages at once
    @Test
    fun bellowsDevil() = card(
        name = "Bellows Devil",
        cost = "{R}",
        type = "Creature — Devil",
        pt = "1/1",
        text = "When this creature enters, it deals 1 damage to target creature and 1 damage to you.",
    ) parsesTo abilities(
        triggered(entersSelf, atOnce(damage(1, toObjects(target("creature"))), damage(1, Recipients(players = Players.You))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 508.1b: "it" is the creature that attacks, the damage is this creature's
    @Test
    fun cinderpathRider() {
        val attacker = Objects.EventObject(EventRole.Object)
        card(
            name = "Cinderpath Rider",
            cost = "{2}{R}{R}",
            type = "Creature — Devil",
            pt = "3/3",
            text = """
                Haste
                Whenever a creature you control attacks, this creature deals 1 damage to the player or planeswalker it's attacking.
            """,
        ) parsesTo abilities(
            Keyword.Haste,
            triggered(on(EventPattern.Attack(creatureYouControl)), damage(1, Recipients(
                objects = Objects.Where(Objects.AttackedBy(attacker), ObjectFilter.Type(CardType.Planeswalker)),
                players = Players.AttackedBy(attacker)))),
        )
    }

    // ---- Destruction (CR 701.8)

    // CR 700.2
    @Test
    fun stranglingBriars() = card(
        name = "Strangling Briars",
        cost = "{2}{G}",
        type = "Instant",
        text = """
            Choose one —
            • Destroy target creature with flying.
            • Destroy target artifact.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(destroy(target("creature")), targets = listOf(slot("creature", and(creature, kw(Keyword.Flying.kind))))),
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
        ))),
    )

    // CR 608.2h: the targeted creature as it last existed on the battlefield, also for its toughness (audit, unsure: a false alarm)
    @Test
    fun gravesEmbrace() = card(
        name = "Grave's Embrace",
        cost = "{3}{B}{B}",
        type = "Sorcery",
        text = "Destroy target creature. If that creature was a Human, you gain life equal to its toughness.",
    ) parsesTo abilities(
        spell(doing(Effect.Destroy(target("creature"), postBind = "destroyed")),
            ifThen(Condition.ObjectMatches(target("creature"), human), doing(Effect.GainLife(Players.You, toughness(target("creature"))))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 603.2: any Human, whoever controls it, and "it" is that Human; CR 613.4c, 702.93a
    @Test
    fun aldousTheUnblessed() = card(
        name = "Aldous, the Unblessed",
        cost = "{3}{B}{B}{B}",
        type = "Legendary Creature — Zombie Cleric",
        pt = "5/5",
        text = """
            Intimidate (This creature can't be blocked except by artifact creatures and/or creatures that share a color with it.)
            Whenever a Human deals damage to you, destroy it.
            Other non-Human creatures you control get +1/+1 and have undying. (When a creature with undying dies, if it had no +1/+1 counters on it, return it to the battlefield under its owner's control with a +1/+1 counter on it.)
        """,
    ) parsesTo abilities(
        Keyword.Intimidate,
        triggered(on(EventPattern.Damage(human, RecipientFilter(players = PlayerFilter.You))), destroy(Objects.EventObject(EventRole.Source))),
        static(pt(1, 1), has(Keyword.Undying), affects = Objects.Each(and(another, not(human), creature, you))),
    )

    // CR 120.1, 608.2c
    @Test
    fun razeTheHamlet() = card(
        name = "Raze the Hamlet",
        cost = "{4}{R}",
        type = "Sorcery",
        text = "Destroy target land. Raze the Hamlet deals 1 damage to each Human creature.",
    ) parsesTo abilities(
        spell(destroy(target("land")), damage(1, toObjects(Objects.Each(and(human, creature)))), targets = listOf(slot("land", land))),
    )

    // CR 602.2b
    @Test
    fun altarFlayer() = card(
        name = "Altar Flayer",
        cost = "{1}{B}",
        type = "Creature — Human Cleric",
        pt = "1/1",
        text = "{3}{B}, {T}, Sacrifice a Human: Destroy target creature.",
    ) parsesTo abilities(
        activated(cost(mana("{3}{B}"), tap, sacrificeA(human)), destroy(target("creature")), targets = listOf(slot("creature", creature))),
    )
}
