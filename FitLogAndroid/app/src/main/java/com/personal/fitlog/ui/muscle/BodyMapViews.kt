package com.personal.fitlog.ui.muscle

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.personal.fitlog.core.muscle.BodyViewGeom
import com.personal.fitlog.core.muscle.MuscleCatalogRepo
import com.personal.fitlog.core.muscle.MuscleJsonParser
import com.personal.fitlog.ui.theme.LocalFitPalette

private val DRAW_ORDER = listOf(
    "trapezius", "front-delts", "side-delts", "rear-delts", "chest", "lats", "upper-back", "serratus",
    "biceps", "triceps", "forearm", "abs", "obliques", "lower-back",
    "gluteal", "quadriceps", "hamstring", "adductors", "hip-flexors", "calves", "tibialis"
)

private class ViewPaths(
    val inertPaths: List<Path>,
    val musclePaths: Map<String, Path>,
    val inertRegions: List<android.graphics.Region>,
    val muscleRegions: List<Pair<String, android.graphics.Region>> // drawn last -> tested first (reverse order stored)
)

@Composable
private fun rememberViewPaths(view: BodyViewGeom): ViewPaths = remember(view) {
    fun polyToPath(flat: FloatArray, target: Path) {
        if (flat.size < 6) return
        target.moveTo(flat[0], flat[1])
        var i = 2
        while (i + 1 < flat.size) {
            target.lineTo(flat[i], flat[i + 1])
            i += 2
        }
        target.close()
    }
    fun regionFor(flats: List<FloatArray>): android.graphics.Region {
        val result = android.graphics.Region()
        for (flat in flats) {
            if (flat.size < 6) continue
            val ap = android.graphics.Path()
            ap.moveTo(flat[0], flat[1])
            var i = 2
            while (i + 1 < flat.size) {
                ap.lineTo(flat[i], flat[i + 1])
                i += 2
            }
            ap.close()
            val rf = android.graphics.RectF()
            ap.computeBounds(rf, true)
            val rect = android.graphics.Rect(kotlin.math.floor(rf.left).toInt(), kotlin.math.floor(rf.top).toInt(), kotlin.math.ceil(rf.right).toInt() + 1, kotlin.math.ceil(rf.bottom).toInt() + 1)
            val r = android.graphics.Region()
            r.setPath(ap, android.graphics.Region(rect))
            result.op(r, android.graphics.Region.Op.UNION)
        }
        return result
    }
    val inertP = view.inert.map { fl -> Path().also { polyToPath(fl, it) } }
    val inertR = view.inert.map { listOf(it).let { l -> regionFor(l) } }
    val mPaths = LinkedHashMap<String, Path>()
    val mRegions = ArrayList<Pair<String, android.graphics.Region>>()
    for (slug in DRAW_ORDER) {
        val flats = view.muscles[slug] ?: continue
        if (flats.isEmpty()) continue
        val p = Path()
        for (fl in flats) polyToPath(fl, p)
        mPaths[slug] = p
        mRegions.add(slug to regionFor(flats))
    }
    ViewPaths(inertP, mPaths, inertR, mRegions.asReversed())
}

private data class LevelColors(val base: Color, val secondary: Color, val primary: Color, val inert: Color, val stroke: Color, val selRing: Color)

@Composable
private fun levelColors(): LevelColors {
    val p = LocalFitPalette.current
    return if (p.isDark) {
        LevelColors(
            base = Color(0xFF2B303C), secondary = Color(0xFF166448), primary = Color(0xFF34D399),
            inert = Color(0xFF3B4250), stroke = Color(0xFF161920), selRing = Color(0xFFFDE047)
        )
    } else {
        LevelColors(
            base = Color(0xFFC5CFDD), secondary = Color(0xFF6EE7B7), primary = Color(0xFF0EA371),
            inert = Color(0xFFE5E9F0), stroke = Color(0xFFFFFFFF), selRing = Color(0xFFEA580C)
        )
    }
}

private fun DrawScope.drawBodyGeom(
    view: BodyViewGeom,
    vp: ViewPaths,
    weights: Map<String, Float>,
    selected: Set<String>,
    cols: LevelColors,
    strokeScalePx: Float
) {
    val vx = view.vb[0]; val vy = view.vb[1]; val vw = view.vb[2]; val vh = view.vb[3]
    val sc = minOf(size.width / vw, size.height / vh)
    val dx = (size.width - vw * sc) / 2f
    val dy = (size.height - vh * sc) / 2f
    withTransform({
        translate(dx, dy)
        scale(sc, sc, Offset.Zero)
        translate(-vx, -vy)
    }) {
        val sw = (1.5f * strokeScalePx / sc).coerceIn(1.5f, 6.5f)
        for (ip in vp.inertPaths) {
            drawPath(ip, cols.inert)
            drawPath(ip, cols.stroke, style = Stroke(width = sw))
        }
        for ((slug, path) in vp.musclePaths) {
            val lv = MuscleJsonParser.regionLevel(weights, slug, view)
            val isSel = slug in selected
            val fill = when {
                isSel -> cols.primary
                lv >= 0.85f -> cols.primary
                lv > 0.05f -> cols.secondary
                else -> cols.base
            }
            drawPath(path, fill)
            drawPath(path, if (isSel) cols.selRing else cols.stroke, style = Stroke(width = if (isSel) sw * 2.6f else sw))
        }
    }
}

