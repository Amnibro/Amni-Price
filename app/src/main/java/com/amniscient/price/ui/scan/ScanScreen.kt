package com.amniscient.price.ui.scan

import com.amniscient.price.R
import com.amniscient.price.scan.checkedShelf
import com.amniscient.price.tr
import android.Manifest
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amniscient.price.domain.Money
import com.amniscient.price.domain.PriceInsights
import com.amniscient.price.domain.Observation
import com.amniscient.price.ui.components.Eyebrow
import com.amniscient.price.ui.components.LocalSnackbar
import com.amniscient.price.ui.components.LocalUiPrefs
import com.amniscient.price.ui.components.Panel
import com.amniscient.price.ui.components.PriceText
import com.amniscient.price.ui.components.StorePicker
import com.amniscient.price.ui.components.Tag
import com.amniscient.price.ui.components.TrendBadge
import com.amniscient.price.ui.components.appViewModel
import com.amniscient.price.ui.theme.Amni
import com.amniscient.price.ui.theme.AmniText
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun ScanScreen(
    onShelfCaptured: () -> Unit,
    onReceiptCaptured: () -> Unit,
    onOpenProduct: (Long) -> Unit,
) {
    val vm = appViewModel { ScanViewModel(it.repository, it.settings, it.vision, it.scanSession, it.location) }
    val state by vm.state.collectAsStateWithLifecycle()
    val stores by vm.stores.collectAsStateWithLifecycle()
    val currentStoreId by vm.currentStoreId.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    val prefs = LocalUiPrefs.current
    val snackbar = LocalSnackbar.current

    DisposableEffect(vm) { onDispose { vm.clearLive() } }
    LaunchedEffect(Unit) {
        vm.consumeModeRequest()
        vm.detectNearbyStore()
    }

    var hasCamera by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasCamera = it }
    LaunchedEffect(Unit) { if (!hasCamera) permission.launch(Manifest.permission.CAMERA) }

    var selection by remember { mutableStateOf<Pair<Long,Uri>?>(null) }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.beginPhoto()?.let { id ->
            if (state.mode == ScanMode.SHELF) selection = id to uri
            else vm.processPhoto(id,{ engine,shelf -> engine.photo(uri,shelf) },onShelfCaptured,onReceiptCaptured)
        }
    }
    selection?.let { (id,uri) ->
        ShelfSelection(uri,{ selection = null; vm.clearLive() },{ selection = null; vm.photoFailed(id,it) }) { source,rect ->
            selection = null
            vm.processPhoto(id,{ engine,_ -> engine.checkedShelf(withContext(Dispatchers.Default) { selectedTag(source,rect) }) },onShelfCaptured,onReceiptCaptured)
        }
    }
    val imageCapture = remember {
        ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build()
    }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }

    // A light tick when something new is recognized, so you can keep your eyes on the shelf.
    LaunchedEffect(state.detectionTick) {
        if (state.detectionTick > 0 && prefs.haptics) {
            view.performHapticFeedback(
                if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.KEYBOARD_TAP,
            )
        }
    }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            vm.dismissMessage()
        }
    }
    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            delay(900)
            focusPoint = null
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        // Controls sit on graphite so the camera feed stays the hero.
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
            Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                StorePicker(
                    stores = stores,
                    selectedId = currentStoreId,
                    onSelect = vm::selectStore,
                    onAddStore = vm::addStore,
                    label = tr(R.string.s_shopping_at),
                    modifier = Modifier.weight(1f),
                )
                if (state.savedThisSession > 0) {
                    Spacer(Modifier.width(12.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${state.savedThisSession}", style = AmniText.price, color = Amni.palette.deal)
                        Eyebrow(tr(R.string.s_saved))
                    }
                }
            }
            state.suggestedStore?.let { s ->
                Row(
                    Modifier
                        .padding(start = 16.dp, end = 8.dp, top = 8.dp)
                        .fillMaxWidth()
                        .background(Amni.palette.brassDim, MaterialTheme.shapes.small)
                        .clickable(onClick = vm::acceptSuggestion)
                        .padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.NearMe, null, tint = Amni.palette.brass, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr(R.string.s_you_re_at_x_tap, s.displayName), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = vm::dismissSuggestion) { Icon(Icons.Default.Close, tr(R.string.s_dismiss), Modifier.size(18.dp)) }
                }
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(16.dp, 10.dp)) {
                ScanMode.entries.forEachIndexed { i, mode ->
                    SegmentedButton(
                        selected = state.mode == mode,
                        enabled = !state.processing,
                        onClick = { vm.setMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(i, ScanMode.entries.size, MaterialTheme.shapes.small),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = MaterialTheme.colorScheme.primary,
                            activeContentColor = MaterialTheme.colorScheme.onPrimary,
                            inactiveContainerColor = Color.Transparent,
                            activeBorderColor = MaterialTheme.colorScheme.primary,
                            inactiveBorderColor = MaterialTheme.colorScheme.outline,
                        ),
                        icon = {},
                    ) { Text(mode.label, style = AmniText.eyebrow) }
                }
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (hasCamera) {
                CameraPreview(
                    analyzer = vm.analyzer,
                    imageCapture = imageCapture,
                    onCamera = { camera = it },
                    onTapFocus = { x, y -> focusPoint = Offset(x, y) },
                    modifier = Modifier.fillMaxSize(),
                )
                ViewFinder(state.mode)
                focusPoint?.let { FocusRing(it) }
            } else {
                PermissionPrompt(onRequest = { permission.launch(Manifest.permission.CAMERA) })
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = state.mode == ScanMode.SHELF && hasCamera,
                enter = fadeIn(), exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
            ) {
                LiveResultCard(
                    state = state,
                    canQuickSave = vm.canQuickSave(state, currentStoreId),
                    hasStore = currentStoreId != null,
                    onQuickSave = { vm.quickSave(state.live) },
                    onEdit = { vm.editLive(state.live,onShelfCaptured) },
                    onClear = vm::clearLive,
                    onOpenProduct = onOpenProduct,
                )
            }
            if (state.mode != ScanMode.SHELF && hasCamera) {
                Text(
                    if (state.mode == ScanMode.MENU) tr(R.string.s_fit_the_menu_or_pick) else tr(R.string.s_lay_the_receipt_flat_and),
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(20.dp)
                        .background(Color.Black.copy(alpha = 0.55f), MaterialTheme.shapes.small)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }

            if (state.processing) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Amni.palette.brass, strokeWidth = 2.dp)
                        Spacer(Modifier.height(12.dp))
                        Eyebrow(tr(when (state.mode) { ScanMode.SHELF -> R.string.s_scanning; ScanMode.MENU -> R.string.s_reading_menu; ScanMode.RECEIPT -> R.string.s_reading_receipt }), color = Color.White)
                    }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 32.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val sideColors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Amni.palette.panel2)
            FilledTonalIconButton(
                onClick = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                enabled = !state.processing,
                colors = sideColors,
            ) { Icon(Icons.Default.PhotoLibrary, tr(R.string.s_pick_photo_or_screenshot)) }

            ShutterButton(enabled = hasCamera && camera != null && !state.processing) {
                takePhoto(context,imageCapture,vm,onShelfCaptured,onReceiptCaptured)
            }
            FilledTonalIconButton(
                onClick = {
                    torchOn = !torchOn
                    camera?.cameraControl?.enableTorch(torchOn)
                },
                enabled = camera?.cameraInfo?.hasFlashUnit() == true,
                colors = sideColors,
            ) { Icon(if (torchOn) Icons.Default.FlashOn else Icons.Default.FlashOff, tr(R.string.s_flashlight)) }
        }
    }
}

