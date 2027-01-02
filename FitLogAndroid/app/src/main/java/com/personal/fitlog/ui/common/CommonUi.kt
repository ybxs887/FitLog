package com.personal.fitlog.ui.common

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.widget.ImageView
import android.widget.VideoView
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.personal.fitlog.model.LibraryExercise
import com.personal.fitlog.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SnackActionRequest(
    val message: String,
    val actionLabel: String = "撤销",
    val longDuration: Boolean = false,
    val onAction: () -> Unit = {},
    val onDismissed: (() -> Unit)? = null
)

/** Global Snackbar-with-action bridge provided by MainActivity (no signature plumbing needed across screens). */
val LocalSnackAction = staticCompositionLocalOf<((SnackActionRequest) -> Unit)?> { null }

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalFitPalette.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = containerColor,
        shadowElevation = 0.dp,
        // V2.25: light cards get a hairline warm border so cards read cleanly on the warm paper background.
        border = BorderStroke(1.dp, palette.outline.copy(alpha = if (palette.isDark) 0.55f else 0.85f))
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun SectionTitle(title: String, subtitle: String? = null, trailing: (@Composable RowScope.() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, lineHeight = 21.sp)
            if (subtitle != null) {
                Spacer(Modifier.height(3.dp))
                Text(subtitle, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 16.sp)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, content = trailing)
        }
    }
}

@Composable
fun TagPill(text: String, bg: Color = MaterialTheme.colorScheme.surfaceVariant, fg: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Surface(color = bg, shape = RoundedCornerShape(99.dp)) {
        Text(
            text = text,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            maxLines = 1
        )
    }
}

@Composable
fun RoundedProgressBar(pct: Float, color: Color, modifier: Modifier = Modifier, trackColor: Color = LocalFitPalette.current.surfaceAlt, height: androidx.compose.ui.unit.Dp = 6.dp) {
    val animatedPct by animateFloatAsState(targetValue = pct.coerceIn(0f, 1f), animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing), label = "progressAnim")
    Box(modifier = modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(50)).background(trackColor)) {
        val p = animatedPct.coerceIn(0f, 1f)
        if (p > 0.001f) {
            Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(p).background(color))
        }
    }
}

@Composable
fun FitProgressBar(label: String, valueText: String, pct: Float, color: Color) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(valueText, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.height(6.dp))
        RoundedProgressBar(pct = pct, color = color)
    }
}

@Composable
fun HorizontalChipRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        content()
        // Trailing breathing room so the last chip is never flush-cut by the screen edge
        Spacer(Modifier.width(14.dp))
    }
}

@Composable
fun ChoiceChipSimple(text: String, selected: Boolean, onClick: () -> Unit, selectedColor: Color? = null, selectedContentColor: Color? = null) {
    val palette = LocalFitPalette.current
    val selBg = selectedColor ?: palette.buttonBg
    val fg = when {
        !selected -> palette.onSurfaceVariant
        selectedContentColor != null -> selectedContentColor
        selectedColor == null -> palette.buttonText // Exact design-system pair for palette.buttonBg (high contrast on every skin)
        selBg.luminance() > 0.45f -> Color(0xFF0F172A)
        else -> Color.White
    }
    Surface(
        modifier = Modifier.wrapContentHeight().heightIn(min = 48.dp).widthIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick),
        color = if (selected) selBg else palette.surfaceAlt,
        shape = RoundedCornerShape(10.dp)
    ) {
        // NEVER use fillMaxHeight() here: horizontalScroll Row gives remaining screen maxHeight and would stretch chip to full screen height!
        Box(contentAlignment = Alignment.Center, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(
                text,
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = fg,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                maxLines = 1
            )
        }
    }
}

/** Unified primary button (12dp rounded, palette.buttonBg/buttonText — never stadium pill by accident). */
@Composable
fun PrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(12.dp),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    val palette = LocalFitPalette.current
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        contentPadding = contentPadding,
        colors = ButtonDefaults.buttonColors(
            containerColor = palette.buttonBg,
            contentColor = palette.buttonText,
            disabledContainerColor = palette.buttonBg.copy(alpha = 0.45f),
            disabledContentColor = palette.buttonText.copy(alpha = 0.7f)
        ),
        content = content
    )
}

/** Unified segmented selector (same grey-track + sliding white card style as Train sub-tabs). */
@Composable
fun SegmentedControl(options: List<Pair<String, String>>, selectedKey: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalFitPalette.current
    Row(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(palette.surfaceAlt).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { (key, label) ->
            val sel = selectedKey == key
            Surface(
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { onSelect(key) },
                color = if (sel) palette.surface else Color.Transparent,
                shadowElevation = if (sel) 1.dp else 0.dp,
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    label, fontSize = 13.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    color = if (sel) palette.onSurface else palette.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp), maxLines = 1
                )
            }
        }
    }
}

