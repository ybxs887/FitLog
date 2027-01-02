package com.personal.fitlog.ui.plugins

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.RecipePackEngine
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.RecipeSpec
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import java.time.LocalDate
import kotlin.math.roundToInt

/** V2.15.0 (G4.2): official Tier-1 recipe_pack screen — browse recipes, adjust servings/slot, confirm before logging to today's diet. */
@Composable
fun RecipePackScreen(
    state: AppState,
    app: FitApplication,
    onBack: () -> Unit,
    toast: (String) -> Unit
) {
    val palette = LocalFitPalette.current
    val repo = app.repo
    val plugin = state.installedPlugins.firstOrNull { it.id == "recipe_pack" }
    val recipes = plugin?.recipes.orEmpty()
    var query by rememberSaveable { mutableStateOf("") }
    var tagFilter by rememberSaveable { mutableStateOf("全部") }
    var detailRecipe by remember { mutableStateOf<RecipeSpec?>(null) }
    var detailSlot by remember { mutableStateOf("lunch") }
    var detailMultiplier by remember { mutableStateOf(1.0) }
    var detailSavePreset by remember { mutableStateOf(false) }
    val shown = remember(recipes, query, tagFilter) { RecipePackEngine.filter(recipes, query, tagFilter) }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(modifier = Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = palette.onSurface) }
            Column(modifier = Modifier.weight(1f)) {
                Text("食谱与便当包", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                Text("官方插件 recipe_pack · 热量为估算值 · 仅本机，不联网", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "recipe_intro") {
                Surface(color = palette.accentSoft, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "点食谱查看食材用量、步骤和过敏原提示；在详情里选择份量与餐次后，点「记入今日饮食」才会写入饮食记录（可同时在饮食页删除/修改）。热量与营养为估算值，实际以食材份量与包装标签为准，有食物过敏请先核对配料。",
                        fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp, modifier = Modifier.padding(12.dp)
                    )
                }
            }
            if (plugin == null || recipes.isEmpty()) {
                item(key = "recipe_empty") { EmptyBoxHint("尚未安装或启用「食谱与便当包」，请先在插件市场安装。") }
            } else {
                item(key = "recipe_filters") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoftTextField(
                            value = query, onValueChange = { query = it.take(30) },
                            placeholder = { Text("搜索食谱或食材（如：鸡胸、番茄、燕麦）", fontSize = 12.sp) },
                            singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()
                        )
                        HorizontalChipRow {
                            RecipePackEngine.TAG_FILTERS.forEach { t ->
                                ChoiceChipSimple(t, tagFilter == t, { tagFilter = t })
                            }
                        }
                        Text("共 ${shown.size} / ${recipes.size} 道食谱", fontSize = 11.sp, color = palette.onSurfaceVariant)
                    }
                }
                if (shown.isEmpty()) {
                    item(key = "recipe_no_match") { EmptyBoxHint("没有找到匹配的食谱，试试清空搜索词或切换标签。") }
                } else {
                    items(shown, key = { it.id }) { r ->
                        SectionCard(contentPadding = PaddingValues(14.dp)) {
                            Column(modifier = Modifier.fillMaxWidth().clickable {
                                detailRecipe = r; detailSlot = r.slotId; detailMultiplier = 1.0; detailSavePreset = false
                            }, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(r.name, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    TagPill(RecipePackEngine.slotLabel(r.slotId), bg = palette.accentSoft, fg = palette.accentSoftText)
                                }
                                Text("${RecipePackEngine.macroSummary(r)} · 约 ${r.minutes} 分钟", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText)
                                if (r.tags.isNotEmpty()) {
                                    Text(r.tags.joinToString(" · "), fontSize = 10.5.sp, color = palette.onSurfaceVariant)
                                }
                                if (r.allergens.isNotEmpty()) {
                                    Text("过敏原：${r.allergens.joinToString("、")}", fontSize = 10.5.sp, color = if (palette.isDark) Color(0xFFFCD34D) else Color(0xFFB45309), lineHeight = 15.sp)
                                }
                                Text("食材 ${r.ingredients.size} 项 · 步骤 ${r.steps.size} 步 · 点击查看并记入饮食 ›", fontSize = 10.5.sp, color = palette.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            item(key = "recipe_footer") {
                Text("食谱数据来自已安装插件，只保存在本机；记入饮食前会展示份量、餐次与过敏原。", fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp, modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp))
            }
        }
    }

    detailRecipe?.let { r ->
        val m = RecipePackEngine.scale(r, detailMultiplier)
        AlertDialog(
            onDismissRequest = { detailRecipe = null },
            title = { Text(r.name, fontSize = 17.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(RecipePackEngine.macroSummary(r, detailMultiplier), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText)
                    Text("耗时约 ${r.minutes} 分钟 · 默认${RecipePackEngine.slotLabel(r.slotId)}" + if (r.tags.isNotEmpty()) " · ${r.tags.joinToString(" / ")}" else "", fontSize = 11.sp, color = palette.onSurfaceVariant)
                    if (r.allergens.isNotEmpty()) {
                        Text("过敏原提示：${r.allergens.joinToString("、")}（如有过敏请勿选用或替换食材）", fontSize = 11.sp, color = FitRed, lineHeight = 16.sp)
                    }
                    Spacer(Modifier.height(2.dp))
                    Text("份量", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                    HorizontalChipRow {
                        RecipePackEngine.SERVING_OPTIONS.forEach { k ->
                            ChoiceChipSimple((if (k == k.roundToInt().toDouble()) "${k.roundToInt()}" else "$k") + " 份", detailMultiplier == k, { detailMultiplier = k })
                        }
                    }
                    Text("记入哪个餐次", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                    HorizontalChipRow {
                        RecipePackEngine.SLOT_IDS.forEach { sid ->
                            ChoiceChipSimple(RecipePackEngine.slotLabel(sid), detailSlot == sid, { detailSlot = sid })
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text("食材", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                    RecipePackEngine.ingredientLines(r, detailMultiplier).forEach { line -> Text("• $line", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp) }
                    if (r.steps.isNotEmpty()) {
                        Spacer(Modifier.height(2.dp))
                        Text("做法", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                        r.steps.forEachIndexed { i, s -> Text("${i + 1}. $s", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp) }
                    }
                    if (r.tips.isNotBlank()) Text("小贴士：${r.tips}", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { detailSavePreset = !detailSavePreset }) {
                        Checkbox(checked = detailSavePreset, onCheckedChange = { detailSavePreset = it })
                        Text("同时保存为常吃搭配（可在饮食搭配库复用）", fontSize = 11.sp, color = palette.onSurface, lineHeight = 15.sp)
                    }
                }
            },
            confirmButton = {
                PrimaryButton(
                    onClick = {
                        if (repo.isWriteBlocked) { toast("当前处于数据保护模式，请先恢复备份"); return@PrimaryButton }
                        val name = r.name + if (detailMultiplier != 1.0) " ×${detailMultiplier.let { if (it == it.roundToInt().toDouble()) it.roundToInt().toString() else it.toString() }}" else ""
                        repo.addMeal(
                            date = LocalDate.now().toString(), slotId = detailSlot, name = name,
                            kcal = m.kcal, protein = m.proteinG, carb = m.carbG, fat = m.fatG,
                            savePreset = detailSavePreset, note = RecipePackEngine.mealNote(r, detailMultiplier)
                        )
                        toast("已记入今日饮食：$name（${RecipePackEngine.slotLabel(detailSlot)}）")
                        detailRecipe = null
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("记入今日饮食", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { detailRecipe = null }) { Text("关闭") } }
        )
    }
}
