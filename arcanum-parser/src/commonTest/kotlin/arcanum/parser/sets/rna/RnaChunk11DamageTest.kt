package arcanum.parser.sets.rna

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.atOnce
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** RNA chunk 11: damage: to any target for a counter removed from any creature you control, to a creature or planeswalker and its
 * controller, to each opponent and each creature they control, to each player, to each creature by the number of Gates you control,
 * a free cast after X damage, an opponent's noncreature spell punished, and three split cards. Cindervines and Ill-Gotten Inheritance
 * have the very wording of RVR's tested lookalikes (RvrChunk04EffectsTest, RvrChunk13TokensDamageDestroyTest). */
class RnaChunk11DamageTest {
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val toTargetOpponent = Recipients(players = Players.Target("opponent"))
    private val toThatPermanentsController = Recipients(players = Players.ControllerOf(target("permanent")))

    // CR 602.2b, 118.3: the counter may be removed from any creature you control; CR 115.4: "any target"
    @Test
    fun bolracClanCrusher() = card(
        name = "Tuskclan Bruiser",
        cost = "{3}{R}{G}",
        type = "Creature — Ogre Warrior",
        pt = "4/4",
        text = "{T}, Remove a +1/+1 counter from a creature you control: This creature deals 2 damage to any target.",
    ) parsesTo abilities(
        activated(
            cost(tap, CostPart.RemoveCounters(p1p1, n(1), CostObjects.Choose(creatureYouControl, count = n(1)))),
            damage(2, toAny),
            targets = listOf(anyTarget),
        ),
    )

    // CR 709.1: two halves; CR 120.3: the damage to the permanent's controller; CR 701.9a: the target opponent discards
    @Test
    fun carnivalCarnage() = cardFaces(
        Layout.Split,
        card(
            name = "Revelry",
            cost = "{B/R}",
            type = "Instant",
            text = "Revelry deals 1 damage to target creature or planeswalker and 1 damage to that permanent's controller.",
        ) to abilities(
            spell(
                atOnce(damage(1, toObjects(target("permanent"))), damage(1, toThatPermanentsController)),
                targets = listOf(slot("permanent", or(creature, planeswalker))),
            ),
        ),
        card(
            name = "Ravage",
            cost = "{2}{B}{R}",
            type = "Sorcery",
            text = "Ravage deals 3 damage to target opponent. That player discards two cards.",
        ) to abilities(
            spell(
                damage(3, toTargetOpponent),
                discard(2, Players.Target("opponent")),
                targets = listOf(targetOpponent),
            ),
        ),
    )

