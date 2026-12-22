package arcanum.parser.sets.eld

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.none
import arcanum.parser.cube.whenThisEnters
import kotlin.test.Test

/** ELD chunk 16: counters from sacrifice and death triggers, a cast trigger on creature spells with an Adventure, a sacrifice-another-permanent trigger,
 * a named-card search of library and/or graveyard, characteristic-defining power and toughness, tap and untap, and six Adventure cards. */
class EldChunk16CountersSacrificeSearchSetPtTapTest {
    private val thatCreature = Objects.EventObject(EventRole.Object)

    // CR 602.1, 701.21a (sacrifice as a cost), 122.1; "another" binds to the creature only (the Noble is no artifact)
    @Test
    fun malevolentNoble() = card(name = "Wicked Courtier", cost = "{1}{B}", type = "Creature — Human Noble", pt = "2/2", text = """
            {2}, Sacrifice an artifact or another creature: Put a +1/+1 counter on this creature.
        """) parsesTo abilities(
        activated(cost(mana("{2}"), sacrificeA(or(artifact, and(another, creature)))), counters(Objects.Self)),
    )

    // CR 716.2 (Adventure), 122.1, 115.1 (target)
    @Test
    fun tuinvaleTreefolk() = cardFaces(Layout.Adventure,
        card(name = "Barrowdell Treefolk", cost = "{5}{G}", type = "Creature — Treefolk Druid", pt = "6/5") to none,
        card(name = "Oaken Gift", cost = "{3}{G}", type = "Sorcery — Adventure", text = "Put two +1/+1 counters on target creature.") to abilities(
            spell(counters(target("creature"), 2), targets = listOf(slot("creature", creature))),
        ),
    )

    // CR 700.4 (dies), 603.10a (leaves-the-battlefield look back), 205.3m (Knight), 122.1
    @Test
    fun venerableKnight() = card(name = "Veteran Squire", cost = "{W}", type = "Creature — Human Knight", pt = "2/1", text = """
            When this creature dies, put a +1/+1 counter on target Knight you control.
        """) parsesTo abilities(
        triggered(diesSelf, counters(target("Knight")), targets = listOf(slot("Knight", and(sub("Knight"), you)))),
    )

    // CR 601.2i/603.2 (cast trigger), 716.2 (a card that has an Adventure), 122.1
    @Test
    fun wandermare() = card(name = "Foalmare", cost = "{1}{G}{W}", type = "Creature — Horse", pt = "3/3", text = """
            Whenever you cast a creature spell that has an Adventure, put a +1/+1 counter on this creature. (It doesn't need to have gone on the adventure first.)
        """) parsesTo abilities(
        triggered(youCast(and(creature, spellFilter, ObjectFilter.HasAdventure)), counters(Objects.Self)),
    )

    // CR 716.2, 701.21a (sacrifice), 603.12 (reflexive trigger), 111.1 (tokens), 205.3m; reaudit2: the reflexive trigger only if it was
    // sacrificed (CR 603.12)
    @Test
    fun flaxenIntruder() = cardFaces(Layout.Adventure,
        card(name = "Gloomy Intruder", cost = "{G}", type = "Creature — Human Berserker", pt = "1/2", text = """
            Whenever this creature deals combat damage to a player, you may sacrifice it. When you do, destroy target artifact or enchantment.
        """) to abilities(
            triggered(combatDamageToAPlayer,
                Step.May(listOf(Step.Do(Effect.Sacrifice(Objects.Self, postBind = "done this way", by = Players.You)),
                    Step.If(Condition.NonEmpty("done this way"), then = listOf(
                        reflexive(destroy(target("permanent")), targets = listOf(slot("permanent", or(artifact, enchantment))))))), Players.You)),
        ),
        card(name = "Welcome Hearth", cost = "{5}{G}{G}", type = "Sorcery — Adventure", text = "Create three 2/2 green Bear creature tokens.") to abilities(
            spell(create(creatureToken("Bear", listOf(Color.Green), 2, 2), n(3))),
        ),
    )

    // CR 701.21a (sacrifice is choosing a permanent you control), 603.2, 122.1, 121.1; one ability with two trigger events
    @Test
    fun korvoldFaeCursedKing() = card(name = "Korval, Fae-Cursed Queen", cost = "{2}{B}{R}{G}", type = "Legendary Creature — Dragon Noble", pt = "4/4", text = """
            Flying
            Whenever Korval enters or attacks, sacrifice another permanent.
            Whenever you sacrifice a permanent, put a +1/+1 counter on Korval and draw a card.
        """) parsesTo abilities(
        Keyword.Flying,
        triggered(entersOrAttacksSelf,
            Step.Choose(Choice.Objects(and(another, permanentFilter, you), n(1), n(1)), bind = "sacrificed", chooser = Players.You),
            Step.Do(Effect.Sacrifice(Objects.Bound("sacrificed")))),
        triggered(on(EventPattern.Sacrifice(you)), counters(Objects.Self), draw(1)),
    )

    // CR 701.23a (search library and/or graveyard), 701.23b, 701.24a (shuffle after searching the library), 400.7
    @Test
    fun rowansStalwarts() = card(name = "Quillan's Stalwarts", cost = "{4}{R}", type = "Creature — Human Knight", pt = "5/2", text = """
            When this creature enters, you may search your library and/or graveyard for a card named Quillan, Brave Spellsmith, reveal it, and put it into your hand. If you search your library this way, shuffle.
        """) parsesTo abilities(
        triggered(entersSelf,
            Step.May(listOf(
                doing(Effect.Search(Players.You, ObjectFilter.Named("Quillan, Brave Spellsmith"), max = n(1), reveal = true,
                    zones = listOf(Zone.Library, Zone.Graveyard), bind = "found", searcher = Players.You, zonesChosen = true)),
                move(Objects.Bound("found"), Zone.Hand),
                ifThen(Condition.Searched("found", Zone.Library), shuffle)), Players.You)),
    )

