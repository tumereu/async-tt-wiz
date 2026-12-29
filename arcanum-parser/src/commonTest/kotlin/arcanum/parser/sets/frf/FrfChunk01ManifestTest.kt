package arcanum.parser.sets.frf

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.DamageOccurrence
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** FRF chunk 01: manifest (CR 701.40), and instructions about the card just manifested. */
class FrfChunk01ManifestTest {
    /** "it becomes an Aura with enchant creature" (CR 611.2a: no duration), then "manifest ... and attach this enchantment to it". */
    private val becomesAuraOnManifested: Array<Step> = arrayOf(
        doing(Effect.ApplyMechanics(listOf(Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Aura")))), has(enchant(creature))),
            Affected.Objects(Objects.Self), Duration.Indefinitely)),
        manifest(bind = "manifested"),
        doing(Effect.Attach(Objects.Self, toObjects(manifested))),
    )

    /** "Exile [objects] in a face-down pile, shuffle that pile, then manifest those cards." (CR 701.24a, 701.40a) */
    private fun manifestPile(objects: Objects): Array<Step> = arrayOf(
        doing(Effect.Move(objects, Destination(Zone.Exile, faceDown = true, randomOrder = true), postBind = "exiled", arrivedOnly = true)),
        doing(Effect.Action(KeywordAction.Manifest(Value.Count(Objects.Bound("exiled")), cards = Objects.Bound("exiled")))),
    )

    // CR 611.2a, 303.4j, 701.3a: "it" that the enchantment is attached to is the manifested creature
    @Test
    fun shroudOfHushedSkies() = card(
        name = "Shroud of Hushed Skies",
        cost = "{1}{U}{U}",
        type = "Enchantment",
        text = """
            When this enchantment enters, it becomes an Aura with enchant creature. Manifest the top card of your library and attach this enchantment to it. $MANIFEST_TEXT
            Enchanted creature has flying and hexproof.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, *becomesAuraOnManifested),
        static(has(Keyword.Flying, Keyword.Hexproof), affects = enchanted),
    )

    @Test
    fun shroudOfKindledDawn() = card(
        name = "Shroud of Kindled Dawn",
        cost = "{1}{W}{W}",
        type = "Enchantment",
        text = """
            When this enchantment enters, it becomes an Aura with enchant creature. Manifest the top card of your library and attach this enchantment to it. $MANIFEST_TEXT
            Enchanted creature has flying and lifelink.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, *becomesAuraOnManifested),
        static(has(Keyword.Flying, Keyword.Lifelink), affects = enchanted),
    )

    @Test
    fun shroudOfBoilingBlood() = card(
        name = "Shroud of Boiling Blood",
        cost = "{2}{R}{R}",
        type = "Enchantment",
        text = """
            When this enchantment enters, it becomes an Aura with enchant creature. Manifest the top card of your library and attach this enchantment to it. $MANIFEST_TEXT
            Enchanted creature has double strike. (It deals both first-strike and regular combat damage.)
        """,
    ) parsesTo abilities(
        triggered(entersSelf, *becomesAuraOnManifested),
        static(has(Keyword.DoubleStrike), affects = enchanted),
    )

    // CR 608.2c: "it" is the manifested permanent, not the spell
    @Test
    fun wrathfulUnfurling() = card(
        name = "Wrathful Unfurling",
        cost = "{4}{R}",
        type = "Sorcery",
        text = "Manifest the top card of your library, then put two +1/+1 counters on it. $MANIFEST_TEXT",
    ) parsesTo abilities(
        spell(manifest(bind = "manifested"), counters(manifested, 2)),
    )

    @Test
    fun tendingTheShapeless() = card(
        name = "Tending the Shapeless",
        cost = "{3}{G}",
        type = "Sorcery",
        text = "Manifest the top card of your library, then put a +1/+1 counter on it. $MANIFEST_TEXT",
    ) parsesTo abilities(
        spell(manifest(bind = "manifested"), counters(manifested)),
    )

    // CR 107.3a: X as announced; CR 608.2c: on the manifested permanent (it used to read as the spell itself)
    @Test
    fun cryOfTheDeepWilds() = card(
        name = "Cry of the Deep Wilds",
        cost = "{X}{G}{G}",
        type = "Sorcery",
        text = "Manifest the top card of your library, then put X +1/+1 counters on it. $MANIFEST_TEXT",
    ) parsesTo abilities(
        spell(manifest(bind = "manifested"), counters(manifested, Value.Announced("X")), announced = listOf("X")),
    )

