package com.amniscient.price.domain

data class PriceCandidate(
    val cents: Long,
    val score: Float,
    val isUnitPrice: Boolean,
    val line: String,
)

/** What we could read off a shelf tag / price label. */
data class ShelfTagResult(
    val priceCents: Long?,
    val productName: String?,
    val sizeText: String?,
    val onSale: Boolean,
    val candidates: List<PriceCandidate> = emptyList(),
)

/**
 * Heuristics for shelf tags: the main price is usually the biggest text on the tag,
 * unit prices ("$0.21 / oz") are small and labelled, and the product name is the
 * largest mostly-alphabetic line.
 */
object PriceParser {
    private val opts = setOf(RegexOption.IGNORE_CASE)
    private val amount = """(\d{1,4}(?:[.,]\d{2})?)"""
    private val multiBuyFor = Regex("""(?<!\d)(\d{1,2})\s*for\s*\$?\s*$amount(?!\d)""", opts)
    private val multiBuySlash = Regex("""(?<!\d)(\d{1,2})\s*/\s*\$\s*$amount(?!\d)""", opts)
    private val decimal = Regex("""(?i)(?<![\d.,])\$?\s*(\d{1,4})\s?[.,]\s?(\d{2})(?!\d|\s*(?:%|(?:fl\.?\s*oz|g|kg|lbs?|oz|ounces?|pounds?|qt|gal|ml|l|ltr|count|ct|100\s*(?:g|ml))\b))""")
    private val dollarSpaceCents = Regex("""\$\s*(\d{1,3})\s+(\d{2})(?!\d)""")
    private val dollarWhole = Regex("""\$\s*(\d{1,4})(?![\d.,])""")
    private val bareSpaced = Regex("""^\s*(\d{1,2})\s+(\d{2})\s*$""")
    private val bareRun = Regex("""^\s*(\d{3,4})\s*$""")
    private val splitDollars = Regex("""^\s*\$?\s*(\d{1,2})\s*$""")
    private val splitCents = Regex("""^\s*(\d{2})\s*[¢c]?\s*$""", opts)
    private val nameNoise = Regex("""\b(limited edition|gluten free|real savings|per quart|per pound|now|save|sale|special|deal|price|everyday|rewards?|you pay|with card|limit|guiding stars?|each|ea|per|retail|aisle|shelf)\b""", opts)
    private val cents = Regex("""(?<![\d.])(\d{1,2})\s*[¢c](?![a-z])""", opts)
    private val unitPriceHint = Regex(
        """(?:\bper\s+|/\s*)(?:fl\.?\s*oz|g|kg|lbs?|oz|ounces?|pounds?|qt|gal|ml|l|ltr|count|ct|100\s*(?:g|ml))\b|\bunit\s*price\b|\b(?:was|reg|regular|save|savings|coupon|discount|msrp|retail\s+value|compare\s+at|list\s+price|deposit|cash\s+back|rebate|sku|plu|upc|item\s+number|previously|original\s+price|without\s+card)\b(?=[^\d]*\d)|\bitem\s*#|\d\s*(?:off|cash\s+back)\b""",
        opts,
    )
    private val saleHint = Regex("""\b(sale|save|savings|special|deal|clearance|rollback|bogo|promo|\d+%\s*off)\b""", opts)
    private val noiseHint = Regex("""\b(sku|upc|plu|item\s*#|reg(ular)?\s*price|was)\b""", opts)
    private val barcodeStripes = Regex("""^[IlL1|!iNMHVWUJ\[\]]{6,}$""")

    private val weights = requireNotNull(PriceParser::class.java.getResourceAsStream("/adam-shelf.tsv")).bufferedReader().useLines { rows ->
        rows.associate { it.substringBefore('\t') to it.substringAfter('\t').toInt() }
    }
    private val cue = Regex("\\b(?:" + weights.keys.sortedByDescending { it.length }.joinToString("|") { it.replace(" ", "\\s+") } + ")\\b", opts)
    private val spaces = Regex("\\s+")
    private val nextOffer = Regex("""(?i)\s+(?=(?:now|was|save|savings|sale|reg(?:ular)?|original|you pay|you save|member price|with card|unit price|our price|special|clearance|rollback)\b)""")
    private val misreadZero = Regex("""(?i)(?<=\d[.,])(?:o[0-9o]|[0-9]o)\b""")
    private val inlineAmount = Regex("""(?:\x24\s*|\b\d{1,2}\s*(?:for|/)\s*\x24?|\b\d{1,4}[.,]\d{2}\b|\b\d{1,2}¢)""", opts)
    private fun margin(text: String): Int = cue.find(text)?.let { weights[it.value.lowercase().replace(spaces," ")] } ?: 0
    private fun offers(text: String) = misreadZero.replace(text) { it.value.replace('o','0',true) }.split(nextOffer).filter(String::isNotBlank)
    internal fun hasPrice(text: String) = offers(text).any { !unitPriceHint.containsMatchIn(it) && margin(it) >= 0 && candidatesIn(it).any { (c, _) -> c in 1..999_999 } }
    fun parse(raw: List<OcrLine>): ShelfTagResult {
        if (raw.isEmpty()) return ShelfTagResult(null, null, null, false)
        val lines = joinSuperscript(raw).flatMap { line -> offers(line.text).map { line.copy(text = it) } }
        val maxHeight = lines.maxOf { it.height }.coerceAtLeast(1).toFloat()
        val candidates = lines.flatMap { line ->
            val relHeight = if (line.height > 0) line.height / maxHeight else 0.5f
            val weight = margin(line.text)
            val unit = unitPriceHint.containsMatchIn(line.text)
            val noise = noiseHint.containsMatchIn(line.text)
            if (weight < 0 && !unit) return@flatMap emptyList()
            candidatesIn(line.text).map { (c, bonus) ->
                PriceCandidate(
                    cents = c,
                    score = relHeight + bonus + weight.coerceAtLeast(0) / 100f - (if (unit) 1f else 0f) - (if (noise) 0.6f else 0f),
                    isUnitPrice = unit,
                    line = line.text,
                )
            }
        }.filter { it.cents in 1..999_999 }

        val offers = candidates.filterNot { it.isUnitPrice }
        val repeated = offers.groupingBy { it.cents }.eachCount().filterValues { it > 1 }.keys.singleOrNull()
        val eligible = if (repeated != null && offers.none { margin(it.line) > 0 }) offers.filter { it.cents == repeated } else offers
        val best = eligible.maxByOrNull { it.score }?.takeUnless { top -> eligible.any { it.cents != top.cents && it.score == top.score } }
        val anchor = best?.let { b -> lines.firstOrNull { it.text == b.line } }
        val nearby = anchor?.let { a -> lines.filter { a.height <= 0 || kotlin.math.abs(it.centerY - a.centerY) <= a.height * 3.5f } } ?: lines
        val inline = anchor?.let { a -> inlineAmount.find(a.text)?.let { a.copy(text = a.text.take(it.range.first).trim()) } }
        val name = guessName(nearby, best?.line) ?: inline?.let { guessName(listOf(it), null) }
        val size = lines.filterNot { unitPriceHint.containsMatchIn(it.text) }.firstNotNullOfOrNull { line -> UnitParser.parse(line.text)?.sourceText?.takeUnless { it.endsWith("ea",true) } }
        val onSale = lines.any { saleHint.containsMatchIn(it.text) }
        return ShelfTagResult(best?.cents, name, size, onSale, candidates.sortedByDescending { it.score })
    }