/** Modern soft-filled input field (borderless, 12dp rounded, soft surface fill — no harsh OutlinedTextField boxes). */
@Composable
fun SoftTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    textStyle: TextStyle = TextStyle(fontSize = 14.sp),
    shape: Shape = RoundedCornerShape(12.dp),
    enabled: Boolean = true
) {
    val palette = LocalFitPalette.current
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        label = label,
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else minLines.coerceAtLeast(1),
        maxLines = if (singleLine) 1 else maxLines.coerceAtLeast(1),
        keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation,
        textStyle = textStyle.copy(color = if (textStyle.color == Color.Unspecified) palette.onSurface else textStyle.color, fontSize = if (textStyle.fontSize == androidx.compose.ui.unit.TextUnit.Unspecified) 14.sp else textStyle.fontSize),
        shape = shape,
        colors = TextFieldDefaults.colors(
            focusedTextColor = palette.onSurface,
            unfocusedTextColor = palette.onSurface,
            focusedContainerColor = palette.surfaceAlt,
            unfocusedContainerColor = palette.surfaceAlt,
            disabledContainerColor = palette.surfaceAlt,
            cursorColor = palette.buttonBg,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            focusedLabelColor = palette.accentSoftText,
            unfocusedLabelColor = palette.onSurfaceVariant,
            focusedLeadingIconColor = palette.onSurfaceVariant,
            unfocusedLeadingIconColor = palette.onSurfaceVariant
        )
    )
}

/** Modern tonal secondary button: soft surfaceAlt fill, zero border, consistent 12dp radius. */
@Composable
fun TonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(12.dp),
    border: BorderStroke? = null,
    colors: ButtonColors? = null,
    containerColor: Color? = null,
    contentColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    content: @Composable RowScope.() -> Unit
) {
    val palette = LocalFitPalette.current
    val baseBg = containerColor ?: palette.surfaceAlt
    val baseFg = contentColor ?: palette.onSurface
    val defaultColors = ButtonDefaults.buttonColors(
        containerColor = baseBg,
        contentColor = baseFg,
        disabledContainerColor = baseBg.copy(alpha = 0.5f),
        disabledContentColor = baseFg.copy(alpha = 0.5f)
    )
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "tonalPress"
    )
    Button(
        onClick = onClick,
        modifier = modifier.graphicsLayer { scaleX = pressScale; scaleY = pressScale },
        enabled = enabled,
        interactionSource = interaction,
        shape = shape,
        colors = colors ?: defaultColors,
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp, disabledElevation = 0.dp, hoveredElevation = 0.dp, focusedElevation = 0.dp),
        border = border,
        contentPadding = contentPadding,
        content = content
    )
}

