package arcanum.parser.sets.m15

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** M15's sweep: a keyword named by its quality wherever a filter or a condition asks for it, and the X an ability means by its trigger. */
class M15SweepTest {
    private val islandwalk = ObjectFilter.HasKeyword(Keyword.Landwalk.Kind, sub("Island"))

    // CR 702.14a: not every landwalk
    @Test
    fun flyingOrIslandwalk() = card(
        name = "Harpooner's Hook", cost = "{2}", type = "Artifact", text = "{T}: Tap target creature with flying or islandwalk.",
    ) parsesTo abilities(
        activated(cost(tap), tapIt(target("creature")), targets = listOf(slot("creature", and(creature, or(kw(Keyword.Flying), islandwalk))))),
    )

    // CR 702.16a, 702.11d: the quality is part of what isn't there
    @Test
    fun withoutProtectionOrHexproofFromBlack() {
        for ((words, kind) in listOf("protection from black" to Keyword.Protection.Kind, "hexproof from black" to Keyword.Hexproof)) card(
            name = "Umbral Verdict", cost = "{1}{B}", type = "Instant", text = "Destroy target creature without $words.",
        ) parsesTo abilities(
            spell(destroy(target("creature")), targets = listOf(slot("creature", and(creature, not(ObjectFilter.HasKeyword(kind, ObjectFilter.OfColor(Color.Black))))))),
        )
    }

    private fun gainsX(x: Value) = doing(arcanum.api.Effect.GainLife(arcanum.api.Players.You, x))
    private val spellsX = Value.CastX(Objects.Self)

    // CR 107.3m: an enters trigger with another event reads the spell's X as one without
    @Test
    fun theSpellsXBesideAnotherEvent() = card(
        name = "Muster Herald", cost = "{X}{W}", type = "Creature — Human Soldier", pt = "1/1", text = "When this creature enters or dies, you gain X life.",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(entersSelf, diesSelf).flatMap { (it as Trigger.On).events }), gainsX(spellsX)),
    )

    // CR 107.3i: the X of the spell the trigger is about, not one of this ability's own
    @Test
    fun theXOfTheSpellCast() = card(
        name = "Bramblecrown Tithe", cost = "{1}{G}", type = "Enchantment", text = "Whenever you cast a spell with {X} in its mana cost, you gain X life.",
    ) parsesTo abilities(
        triggered(Trigger.On(EventPattern.Cast(ObjectFilter.XInManaCost, PlayerFilter.You)), gainsX(Value.CastX(Objects.EventObject(EventRole.Object)))),
    )
}