private fun loadShelf(context: Context, uri: Uri): Bitmap {
    val resolver = context.contentResolver
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,opts) }
    require(opts.outWidth > 0 && opts.outHeight > 0)
    while (opts.outWidth.toLong() * opts.outHeight / opts.inSampleSize.coerceAtLeast(1) / opts.inSampleSize.coerceAtLeast(1) > 14_000_000L) opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1) * 2
    opts.inJustDecodeBounds = false
    val rotation = runCatching { resolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION,1) } }.getOrNull()
    val degrees = when (rotation) { ExifInterface.ORIENTATION_ROTATE_90 -> 90f; ExifInterface.ORIENTATION_ROTATE_180 -> 180f; ExifInterface.ORIENTATION_ROTATE_270 -> 270f; else -> 0f }
    val image = requireNotNull(resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,opts) })
    return if (degrees == 0f) image else Bitmap.createBitmap(image,0,0,image.width,image.height,Matrix().apply { postRotate(degrees) },true)
}
internal fun selectedTag(image: Bitmap, area: Rect?): Bitmap {
    val box = area ?: Rect(0f,0f,1f,1f)
    val x = (image.width*box.left).roundToInt().coerceIn(0,image.width-1)
    val y = (image.height*box.top).roundToInt().coerceIn(0,image.height-1)
    val w = ((image.width*box.right).roundToInt()-x).coerceIn(1,image.width-x)
    val h = ((image.height*box.bottom).roundToInt()-y).coerceIn(1,image.height-y)
    val scale = (1450f / maxOf(w,h)).coerceAtMost(4f)
    return Bitmap.createBitmap(image,x,y,w,h,Matrix().apply { postScale(scale,scale) },true)
}
@Composable
private fun ShelfSelection(uri: Uri, cancel: () -> Unit, failed: (Exception) -> Unit, scan: (Bitmap,Rect?) -> Unit) {
    val context = LocalContext.current
    var image by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var area by remember(uri) { mutableStateOf<Rect?>(null) }
    LaunchedEffect(uri) {
        try { image = withContext(Dispatchers.IO) { loadShelf(context,uri) } }
        catch (e: CancellationException) { throw e } catch (e: Exception) { failed(e) }
    }
    Dialog(onDismissRequest = cancel,properties = DialogProperties(usePlatformDefaultWidth = false,decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).systemBarsPadding().padding(14.dp),verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
                OutlinedButton(onClick = cancel) { Text(tr(R.string.s_cancel)) }
                if (area != null) IconButton(onClick = { area = null }) { Icon(Icons.Default.Close,tr(R.string.s_clear),tint = MaterialTheme.colorScheme.onSurface) }
                Button(onClick = { image?.let { scan(it,area) } },enabled = image != null && area?.let { it.width > 0.025f && it.height > 0.025f } != false) { Text(tr(R.string.s_scan_tag)) }
            }
            Text(tr(R.string.s_one_tag),color = MaterialTheme.colorScheme.onSurface,style = MaterialTheme.typography.bodyLarge)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().background(Color.Black),contentAlignment = Alignment.Center) {
                val bitmap = image
                if (bitmap == null) CircularProgressIndicator() else {
                    val ratio = bitmap.width.toFloat()/bitmap.height
                    Box(Modifier.width(minOf(maxWidth,maxHeight*ratio)).aspectRatio(ratio).pointerInput(bitmap) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val start = down.position
                            if (!drag(down.id) { change ->
                                change.consume()
                                val end = change.position
                                val left = (minOf(start.x,end.x)/size.width).coerceIn(0f,1f)
                                val top = (minOf(start.y,end.y)/size.height).coerceIn(0f,1f)
                                area = Rect(left,top,(maxOf(start.x,end.x)/size.width).coerceIn(0f,1f),(maxOf(start.y,end.y)/size.height).coerceIn(0f,1f))
                            }) area = null
                        }
                    }) {
                        Image(bitmap.asImageBitmap(),tr(R.string.s_shelf_tag),Modifier.fillMaxSize(),contentScale = ContentScale.FillBounds)
                        val highlight = MaterialTheme.colorScheme.primaryContainer
                        area?.let { rect -> Canvas(Modifier.fillMaxSize()) {
                            val box = Rect(rect.left*size.width,rect.top*size.height,rect.right*size.width,rect.bottom*size.height)
                            drawRect(Color.Black,box.topLeft,box.size,style = Stroke(5.dp.toPx()))
                            drawRect(highlight,box.topLeft,box.size,style = Stroke(3.dp.toPx()))
                        } }
                    }
                }
            }
        }
    }
}
private fun takePhoto(context: Context, imageCapture: ImageCapture, vm: ScanViewModel, onShelf: () -> Unit, onReceipt: () -> Unit) {
    val id = vm.beginPhoto() ?: return
    try {
        imageCapture.takePicture(ContextCompat.getMainExecutor(context),object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) = vm.processPhoto(id,{ engine,shelf -> engine.photo(image,shelf) },onShelf,onReceipt) { image.close() }
            override fun onError(exception: ImageCaptureException) = vm.photoFailed(id,exception)
        })
    } catch (e: Exception) { vm.photoFailed(id,e) }
}
@Composable
private fun ShutterButton(enabled: Boolean, onClick: () -> Unit) {
    val ring = if (enabled) Amni.palette.brass else MaterialTheme.colorScheme.outline
    Box(
        Modifier
            .size(72.dp)
            .border(2.dp, ring, CircleShape)
            .padding(6.dp)
            .clip(CircleShape)
            .background(if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline)
            .clickable(enabled = enabled, onClick = onClick),
    )
}

