package com.amniscient.price.ui.scan

import com.amniscient.price.R
import com.amniscient.price.tr
import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.amniscient.price.data.LocationService
import kotlinx.coroutines.CancellationException
import com.amniscient.price.data.PriceEntity
import com.amniscient.price.data.PriceInput
import com.amniscient.price.data.PriceRepository
import com.amniscient.price.data.PriceSource
import com.amniscient.price.data.ProductSummary
import com.amniscient.price.data.SettingsStore
import com.amniscient.price.data.StoreEntity
import com.amniscient.price.domain.Money
import com.amniscient.price.domain.PriceParser
import com.amniscient.price.domain.TagFocus
import com.amniscient.price.domain.RegionalPrices
import com.amniscient.price.domain.ReceiptParser
import com.amniscient.price.domain.RowGrouper
import com.amniscient.price.scan.ScanSession
import com.amniscient.price.scan.ShelfDraft
import com.amniscient.price.scan.VisionEngine
import com.amniscient.price.scan.VisionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

enum class ScanMode(val label: String) { SHELF(tr(R.string.s_shelf_tag)), RECEIPT("RECEIPT"), MENU("MENU") }

data class ScanUiState(
    val mode: ScanMode = ScanMode.SHELF,
    val live: ShelfDraft = ShelfDraft(),
    val known: ProductSummary? = null,
    /** The last price of the recognized product at the current store, for "↑ 8% since last visit". */
    val lastHere: PriceEntity? = null,
    val processing: Boolean = false,
    val message: String? = null,
    val savedThisSession: Int = 0,
    /** Increments whenever something new is recognized; drives haptics. */
    val detectionTick: Int = 0,
    /** A saved store you appear to be standing in. */
    val suggestedStore: StoreEntity? = null,
)

