package arcanum.parser.sets.xln

import arcanum.api.ActivationRules
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostPart
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Timing
import arcanum.api.Trigger
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.atOnce
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** XLN chunk 10: creature tokens with a keyword (CR 111.1, 111.4), damage to targets and to each of a kind (CR 120.3), creatures assigning
 * combat damage by toughness (CR 510.1c), and destroying targets and every creature of a kind (CR 701.8a). */
class XlnChunk10TokensDamageDestroyTest {
    private val vampire = creatureToken("Vampire", listOf(Color.White), 1, 1, listOf(Keyword.Lifelink))

    // ---- Tokens

    // CR 111.1, 111.4: the token's characteristics are defined by the spell; lifelink is its ability
    @Test
    fun summonsToTheBanquet() = card(
        name = "Summons to the Banquet",
        cost = "{2}{W}{B}",
        type = "Sorcery",
        text = "Create three 1/1 white Vampire creature tokens with lifelink.",
    ) parsesTo abilities(spell(create(vampire, n(3))))

    // CR 111.1
    @Test
    fun regentsLevy() = card(
        name = "Regent's Levy",
        cost = "{2}{W}",
        type = "Sorcery",
        text = "Create two 1/1 white Vampire creature tokens with lifelink.",
    ) parsesTo abilities(spell(create(vampire, n(2))))

    // CR 603.6a, 111.1
    @Test
    fun squireOfTheCrimsonOath() = card(
        name = "Squire of the Crimson Oath",
        cost = "{3}{W}",
        type = "Creature — Vampire Knight",
        pt = "3/2",
        text = "When this creature enters, create a 1/1 white Vampire creature token with lifelink.",
    ) parsesTo abilities(triggered(entersSelf, create(vampire)))

    // CR 601.2i, 603.2: a cast trigger on a spell's subtype; 702.11a: hexproof (its reminder text is no ability)
    @Test
    fun rootdeepShallows() = card(
        name = "Rootdeep Shallows",
        cost = "{2}{U}",
        type = "Enchantment",
        text = "Whenever you cast a Merfolk spell, create a 1/1 blue Merfolk creature token with hexproof. (A creature with hexproof can't be the target of spells or abilities your opponents control.)",
    ) parsesTo abilities(
        triggered(youCast(sub("Merfolk")), create(creatureToken("Merfolk", listOf(Color.Blue), 1, 1, listOf(Keyword.Hexproof)))),
    )