/** Brass corner brackets: the shelf frame is wide and short, the receipt frame tall. */
@Composable
private fun ViewFinder(mode: ScanMode) {
    val brass = Amni.palette.brass
    val heightFraction by animateFloatAsState(if (mode == ScanMode.SHELF) 0.34f else 0.86f, tween(300), label = tr(R.string.s_frame))
    Box(Modifier.fillMaxSize(), contentAlignment = if (mode == ScanMode.SHELF) Alignment.Center else Alignment.TopCenter) {
        Canvas(
            Modifier
                .fillMaxWidth(if (mode == ScanMode.SHELF) 0.84f else 0.88f)
                .fillMaxHeight(heightFraction)
                .padding(top = if (mode == ScanMode.SHELF) 0.dp else 16.dp),
        ) {
            val len = 28.dp.toPx()
            val stroke = 3.dp.toPx()
            val w = size.width
            val h = size.height
            fun corner(x: Float, y: Float, dx: Float, dy: Float) {
                drawLine(brass, Offset(x, y), Offset(x + dx * len, y), stroke, StrokeCap.Square)
                drawLine(brass, Offset(x, y), Offset(x, y + dy * len), stroke, StrokeCap.Square)
            }
            corner(0f, 0f, 1f, 1f)
            corner(w, 0f, -1f, 1f)
            corner(0f, h, 1f, -1f)
            corner(w, h, -1f, -1f)
        }
    }
}

