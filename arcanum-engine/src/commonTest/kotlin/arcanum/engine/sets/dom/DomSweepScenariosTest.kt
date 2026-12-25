package arcanum.engine.sets.dom

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test

/**
 * DOM sweep, played: siblings of the set's engine and parser fixes, each with an invented card: a kicker condition judged on the permanent
 * for a token copy of a kicked creature (kicked isn't copied), "a white instant or sorcery spell causes you to gain life" for a copy of the
 * spell and for an opponent's spell, an ability that names this card's zone in a static condition (it works there only), a loss of all
 * other abilities listed between gains, and "it" after creating one token in a spell (the token, not the spell or an earlier card).
 */
class DomSweepScenariosTest {
    private val skitter = Cards.invent("Cinderskitter Sweepling", "{3}{R}", "Creature — Elemental", """
        Kicker {R} (You may pay an additional {R} as you cast this spell.)
        At the beginning of the end step, if this creature wasn't kicked, sacrifice it.
    """, "5/3")
    private val scholar = Cards.invent("Kicklore Scholar", "{1}{U}", "Creature — Human Wizard", """
        Kicker {1} (You may pay an additional {1} as you cast this spell.)
        When this creature enters, if it was kicked, draw a card.
    """, "1/1")
    private val mirror = Cards.invent("Mirrorcast Likeness", "{U}", "Sorcery", "Create a token that's a copy of target creature you control.")

