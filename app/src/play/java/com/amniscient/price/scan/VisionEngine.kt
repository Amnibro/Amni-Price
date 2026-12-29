package com.amniscient.price.scan
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageProxy
import com.amniscient.price.domain.OcrLine
import com.amniscient.price.domain.TagFocus
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
class VisionEngine(private val context: Context) {
    private val textRecognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val barcodeScanner by lazy { BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E, Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_CODE_128).build()) }
    suspend fun analyze(proxy: ImageProxy, withBarcode: Boolean = true): VisionResult = analyze(proxy.input(), withBarcode)
    suspend fun photo(proxy: ImageProxy, shelf: Boolean): VisionResult = analyze(withContext(Dispatchers.Default) { InputImage.fromBitmap(proxy.toBitmap(), proxy.imageInfo.rotationDegrees) }, shelf)
    suspend fun shelfPhoto(bitmap: android.graphics.Bitmap): VisionResult = analyze(InputImage.fromBitmap(bitmap,0),true)
    suspend fun photo(uri: Uri, shelf: Boolean): VisionResult = analyze(withContext(Dispatchers.IO) { InputImage.fromFilePath(context, uri) }, shelf)
    private suspend fun analyze(image: InputImage, withBarcode: Boolean): VisionResult = coroutineScope {
        val text = async { textRecognizer.process(image).await() }
        val codes = if (withBarcode) async<List<Barcode>> { try { barcodeScanner.process(image).await() } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() } } else null
        val (w, h) = if (image.rotationDegrees % 180 == 0) image.width to image.height else image.height to image.width
        VisionResult(text.await().toLines(), codes?.await()?.mapNotNull { b -> b.rawValue?.takeIf(String::isNotBlank)?.let { v -> TagFocus.Code(v, b.boundingBox?.exactCenterX() ?: w / 2f, b.boundingBox?.exactCenterY() ?: h / 2f) } } ?: emptyList(), w, h)
    }
    @OptIn(ExperimentalGetImage::class)
    private fun ImageProxy.input(): InputImage = InputImage.fromMediaImage(requireNotNull(image), imageInfo.rotationDegrees)
    private fun Text.toLines(): List<OcrLine> = textBlocks.flatMap { b -> b.lines.map { l -> l.boundingBox.let { OcrLine(l.text, it?.left ?: 0, it?.top ?: 0, it?.right ?: 0, it?.bottom ?: 0) } } }
}
