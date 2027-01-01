package com.personal.fitlog.ui.common

import android.graphics.Bitmap
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.personal.fitlog.data.PhotoStorage
import com.personal.fitlog.share.ShareUtils
import com.personal.fitlog.ui.theme.*
import com.personal.fitlog.ui.common.SoftTextField
import com.personal.fitlog.ui.common.TonalButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Tactile spring press-scale effect (Keep / 训记 style micro-interaction). */
fun Modifier.bounceClick(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "bounceScale"
    )
    Modifier
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
}

@Composable
fun StoredPhoto(
    photoName: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    backgroundColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    shape: Shape = RoundedCornerShape(12.dp)
) {
    val context = LocalContext.current
    val bmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(initialValue = null, key1 = photoName) {
        value = withContext(Dispatchers.IO) {
            PhotoStorage.decodeBitmap(context, photoName)?.asImageBitmap()
        }
    }
    Surface(modifier = modifier, color = backgroundColor, shape = shape) {
        val b = bmp
        if (b != null) {
            Image(bitmap = b, contentDescription = "打卡照片", contentScale = contentScale, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
fun PhotoCollageGrid(photoNames: List<String>, modifier: Modifier = Modifier) {
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    if (photoNames.isEmpty()) return

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when {
            photoNames.size == 1 -> {
                StoredPhoto(
                    photoNames[0],
                    modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp).aspectRatio(1.35f).clip(RoundedCornerShape(14.dp)).clickable { viewerIndex = 0 }
                )
            }
            else -> {
                photoNames.take(6).chunked(3).forEachIndexed { rowIdx, rowPhotos ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowPhotos.forEachIndexed { colIdx, name ->
                            val idx = rowIdx * 3 + colIdx
                            StoredPhoto(
                                name,
                                modifier = Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(12.dp)).clickable { viewerIndex = idx }
                            )
                        }
                        repeat(3 - rowPhotos.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }

    viewerIndex?.let { startIdx ->
        PhotoViewerDialog(
            photoNames = photoNames,
            initialIndex = startIdx,
            onDismiss = { viewerIndex = null }
        )
    }
}

/** 全屏看图：支持双指缩放、双击放大/还原、放大后单指拖动、未放大时左右滑动翻页。 */
@Composable
fun PhotoViewerDialog(
    photoNames: List<String>,
    initialIndex: Int = 0,
    onDismiss: () -> Unit
) {
    if (photoNames.isEmpty()) return
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val startIdx = initialIndex.coerceIn(0, photoNames.lastIndex)
        val pagerState = rememberPagerState(initialPage = startIdx, pageCount = { photoNames.size })
        var zoomed by remember { mutableStateOf(false) }
        LaunchedEffect(pagerState.currentPage) { zoomed = false }

        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                userScrollEnabled = !zoomed
            ) { page ->
                ZoomableStoredPhoto(
                    photoName = photoNames[page],
                    onZoomedChange = { z -> if (pagerState.currentPage == page) zoomed = z }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter).systemBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${pagerState.currentPage + 1} / ${photoNames.size}",
                    color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x88000000)).padding(horizontal = 10.dp, vertical = 5.dp)
                )
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier.size(44.dp).clip(CircleShape).background(Color(0x88000000)).clickable { onDismiss() },
                    contentAlignment = Alignment.Center
                ) { Text("✕", color = Color.White, fontSize = 18.sp) }
            }
            Text(
                "双指缩放 · 双击放大/还原 · 左右滑动切换",
                color = Color.White.copy(alpha = 0.88f), fontSize = 11.5.sp,
                // 部分机型（尤其三键导航）弹窗内 navigationBars inset 可能为 0，这里同时保留固定底部安全距离
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 64.dp)
                    .clip(RoundedCornerShape(50)).background(Color(0x88000000)).padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun ZoomableStoredPhoto(photoName: String, onZoomedChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    var scale by remember(photoName) { mutableStateOf(1f) }
    var offset by remember(photoName) { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var aspect by remember(photoName) { mutableStateOf<Float?>(null) }
    val isZoomed = scale > 1.01f
    LaunchedEffect(isZoomed) { onZoomedChange(isZoomed) }
    LaunchedEffect(photoName) {
        aspect = withContext(Dispatchers.IO) { PhotoStorage.photoAspectRatio(context, photoName) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { boxSize = it }
            .pointerInput(photoName) {
                // 单一手势状态机同时处理：双指缩放、放大后拖动、双击放大/还原；未放大时单指事件不消费，交给 HorizontalPager 翻页
                val touchSlop = viewConfiguration.touchSlop
                val doubleTapSlop = 64.dp.toPx()
                var lastTapUpTime = 0L
                var lastTapPos = Offset.Zero
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downTime = down.uptimeMillis
                    val downPos = down.position
                    var maxMove = 0f
                    var multiTouch = false
                    var dragged = false
                    var endTime = downTime
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (event.changes.size > 1 || pressed.size > 1) multiTouch = true
                        val primary = event.changes.firstOrNull { it.id == down.id }
                        if (primary != null && !multiTouch) {
                            val d = (primary.position - downPos).getDistance()
                            if (d > maxMove) maxMove = d
                        }
                        if (multiTouch) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = false)
                            if ((zoomChange != 1f || panChange != Offset.Zero) && centroid != Offset.Unspecified) {
                                val oldScale = scale
                                val newScale = (oldScale * zoomChange).coerceIn(1f, 5f)
                                val focus = Offset(centroid.x - boxSize.width / 2f, centroid.y - boxSize.height / 2f)
                                val ratio = newScale / oldScale
                                val raw = if (newScale <= 1.01f) Offset.Zero else (focus + panChange) + (offset - focus) * ratio
                                scale = newScale
                                offset = clampPhotoOffset(raw, newScale, boxSize, aspect ?: 1f)
                            }
                            event.changes.forEach { if (it.pressed) it.consume() }
                            dragged = true
                        } else if (scale > 1.01f) {
                            val c = event.changes.firstOrNull { it.pressed }
                            if (c != null) {
                                val delta = c.position - c.previousPosition
                                if (delta != Offset.Zero) {
                                    offset = clampPhotoOffset(offset + delta, scale, boxSize, aspect ?: 1f)
                                    c.consume()
                                    dragged = true
                                }
                            }
                        }
                        endTime = event.changes.maxOfOrNull { it.uptimeMillis } ?: endTime
                        if (event.changes.none { it.pressed }) break
                    }
                    val isTap = !multiTouch && !dragged && maxMove <= touchSlop && (endTime - downTime) <= 350L
                    if (isTap) {
                        val isDoubleTap = lastTapUpTime > 0L && downTime - lastTapUpTime <= 320L &&
                            (downPos - lastTapPos).getDistance() <= doubleTapSlop
                        if (isDoubleTap) {
                            lastTapUpTime = 0L
                            if (scale > 1.01f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                val newScale = 2.5f
                                val focus = Offset(downPos.x - boxSize.width / 2f, downPos.y - boxSize.height / 2f)
                                scale = newScale
                                offset = clampPhotoOffset(focus * (1f - newScale), newScale, boxSize, aspect ?: 1f)
                            }
                        } else {
                            lastTapUpTime = endTime
                            lastTapPos = downPos
                        }
                    } else {
                        lastTapUpTime = 0L
                    }
                }
            }
    ) {
        StoredPhoto(
            photoName = photoName,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
            contentScale = ContentScale.Fit,
            backgroundColor = Color.Black,
            shape = RectangleShape
        )
    }
}

