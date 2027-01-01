package com.personal.fitlog.ui.train

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.core.muscle.MovementPoseSpec
import com.personal.fitlog.core.muscle.MuscleCatalogRepo
import com.personal.fitlog.model.LibraryExercise
import com.personal.fitlog.ui.theme.LocalFitPalette
import kotlin.math.sqrt

/** 100% original code-drawn two-pose biomechanics schematic (start -> end) with muscle highlights & equipment. */

private data class JP(val hip: Offset, val shoulder: Offset, val elbow: Offset, val hand: Offset, val knee: Offset, val ankle: Offset)

private data class PoseSpec(
    val s: JP, val e: JP,
    val equip: String,
    val arrow: Pair<Offset, Offset>? = null, // motion path in local panel coordinates
    val phaseWord: Pair<String, String> = Pair("起始", "结束")
)

private fun off(x: Number, y: Number) = Offset(x.toFloat(), y.toFloat())
private fun lerp(a: Offset, b: Offset, t: Float) = Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
private fun len(dx: Float, dy: Float) = sqrt(dx * dx + dy * dy)

private fun standingPose(hx: Float = 58f, hy: Float = 78f, exOff: Float = 4f, eyOff: Float = 20f, hxOff: Float = 6f, hyOff: Float = 38f): JP =
    JP(off(hx, hy), off(hx - 2f, hy - 36f), off(hx + exOff, hy - 16f + eyOff - 20f), off(hx + hxOff, hy - 36f + hyOff), off(hx + 2f, hy + 27f), off(hx, 134f))

