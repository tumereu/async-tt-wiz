package arcanum.engine.sets.xln

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals

/** XLN fixes: "if you cast it from your hand" asks who cast it and whose hand it was (CR 601.2a, 400.3). The invented names carry the
 * oracle texts of Wakening Sun's Avatar, a Myojin's divinity counter, a rebound sorcery, Thoughtsap Horror's cast from an opponent's
 * hand, a spell stolen on the Stack, "if that creature entered from a graveyard or you cast it from a graveyard" and "if you cast it". */
class XlnFixesScenariosTest {
    private val avatar = Cards.invent("Sunsear Avatar", "{5}{W}{W}{W}", "Creature — Dinosaur Avatar",
        "When this creature enters, if you cast it from your hand, destroy all non-Dinosaur creatures.", "7/7")
    private val horror = Cards.invent("Mindtap Horror", "{5}{U}{B}{B}", "Creature — Horror", """
        Trample
        Whenever this creature deals combat damage to a player, you may look at that player's hand. If you do, you may cast a spell from among those cards without paying its mana cost.
    """, "6/6")
    private val kami = Cards.invent("Hallowed Hearth Kami", "{2}{W}", "Creature — Spirit",
        "This creature enters with a divinity counter on it if you cast it from your hand.", "2/2")
    private val insight = Cards.invent("Rebounding Insight", "{1}{U}", "Sorcery", """
        Draw a card.
        Rebound
    """)
    private val purloin = Cards.invent("Purloined Incantation", "{U}{U}", "Instant", "Gain control of target spell.")
    private val warden = Cards.invent("Gravecall Warden", "{2}{B}", "Creature — Zombie Cleric",
        "Whenever this creature or another creature you control enters, if that creature entered from a graveyard or you cast it from a graveyard, draw a card.",
        "2/2")
    private val bonewalker = Cards.invent("Restless Bonewalker", "{1}{B}", "Creature — Skeleton", "You may cast this card from your graveyard.", "2/2")
    private val footman = Cards.invent("Sunlit Footman", "{1}{W}", "Creature — Human Soldier", "", "2/2")
    private val envoy = Cards.invent("Vaultcutter Envoy", "{2}{B}{B}", "Legendary Creature — Aetherborn Rogue",
        "Whenever a player casts a spell they don't own, that player creates a Treasure token.", "3/4")
    private val missive = Cards.invent("Tidal Missive", "{1}{U}", "Sorcery", "Draw a card.")
    private val herald = Cards.invent("Sunbound Herald", "{3}{R}", "Enchantment", "Whenever you cast a spell from your hand, you gain 1 life.")
    private val experimentation = Cards.invent("Wild Experimentation", "{3}{R}{G}", "Enchantment", "You can't play lands or cast spells from your hand.")
    private val magistrate = Cards.invent("Hushwarden Magistrate", "{1}{W}", "Creature — Human Wizard",
        "Your opponents can't cast spells from anywhere other than their hands.", "1/3")
    private val courier = Cards.invent("Gleamtide Courier", "{3}{W}", "Creature — Human Cleric",
        "When this creature enters, if you cast it, draw a card.", "2/2")

    /** Alice's Horror hits Bob; she casts Bob's card from his hand (3 players). */
    private fun arcanum.engine.scenario.Scenario.horrorCastsFromBobsHand(card: String) {
        alice.battlefield(horror)
        alice.library("Island", "Island")
        bob.hand(card, "Plains")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(horror, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) bob.blocks()
        advanceTo(TurnStep.CombatDamage)
        playOut(card)
    }

    // CR 603.4, 601.2a, 400.3: Alice cast the Avatar, but from Bob's hand, not hers: the ability doesn't trigger and the Horror and
    // Carol's Footman stay
    @Test
    fun avatarCastFromAnOpponentsHandDestroysNothing() = scenario(players = 3) {
        carol.battlefield(footman)
        horrorCastsFromBobsHand(avatar)
        resolveAll()
        expect {
            avatar.zone shouldBe Zone.Battlefield
            avatar.controller shouldBe alice.id
            horror.zone shouldBe Zone.Battlefield
            footman.zone shouldBe Zone.Battlefield
        }
    }

    // CR 603.4, 601.2a, 110.2b: Bob cast the Avatar from his hand, but Alice gained control of the spell and so controls the permanent:
    // "you" is Alice, who didn't cast it, so nothing is destroyed
    @Test
    fun aStolenAvatarSpellDestroysNothing() = scenario(players = 3) {
        alice.battlefield("Island", "Island", footman)
        alice.hand(purloin)
        bob.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        bob.hand(avatar)
        carol.battlefield(footman)
        turn(2, active = bob)
        bob.casts(avatar)
        while (state.priority.holder != alice.id) passPriority()
        alice.casts(purloin, target = avatar)
        resolveAll()
        expect {
            avatar.zone shouldBe Zone.Battlefield
            avatar.controller shouldBe alice.id
            alice.battlefield has footman
            carol.battlefield has footman
        }
    }

    // CR 603.4, 601.2a: Alice cast Bob's card (from his hand), so "if you cast it" holds for her though Bob owns it: she draws. Its cast
    // facts name her as its caster; a cast of one's own card names no one (its owner cast it), so it stores nothing more
    @Test
    fun aCardOfAnOpponentsYouCastIsOneYouCast() = scenario(players = 3) {
        horrorCastsFromBobsHand(courier)
        resolveAll()
        expect {
            courier.controller shouldBe alice.id
            alice.library.size shouldBe 1
        }
        val facts = state.obj(card(courier))?.cast
        assertEquals(alice.id, facts?.castBy)
        assertEquals(alice.id, facts?.caster(bob.id))
    }

