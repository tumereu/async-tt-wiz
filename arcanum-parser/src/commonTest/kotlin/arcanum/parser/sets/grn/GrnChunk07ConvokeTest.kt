package arcanum.parser.sets.grn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** GRN chunk 07: convoke (CR 702.51) on creatures, an enchantment, instants and sorceries. */
class GrnChunk07ConvokeTest {
    private val convoke = "Convoke (Your creatures can help cast this spell. Each creature you tap while casting this spell pays for {1} or one mana of that creature's color.)"
    private val x: Value = Value.Announced("X")

    // CR 702.51a, 702.11a (hexproof)
    @Test
    fun arboretumElemental() = card(
        name = "Grovehall Elemental",
        cost = "{7}{G}{G}",
        type = "Creature — Elemental",
        pt = "7/5",
        text = """
            $convoke
            Hexproof (This creature can't be the target of spells or abilities your opponents control.)
        """,
    ) parsesTo abilities(Keyword.Convoke, Keyword.Hexproof)

    // CR 702.51a; CR 610.3: exiled until this enchantment leaves the battlefield
    @Test
    fun conclaveTribunal() = card(
        name = "Conclave Verdict",
        cost = "{3}{W}",
        type = "Enchantment",
        text = """
            $convoke
            When this enchantment enters, exile target nonland permanent an opponent controls until this enchantment leaves the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        triggered(entersSelf,
            doing(Effect.Move(objects = target("permanent"), to = Destination(Zone.Exile), untilLeaves = Objects.Self)),
            targets = listOf(slot("permanent", and(nonland, permanentFilter, opponents)))),
    )

    // CR 702.51a, 702.9a (flying)
    @Test
    fun flightOfEquenauts() = card(
        name = "Squadron of Sky Lancers",
        cost = "{7}{W}",
        type = "Creature — Human Knight",
        pt = "4/5",
        text = """
            $convoke
            Flying
        """,
    ) parsesTo abilities(Keyword.Convoke, Keyword.Flying)

    // CR 702.51a, 702.12a (indestructible)
    @Test
    fun imperviousGreatwurm() = card(
        name = "Unbreakable Megawurm",
        cost = "{7}{G}{G}{G}",
        type = "Creature — Wurm",
        pt = "16/16",
        text = """
            $convoke
            Indestructible
        """,
    ) parsesTo abilities(Keyword.Convoke, Keyword.Indestructible)

    // CR 702.51a
    @Test
    fun ledevGuardian() = card(
        name = "Ledev Sentinel",
        cost = "{3}{W}",
        type = "Creature — Human Knight",
        pt = "2/4",
        text = convoke,
    ) parsesTo abilities(Keyword.Convoke)

    // CR 702.51a, 603.6a
    @Test
    fun loxodonRestorer() = card(
        name = "Loxodon Lifewarden",
        cost = "{4}{W}{W}",
        type = "Creature — Elephant Cleric",
        pt = "3/4",
        text = """
            $convoke
            When this creature enters, you gain 4 life.
        """,
    ) parsesTo abilities(Keyword.Convoke, triggered(entersSelf, gainLife(4)))

    // CR 702.51a, 107.3a: X is announced; the tokens have lifelink (CR 702.15a)
    @Test
    fun marchOfTheMultitudes() = card(
        name = "Muster of the Throngs",
        cost = "{X}{G}{W}{W}",
        type = "Instant",
        text = """
            $convoke
            Create X 1/1 white Soldier creature tokens with lifelink.
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        spell(create(creatureToken("Soldier", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Lifelink)), count = x), announced = listOf("X")),
    )

    // CR 702.51a, 611.2a
    @Test
    fun packsFavor() = card(
        name = "Pack's Boon",
        cost = "{2}{G}",
        type = "Instant",
        text = """
            $convoke
            Target creature gets +3/+3 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        spell(pump(target("creature"), 3, 3), targets = listOf(slot("creature", creature))),
    )

    // CR 702.51a; CR 615.1a, 510.2: all combat damage this turn is prevented, whatever it would be dealt to. The audit's question:
    // an empty RecipientFilter restricts nothing, so it matches every recipient (false alarm; played in GrnChunk07ConvokeScenariosTest)
    @Test
    fun pauseForReflection() = card(
        name = "Moment of Stillness",
        cost = "{2}{G}",
        type = "Instant",
        text = """
            $convoke
            Prevent all combat damage that would be dealt this turn.
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(), combat = true))),
            null, Duration.EndOfTurn))),
    )

    // CR 702.51a, 702.20a (vigilance)
    @Test
    fun rosemaneCentaur() = card(
        name = "Silvermane Centaur",
        cost = "{3}{G}{W}",
        type = "Creature — Centaur Soldier",
        pt = "4/4",
        text = """
            $convoke
            Vigilance
        """,
    ) parsesTo abilities(Keyword.Convoke, Keyword.Vigilance)

    // CR 702.51a, 702.19a (trample)
    @Test
    fun siegeWurm() = card(
        name = "Rampart Wurm",
        cost = "{5}{G}{G}",
        type = "Creature — Wurm",
        pt = "5/5",
        text = """
            $convoke
            Trample
        """,
    ) parsesTo abilities(Keyword.Convoke, Keyword.Trample)

    // CR 702.51a, 700.2 (modes), 111.1
    @Test
    fun sproutingRenewal() = card(
        name = "Budding Renewal",
        cost = "{2}{G}",
        type = "Sorcery",
        text = """
            $convoke
            Choose one —
            • Create a 2/2 green and white Elf Knight creature token with vigilance.
            • Destroy target artifact or enchantment.
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        Ability.Spell(Instructions(modes = modes(
            mode(create(creatureToken("Elf Knight", listOf(Color.Green, Color.White), 2, 2, listOf(Keyword.Vigilance)))),
            mode(destroy(target("permanent")), targets = listOf(slot("permanent", or(artifact, enchantment)))),
        ))),
    )

    // CR 702.51a, 702.51c: "each creature that convoked it" is each creature tapped to pay for it; CR 122.1a
    @Test
    fun veneratedLoxodon() = card(
        name = "Revered Loxodon",
        cost = "{4}{W}",
        type = "Creature — Elephant Cleric",
        pt = "4/4",
        text = """
            $convoke
            When this creature enters, put a +1/+1 counter on each creature that convoked it.
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        triggered(entersSelf, counters(Objects.PaidWith(ManaPaymentWay.TapCreatures, Objects.Self), 1)),
    )

    // CR 702.51a, 107.3a; CR 614.1c: it enters with X +1/+1 counters, X being the value announced for its cost
    @Test
    fun worldsoulColossus() = card(
        name = "Earthsoul Colossus",
        cost = "{X}{G}{W}",
        type = "Creature — Elemental",
        pt = "0/0",
        text = """
            $convoke
            This creature enters with X +1/+1 counters on it.
        """,
    ) parsesTo abilities(Keyword.Convoke, entersWith(p1p1, Value.CastX(of = Objects.Self)))
}
