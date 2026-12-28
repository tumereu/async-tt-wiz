package arcanum.parser.sets.ori

import arcanum.api.*
import arcanum.parser.OracleCard
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic Origins chunk 07: Equipment (CR 301.5, 702.6), regeneration (CR 701.19), prowess (CR 702.108) and scry (CR 701.22). */
class OriChunk07EquipProwessScryTest {
    private val equipped: Objects = Objects.AttachedTo(Objects.Self)
    private val equippedAttacks: Trigger = on(EventPattern.Attack(ObjectFilter.Is(equipped)))
    private fun equip(cost: String): Keyword = Keyword.Equip(manaCost(cost))
    private fun regenerate(objects: Objects): Step = doing(Effect.Action(KeywordAction.Regenerate(objects)))
    private val exileTop: Step = move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Zone.Exile, postBind = "exiled")

    /** [first], then a paragraph that also regenerates "each other creature you control" with spell mastery. */
    private fun regenerateTheOthersToo(name: String, first: String): OracleCard = card(
        name = name,
        cost = "{2}{B}",
        type = "Instant",
        text = """
            $first
            Spell mastery — If there are two or more instant and/or sorcery cards in your graveyard, also regenerate each other creature you control.
        """,
    )

    // CR 613.4c, 613.1f, 702.6a
    @Test
    fun pitBrawlersHarness() = card(
        name = "Pit Brawler's Harness",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+2 and has trample. (It can deal excess combat damage to the player or planeswalker it's attacking.)
            Equip {4} ({4}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(2, 2), has(Keyword.Trample), affects = equipped),
        equip("{4}"),
    )

    // CR 613.4c, 109.5: enchantments the Equipment's controller controls
    @Test
    fun helmOfTheVotaries() = card(
        name = "Helm of the Votaries",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+1 for each enchantment you control.
            Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(count(and(enchantment, you)), count(and(enchantment, you))), affects = equipped),
        equip("{1}"),
    )

    // CR 506.5 (attacks alone), 608.2c ("other": than "it", the equipped creature)
    @Test
    fun bannerOfTheLoneVanguard() {
        val it = Objects.EventObject(EventRole.Object)
        val others = count(and(not(ObjectFilter.Is(it)), creature, you))
        card(
            name = "Banner of the Lone Vanguard",
            cost = "{2}",
            type = "Artifact — Equipment",
            text = """
                Whenever equipped creature attacks alone, it gets +1/+1 until end of turn for each other creature you control.
                Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
            """,
        ) parsesTo abilities(
            triggered(on(EventPattern.Attack(ObjectFilter.Is(equipped), alone = true)), untilEndOfTurn(it, Mechanic.ModifyPowerToughness(others, others))),
            equip("{1}"),
        )
    }

    // CR 508.3a, 701.23a: the whole search is optional
    @Test
    fun swordOfTheWayfinder() = card(
        name = "Sword of the Wayfinder",
        cost = "{2}",
        type = "Legendary Artifact — Equipment",
        text = """
            Equipped creature gets +1/+1.
            Whenever equipped creature attacks, you may search your library for a basic land card, put it onto the battlefield tapped, then shuffle.
            Equip {2}
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = equipped),
        triggered(equippedAttacks, Step.May(listOf(
            search(basicLand()),
            move(Objects.Bound("found"), Zone.Battlefield, tapped = true),
            shuffle,
        ), player = Players.You)),
        equip("{2}"),
    )

    // CR 603.3d: "If you do" makes no reflexive trigger (CR 603.12 needs "when you do"), so the target is chosen as the ability is put on the Stack
    @Test
    fun balancedDirk() = card(
        name = "Balanced Dirk",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+0.
            Whenever equipped creature attacks, you may sacrifice this Equipment. If you do, this Equipment deals 2 damage to any target.
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(2, 0), affects = equipped),
        triggered(equippedAttacks,
            Step.Pay(cost(sacrificeSelf), payer = Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), damage(2, toAny)),
            targets = listOf(anyTarget)),
        equip("{2}"),
    )

    // CR 702.6a
    @Test
    fun oldCampaignersBlade() = card(
        name = "Old Campaigner's Blade",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+1.
            Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = equipped),
        equip("{1}"),
    )

    // CR 608.2c: "each other creature" is other than the target the paragraph before regenerates, which gets one shield (CR 701.19a), not two
    @Test
    fun murkyDabbling() = regenerateTheOthersToo("Murky Dabbling",
        "Regenerate target creature. Draw a card. (The next time the creature would be destroyed this turn, instead tap it, remove it from combat, and heal all damage on it.)",
    ) parsesTo abilities(
        spell(
            regenerate(target("creature")),
            draw(1),
            ifThen(spellMastery, regenerate(Objects.Each(and(not(ObjectFilter.Is(target("creature"))), creature, you)))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 608.2c: other than the group the paragraph before regenerates, as it was before that
    @Test
    fun gravewaxDabbling() = regenerateTheOthersToo("Gravewax Dabbling", "Regenerate each Zombie you control.") parsesTo abilities(
        spell(
            Step.Bind(Objects.Each(and(sub("Zombie"), you)), "group"),
            regenerate(Objects.Each(and(sub("Zombie"), you))),
            ifThen(spellMastery, regenerate(Objects.Each(and(not(ObjectFilter.Is(Objects.Bound("group"))), creature, you)))),
        ),
    )

    // CR 702.112a, 701.19a
    @Test
    fun sewerTroll() = card(
        name = "Sewer Troll",
        cost = "{1}{G}",
        type = "Creature — Troll",
        pt = "2/2",
        text = """
            Renown 1 (When this creature deals combat damage to a player, if it isn't renowned, put a +1/+1 counter on it and it becomes renowned.)
            {2}{G}: Regenerate this creature. (The next time this creature would be destroyed this turn, instead tap it, remove it from combat, and heal all damage on it.)
        """,
    ) parsesTo abilities(
        Keyword.Renown(1),
        activated(manaCost("{2}{G}"), regenerate(Objects.Self)),
    )

    // CR 702.108a, 400.7j ("that card" is the exiled card), 305.1 (play: a land too)
    @Test
    fun abbotOfEmberHold() = card(
        name = "Abbot of Ember Hold",
        cost = "{1}{R}",
        type = "Creature — Human Monk",
        pt = "2/1",
        text = """
            Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)
            When this creature enters, exile the top card of your library. Until end of turn, you may play that card.
        """,
    ) parsesTo abilities(
        Keyword.Prowess,
        triggered(entersSelf,
            exileTop,
            untilEndOfTurn(Objects.Bound("exiled"), Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You))),
    )

    // CR 702.108a, 510.2
    @Test
    fun marshFilcher() = card(
        name = "Marsh Filcher",
        cost = "{2}{U}",
        type = "Creature — Human Rogue",
        pt = "1/3",
        text = """
            Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)
            Whenever this creature deals combat damage to a player, draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Prowess,
        triggered(combatDamageToAPlayer, draw(1)),
    )

    // CR 508.1d
    @Test
    fun ringHallBully() = card(
        name = "Ring-Hall Bully",
        cost = "{1}{R}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = """
            Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)
            This creature attacks each combat if able.
        """,
    ) parsesTo abilities(
        Keyword.Prowess,
        static(Mechanic.MustAttack()),
    )

    // CR 702.9, 702.108a
    @Test
    fun ringwatchOwl() = card(
        name = "Ringwatch Owl",
        cost = "{3}{U}{U}",
        type = "Creature — Bird",
        pt = "3/3",
        text = """
            Flying (This creature can't be blocked except by creatures with flying or reach.)
            Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Prowess,
    )

    // CR 400.3 (its owner's library), 701.22a (you scry your own)
    @Test
    fun tetherToTheAether() = card(
        name = "Tether to the Aether",
        cost = "{2}{U}",
        type = "Sorcery",
        text = "Put target creature on top of its owner's library. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Library, position = 0), scry(1), targets = listOf(slot("creature", creature))),
    )

    // CR 118.12a, 207.2c: the scry doesn't depend on whether {3} was paid
    @Test
    fun consideredRebuff() = card(
        name = "Considered Rebuff",
        cost = "{2}{U}",
        type = "Instant",
        text = """
            Counter target spell unless its controller pays {3}.
            Spell mastery — If there are two or more instant and/or sorcery cards in your graveyard, scry 2. (To scry 2, look at the top two cards of your library, then put any number of them on the bottom and the rest on top in any order.)
        """,
    ) parsesTo abilities(
        spell(
            Step.Pay(manaCost("{3}"), payer = Players.ControllerOf(target("spell")), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(target("spell")))),
            targets = listOf(slot("spell", spellFilter)),
        ),
        spell(ifThen(spellMastery, scry(2))).copy(abilityWord = SPELL_MASTERY),
    )

    // CR 601.2f, 603.2
    @Test
    fun mindsagesSanctum() = card(
        name = "Mindsage's Sanctum",
        cost = "{3}{U}",
        type = "Enchantment",
        text = """
            Instant and sorcery spells you cast cost {1} less to cast.
            Whenever you cast an instant or sorcery spell, scry 1.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(or(instant, sorcery), spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
        triggered(youCast(or(instant, sorcery)), scry(1)),
    )

    // CR 115.4, 701.22a
    @Test
    fun stormcastJavelin() = card(
        name = "Stormcast Javelin",
        cost = "{3}{R}",
        type = "Sorcery",
        text = "Stormcast Javelin deals 3 damage to any target. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(damage(3, toAny), scry(1), targets = listOf(anyTarget)),
    )

    // CR 701.22a, 701.20a: the card on top after the scry is revealed, and stays there unless it's a creature card
    @Test
    fun leafwayEmpath() = card(
        name = "Leafway Empath",
        cost = "{3}{G}",
        type = "Creature — Elf Shaman",
        pt = "2/2",
        text = "When this creature enters, scry 2, then reveal the top card of your library. If it's a creature card, put it into your hand. " +
            "(To scry 2, look at the top two cards of your library, then put any number of them on the bottom and the rest on top in any order.)",
    ) parsesTo abilities(
        triggered(entersSelf,
            scry(2),
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
            ifThen(Condition.ObjectMatches(Objects.Bound("revealed"), creature), move(Objects.Bound("revealed"), Zone.Hand))),
    )

    // CR 608.2c, 119.3
    @Test
    fun consultTheBones() = card(
        name = "Consult the Bones",
        cost = "{2}{B}",
        type = "Sorcery",
        text = "Scry 2, then draw two cards. You lose 2 life. " +
            "(To scry 2, look at the top two cards of your library, then put any number of them on the bottom and the rest on top in any order.)",
    ) parsesTo abilities(
        spell(scry(2), draw(2), loseLife(2)),
    )

    // CR 700.4 (dies), 602.5b (activate only if)
    @Test
    fun echoesOfTheFallen() = card(
        name = "Echoes of the Fallen",
        cost = "{1}{B}",
        type = "Enchantment",
        text = """
            Whenever a creature dies, scry 1. (Look at the top card of your library. You may put that card on the bottom.)
            {4}{B}: Each opponent loses 2 life and you gain 2 life. Activate only if there are four or more creature cards in your graveyard.
        """,
    ) parsesTo abilities(
        triggered(dies(creature), scry(1)),
        activated(manaCost("{4}{B}"),
            loseLife(2, Players.Each(PlayerFilter.Opponent)),
            gainLife(2),
            rules = anyTime.copy(condition = Condition.Exists(inYourGraveyard(creature), atLeast = 4))),
    )

    // CR 602.1a, 701.22a
    @Test
    fun glyphedStarfish() = card(
        name = "Glyphed Starfish",
        cost = "{1}{U}",
        type = "Creature — Starfish",
        pt = "0/3",
        text = "{T}: Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        activated(cost(tap), scry(1)),
    )

    // CR 613.4c, 701.22a
    @Test
    fun colossussStrength() = card(
        name = "Colossus's Strength",
        cost = "{R}",
        type = "Instant",
        text = "Target creature gets +3/+1 until end of turn. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(pump(target("creature"), 3, 1), scry(1), targets = listOf(slot("creature", creature))),
    )
}