private fun poseSpecFor(pose: String, equip: String): PoseSpec {
    // Normalized canvas box: width 120, height 150, floor at y=136.
    return when (pose) {
        "bench_press" -> PoseSpec(
            JP(off(48, 92), off(28, 92), off(38, 74), off(38, 54), off(66, 96), off(74, 134)),
            JP(off(48, 92), off(28, 92), off(33, 64), off(36, 44), off(66, 96), off(74, 134)),
            equip, Pair(off(38, 54), off(36, 40)), Pair("下放触胸", "推起伸直")
        )
        "incline_press", "decline_press" -> {
            val sl = if (pose == "decline_press") -14f else 18f
            PoseSpec(
                JP(off(52, 98), off(36, 98 - sl), off(42, 84 - sl), off(40, 68 - sl), off(72, 98), off(78, 134)),
                JP(off(52, 98), off(36, 98 - sl), off(38, 74 - sl), off(38, 52 - sl), off(72, 98), off(78, 134)),
                equip, Pair(off(40, 68 - sl), off(38, 48 - sl)), Pair("吸气下放", "呼气推起")
            )
        }
        "chest_fly" -> PoseSpec(
            JP(off(52, 92), off(32, 90), off(28, 70), off(38, 52), off(70, 96), off(76, 134)),
            JP(off(52, 92), off(32, 90), off(50, 66), off(56, 52), off(70, 96), off(76, 134)),
            equip, Pair(off(38, 52), off(56, 52)), Pair("打开拉伸", "环抱夹紧")
        )
        "overhead_press" -> PoseSpec(
            JP(off(56, 78), off(56, 42), off(42, 58), off(52, 44), off(58, 106), off(56, 134)),
            JP(off(56, 78), off(56, 42), off(60, 26), off(58, 10), off(58, 106), off(56, 134)),
            equip, Pair(off(52, 44), off(58, 10)), Pair("杠铃至肩", "垂直举过头顶")
        )
        "lateral_raise", "front_raise" -> PoseSpec(
            JP(off(58, 78), off(58, 42), off(56, 66), off(58, 88), off(58, 106), off(58, 134)),
            JP(off(58, 78), off(58, 42), if (pose == "lateral_raise") off(78, 52) else off(80, 42), if (pose == "lateral_raise") off(96, 54) else off(100, 40), off(58, 106), off(58, 134)),
            equip, Pair(off(58, 88), if (pose == "lateral_raise") off(96, 54) else off(100, 40)), Pair("手臂垂放", "抬至肩平")
        )
        "pulldown", "pullup", "straight_arm_pulldown" -> PoseSpec(
            JP(off(56, 86), off(56, 50), off(62, 26), off(62, 12), off(64, 108), off(64, 134)),
            JP(off(56, 86), off(56, 50), if (pose == "straight_arm_pulldown") off(76, 52) else off(72, 50), if (pose == "straight_arm_pulldown") off(90, 66) else off(78, 58), off(64, 108), off(64, 134)),
            equip, Pair(off(62, 12), off(78, 58)), Pair("握杠悬起", if (pose == "pullup") "拉起至下巴过杠" else "拉向下胸")
        )
        "row_seated", "row_bent" -> {
            val base = if (pose == "row_seated") JP(off(52, 104), off(52, 66), off(70, 74), off(88, 80), off(74, 106), off(92, 134))
            else JP(off(54, 76), off(74, 84), off(80, 102), off(84, 118), off(62, 104), off(62, 134))
            val end = if (pose == "row_seated") base.copy(elbow = off(40, 78), hand = off(60, 82)) else base.copy(elbow = off(64, 76), hand = off(74, 88))
            PoseSpec(base, end, equip, Pair(base.hand, end.hand), Pair("手臂前伸", "肘拉向腰"))
        }
        "face_pull", "rear_delt_fly" -> PoseSpec(
            JP(off(56, 80), off(54, 44), off(72, 36), off(94, 30), off(58, 108), off(56, 134)),
            JP(off(56, 80), off(54, 44), off(40, 44), off(54, 40), off(58, 108), off(56, 134)),
            equip, Pair(off(94, 30), off(50, 40)), Pair("绳索前伸", "拉向面/眉")
        )
        "biceps_curl", "hammer_curl" -> PoseSpec(
            JP(off(56, 78), off(56, 42), off(54, 66), off(56, 92), off(58, 106), off(56, 134)),
            JP(off(56, 78), off(56, 42), off(54, 66), off(68, 48), off(58, 106), off(56, 134)),
            equip, Pair(off(56, 92), off(68, 48)), Pair("手臂下放", "弯举至肩前")
        )
        "triceps_ext" -> PoseSpec(
            JP(off(56, 78), off(56, 42), off(54, 64), off(66, 62), off(58, 106), off(56, 134)),
            JP(off(56, 78), off(56, 42), off(54, 64), off(56, 90), off(58, 106), off(56, 134)),
            equip, Pair(off(66, 62), off(56, 90)), Pair("屈肘靠近", "伸肘下压")
        )
        "dip", "pushup" -> PoseSpec(
            JP(off(66, 66), off(40, 62), off(46, 78), off(38, 90), off(88, 92), off(104, 120)),
            JP(off(66, 66), off(40, 62), off(52, 52), off(38, 72), off(88, 92), off(104, 120)),
            equip, Pair(off(66, 66), off(66, 88)), Pair("撑起高位", "屈肘下放")
        )
        "squat", "front_squat", "goblet_squat" -> PoseSpec(
            JP(off(56, 78), off(56, 42), off(48, 58), off(70, 54), off(58, 106), off(56, 134)),
            JP(off(58, 104), off(72, 74), off(62, 86), off(82, 86), off(76, 110), off(56, 134)),
            equip, Pair(off(56, 44), off(70, 74)), Pair("站立支撑", "屈髋屈膝下蹲")
        )
        "deadlift", "romanian_deadlift" -> PoseSpec(
            JP(off(56, 78), off(56, 42), off(58, 66), off(60, 90), off(58, 106), off(56, 134)),
            JP(off(50, 92), off(72, 96), off(72, 114), off(72, 128), off(64, 114), off(56, 134)),
            equip, Pair(off(72, 128), off(60, 90)), Pair("杠铃落地/膝下", "伸髋锁定站立")
        )
        "leg_press", "leg_extension", "leg_curl" -> PoseSpec(
            JP(off(44, 104), off(32, 72), off(30, 90), off(44, 92), off(66, 96), off(84, 70)),
            JP(off(44, 104), off(32, 72), off(30, 90), off(44, 92), off(76, 98), if (pose == "leg_extension") off(96, 98) else off(64, 118)),
            equip, Pair(off(84, 70), off(96, 98)), Pair("屈膝回收", "伸膝/弯举控制")
        )
        "lunge" -> PoseSpec(
            JP(off(56, 78), off(56, 42), off(56, 66), off(56, 92), off(60, 106), off(60, 134)),
            JP(off(58, 98), off(58, 62), off(58, 86), off(58, 110), off(80, 108), off(88, 134)),
            equip, Pair(off(56, 78), off(58, 98)), Pair("双脚站立", "前后弓步下沉")
        )
        "hip_thrust" -> PoseSpec(
            JP(off(56, 108), off(34, 90), off(30, 100), off(50, 104), off(70, 92), off(88, 128)),
            JP(off(56, 90), off(34, 80), off(34, 96), off(56, 94), off(76, 86), off(88, 128)),
            equip, Pair(off(56, 108), off(56, 90)), Pair("臀部下沉", "顶髋夹臀")
        )
        "hip_abduction", "hip_adduction" -> PoseSpec(
            JP(off(48, 100), off(40, 68), off(40, 88), off(56, 88), off(68, 106), off(74, 134)),
            JP(off(48, 100), off(40, 68), off(40, 88), off(56, 88), off(84, 106), off(94, 134)),
            equip, Pair(off(68, 106), off(84, 106)), Pair("双腿并拢", "对抗阻力外展")
        )
        "calf_raise" -> PoseSpec(
            JP(off(56, 78), off(56, 42), off(56, 66), off(56, 90), off(58, 106), off(56, 134)),
            JP(off(56, 75), off(56, 39), off(56, 63), off(56, 87), off(58, 102), off(56, 128)),
            equip, Pair(off(56, 134), off(56, 126)), Pair("脚跟落地", "踮脚顶起")
        )
        "glute_kickback" -> PoseSpec(
            JP(off(56, 80), off(64, 52), off(68, 74), off(70, 92), off(58, 108), off(56, 134)),
            JP(off(52, 80), off(68, 58), off(68, 80), off(66, 96), off(40, 104), off(30, 116)),
            equip, Pair(off(58, 108), off(38, 106)), Pair("腿收回站立", "髋伸向后踢")
        )
        "pullover" -> PoseSpec(
            JP(off(48, 96), off(32, 96), off(30, 74), off(34, 56), off(68, 98), off(76, 134)),
            JP(off(48, 96), off(32, 96), off(14, 102), off(8, 118), off(68, 98), off(76, 134)),
            equip, Pair(off(34, 56), off(10, 114)), Pair("哑铃至胸上", "直臂弧线后落")
        )
        "med_ball_pass" -> PoseSpec(
            JP(off(54, 82), off(56, 48), off(62, 58), off(70, 54), off(58, 108), off(56, 134)),
            JP(off(54, 82), off(56, 48), off(74, 50), off(96, 50), off(58, 108), off(56, 134)),
            equip, Pair(off(70, 54), off(98, 50)), Pair("药球抱胸前", "爆发向前传球")
        )
        "shrug" -> PoseSpec(
            JP(off(56, 80), off(56, 46), off(56, 70), off(56, 96), off(58, 106), off(56, 134)),
            JP(off(56, 78), off(56, 40), off(56, 64), off(56, 90), off(58, 106), off(56, 134)),
            equip, Pair(off(56, 96), off(56, 90)), Pair("肩部下沉", "耸肩提杠")
        )
        "plank" -> PoseSpec(
            JP(off(62, 96), off(38, 100), off(32, 118), off(24, 132), off(86, 112), off(104, 132)),
            JP(off(62, 92), off(38, 98), off(32, 118), off(24, 132), off(86, 110), off(104, 132)),
            "mat", null, Pair("收紧核心", "保持直线")
        )
        "crunch", "russian_twist", "bird_dog", "ab_wheel" -> PoseSpec(
            JP(off(66, 116), off(40, 114), off(36, 98), off(44, 92), off(86, 108), off(96, 132)),
            JP(off(64, 112), off(52, 86), off(44, 74), off(56, 70), off(86, 108), off(96, 132)),
            equip, Pair(off(40, 114), off(52, 86)), Pair("起始收缩", "控制卷起")
        )
        "back_extension" -> PoseSpec(
            JP(off(58, 88), off(46, 70), off(42, 80), off(50, 76), off(70, 104), off(74, 134)),
            JP(off(58, 88), off(64, 70), off(58, 78), off(68, 72), off(70, 104), off(74, 134)),
            equip, Pair(off(46, 70), off(64, 70)), Pair("屈髋俯身", "挺髋直立")
        )
        "cardio_run", "cardio_stairs", "hiit_knees" -> PoseSpec(
            JP(off(56, 78), off(56, 44), off(44, 58), off(62, 52), off(62, 104), off(56, 134)),
            JP(off(56, 76), off(56, 42), off(64, 56), off(46, 48), off(76, 86), off(80, 104)),
            equip, Pair(off(80, 104), off(78, 84)), Pair("后摆蹬地", "抬膝摆臂")
        )
        "cardio_bike" -> PoseSpec(
            JP(off(52, 84), off(62, 52), off(76, 60), off(88, 66), off(68, 104), off(74, 128)),
            JP(off(52, 84), off(62, 52), off(76, 60), off(88, 66), off(64, 110), off(60, 128)),
            equip, null, Pair("踩踏一圈", "匀速呼吸")
        )
        "cardio_rower" -> PoseSpec(
            JP(off(46, 96), off(38, 64), off(52, 76), off(70, 80), off(62, 100), off(78, 128)),
            JP(off(70, 98), off(58, 68), off(48, 78), off(54, 82), off(86, 104), off(84, 128)),
            equip, Pair(off(70, 80), off(54, 82)), Pair("蹬腿送髋", "拉手入腹")
        )
        "cardio_elliptical" -> PoseSpec(
            JP(off(56, 84), off(58, 50), off(72, 60), off(86, 54), off(68, 108), off(82, 130)),
            JP(off(56, 84), off(58, 50), off(46, 56), off(40, 48), off(56, 108), off(52, 130)),
            equip, null, Pair("交替迈步", "手脚协同")
        )
        "cardio_skierg" -> PoseSpec(
            JP(off(56, 76), off(56, 40), off(62, 22), off(60, 10), off(58, 104), off(56, 134)),
            JP(off(52, 96), off(62, 68), off(56, 88), off(56, 104), off(68, 114), off(56, 134)),
            equip, Pair(off(60, 10), off(56, 104)), Pair("双手高举握把", "屈髋俯身下拉")
        )
        "hiit_burpee" -> PoseSpec(
            JP(off(58, 84), off(64, 64), off(72, 90), off(76, 116), off(62, 104), off(56, 134)),
            JP(off(68, 108), off(42, 110), off(38, 122), off(36, 134), off(92, 118), off(106, 134)),
            "mat", Pair(off(64, 64), off(42, 110)), Pair("下蹲双手撑地", "后跳成俯卧撑位")
        )
        "hiit_jump" -> PoseSpec(
            JP(off(56, 86), off(56, 50), off(52, 72), off(54, 96), off(62, 108), off(58, 134)),
            JP(off(56, 62), off(56, 26), off(42, 12), off(34, 4), off(72, 78), off(74, 104)),
            "mat", Pair(off(54, 96), off(34, 4)), Pair("屈膝蓄力", "向上伸展跳起")
        )
        "hiit_mountain" -> PoseSpec(
            JP(off(68, 106), off(42, 110), off(40, 122), off(38, 134), off(86, 120), off(102, 134)),
            JP(off(68, 106), off(42, 110), off(40, 122), off(38, 134), off(58, 114), off(48, 130)),
            "mat", null, Pair("支撑稳定", "交替提膝")
        )
        "wrist_curl", "wrist_extension" -> PoseSpec(
            JP(off(48, 106), off(46, 72), off(62, 100), off(78, 110), off(72, 104), off(74, 134)),
            JP(off(48, 106), off(46, 72), off(62, 100), off(78, 92), off(72, 104), off(74, 134)),
            equip, Pair(off(78, 110), off(78, 92)),
            phaseWord = if (pose == "wrist_extension") Pair("掌心朝下", "伸腕抬起") else Pair("前臂贴腿", "屈腕卷起")
        )
        "farmer_walk" -> PoseSpec(
            JP(off(56, 82), off(56, 46), off(54, 68), off(52, 92), off(60, 108), off(56, 134)),
            JP(off(58, 82), off(58, 46), off(60, 68), off(62, 92), off(72, 108), off(84, 134)),
            equip, null, Pair("持重站立", "稳定行走")
        )
        "stretch_forearm" -> PoseSpec(
            JP(off(56, 82), off(56, 46), off(74, 52), off(94, 58), off(58, 108), off(56, 134)),
            JP(off(56, 82), off(56, 46), off(76, 50), off(96, 46), off(58, 108), off(56, 134)),
            equip, Pair(off(94, 58), off(96, 46)), Pair("伸肘抬臂", "手腕后伸牵拉")
        )
        "stretch_biceps" -> PoseSpec(
            JP(off(58, 82), off(56, 46), off(74, 52), off(94, 56), off(62, 110), off(64, 134)),
            JP(off(62, 82), off(60, 46), off(80, 50), off(100, 48), off(68, 110), off(74, 134)),
            equip, Pair(off(58, 82), off(62, 82)), Pair("手臂伸直", "转体拉开")
        )
        "stretch_calf" -> PoseSpec(
            JP(off(58, 84), off(64, 50), off(82, 56), off(98, 60), off(70, 112), off(56, 134)),
            JP(off(58, 84), off(64, 50), off(82, 56), off(98, 60), off(64, 108), off(48, 134)),
            equip, Pair(off(56, 134), off(48, 134)), Pair("扶墙弓步", "后腿伸直踩跟")
        )
        "stretch_neck" -> PoseSpec(
            JP(off(56, 112), off(56, 76), off(52, 94), off(48, 108), off(78, 112), off(104, 132)),
            JP(off(56, 112), off(56, 76), off(52, 94), off(48, 108), off(78, 112), off(104, 132)),
            equip, Pair(off(50, 58), off(66, 64)), Pair("头颈中立", "缓慢侧屈")
        )
        "stretch_chest" -> PoseSpec(
            JP(off(58, 82), off(56, 46), off(74, 48), off(94, 44), off(62, 110), off(64, 134)),
            JP(off(62, 82), off(60, 46), off(78, 48), off(96, 44), off(68, 110), off(74, 134)),
            equip, Pair(off(58, 82), off(64, 82)), Pair("前臂贴墙", "身体转离牵拉")
        )
        "stretch_back" -> PoseSpec(
            JP(off(58, 80), off(58, 44), off(56, 62), off(58, 40), off(60, 108), off(58, 134)),
            JP(off(54, 84), off(66, 58), off(76, 64), off(92, 64), off(58, 110), off(56, 134)),
            equip, Pair(off(58, 44), off(66, 58)), Pair("坐直延展", "旋转/前屈")
        )
        "stretch_kneel" -> PoseSpec(
            JP(off(58, 94), off(58, 58), off(62, 82), off(74, 96), off(84, 102), off(98, 130)),
            JP(off(62, 90), off(62, 54), off(64, 78), off(76, 92), off(84, 102), off(98, 130)),
            equip, Pair(off(58, 94), off(62, 90)), Pair("后膝点地", "重心前移开髋")
        )
        "stretch_hip", "stretch_ham", "stretch_seated", "stretch_neck" -> PoseSpec(
            JP(off(56, 112), off(56, 76), off(62, 98), off(76, 112), off(84, 112), off(108, 132)),
            JP(off(56, 112), off(70, 92), off(80, 106), off(98, 120), off(84, 112), off(108, 132)),
            equip, Pair(off(56, 76), off(70, 92)), Pair("坐姿起始", "缓慢前屈牵拉")
        )
        "foam_calf", "foam_quad", "foam_back", "foam_glute", "foam_thoracic", "foam_general" -> PoseSpec(
            JP(off(62, 104), off(42, 98), off(34, 114), off(26, 132), off(82, 112), off(98, 132)),
            JP(off(58, 100), off(38, 94), off(30, 112), off(24, 132), off(78, 110), off(94, 132)),
            "foam_roller", Pair(off(62, 104), off(58, 100)), Pair("轴在下方", "缓慢滚动按压")
        )
        "warmup_arm", "warmup_dynamic", "warmup_hip" -> PoseSpec(
            JP(off(56, 78), off(56, 42), off(74, 50), off(92, 48), off(58, 106), off(56, 134)),
            JP(off(56, 78), off(56, 42), off(70, 32), off(82, 20), off(58, 106), off(56, 134)),
            "mat", Pair(off(92, 48), off(82, 20)), Pair("自然站姿", "动态活动关节")
        )
        else -> PoseSpec(
            JP(off(56, 78), off(56, 42), off(56, 66), off(56, 90), off(58, 106), off(56, 134)),
            JP(off(56, 98), off(66, 68), off(60, 78), off(76, 80), off(74, 108), off(56, 134)),
            equip, null, Pair("起始位", "发力位")
        )
    }
}