    fun parseText(text: String): ShelfTagResult =
        parse(text.lines().filter { it.isNotBlank() }.map { OcrLine(it) })

    /** Returns (cents, score bonus) for every price-looking token on a line. */
    internal fun candidatesIn(text: String): List<Pair<Long, Float>> {
        val out = mutableListOf<Pair<Long, Float>>()
        val consumed = mutableListOf<IntRange>()
        fun free(r: IntRange) = consumed.none { it.first <= r.last && r.first <= it.last }

        for (re in listOf(multiBuyFor, multiBuySlash)) {
            re.findAll(text).forEach { m ->
                val qty = m.groupValues[1].toInt()
                val total = Money.parse(m.groupValues[2])
                if (qty > 0 && total != null && free(m.range)) {
                    out += ((total + qty / 2) / qty) to 0.4f
                    consumed += m.range
                }
            }
        }
        decimal.findAll(text).forEach { m ->
            if (free(m.range)) {
                val c = m.groupValues[1].toLong() * 100 + m.groupValues[2].toLong()
                out += c to (if (m.value.contains('$')) 0.3f else 0.1f)
                consumed += m.range
            }
        }
        dollarSpaceCents.findAll(text).forEach { m ->
            if (free(m.range)) {
                out += (m.groupValues[1].toLong() * 100 + m.groupValues[2].toLong()) to 0.25f
                consumed += m.range
            }
        }
        dollarWhole.findAll(text).forEach { m ->
            if (free(m.range)) {
                out += (if (m.groupValues[1].length >= 3) m.groupValues[1].toLong() else m.groupValues[1].toLong() * 100) to 0.15f
                consumed += m.range
            }
        }
        bareSpaced.find(text)?.takeIf { free(it.range) }?.let { m -> out += (m.groupValues[1].toLong() * 100 + m.groupValues[2].toLong()) to 0.2f; consumed += m.range }
        bareRun.find(text)?.takeIf { free(it.range) }?.let { m -> out += m.groupValues[1].toLong() to -0.05f; consumed += m.range }
        cents.findAll(text).forEach { m ->
            if (free(m.range)) {
                out += m.groupValues[1].toLong() to 0.1f
                consumed += m.range
            }
        }
        return out
    }

    internal fun joinSuperscript(lines: List<OcrLine>): List<OcrLine> {
        val used = mutableSetOf<OcrLine>()
        val joined = lines.mapNotNull { a ->
            if (a in used) return@mapNotNull null
            val d = splitDollars.find(a.text)?.groupValues?.get(1) ?: return@mapNotNull a
            val b = lines.filter { it !== a && it !in used && a.height > 0 && it.height in 1 until (a.height * 0.8f).toInt().coerceAtLeast(2) && it.left >= a.right - a.height / 3 && it.left - a.right <= a.height && it.centerY in (a.top - a.height * 0.3f)..(a.centerY + a.height * 0.15f) }.firstNotNullOfOrNull { c -> splitCents.find(c.text)?.let { c to it.groupValues[1] } } ?: return@mapNotNull a
            used += b.first
            OcrLine("$$d.${b.second}", a.left, a.top, b.first.right, a.bottom)
        }
        return joined.filter { it !in used }
    }
    private fun guessName(lines: List<OcrLine>, priceLine: String?): String? {
        return lines
            .asSequence()
            .filter { it.text != priceLine }
            .filterNot { unitPriceHint.containsMatchIn(it.text) || noiseHint.containsMatchIn(it.text) || nameNoise.containsMatchIn(it.text) }
            .filterNot { saleHint.matches(it.text.trim()) || barcodeStripes.matches(it.text.trim()) || candidatesIn(it.text).isNotEmpty() }
            .map { it to it.text.count(Char::isLetter) }
            .filter { (line, letters) -> letters >= 3 && letters.toFloat() / line.text.length > 0.5f }
            .maxByOrNull { (line, letters) -> (line.height.coerceAtLeast(1)) * 10 + letters }
            ?.first?.text?.trim()
    }
}
