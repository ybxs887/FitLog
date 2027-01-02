package com.personal.fitlog.ui.train

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.model.AppState
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import kotlinx.coroutines.launch

data class LessonItem(
    val id: String,
    val chapter: String,
    val title: String,
    val emoji: String,
    val points: List<String>,
    val takeaway: String,
    val videoUrl: String? = null,
    val videoLabel: String? = null
)

object AcademyContent {
    val LESSONS = listOf(
        LessonItem("l1", "入门黑话", "沉肩 & 肩胛骨后缩下沉", "",
            listOf(
               "沉肩：肩膀远离耳朵往下沉，不要耸肩堆到脖子根。训练前先自然呼气叹气一声，把肩膀放下来。",
               "肩胛后缩：下拉或划船拉到锁骨下方的收缩位时，想象肩胛骨往脊柱中间靠拢下沉，背部发力感更清晰。",
               "注意肩肱节律：还原到手臂举过头顶的起始位时，肩胛骨需要自然向上回旋，不要全程死压着肩膀。",
               "圆肩改善是组合拳：除了练背和后束（面拉/划船），还要搭配胸小肌拉伸与胸椎活动。"
            ),
           "自检：拉到锁骨下方收缩位时锁骨展开、脖子显长；放回起始位允许肩胛自然上升。",
           "https://search.bilibili.com/all?keyword=%E6%B2%89%E8%82%A9%20%E8%82%A9%E8%83%9B%E9%AA%A8%20%E6%95%99%E5%AD%A6", "去 B 站搜「沉肩 肩胛骨 教学」教学"),
        LessonItem("l2", "入门黑话", "屈髋（Hip Hinge）：护腰基本功", "",
            listOf(
               "屈髋不是弓腰：保持腰背自然平直（腰椎中立），屁股往后推、躯干像门板整体前倾，小腿尽量垂直地面。",
               "腰椎不是不能受力，而是怕在负重下“弓着腰”过度屈曲。硬拉、臀桥、俯身划船都靠屈髋。",
               "找感觉技巧：背靠墙站，离墙约一脚距离，屁股往后顶去找墙，而不是低头弯腰去凑。"
            ),
           "自检：臀和大腿后侧酸、下背轻微酸胀正常；若腰部尖锐刺痛或麻到腿，立刻停下减重。",
           "https://search.bilibili.com/all?keyword=%E5%B1%88%E9%AB%8B%20%E5%8A%A8%E4%BD%9C%E6%95%99%E5%AD%A6", "去 B 站搜「屈髋 动作教学」教学"),
        LessonItem("l3", "入门黑话", "核心收紧 ≠ 憋气", "",
            listOf(
               "核心收紧是把腹部轻轻绷紧像准备挨一拳（约 30% 力度），同时下背保持自然平直不塌腰。",
               "呼吸口诀：发力（推起/拉起/站起）时呼气，还原（下放）时吸气。",
               "不要长时间憋气！瓦尔萨尔瓦呼吸会让血压猛升导致头晕（高血压人群尤其注意）。"
            ),
           "平板支撑不塌腰、爬陡坡不憋气，你就掌握了核心呼吸。",
           "https://tv.cctv.com/2018/08/14/VIDE0hIeSrilnwPliJFYh8fr180814.shtml", "央视：核心与平板支撑教学"),
        LessonItem("l301", "入门黑话", "向心、离心与顶峰收缩", "⏳",
            listOf(
               "向心收缩 = 肌肉发力缩短的阶段（把哑铃推起来、把杠拉下来）；离心收缩 = 肌肉被拉长还在发力的阶段（控制重量慢慢放下）。",
               "很多新手只猛“拉起来”，放下时直接任由重量砸回去——其实慢慢控制下放（离心）对增肌同样甚至更重要！",
               "推荐节奏：发力抬起约 1~2 秒 → 顶点稍停 1 秒（顶峰收缩）→ 控制慢放 2~3 秒，全程感受目标肌肉发力。"
            ),
           "口诀：起得稳、停一秒、落得慢；不要把重量“扔”回去。",
           "https://search.bilibili.com/all?keyword=%E5%90%91%E5%BF%83%E6%94%B6%E7%BC%A9%20%E7%A6%BB%E5%BF%83%E6%94%B6%E7%BC%A9%20%E5%8C%BA%E5%88%AB", "去 B 站搜「向心收缩 离心收缩 」教学"),
        LessonItem("l302", "入门黑话", "热身组、正式组、超级组与递减组", "",
            listOf(
               "热身组（W）：正式训练前用小重量做 1~2 组找发力感、活动关节，不计入容量。App 里点左侧「组号」就能标 W。",
               "超级组：两个动作连着做（A 做完不休息直接做 B），一轮做完再休息 60~90 秒，省时间但对心肺要求高。",
               "递减组：做到接近力竭后立刻减一档重量接着做，适合放在最后一个孤立动作收尾，不要每组都递减。"
            ),
           "新手前 4 周以普通正式组为主，把重量和动作轨迹练稳最重要；App 的计时器默认按「普通组间休息」设计。",
           "https://search.bilibili.com/all?keyword=%E8%B6%85%E7%BA%A7%E7%BB%84%20%E9%80%92%E5%87%8F%E7%BB%84%20%E5%8C%BA%E5%88%AB%20%E6%96%B0%E6%89%8B", "去 B 站搜「超级组 递减组 区别」教学"),
        LessonItem("l303", "入门黑话", "组间休息到底该休多久", "⏱",
            listOf(
               "大肌群复合动作（深蹲、卧推、硬拉、划船、高位下拉）：建议组间休 90~120 秒，让心肺和肌肉恢复，下一组才拉得起次数。",
               "小肌群孤立动作（侧平举、弯举、下压、夹胸）：休 45~60 秒即可。",
               "休息不足的表现：第一组做 15 次，第二组掉到 9 次、第三组只剩 6 次——不是你不行，是休息太短！"
            ),
           "App 每组动作上都标了建议休息秒数，勾一组自动倒计时，照它走比凭感觉数秒准得多。",
           "https://search.bilibili.com/all?keyword=%E7%BB%84%E9%97%B4%E4%BC%91%E6%81%AF%E6%97%B6%E9%97%B4%20%E5%A4%9A%E4%B9%85%E5%90%88%E9%80%82", "去 B 站搜「组间休息时间 多久合」教学"),
        LessonItem("l304", "部位发力", "练胸：别让肩膀和三头抢戏", "",
            listOf(
               "躺上卧推凳先把肩胛骨后缩下沉、收紧贴死在凳面上（想象后背像钉子一样钉在凳上），全程推起回放都不要松开肩胛。",
               "握距略宽于肩：下放到最低点时前臂尽量垂直地面；大臂与躯干夹角保持 45°~65°（不要水平外展成 90°「十字架」——那是最容易肩峰撞击的角度）。",
               "下放位置在上胸/乳头连线附近（依凳角调整），下放到上臂接近平行地面即可，手腕中立不向后折。"
            ),
           "练胸肩膀痛先查两点：肩胛松没松？大臂是不是横成 90° 了？",
           "https://search.bilibili.com/all?keyword=%E5%8D%A7%E6%8E%A8%20%E8%82%A9%E8%83%9B%E9%AA%A8%20%E5%A4%A7%E8%87%82%E5%A4%B9%E8%A7%92%20%E6%AD%A3%E7%A1%AE%E5%A7%BF%E5%8A%BF", "去 B 站搜「卧推 肩胛骨 大臂夹」教学"),
        LessonItem("l305", "部位发力", "练背：怎么找到背阔肌发力感", "",
            listOf(
               "把双手当成「钩子」：不要用手指死捏把杆猛拽，想象是用「肘部」往后下方领路（肘部往裤兜方向插）。",
               "高位下拉往下拉到锁骨上方，不要拉到脖子后面（颈后下拉伤肩！）；回放时控制让肩胛骨自然向上回旋。",
               "划船先沉肩启动，拉到肚脐位置停 1 秒感受腋下后方夹紧；身体后仰借力说明重量太大了，减一档。"
            ),
           "小技巧：训练前用泡沫轴滚 40 秒背阔，再做 1~2 组轻重量「直臂下压」预激活，背感立竿见影。",
           "https://search.bilibili.com/all?keyword=%E7%BB%83%E8%83%8C%20%E6%89%BE%E4%B8%8D%E5%88%B0%E5%8F%91%E5%8A%9B%E6%84%9F%20%E8%83%8C%E9%98%94%E8%82%8C%20%E6%BF%80%E6%B4%BB", "去 B 站搜「练背 找不到发力感 」教学"),
        LessonItem("l306", "部位发力", "练肩：侧平举、面拉与肩峰保护", "",
            listOf(
               "侧平举是出了名的「重量骗子」：肩中束很小，从每只 2.5~3kg 起步！手肘微屈像端着水壶倒水，举到肩膀高度就够，不用举过头顶。",
               "前平举可以少做：卧推、推肩已经给肩前束很多刺激了，多出来的前平举容易加重圆肩。",
               "肩后束靠面拉和反向飞鸟：绳索面拉拉到眉心高度、末端拳头向外转，重量轻起点（7.5~10kg 绳重），宁轻勿耸肩。"
            ),
           "肩前侧推的动作多、肩后束练得少，是健身房圆肩肩痛的第一大原因。",
           "https://search.bilibili.com/all?keyword=%E5%93%91%E9%93%83%E4%BE%A7%E5%B9%B3%E4%B8%BE%20%E6%AD%A3%E7%A1%AE%E5%A7%BF%E5%8A%BF%20%E8%82%A9%E5%B3%B0%E6%92%9E%E5%87%BB", "去 B 站搜「哑铃侧平举 正确姿势」教学"),
        LessonItem("l307", "部位发力", "练腿：膝盖能过脚尖吗 & 屁股眨眼", "",
            listOf(
               "膝盖能不能过脚尖？能！身高腿长或深蹲到底时膝盖自然过脚尖很常见。真正伤膝的是「膝盖内扣（膝盖往里撇）」和「脚跟离地踮脚」。",
               "下蹲时始终让膝盖尖方向对准第二根脚趾；高脚杯深蹲时手肘轻顶大腿内侧有助于膝盖自然向外打开。",
               "屁股眨眼（蹲到最低点骨盆突然向后卷、下背弓起来）：通常因为蹲得太深超过了当前活动度，蹲到大腿接近与地面平行、腰背保持中立的位置即可。"
            ),
           "练腿顺序：热身活动髋踝 → 小重量深蹲 2 组 → 正式组；膝盖痛先减重 30% 检查动作轨迹。",
           "https://search.bilibili.com/all?keyword=%E6%B7%B1%E8%B9%B2%20%E8%86%9D%E7%9B%96%E8%BF%87%E8%84%9A%E5%B0%96%20%E5%B1%81%E8%82%A1%E7%9C%A8%E7%9C%BC", "去 B 站搜「深蹲 膝盖过脚尖 屁」教学"),
        LessonItem("l308", "部位发力", "卷腹不是仰卧起坐 & 手臂怎么练", "",
            listOf(
               "标准卷腹：下背部始终贴紧地面，只是卷起肩膀和上背离地几厘米，手轻搭耳侧不要抱头猛拽脖子（脖子酸都是手拉的）。",
               "传统仰卧起坐主要靠髋屈肌发力、容易腰酸，新手练腹肌用卷腹、死虫式、平板支撑更精准。",
               "手臂不用天天猛练：推类动作已经带到三头、拉类动作带到二头；每周在推/拉课末尾各加 2~3 组弯举或下压就够。"
            ),
           "卷腹时手放在肚脐上，下巴微收像用胸口去靠近下巴，脖子零压力。",
           "https://search.bilibili.com/all?keyword=%E6%A0%87%E5%87%86%E5%8D%B7%E8%85%B9%20%E6%AD%A3%E7%A1%AE%E5%81%9A%E6%B3%95%20%E8%84%96%E5%AD%90%E9%85%B8", "去 B 站搜「标准卷腹 正确做法 」教学"),
        LessonItem("l4", "重量进阶", "RIR 余力 & RPE 难度", "",
            listOf(
               "RIR（Reps In Reserve）= 做完这组还能标准地再做几下。RIR 2~3 就是「还能再做 2~3 次」就停。",
               "新手前 4~8 周不要每组都力竭（RIR 0）！力竭太频繁恢复慢，动作容易变形代偿。",
               "RPE（主观疲劳度 1~10 分）与 RIR 对应：RPE 7~8 ≈ RIR 2~3，RPE 9 ≈ RIR 1。"
            ),
           "和双进阶配合：前 3 组留 1~2 次余力，最后一组状态好留 0~1 次冲次数上限。",
            null, null),
        LessonItem("l5", "重量进阶", "双进阶怎么加重（含 5kg 配重档）", "",
            listOf(
               "双进阶 = 先在一个固定重量下把次数往上爬，全部组数达到次数上限后再加一档重量回到下限。",
               "例：课表 4×15~20 次、20kg，做到 4 组全满 20 次 → 下次加重；若做了 20/19/18/17 → 下次还是 20kg 冲更多次。",
               "插片机最小配重一档就是 5kg 怎么办？加到新档（如 25kg）后先把目标次数降到 12~15 次，保证不后仰借力，慢慢爬回 20 次。"
            ),
           "App 会按你勾选的真实成绩自动提示进阶；加重后动作变形宁可退回。",
            null, null),
        LessonItem("l6", "重量进阶", "器械被占换动作 & 器械选择", "",
            listOf(
               "固定器械轨迹锁死，新手前期优先用，能快速找到目标肌肉发力；自由重量（哑铃/杠铃）需要更多稳定肌参与。",
               "器械被占点动作卡「器械被占换动作」：优先选同部位、同发力模式替代（如卧推换器械推胸、下拉换器械下拉）。",
               "防伤铁律：换动作后必须核对重量！哑铃（每只）、插片（配重块）和钢索阻力口径不同，切勿把卧推重量直接套给侧平举（App 会自动重置起步重量并确认）。"
            ),
           "史密斯机注意：杠铃轨迹固定，脚位稍微往前站半个脚掌更顺。",
            null, null),
        LessonItem("l309", "重量进阶", "为什么不同器械的 20kg 手感不一样", "⚖",
            listOf(
               "哑铃 vs 杠铃：哑铃写的是「每只 kg」（两只总重 ×2），且哑铃更考验手腕与稳定肌，往往比杠铃推得轻。",
               "固定插片器械：标称是配重块插销位置的标重，但滑轮组与杠杆力臂会改变实际阻力手感；插片式与挂片式（悍马机）完全不同。",
               "史密斯机：不同品牌空杆有效自重可能是 5kg 或 15~20kg，且轨道固定少用了稳定肌；关键原则——同一动作固定用同一台机器、统一记录口径，看自己纵向进步！"
            ),
           "不要纠结史密斯 10kg 和哑铃 10kg 谁大谁小，记录口径前后一致即可。",
           "https://search.bilibili.com/all?keyword=%E5%93%91%E9%93%83%20%E6%9D%A0%E9%93%83%20%E5%8F%B2%E5%AF%86%E6%96%AF%20%E9%87%8D%E9%87%8F%E6%8D%A2%E7%AE%97", "去 B 站搜「哑铃 杠铃 史密斯 」教学"),
        LessonItem("l310", "重量进阶", "重量卡住几周不涨怎么办", "",
            listOf(
               "新手前 2~3 个月有「新手福利期」力量涨得快，之后几周重量或次数原地踏步非常正常。",
               "先排查三件事：① 睡够 7 小时以上了吗？② 蛋白和主食吃够了吗（碳水不足训练会没劲）？③ 组间休息是不是只休了半分钟？",
               "如果连续两周同动作差 2~3 次才到上限：可以尝试「减载」——这周重量降 10% 轻松练一周，下周再战往往就能突破。"
            ),
           "肌肉增长是螺旋式上升的，看 4~8 周的趋势，别被单次训练状态绑架。",
           "https://search.bilibili.com/all?keyword=%E5%8A%9B%E9%87%8F%E8%AE%AD%E7%BB%83%20%E5%B9%B3%E5%8F%B0%E6%9C%9F%20%E5%87%8F%E8%BD%BD%E5%91%A8", "去 B 站搜「力量训练 平台期 减」教学"),
        LessonItem("l7", "热身拉伸", "练前动态热身 vs 练后静态拉伸", "",
            listOf(
               "练前（5~8 分钟）：跑步机慢走升温 + 动态活动关节（伟大的拉伸、手臂绕环、猫式伸展）。弹力带肩外展属于抗阻激活，也放练前。",
               "练前避免长时间静态拉筋（单部位死压 60 秒以上可能短暂降低力量）；静态拉伸留到练后。",
               "练后（5 分钟）：静态拉伸或泡沫轴滚压，每个部位 20~30 秒，拉到微微酸胀能正常呼吸即可，别拉到刺痛。"
            ),
           "App 动作库「拉伸热身」已帮你分好「练前动态热身」和「练后静态拉伸」子类，照着选不会错。",
           "https://search.bilibili.com/all?keyword=%E7%BB%83%E5%89%8D%E5%8A%A8%E6%80%81%E7%83%AD%E8%BA%AB%20%E7%BB%83%E5%90%8E%E9%9D%99%E6%80%81%E6%8B%89%E4%BC%B8", "去 B 站搜「练前动态热身 练后静」教学"),
        LessonItem("l8", "热身拉伸", "练后有氧为什么建议 20~25 分钟", "",
            listOf(
               "对增肌减脂同步的人来说，力量后 20~25 分钟中等强度爬坡/爬楼/椭圆机足够制造日常消耗，也更容易坚持。",
               "不必天天堆 45~60 分钟的原因不是「走一次就掉肌肉」（不会），而是长有氧叠在力量后容易累积疲劳、出汗脱水，挤占恢复、让下一次力量训练打折扣。",
               "类型比时长更关键：高频跑步紧邻抗阻干扰较明显；爬坡走、椭圆机、单车配合每天充足蛋白和温和热量缺口，完全可以放心做。"
            ),
           "体感优先：能说话、不能唱歌，20~25 分钟主动收工。状态好多走 10 分钟也不用焦虑。",
           "https://search.bilibili.com/all?keyword=%E7%BB%83%E5%90%8E%E6%9C%89%E6%B0%A7%20%E6%97%B6%E9%95%BF%20%E5%A2%9E%E8%82%8C%E5%87%8F%E8%84%82", "去 B 站搜「练后有氧 时长 增肌」教学"),
        LessonItem("l311", "热身拉伸", "泡沫轴怎么滚：不是越痛越有效", "",
            listOf(
               "泡沫轴滚压（SMR）原理是通过适度压力放松紧绷筋膜和肌肉，「疼得嗷嗷叫」只会让身体本能绷紧，反而更僵。",
               "正确滚法：用支撑手或腿分担体重，慢速滚动（每秒滚 3~5cm），遇到酸点停住 15~20 秒深呼吸放松，每个部位总共 30~45 秒。",
               "三个部位别猛压：① 下腰正中脊柱（滚两侧背肌可以，别拿硬轴猛顶腰椎）；② 膝盖周围骨头与关节；③ 大腿外侧髂胫束（力度宁轻勿重）。"
            ),
           "去动作库「拉伸热身 → 泡沫轴放松」有按部位配好真泡沫轴示范图的教程。",
           "https://search.bilibili.com/all?keyword=%E6%B3%A1%E6%B2%AB%E8%BD%B4%20%E6%AD%A3%E7%A1%AE%E4%BD%BF%E7%94%A8%E6%96%B9%E6%B3%95%20%E6%94%BE%E6%9D%BE", "去 B 站搜「泡沫轴 正确使用方法」教学"),
        LessonItem("l312", "热身拉伸", "久坐族每天 10 分钟拉伸优先级", "",
            listOf(
               "第 1 优先：胸小肌与胸前——门框胸小肌拉伸（每侧 25 秒×2），直接对抗含胸圆肩。",
               "第 2 优先：胸椎旋转——开书式胸椎旋转（每侧 25 秒×2），打开久坐僵硬的上背部，肩颈立刻轻松。",
               "第 3、4 优先：髋前侧与大腿后侧——跪姿髋屈肌拉伸（拉久坐缩短的髂腰肌）+ 仰卧抬腿腘绳肌拉伸或坐姿体前屈（各 25 秒×2）。"
            ),
           "这 4 个动作在动作库里都能搜到：门框、开书式、跪姿髋屈肌、仰卧抬腿。",
           "https://search.bilibili.com/all?keyword=%E4%B9%85%E5%9D%90%20%E6%8B%89%E4%BC%B8%20%E5%BA%B7%E5%A4%8D%20%E5%9C%86%E8%82%A9%20%E9%AA%A8%E7%9B%86%E5%89%8D%E5%80%BE", "去 B 站搜「久坐 拉伸 康复 圆」教学"),
        LessonItem("l9", "饮食营养", "蛋白质、碳水、蔬菜一拳原则", "",
            listOf(
               "蛋白质：每日参考约 1.4~1.8g/kg 体重。一掌心厚度的瘦肉约 20~25g 蛋白，1 个鸡蛋 6~7g，250ml 牛奶 8g，1 勺乳清约 24g。",
               "碳水不要戒：米饭、红薯、燕麦是训练燃料。一拳熟米饭（约 150g）约 175 kcal，训练日晚餐保留主食帮助恢复。",
               "蔬菜占盘子约 3 成：补膳食纤维和钾镁，帮助平衡高盐外卖后的钠潴留。小科普：体测仪的「无机盐」指骨矿物质，不等于血钾。"
            ),
           "把蛋白大头放在午餐和练后晚餐，练前加餐以易消化碳水为主，轻松达标。",
           "https://search.bilibili.com/all?keyword=%E5%81%A5%E8%BA%AB%20%E9%A5%AE%E9%A3%9F%20%E4%B8%80%E6%8B%B3%E5%8E%9F%E5%88%99%20%E8%9B%8B%E7%99%BD%E8%B4%A8", "去 B 站搜「健身 饮食 一拳原则」教学"),
        LessonItem("l10", "饮食营养", "乳清与肌酸（含安全禁忌）", "",
            listOf(
               "乳清蛋白粉：浓缩牛奶蛋白不是药。日常肉蛋奶没吃够蛋白目标时补半勺~1 勺最方便；胃敏感或乳糖不耐受者练前少喝奶（防腹胀），挪到练后喝。不买高糖增肌粉。",
               "一水肌酸：研究最充分、可选择的补剂（非人人必需）。肾功能正常成人每天 3~5g（休息日也吃、无需冲击期），前两周体重微涨 0.5~1kg 是肌肉内储水。",
               "禁忌与体检：仅限肾功能正常成人。慢性肾病、肌酐偏高未查明原因、未控制高血压或长期服用布洛芬等止痛药者先咨询医生。吃肌酸后血肌酐化验值可能升高 10%~25%，体检抽血前主动告诉医生！"
            ),
           "无论吃不吃肌酸，每天 2.5L 饮水都是基础目标；喝水储水主要在肌肉全身，不能局部瘦脸。",
            null, null),
        LessonItem("l11", "饮食营养", "看懂体重波动与水分潴留", "",
            listOf(
               "一天内体重浮动 1~2kg 大部分是水分、盐分和肠道食物残渣，不是脂肪！别被单次体重秤绑架。",
               "吃太咸（火锅、烧烤、重酱）→ 身体储钠保水 → 第二天脸肿。第二天正常喝够水、吃新鲜蔬菜（菠菜/西兰花补钾）帮助排钠。",
               "指标优先级：① 腰围趋势 ② 力量上涨 ③ 同光线体态照 ④ 周平均体重。体测「水分 kg」偏低多与肌肉量少有关，不等于口渴缺水。"
            ),
           "体重尽量每天早晨排便后早餐前称，看周平均；腰围每周固定量一次即可。",
            null, null),
        LessonItem("l313", "饮食营养", "外卖与食堂实战点单指南", "",
            listOf(
               "外食万能公式：1~1.5 拳主食 + 2 掌心瘦肉蛋白 + 2 拳头蔬菜，先吃菜和肉再吃主食更稳血糖、更有饱腹感。",
               "中餐外卖怎么选：黄焖鸡米饭（去皮、少浇汁拌饭、加一份青菜）；清汤麻辣烫（多点肉蛋豆菜、不喝汤、少麻酱）；沙县鸡腿饭（去皮、加卤蛋或豆干、米饭吃一拳半）；轻食沙拉（酱汁一定选「另放」蘸着吃——一包沙拉酱常有 100~150 kcal 全是油！）。",
               "避开伪蛋白：糖醋里脊、锅包肉、溜肉段、炸鸡排看着有肉，实际是面粉+糖+油炸糖油混合物，蛋白少热量高，少当主菜。"
            ),
           "食堂打饭一句话公式：「阿姨，米饭少一点（一拳），这个鸡腿去皮，再给我多加一勺青菜！」",
           "https://search.bilibili.com/all?keyword=%E5%A4%96%E5%8D%96%20%E5%87%8F%E8%84%82%20%E6%80%8E%E4%B9%88%E7%82%B9%20%E9%A3%9F%E5%A0%82", "去 B 站搜「外卖 减脂 怎么点 」教学"),
        LessonItem("l314", "饮食营养", "油脂、水果与无糖饮料怎么选", "",
            listOf(
               "脂肪不是敌人，但热量是碳水的两倍多（9 kcal/g）：橄榄油、深海鱼、牛油果是优质脂肪；坚果健康但热量极高，每天一小把（约 15~20g 去壳重）就够，抱着罐子不知不觉就吃掉 300 kcal。反式脂肪与起酥油（植脂末奶茶、部分糕点）尽量少吃。",
               "水果每天 200~350g 直接吃最好，别榨汁！一杯橙汁要榨 3 个橙子，还丢了膳食纤维，糖分吸收飞快；香蕉是训练前后很棒的碳水来源，不用怕香蕉发胖。",
               "无糖可乐/代糖饮料：0 kcal，在合理饮用量内是减脂期友好的解馋替代（比喝含糖可乐强太多）；但别当水喝，日常主力还是白水/淡茶。"
            ),
           "判断一种零食能不能吃：看它主要是「糖+油」还是「蛋白/天然食材」，看配料表比看广告靠谱。",
           "https://search.bilibili.com/all?keyword=%E5%87%8F%E8%84%82%20%E8%83%BD%E4%B8%8D%E8%83%BD%E5%90%83%E6%B0%B4%E6%9E%9C%20%E6%97%A0%E7%B3%96%E9%A5%AE%E6%96%99", "去 B 站搜「减脂 能不能吃水果 」教学"),
        LessonItem("l315", "饮食营养", "喝酒应酬与熬夜日怎么补救", "",
            listOf(
               "酒精热量高达 7 kcal/g（仅次于脂肪），一瓶啤酒约 150 kcal，白酒一两约 200+ kcal；真正让人胖的是「酒精 + 下酒烧烤花生 + 半夜宵夜」三连。",
               "避免两种极端：应酬前白天一口不吃（晚上饿疯暴食更多），或酒后第二天绝食惩罚自己。正确做法：白天正常吃够蛋白蔬菜，酒局多吃瘦肉凉菜、少碰油炸花生米和甜饮料。",
               "熬夜后第二天：别报复性做高强度 HIIT（疲劳+心率压力大），改成正常轻中度力量或散步有氧、多喝水、今晚早点睡补回来。"
            ),
           "偶尔一次饭局不会让一周努力白费，第二天回归正常节奏就是满分。",
           "https://search.bilibili.com/all?keyword=%E5%96%9D%E9%85%92%20%E5%87%8F%E8%84%82%20%E5%BA%94%E9%85%AC%20%E8%A1%A5%E6%95%91", "去 B 站搜「喝酒 减脂 应酬 补」教学"),
        LessonItem("l12", "恢复防伤", "HIIT 与胸日间隔红线", "⚡",
            listOf(
               "HIIT（高强度间歇）对心肺冲击强，新手每周最多 1 次足够，看强度结构而非动作名字（划船机快慢交替也是 HIIT）。",
               "C↔D 双向 48 小时间隔：练完胸（C）后 48h 内不做 D 体能 HIIT，练完 D 后 48h 内也不紧接大重量推胸——肩前束、前锯肌和肩袖需要恢复。",
               "固定周排参考：一 A（背）、二 B（腿）、三休、四 C（胸）、五休、六 D（HIIT）、日休；或隔天练按 A→B→C→D 循环。高血压未控制或膝踝伤病跳过跳跃，胸闷头晕心悸立刻停。"
            ),
           "肌肉是在休息时长的！今天已经练过就别为了打卡硬加练。",
           "https://search.bilibili.com/all?keyword=HIIT%20%E6%96%B0%E6%89%8B%20%E6%B3%A8%E6%84%8F%E4%BA%8B%E9%A1%B9%20%E6%81%A2%E5%A4%8D", "去 B 站搜「HIIT 新手 注意」教学"),
        LessonItem("l316", "恢复防伤", "延迟性酸痛 DOMS：酸不是乳酸", "",
            listOf(
               "练完第二天甚至第三天肌肉酸爽，叫「延迟性酸痛（DOMS）」，是肌肉承受新刺激后微损伤修复的正常过程——不是「乳酸堆积」（乳酸在运动后 1~2 小时就代谢干净了）。",
               "怎么缓解：轻度主动恢复（慢走、轻松单车 15~20 分钟促进血液循环）+ 睡够 + 吃够蛋白质和碳水；热敷和轻柔泡沫轴放松也能舒缓。",
               "拉伸只能轻微缓解酸痛，不能消除它；如果酸到下楼梯扶墙、关节活动受限，说明这次量超了，下次同部位减少 20% 组数循序渐进。"
            ),
           "轻微酸胀不影响活动可以正常练其他部位；同一个酸痛点别再去重刺激。",
           "https://search.bilibili.com/all?keyword=%E5%BB%B6%E8%BF%9F%E6%80%A7%E9%85%B8%E7%97%9B%20%E4%B9%B3%E9%85%B8%20%E4%B8%BA%E4%BB%80%E4%B9%88%E7%AC%AC%E4%BA%8C%E5%A4%A9%E9%85%B8", "去 B 站搜「延迟性酸痛 乳酸 为」教学"),
        LessonItem("l317", "恢复防伤", "疼痛红绿灯：什么时候必须停练", "",
            listOf(
               " 绿灯（正常）：目标肌肉发力时的灼热感、酸胀感、组间短暂力竭感——这是训练该有的感觉，可以继续。",
               " 黄灯（减重调整）：关节有轻微别扭、某侧肌肉特别酸而另一侧没感觉、手腕手肘隐痛——立刻把重量减一半、检查姿势或换动作。",
               " 红灯（马上停止）：尖锐刺痛、麻木或电流感放射到手臂/腿、关节「咔哒」弹响伴随疼痛、头晕胸闷心悸——立刻停止训练！若关节/肌腱疼痛持续 1 周不缓解，去康复医学科或运动医学科看，别硬扛。"
            ),
           "训练是为了让你更强，不是为了证明自己能忍痛；一次肩袖拉伤可能停训 3 个月。",
           "https://search.bilibili.com/all?keyword=%E5%81%A5%E8%BA%AB%20%E5%85%B3%E8%8A%82%E7%96%BC%E7%97%9B%20%E5%8F%97%E4%BC%A4%20%E5%88%A4%E6%96%AD", "去 B 站搜「健身 关节疼痛 受伤」教学"),
        LessonItem("l318", "恢复防伤", "睡眠与压力：最便宜的增肌减脂药", "",
            listOf(
               "睡不够（长期 <6 小时）会让促进饥饿的「饥饿素」上升、抑制食欲的「瘦素」下降——第二天你会更馋炸鸡奶茶蛋糕，意志力再强也白搭。",
               "肌肉是在睡眠深度修复期合成的：力量训练只是把肌肉「刺激」了一遍，真正的变强发生在床上的恢复里。",
               "提升睡眠小习惯：固定每天起床时间（包括周末别赖太久）、睡前 1 小时把手机调暗少刷短视频、下午 3 点后少喝浓咖啡和奶茶（半衰期长达 5~6 小时）。"
            ),
           "压力大或熬夜后没恢复好，宁可把今天的 4 组改成 3 组轻松练，也不要熬夜加练。",
           "https://search.bilibili.com/all?keyword=%E7%9D%A1%E7%9C%A0%20%E5%A2%9E%E8%82%8C%20%E5%87%8F%E8%84%82%20%E7%9A%AE%E8%B4%A8%E9%86%87", "去 B 站搜「睡眠 增肌 减脂 皮」教学")
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FitnessAcademyView(state: AppState, app: FitApplication, toast: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var expandedId by remember { mutableStateOf<String?>(null) } // default all collapsed so course list is scannable
    var chapterFilter by remember { mutableStateOf("全部") }
    LaunchedEffect(chapterFilter) {
        expandedId = null // switching chapter keeps lessons collapsed until user taps one
    }

    val chapters = listOf("全部") + AcademyContent.LESSONS.map { it.chapter }.distinct()
    val filtered = AcademyContent.LESSONS.filter { chapterFilter == "全部" || it.chapter == chapterFilter }
    val learned = AcademyContent.LESSONS.count { it.id in state.learnedLessons }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
        contentPadding = PaddingValues(bottom = 20.dp)
    ) {
        item {
            SectionCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("课程学习进度", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.onSurface)
                    TagPill("已学 $learned / ${AcademyContent.LESSONS.size}", bg = LocalFitPalette.current.accentSoft, fg = LocalFitPalette.current.accentSoftText)
                }
                Spacer(Modifier.height(6.dp))
                RoundedProgressBar(
                    pct = learned.toFloat() / AcademyContent.LESSONS.size.coerceAtLeast(1),
                    color = LocalFitPalette.current.accent
                )
                Spacer(Modifier.height(6.dp))
                Text("离线内置 ${AcademyContent.LESSONS.size} 节新手课 · 讲人话不拽术语，看完一键打卡下一课", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 17.sp)
            }
        }

        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                chapters.forEach { c ->
                    ChoiceChipSimple(c, chapterFilter == c, { chapterFilter = c })
                }
            }
        }

        itemsIndexed(filtered, key = { _, l -> l.id }) { idx, lesson ->
            val expanded = expandedId == lesson.id
            val done = lesson.id in state.learnedLessons
            SectionCard {
                Column(modifier = Modifier.animateContentSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { expandedId = if (expanded) null else lesson.id },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(LocalFitPalette.current.accentSoft), contentAlignment = Alignment.Center) {
                            Text(lesson.chapter.take(1), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.accentSoftText)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(lesson.title, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                            Text(lesson.chapter, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (done) TagPill("已学 ✓", bg = LocalFitPalette.current.accentSoft, fg = LocalFitPalette.current.accentSoftText)
                        Spacer(Modifier.width(4.dp))
                        Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    }

                    if (expanded) {
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(Modifier.height(8.dp))
                        lesson.points.forEach { p ->
                            Text("• $p", fontSize = 13.sp, lineHeight = 20.sp, modifier = Modifier.padding(vertical = 3.dp))
                        }
                        Spacer(Modifier.height(8.dp))
                        Surface(color = LocalFitPalette.current.accentSoft.copy(alpha = 0.65f), shape = RoundedCornerShape(10.dp)) {
                            Text(" 一句话记住：${lesson.takeaway}", fontSize = 12.5.sp, color = LocalFitPalette.current.accentSoftText, lineHeight = 18.sp, modifier = Modifier.padding(10.dp), fontWeight = FontWeight.Medium)
                        }
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                if (lesson.id !in state.learnedLessons) app.repo.toggleLessonLearned(lesson.id)
                                val next = filtered.getOrNull(idx + 1)
                                if (next != null) {
                                    expandedId = next.id
                                    scope.launch { listState.animateScrollToItem(idx + 2) } // +2 because 2 header items before list items
                                } else {
                                    val allLearnedNow = filtered.all { it.id in state.learnedLessons || it.id == lesson.id }
                                    toast(if (allLearnedNow) " 本分类课程全部学完啦，太棒了！" else "本节已标记已学（本分类还有未学小节可回看）")
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = LocalFitPalette.current.buttonBg, contentColor = LocalFitPalette.current.buttonText)
                        ) {
                            Text(if (idx < filtered.lastIndex) "✓ 学完，下一课 →" else "✓ 标记本节已学", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            if (done) {
                                TextButton(
                                    onClick = { app.repo.toggleLessonLearned(lesson.id) },
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                                ) {
                                    Text("取消已学", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (lesson.videoUrl != null) {
                                TonalButton(
                                    onClick = {
                                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(lesson.videoUrl))) }
                                            .onFailure { toast("无法打开链接，请检查是否安装了浏览器") }
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(if (lesson.videoUrl?.contains("cctv") == true) "央视示范 ↗" else "B站教学 ↗", fontSize = 11.5.sp, color = LocalFitPalette.current.accentSoftText, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
