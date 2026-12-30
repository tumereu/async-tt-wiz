package arcanum.parser.sets.ths

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** THS chunk 01: the cards that scry (CR 701.22). The invented names carry the oracle text of the real cards. */
class ThsChunk01ScryTest {

    // ---- Damage

    // CR 701.19c: the restriction is on the target itself, whether or not the damage was dealt (unlike "a creature dealt damage this way")
    @Test
    fun vulkharsRage() = card(
        name = "Vulkhar's Rage",
        cost = "{4}{R}",
        type = "Sorcery",
        text = "Vulkhar's Rage deals 4 damage to target creature. It can't be regenerated this turn. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(
            damage(4, toObjects(target("creature"))),
            untilEndOfTurn(target("creature"), Mechanic.CantBeRegenerated),
            scry(1),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 115.4
    @Test
    fun magmaLance() = card(
        name = "Magma Lance",
        cost = "{1}{R}",
        type = "Instant",
        text = "Magma Lance deals 2 damage to any target. Scry 2.",
    ) parsesTo abilities(
        spell(damage(2, toAny), scry(2), targets = listOf(anyTarget)),
    )

    // CR 115.4
    @Test
    fun joltOfEmbers() = card(
        name = "Jolt of Embers",
        cost = "{R}",
        type = "Instant",
        text = "Jolt of Embers deals 1 damage to any target. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(damage(1, toAny), scry(1), targets = listOf(anyTarget)),
    )

    // ---- Destroying, countering, returning

    // CR 701.8a
    @Test
    fun mendersRue() = card(
        name = "Mender's Rue",
        cost = "{3}{G}",
        type = "Instant",
        text = "Destroy target artifact or enchantment. Scry 2. (Look at the top two cards of your library, then put any number of them on the bottom and the rest on top in any order.)",
    ) parsesTo abilities(
        spell(destroy(target("permanent")), scry(2), targets = listOf(slot("permanent", or(artifact, enchantment)))),
    )

    // CR 701.8a, 208.1
    @Test
    fun banishTheFoul() = card(
        name = "Banish the Foul",
        cost = "{5}{W}",
        type = "Sorcery",
        text = "Destroy target creature with power 4 or greater. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(destroy(target("creature")), scry(1), targets = listOf(slot("creature", and(creature, power(Comparison.AtLeast, 4))))),
    )

    // CR 701.6a
    @Test
    fun unravelTheVerse() = card(
        name = "Unravel the Verse",
        cost = "{1}{U}{U}",
        type = "Instant",
        text = "Counter target spell. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), scry(1), targets = listOf(slot("spell", spellFilter))),
    )

    // CR 118.12a: the scry isn't part of the "unless"
    @Test
    fun dampenedHopes() = card(
        name = "Dampened Hopes",
        cost = "{1}{U}",
        type = "Instant",
        text = "Counter target spell unless its controller pays {1}. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(
            Step.Pay(manaCost("{1}"), payer = Players.ControllerOf(target("spell")), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(target("spell")))),
            scry(1),
            targets = listOf(slot("spell", spellFilter)),
        ),
    )

    // CR 115.1b, 400.3
    @Test
    fun tidemothersRevenge() = card(
        name = "Tidemother's Revenge",
        cost = "{5}{U}",
        type = "Sorcery",
        text = "Return up to three target creatures your opponents control to their owners' hands. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(move(target("creatures"), Zone.Hand), scry(1), targets = listOf(slot("creatures", creatureOpponentControls, min = 0, max = 3))),
    )

    // CR 400.3
    @Test
    fun voyagersReturn() = card(
        name = "Voyager's Return",
        cost = "{1}{U}",
        type = "Instant",
        text = "Return target creature to its owner's hand. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Hand), scry(1), targets = listOf(slot("creature", creature))),
    )

    // ---- Changing a creature until end of turn

    // CR 613.4c
    @Test
    fun phalanxValor() = card(
        name = "Phalanx Valor",
        cost = "{1}{W}",
        type = "Instant",
        text = "Target creature gets +2/+2 until end of turn. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 2), scry(1), targets = listOf(slot("creature", creature))),
    )

    // CR 613.4c
    @Test
    fun mightOfTheTitans() = card(
        name = "Might of the Titans",
        cost = "{R}",
        type = "Instant",
        text = "Target creature gets +3/+1 until end of turn. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(pump(target("creature"), 3, 1), scry(1), targets = listOf(slot("creature", creature))),
    )

    // CR 613.4c
    @Test
    fun astrayInTheMaze() = card(
        name = "Astray in the Maze",
        cost = "{U}",
        type = "Instant",
        text = "Target creature gets -3/-0 until end of turn. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(pump(target("creature"), -3, 0), scry(1), targets = listOf(slot("creature", creature))),
    )

    // CR 702.16a, 608.2d: the colour is chosen on resolution; the scry of the next paragraph is the same spell's
    @Test
    fun pantheonsBlessing() = card(
        name = "Pantheon's Blessing",
        cost = "{W}",
        type = "Instant",
        text = """
            Target creature you control gains protection from the color of your choice until end of turn. (It can't be blocked, targeted, dealt damage, enchanted, or equipped by anything of that color.)
            Scry 1.
        """,
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Color(), bind = "color", chooser = Players.You),
            gains(target("creature"), Keyword.Protection(ObjectFilter.OfColor(ColorRef.Chosen("color")))),
            scry(1),
            targets = listOf(slot("creature", creatureYouControl)),
        ),
    )

    // CR 613.1b, 702.10
    @Test
    fun whisperOfBetrayal() = card(
        name = "Whisper of Betrayal",
        cost = "{3}{R}",
        type = "Sorcery",
        text = "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("creature")),
            gains(target("creature"), Keyword.Haste),
            scry(1),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // ---- Creatures

    // CR 602.2b: tapping it is part of the effect, not of the cost
    @Test
    fun augurSphinxOfMeletia() = card(
        name = "Augur Sphinx of Meletia",
        cost = "{3}{U}{U}",
        type = "Creature — Sphinx",
        pt = "3/5",
        text = """
            Flying
            Discard a card: This creature gains hexproof until end of turn. Tap it.
            Whenever this creature attacks, scry 3.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(discardACard), gains(Objects.Self, Keyword.Hexproof), tapIt(Objects.Self)),
        triggered(attacksSelf, scry(3)),
    )

    // CR 700.4: any other creature, whoever controlled it
    @Test
    fun briarReaper() = card(
        name = "Briar Reaper",
        cost = "{2}{B}{G}",
        type = "Creature — Gorgon",
        pt = "4/5",
        text = """
            Whenever another creature dies, scry 1.
            {B}: This creature gains deathtouch until end of turn.
            {1}{G}: This creature gains hexproof until end of turn.
        """,
    ) parsesTo abilities(
        triggered(dies(and(another, creature)), scry(1)),
        activated(manaCost("{B}"), gains(Objects.Self, Keyword.Deathtouch)),
        activated(manaCost("{1}{G}"), gains(Objects.Self, Keyword.Hexproof)),
    )

    // CR 700.5, 613.1d: below five it loses the creature type (removed, not added)
    @Test
    fun thalassiaLadyOfTheTides() = card(
        name = "Thalassia, Lady of the Tides",
        cost = "{2}{U}",
        type = "Legendary Enchantment Creature — God",
        pt = "5/5",
        text = """
            Indestructible
            As long as your devotion to blue is less than five, Thalassia isn't a creature. (Each {U} in the mana costs of permanents you control counts toward your devotion to blue.)
            At the beginning of your upkeep, scry 1.
            {1}{U}: Target creature you control can't be blocked this turn.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        notACreatureUnlessDevotion(5, Color.Blue),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), scry(1)),
        activated(manaCost("{1}{U}"), untilEndOfTurn(target("creature"), Mechanic.CantBeBlocked),
            targets = listOf(slot("creature", creatureYouControl))),
    )

    // ---- Lands

    /** A land that enters tapped, scries 1 and makes one of two colours (CR 614.1c, 603.6a, 106.1). */
    private fun fane(name: String, first: String, second: String) = card(
        name = name,
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, scry 1. (Look at the top card of your library. You may put that card on the bottom.)
            {T}: Add {$first} or {$second}.
        """,
    ) parsesTo abilities(entersTapped, triggered(entersSelf, scry(1)), addEither(first, second))

    @Test fun faneOfAbandon() = fane("Fane of Abandon", "R", "G")
    @Test fun faneOfDeceit() = fane("Fane of Deceit", "U", "B")
    @Test fun faneOfMystery() = fane("Fane of Mystery", "G", "U")
    @Test fun faneOfSilence() = fane("Fane of Silence", "W", "B")
    @Test fun faneOfTriumph() = fane("Fane of Triumph", "R", "W")
}