    // CR 603.2: the casting opponent takes the damage; CR 608.2h: the destroyed permanent's controller as it last existed
    @Test
    fun cindervines() = card(
        name = "Emberbriar Vines",
        cost = "{R}{G}",
        type = "Enchantment",
        text = """
            Whenever an opponent casts a noncreature spell, this enchantment deals 1 damage to that player.
            {1}, Sacrifice this enchantment: Destroy target artifact or enchantment. This enchantment deals 2 damage to that permanent's controller.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Cast(noncreatureSpell, PlayerFilter.Opponent)), damage(1, Recipients(players = Players.EventPlayer))),
        activated(
            cost(mana("{1}"), sacrificeSelf),
            destroy(target("permanent")),
            damage(2, toThatPermanentsController),
            targets = listOf(slot("permanent", or(artifact, enchantment))),
        ),
    )

    // CR 709.1: two halves; CR 611.2a: the bonus and trample until end of turn
    @Test
    fun collisionColossus() = cardFaces(
        Layout.Split,
        card(
            name = "Impact",
            cost = "{1}{R/G}",
            type = "Instant",
            text = "Impact deals 6 damage to target creature with flying.",
        ) to abilities(
            spell(damage(6, toObjects(target("creature"))), targets = listOf(slot("creature", and(creature, kw(Keyword.Flying.kind))))),
        ),
        card(
            name = "Immensity",
            cost = "{R}{G}",
            type = "Instant",
            text = "Target creature gets +4/+2 and gains trample until end of turn.",
        ) to abilities(
            spell(pump(target("creature"), 4, 2, has(Keyword.Trample)), targets = listOf(slot("creature", creature))),
        ),
    )

    // CR 603.6a; CR 120.2: one damage event to each opponent and each creature they control
    @Test
    fun daggerCaster() = card(
        name = "Knifeflinger Lizard",
        cost = "{3}{R}",
        type = "Creature — Lizard Rogue",
        pt = "2/3",
        text = "When this creature enters, it deals 1 damage to each opponent and 1 damage to each creature your opponents control.",
    ) parsesTo abilities(
        triggered(entersSelf, atOnce(damage(1, eachOpponent), damage(1, toObjects(Objects.Each(creatureOpponentControls))))),
    )

    // CR 107.3a: X announced; CR 608.2g, 601.3e: a spell from your hand whose mana value as cast is X or less, without paying its mana cost
    @Test
    fun electrodominance() = card(
        name = "Voltaic Mastery",
        cost = "{X}{R}{R}",
        type = "Instant",
        text = "Voltaic Mastery deals X damage to any target. You may cast a spell with mana value X or less from your hand without paying its mana cost.",
    ) parsesTo abilities(
        spell(
            damage(Value.Announced("X"), toAny),
            doing(Effect.Cast(
                Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))),
                PlayKind.Cast,
                withoutPaying = true,
                caster = Players.You,
                resultingSpell = and(nonland, ObjectFilter.ManaValue(Comparison.AtMost, Value.Announced("X"))),
                upTo = 1,
            )),
            targets = listOf(anyTarget),
            announced = listOf("X"),
        ),
    )

    // CR 608.2h: the number of Gates you control counted as the spell resolves; CR 120.2: each creature
    @Test
    fun gatesAblaze() = card(
        name = "Gatefire Blaze",
        cost = "{2}{R}",
        type = "Sorcery",
        text = "Gatefire Blaze deals X damage to each creature, where X is the number of Gates you control.",
    ) parsesTo abilities(
        spell(damage(count(and(sub("Gate"), you)), toObjects(Objects.Each(creature)))),
    )

    // CR 503.1a (your upkeep); CR 602.2c, 608.2h: "It" is the sacrificed enchantment as it last existed
    @Test
    fun illGottenInheritance() = card(
        name = "Tainted Bequest",
        cost = "{3}{B}",
        type = "Enchantment",
        text = """
            At the beginning of your upkeep, this enchantment deals 1 damage to each opponent and you gain 1 life.
            {5}{B}, Sacrifice this enchantment: It deals 4 damage to target opponent and you gain 4 life.
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), damage(1, eachOpponent), gainLife(1)),
        activated(cost(mana("{5}{B}"), sacrificeSelf), damage(4, toTargetOpponent), gainLife(4), targets = listOf(targetOpponent)),
    )

    // CR 603.6a, 115.1: a target opponent and up to one target creature or planeswalker (CR 115.4: "up to one" may choose none)
    @Test
    fun rakdosFirewheeler() = card(
        name = "Cultist Flamewheeler",
        cost = "{B}{B}{R}{R}",
        type = "Creature — Human Rogue",
        pt = "4/3",
        text = "When this creature enters, it deals 2 damage to target opponent and 2 damage to up to one target creature or planeswalker.",
    ) parsesTo abilities(
        triggered(entersSelf, atOnce(damage(2, toTargetOpponent), damage(2, toObjects(target("permanent")))),
            targets = listOf(targetOpponent, slot("permanent", or(creature, planeswalker), min = 0))),
    )

    // CR 702.3b; CR 120.2: each player, its controller too
    @Test
    fun spearSpewer() = card(
        name = "Javelin Spitter",
        cost = "{R}",
        type = "Creature — Goblin Warrior",
        pt = "0/2",
        text = """
            Defender
            {T}: This creature deals 1 damage to each player.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(cost(tap), damage(1, Recipients(players = Players.Each(PlayerFilter.Any)))),
    )

    // CR 709.1; CR 120.1, 608.2h: the creature you control is the source, dealing its power as the spell resolves; CR 111.4: the token
    @Test
    fun thrashThreat() = cardFaces(
        Layout.Split,
        card(
            name = "Thump",
            cost = "{R/G}{R/G}",
            type = "Instant",
            text = "Target creature you control deals damage equal to its power to target creature or planeswalker you don't control.",
        ) to abilities(
            spell(
                damage(power(target("creature")), toObjects(target("permanent")), source = target("creature")),
                targets = listOf(
                    slot("creature", creatureYouControl),
                    slot("permanent", and(or(creature, planeswalker), ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))),
                ),
            ),
        ),
        card(
            name = "Warbeast",
            cost = "{2}{R}{G}",
            type = "Sorcery",
            text = "Create a 4/4 red and green Beast creature token with trample.",
        ) to abilities(
            spell(create(creatureToken("Beast", listOf(Color.Red, Color.Green), 4, 4, abilities = listOf(Keyword.Trample)))),
        ),
    )
}
