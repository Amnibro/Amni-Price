package com.amniscient.price.scan
import android.graphics.Bitmap
import com.amniscient.price.domain.OcrLine
import com.amniscient.price.domain.PriceParser
import com.amniscient.price.domain.ShelfTagResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.amniscient.price.domain.TagFocus
data class VisionResult(val lines: List<OcrLine>, val codes: List<TagFocus.Code> = emptyList(), val width: Int = 0, val height: Int = 0, val checked: ShelfTagResult? = null) {
    fun focused(photo: Boolean = false): TagFocus.Pick {
        if (photo && codes.size <= 1) {
            if (TagFocus.printedCodes(lines).size == 1) return TagFocus.Pick(TagFocus.printedLabel(lines),codes.singleOrNull()?.value)
            if (lines.count { PriceParser.hasPrice(it.text) } <= 1) return TagFocus.Pick(lines,codes.singleOrNull()?.value)
        }
        return TagFocus.pick(lines,codes,width,height)
    }
}
internal fun consistentPrice(readings: List<ShelfTagResult>): Long? {
    val votes = readings.mapNotNull { it.priceCents }.groupingBy { it }.eachCount()
    val winner = votes.filterValues { it >= 2 }.keys.singleOrNull() ?: return null
    return winner.takeIf { readings.any { reading ->
        val matches = reading.candidates.filter { !it.isUnitPrice && it.cents == winner }
        matches.size > 1 || matches.any { '$' in it.line || '¢' in it.line }
    } }
}
internal suspend fun VisionEngine.checkedShelf(bitmap: Bitmap): VisionResult = withContext(Dispatchers.Default) {
    val original = shelfPhoto(bitmap)
    val code = TagFocus.printedCodes(original.lines).singleOrNull() ?: return@withContext original
    val label = original.focused(true).lines
    val first = PriceParser.parse(label)
    val readings = mutableListOf(first)
    val edge = label.maxOfOrNull { it.bottom } ?: bitmap.height
    val h = (edge + bitmap.width / 17).coerceIn(1,bitmap.height)
    val region = Bitmap.createBitmap(bitmap,0,0,bitmap.width,h)
    for (scale in listOf(0.83f,0.7f,1.13f)) {
        val scaled = Bitmap.createScaledBitmap(region,(region.width*scale).toInt().coerceAtLeast(1),(region.height*scale).toInt().coerceAtLeast(1),true)
        val retry = shelfPhoto(scaled)
        if (TagFocus.printedCodes(retry.lines).any { it != code } || retry.codes.map { it.value }.distinct().size > 1) return@withContext VisionResult(emptyList())
        readings += PriceParser.parse(TagFocus.printedLabel(retry.lines))
        if (readings.size == 2 && consistentPrice(readings) != null) break
    }
    original.copy(checked = first.copy(priceCents = consistentPrice(readings)))
}
