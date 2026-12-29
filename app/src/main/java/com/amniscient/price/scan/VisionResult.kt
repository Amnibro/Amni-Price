package com.amniscient.price.scan
import com.amniscient.price.domain.OcrLine
import com.amniscient.price.domain.TagFocus
data class VisionResult(val lines: List<OcrLine>, val codes: List<TagFocus.Code> = emptyList(), val width: Int = 0, val height: Int = 0) {
    fun focused(photo: Boolean = false) = if (photo && codes.size <= 1 && lines.count { com.amniscient.price.domain.PriceParser.hasPrice(it.text) } <= 1) TagFocus.Pick(lines, codes.singleOrNull()?.value) else TagFocus.pick(lines, codes, width, height)
}
