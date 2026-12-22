package arcanum.parser.sets.eld

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ELD chunk 14: a counterspell, token makers (also a Vehicle, a planeswalker, a token copy), damage spells and abilities, destroy spells; four Adventure cards. */
class EldChunk14CountersTokensDamageDestroyTest {
    private fun token(subtype: String, color: Color, vararg keywords: Ability) = creatureToken(subtype, listOf(color), 1, 1, keywords.toList())
    private val creatureOrPlaneswalkerSlot = slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker)))

    // CR 716.2 (Adventure), 702.9 (flying), 701.6 (counter), 202.3 (mana value)
    @Test
    fun hypnoticSprite() = cardFaces(Layout.Adventure,
        card(name = "Lulling Sprite", cost = "{U}{U}", type = "Creature — Faerie", pt = "2/1", text = "Flying",
        ) to abilities(Keyword.Flying),
        card(name = "Hushing Glare", cost = "{2}{U}", type = "Instant — Adventure",
            text = "Counter target spell with mana value 3 or less. (Then exile this card. You may cast the creature later from exile.)",
        ) to abilities(spell(doing(Effect.Counter(target("spell"))), targets = listOf(slot("spell", and(spellFilter, manaValue(Comparison.AtMost, 3)))))),
    )

    // CR 111.1 (token), 302.6/301.7 (Vehicle), 702.122 (crew)
    @Test
    fun enchantedCarriage() = card(
        name = "Gilded Wagon",
        cost = "{5}",
        type = "Artifact — Vehicle",
        pt = "4/4",
        text = """
            When this Vehicle enters, create two 1/1 white Mouse creature tokens.
            Crew 2 (Tap any number of creatures you control with total power 2 or more: This Vehicle becomes an artifact creature until end of turn.)
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(token("Mouse", Color.White), n(2))),
        Keyword.Crew(2),
    )

    // CR 111.1, 602.2 (activated ability), 121.1 (draw)
    @Test
    fun faerieFormation() = card(
        name = "Sprite Squadron",
        cost = "{4}{U}",
        type = "Creature — Faerie",
        pt = "5/4",
        text = """
            Flying
            {3}{U}: Create a 1/1 blue Faerie creature token with flying. Draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{3}{U}")), create(token("Faerie", Color.Blue, Keyword.Flying)), draw(1)),
    )

    // CR 111.1, 111.10 (a token's abilities), 306.5b/122.1 (loyalty counters), 114.1 (emblem), 603.7 (the token's own trigger), 205.3 (Garruk)
    @Test
    fun garrukCursedHuntsman() = card(
        name = "Wolfmaster Hexa",
        cost = "{4}{B}{G}",
        type = "Legendary Planeswalker — Garruk",
        loyalty = "5",
        text = """
            [0]: Create two 2/2 black and green Wolf creature tokens with "When this token dies, put a loyalty counter on each Garruk you control."
            [−3]: Destroy target creature. Draw a card.
            [−6]: You get an emblem with "Creatures you control get +3/+3 and have trample."
        """,
    ) parsesTo abilities(
        loyalty(0, create(creatureToken("Wolf", listOf(Color.Black, Color.Green), 2, 2, listOf(
            triggered(diesSelf, counters(Objects.Each(and(sub("Garruk"), you)), 1, CounterKind.Loyalty)))), n(2))),
        loyalty(-3, destroy(target("creature")), draw(1), targets = listOf(slot("creature", creature))),
        loyalty(-6, doing(Effect.CreateEmblem(listOf(static(pt(3, 3), has(Keyword.Trample), affects = Objects.Each(and(creature, you)))), Players.You))),
    )

    // CR 111.1, 716.2
    @Test
    fun lonesomeUnicorn() = cardFaces(Layout.Adventure,
        card(name = "Solitary Pegasus", cost = "{4}{W}", type = "Creature — Unicorn", pt = "3/3", text = "Vigilance",
        ) to abilities(Keyword.Vigilance),
        card(name = "Aid Arrives", cost = "{2}{W}", type = "Sorcery — Adventure",
            text = "Create a 2/2 white Knight creature token with vigilance. (Then exile this card. You may cast the creature later from exile.)",
        ) to abilities(spell(create(creatureToken("Knight", listOf(Color.White), 2, 2, listOf(Keyword.Vigilance))))),
    )

    // CR 111.1, 121.2 (the second draw each turn)
    @Test
    fun madRatter() = card(
        name = "Frantic Hatter",
        cost = "{3}{R}",
        type = "Creature — Goblin",
        pt = "1/2",
        text = "Whenever you draw your second card each turn, create two 1/1 black Rat creature tokens.",
    ) parsesTo abilities(triggered(drawSecondCard, create(token("Rat", Color.Black), n(2))))

    // CR 701.21 (sacrifice), 608.2c ("If you do"), 707.2 (a copy), 111.1 (a token copy)
    @Test
    fun sorcerersBroom() = card(
        name = "Wizard's Mop",
        cost = "{2}",
        type = "Artifact Creature — Spirit",
        pt = "2/1",
        text = "Whenever you sacrifice another permanent, you may pay {3}. If you do, create a token that's a copy of this creature.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Sacrifice(and(another, you))),
            Step.Pay(cost(mana("{3}")), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), create(TokenSpec.CopyOf(Objects.Self)))),
    )

    // CR 111.1, 601.2 (casting), 205.3m (Knight)
    @Test
    fun worthyKnight() = card(
        name = "Honorable Squire",
        cost = "{1}{W}",
        type = "Creature — Human Knight",
        pt = "2/2",
        text = "Whenever you cast a Knight spell, create a 1/1 white Human creature token.",
    ) parsesTo abilities(triggered(youCast(sub("Knight")), create(token("Human", Color.White))))

    // CR 702.3 (defender), 702.17 (reach), 120.3 (damage), 603.6a (enters), 701.26b (untap)
    @Test
    fun brimstoneTrebuchet() = card(
        name = "Cinder Catapult",
        cost = "{2}{R}",
        type = "Artifact Creature — Wall",
        pt = "1/3",
        text = """
            Defender, reach
            {T}: This creature deals 1 damage to each opponent.
            Whenever a Knight you control enters, untap this creature.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        Keyword.Reach,
        activated(cost(tap), damage(1, eachOpponent)),
        triggered(enters(and(sub("Knight"), you)), untapIt(Objects.Self)),
    )

    // CR 702.110 (menace), 107.4e (hybrid mana in an activation cost), 701.21 (sacrifice as a cost), 120.3
    @Test
    fun eliteHeadhunter() = card(
        name = "Veteran Bounty Hunter",
        cost = "{B/R}{B/R}{B/R}{B/R}",
        type = "Creature — Human Knight",
        pt = "2/3",
        text = """
            Menace (This creature can't be blocked except by two or more creatures.)
            {B/R}{B/R}{B/R}, Sacrifice another creature or an artifact: This creature deals 2 damage to target creature or planeswalker.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        // reaudit: "another" belongs to "creature" only, "an artifact" has its own article (CR 608.2c)
        activated(cost(mana("{B/R}{B/R}{B/R}"), sacrificeA(or(and(another, creature), artifact))), damage(2, toObjects(target("permanent"))),
            targets = listOf(creatureOrPlaneswalkerSlot)),
    )

    // CR 120.3, 121.2
    @Test
    fun irencragPyromancer() = card(
        name = "Cindermind Adept",
        cost = "{2}{R}",
        type = "Creature — Human Wizard",
        pt = "0/4",
        text = "Whenever you draw your second card each turn, this creature deals 3 damage to any target.",
    ) parsesTo abilities(triggered(drawSecondCard, damage(3, toAny), targets = listOf(anyTarget)))

    // CR 120.3, 506.2 (attacking and blocking creatures), 608.2h (the number counted as the spell resolves)
    @Test
    fun outflank() = card(
        name = "Flank Strike",
        cost = "{W}",
        type = "Instant",
        text = "Flank Strike deals damage to target attacking or blocking creature equal to the number of creatures you control.",
    ) parsesTo abilities(
        spell(damage(count(and(creature, you)), toObjects(target("creature"))),
            targets = listOf(slot("creature", and(or(attacking, ObjectFilter.HasStatus(Status.Blocking)), creature)))),
    )

    // CR 120.3, 608.2c (damage dealt this way), 701.21 (sacrifice)
    @Test
    fun redcapMelee() = card(
        name = "Goblin Skirmish",
        cost = "{R}",
        type = "Instant",
        text = "Goblin Skirmish deals 4 damage to target creature or planeswalker. If a nonred permanent is dealt damage this way, you sacrifice a land.",
    ) parsesTo abilities(
        spell(
            Step.Do(Effect.DealDamage(Recipients(objects = target("permanent")), n(4), Objects.Self, bind = "dealt")),
            ifThen(Condition.And(listOf(Condition.Compare(Value.Bound("dealt"), Comparison.AtLeast, n(1)),
                Condition.ObjectMatches(target("permanent"), and(not(ObjectFilter.OfColor(Color.Red)), permanentFilter)))),
                Step.Choose(Choice.Objects(and(land, you), n(1), n(1)), bind = "sacrificed", chooser = Players.You),
                    doing(Effect.Sacrifice(Objects.Bound("sacrificed")))),
            targets = listOf(creatureOrPlaneswalkerSlot),
        ),
    )

    // CR 716.2, 701.8 (destroy), 301 (artifact)
    @Test
    fun emberethShieldbreaker() = cardFaces(Layout.Adventure,
        card(name = "Hearthguard Breaker", cost = "{1}{R}", type = "Creature — Human Knight", pt = "2/1",
        ) to abilities(),
        card(name = "Smash Display", cost = "{R}", type = "Sorcery — Adventure",
            text = "Destroy target artifact. (Then exile this card. You may cast the creature later from exile.)",
        ) to abilities(spell(destroy(target("artifact")), targets = listOf(slot("artifact", artifact)))),
    )

    // CR 716.2, 701.8, 205.3 (Giant: "non-Giant" excludes creatures with that subtype)
    @Test
    fun realmCloakedGiant() = cardFaces(Layout.Adventure,
        card(name = "Cloud-Veiled Titan", cost = "{5}{W}{W}", type = "Creature — Giant", pt = "7/7", text = "Vigilance",
        ) to abilities(Keyword.Vigilance),
        card(name = "Clear the Field", cost = "{3}{W}{W}", type = "Sorcery — Adventure",
            text = "Destroy all non-Giant creatures. (Then exile this card. You may cast the creature later from exile.)",
        ) to abilities(spell(destroy(Objects.Each(and(not(sub("Giant")), creature))))),
    )

    // CR 700.2 (modal spell), 701.8, 701.13 (exile), 404 (graveyard)
    @Test
    fun returnToNature() = card(
        name = "Return to Soil",
        cost = "{1}{G}",
        type = "Instant",
        text = """
            Choose one —
            • Destroy target artifact.
            • Destroy target enchantment.
            • Exile target card from a graveyard.
        """,
    ) parsesTo abilities(
        modal(
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
            mode(destroy(target("enchantment")), targets = listOf(slot("enchantment", enchantment))),
            mode(move(target("card"), Zone.Exile, postBind = "exiled"), targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard))))),
        ),
    )
}
