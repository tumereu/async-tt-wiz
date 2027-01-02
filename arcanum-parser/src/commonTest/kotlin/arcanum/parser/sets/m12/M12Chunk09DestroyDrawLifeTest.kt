package arcanum.parser.sets.m12

import arcanum.api.ActivationRules
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Timing
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Magic 2012 chunk 09: a sacrifice at end of combat, destroying, drawing, ending the turn and gaining life. Acidic Slime and Bountiful Harvest are
 * tested with M13 (M13Chunk07, 08), Doom Blade and Brindle Boar with M14 (M14Chunk07), Royal Assassin with DMR (DmrChunk12), Rites of Flourishing with
 * FDN and KLD (FdnChunk11c, KldChunk04), Levitation with BNG (BngChunk05a).
 */
class M12Chunk09DestroyDrawLifeTest {
    private val everyPlayer = Players.Each(PlayerFilter.Any)

    // CR 603.7a, 511.2
    @Test
    fun crackedPillarGolem() = card(
        name = "Cracked Pillar Golem",
        cost = "{5}",
        type = "Artifact Creature — Golem",
        pt = "7/4",
        text = """
            Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
            When this creature attacks, sacrifice it at end of combat.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(attacksSelf, delayed(stepBegins(TurnStep.EndOfCombat, PlayerFilter.Any), sacrificeIt)),
    )

    // CR 603.6a, 701.8a: no "may" and no "up to"
    @Test
    fun forgebreakingReveler() = card(
        name = "Forgebreaking Reveler",
        cost = "{2}{R}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = "When this creature enters, destroy target artifact.",
    ) parsesTo abilities(
        triggered(entersSelf, destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
    )

    // CR 603.3d, 608.2d: the target is chosen first, the "may" as the ability resolves
    @Test
    fun barbcastingWeaver() = card(
        name = "Barbcasting Weaver",
        cost = "{4}{G}",
        type = "Creature — Spider",
        pt = "2/5",
        text = """
            Reach
            When this creature enters, you may destroy target creature with flying.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        triggered(entersSelf, Step.May(listOf(destroy(target("creature"))), Players.You),
            targets = listOf(slot("creature", and(creature, kw(Keyword.Flying.kind))))),
    )

    // CR 701.9a, 608.2c: every card of every hand (an audit read the count of 1 as a limit, a false alarm: the objects named are what is discarded;
    // played in M12Chunk09DestroyDrawLifeScenariosTest)
    @Test
    fun keeperOfErasedPages() = card(
        name = "Keeper of Erased Pages",
        cost = "{1}{U}{U}",
        type = "Creature — Vedalken Wizard",
        pt = "2/2",
        text = "{U}, {T}: Each player discards their hand, then draws cards equal to the greatest number of cards a player discarded this way.",
    ) parsesTo abilities(
        activated(cost(mana("{U}"), tap),
            doing(Effect.Discard(everyPlayer, n(1), filter = ObjectFilter.Any, objects = Objects.Each(inZone(Zone.Hand)), postBind = "discarded")),
            doing(Effect.Draw(everyPlayer, Value.GreatestFor(everyPlayer,
                Value.Count(Objects.Where(Objects.Bound("discarded"), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Tested)))))))),
    )

    // CR 614.1a, 608.2c, 404.1: three cards and not four; twenty cards in one player's graveyard, whoever's
    @Test
    fun sightPastTheLastPage() = card(
        name = "Sight Past the Last Page",
        cost = "{U}",
        type = "Instant",
        text = "Draw a card. If a graveyard has twenty or more cards in it, draw three cards instead.",
    ) parsesTo abilities(
        spell(ifThen(
            Condition.PlayerExists(PlayerFilter.Where(Condition.Exists(
                and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Tested))), atLeast = 20)), atLeast = 1),
            draw(3),
            otherwise = listOf(draw(1)),
        )),
    )

    // CR 725.1, 602.5b
    @Test
    fun dialOfTheStoppedHour() = card(
        name = "Dial of the Stopped Hour",
        cost = "{2}",
        type = "Artifact",
        text = "{1}, {T}: End the turn. Activate only during your turn. (Exile all spells and abilities from the stack. Discard down to your maximum hand size. Damage wears off, and \"this turn\" and \"until end of turn\" effects end.)",
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap), doing(Effect.EndTurn),
            rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You, condition = Condition.YourTurn)),
    )

    // CR 603.2, 105.2: any player's spell of the colour, yours too
    @Test
    fun talismansOfTheFiveColors() {
        for ((name, color) in listOf("Talisman of Pale Wings" to Color.White, "Talisman of Deep Tides" to Color.Blue, "Talisman of Ashen Horns" to Color.Black,
            "Talisman of Ember Claws" to Color.Red, "Talisman of Mossy Teeth" to Color.Green)) card(
            name = name,
            cost = "{2}",
            type = "Artifact",
            text = "Whenever a player casts a ${color.toString().lowercase()} spell, you may gain 1 life.",
        ) parsesTo abilities(
            triggered(on(EventPattern.Cast(ObjectFilter.OfColor(color), PlayerFilter.Any)), Step.May(listOf(gainLife(1)), Players.You)),
        )
    }

    // CR 509.3a: once however many creatures it blocks
    @Test
    fun sunlitDenWarden() = card(
        name = "Sunlit Den Warden",
        cost = "{W}",
        type = "Creature — Cat Monk",
        pt = "0/3",
        text = """
            Defender (This creature can't attack.)
            Whenever this creature blocks, you gain 3 life.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        triggered(on(EventPattern.Block(ObjectFilter.Is(Objects.Self), attacker = ObjectFilter.Any)), gainLife(3)),
    )
}
