package arcanum.engine.sets.m14

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.dft.libraries
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.state.GameStatus
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * M14 fixes in play: a choice of what to attach to a permanent, or of what to attach something to, offers only what can legally be attached
 * (CR 608.2d, 701.3a, b), and is no question when nothing can be; an attachment that an effect would attach to several permanents goes to the one
 * its controller chooses (CR 301.5c, 303.4d). The invented names carry the texts of cards of several sets.
 */
class M14FixesScenariosTest {
    private val girdle = Cards.invent("M14fix Girdle", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+1.\nEquip {2}")
    /** An Equipment that's also a creature equips nothing (CR 301.5c). */
    private val strider = Cards.invent("M14fix Strider", "{3}", "Artifact Creature — Equipment Construct", "Equipped creature gets +3/+3.\nEquip {2}", "2/2")
    private val harness = Cards.invent("M14fix Harness", "{2}", "Artifact — Equipment", """
        This Equipment can be attached only to a creature with toughness 4 or greater.
        Equipped creature gets +2/+0.
        Equip {2}
    """)
    private val bear = Cards.invent("M14fix Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("M14fix Ox", "{3}{G}", "Creature — Ox", "", "2/5")
    private val heron = Cards.invent("M14fix Heron", "{1}{U}", "Creature — Bird", "Flying", "1/1")
    /** Nothing of artifacts can be attached to it (CR 702.16d). */
    private val lout = Cards.invent("M14fix Lout", "{W}", "Creature — Giant", "Protection from artifacts", "2/2")
    private val dwarf = Cards.invent("M14fix Dwarf", "{R}", "Creature — Dwarf", "", "1/1")
    private val warded = Cards.invent("M14fix Warded Dwarf", "{R}", "Creature — Dwarf", "Protection from artifacts", "1/1")

    private val recruit = Cards.invent("M14fix Recruiting", "{W}", "Sorcery",
        "Create a 1/1 white Kor Warrior creature token. You may attach an Equipment you control to it.")
    private val crew = Cards.invent("M14fix Crew", "{R}", "Sorcery",
        "Create two 2/1 red Dwarf Berserker creature tokens. For each of those tokens, you may attach an Equipment you control to it.")
    private val pledge = Cards.invent("M14fix Pledge", "{W}", "Instant",
        "Untap target creature you control. It gets +2/+2 until end of turn. If it's a Dwarf, you may attach an Equipment you control to it.")
    private val general = Cards.invent("M14fix General", "{4}{W}", "Creature — Human Soldier",
        "At the beginning of combat on your turn, you may attach any number of Equipment you control to target creature you control.", "4/4")
    private val summons = Cards.invent("M14fix Summons", "{2}{R}", "Sorcery", "Gain control of target creature until end of turn. Untap that creature. " +
        "It gains haste until end of turn. You may attach an Equipment you control to that creature. If you do, unattach it at the beginning of the next end step.")
    private val soldier = Cards.invent("M14fix Frost Soldier", "{W}", "Creature — Human Soldier",
        "{3}: Return this card from your graveyard to the battlefield with a finality counter on it. Then you may attach an Equipment you control to it.", "1/1")
    private val heir = Cards.invent("M14fix Heir", "{W}", "Creature — Human Soldier", "{1}, Sacrifice M14fix Heir: Target creature you control gains " +
        "indestructible until end of turn. Put M14fix Heir's counters on that creature and attach an Equipment that was attached to M14fix Heir to that creature.", "0/5")
    private val armorer = Cards.invent("M14fix Armorer", "{0}", "Creature — Human Samurai", "When this creature enters, look at the top six cards of your library. " +
        "You may put any number of Equipment cards from among them onto the battlefield. Put the rest on the bottom of your library in a random order. When you put " +
        "one or more Equipment onto the battlefield this way, you may attach one of them to a Samurai you control.", "2/2")
    private val wardedSamurai = Cards.invent("M14fix Warded Samurai", "{W}", "Creature — Human Samurai", "Protection from artifacts", "2/2")
    private val samurai = Cards.invent("M14fix Samurai", "{W}", "Creature — Human Samurai", "", "2/1")
    private val quest = Cards.inventFaces("Transform",
        face("M14fix Quest", "{2}{R}", "Enchantment", "At the beginning of combat on your turn, transform this enchantment, then attach it to a creature you control.", null, null, null),
        face("M14fix Trophy", null, "Artifact — Equipment", "Equipped creature gets +2/+0.\nEquip {3}", null, null, "R"))
    private val caper = Cards.invent("M14fix Caper", "{W}", "Sorcery",
        "Return target Aura or Equipment card from your graveyard to the battlefield attached to a creature you control.")
    private val hopeful = Cards.invent("M14fix Hopeful", "{W}", "Creature — Human Knight",
        "When M14fix Hopeful enters, you may put an Aura or Equipment card from your hand or graveyard onto the battlefield attached to M14fix Hopeful.", "2/2")
    private val herald = Cards.invent("M14fix Herald", "{2}{R}", "Creature — Human Shaman", "When this creature enters, return any number of Aura cards from your " +
        "graveyard to the battlefield attached to creatures you control. Exile those Auras at the beginning of your next end step. If those Auras would leave the " +
        "battlefield, exile them instead of putting them anywhere else.", "3/2")

    private val veil = Cards.invent("M14fix Veil", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val plumage = Cards.invent("M14fix Plumage", "{W}", "Enchantment — Aura", "Enchant creature with flying\nEnchanted creature gets +1/+1.")
    private val acres = Cards.invent("M14fix Acres", "{W}", "Enchantment — Aura", "Enchant land\nEnchanted land has \"{T}: You gain 1 life.\"")

    private val shelter = Cards.invent("M14fix Shelter", "{2}{W}", "Enchantment", "You have protection from each of your opponents.")
    private val curse = Cards.inventFaces("Transform",
        face("M14fix Curse", "{2}{B}", "Enchantment — Aura Curse", """
            Enchant player
            As this permanent transforms into M14fix Curse, attach it to a player.
            At the beginning of enchanted player's upkeep, they lose 1 life and you gain 1 life.
            Daybound
        """.trimIndent(), null, null, null),
        face("M14fix Lurker", null, "Creature — Leech Horror", "Lifelink\nNightbound", "4/4", null, "B"))

    private val litters = Cards.invent("M14fix Litters", "{4}{G}", "Enchantment",
        "If one or more tokens would be created under your control, twice that many of those tokens are created instead.")
    private val rebelBlade = Cards.invent("M14fix Rebel Blade", "{1}{R}", "Artifact — Equipment", "For Mirrodin!\nEquipped creature gets +1/+0.\nEquip {3}")
    private val nomadSaddle = Cards.invent("M14fix Nomad Saddle", "{1}{R}", "Artifact — Equipment",
        "When this Equipment enters, create a 1/1 red Warrior creature token. You may attach this Equipment to it.\nEquipped creature gets +1/+0.\nEquip {3}")

    private fun Scenario.attachedTo(name: String): TargetRef? = state.objOrThrow(card(name)).attachedTo
    /** What the open choice of objects offers. */
    private fun Scenario.offered(): Set<ObjectId> = decision<Decision.ChooseObjects>().options.toSet()
    private fun Scenario.allOf(vararg names: String): Set<ObjectId> = names.map { card(it) }.toSet()

    // ---- What to attach to a permanent (CR 608.2d, 701.3a, b)

    // CR 608.2d, 301.5c, 701.3b: an Equipment that's a creature, or that only a tougher creature can have, isn't offered for the token
    @Test
    fun onlyAnEquipmentTheTokenCanHaveIsOffered() = scenario {
        alice.battlefield(girdle, strider, harness)
        alice.hand(recruit)
        alice.castsWithoutCosts(recruit)
        resolveAll()
        assertEquals(allOf(girdle), offered())
        alice.chooses(girdle)
        assertEquals(TargetRef.Object(tokens("Kor Warrior Token").single()), attachedTo(girdle))
        expect { stack.isEmpty() }
    }

    // CR 608.2d: with none that can be attached nothing is asked
    @Test
    fun withNoEquipmentTheTokenCanHaveNothingIsAsked() = scenario {
        alice.battlefield(strider, harness)
        alice.hand(recruit)
        alice.castsWithoutCosts(recruit)
        resolveAll()
        assertNull(pending)
        assertEquals(1, tokens("Kor Warrior Token").size)
        expect { stack.isEmpty() }
    }

    // CR 608.2d: asked for each token in turn, only of what can be attached to it; an Equipment attached already may move on (CR 701.3a)
    @Test
    fun eachTokenIsOfferedOnlyWhatItCanHave() {
        scenario {
            alice.battlefield(girdle, strider)
            alice.hand(crew)
            alice.castsWithoutCosts(crew)
            resolveAll()
            assertEquals(allOf(girdle), offered())
            alice.chooses(girdle)
            assertEquals(allOf(girdle), offered())
            alice.chooses(girdle)
            assertEquals(TargetRef.Object(tokens("Dwarf Berserker Token").last()), attachedTo(girdle))
        }
        scenario {
            alice.battlefield(strider)
            alice.hand(crew)
            alice.castsWithoutCosts(crew)
            resolveAll()
            assertNull(pending)
        }
    }

    // CR 608.2d, 702.16d: a target with protection from artifacts can have none of them; the +2/+2 lets the Dwarf (3/3) have no harness either
    @Test
    fun aTargetIsOfferedOnlyWhatItCanHave() {
        for ((target, possible) in listOf(dwarf to true, warded to false)) scenario {
            alice.battlefield(target, girdle, strider, harness)
            alice.hand(pledge)
            alice.castsWithoutCosts(pledge, target = target)
            resolveAll()
            if (possible) {
                assertEquals(allOf(girdle), offered())
                alice.chooses(girdle)
            }
            assertNull(pending)
            assertEquals(target(target).takeIf { possible }, attachedTo(girdle))
        }
    }

    // CR 608.2d: "any number of Equipment": each of them one that can be attached
    @Test
    fun anyNumberIsAnyNumberOfThoseThatCanBeAttached() {
        for ((creature, options) in listOf(bear to listOf(girdle), ox to listOf(girdle, harness), lout to emptyList())) scenario {
            libraries()
            alice.battlefield(general, creature, girdle, strider, harness)
            advanceTo(TurnStep.BeginningOfCombat)
            resolveAll()
            targets(creature)
            resolveAll()
            if (options.isNotEmpty()) {
                assertEquals(allOf(*options.toTypedArray()), offered())
                alice.chooses(*options.toTypedArray())
            }
            assertNull(pending)
            for (equipment in listOf(girdle, strider, harness)) assertEquals(target(creature).takeIf { equipment in options }, attachedTo(equipment))
        }
    }

    // CR 608.2d, 608.2c, 701.3b: "if you do": only an Equipment that was attached is unattached at the end step, not one that was on the creature already
    // (attaching it did nothing)
    @Test
    fun anEquipmentAttachedForTheTurnIsUnattached() {
        for (already in listOf(false, true)) scenario {
            libraries()
            alice.battlefield(girdle, strider)
            bob.battlefield(bear)
            if (already) attach(girdle, bear)
            alice.hand(summons)
            alice.castsWithoutCosts(summons, target = bear)
            resolveAll()
            assertEquals(allOf(girdle), offered())
            alice.chooses(girdle)
            assertEquals(target(bear), attachedTo(girdle))
            advanceTo(TurnStep.End)
            resolveAll()
            assertEquals(target(bear).takeIf { already }, attachedTo(girdle))
        }
        scenario {
            alice.battlefield(girdle)
            bob.battlefield(lout)
            alice.hand(summons)
            alice.castsWithoutCosts(summons, target = lout)
            resolveAll()
            assertNull(pending)
            assertNull(attachedTo(girdle))
        }
    }

    // CR 608.2d: the card returned to the battlefield is what the Equipment must fit
    @Test
    fun aReturnedCreatureIsOfferedOnlyWhatItCanHave() {
        for (possible in listOf(true, false)) scenario {
            alice.battlefield(strider, harness)
            if (possible) alice.battlefield(girdle)
            alice.graveyard(soldier)
            alice.activatesWithoutCosts(soldier)
            resolveAll()
            if (possible) {
                assertEquals(allOf(girdle), offered())
                alice.chooses(girdle)
                assertEquals(target(soldier), attachedTo(girdle))
            }
            assertNull(pending)
            expect { soldier.zone shouldBe Zone.Battlefield }
        }
    }

    // CR 608.2d, 609.3: of the Equipment the sacrificed creature had, one the target can have; with none nothing is attached
    @Test
    fun anEquipmentPassedOnIsOneTheTargetCanHave() {
        for (both in listOf(true, false)) scenario {
            alice.battlefield(heir, bear, harness, "Plains")
            attach(harness, heir)
            if (both) { alice.battlefield(girdle); attach(girdle, heir) }
            alice.activates(heir, target = bear)
            resolveAll()
            assertNull(pending)
            assertNull(attachedTo(harness))
            if (both) assertEquals(target(bear), attachedTo(girdle))
        }
    }

    // CR 608.2d: "one of them to a Samurai you control": one that a Samurai can have, then a Samurai that can have it; declined, no Samurai is asked for
    @Test
    fun oneOfThemGoesToASamuraiThatCanHaveIt() {
        for (attaches in listOf(true, false)) scenario {
            alice.battlefield(samurai, wardedSamurai)
            alice.hand(armorer)
            alice.library(girdle, strider, "Forest")
            alice.castsWithoutCosts(armorer)
            resolveAll()
            alice.chooses(girdle, strider)
            resolveAll()
            assertEquals(allOf(girdle), offered())
            if (attaches) {
                alice.chooses(girdle)
                assertEquals(allOf(samurai, armorer), offered())
                alice.chooses(samurai)
            } else alice.chooses()
            assertNull(pending)
            assertEquals(target(samurai).takeIf { attaches }, attachedTo(girdle))
        }
    }

    // CR 608.2d, 303.4i: an Aura that can't enchant it can't be put there attached to it; an Equipment that can't be attached enters unattached (CR 301.5e)
    @Test
    fun anAuraThatCantEnchantTheCreatureIsNotPutThere() {
        scenario {
            alice.hand(hopeful, acres, veil, plumage)
            alice.graveyard(strider)
            alice.castsWithoutCosts(hopeful)
            resolveAll()
            assertEquals(allOf(veil, strider), offered())
            alice.chooses(strider)
            assertNull(attachedTo(strider))
            expect { strider.zone shouldBe Zone.Battlefield }
        }
        scenario {
            alice.hand(hopeful, acres, veil)
            alice.castsWithoutCosts(hopeful)
            resolveAll()
            alice.chooses(veil)
            assertEquals(target(hopeful), attachedTo(veil))
        }
    }

    // ---- What to attach something to (CR 608.2d, 303.4d, 301.5c)

    // CR 608.2d, 702.16d: the creature is chosen as it is attached, among those it can be attached to; with none it stays unattached
    @Test
    fun aTransformedEquipmentGoesToACreatureThatCanHaveIt() {
        for (creatures in listOf(listOf(bear, ox, lout), listOf(lout))) scenario {
            libraries()
            alice.battlefield(quest, *creatures.toTypedArray())
            advanceTo(TurnStep.BeginningOfCombat)
            resolveAll()
            if (creatures.size > 1) {
                assertEquals(allOf(bear, ox), offered())
                alice.chooses(ox)
            }
            assertNull(pending)
            assertEquals(if (creatures.size > 1) target(ox) else null, attachedTo(quest))
        }
    }

    // CR 608.2d, 303.4f, 301.5e: a returned Aura or Equipment card's creature is one it can be attached to; with none, the Equipment enters unattached and
    // the Aura stays in the graveyard (CR 303.4g)
    @Test
    fun aReturnedAttachmentGoesToACreatureThatCanHaveIt() {
        fun returned(attachment: String, creatures: List<String>, options: List<String>, check: Scenario.() -> Unit) = scenario {
            alice.battlefield(*creatures.toTypedArray())
            alice.graveyard(attachment)
            alice.hand(caper)
            alice.castsWithoutCosts(caper, target = attachment)
            resolveAll()
            if (options.size > 1) {
                assertEquals(allOf(*options.toTypedArray()), offered())
                alice.chooses(options.first())
            }
            assertNull(pending)
            assertEquals(options.firstOrNull()?.let { target(it) }, attachedTo(attachment))
            check()
        }
        returned(girdle, listOf(lout, bear, ox), listOf(ox, bear)) {}
        returned(harness, listOf(bear, ox, lout), listOf(ox)) {}
        returned(harness, listOf(bear, lout), emptyList()) { expect { harness.zone shouldBe Zone.Battlefield } }
        returned(plumage, listOf(bear, heron), listOf(heron)) {}
        returned(plumage, listOf(bear, ox), emptyList()) { expect { plumage.zone shouldBe Zone.Graveyard } }
        returned(acres, listOf(bear, ox), emptyList()) { expect { acres.zone shouldBe Zone.Graveyard } }
    }

    // CR 303.4f, 608.2d: each Aura card's creature is one it can enchant
    @Test
    fun eachReturnedAuraGoesToACreatureItCanEnchant() = scenario {
        alice.battlefield(heron, bear)
        alice.graveyard(plumage, acres)
        alice.hand(herald)
        alice.castsWithoutCosts(herald)
        resolveAll()
        alice.chooses(plumage, acres)
        resolveAll()
        assertNull(pending)
        assertEquals(target(heron), attachedTo(plumage))
        expect { acres.zone shouldBe Zone.Graveyard }
    }

    private fun Scenario.dayComes() {
        alice.battlefield(curse)
        state._objects[card(curse)] = state.objOrThrow(card(curse)).copy(face = 1)
        settle()
        change(Change.GameStatusChanged(GameStatus.DayNight(night = true), GameStatus.DayNight(night = false)))
        settle()
    }

    // CR 608.2d, 702.16c: a player with protection from its controller can't be enchanted by it, so isn't offered (three players)
    @Test
    fun aCurseIsAttachedToAPlayerItCanEnchant() = scenario(players = 3) {
        bob.battlefield(shelter)
        dayComes()
        assertEquals(setOf(alice.id, carol.id), decision<Decision.ChoosePlayer>().options.toSet())
        answer(Answer.Player(carol.id))
        assertEquals(TargetRef.Player(carol.id), attachedTo(curse))
    }

    // ---- Attached to one of several (CR 301.5c, 303.4d)

    // CR 301.5c: two Rebels made instead of one: the Equipment's controller chooses which one it equips
    @Test
    fun anEquipmentMadeToEquipTwoTokensGoesToTheOneChosen() = scenario {
        alice.battlefield(litters)
        alice.hand(rebelBlade)
        alice.castsWithoutCosts(rebelBlade)
        resolveAll()
        val rebels = tokens("Rebel Token")
        assertEquals(2, rebels.size)
        assertEquals(rebels.toSet(), offered())
        answer(Answer.Objects(listOf(rebels.last())))
        assertEquals(TargetRef.Object(rebels.last()), attachedTo(rebelBlade))
        expect { stack.isEmpty() }
    }

    // CR 301.5c, 608.2d: the same where attaching is optional, and where another Equipment is attached to the tokens
    @Test
    fun theOneOfTwoTokensIsChosenForAnyEquipment() {
        scenario {
            alice.battlefield(litters)
            alice.hand(nomadSaddle)
            alice.castsWithoutCosts(nomadSaddle)
            resolveAll()
            answer(Answer.YesNo(true))
            val warriors = tokens("Warrior Token")
            assertEquals(warriors.toSet(), offered())
            answer(Answer.Objects(listOf(warriors.last())))
            assertEquals(TargetRef.Object(warriors.last()), attachedTo(nomadSaddle))
        }
        scenario {
            alice.battlefield(litters, girdle, strider)
            alice.hand(recruit)
            alice.castsWithoutCosts(recruit)
            resolveAll()
            assertEquals(allOf(girdle), offered())
            alice.chooses(girdle)
            val warriors = tokens("Kor Warrior Token")
            assertEquals(warriors.toSet(), offered())
            answer(Answer.Objects(listOf(warriors.last())))
            assertEquals(TargetRef.Object(warriors.last()), attachedTo(girdle))
        }
    }
}
