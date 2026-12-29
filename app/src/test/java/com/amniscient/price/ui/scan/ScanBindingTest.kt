package com.amniscient.price.ui.scan
import android.os.Looper
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.amniscient.price.AmniPriceApp
import com.amniscient.price.domain.OcrLine
import com.amniscient.price.domain.TagFocus
import com.amniscient.price.domain.PriceParser
import com.amniscient.price.scan.consistentPrice
import com.amniscient.price.scan.ScanSession
import com.amniscient.price.scan.ShelfDraft
import com.amniscient.price.scan.VisionResult
import com.amniscient.price.ui.review.ShelfReviewViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
@RunWith(AndroidJUnit4::class)
@Config(application = AmniPriceApp::class)
class ScanBindingTest {
    private val session = ScanSession()
    private val app get() = ApplicationProvider.getApplicationContext<AmniPriceApp>().container
    private val vm by lazy { ScanViewModel(app.repository,app.settings,app.vision,session,app.location) }
    private val first = VisionResult(listOf(OcrLine("Green Tea"),OcrLine("Sale $4.49"),OcrLine("8 oz")))
    @Test fun newCodeCannotInheritAnyFields() = runBlocking {
        vm.onFrame(first)
        assertEquals(449L,vm.state.value.live.priceCents)
        vm.onFrame(VisionResult(emptyList(),listOf(TagFocus.Code("041190000005",0f,0f))))
        assertEquals(ShelfDraft(barcode = "041190000005"),vm.state.value.live)
        vm.onFrame(VisionResult(listOf(OcrLine("$2.59")),listOf(TagFocus.Code("041190000012",0f,0f))))
        assertEquals(ShelfDraft(barcode = "041190000012",priceCents = 259L),vm.state.value.live)
        vm.setMode(ScanMode.RECEIPT)
        vm.onFrame(first)
        assertEquals(ShelfDraft(),vm.state.value.live)
    }
    @Test fun outdatedCaptureIsReleasedWithoutReadingOrNavigating() {
        val id = requireNotNull(vm.beginPhoto())
        assertNull(vm.beginPhoto())
        vm.setMode(ScanMode.MENU)
        var releases = 0
        vm.processPhoto(id,{ _,_ -> error("stale") },{ error("shelf") },{ error("receipt") }) { releases++ }
        assertEquals(1,releases)
        assertNull(session.pendingShelf)
        assertFalse(vm.state.value.processing)
        assertNull(vm.state.value.message)
    }
    private fun capture(still: VisionResult) {
        runBlocking { vm.onFrame(first) }
        var closed = false
        vm.processPhoto(requireNotNull(vm.beginPhoto()),{ _,shelf -> assertTrue(shelf); still },{},{ error("wrong mode") }) { closed = true }
        repeat(700) {
            shadowOf(Looper.getMainLooper()).idle()
            if (closed) return
            Thread.sleep(5)
        }
        error("image was not released")
    }
    @Test fun reviewReceivesStillAndKeepsPriceEditable() {
        capture(VisionResult(listOf(OcrLine("Strawberry Yogurt"),OcrLine("2 for $5.00"))))
        val form = ShelfReviewViewModel(app.repository,app.settings,session,app.location)
        assertTrue(form.fromScan)
        assertEquals("Strawberry Yogurt",form.name)
        assertEquals(250L,form.priceCents)
        assertTrue(form.size.isEmpty())
        assertFalse(form.onSale)
        form.price = "2.15"
        assertEquals(215L,form.priceCents)
        assertNull(session.pendingShelf)
        assertEquals(ShelfDraft(),vm.state.value.live)
    }
    @Test fun missingCheckDigitIsOnlyASuggestion() {
        capture(VisionResult(listOf(OcrLine("TALENTI RASP SORBETO"),OcrLine("$10.98"),OcrLine("$5.49"),OcrLine("$5.49"),OcrLine("5760814 1-86852-00082"))))
        val form = ShelfReviewViewModel(app.repository,app.settings,session,app.location)
        assertEquals("186852000822",form.barcode)
        assertEquals(549L,form.priceCents)
        assertTrue(form.printedCode)
        form.barcode = ""
        assertFalse(form.printedCode)
    }
    @Test fun ocrCanJoinStoreNumberAndPrintedCode() {
        capture(VisionResult(listOf(OcrLine("57608141-86852-00082"),OcrLine("$5.49"))))
        assertEquals("186852000822",session.pendingShelf?.barcode)
        assertTrue(session.pendingShelf?.printedCode == true)
    }
    @Test fun shelfBannerDoesNotReplaceLabelDetails() {
        capture(VisionResult(listOf(OcrLine("$5.49",10,8,80,35),OcrLine("TALENTI RASP SORBETO",10,40,180,54),OcrLine("5760814 1-86852-00082",10,55,180,70),OcrLine("11 L",10,74,70,105),OcrLine("Real",10,120,90,150),OcrLine("Savings",100,120,185,150))))
        assertEquals("TALENTI RASP SORBETO",session.pendingShelf?.productName)
        assertTrue(session.pendingShelf?.sizeText.isNullOrEmpty())
        assertEquals(false,session.pendingShelf?.onSale)
    }
    @Test fun conflictingPriceReadsLeaveTheAmountBlank() {
        val low = PriceParser.parseText("$5.49")
        val bad = PriceParser.parseText("55.49")
        val other = PriceParser.parseText("95.49")
        assertNull(consistentPrice(listOf(low,bad,other)))
        assertNull(consistentPrice(listOf(bad,bad,other)))
        assertEquals(549L,consistentPrice(listOf(bad,low,PriceParser.parseText("5.49"))))
        capture(VisionResult(listOf(OcrLine("1-86852-00082"),OcrLine("55.49")),checked = bad.copy(priceCents = null)))
        assertNull(session.pendingShelf?.priceCents)
        assertEquals("186852000822",session.pendingShelf?.barcode)
    }
    @Test fun mixedShelfCodesRequireASelection() {
        capture(VisionResult(listOf(OcrLine("1-86852-00082"),OcrLine("0-74570-44400"),OcrLine("$5.49"))))
        assertNull(session.pendingShelf)
        assertNotNull(vm.state.value.message)
    }
    @Test fun selectedRegionScalesFromNormalizedCoordinates() {
        val source = Bitmap.createBitmap(200,100,Bitmap.Config.ARGB_8888)
        val tag = selectedTag(source,Rect(0.25f,0.1f,0.75f,0.9f))
        assertEquals(400,tag.width)
        assertEquals(320,tag.height)
    }
    @Test fun unreadableStillNeverUsesThePreview() {
        capture(VisionResult(emptyList()))
        assertNull(session.pendingShelf)
        assertNotNull(vm.state.value.message)
        assertFalse(vm.state.value.processing)
        assertEquals(ShelfDraft(),vm.state.value.live)
    }
}