/** 按 ContentScale.Fit 的 1x 实际显示尺寸计算放大后的可平移范围，保证图片边缘不会被拖进屏幕露出黑边。 */
private fun clampPhotoOffset(raw: Offset, scale: Float, size: IntSize, aspect: Float): Offset {
    if (scale <= 1.01f || size.width == 0 || size.height == 0) return Offset.Zero
    val boxW = size.width.toFloat()
    val boxH = size.height.toFloat()
    val a = if (aspect.isFinite() && aspect > 0.05f) aspect else 1f
    val baseW: Float
    val baseH: Float
    if (a > boxW / boxH) {
        baseW = boxW
        baseH = boxW / a
    } else {
        baseH = boxH
        baseW = boxH * a
    }
    val maxX = ((baseW * scale - boxW) / 2f).coerceAtLeast(0f)
    val maxY = ((baseH * scale - boxH) / 2f).coerceAtLeast(0f)
    return Offset(raw.x.coerceIn(-maxX, maxX), raw.y.coerceIn(-maxY, maxY))
}

@Composable
fun PosterPreviewDialog(
    bitmap: Bitmap?,
    loading: Boolean,
    title: String = "打卡海报预览",
    shareTextContent: String = "",
    onDismiss: () -> Unit,
    toast: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var zoomed by remember { mutableStateOf(false) }
    var zoomScale by remember { mutableStateOf(1f) }
    var zoomOffset by remember { mutableStateOf(Offset.Zero) }
    val wechatInstalled = remember {
        runCatching {
            ShareUtils.isWeChatInstalled(context)
        }.getOrDefault(true)
    }

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        if (zoomed && bitmap != null) {
            // V2.11.0: full-screen pinch-zoom / pan poster preview
            Box(
                modifier = Modifier.fillMaxSize().background(Color.Black)
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val ns = (zoomScale * zoom).coerceIn(1f, 5f)
                            zoomScale = ns
                            zoomOffset = if (ns <= 1.01f) Offset.Zero else Offset(zoomOffset.x + pan.x, zoomOffset.y + pan.y)
                        }
                    }
            ) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "全屏海报预览",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        scaleX = zoomScale
                        scaleY = zoomScale
                        translationX = zoomOffset.x
                        translationY = zoomOffset.y
                    }
                )
                IconButton(
                    onClick = { zoomed = false; zoomScale = 1f; zoomOffset = Offset.Zero },
                    modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(6.dp)
                ) { Text("✕", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
                Text(
                    "双指缩放 · 拖动查看 · 点右上角 ✕ 返回",
                    color = Color.White.copy(alpha = 0.9f), fontSize = 11.5.sp,
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 22.dp)
                        .clip(RoundedCornerShape(50)).background(Color(0x88000000)).padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        } else {
        SafeDialogFrame(
        fixedHeightFraction = null,
        maxHeightFraction = 0.88f,
        widthFraction = 0.94f,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                // Fixed header
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(title, fontSize = 15.5.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f), maxLines = 1)
                    IconButton(onClick = onDismiss, enabled = !saving) { Text("✕", fontSize = 17.sp) }
                }

                // Preview area hugs exact bitmap aspect ratio (zero bright letterbox bands, never overflows screen)
                Box(modifier = Modifier.fillMaxWidth().weight(1f, fill = false), contentAlignment = Alignment.Center) {
                    if (loading || bitmap == null) {
                        Box(modifier = Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    } else {
                        val ar = bitmap.width.toFloat() / bitmap.height.toFloat().coerceAtLeast(1f)
                        val imgMod = Modifier.fillMaxWidth().heightIn(max = 400.dp).aspectRatio(ar, matchHeightConstraintsFirst = true)
                        Box(modifier = imgMod.clip(RoundedCornerShape(14.dp)).clickable { zoomScale = 1f; zoomOffset = Offset.Zero; zoomed = true }) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "海报预览（点击放大）",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                            Text(
                                "点击放大 / 双指缩放",
                                color = Color.White.copy(alpha = 0.92f), fontSize = 10.5.sp,
                                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
                                    .clip(RoundedCornerShape(50)).background(Color(0x99000000)).padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                // Fixed bottom actions (never pushed off-screen)
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val bmpToSave = bitmap ?: return@Button
                        saving = true
                        scope.launch {
                            val uri = withContext(Dispatchers.IO) {
                                runCatching { ShareUtils.saveBitmapToGallery(context, bmpToSave, "FitLog-${System.currentTimeMillis()}") }.getOrNull()
                            }
                            if (uri != null) toast("已保存到相册 Pictures/FitLog") else toast("保存相册失败")
                            saving = false
                        }
                    },
                    enabled = !loading && !saving && bitmap != null,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LocalFitPalette.current.buttonBg, contentColor = LocalFitPalette.current.buttonText)
                ) { Text(if (saving) "正在保存..." else "💾 保存高清海报到相册", fontSize = 14.sp, fontWeight = FontWeight.Bold) }

                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (bitmap == null) return@Button
                            // WeChat ignores EXTRA_TEXT on image share -> copy caption to clipboard
                            if (shareTextContent.isNotBlank()) {
                                val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                cm.setPrimaryClip(android.content.ClipData.newPlainText("配文", shareTextContent))
                            }
                            runCatching { ShareUtils.shareImage(context, bitmap, shareTextContent, directWeChat = wechatInstalled) }
                                .onFailure { toast("分享调起失败：${it.message}") }
                            toast(if (wechatInstalled && shareTextContent.isNotBlank()) "配文已复制到剪贴板，发图后长按输入框粘贴即可" else "正在打开分享面板…")
                        },
                        enabled = !loading && !saving && bitmap != null,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF07C160), contentColor = Color.White),
                        modifier = Modifier.weight(1.3f).height(46.dp)
                    ) { Text(if (wechatInstalled) "💬 发微信" else "分享海报", fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                    TonalButton(
                        onClick = {
                            if (bitmap == null) return@TonalButton
                            runCatching { ShareUtils.shareImage(context, bitmap, shareTextContent, directWeChat = false) }
                                .onFailure { toast("分享调起失败：${it.message}") }
                        },
                        enabled = !loading && !saving && bitmap != null,
                        modifier = Modifier.weight(1f).height(46.dp)
                    ) { Text("更多分享", fontSize = 13.sp) }
                }
            }
    }
        }
    }
}

