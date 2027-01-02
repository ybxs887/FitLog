package com.personal.fitlog.ui.train

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.SeedData
import com.personal.fitlog.core.muscle.MuscleCatalogRepo
import com.personal.fitlog.model.AppState
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.muscle.MiniBodyMapThumb
import com.personal.fitlog.ui.theme.LocalFitPalette
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

/** Full-screen secondary page for starter template library (no nested Dialog scrim or height-clipping issues). */
@Composable
fun StarterTemplatesScreen(
    state: AppState,
    app: FitApplication,
    onBack: () -> Unit,
    toast: (String) -> Unit
) {
    val palette = LocalFitPalette.current
    val repo = app.repo
    val options = remember { SeedData.starterTemplateOptions() }
    var confirmReplace by remember { mutableStateOf<SeedData.StarterTemplateOption?>(null) }
    val exById = remember { app.repo.allLibrary().associateBy { it.id } }
    val ctxMuscle = androidx.compose.ui.platform.LocalContext.current
    val mVer by MuscleCatalogRepo.readyVersion.collectAsState()
    LaunchedEffect(Unit) { runCatching { MuscleCatalogRepo.ensureLoaded(ctxMuscle) } }
    val catalog = if (mVer >= 0) MuscleCatalogRepo.catalog else null

    BackHandler(enabled = confirmReplace != null) { confirmReplace = null }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { if (confirmReplace != null) confirmReplace = null else onBack() }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = palette.onSurface)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(if (confirmReplace != null) "确认整套替换" else "示例训练日模板", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                Text("纯模板课表 · 不含任何个人历史数据", fontSize = 11.sp, color = palette.onSurfaceVariant)
            }
        }

        val target = confirmReplace
        if (target != null) {
            val hasChecked = state.draft?.exercises?.any { ex -> ex.sets.any { it.done } } == true
            Column(modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionCard {
                    Text("整套替换现有课表？", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                    Spacer(Modifier.height(10.dp))
                    Text("将把当前 ${state.plans.size} 个训练日模板整体替换为「${target.title}」（共 ${target.plans.size} 个训练日）。", fontSize = 13.sp, color = palette.onSurface, lineHeight = 20.sp)
                    Spacer(Modifier.height(8.dp))
                    Text("你的历史训练记录、体测、饮食和打卡全部保留，不会受影响。", fontSize = 12.5.sp, color = palette.accentSoftText, lineHeight = 19.sp)
                    Spacer(Modifier.height(8.dp))
                    Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(10.dp)) {
                        Text("提示：替换后当前未归档草稿（含勾选、临时添加的动作与备注）会重建，现有自建/插件课表也会被这套模板替换移除（历史训练与体测饮食保留）。若要保留当前训练，请点「取消」先去归档，或选「追加到计划」。", fontSize = 11.5.sp, color = palette.onSurface, lineHeight = 18.sp, modifier = Modifier.padding(10.dp))
                    }
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton(
                        onClick = {
                            val msg = repo.applyStarterTemplatePack(target, replaceExisting = true)
                            confirmReplace = null
                            toast(msg)
                            onBack()
                        },
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) { Text("确认整套替换", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                    Spacer(Modifier.height(8.dp))
                    TonalButton(onClick = { confirmReplace = null }, modifier = Modifier.fillMaxWidth()) { Text("取消，保留现有课表") }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "hint") {
                    Text(
                        if (state.plans.isEmpty()) "当前还没有训练日模板，选一套点「一键使用这套模板」就能立刻开始练：" else "「追加到计划」只把新训练日加入计划列表、绝不切走你正在练的课表；「整套替换」则把课表整体换成这套（二次确认后执行）。",
                        fontSize = 12.sp, color = palette.onSurfaceVariant, lineHeight = 18.sp
                    )
                }
                items(options, key = { it.key }) { opt ->
                    val weights = remember(opt.key, catalog) {
                        if (catalog != null) catalog.weightsForPlanExercises(opt.plans.flatMap { it.exercises }) { pe -> pe.libId.takeIf { id -> id.isNotBlank() }?.let { exById[it] } } else emptyMap()
                    }
                    SectionCard(contentPadding = PaddingValues(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(opt.title, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                                Spacer(Modifier.height(6.dp))
                                Surface(shape = RoundedCornerShape(6.dp), color = palette.accentSoft) {
                                    Text(opt.badge, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText, modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp))
                                }
                            }
                            if (weights.isNotEmpty()) {
                                MiniBodyMapThumb(weights = weights, modifier = Modifier.size(width = 66.dp, height = 68.dp))
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(opt.desc, fontSize = 12.sp, color = palette.onSurfaceVariant, lineHeight = 18.sp)
                        Spacer(Modifier.height(6.dp))
                        Text("动作预览：${opt.preview}", fontSize = 11.5.sp, color = palette.onSurface, lineHeight = 17.sp)
                        Spacer(Modifier.height(12.dp))
                        if (state.plans.isEmpty()) {
                            PrimaryButton(
                                onClick = {
                                    val msg = repo.applyStarterTemplatePack(opt, replaceExisting = false)
                                    toast(msg)
                                    onBack()
                                },
                                modifier = Modifier.fillMaxWidth().height(44.dp)
                            ) { Text("一键使用这套模板开练", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold) }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TonalButton(
                                    onClick = {
                                        val msg = repo.applyStarterTemplatePack(opt, replaceExisting = false)
                                        toast(msg)
                                    },
                                    modifier = Modifier.weight(1f).height(44.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) { Text("追加到计划", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                                PrimaryButton(
                                    onClick = { confirmReplace = opt },
                                    modifier = Modifier.weight(1f).height(44.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) { Text("整套替换", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                            }
                        }
                    }
                }
            }
        }
    }
}