    @Test
    fun aCardYouOwnAndCastNamesNoOtherCaster() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(courier)
        alice.library("Island", "Island")
        alice.casts(courier)
        resolveAll()
        expect { alice.library.size shouldBe 1 }
        val facts = state.obj(card(courier))?.cast
        assertEquals(null, facts?.castBy)
        assertEquals(alice.id, facts?.caster(alice.id))
    }

    // CR 614.1c, 601.2a, 400.3: cast by Alice from her own hand, the Kami enters with its divinity counter; from Bob's hand it doesn't
    @Test
    fun divinityCounterOnlyFromYourOwnHand() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(kami)
        alice.casts(kami)
        resolveAll()
        assertEquals(1, state.obj(card(kami))?.counters?.filter { it.kind == CounterKind.Named("divinity") }?.sumOf { it.count })
    }

    @Test
    fun noDivinityCounterFromAnOpponentsHand() = scenario(players = 3) {
        horrorCastsFromBobsHand(kami)
        resolveAll()
        expect { kami.zone shouldBe Zone.Battlefield }
        assertEquals(0, state.obj(card(kami))?.counters.orEmpty().filter { it.kind == CounterKind.Named("divinity") }.sumOf { it.count })
    }

    // CR 702.88a, 400.3: rebound asks for a cast from its controller's hand: cast by Alice from Bob's hand, the sorcery goes to Bob's
    // graveyard instead of exile
    @Test
    fun reboundDoesNothingForASpellCastFromAnOpponentsHand() = scenario(players = 3) {
        horrorCastsFromBobsHand(insight)
        resolveAll()
        expect { bob.graveyard has insight }
    }

    // CR 601.2a, 400.3, 603.2: Sunbird's Invocation's "a spell from your hand": Alice's own card from her hand gains her a life, Bob's
    // card she casts from his hand doesn't
    @Test
    fun aCastFromYourHandTriggerFromYourOwnHand() = scenario(players = 3) {
        alice.battlefield(herald, "Island", "Island")
        alice.hand(missive)
        alice.library("Island", "Island", "Island")
        alice.casts(missive)
        resolveAll()
        expect { alice.life shouldBe 21 }
    }

    @Test
    fun aCastFromYourHandTriggerIgnoresAnOpponentsHand() = scenario(players = 3) {
        alice.battlefield(herald)
        horrorCastsFromBobsHand(missive)
        resolveAll()
        expect {
            bob.graveyard has missive
            alice.life shouldBe 20
        }
    }

    // CR 101.2, 601.2a, 400.3: "You can't cast spells from your hand" leaves Alice free to cast Bob's card from his hand
    @Test
    fun cantCastFromYourHandAllowsAnOpponentsHand() = scenario(players = 3) {
        alice.battlefield(experimentation)
        horrorCastsFromBobsHand(missive)
        resolveAll()
        expect { bob.graveyard has missive }
    }

    // CR 101.2, 601.2a, 400.3: Bob's hand isn't Alice's, so under Bob's "can't cast spells from anywhere other than their hands" she
    // can't cast his card from it
    @Test
    fun anOpponentsHandIsAnywhereOtherThanTheirHand() = scenario(players = 3) {
        bob.battlefield(magistrate)
        horrorCastsFromBobsHand(missive)
        resolveAll()
        expect { bob.hand has missive }
    }

    // CR 603.2, 601.2a, 108.3: "a spell they don't own" is one its caster (its controller as it is cast) doesn't own: Alice's own
    // sorcery makes no Treasure, Bob's card she casts from his hand makes her one
    @Test
    fun aSpellItsCasterOwnsMakesNoTreasure() = scenario(players = 3) {
        alice.battlefield(envoy, "Island", "Island")
        alice.hand(missive)
        alice.library("Island", "Island", "Island")
        alice.casts(missive)
        resolveAll()
        assertEquals(0, state.battlefield.count { nameOf(state.objOrThrow(it)) == "Treasure Token" })
    }

    @Test
    fun aSpellCastFromAnOpponentsHandMakesATreasure() = scenario(players = 3) {
        alice.battlefield(envoy)
        horrorCastsFromBobsHand(missive)
        resolveAll()
        expect { "Treasure Token".controller shouldBe alice.id }
    }

    // CR 603.2, 601.2a, 110.2b: Bob cast the Bonewalker from his graveyard, but Alice gained control of the spell: it entered from the
    // Stack as hers and she didn't cast it, so her Warden doesn't draw
    @Test
    fun aStolenSpellCastFromAGraveyardIsNotOneYouCast() = scenario(players = 3) {
        alice.battlefield("Island", "Island", warden)
        alice.hand(purloin)
        alice.library("Island", "Island")
        bob.battlefield("Swamp", "Swamp")
        bob.graveyard(bonewalker)
        turn(2, active = bob)
        bob.casts(bonewalker)
        while (state.priority.holder != alice.id) passPriority()
        alice.casts(purloin, target = bonewalker)
        resolveAll()
        expect {
            alice.battlefield has bonewalker
            alice.library.size shouldBe 2
        }
    }
}