/** Gym-friendly large-button numeric keypad so sweaty hands never fight the soft keyboard. */
@Composable
fun NumberKeypadDialog(
    title: String,
    initialValue: Double,
    unit: String,
    allowDecimal: Boolean = true,
    showApplyToRest: Boolean = false,
    showPlateHint: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (Double, Boolean) -> Unit
) {
    var text by remember { mutableStateOf(if (initialValue % 1.0 == 0.0) initialValue.toInt().toString() else initialValue.toString()) }
    var applyRest by remember { mutableStateOf(false) }
    val palette = LocalFitPalette.current

    SafeFormDialog(
        title = "输入数值",
        onDismiss = onDismiss,
        scrollContent = false,
        fillFraction = 0.9f,
        bottomBar = {
            TonalButton(onClick = onDismiss, modifier = Modifier.weight(1f).height(46.dp)) { Text("取消", fontSize = 13.5.sp) }
            Button(
                onClick = { onConfirm(text.toDoubleOrNull() ?: initialValue, applyRest); onDismiss() },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.buttonBg, contentColor = palette.buttonText),
                modifier = Modifier.weight(1.5f).height(46.dp)
            ) { Text("确定", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
        }
    ) {
        Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("$title（单位 $unit）", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1)
                    Text(text.ifBlank { "0" }, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface, maxLines = 1)
                }
            }
        }
        val quickDeltas = if (allowDecimal) listOf(-2.5, -1.0, 1.0, 2.5) else listOf(-5.0, -1.0, 1.0, 5.0)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            quickDeltas.forEach { d ->
                TonalButton(
                    onClick = {
                        val cur = text.toDoubleOrNull() ?: 0.0
                        val next = (cur + d).coerceAtLeast(0.0)
                        text = if (next % 1.0 == 0.0) next.toInt().toString() else next.toString()
                    },
                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp),
                    modifier = Modifier.weight(1f).height(38.dp)
                ) {
                    Text((if (d > 0) "+" else "") + (if (d % 1.0 == 0.0) d.toInt().toString() else d.toString()), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (unit == "kg" && showPlateHint) {
            val curW = text.toDoubleOrNull() ?: 0.0
            if (curW >= 12.0) {
                Spacer(Modifier.height(4.dp))
                Text("挂片参考：${com.personal.fitlog.core.Engine.computePlateLoading(curW, 20.0)}", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 14.sp, maxLines = 2)
            }
        }
        Spacer(Modifier.height(8.dp))

        val keys = if (allowDecimal) listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", ".", "0", "⌫")
            else listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "清", "0", "⌫")

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (row in keys.chunked(3)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    for (k in row) {
                        Surface(
                            modifier = Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(10.dp)).clickable {
                                when (k) {
                                   "⌫" -> text = text.dropLast(1)
                                   "清" -> text = ""
                                   "." -> { if (!text.contains(".")) text = if (text.isEmpty()) "0." else "$text." }
                                    else -> { if (text.length < 6) text += k }
                                }
                            },
                            color = if (k == "⌫" || k == "清") palette.outline else palette.surfaceAlt,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(k, fontSize = 19.sp, fontWeight = if (k == "⌫" || k == "清") FontWeight.Medium else FontWeight.SemiBold, color = palette.onSurface)
                            }
                        }
                    }
                }
            }
        }
        if (showApplyToRest) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable { applyRest = !applyRest },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = applyRest, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = palette.buttonBg, uncheckedColor = palette.onSurfaceVariant))
                Spacer(Modifier.width(4.dp))
                Text("同步修改本动作后续未勾选的组", fontSize = 12.5.sp, color = palette.onSurface)
            }
        }
    }
}