private fun hexAlphaCol(c: Color, a: Float) = c.copy(alpha = a)

private fun DrawScope.drawJointFigure(
    jp: JP, sc: Float, ox: Float, oy: Float, weights: Map<String, Float>, isDark: Boolean, showLabels: Boolean
) {
    fun P(p: Offset) = Offset(ox + p.x * sc, oy + p.y * sc)
    val baseLimb = if (isDark) Color(0xFF4B5563) else Color(0xFFD1D5DB)
    val farLimb = if (isDark) Color(0xFF374151) else Color(0xFFB8C0CC)
    val bodyFill = if (isDark) Color(0xFF6B7280) else Color(0xFF9CA3AF)
    val prim = Color(0xFFF43F5E)
    val sec = Color(0xFFF59E0B)

    fun seg(a: Offset, b: Offset, w: Float, c: Color) {
        drawLine(c, P(a), P(b), strokeWidth = w * sc, cap = StrokeCap.Round)
    }
    fun subSeg(a: Offset, b: Offset, t0: Float, t1: Float, w: Float, slug: String) {
        val wt = weights[slug] ?: 0f
        if (wt > 0.15f) {
            val col = if (wt >= 0.7f) prim else sec
            seg(lerp(a, b, t0), lerp(a, b, t1), w, col.copy(alpha = (0.45f + 0.55f * wt).coerceIn(0f, 1f)))
        }
    }
    fun capAt(p: Offset, r: Float, slug: String) {
        val wt = weights[slug] ?: 0f
        drawCircle(if (wt > 0.15f) (if (wt >= 0.7f) prim else sec).copy(alpha = 0.9f) else bodyFill, radius = r * sc, center = P(p))
    }

    // Far limbs (slightly offset for depth)
    val farOff = Offset(3.5f, -1.5f)
    seg(jp.hip + farOff, jp.knee + farOff, 10f, farLimb)
    seg(jp.knee + farOff, jp.ankle + farOff, 8.5f, farLimb)
    seg(jp.shoulder + farOff, jp.elbow + farOff, 8f, farLimb)
    seg(jp.elbow + farOff, jp.hand + farOff, 6.8f, farLimb)

    // Torso (tapered polygon from hip to shoulder)
    val tDir = (jp.shoulder - jp.hip)
    val tLen = len(tDir.x, tDir.y).coerceAtLeast(1f)
    val perp = Offset(-tDir.y / tLen, tDir.x / tLen)
    val hipHalf = 10.5f; val shHalf = 13f
    val poly = Path().apply {
        val p1 = P(jp.hip + perp * hipHalf)
        val p2 = P(jp.shoulder + perp * shHalf)
        val p3 = P(jp.shoulder - perp * shHalf)
        val p4 = P(jp.hip - perp * hipHalf)
        moveTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); lineTo(p4.x, p4.y); close()
    }
    drawPath(poly, bodyFill)
    // Muscle overlays on torso
    subSeg(jp.hip, jp.shoulder, 0.45f, 0.95f, 18f, "chest")
    subSeg(jp.hip, jp.shoulder, 0.2f, 0.88f, 14f, "lats")
    subSeg(jp.hip, jp.shoulder, 0.1f, 0.55f, 16f, "abs")
    subSeg(jp.hip, jp.shoulder, 0.15f, 0.65f, 10f, "obliques")
    subSeg(jp.hip, jp.shoulder, 0.55f, 0.95f, 11f, "upper-back")
    subSeg(jp.hip, jp.shoulder, 0.1f, 0.6f, 10f, "lower-back")
    capAt(lerp(jp.hip, jp.shoulder, 0.05f) + perp * 7f, 9f, "gluteal")

    // Near leg with quads / hamstrings / calves
    seg(jp.hip, jp.knee, 11.5f, bodyFill)
    subSeg(jp.hip, jp.knee, 0.12f, 0.92f, 11f, "quadriceps")
    subSeg(jp.hip, jp.knee, 0.12f, 0.9f, 8f, "hamstring")
    seg(jp.knee, jp.ankle, 9f, bodyFill)
    subSeg(jp.knee, jp.ankle, 0.15f, 0.85f, 9.5f, "calves")
    drawCircle(bodyFill, radius = 5.5f * sc, center = P(jp.knee))
    // Foot
    seg(jp.ankle + Offset(-3f, 0f), jp.ankle + Offset(11f, 0f), 5f, if (isDark) Color(0xFF6B7280) else Color(0xFF6B7280))

    // Neck & head
    val uDir = tDir / tLen
    val neckTop = jp.shoulder + uDir * 8f
    seg(jp.shoulder, neckTop, 8f, bodyFill)
    subSeg(jp.hip, neckTop, 0.9f, 1.05f, 9f, "trapezius")
    val headC = jp.shoulder + uDir * 18f + perp * 1f
    drawCircle(if (isDark) Color(0xFFE5E7EB) else Color(0xFFF3F4F6), radius = 10.5f * sc, center = P(headC))
    drawCircle(if (isDark) Color(0xFF6B7280) else Color(0xFF6B7280), radius = 10.5f * sc, center = P(headC), style = Stroke(width = 1.6f * sc))

    // Near arm with delts / biceps / triceps
    capAt(jp.shoulder, 7.5f, "side-delts")
    val fw = weights["front-delts"] ?: 0f
    if (fw > 0.2f) drawCircle(prim.copy(alpha = (0.4f + 0.5f * fw).coerceAtMost(1f)), radius = 6f * sc, center = P(jp.shoulder + perp * 4f))
    val rw = weights["rear-delts"] ?: 0f
    if (rw > 0.2f) drawCircle(prim.copy(alpha = (0.4f + 0.5f * rw).coerceAtMost(1f)), radius = 5.5f * sc, center = P(jp.shoulder - perp * 5f))
    seg(jp.shoulder, jp.elbow, 8.5f, bodyFill)
    subSeg(jp.shoulder, jp.elbow, 0.2f, 0.85f, 7f, "biceps")
    subSeg(jp.shoulder, jp.elbow, 0.2f, 0.85f, 5.5f, "triceps")
    drawCircle(bodyFill, radius = 4f * sc, center = P(jp.elbow))
    seg(jp.elbow, jp.hand, 6.8f, bodyFill)
    subSeg(jp.elbow, jp.hand, 0.1f, 0.7f, 5f, "forearm")
}