class ScanViewModel(
    private val repository: PriceRepository,
    private val settings: SettingsStore,
    private val vision: VisionEngine,
    private val session: ScanSession,
    private val location: LocationService,
) : ViewModel() {

    private val _state = MutableStateFlow(ScanUiState())
    val state: StateFlow<ScanUiState> = _state.asStateFlow()

    val stores: StateFlow<List<StoreEntity>> =
        repository.allStores.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val currentStoreId: StateFlow<Long?> = settings.currentStoreId

    private val busy = AtomicBoolean(false)
    @Volatile private var lastFrameAt = 0L
    @Volatile private var generation = 0L
    val analyzer = ImageAnalysis.Analyzer { proxy ->
        val id = generation
        val now = SystemClock.elapsedRealtime()
        if (_state.value.mode != ScanMode.SHELF || _state.value.processing || now - lastFrameAt < FRAME_INTERVAL_MS || !busy.compareAndSet(false,true)) {
            proxy.close()
            return@Analyzer
        }
        lastFrameAt = now
        viewModelScope.launch {
            try {
                if (id == generation) onFrame(vision.analyze(proxy),id)
            } catch (e: CancellationException) { throw e } catch (_: Exception) {
                if (id == generation) clearLive()
            }
        }.invokeOnCompletion { proxy.close(); busy.set(false) }
    }
    /** Applies a pending "open in receipt mode" request from another screen. */
    fun consumeModeRequest() {
        if (session.requestReceiptMode) {
            session.requestReceiptMode = false
            setMode(ScanMode.RECEIPT)
        }
    }

    private suspend fun readShelf(result: VisionResult, photo: Boolean, id: Long): Pair<ShelfDraft,ProductSummary?>? {
        val (focus,tag) = withContext(Dispatchers.Default) { result.focused(photo).let { it to (result.checked ?: PriceParser.parse(it.lines)) } }
        if (id != generation) return null
        val printed = if (photo) TagFocus.printedCodes(result.lines) else emptyList()
        if (photo && (printed.size > 1 || result.codes.map { it.value }.distinct().size > 1)) return ShelfDraft() to null
        val suggested = focus.barcode.isNullOrBlank() && printed.size == 1
        val code = if (suggested) printed.single() else focus.barcode.orEmpty()
        val current = _state.value
        val same = !photo && code.isNotBlank() && code == current.live.barcode
        if (!photo && !same && current.live.barcode.isNotBlank()) _state.update { it.copy(live = ShelfDraft(),known = null,lastHere = null) }
        val known = if (code.isBlank() || suggested) null else if (same) current.known else repository.summaryForBarcode(code)
        if (id != generation) return null
        val product = known?.product
        val draft = ShelfDraft(product?.name ?: tag.productName.orEmpty(),code,tag.priceCents,product?.sizeText ?: tag.sizeText.orEmpty(),tag.onSale,photo,product?.id,suggested)
        return draft to known
    }
    internal suspend fun onFrame(result: VisionResult, id: Long = generation) {
        if (id != generation || _state.value.processing || _state.value.mode != ScanMode.SHELF) return
        val before = _state.value
        val store = currentStoreId.value
        val (live,known) = readShelf(result,false,id) ?: return
        val last = if (known == null || store == null) null else if (known == before.known) before.lastHere else repository.lastPriceAt(known.product.id,store)
        if (id != generation || store != currentStoreId.value) return
        val changed = (live.barcode.isNotBlank() && live.barcode != before.live.barcode) || (live.priceCents != null && live.priceCents != before.live.priceCents)
        _state.update { it.copy(live = live,known = known,lastHere = last,detectionTick = it.detectionTick + if (changed) 1 else 0) }
    }
    fun setMode(mode: ScanMode) {
        if (mode == _state.value.mode) return
        clearLive()
        _state.update { it.copy(mode = mode,message = null) }
    }
    fun clearLive() {
        generation++
        _state.update { it.copy(live = ShelfDraft(),known = null,lastHere = null,processing = false) }
    }
    fun selectStore(id: Long) {
        if (currentStoreId.value != id) clearLive()
        settings.setCurrentStore(id)
    }
    fun addStore(name: String, branch: String?, pinHere: Boolean) {
        viewModelScope.launch {
            val pin = if (pinHere) location.hereWithRegion() else null
            selectStore(repository.addStore(name, branch, pin?.first, pin?.second))
        }
    }

    /** If you're standing in a saved store other than the current one, suggest switching to it. */
    fun detectNearbyStore() {
        if (!location.hasPermission()) return
        viewModelScope.launch {
            val here = location.current() ?: return@launch
            val stores = repository.allStores.first()
            val near = RegionalPrices.nearest(here, stores, NEARBY_METERS) { it.position }
            _state.update { it.copy(suggestedStore = near?.takeIf { s -> s.id != currentStoreId.value }) }
        }
    }

    fun acceptSuggestion() {
        val s = _state.value.suggestedStore ?: return
        selectStore(s.id)
        _state.update { it.copy(suggestedStore = null) }
    }

    fun dismissSuggestion() = _state.update { it.copy(suggestedStore = null) }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    fun editLive(draft: ShelfDraft, onReady: () -> Unit) {
        if (_state.value.processing || _state.value.live != draft) return
        session.pendingShelf = draft.copy(fromScan = true)
        clearLive()
        onReady()
    }
    fun canQuickSave(state: ScanUiState, storeId: Long?): Boolean =
        state.mode == ScanMode.SHELF && !state.processing && state.live.priceCents != null && state.live.productName.isNotBlank() && storeId != null

    /** One-tap save straight from the camera when everything was detected. */
    fun quickSave(live: ShelfDraft) {
        if (_state.value.live != live || !canQuickSave(_state.value,currentStoreId.value)) return
        val storeId = currentStoreId.value ?: return
        val price = live.priceCents ?: return
        clearLive()
        viewModelScope.launch {
            if (repository.isRecentDuplicate(live.productName, live.barcode, storeId, price)) {
                _state.update { it.copy(message = tr(R.string.s_already_saved_x_at_this, live.productName)) }
                return@launch
            }
            repository.recordPrice(
                PriceInput(
                    productName = live.productName,
                    storeId = storeId,
                    priceCents = price,
                    barcode = live.barcode.ifBlank { null },
                    sizeText = live.sizeText.ifBlank { null },
                    onSale = live.onSale,
                    source = PriceSource.SHELF,
                    productId = live.productId,
                ),
            )
            _state.update {
                it.copy(
                    savedThisSession = it.savedThisSession + 1,
                    message = tr(R.string.s_saved_x_x, live.productName, Money.format(price)),
                )
            }
        }
    }

    fun beginPhoto(): Long? {
        if (_state.value.processing) return null
        clearLive()
        _state.update { it.copy(processing = true,message = null) }
        return generation
    }
    fun photoFailed(id: Long, error: Throwable) {
        if (generation != id) return
        clearLive()
        _state.update { it.copy(message = tr(R.string.s_couldn_t_read_that_image,error.message.orEmpty())) }
    }
    fun processPhoto(id: Long, read: suspend (VisionEngine,Boolean) -> VisionResult, onShelf: () -> Unit, onReceipt: () -> Unit, release: () -> Unit = {}) {
        if (id != generation || !_state.value.processing) { release(); return }
        val mode = _state.value.mode
        viewModelScope.launch {
            try {
                val result = read(vision,mode == ScanMode.SHELF)
                if (id != generation) return@launch
                if (mode == ScanMode.SHELF) {
                    val draft = readShelf(result,true,id)?.first ?: return@launch
                    if (draft.priceCents == null && draft.barcode.isBlank()) {
                        _state.update { it.copy(message = tr(R.string.s_no_prices_found_get_the)) }
                    } else {
                        session.pendingShelf = draft
                        onShelf()
                    }
                } else {
                    val rows = RowGrouper.group(result.lines)
                    val menu = mode == ScanMode.MENU
                    val receipt = if (menu) com.amniscient.price.domain.MenuParser.parse(rows) else ReceiptParser.parse(rows)
                    if (receipt.items.isEmpty()) _state.update { it.copy(message = tr(if (menu) R.string.s_no_prices_found_get_the else R.string.s_no_items_found_flatten_the)) }
                    else {
                        session.pendingReceipt = receipt
                        session.pendingIsMenu = menu
                        onReceipt()
                    }
                }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { photoFailed(id,e) }
            finally { if (id == generation) clearLive() }
        }.invokeOnCompletion { release() }
    }
    private companion object {
        const val FRAME_INTERVAL_MS = 350L
        const val NEARBY_METERS = 250.0
    }
}