@Composable
private fun FocusRing(at: Offset) {
    val density = LocalDensity.current
    val sizePx = with(density) { 56.dp.toPx() }
    Box(
        Modifier
            .offset { IntOffset((at.x - sizePx / 2).roundToInt(), (at.y - sizePx / 2).roundToInt()) }
            .size(56.dp)
            .border(1.5.dp, Color.White, CircleShape),
    )
}

@Composable
private fun PermissionPrompt(onRequest: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Eyebrow(tr(R.string.s_camera), color = Amni.palette.brass)
        Spacer(Modifier.height(8.dp))
        Text(
            tr(R.string.s_point_and_the_price_is),
            color = Color.White, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            tr(R.string.s_images_are_processed_on_your),
            color = Color.White.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onRequest, shape = MaterialTheme.shapes.small) { Text(tr(R.string.s_allow_camera)) }
    }
}

@Composable
private fun LiveResultCard(
    state: ScanUiState,
    canQuickSave: Boolean,
    hasStore: Boolean,
    onQuickSave: () -> Unit,
    onEdit: () -> Unit,
    onClear: () -> Unit,
    onOpenProduct: (Long) -> Unit,
) {
    val live = state.live
    val empty = live.priceCents == null && live.productName.isBlank() && live.barcode.isBlank()
    Panel {
        if (empty) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.5.dp, color = Amni.palette.brass)
                Spacer(Modifier.width(12.dp))
                Text(
                    if (hasStore) tr(R.string.s_point_at_a_price_tag) else tr(R.string.s_pick_the_store_you_re),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            return@Panel
        }
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        live.productName.ifBlank { tr(R.string.s_unknown_product) },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (live.barcode.isNotBlank()) {
                            Icon(Icons.Default.QrCode, null, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(live.barcode, style = AmniText.priceSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (live.sizeText.isNotBlank()) Tag(live.sizeText)
                        if (live.onSale) Tag(tr(R.string.s_sale), color = Amni.palette.brass)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    PriceText(live.priceCents, style = AmniText.priceLarge)
                    val price = live.priceCents
                    val last = state.lastHere
                    if (price != null && last != null) {
                        PriceInsights.changeAgainst(
                            Observation(last.productId, last.storeId, last.priceCents, last.observedAt), price,
                        )?.let { TrendBadge(it) }
                    }
                }
                IconButton(onClick = onClear) { Icon(Icons.Default.Close, tr(R.string.s_clear), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }

            state.known?.let { known ->
                val cheapest = known.cheapestCents
                if (cheapest != null) {
                    val better = live.priceCents != null && cheapest < live.priceCents
                    Row(
                        Modifier
                            .padding(top = 8.dp, end = 8.dp)
                            .fillMaxWidth()
                            .clickable { onOpenProduct(known.product.id) }
                            .background(if (better) Amni.palette.brassDim else Color.Transparent, MaterialTheme.shapes.small)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Eyebrow(if (better) tr(R.string.s_cheaper_at) else tr(R.string.s_best_known), Modifier.weight(1f))
                        Text("${known.cheapestStore} ", style = MaterialTheme.typography.bodySmall)
                        PriceText(cheapest, style = AmniText.priceSmall, color = if (better) Amni.palette.brass else Amni.palette.deal)
                    }
                }
            }

            Row(Modifier.padding(top = 10.dp, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onEdit, shape = MaterialTheme.shapes.small, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Edit, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr(R.string.s_review))
                }
                Button(onClick = onQuickSave, enabled = canQuickSave, shape = MaterialTheme.shapes.small, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Check, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr(R.string.s_save))
                }
            }
        }
    }
}