    // CR 707.2, 702.33d, 603.4: whether a permanent was kicked is not a copiable value: the token copy of a kicked creature wasn't kicked, so
    // its own end step trigger sacrifices it, while the kicked original stays
    @Test
    fun aTokenCopyOfAKickedCreatureWasntKicked() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(skitter, mirror)
        alice.casts(skitter, kicked = 1)
        resolveAll()
        alice.castsWithoutCosts(mirror, target = skitter)
        resolveAll()
        expect { alice.battlefield.names.count { it == skitter } shouldBe 2 }
        advanceTo(TurnStep.End)
        playOut()
        expect {
            alice.battlefield has skitter
            alice.battlefield.names.count { it == skitter } shouldBe 1
        }
    }

    // CR 707.2, 603.4: the token copy enters, its "if it was kicked" is false (it wasn't cast at all), so only the kicked original draws
    @Test
    fun aTokenCopyOfAKickedCreatureDoesntDrawForItsKicker() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.library("Island", "Island", "Island")
        alice.hand(scholar, mirror)
        alice.casts(scholar, kicked = 1)
        resolveAll()
        expect { state.player(alice.id).hand.size shouldBe 2 }
        alice.castsWithoutCosts(mirror, target = scholar)
        resolveAll()
        expect { state.player(alice.id).hand.size shouldBe 1 }
    }

    private val sunpyre = Cards.invent("Dawnpyre Sweep Cleric", "{R}{W}", "Legendary Creature — Minotaur Cleric",
        "Whenever a white instant or sorcery spell causes you to gain life, this creature deals 3 damage to target creature or player.", "4/6")
    private val balm = Cards.invent("Sunbalm Draught", "{W}", "Instant", "You gain 3 life.")
    private val echo = Cards.invent("Sweepwake Echo", "{U}{U}", "Instant", "Copy target instant or sorcery spell. You may choose new targets for the copy.")
    private val tithe = Cards.invent("Shared Sunbalm", "{1}{W}", "Instant", "Each player gains 2 life.")

    // CR 707.10, 119.9: a copy of a white instant is a white instant spell, and its gain is caused by it, so the trigger sees both gains
    @Test
    fun aCopyOfAWhiteInstantCausesTheGainToo() = scenario {
        alice.battlefield(sunpyre)
        alice.hand(balm, echo)
        alice.castsWithoutCosts(balm)
        alice.castsWithoutCosts(echo, target = balm)
        resolve()
        resolveAll()
        targets("bob")
        resolveAll()
        targets("bob")
        resolveAll()
        expect {
            alice.life shouldBe 26
            bob.life shouldBe 14
        }
    }

    // CR 119.9, 603.2: "causes you to gain life" asks only what made the gain: an opponent's white instant making each player gain life
    // triggers it too (3 players)
    @Test
    fun anOpponentsWhiteInstantMakingYouGainLifeTriggersIt() = scenario(players = 3) {
        alice.battlefield(sunpyre)
        bob.hand(tithe)
        alice.passes()
        bob.castsWithoutCosts(tithe)
        resolveAll()
        targets("carol")
        resolveAll()
        expect {
            alice.life shouldBe 22
            bob.life shouldBe 22
            carol.life shouldBe 19
        }
    }

    private val anger = Cards.invent("Smolderwrath Shade", "{3}{R}", "Creature — Incarnation", """
        Haste
        As long as this card is in your graveyard and you control a Mountain, creatures you control have haste.
    """, "2/2")
    private val ox = Cards.invent("Sweep Pasture Ox", "{1}{W}", "Creature — Ox", "", "2/2")

    // CR 113.6b, 611.3a: the ability names the zone it works in: from the graveyard, with a Mountain, the creatures have haste
    @Test
    fun angerInTheGraveyardWithAMountainGivesHaste() = scenario {
        alice.battlefield("Mountain", ox)
        alice.graveyard(anger)
        expect { ox hasKeyword Keyword.Haste.kind }
    }

    // CR 113.6b: on the battlefield the graveyard ability doesn't work (the creature keeps its own haste)
    @Test
    fun angerOnTheBattlefieldGivesNoHaste() = scenario {
        alice.battlefield("Mountain", ox, anger)
        expect {
            ox lacksKeyword Keyword.Haste.kind
            anger hasKeyword Keyword.Haste.kind
        }
    }

    // CR 113.6b, 109.5: "you control a Mountain" is the card's owner's Mountains: another player's Mountain doesn't count (3 players)
    @Test
    fun angerInTheGraveyardWithoutItsOwnersMountainGivesNoHaste() = scenario(players = 3) {
        alice.battlefield(ox)
        alice.graveyard(anger)
        bob.battlefield("Mountain")
        expect { ox lacksKeyword Keyword.Haste.kind }
    }

    private val hush = Cards.invent("Hushing Shackle Sweep", "{1}{U}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +1/+1, loses all other abilities, and has first strike.
    """)
    private val flier = Cards.invent("Sweepwind Drake", "{2}{U}", "Creature — Drake", "Flying, vigilance", "2/2")

    // CR 613.1f, 613.7: one effect's gains and loss in layer 6, the loss listed between them: the abilities the effect grants are kept
    // ("other"), its creature's own are lost (the sibling of Deep Freeze's wording with a P/T change first)
    @Test
    fun lossListedBetweenAPumpAndAGainKeepsTheGain() = scenario {
        alice.battlefield("Island", "Island")
        bob.battlefield(flier)
        alice.hand(hush)
        alice.casts(hush, target = flier)
        resolveAll()
        expect {
            flier.power shouldBe 3
            flier hasKeyword Keyword.FirstStrike.kind
            flier lacksKeyword Keyword.Flying.kind
            flier lacksKeyword Keyword.Vigilance.kind
        }
    }

    private val brawl = Cards.invent("Beastcall Brawl", "{3}{G}", "Sorcery",
        "Create a 3/3 green Beast creature token. It fights up to one target creature you don't control.")
    private val hasten = Cards.invent("Gravecall Hastening", "{1}{B}", "Sorcery",
        "Create a 2/2 black Zombie creature token. It gains haste until end of turn.")
    private val bear = Cards.invent("Sweep Ridge Bear", "{1}{G}", "Creature — Bear", "", "2/2")

    // CR 608.2c, 701.14a: like Chainer's Torment's "It deals X damage", "It" after creating one token is that token: the Beast fights the
    // target (3 players: only a creature of an opponent is a target)
    @Test
    fun theCreatedTokenFightsTheTarget() = scenario(players = 3) {
        alice.battlefield(ox)
        bob.battlefield(bear)
        alice.hand(brawl)
        alice.castsWithoutCosts(brawl, target = bear)
        resolveAll()
        expect {
            bob.graveyard has bear
            alice.battlefield has ox
            alice.battlefield.size shouldBe 2
        }
    }

    // CR 608.2c, 611.2c: "It gains haste" names the created token
    @Test
    fun theCreatedTokenGainsHaste() = scenario {
        alice.battlefield(ox)
        alice.hand(hasten)
        alice.castsWithoutCosts(hasten)
        resolveAll()
        expect {
            ox lacksKeyword Keyword.Haste.kind
            alice.battlefield.size shouldBe 2
        }
        val token = state.battlefield.single { state.obj(it)!!.token }
        expect { CardRef(token, "Zombie token") hasKeyword Keyword.Haste.kind }
    }

    private val march = Cards.invent("Graveward March Rite", "{3}{B}{R}", "Sorcery",
        "Exile a creature card from your graveyard. Create a token that's a copy of it. It gains haste until end of turn. Exile it at the beginning of the next end step.")

    // CR 608.2c, 603.7a: after the token is created, "it" is the token (not the card exiled first): the token has haste and is exiled at the
    // next end step (Mordor on the March's wording; its delayed exile named the already exiled card)
    @Test
    fun theTokenCopyGainsHasteAndIsExiledAtTheEndStep() = scenario {
        alice.graveyard(bear)
        alice.hand(march)
        alice.castsWithoutCosts(march)
        resolveAll()
        val token = state.battlefield.single { state.obj(it)!!.token }
        expect {
            alice.exile has bear
            CardRef(token, "Bear token") hasKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.End)
        playOut()
        expect {
            state.battlefield.none { state.obj(it)!!.token } shouldBe true
            alice.exile has bear
        }
    }
}