    // CR 603.4: an intervening "if" checked as it triggers and as it resolves; CR 118.3, 608.2c: "you may pay {2}. If you do" is an optional
    // payment the next sentence reads
    @Test
    fun fathomlineCorsairCaptain() = card(
        name = "Fathomline Corsair Captain",
        cost = "{1}{B}",
        type = "Creature — Human Pirate",
        pt = "2/1",
        text = """
            Menace
            Whenever this creature attacks, if you control another nontoken Pirate, you may pay {2}. If you do, create a 2/2 black Pirate creature token with menace.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(
            attacksSelf,
            Step.Pay(cost = cost(mana("{2}")), payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(create(creatureToken("Pirate", listOf(Color.Black), 2, 2, listOf(Keyword.Menace))))),
            interveningIf = Condition.Exists(and(another, not(token), sub("Pirate"), you), atLeast = 1),
        ),
    )

    // CR 508.3d, 603.2c: one or more attacking together trigger it once per declaration
    @Test
    fun ilsabetMorne() = card(
        name = "Ilsabet Morne, Dusk Herald",
        cost = "{2}{W}",
        type = "Legendary Creature — Vampire Cleric",
        pt = "2/2",
        text = "Whenever one or more nontoken Vampires you control attack, create a 1/1 white Vampire creature token with lifelink.",
    ) parsesTo abilities(
        triggered(Trigger.On(EventPattern.Attack(and(not(token), sub("Vampire"), you)), oneOrMore = true), create(vampire)),
    )

    // ---- Damage

    // CR 115.1, 120.3: "target opponent or planeswalker" is one target, a player or a planeswalker; "up to one" may be no target (CR 601.2c)
    @Test
    fun scorchingSkysAvatar() = card(
        name = "Scorching Sky's Avatar",
        cost = "{3}{R}{R}{R}",
        type = "Creature — Dinosaur Avatar",
        pt = "6/6",
        text = "When this creature enters, it deals 3 damage to target opponent or planeswalker and 3 damage to up to one target creature.",
    ) parsesTo abilities(
        triggered(entersSelf,
            atOnce(damage(3, Recipients(target = "opponent or planeswalker")), damage(3, toObjects(target("creature")))),
            targets = listOf(
                TargetSlot("opponent or planeswalker", TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Opponent),
                    min = n(1), max = n(1)),
                slot("creature", creature, min = 0),
            )),
    )

    // CR 115.1, 601.2c: zero, one or two targets, each dealt 1 damage
    @Test
    fun twinEmberShot() = card(
        name = "Twin Ember Shot",
        cost = "{R}",
        type = "Instant",
        text = "Twin Ember Shot deals 1 damage to each of up to two target creatures.",
    ) parsesTo abilities(
        spell(damage(1, toObjects(target("creatures"))), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )

    // CR 205.3a: "non-Pirate" is every creature without that subtype
    @Test
    fun blazingBroadside() = card(
        name = "Blazing Broadside",
        cost = "{2}{R}",
        type = "Instant",
        text = "Blazing Broadside deals 2 damage to each non-Pirate creature.",
    ) parsesTo abilities(spell(damage(2, toObjects(Objects.Each(and(not(sub("Pirate")), creature))))))

    // CR 602.2, 113.7a: the sacrificed creature still deals the damage (last known information)
    @Test
    fun emberShrineWarden() = card(
        name = "Ember Shrine Warden",
        cost = "{R}",
        type = "Creature — Elemental",
        pt = "1/1",
        text = """
            Menace
            {7}{R}, {T}, Sacrifice this creature: It deals 3 damage to each of up to two target creatures.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        activated(cost(mana("{7}{R}"), tap, sacrificeSelf), damage(3, toObjects(target("creatures"))),
            targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )

    // CR 602.1, 603.2, 701.26b: a cast trigger untaps it
    @Test
    fun sparkrigDeckhands() = card(
        name = "Sparkrig Deckhands",
        cost = "{2}{R}",
        type = "Creature — Goblin Pirate",
        pt = "0/5",
        text = """
            {T}: This creature deals 1 damage to each opponent.
            Whenever you cast a Pirate spell, untap this creature.
        """,
    ) parsesTo abilities(
        activated(cost(tap), damage(1, eachOpponent)),
        triggered(youCast(sub("Pirate")), untapIt(Objects.Self)),
    )

    // CR 603.2, 120.3: every creature but this one
    @Test
    fun frenziedSawtooth() = card(
        name = "Frenzied Sawtooth",
        cost = "{3}{R}{G}",
        type = "Creature — Dinosaur",
        pt = "5/5",
        text = """
            Trample
            When this creature enters, it deals 1 damage to each other creature.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(entersSelf, damage(1, toObjects(Objects.Each(and(another, creature))))),
    )

    // CR 120.3, 611.2a, 121.1: "that creature" is the target
    @Test
    fun goadOnward() = card(
        name = "Goad Onward",
        cost = "{R}",
        type = "Sorcery",
        text = """
            Goad Onward deals 1 damage to target creature you control. That creature gains trample until end of turn.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(damage(1, toObjects(target("creature"))), gains(target("creature"), Keyword.Trample), draw(1),
            targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 510.1c: each creature you control, whatever its power and toughness
    @Test
    fun bulwarkBrontosaur() = card(
        name = "Bulwark Brontosaur",
        cost = "{5}{G}{W}",
        type = "Creature — Dinosaur",
        pt = "4/6",
        text = "Each creature you control assigns combat damage equal to its toughness rather than its power.",
    ) parsesTo abilities(static(Mechanic.AssignsDamageByToughness, affects = Objects.Each(creatureYouControl)))

    // ---- Destroy

    // CR 701.8a, 506.4
    @Test
    fun radiantRetort() = card(
        name = "Radiant Retort",
        cost = "{4}{W}",
        type = "Instant",
        text = """
            Destroy target attacking creature.
            Draw a card.
        """,
    ) parsesTo abilities(spell(destroy(target("creature")), draw(1), targets = listOf(slot("creature", and(attacking, creature)))))

    // CR 701.8a, 115.1: one target, an artifact or an enchantment
    @Test
    fun sunderInHalves() = card(
        name = "Sunder in Halves",
        cost = "{2}{G}{G}",
        type = "Instant",
        text = """
            Destroy target artifact or enchantment.
            Draw a card.
        """,
    ) parsesTo abilities(spell(destroy(target("permanent")), draw(1), targets = listOf(slot("permanent", or(artifact, enchantment)))))

    // CR 701.8a, 608.2h: "its controller" is the land's controller as it last existed on the battlefield
    @Test
    fun seepingRot() = card(
        name = "Seeping Rot",
        cost = "{4}{B}",
        type = "Sorcery",
        text = "Destroy target land. Its controller loses 2 life.",
    ) parsesTo abilities(
        spell(destroy(target("land")), loseLife(2, Players.ControllerOf(target("land"))), targets = listOf(slot("land", land))),
    )

    // CR 701.8a, 120.3: the spell is the source; a creature planeswalker is one object and is dealt the damage once
    @Test
    fun cometOfAnnihilation() = card(
        name = "Comet of Annihilation",
        cost = "{5}{R}{R}",
        type = "Sorcery",
        text = "Destroy target land. Comet of Annihilation deals 20 damage to each creature and each planeswalker.",
    ) parsesTo abilities(
        spell(destroy(target("land")), damage(20, toObjects(Objects.Each(or(creature, planeswalker)))), targets = listOf(slot("land", land))),
    )

    // CR 118.3, 119.4: paying life is a cost; 602.5b: "Activate only during your turn"
    @Test
    fun ysolde() = card(
        name = "Ysolde, Slayer of Ravana",
        cost = "{3}{W}{B}",
        type = "Legendary Creature — Vampire Knight",
        pt = "4/4",
        text = """
            Vigilance, lifelink
            {T}, Pay 7 life: Destroy target nonland permanent. Activate only during your turn.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        Keyword.Lifelink,
        activated(cost(tap, CostPart.PayLife(n(7))), destroy(target("permanent")),
            targets = listOf(slot("permanent", and(nonland, permanentFilter))),
            rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You, condition = Condition.YourTurn)),
    )

    // CR 603.4, 601.2a: you cast it, from a hand you own (CR 400.3; xln fixes); 205.3a: every creature that isn't a Dinosaur
    @Test
    fun dawningSunsAvatar() = card(
        name = "Dawning Sun's Avatar",
        cost = "{5}{W}{W}{W}",
        type = "Creature — Dinosaur Avatar",
        pt = "7/7",
        text = "When this creature enters, if you cast it from your hand, destroy all non-Dinosaur creatures.",
    ) parsesTo abilities(
        triggered(entersSelf, destroy(Objects.Each(and(not(sub("Dinosaur")), creature))), interveningIf = Condition.CastFrom(Zone.Hand, Objects.Self, by = PlayerFilter.You, owner = PlayerFilter.You)),
    )

    // CR 701.8a, 205.3a
    @Test
    fun overTheGunwale() = card(
        name = "Over the Gunwale",
        cost = "{B}{B}",
        type = "Sorcery",
        text = "Destroy target non-Merfolk creature.",
    ) parsesTo abilities(spell(destroy(target("creature")), targets = listOf(slot("creature", and(not(sub("Merfolk")), creature)))))
}