/** Full interactive front + back body map. Tap a muscle region to invoke onMuscleClick(slug). */
@Composable
fun InteractiveBodyMap(
    weights: Map<String, Float> = emptyMap(),
    selectedSlugs: Set<String> = emptySet(),
    onMuscleClick: ((String) -> Unit)? = null,
    body: String = "male",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalFitPalette.current
    val ver by MuscleCatalogRepo.readyVersion.collectAsState()
    LaunchedEffect(Unit) { runCatching { MuscleCatalogRepo.ensureLoaded(context) } }
    val geoms = MuscleCatalogRepo.bodyMap?.get(body) ?: MuscleCatalogRepo.bodyMap?.get("male")

    if (geoms == null || ver < 0) {
        Box(modifier = modifier.fillMaxWidth().height(190.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(modifier = Modifier.size(28.dp), color = palette.accent)
        }
        return
    }
    val cols = levelColors()
    val selNames = selectedSlugs.mapNotNull { s -> MuscleCatalogRepo.catalog?.muscleBySlug?.get(s)?.name ?: s }.joinToString("、")
    // Keep the latest click lambda without restarting pointerInput on every parent recomposition (selection change, etc.).
    val currentOnClick = rememberUpdatedState(onMuscleClick)

    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("front" to "正面（点击肌肉查看动作）", "back" to "背面（点击肌肉查看动作）").forEach { (side, label) ->
            val view = geoms[side] ?: return@forEach
            val vp = rememberViewPaths(view)
            Box(
                modifier = Modifier.weight(1f).aspectRatio(0.62f)
                    .semantics { contentDescription = if (selNames.isNotBlank()) "$label，当前选中：$selNames" else label }
            ) {
                Canvas(
                    modifier = Modifier.fillMaxSize().then(
                        if (onMuscleClick != null) Modifier.pointerInput(view, vp) {
                            detectTapGestures { pos ->
                                val vw = view.vb[2]; val vh = view.vb[3]; val vx = view.vb[0]; val vy = view.vb[1]
                                val sc = minOf(size.width / vw, size.height / vh)
                                val dx = (size.width - vw * sc) / 2f
                                val dy = (size.height - vh * sc) / 2f
                                val bx = ((pos.x - dx) / sc + vx).toInt()
                                val by = ((pos.y - dy) / sc + vy).toInt()
                                // V2.22: widen the effective tap target — exact polygon test first, then try a small ring of
                                // offsets (≈3mm in viewBox units) so small muscles/edges are much easier to hit.
                                var hit: String? = null
                                for ((slug, region) in vp.muscleRegions) {
                                    if (region.contains(bx, by)) { hit = slug; break }
                                }
                                if (hit == null) {
                                    val r = 18
                                    val offsets = listOf(r to 0, -r to 0, 0 to r, 0 to -r, r to r, -r to r, r to -r, -r to -r)
                                    outer@ for ((dx, dy) in offsets) {
                                        for ((slug, region) in vp.muscleRegions) {
                                            if (region.contains(bx + dx, by + dy)) { hit = slug; break@outer }
                                        }
                                    }
                                }
                                hit?.let { currentOnClick.value?.invoke(it) }
                            }
                        } else Modifier
                    )
                ) {
                    drawBodyGeom(view, vp, weights, selectedSlugs, cols, density)
                }
            }
        }
    }
}

/** Non-interactive tiny front + back silhouettes (like openGym MiniBodyMap) for plan cards, Home Hero and template cards. */
@Composable
fun MiniBodyMapThumb(
    weights: Map<String, Float>,
    modifier: Modifier = Modifier,
    primaryColor: Color? = null,
    secondaryColor: Color? = null,
    baseColor: Color? = null,
    inertColor: Color? = null,
    body: String = "male"
) {
    val context = LocalContext.current
    val palette = LocalFitPalette.current
    val ver by MuscleCatalogRepo.readyVersion.collectAsState()
    LaunchedEffect(Unit) { runCatching { MuscleCatalogRepo.ensureLoaded(context) } }
    val geoms = MuscleCatalogRepo.bodyMap?.get(body) ?: MuscleCatalogRepo.bodyMap?.get("male") ?: return
    val front = geoms["front"] ?: return
    val back = geoms["back"] ?: return
    val vpF = rememberViewPaths(front)
    val vpB = rememberViewPaths(back)
    val base = baseColor ?: if (palette.isDark) Color(0xFF374151) else Color(0xFFE5E7EB)
    val cols = LevelColors(
        base = base,
        secondary = secondaryColor ?: palette.accent.copy(alpha = 0.45f),
        primary = primaryColor ?: palette.accent,
        inert = inertColor ?: if (palette.isDark) Color(0xFF4B5563) else Color(0xFFD1D5DB),
        stroke = base.copy(alpha = 0.0f), selRing = Color.Transparent
    )
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(1.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(modifier = Modifier.weight(1f).fillMaxHeight()) { drawBodyGeom(front, vpF, weights, emptySet(), cols, density * 0.6f) }
        Canvas(modifier = Modifier.weight(1f).fillMaxHeight()) { drawBodyGeom(back, vpB, weights, emptySet(), cols, density * 0.6f) }
    }
}