    // CR 716.2, 604.3 and 208.3 (a characteristic-defining power and toughness), 701.23, 701.24a
    @Test
    fun beanstalkGiant() = cardFaces(Layout.Adventure,
        card(name = "Sprout Giant", cost = "{6}{G}", type = "Creature — Giant", pt = "*/*", text = """
            Sprout Giant's power and toughness are each equal to the number of lands you control.
        """) to abilities(
            static(Mechanic.SetPowerToughness(count(and(land, you)), count(and(land, you))), characteristicDefining = true),
        ),
        card(name = "Sprout Footsteps", cost = "{2}{G}", type = "Sorcery — Adventure", text = "Search your library for a basic land card, put it onto the battlefield, then shuffle.") to abilities(
            spell(search(basicLand()), move(Objects.Bound("found"), Zone.Battlefield), shuffle),
        ),
    )

    // CR 604.3, 208.3 (power set by a characteristic-defining ability; toughness printed), "artifacts and/or enchantments" is one count
    @Test
    fun shamblingSuit() = card(name = "Patchwork Suit", cost = "{3}", type = "Artifact Creature — Construct", pt = "*/3", text = """
            Patchwork Suit's power is equal to the number of artifacts and/or enchantments you control.
        """) parsesTo abilities(
        static(Mechanic.SetPowerToughness(count(and(or(artifact, enchantment), you)), null), characteristicDefining = true),
    )

    // CR 604.3 (characteristic-defining power: cards in hand), 121.1, 601.2f (spells that target this creature cost {2} more)
    @Test
    fun syrElenora() = card(name = "Syr Elwen, the Keen", cost = "{3}{U}{U}", type = "Legendary Creature — Human Knight", pt = "*/4", text = """
            Syr Elwen's power is equal to the number of cards in your hand.
            When Syr Elwen enters, draw a card.
            Spells your opponents cast that target Syr Elwen cost {2} more to cast.
        """) parsesTo abilities(
        Ability.Static(listOf(Mechanic.SetPowerToughness(count(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))), null)),
            affects = Affected.Objects(Objects.Self), characteristicDefining = true),
        triggered(entersSelf, draw(1)),
        static(Mechanic.CostChange(
            ObjectFilter.And(listOf(ObjectFilter.Category(ObjectCategory.Spell), ObjectFilter.ControlledBy(PlayerFilter.Opponent), ObjectFilter.Targets(objects = Objects.Self))),
            CostChange.More(ManaCost.parse("{2}")!!, n(1)))),
    )

    // CR 716.2, 701.26a (tap), 702.9 (flying), 115.1 ("up to two" targets)
    @Test
    fun ardenvaleTactician() = cardFaces(Layout.Adventure,
        card(name = "Dawnwatch Tactician", cost = "{1}{W}{W}", type = "Creature — Human Knight", pt = "2/3", text = "Flying") to abilities(Keyword.Flying),
        card(name = "Dizzy Swoop", cost = "{1}{W}", type = "Instant — Adventure", text = "Tap up to two target creatures.") to abilities(
            spell(tapIt(target("creatures")), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
        ),
    )

    // CR 716.2, 602.5 (activated ability with {T}), 701.26a, 701.8a (destroy), 208.1 (power 4 or greater)
    @Test
    fun giantKiller() = cardFaces(Layout.Adventure,
        card(name = "Giant Slayer", cost = "{W}", type = "Creature — Human Peasant", pt = "1/2", text = "{1}{W}, {T}: Tap target creature.") to abilities(
            activated(cost(mana("{1}{W}"), tap), tapIt(target("creature")), targets = listOf(slot("creature", creature))),
        ),
        card(name = "Chop Up", cost = "{2}{W}", type = "Instant — Adventure", text = "Destroy target creature with power 4 or greater.") to abilities(
            spell(destroy(target("creature")), targets = listOf(slot("creature", and(creature, power(Comparison.AtLeast, 4))))),
        ),
    )

    // CR 716.2, 510.2 (combat damage), 502.3 (doesn't untap during its controller's next untap step), 701.26a
    @Test
    fun queenOfIce() = cardFaces(Layout.Adventure,
        card(name = "Queen of Frost", cost = "{2}{U}", type = "Creature — Human Noble Wizard", pt = "2/3", text = """
            Whenever this creature deals combat damage to a creature, tap that creature. It doesn't untap during its controller's next untap step.
        """) to abilities(
            triggered(on(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(objects = creature), combat = true)),
                tapIt(thatCreature),
                Step.Do(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(thatCreature),
                    Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(thatCreature))))),
        ),
        card(name = "Rage of Summer", cost = "{1}{U}", type = "Sorcery — Adventure", text = "Tap target creature. It doesn't untap during its controller's next untap step.") to abilities(
            spell(tapIt(target("creature")),
                Step.Do(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                    Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creature"))))),
                targets = listOf(slot("creature", creature))),
        ),
    )

    // CR 701.26b (untap), 115.1 (target an artifact or creature you control)
    @Test
    fun corridorMonitor() = card(name = "Gallery Warden", cost = "{1}{U}", type = "Artifact Creature — Construct", pt = "1/4", text = """
            When this creature enters, untap target artifact or creature you control.
        """) parsesTo abilities(
        whenThisEnters(untapIt(target("permanent")), targets = listOf(slot("permanent", and(or(artifact, creature), you)))),
    )
}
