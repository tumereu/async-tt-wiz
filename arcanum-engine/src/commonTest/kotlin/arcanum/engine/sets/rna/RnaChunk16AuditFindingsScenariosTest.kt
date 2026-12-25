package arcanum.engine.sets.rna

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test

/**
 * Ravnica Allegiance chunk 16 in play, the audit's doubts on cards read before: a becomes-blocked trigger shrinking two blockers once
 * each, and all combat damage prevented whoever deals it (3 players). The cards are invented, with the real cards' exact oracle text.
 */
class RnaChunk16AuditFindingsScenariosTest {
    private val wight = Cards.invent("Gravecrawl Wight", "{1}{B}", "Creature — Zombie",
        "Whenever this creature becomes blocked, each creature blocking it gets -1/-1 until end of turn.", "2/1")
    private val snare = Cards.invent("Bramblebind Snare", "{1}{G}", "Instant", "Prevent all combat damage that would be dealt this turn.")
    private val ox = Cards.invent("Rna16 Mirefield Ox", "{1}{G}", "Creature — Ox", "", "2/2")
    private val boar = Cards.invent("Rna16 Thornbrush Boar", "{2}{G}", "Creature — Boar", "", "3/3")

    // CR 509.3c: "becomes blocked" triggers once per combat however many creatures block it (509.3d: only "by a creature" triggers per
    // blocker), so each of the two blockers gets -1/-1 once (the audit's doubt), CR 611.2c: those blocking it as it resolves
    @Test
    fun wightShrinksEachBlockerOnce() = scenario(players = 3) {
        alice.battlefield(wight)
        bob.battlefield(ox, boar)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wight, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ox to wight, boar to wight)
        resolveAll()
        expect {
            ox.zone shouldBe Zone.Battlefield
            ox.power shouldBe 1
            ox.toughness shouldBe 1
            boar.power shouldBe 2
            boar.toughness shouldBe 2
        }
    }

    // CR 615.1a, 510.2: all combat damage that turn is prevented, whoever deals it (the audit's doubt: the empty recipient filter is
    // any recipient): Bob's blocker deals none to the caster's own attacker and it none to the blocker (3 players; a player and a
    // planeswalker as recipients are played in GrnChunk07ConvokeScenariosTest and M19Chunk13AuditFindingsScenariosTest)
    @Test
    fun snarePreventsEveryCombatDamage() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", ox)
        alice.hand(snare)
        bob.battlefield(boar)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(boar to ox)
        alice.casts(snare)
        resolveAll()
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            ox.zone shouldBe Zone.Battlefield
            ox.view.obj?.damage shouldBe 0
            boar.view.obj?.damage shouldBe 0
            bob.life shouldBe 20
        }
    }
}
