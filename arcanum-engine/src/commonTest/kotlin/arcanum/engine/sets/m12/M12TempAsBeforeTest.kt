package arcanum.engine.sets.m12

import kotlin.test.Test
import kotlin.test.fail

class M12TempAsBeforeTest {
    @Test
    fun whichFailedBefore() {
        val t = M12FixesRestrictedXScenariosTest()
        arcanum.engine.casting.Costs.asBefore = true
        try {
            val all = listOf<Pair<String, () -> Unit>>("creaturesConvokeForARestrictedX" to { t.creaturesConvokeForARestrictedX(); Unit }, "otherManaStillCantBeSpentOnXBesideConvoke" to { t.otherManaStillCantBeSpentOnXBesideConvoke(); Unit }, "artifactsImproviseForARestrictedX" to { t.artifactsImproviseForARestrictedX(); Unit }, "cardsAreDelvedForARestrictedX" to { t.cardsAreDelvedForARestrictedX(); Unit }, "lifeForBlackManaDoesntPayARestrictedX" to { t.lifeForBlackManaDoesntPayARestrictedX(); Unit }, "blackManaNotForGenericCostsDoesntPayARestrictedX" to { t.blackManaNotForGenericCostsDoesntPayARestrictedX(); Unit }, "anotherPlayerPaysForARestrictedX" to { t.anotherPlayerPaysForARestrictedX(); Unit }, "theAssistingPlayerSpendsOnlyBlackManaOnX" to { t.theAssistingPlayerSpendsOnlyBlackManaOnX(); Unit })
            fail("BEFORE " + all.joinToString("\n") { (n, f) -> n + ": " + (runCatching(f).exceptionOrNull()?.let { "FAILS " + it.message?.take(150) } ?: "passes") })
        } finally { arcanum.engine.casting.Costs.asBefore = false }
    }
}