    // CR 701.24a: a shuffled face-down pile of the target player's creature cards; CR 701.40a: manifested by you
    @Test
    fun pressTheNamelessDead() = card(
        name = "Press the Nameless Dead",
        cost = "{5}{B}{B}",
        type = "Sorcery",
        text = "Exile all creature cards from target player's graveyard in a face-down pile, shuffle that pile, then manifest those cards. $MANIFEST_TEXT",
    ) parsesTo abilities(
        spell(
            *manifestPile(Objects.Each(and(creature, inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player")))))),
            targets = listOf(targetPlayer),
        ),
    )

    // CR 701.24a, 701.40a: this creature and the top card of your library, exiled together
    @Test
    fun twinmaskDisciple() = card(
        name = "Twinmask Disciple",
        cost = "{2}{U}",
        type = "Creature — Human Monk",
        pt = "2/3",
        text = """
            This creature can't be blocked as long as you control no other creatures.
            When this creature deals combat damage to a player, exile it and the top card of your library in a face-down pile, shuffle that pile, then manifest those cards. $MANIFEST_TEXT
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeBlocked, condition = Condition.Not(Condition.Exists(and(another, creature, you), atLeast = 1))),
        triggered(combatDamageToAPlayer, *manifestPile(Objects.Union(listOf(Objects.Self, Objects.LibraryCards(Players.You, n(1), fromTop = true))))),
    )

    // CR 608.2h: the controller the exiled creature had; CR 701.40a, 110.2a: that player manifests their own top card
    @Test
    fun foldTheWakingWorld() = card(
        name = "Fold the Waking World",
        cost = "{1}{U}",
        type = "Instant",
        text = "Exile target creature. Its controller manifests the top card of their library. (That player puts the top card of their library onto the battlefield face down as a 2/2 creature. If it's a creature card, it can be turned face up any time for its mana cost.)",
    ) parsesTo abilities(
        spell(
            move(target("creature"), Zone.Exile),
            Step.ForEach(Each.Players(Players.ControllerOf(target("creature"))), "player", listOf(manifest()), together = true),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 608.2d: the card, then top or bottom, chosen as it resolves; CR 608.2c: only if there is another card
    @Test
    fun inscribeAStranger() {
        val other = Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen"))
        card(
            name = "Inscribe a Stranger",
            cost = "{2}{U}",
            type = "Sorcery",
            text = "Look at the top two cards of your library. Manifest one of those cards, then put the other on the top or bottom of your library. $MANIFEST_TEXT",
        ) parsesTo abilities(
            spell(
                doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(2), fromTop = true), Players.You, bind = "seen")),
                Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
                doing(Effect.Action(KeywordAction.Manifest(n(1), cards = Objects.Bound("chosen")))),
                ifThen(Condition.ObjectMatches(other, inZone(Zone.Library)),
                    Step.Choose(Choice.Option(listOf("top", "bottom")), bind = "position", chooser = Players.You),
                    ifThen(Condition.Chose("position", "top"), move(other, Zone.Library, position = 0), otherwise = listOf(move(other, Zone.Library, position = -1)))),
            ),
        )
    }

    // CR 603.2c: once however many blocking creatures it deals damage to
    @Test
    fun dunehornCrusher() = card(
        name = "Dunehorn Crusher",
        cost = "{5}{G}{G}",
        type = "Creature — Beast",
        pt = "6/6",
        text = "Whenever this creature deals combat damage to one or more blocking creatures, manifest the top card of your library. $MANIFEST_THE_TOP_TEXT",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.Damage(ObjectFilter.Is(Objects.Self),
            RecipientFilter(objects = and(ObjectFilter.HasStatus(Status.Blocking), creature)), combat = true, per = DamageOccurrence.Source))), manifest()),
    )

    // CR 701.40e
    @Test
    fun mistbornWaylay() = card(
        name = "Mistborn Waylay",
        cost = "{3}{G}{U}",
        type = "Instant",
        text = "Manifest the top two cards of your library. $MANIFEST_TEXT",
    ) parsesTo abilities(
        spell(manifest(2)),
    )

    // CR 708.8: any permanent you control turned face up, whatever turned it; the creatures are counted as the ability resolves (CR 608.2h)
    @Test
    fun doctrineOfHiddenFaces() = card(
        name = "Doctrine of Hidden Faces",
        cost = "{1}{W}",
        type = "Enchantment",
        text = """
            Whenever a permanent you control is turned face up, you gain 1 life for each creature you control.
            {3}{W}: Manifest the top card of your library. $MANIFEST_THE_TOP_TEXT
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.TurnedFaceUp(and(permanentFilter, you))), doing(Effect.GainLife(Players.You, count(creatureYouControl)))),
        activated(manaCost("{3}{W}"), manifest()),
    )

    // CR 701.21a: a cost's sacrifice is of a creature you control, so the filter doesn't say it
    @Test
    fun kherunBloodPriest() = card(
        name = "Kherun Blood Priest",
        cost = "{B}",
        type = "Creature — Human Cleric",
        pt = "0/2",
        text = "{1}{B}, {T}, Sacrifice another creature: Manifest the top card of your library. (Put that card onto the battlefield face down as a 2/2 creature. Turn it face up any time for its mana cost if it's a creature card.)",
    ) parsesTo abilities(
        activated(cost(mana("{1}{B}"), tap, sacrificeA(and(another, creature))), manifest()),
    )

    @Test
    fun beckonASpirit() = card(
        name = "Beckon a Spirit",
        cost = "{1}{W}",
        type = "Sorcery",
        text = "Manifest the top card of your library. $MANIFEST_THE_TOP_TEXT",
    ) parsesTo abilities(
        spell(manifest()),
    )

    @Test
    fun marshrotEnvoy() = card(
        name = "Marshrot Envoy",
        cost = "{1}{B}",
        type = "Creature — Zombie Warrior",
        pt = "1/1",
        text = "When this creature dies, manifest the top card of your library. (Put that card onto the battlefield face down as a 2/2 creature. Turn it face up any time for its mana cost if it's a creature card.)",
    ) parsesTo abilities(
        triggered(diesSelf, manifest()),
    )

    // CR 611.2c: the creatures face up and nontoken as it resolves; the granted ability's "you" is their controller (CR 109.5)
    @Test
    fun hollowgroveColossus() = card(
        name = "Hollowgrove Colossus",
        cost = "{3}{G}{G}",
        type = "Creature — Elemental",
        pt = "4/4",
        text = """
            At the beginning of your end step, manifest the top card of your library. $MANIFEST_THE_TOP_TEXT
            Sacrifice this creature: Until end of turn, face-up nontoken creatures you control gain "When this creature dies, manifest the top card of your library."
        """,
    ) parsesTo abilities(
        triggered(yourEndStep, manifest()),
        activated(cost(sacrificeSelf), untilEndOfTurn(Objects.Each(and(not(faceDown), not(token), creature, you)), has(triggered(diesSelf, manifest())))),
    )
}
