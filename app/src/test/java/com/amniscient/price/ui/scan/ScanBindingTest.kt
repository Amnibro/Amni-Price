package com.amniscient.price.ui.scan
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.amniscient.price.AmniPriceApp
import com.amniscient.price.domain.OcrLine
import com.amniscient.price.domain.TagFocus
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
    @Test fun unreadableStillNeverUsesThePreview() {
        capture(VisionResult(emptyList()))
        assertNull(session.pendingShelf)
        assertNotNull(vm.state.value.message)
        assertFalse(vm.state.value.processing)
        assertEquals(ShelfDraft(),vm.state.value.live)
    }
}