private fun DrawScope.drawEquip(equip: String, jp: JP, sc: Float, ox: Float, oy: Float, isDark: Boolean) {
    fun P(p: Offset) = Offset(ox + p.x * sc, oy + p.y * sc)
    val metal = if (isDark) Color(0xFF9CA3AF) else Color(0xFF475569)
    val frame = if (isDark) Color(0xFF64748B) else Color(0xFF94A3B8)
    val pad = if (isDark) Color(0xFF334155) else Color(0xFFCBD5E1)
    val accent = Color(0xFFEF4444)
    val sw = 3.2f * sc

    fun line(a: Offset, b: Offset, w: Float = sw, c: Color = metal) = drawLine(c, P(a), P(b), strokeWidth = w, cap = StrokeCap.Round)
    fun plateAt(p: Offset, r: Float) {
        drawCircle(accent.copy(alpha = 0.85f), radius = r * sc, center = P(p))
        drawCircle(Color(0xFFF8FAFC), radius = (r * 0.3f) * sc, center = P(p))
    }
    fun dumbbellAt(p: Offset) {
        line(p + Offset(-8f, 0f), p + Offset(8f, 0f), 3f * sc, metal)
        drawRoundRect(metal, P(p + Offset(-10f, -6f)), Size(4f * sc, 12f * sc), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f * sc))
        drawRoundRect(metal, P(p + Offset(6f, -6f)), Size(4f * sc, 12f * sc), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f * sc))
    }

    when (equip) {
        "bench_bar", "bench_db", "smith_flat", "machine_press" -> {
            drawRoundRect(pad, P(off(18, 93)), Size(66 * sc, 6 * sc), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f * sc))
            line(off(26, 99), off(26, 136), 4f * sc, frame); line(off(72, 99), off(72, 136), 4f * sc, frame)
            line(off(18, 136), off(84, 136), 3f * sc, frame)
            if (equip.contains("smith")) { line(off(96, 18), off(96, 136), 3f * sc, frame); line(off(20, 20), off(102, 20), 3f * sc, frame) }
            if (equip == "bench_db") { dumbbellAt(jp.hand); dumbbellAt(jp.hand + Offset(4f, -3f)) }
            else { line(jp.hand + Offset(-18f, 0f), jp.hand + Offset(18f, 0f), 3.5f * sc); plateAt(jp.hand - Offset(16f, 0f), 10f); plateAt(jp.hand + Offset(16f, 0f), 10f) }
        }
        "incline_db", "incline_bar" -> {
            line(off(54, 104), off(26, 78), 8f * sc, pad)
            line(off(54, 104), off(82, 104), 7f * sc, pad)
            line(off(30, 86), off(28, 136), 4f * sc, frame); line(off(76, 106), off(76, 136), 4f * sc, frame)
            line(off(20, 136), off(86, 136), 3f * sc, frame)
            if (equip == "incline_db") dumbbellAt(jp.hand)
            else { line(jp.hand + Offset(-18f, 0f), jp.hand + Offset(18f, 0f), 3.5f * sc); plateAt(jp.hand - Offset(16f, 0f), 10f); plateAt(jp.hand + Offset(16f, 0f), 10f) }
        }
        "cable_fly", "lat_tower", "high_cable", "low_cable" -> {
            line(off(106, 12), off(106, 136), 4f * sc, frame)
            line(off(98, 136), off(114, 136), 5f * sc, frame)
            drawRoundRect(metal.copy(alpha = 0.35f), P(off(101, 18)), Size(10 * sc, 44 * sc), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f * sc))
            val anchor = if (equip == "low_cable") off(102, 122) else off(102, 18)
            drawCircle(metal, radius = 5f * sc, center = P(anchor))
            line(anchor, jp.hand, 2f * sc, if (isDark) Color(0xFFE5E7EB) else Color(0xFF334155))
            line(jp.hand + Offset(-6f, 0f), jp.hand + Offset(6f, 0f), 4f * sc, accent)
            if (equip == "lat_tower") { drawRoundRect(pad, P(off(44, 104)), Size(26 * sc, 5 * sc)); line(off(52, 109), off(52, 134), 3f * sc, frame) }
        }
        "pec_deck_machine", "machine_ohp", "machine_lateral", "preacher_machine", "hip_machine" -> {
            drawRoundRect(pad, P(off(26, 96)), Size(44 * sc, 7 * sc), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f * sc))
            drawRoundRect(pad, P(off(24, 60)), Size(8 * sc, 38 * sc), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f * sc))
            drawRoundRect(metal.copy(alpha = 0.4f), P(off(94, 20)), Size(14 * sc, 108 * sc), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f * sc))
            line(off(44, 100), off(44, 136), 4f * sc, frame)
            line(jp.shoulder, jp.hand, 2.5f * sc, metal)
        }
        "pullup_bar" -> {
            line(off(18, 12), off(108, 12), 4.5f * sc, metal)
            line(off(104, 12), off(104, 136), 4.5f * sc, frame)
            line(off(20, 12), off(20, 40), 3f * sc, frame)
        }
        "dip_bars" -> {
            line(off(18, 86), off(56, 86), 4.5f * sc, metal)
            line(off(24, 86), off(24, 136), 4f * sc, frame); line(off(50, 86), off(50, 136), 4f * sc, frame)
        }
        "db_curl", "hammer_db", "db_front", "db_lateral", "db_triceps", "db_rear", "db_row", "db_free" -> {
            dumbbellAt(jp.hand)
            if (equip != "db_curl" && equip != "db_lateral" && equip != "db_front" && equip != "db_triceps") dumbbellAt(jp.hand + Offset(4f, -3f))
        }
        "bar_ohp", "bb_free", "bb_row", "bb_squat", "smith_ohp", "smith_squat", "hack_squat" -> {
            val barP = if (equip.contains("squat")) lerp(jp.shoulder, jp.hand, 0.5f) else jp.hand
            line(barP + Offset(-20f, 0f), barP + Offset(20f, 0f), 4f * sc, metal)
            plateAt(barP - Offset(16f, 0f), 11f); plateAt(barP + Offset(16f, 0f), 11f)
            if (equip.contains("smith")) { line(off(100, 10), off(100, 136), 3.5f * sc, frame); line(off(24, 14), off(104, 14), 3f * sc, frame) }
        }
        "kettlebell" -> {
            drawCircle(metal, radius = 8f * sc, center = P(jp.hand + Offset(0f, 6f)))
            drawArc(metal, startAngle = 180f, sweepAngle = 180f, useCenter = false, topLeft = P(jp.hand + Offset(-5f, -4f)), size = Size(10f * sc, 10f * sc), style = Stroke(width = 3f * sc))
        }
        "leg_press_sled" -> {
            line(off(74, 52), off(106, 112), 6f * sc, metal)
            plateAt(off(88, 76), 11f); plateAt(off(96, 92), 11f)
            line(off(42, 112), off(26, 76), 9f * sc, pad)
            line(off(46, 110), off(68, 106), 8f * sc, pad)
            line(off(32, 104), off(32, 136), 4f * sc, frame)
        }
        "ext_machine", "curl_machine", "abductor_machine", "calf_machine" -> {
            drawRoundRect(pad, P(off(34, 102)), Size(34 * sc, 7 * sc), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f * sc))
            drawRoundRect(pad, P(off(30, 68)), Size(7 * sc, 36 * sc), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f * sc))
            line(off(44, 108), off(44, 136), 4f * sc, frame)
            line(jp.knee, jp.ankle, 3f * sc, accent)
            drawCircle(metal, radius = 6f * sc, center = P(jp.ankle))
        }
        "roman_chair" -> {
            line(off(44, 88), off(64, 106), 6f * sc, pad); line(off(56, 106), off(78, 106), 5f * sc, pad)
            line(off(56, 108), off(56, 136), 4f * sc, frame); line(off(74, 108), off(78, 136), 4f * sc, frame)
        }
        "mat", "body_mat_only" -> drawRoundRect(pad.copy(alpha = 0.6f), P(off(14, 134)), Size(96 * sc, 4 * sc), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f * sc))
        "wall" -> {
            line(off(104, 18), off(104, 136), 5f * sc, frame)
            line(off(96, 136), off(112, 136), 3f * sc, frame)
            line(off(100, 42), off(108, 42), 2f * sc, metal)
        }
        "wrist_curl_bar" -> {
            drawRoundRect(pad, P(off(28, 106)), Size(48 * sc, 6 * sc), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f * sc))
            line(off(34, 112), off(34, 136), 4f * sc, frame)
            line(off(70, 112), off(70, 136), 4f * sc, frame)
            line(jp.hand + Offset(-15f, 0f), jp.hand + Offset(15f, 0f), 3.2f * sc, metal)
            plateAt(jp.hand + Offset(-13f, 0f), 7f)
            plateAt(jp.hand + Offset(13f, 0f), 7f)
        }
        "foam_roller" -> {
            drawRoundRect(pad.copy(alpha = 0.5f), P(off(14, 134)), Size(96 * sc, 3f * sc))
            drawRoundRect(Color(0xFF38BDF8).copy(alpha = 0.85f), P(off(jp.shoulder.x - 4f, jp.shoulder.y - 2f)), Size(34 * sc, 13 * sc), cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f * sc))
        }
        "ball" -> {
            drawCircle(Color(0xFF8B5CF6), radius = 9f * sc, center = P(jp.hand))
        }
        "band_resistance" -> {
            drawLine(accent.copy(alpha = 0.8f), P(off(14, 132)), P(jp.hand), strokeWidth = 3f * sc)
            drawCircle(metal, radius = 5f * sc, center = P(off(14, 132)))
        }
        "treadmill" -> {
            line(off(10, 134), off(104, 134), 7f * sc, pad)
            line(off(100, 134), off(104, 74), 4f * sc, metal)
            line(off(84, 74), off(104, 74), 4f * sc, metal)
        }
        "bike" -> {
            drawCircle(metal, radius = 14f * sc, center = P(off(72, 120)), style = Stroke(width = 3.5f * sc))
            line(off(50, 92), off(72, 120), 4f * sc, frame); line(off(72, 120), off(88, 80), 4f * sc, frame)
            line(off(46, 86), off(62, 86), 6f * sc, pad); line(off(90, 70), off(90, 86), 4f * sc, metal)
        }
        "rower_erg" -> {
            line(off(18, 128), off(106, 128), 4f * sc, frame)
            drawCircle(metal, radius = 12f * sc, center = P(off(102, 112)))
            line(off(102, 112), jp.hand, 2f * sc, metal)
        }
        "elliptical" -> {
            line(off(24, 132), off(102, 132), 4f * sc, frame)
            drawCircle(metal, radius = 10f * sc, center = P(off(88, 122)), style = Stroke(width = 3f * sc))
            line(off(84, 120), jp.hand, 3.5f * sc, frame)
        }
        "stairs_machine" -> {
            for (i in 0 until 5) line(off(18 + i * 15f, 134 - i * 8f), off(34 + i * 15f, 134 - i * 8f), 5f * sc, pad)
            line(off(100, 30), off(100, 136), 3.5f * sc, frame); line(off(80, 56), off(100, 56), 3.5f * sc, metal)
        }
        "skierg_machine" -> {
            line(off(96, 10), off(96, 136), 5f * sc, frame)
            drawCircle(metal, radius = 10f * sc, center = P(off(96, 26)))
            line(off(92, 18), jp.hand, 2.2f * sc, metal)
        }
    }
}