/** Before/After slider comparison composable for body progress photos. */
@Composable
fun BeforeAfterSlider(before: String, after: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val beforeBmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, before) {
        value = withContext(Dispatchers.IO) { PhotoStorage.decodeBitmap(context, before)?.asImageBitmap() }
    }
    val afterBmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, after) {
        value = withContext(Dispatchers.IO) { PhotoStorage.decodeBitmap(context, after)?.asImageBitmap() }
    }
    var fraction by remember { mutableStateOf(0.5f) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(0.8f)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures { offset -> fraction = (offset.x / size.width).coerceIn(0.05f, 0.95f) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, dragAmount ->
                    change.consume()
                    fraction = (fraction + dragAmount / size.width.toFloat()).coerceIn(0.05f, 0.95f)
                }
            }
    ) {
        val a = afterBmp
        if (a != null) Image(bitmap = a, contentDescription = "After", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())

        val b = beforeBmp
        if (b != null) {
            androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                val splitX = size.width * fraction
                clipRect(left = 0f, top = 0f, right = splitX, bottom = size.height) {
                    val srcRatio = b.width.toFloat() / b.height.toFloat()
                    val dstRatio = size.width / size.height
                    val srcH = if (srcRatio > dstRatio) b.height.toFloat() else b.width / dstRatio
                    val srcW = if (srcRatio > dstRatio) srcH * dstRatio else b.width.toFloat()
                    val srcX = (b.width - srcW) / 2f
                    val srcY = (b.height - srcH) / 2f
                    drawImage(
                        image = b,
                        srcOffset = androidx.compose.ui.unit.IntOffset(srcX.toInt(), srcY.toInt()),
                        srcSize = androidx.compose.ui.unit.IntSize(srcW.toInt(), srcH.toInt()),
                        dstOffset = androidx.compose.ui.unit.IntOffset.Zero,
                        dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())
                    )
                }
                drawLine(Color.White, androidx.compose.ui.geometry.Offset(splitX, 0f), androidx.compose.ui.geometry.Offset(splitX, size.height), strokeWidth = 5f)
                drawCircle(FitGreen, radius = 24f, center = androidx.compose.ui.geometry.Offset(splitX, size.height / 2))
            }
        }
        Text("Before 旧", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.TopStart).padding(10.dp).background(Color(0x88000000), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
        Text("After 新", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).background(Color(0x88000000), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
        Text("◀ 左右拖动滑块对比 ▶", color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp).background(Color(0x88000000), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp))
    }
}
