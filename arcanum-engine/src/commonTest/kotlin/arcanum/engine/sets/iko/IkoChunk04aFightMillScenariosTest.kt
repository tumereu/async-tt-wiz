package arcanum.engine.sets.iko

import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertTrue

/** IKO chunk 04a: Mythos ("if {R}{G} was spent"), a reflexive fight by the returned creature, lesser mana value than the creature that died. */
class IkoChunk04aFightMillScenariosTest {
    private val echo = Cards.invent("Mythic Echo", "{2}{U}{U}", "Sorcery",
        "Create a token that's a copy of target permanent. If {R}{G} was spent to cast this spell, instead create a token that's a copy of that permanent, except the token has \"When this token enters, if it's a creature, it fights up to one target creature you don't control.\"")
    private val surge = Cards.invent("Gravecall Surge", "{4}{B}{G}", "Instant",
        "Return target creature card from your graveyard to the battlefield. When you do, it fights up to one target creature you don't control. (Each deals damage equal to its power to the other.)")
    private val oasis = Cards.invent("Oasis of Endings", "{W}{B}{G}", "Enchantment", """
        Whenever a nontoken creature you control dies, mill two cards. Then return a creature card with lesser mana value than the creature that died from your graveyard to your hand.
        {1}, Sacrifice this enchantment: You gain life equal to the greatest mana value among creatures you control.
    """)
    private val brute = Cards.invent("Iko4a Rockhide Brute", "{4}{G}", "Creature — Beast", "", "4/4")
    private val lurker = Cards.invent("Iko4a Pond Lurker", "{1}{U}", "Creature — Fish", "", "2/2")
    private val equal = Cards.invent("Iko4a Equal Beast", "{3}{G}{G}", "Creature — Beast", "", "5/5")
    private val idol = Cards.invent("Iko4a Brass Idol", "{3}", "Artifact", "")
    private val bolt = Cards.invent("Iko4a Rending Bolt", "{R}", "Instant", "Iko4a Rending Bolt deals 5 damage to target creature.")

    // CR 601.2h, 106.1 ({R} and {G} both spent), 707.9b (the token has the added trigger), 701.14a: with three players the token fights
    // the chosen opponent's creature
    @Test
    fun mythicEchoWithRedAndGreenSpentMakesAFightingCopy() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Mountain", "Forest", brute)
        bob.battlefield(lurker)
        carol.battlefield(equal)
        alice.hand(echo)
        alice.casts(echo, target = brute)
        resolveAll()
        assertTrue(pending is Decision.Targets)
        answer(Answer.Targets(listOf(target(lurker))))
        resolveAll()
        expect {
            alice.battlefield.names.count { it == brute } shouldBe 2
            bob.graveyard has lurker
            carol.battlefield has equal
        }
    }

    // CR 601.2h: only {R} of the two colours was spent, so the plain copy is made and no fight trigger exists
    @Test
    fun mythicEchoNeedsBothColorsSpent() = scenario {
        alice.battlefield("Island", "Island", "Island", "Mountain", brute)
        bob.battlefield(lurker)
        alice.hand(echo)
        alice.casts(echo, target = brute)
        resolveAll()
        expect {
            alice.battlefield.names.count { it == brute } shouldBe 2
            bob.battlefield has lurker
            stack.isEmpty()
        }
        assertTrue(pending == null)
    }

    // CR 603.4: a copy of a noncreature permanent isn't a creature as it enters, so its intervening-if trigger doesn't trigger
    @Test
    fun mythicEchoCopyOfAnArtifactDoesNotFight() = scenario {
        alice.battlefield("Island", "Island", "Mountain", "Forest", idol)
        bob.battlefield(lurker)
        alice.hand(echo)
        alice.casts(echo, target = idol)
        resolveAll()
        expect {
            alice.battlefield.names.count { it == idol } shouldBe 2
            bob.battlefield has lurker
            stack.isEmpty()
        }
        assertTrue(pending == null)
    }

    // CR 603.12, 400.7, 701.14a: the creature returned from the graveyard (a new object) is the one that fights, not the spell
    @Test
    fun gravecallSurgeTheReturnedCreatureFights() = scenario(players = 3) {
        alice.battlefield("Swamp", "Forest", "Plains", "Plains", "Plains", "Plains")
        alice.graveyard(brute)
        bob.battlefield(lurker)
        carol.battlefield(equal)
        alice.hand(surge)
        alice.casts(surge, target = brute)
        resolveAll()
        answer(Answer.Targets(listOf(target(lurker))))
        resolveAll()
        expect {
            alice.battlefield has brute
            bob.graveyard has lurker
            card(brute).view.obj?.damage shouldBe 2
            carol.battlefield has equal
        }
    }

    // CR 603.10a (the creature that died, as it last existed: mana value 5), 608.2d (not targeted: the one creature card with lesser mana
    // value is returned; a mana value 5 card isn't lesser)
    @Test
    fun oasisReturnsACreatureCardWithLesserManaValueThanTheOneThatDied() = scenario {
        alice.battlefield(oasis, brute, "Mountain")
        alice.graveyard(lurker, equal)
        alice.library("Island", "Island", "Island")
        alice.hand(bolt)
        alice.casts(bolt, target = brute)
        resolveAll()
        expect {
            alice.graveyard has brute
            alice.hand has lurker
            alice.graveyard has equal
            alice.library.size shouldBe 1
        }
    }
}