/** Loads two start/end pose images from assets and plays them as a cross-faded animation. */
@Composable
fun ExerciseDemoView(
    lib: LibraryExercise?,
    customMediaUri: String? = null,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val context = LocalContext.current
    var playing by remember { mutableStateOf(true) }
    var frame by remember { mutableStateOf(0) }
    var showSchematic by remember(lib?.id) { mutableStateOf(lib?.img0.isNullOrBlank() && customMediaUri.isNullOrBlank()) }

    LaunchedEffect(playing, customMediaUri, lib?.id) {
        while (playing && customMediaUri.isNullOrBlank()) {
            kotlinx.coroutines.delay(850)
            frame = 1 - frame
        }
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = LocalFitPalette.current.surfaceAlt
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (!customMediaUri.isNullOrBlank()) {
                LocalCustomMediaView(uriString = customMediaUri, modifier = Modifier.fillMaxSize())
            } else if (showSchematic && lib != null) {
                Box(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                    com.personal.fitlog.ui.train.MovementSchematicView(lib = lib, modifier = Modifier.fillMaxWidth())
                }
            } else if (lib != null && lib.img0.isNotBlank()) {
                val bitmaps by produceState<List<androidx.compose.ui.graphics.ImageBitmap>>(emptyList(), lib.id) {
                    value = withContext(Dispatchers.IO) {
                        val list = mutableListOf<androidx.compose.ui.graphics.ImageBitmap>()
                        listOf(lib.img0, lib.img1).forEach { p ->
                            if (p.isNotBlank()) {
                                runCatching {
                                    context.assets.open(p).use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
                                }.getOrNull()?.let { list.add(it) }
                            }
                        }
                        list
                    }
                }
                if (bitmaps.isNotEmpty()) {
                    val idx = (if (frame == 1 && bitmaps.size > 1) 1 else 0).coerceAtMost(bitmaps.size - 1)
                    Crossfade(targetState = idx, animationSpec = tween(320), label = "pose") { i ->
                        Image(
                            bitmap = bitmaps[i],
                            contentDescription = lib.name,
                            modifier = Modifier.fillMaxWidth().aspectRatio(if (compact) 2.1f else 1.7f),
                            contentScale = ContentScale.Fit
                        )
                    }
                } else {
                    Box(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                        com.personal.fitlog.ui.train.MovementSchematicView(lib = lib, modifier = Modifier.fillMaxWidth())
                    }
                }
            } else if (lib != null) {
                Box(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                    com.personal.fitlog.ui.train.MovementSchematicView(lib = lib, modifier = Modifier.fillMaxWidth())
                }
            }

            val hasRealDemoMedia = !customMediaUri.isNullOrBlank() || (lib != null && lib.img0.isNotBlank() && !showSchematic)
            if (customMediaUri.isNullOrBlank() && lib != null && lib.img0.isNotBlank()) {
                Surface(
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clickable { showSchematic = !showSchematic },
                    color = Color(0xCC141519), shape = RoundedCornerShape(50)
                ) {
                    Text(
                        if (showSchematic) "⇄ 看真人参考图" else "⇄ 看发力轨迹图",
                        color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            if (hasRealDemoMedia) {
                Surface(
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).clickable { playing = !playing },
                    color = Color(0xCC141519), shape = RoundedCornerShape(50)
                ) {
                    Text(
                        if (playing) "❚❚ 暂停示范" else "▶ 播放示范",
                        color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            if (customMediaUri.isNullOrBlank()) {
                if (lib != null && lib.img0.isNotBlank() && !showSchematic) Text(
                    when {
                        lib.imageSource == "google_flow_nano_banana3" -> "FitLog 原创动作示意 · 细节以文字要领为准"
                        lib.imageKind == "ref" -> "同类动作实拍参考 · 细节以文字要领为准"
                        else -> "参考示范图（个人自用素材）"
                    },
                    fontSize = 11.sp, color = Color.White,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color(0xB3141519), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun DemoPlaceholder(text: String, modifier: Modifier) {
    Box(modifier = modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.FitnessCenter, contentDescription = null, tint = FitGreen, modifier = Modifier.size(36.dp))
            Spacer(Modifier.height(4.dp))
            Text("动作要领演示 · 可绑定本地视频/动图", fontSize = 11.sp, color = Color(0xFF6B7280))
        }
    }
}

/** Plays a user-picked local video / GIF / animated WebP without bundling licensed media. */
@Composable
fun LocalCustomMediaView(uriString: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val uri = remember(uriString) { runCatching { Uri.parse(uriString) }.getOrNull() }
    val mimeType = remember(uri) { uri?.let { runCatching { context.contentResolver.getType(it) }.getOrNull() } }
    val isVideo = mimeType?.startsWith("video") == true || uriString.lowercase().let { it.contains("video") || it.endsWith(".mp4") }

    key(uriString) {
        AndroidView(
            modifier = modifier.heightIn(min = 180.dp),
            factory = { ctx ->
                if (isVideo) {
                    VideoView(ctx).apply {
                        setVideoURI(uri)
                        setOnPreparedListener { mp -> mp.isLooping = true; start() }
                    }
                } else {
                    ImageView(ctx).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        val drawable: Drawable? = if (Build.VERSION.SDK_INT >= 28) {
                            runCatching { ImageDecoder.decodeDrawable(ImageDecoder.createSource(ctx.contentResolver, uri!!)) }.getOrNull()
                        } else null
                        if (drawable is AnimatedImageDrawable) {
                            setImageDrawable(drawable)
                            drawable.start()
                        } else {
                            val bmp = runCatching { ctx.contentResolver.openInputStream(uri!!)?.use { BitmapFactory.decodeStream(it) } }.getOrNull()
                            setImageBitmap(bmp)
                        }
                    }
                }
            }
        )
    }
}

@Composable
fun EmptyBoxHint(text: String) {
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}


/**
 * Safe bounded form dialog for targetSdk 35 (Android 15 enforces edge-to-edge so dialog backgrounds extend under nav bars).
 * Invariants:
 *  1. decorFitsSystemWindows=false + explicit systemBarsPadding() & imePadding() on outer Surface
 *  2. Bounded height (fillMaxHeight fraction), never infinite/unbounded
 *  3. Single vertical scroll in middle weight(1f) area (children must NOT add another verticalScroll wrapper!)
 *  4. Fixed bottom action row outside scroll area, >=46dp touch height
 */
/**
 * Shared safe-area frame for custom full-screen-width Dialogs (usePlatformDefaultWidth=false, decorFitsSystemWindows=false).
 * Dialog decor on targetSdk 35 often consumes systemBars so Compose systemBarsPadding() reports 0 -> bottom buttons drop into 3-button nav.
 * This frame reads raw rootWindowInsets (refreshed on global layout e.g. IME open/close) + Compose insets, takes max, and centers the card
 * strictly inside the remaining SAFE height (above status bar and above max(navigation bar, IME)).
 */
@Composable
fun SafeDialogFrame(
    fixedHeightFraction: Float? = null,
    maxHeightFraction: Float = 0.92f,
    widthFraction: Float = 0.94f,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(24.dp),
    color: androidx.compose.ui.graphics.Color = LocalFitPalette.current.surface,
    content: @Composable () -> Unit
) {
    val view = androidx.compose.ui.platform.LocalView.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    var layoutTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    androidx.compose.runtime.DisposableEffect(view) {
        val vto = view.viewTreeObserver
        val listener = android.view.ViewTreeObserver.OnGlobalLayoutListener { layoutTick++ }
        vto.addOnGlobalLayoutListener(listener)
        onDispose { runCatching { vto.removeOnGlobalLayoutListener(listener) } }
    }
    val rootInsets = remember(layoutTick, view) {
        val wm = view.context.getSystemService(android.content.Context.WINDOW_SERVICE) as? android.view.WindowManager
        if (android.os.Build.VERSION.SDK_INT >= 30 && wm != null) {
            val wi = wm.currentWindowMetrics.windowInsets
            val sys = wi.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
            val ime = wi.getInsets(android.view.WindowInsets.Type.ime()).bottom
            Triple(sys.top, sys.bottom, ime) // raw UN-consumed window insets: top=statusBar, bottom=navBar, ime=full keyboard incl. nav bar
        } else {
            val wi = view.rootWindowInsets
            if (wi == null) Triple(0, 0, 0) else {
                @Suppress("DEPRECATION")
                Triple(wi.systemWindowInsetTop, wi.systemWindowInsetBottom, 0)
            }
        }
    }
    val topClearDp = with(density) {
        (maxOf(rootInsets.first, androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(density))).toDp()
    } + 6.dp
    val bottomClearDp = with(density) {
        maxOf(
            rootInsets.second,
            rootInsets.third,
            androidx.compose.foundation.layout.WindowInsets.navigationBars.getBottom(density),
            androidx.compose.foundation.layout.WindowInsets.ime.getBottom(density)
        ).toDp()
    } + 8.dp

    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = Modifier.fillMaxSize().padding(top = topClearDp, bottom = bottomClearDp),
        contentAlignment = Alignment.Center
    ) {
        val sMod = Modifier.fillMaxWidth(widthFraction).then(
            if (fixedHeightFraction != null) Modifier.fillMaxHeight(fixedHeightFraction.coerceIn(0.3f, 1f))
            else Modifier.heightIn(max = maxHeight * maxHeightFraction.coerceIn(0.35f, 1f))
        )
        Surface(modifier = sMod, shape = shape, color = color) {
            content()
        }
    }
}

@Composable
fun SafeFormDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmText: String = "保存",
    onConfirm: (() -> Unit)? = null,
    confirmEnabled: Boolean = true,
    dismissText: String = "取消",
    errorMessage: String? = null,
    /** Max height as a fraction of the SAFE area (excluding status bar, 3-button nav bar and IME). Card wraps content when shorter. */
    fillFraction: Float = 0.88f,
    scrollContent: Boolean = true,
    bottomBar: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalFitPalette.current
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SafeDialogFrame(
            fixedHeightFraction = null,
            maxHeightFraction = fillFraction,
            shape = RoundedCornerShape(24.dp),
            color = palette.surface
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(title, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface, modifier = Modifier.weight(1f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        IconButton(onClick = onDismiss, modifier = Modifier.size(42.dp)) { Icon(Icons.Default.Close, contentDescription = "关闭弹窗", tint = palette.onSurfaceVariant, modifier = Modifier.size(22.dp)) }
                    }
                    HorizontalDivider(color = palette.outline.copy(alpha = 0.5f))
                    if (scrollContent) {
                        Column(
                            modifier = Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
                            content = content
                        )
                    } else {
                        Column(
                            modifier = Modifier.weight(1f, fill = false).fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                            content = content
                        )
                    }
                    if (!errorMessage.isNullOrBlank()) {
                        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                            Text(errorMessage, color = FitRed, fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    HorizontalDivider(color = palette.outline.copy(alpha = 0.5f))
                    if (bottomBar != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                            content = bottomBar
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
                        ) {
                            TonalButton(onClick = onDismiss, modifier = Modifier.weight(0.75f).height(46.dp)) { Text(dismissText, fontSize = 13.sp, maxLines = 1) }
                            if (onConfirm != null) {
                                PrimaryButton(
                                    onClick = onConfirm, enabled = confirmEnabled,
                                    modifier = Modifier.weight(1.35f).height(46.dp), shape = RoundedCornerShape(12.dp)
                                ) { Text(confirmText, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                            }
                        }
                    }
                }
            }
        }
    }

