package com.personal.fitlog.core.muscle

import com.personal.fitlog.model.LibraryExercise

/**
 * Pure-JVM mapping from an exercise to a biomechanics pose template + equipment render style.
 * Used by the original Canvas two-pose movement schematic (100% original, zero third-party media).
 */
object MovementPoseSpec {

    fun classify(ex: LibraryExercise): Pair<String, String> {
        val n = ex.name
        val eq = ex.equipment
        val isCable = eq.contains("绳索") || eq.contains("龙门") || eq.contains("钢索")
        val isDumb = eq.contains("哑铃")
        val isMachine = eq.contains("器械") || eq.contains("史密斯") || eq.contains("插片") || eq.contains("挂片")

        val isHiit = ex.trainingType == "hiit" || ex.category.contains("HIIT")
        val isCardio = ex.trainingType == "cardio" || ((ex.pattern == "cardio") && !isHiit) || n.contains("跑步机") || n.contains("爬坡")
        val pose = when {
            n.contains("泡沫轴") -> when {
                n.contains("小腿") -> "foam_calf"
                n.contains("大腿前") || n.contains("股四") -> "foam_quad"
                n.contains("背") -> "foam_back"
                n.contains("臀") || n.contains("梨状") -> "foam_glute"
                n.contains("胸椎") -> "foam_thoracic"
                else -> "foam_general"
            }
            ex.trainingType == "stretch" || n.contains("拉伸") || n.contains("伸展") -> when {
                n.contains("小臂") || n.contains("前臂") || n.contains("腕") || n.contains("肱桡") -> "stretch_forearm"
                n.contains("颈") || n.contains("斜方") || n.contains("三角肌前") -> "stretch_neck"
                n.contains("胸") || n.contains("肩前") || n.contains("开胸") -> "stretch_chest"
                n.contains("肱二头") || n.contains("二头") -> "stretch_biceps"
                n.contains("背阔") || n.contains("上背") || n.contains("胸椎") || n.contains("开书") || n.contains("旋转") || n.contains("穿针") -> "stretch_back"
                n.contains("髂腰") || n.contains("髋屈") || n.contains("股四") || n.contains("沙发") -> "stretch_kneel"
                n.contains("小腿") || n.contains("腓肠") || n.contains("比目鱼") -> "stretch_calf"
                n.contains("腘绳") || n.contains("腿后侧") || n.contains("前屈") || n.contains("勾脚") -> "stretch_ham"
                n.contains("臀") || n.contains("鸽") || n.contains("梨状") || n.contains("蛙") || n.contains("内收") -> "stretch_hip"
                else -> "stretch_seated"
            }
            isHiit -> when {
                n.contains("波比") -> "hiit_burpee"
                n.contains("登山跑") || n.contains("高抬腿") || n.contains("后踢腿") -> "hiit_knees"
                n.contains("开合") || n.contains("深蹲跳") || n.contains("跳跃") -> "hiit_jump"
                else -> "hiit_mountain"
            }
            isCardio -> when {
                n.contains("单车") || n.contains("健身车") || n.contains("动感单车") -> "cardio_bike"
                n.contains("划船机") || n.contains("划船测功") -> "cardio_rower"
                n.contains("椭圆") -> "cardio_elliptical"
                n.contains("爬楼") || n.contains("楼梯") || n.contains("踏步") -> "cardio_stairs"
                n.contains("滑雪") -> "cardio_skierg"
                else -> "cardio_run"
            }
            ex.category == "练前动态热身" || n.contains("热身") || n.contains("绕环") || n.contains("激活") || n.contains("猫牛") -> when {
                n.contains("肩") || n.contains("手臂") || n.contains("肩胛") -> "warmup_arm"
                n.contains("髋") || n.contains("弓步") || n.contains("腿") -> "warmup_hip"
                else -> "warmup_dynamic"
            }
            n.contains("平板支撑") || n.contains("侧平板") -> "plank"
            n.contains("死虫") || n.contains("鸟狗") -> "bird_dog"
            n.contains("卷腹") || n.contains("仰卧起坐") || n.contains("举腿") || n.contains("收腿") || n.contains("空中单车") || (n.contains("抬腿") && ex.pattern == "core") -> "crunch"
            n.contains("俄罗斯转体") -> "russian_twist"
            n.contains("山羊挺身") || n.contains("背屈伸") || n.contains("背伸") || n.contains("超人") || n.contains("早安") -> "back_extension"
            n.contains("健腹轮") -> "ab_wheel"
            n.contains("农夫") || n.contains("负重行走") -> "farmer_walk"
            // Lower body specific compound names BEFORE upper-body curl/extension keywords
            n.contains("腿弯举") -> "leg_curl"
            n.contains("腿屈伸") -> "leg_extension"
            n.contains("髋外展") || n.contains("外展机") || n.contains("蚌式") || n.contains("螃蟹走") -> "hip_abduction"
            n.contains("内收") && (n.contains("腿") || n.contains("髋") || ex.pattern == "legs") -> "hip_adduction"
            n.contains("提踵") || (n.contains("小腿") && !n.contains("拉伸")) -> "calf_raise"
            n.contains("后踢腿") && ex.pattern == "legs" -> "glute_kickback"
            n.contains("腿举") || n.contains("倒蹬") -> "leg_press"
            n.contains("箭步") || n.contains("弓步") || n.contains("分腿蹲") || n.contains("保加利亚") -> "lunge"
            n.contains("臀推") || n.contains("臀桥") || n.contains("桥式") -> "hip_thrust"
            n.contains("硬拉") -> if (n.contains("罗马尼亚") || n.contains("直腿")) "romanian_deadlift" else "deadlift"
            n.contains("深蹲") || n.contains("前蹲") || n.contains("哈克") -> when {
                n.contains("高脚杯") -> "goblet_squat"
                n.contains("前蹲") -> "front_squat"
                else -> "squat"
            }
            // Upper body
            n.contains("卧推") || n.contains("推胸") -> when {
                n.contains("上斜") -> "incline_press"
                n.contains("下斜") -> "decline_press"
                else -> "bench_press"
            }
            n.contains("夹胸") || (n.contains("飞鸟") && (n.contains("胸") || ex.category == "胸部")) || (n.contains("蝴蝶机") && !n.contains("反向")) || n.contains("十字") -> "chest_fly"
            n.contains("上拉") && n.contains("仰卧") -> "pullover"
            n.contains("药球胸前传球") || n.contains("药球推") -> "med_ball_pass"
            n.contains("帕洛夫") || n.contains("抗旋转") -> "chest_fly"
            n.contains("双杠臂屈伸") -> "dip"
            n.contains("俯卧撑") -> "pushup"
            n.contains("面拉") || n.contains("拉脸") -> "face_pull"
            n.contains("反向飞鸟") || n.contains("后束飞鸟") || n.contains("俯身飞鸟") || n.contains("蝴蝶机反向") -> "rear_delt_fly"
            n.contains("侧平举") || n.contains("侧举") || n.contains("肩外展") -> "lateral_raise"
            n.contains("前平举") -> "front_raise"
            n.contains("推举") || n.contains("推肩") || n.contains("肩推") -> "overhead_press"
            n.contains("耸肩") -> "shrug"
            n.contains("直臂下压") || (n.contains("直臂") && n.contains("下拉")) -> "straight_arm_pulldown"
            n.contains("下拉") -> "pulldown"
            n.contains("引体") -> "pullup"
            n.contains("划船") -> if (n.contains("坐姿") || isCable || eq.contains("划船训练器")) "row_seated" else "row_bent"
            n.contains("三头") || n.contains("下压") || n.contains("臂屈伸") || n.contains("碎颅") -> "triceps_ext"
            n.contains("腕弯举") || n.contains("腕屈") -> if (n.contains("反向") || n.contains("伸肌")) "wrist_extension" else "wrist_curl"
            n.contains("弯举") || n.contains("二头") -> if (n.contains("锤式")) "hammer_curl" else "biceps_curl"
            else -> "goblet_squat"
        }

        val rawEquip = when (pose) {
            "bench_press", "decline_press" -> when {
                isMachine && eq.contains("史密斯") -> "smith_flat"
                eq.contains("固定器械") || eq.contains("插片") -> "machine_press"
                isDumb -> "bench_db"
                else -> "bench_bar"
            }
            "incline_press" -> when {
                isDumb -> "incline_db"
                else -> "incline_bar"
            }
            "chest_fly" -> if (isCable || n.contains("十字")) "cable_fly" else "pec_deck_machine"
            "overhead_press" -> when {
                isDumb -> "ohp_db"
                eq.contains("史密斯") -> "smith_ohp"
                isMachine -> "machine_ohp"
                else -> "bar_ohp"
            }
            "lateral_raise" -> when {
                isCable -> "cable_lateral"
                isMachine -> "machine_lateral"
                else -> "db_lateral"
            }
            "front_raise" -> "db_front"
            "pulldown", "straight_arm_pulldown" -> "lat_tower"
            "pullup" -> "pullup_bar"
            "row_seated" -> if (isCable) "low_cable" else "row_machine"
            "row_bent" -> if (isDumb) "db_row" else "bb_row"
            "face_pull" -> "high_cable"
            "rear_delt_fly" -> if (isMachine || n.contains("蝴蝶机")) "pec_deck_machine" else "db_rear"
            "wrist_curl", "wrist_extension" -> "wrist_curl_bar"
            "biceps_curl", "hammer_curl" -> when {
                isCable -> "low_cable"
                isMachine -> "preacher_machine"
                else -> "db_curl"
            }
            "triceps_ext" -> if (isCable || n.contains("下压")) "high_cable" else "db_triceps"
            "dip" -> "dip_bars"
            "pushup", "plank", "crunch", "russian_twist", "bird_dog", "ab_wheel" -> "mat"
            "back_extension" -> "roman_chair"
            "hip_thrust" -> if (isMachine) "hip_machine" else "bench_bar"
            "deadlift", "romanian_deadlift" -> if (isDumb) "db_free" else "bb_free"
            "leg_press" -> "leg_press_sled"
            "squat", "front_squat", "goblet_squat" -> when {
                eq.contains("史密斯") -> "smith_squat"
                isDumb && n.contains("高脚杯") -> "kettlebell"
                isDumb -> "db_free"
                isMachine && n.contains("哈克") -> "hack_squat"
                n.contains("徒手") || isBodyweight(ex) -> "body_mat_only"
                else -> "bb_squat"
            }
            "lunge" -> if (isDumb) "db_free" else "body_mat_only"
            "leg_extension" -> "ext_machine"
            "leg_curl" -> "curl_machine"
            "hip_abduction", "hip_adduction" -> "abductor_machine"
            "calf_raise" -> if (isMachine) "calf_machine" else "body_mat_only"
            "shrug" -> "db_free"
            "farmer_walk" -> "db_free"
            "cardio_run" -> "treadmill"
            "cardio_bike" -> "bike"
            "cardio_rower" -> "rower_erg"
            "cardio_elliptical" -> "elliptical"
            "cardio_stairs" -> "stairs_machine"
            "cardio_skierg" -> "skierg_machine"
            "hiit_burpee", "hiit_knees", "hiit_jump", "hiit_mountain", "warmup_dynamic", "warmup_hip" -> "mat"
            "stretch_forearm", "stretch_biceps", "stretch_neck", "stretch_ham", "stretch_hip", "stretch_seated" -> "mat"
            "stretch_calf", "stretch_chest" -> "wall"
            "warmup_arm" -> "body_mat_only"
            "glute_kickback" -> "low_cable"
            "pullover" -> "incline_db"
            "med_ball_pass" -> "ball"
            else -> "mat"
        }
        val equip = when {
            eq.contains("弹力带") && pose in setOf("lateral_raise", "biceps_curl", "triceps_ext", "face_pull", "glute_kickback") -> "band_resistance"
            else -> rawEquip
        }
        return Pair(pose, equip)
    }

    private fun isBodyweight(ex: LibraryExercise): Boolean = ex.equipment.contains("徒手") || ex.name.contains("徒手") || ex.name.contains("自重")
}