private fun DrawScope.drawArrowBetween(a: Offset, b: Offset, col: Color, sw: Float) {
    drawLine(col, a, b, strokeWidth = sw, cap = StrokeCap.Round)
    val dx = b.x - a.x; val dy = b.y - a.y
    val l = len(dx, dy).coerceAtLeast(1f)
    val ux = dx / l; val uy = dy / l
    val head = sw * 3.2f
    val left = Offset(b.x - ux * head - uy * head * 0.6f, b.y - uy * head + ux * head * 0.6f)
    val right = Offset(b.x - ux * head + uy * head * 0.6f, b.y - uy * head - ux * head * 0.6f)
    val path = Path().apply { moveTo(b.x, b.y); lineTo(left.x, left.y); lineTo(right.x, right.y); close() }
    drawPath(path, col)
}

@Composable
private fun SinglePosePanel(
    jp: JP, equip: String, weights: Map<String, Float>,
    arrow: Pair<Offset, Offset>?,
    isDark: Boolean, modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val sc = minOf(size.width / 120f, size.height / 148f)
        val ox = (size.width - 120f * sc) / 2f
        val oy = (size.height - 148f * sc) / 2f
        // Floor shadow line
        drawLine(if (isDark) Color(0xFF2E3340) else Color(0xFFE2E8F0), Offset(ox + 8 * sc, oy + 137 * sc), Offset(ox + 112 * sc, oy + 137 * sc), strokeWidth = 2f * sc)
        drawJointFigure(jp, sc, ox, oy, weights, isDark, false)
        drawEquip(equip, jp, sc, ox, oy, isDark)
        if (arrow != null) {
            val a = Offset(ox + arrow.first.x * sc, oy + arrow.first.y * sc)
            val b = Offset(ox + arrow.second.x * sc, oy + arrow.second.y * sc)
            drawArrowBetween(a, b, Color(0xFF0EA5E9).copy(alpha = 0.9f), 2.6f * sc)
        }
    }
}

