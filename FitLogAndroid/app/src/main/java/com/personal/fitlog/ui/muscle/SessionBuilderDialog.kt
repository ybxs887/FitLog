package com.personal.fitlog.ui.muscle

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.Engine
import com.personal.fitlog.core.muscle.MuscleCatalogRepo
import com.personal.fitlog.core.muscle.MuscleSessionBuilder
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.PlanExercise
import com.personal.fitlog.model.WorkoutPlan
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import com.personal.fitlog.ui.train.LibraryThumb
import com.personal.fitlog.ui.common.SafeDialogFrame

/** Pure mapping from a built session into a reusable WorkoutPlan template. */
fun builtSessionToPlan(session: MuscleSessionBuilder.BuiltSession, title: String, termLabel: String): WorkoutPlan =
    MuscleSessionBuilder.toWorkoutPlan(session, title, termLabel)

@Composable
fun SessionBuilderDialog(
    state: AppState,
    app: FitApplication,
    term: String,
    onDismiss: () -> Unit,
    onStartPlan: (String) -> Unit,
    toast: (String) -> Unit
) {
    val palette = LocalFitPalette.current
    val repo = app.repo
    val catalog = MuscleCatalogRepo.catalog
    val taxonomy = MuscleCatalogRepo.taxonomy
    val exercises = remember(state.customExercises) { repo.allLibrary() }
    val termLabel = catalog?.termLabel(term, taxonomy) ?: term

    var minutes by rememberSaveable { mutableIntStateOf(40) }
    var seed by rememberSaveable { mutableIntStateOf(1) }
    var swaps by remember { mutableStateOf<List<Pair<Int, Int>>>(emptyList()) }

    val session = remember(state.history, term, minutes, seed, swaps, state.customExercises, catalog, taxonomy) {
        if (catalog == null) return@remember MuscleSessionBuilder.BuiltSession(emptyList(), 0, emptyList(), false, emptyList())
        var s = MuscleSessionBuilder.buildSession(state, catalog, exercises, listOf(term), minutes, seed, taxonomy = taxonomy)
        for ((idx, sd) in swaps) {
            s = MuscleSessionBuilder.swapPick(state, catalog, exercises, s, idx, sd)
        }
        s
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SafeDialogFrame(
        fixedHeightFraction = null,
        maxHeightFraction = 0.88f,
        widthFraction = 0.95f,
        shape = RoundedCornerShape(24.dp),
        color = palette.surface
    ) {
Column(modifier = Modifier.fillMaxWidth().heightIn(max = 690.dp)) {
                Row(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("组一节「$termLabel」训练", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                        Text("复合动作排前 · 避开刚练过的疲劳部位 · 每个动作都可换", fontSize = 11.sp, color = palette.onSurfaceVariant)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "关闭", tint = palette.onSurfaceVariant) }
                }

                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
                    SegmentedControl(
                        options = MuscleSessionBuilder.DURATIONS.map { "$it" to "$it 分钟" },
                        selectedKey = "$minutes",
                        onSelect = { minutes = it.toInt(); swaps = emptyList() }
                    )
                }

                if (session.allTired) {
                    Text("提示：所选部位近 36 小时训练量都很大、仍在恢复期；已照常生成，请减轻重量悠着练。", fontSize = 11.sp, color = if (palette.isDark) Color(0xFFFCD34D) else Color(0xFFB45309), modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp), lineHeight = 16.sp)
                } else if (session.tiredSlugs.isNotEmpty() && catalog != null) {
                    val tiredNames = session.tiredSlugs.mapNotNull { catalog.muscleBySlug[it]?.short }.joinToString("、")
                    Text("已主动避开近 36 小时训练量较大的部位：$tiredNames", fontSize = 11.sp, color = palette.accentSoftText, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
                }

                if (session.picks.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                        Text("力量动作库里针对「$termLabel」的负重动作不够多，试试选择它所属的大肌群组。", fontSize = 12.5.sp, color = palette.onSurfaceVariant, modifier = Modifier.padding(20.dp), lineHeight = 20.sp)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false).padding(horizontal = 14.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(session.picks, key = { idx, p -> "pick_${idx}_${p.exercise.id}" }) { idx, p ->
                            Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    LibraryThumb(p.exercise, modifier = Modifier.size(50.dp).clip(RoundedCornerShape(10.dp)))
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(p.exercise.name, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        val dose = if (p.isDuration) "${p.sets}×${p.minReps}秒" else "${p.sets}×${if (p.minReps == p.maxReps) "${p.minReps}" else "${p.minReps}~${p.maxReps}"}次"
                                        Text("$dose · 休${p.restSec}s" + if (p.weightKg > 0) " · ${Engine.formatNum(p.weightKg, 1)}kg" else " · 自重", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText)
                                        Text(p.why, fontSize = 10.5.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    TonalButton(
                                        onClick = { swaps = swaps + Pair(idx, seed * 31 + swaps.size + 7) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) { Text("换", fontSize = 12.sp) }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = palette.outline.copy(alpha = 0.5f))
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                    if (session.picks.isNotEmpty()) {
                        Text("预计约 ${session.estMinutes} 分钟 · 共 ${session.picks.size} 个动作", fontSize = 11.sp, color = palette.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TonalButton(
                            onClick = { swaps = emptyList(); seed += 1 },
                            modifier = Modifier.weight(1f).height(44.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                        ) { Text("换一批", fontSize = 12.5.sp) }
                        TonalButton(
                            onClick = {
                                if (session.picks.isEmpty()) return@TonalButton
                                val uniqueTitle = com.personal.fitlog.core.PlanStandards.uniqueName("${termLabel}专项", repo.state.value.plans.map { it.name })
                                val plan = builtSessionToPlan(session, uniqueTitle, termLabel)
                                repo.savePlanTemplate(plan)
                                toast("已保存「$uniqueTitle」到「训练日 → 自定义/插件包」")
                                onDismiss()
                            },
                            enabled = session.picks.isNotEmpty(),
                            modifier = Modifier.weight(1f).height(44.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                        ) { Text("存为课表", fontSize = 12.5.sp) }
                    }
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton(
                        onClick = {
                            if (session.picks.isEmpty()) return@PrimaryButton
                            val uniqueTitle = com.personal.fitlog.core.PlanStandards.uniqueName("${termLabel}专项", repo.state.value.plans.map { it.name })
                            val plan = builtSessionToPlan(session, uniqueTitle, termLabel)
                            repo.savePlanTemplate(plan)
                            onStartPlan(plan.id)
                        },
                        enabled = session.picks.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) { Text("开始这节课训练", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
    }
    }
}
