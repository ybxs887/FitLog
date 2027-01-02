import com.personal.fitlog.core.Engine
import com.personal.fitlog.model.LibraryExercise
import com.personal.fitlog.ui.train.planExerciseFromLibrary
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** V2.17.0：不同动作不同卡片 / 青蛙趴按次数 / 休息可为 0 / HIIT 不再当成有氧。 */
class V2170FeatureTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val exercises: List<LibraryExercise> = json.decodeFromString(
        ListSerializer(LibraryExercise.serializer()),
        File("src/main/assets/exercises.json").readText(Charsets.UTF_8)
    )
    private fun lib(id: String) = exercises.first { it.id == id }

    @Test
    fun frogPose_isRepBased_andWgsRestIsZero() {
        val frog = lib("6292")
        assertFalse("青蛙趴拉伸应按次数而不是计时", frog.isDuration)
        assertTrue("步骤应写明按次数", frog.steps.any { it.contains("次") })
        assertTrue("tip 应写明按次数", frog.tip.contains("每侧 8~10 次"))
        val wgs = lib("4633")
        assertEquals("伟大的拉伸无需强制休息", 0, wgs.restSec)
        assertFalse(wgs.isDuration)
    }

    @Test
    fun planExerciseFromLibrary_hasTypeSpecificCardsDefaults() {
        // 拉伸：2 组、按次数、无重量/容量、不设休息或沿用 0~600 默认
        val frog = planExerciseFromLibrary(lib("6292"))
        assertFalse(frog.isDuration)
        assertEquals("bodyweight_reps", frog.metricType)
        assertEquals(2, frog.sets)
        assertEquals(10, frog.minReps)
        assertEquals(10, frog.maxReps)
        assertEquals(0.0, frog.weightKg, 0.001)
        assertEquals(0.0, frog.stepKg, 0.001)
        assertFalse(frog.perSide)

        // 动态热身（伟大的拉伸）：每侧 6 次、休息 0 秒
        val wgs = planExerciseFromLibrary(lib("4633"))
        assertEquals("bodyweight_reps", wgs.metricType)
        assertEquals(0, wgs.restSec)
        assertTrue(wgs.perSide)
        assertEquals(6, wgs.minReps)
        assertEquals(6, wgs.maxReps)

        // 计时型静态拉伸保持秒数记录
        val plank = planExerciseFromLibrary(lib("0463"))
        assertEquals("duration_sec", plank.metricType)
        assertTrue(plank.isDuration)
        assertEquals(0.0, plank.weightKg, 0.001)
        assertEquals(0.0, plank.stepKg, 0.001)

        // HIIT 按轮数 × 每组时长/次数 + 休息，不再变成有氧分+km
        val jj = planExerciseFromLibrary(lib("3094"))
        assertEquals("duration_sec", jj.metricType)
        assertTrue(jj.isDuration)
        assertEquals(3, jj.sets)
        assertEquals(30, jj.minReps)
        assertEquals(30, jj.maxReps)
        assertTrue(jj.restSec > 0)
        assertEquals(0.0, jj.weightKg, 0.001)
        val burpee = planExerciseFromLibrary(lib("1160"))
        assertEquals("bodyweight_reps", burpee.metricType)
        assertEquals(12, burpee.minReps)

        // 有氧器械仍归入有氧卡片
        val cardioLib = exercises.first { it.trainingType == "cardio" && it.equipment.contains("跑步机") }
        val cardio = planExerciseFromLibrary(cardioLib)
        assertEquals("cardio_dist_time", cardio.metricType)
        assertEquals(1, cardio.sets)
    }

    @Test
    fun inferMetricType_handlesOldHiitPlansWithoutMetricType() {
        assertEquals("duration_sec", Engine.inferMetricType("开合跳", "cardio", true, true))
        assertEquals("bodyweight_reps", Engine.inferMetricType("波比跳", "cardio", false, true))
        assertEquals("duration_sec", Engine.inferMetricType("原地高抬腿", "cardio", true, true))
        // 划船机间歇仍按有氧区间处理，不受 HIIT 规则影响
        assertEquals("cardio_dist_time", Engine.inferMetricType("划船机间歇（快1分慢1分）", "cardio", true, true))
        // 普通有氧不变
        assertEquals("cardio_dist_time", Engine.inferMetricType("爬坡快走", "cardio", true, true))
    }
}