@Composable
fun MovementSchematicView(lib: LibraryExercise, modifier: Modifier = Modifier) {
    val palette = LocalFitPalette.current
    val ver by MuscleCatalogRepo.readyVersion.collectAsState()
    val weights = if (ver >= 0) MuscleCatalogRepo.catalog?.infoForExercise(lib)?.weights ?: emptyMap() else emptyMap()
    val (pose, eqFromSpec) = MovementPoseSpec.classify(lib)
    val spec = poseSpecFor(pose, eqFromSpec)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth().aspectRatio(1.95f), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.weight(1f).fillMaxHeight().background(palette.surfaceAlt, RoundedCornerShape(12.dp))) {
                SinglePosePanel(spec.s, spec.equip, weights, null, palette.isDark, Modifier.fillMaxSize().padding(bottom = 18.dp))
                Text(spec.phaseWord.first, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurfaceVariant, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp))
            }
            Box(modifier = Modifier.size(26.dp).background(palette.accentSoft, CircleShape), contentAlignment = Alignment.Center) {
                Text("→", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText)
            }
            Box(modifier = Modifier.weight(1f).fillMaxHeight().background(palette.surfaceAlt, RoundedCornerShape(12.dp))) {
                SinglePosePanel(spec.e, spec.equip, weights, spec.arrow, palette.isDark, Modifier.fillMaxSize().padding(bottom = 18.dp))
                Text(spec.phaseWord.second, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp))
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).background(Color(0xFFF43F5E), CircleShape)); Spacer(Modifier.width(3.dp))
                    Text("主练", fontSize = 9.5.sp, color = palette.onSurfaceVariant)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).background(Color(0xFFF59E0B), CircleShape)); Spacer(Modifier.width(3.dp))
                    Text("协同", fontSize = 9.5.sp, color = palette.onSurfaceVariant)
                }
            }
            Text("蓝箭头 = 发力移动方向", fontSize = 9.sp, color = palette.onSurfaceVariant)
        }
    }
}

@Composable
fun MovementSchematicThumb(lib: LibraryExercise, modifier: Modifier = Modifier) {
    val palette = LocalFitPalette.current
    val ver by MuscleCatalogRepo.readyVersion.collectAsState()
    val weights = if (ver >= 0) MuscleCatalogRepo.catalog?.infoForExercise(lib)?.weights ?: emptyMap() else emptyMap()
    val (pose, eq) = MovementPoseSpec.classify(lib)
    val spec = poseSpecFor(pose, eq)
    Box(modifier = modifier.clip(RoundedCornerShape(12.dp)).background(palette.surfaceAlt)) {
        SinglePosePanel(spec.e, spec.equip, weights, null, palette.isDark, Modifier.fillMaxSize())
    }
}
