# Amni-Price

Scan a shelf tag or receipt to see what you paid for the same item at other stores. Amni-Price reads the price on your phone and adds it to your history.

## Get it

| Where | How |
| --- | --- |
| **GitHub Releases** | Download the signed APK from the [latest release](https://github.com/Amnibro/Amni-Price/releases/latest). |
| **Obtainium** | [Add to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/Amnibro/Amni-Price) or add `https://github.com/Amnibro/Amni-Price` by hand to get updates straight from GitHub releases. |
| **Google Play (closed beta)** | Testers join at [play.google.com/apps/testing/com.amniscient.price](https://play.google.com/apps/testing/com.amniscient.price). To join the tester list, email [amnibro7@gmail.com](mailto:amnibro7@gmail.com?subject=Amni-Price%20beta) with the subject "Amni-Price beta" and the Google account you use for Play. |
| **F-Droid** | Submitted to the main F-Droid repo ([merge request !51308](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/51308)). Until it's listed, the `-foss` APK on the [latest release](https://github.com/Amnibro/Amni-Price/releases/latest) is the identical build: it's [reproducible](https://f-droid.org/docs/Reproducible_Builds/), so F-Droid will ship the same developer-signed file and you won't need to reinstall. |

Two builds exist: `play` (Google ML Kit OCR) and `fdroid` (Tesseract + ZXing, no Google code, also the `-foss` APK).
The Play, GitHub and F-Droid builds are signed with different keys (Google re-signs Play installs), so stick
with one source or uninstall before switching.

<p>
  <img src="app/screenshots/02_home.png" width="23%" />
  <img src="app/screenshots/06_product_detail.png" width="23%" />
  <img src="app/screenshots/09_shopping_list.png" width="23%" />
  <img src="app/screenshots/13_map_product.png" width="23%" />
</p>

## Features

<details>
<summary>Scanning, store comparisons and price history</summary>

**Scan**
- **Live shelf-tag reading.** CameraX plus on-device OCR read price, name, size and barcode in real
  time. Multi-buys ("2 for $5") become per-item prices, unit-price lines are ignored, sale tags
  are flagged. Tap to focus, pinch to zoom, flashlight, and a haptic tick on each detection.
- **Review a shelf photo.** Center one tag and press the shutter, or pick a photo from the
  gallery. Drag a box around one tag in a wider photo and tap **Scan tag**. Check any UPC
  suggested from the printed digits against the package. The scanner prefills an editable price and uses
  [Adam Mini's shelf-tag scores](tools/shelf/README.md) to distinguish current offers from
  savings and former prices. A barcode by itself can identify a product without filling in an old price.
- **One-tap save.** Choose the store you're in once, then save each item with one tap. A
  duplicate guard skips re-saving the same price, and a counter tracks your in-store session.
- **Price change at a glance.** Rescan something and see "↑ 8%" vs. your last visit, plus the
  best known price elsewhere ("Cheaper at Aldi · $3.38").
- **Receipts.** Snap a receipt, or pick a photo. Every line is extracted, coupons are applied to
  the right item, "2 @ 1.99" quantities become unit prices, and the store and date are read
  from the receipt. Abbreviations like `GV WHL MLK` or `LG EGGS 12CT` are fuzzy-matched to
  products you've already logged.

**Understand**
- **Home overview.** The price gap you're tracking, the cheapest store, your personal
  inflation rate, the biggest recent price changes, and recent scans.
- **Cheapest-store ranking.** A price index across every product seen at 2+ stores
  ("Kroger +19% vs. cheapest").
- **Product pages.** A price history chart per store (drag to scrub), latest price by store with
  changes, unit prices that pick a sensible unit (per oz/lb/qt, or 100 g/kg/L), and a full
  observation log with undo.
- **Store pages.** Rank, index, visits, and every price there vs. the best elsewhere.
- **Auto categories.** Products are sorted into Produce, Dairy & eggs, Pantry and so on. Filter
  and sort the comparison by category, price gap, recency or name.

**Restaurants & delivery apps**
- **Menu scanning.** A third scan mode reads printed menus, menu boards and delivery-app screenshots (DoorDash,
  Uber Eats, Grubhub): item names and prices, ignoring calories and fees. Stores you scan menus at become restaurants.
- **Where you saw it.** Tag any price as in store, DoorDash, Uber Eats, Grubhub, Instacart, the store's app or online.
  The app compares each one with the in-store price, so you see markups like "Burrito Bowl: DoorDash $13.70, +25% vs
  $10.95 in store" on the product and an average markup per app on Home. Store comparisons and price alerts use
  in-store prices only.
- **Across a chain.** Items are matched by name, so the same menu item at two locations of a chain compares directly.

**Community prices**
- **Prices near you, worldwide.** Settings → Community prices downloads recent shelf and receipt prices that
  shoppers shared with the open [Open Prices](https://prices.openfoodfacts.org) database (Open Food Facts), for stores
  within 10–100 km. They fill in the map and comparisons; your own scans, recent purchases and personal inflation stay yours.
- **Small, private downloads.** A nightly job (`tools/openprices/`) splits the global Open Prices dump into 2° map tiles
  published on [amni-price-data](https://github.com/Amnibro/amni-price-data). The app requests only the tiles around
  you; your exact location never leaves the phone.

**Map**
- **Price map.** Pick any product and see every store's price pinned on the map, colored
  against the cheapest (cheapest / within 10% / higher; the label always shows the number).
  Areas are circled and ranked by average price ("Westerville $3.56 · cheapest area,
  Columbus +18%, Dublin +23%"), and the cheapest stores are listed with their distance from you.
- **Overall mode** ranks areas by the whole-basket store price index: where shopping is
  cheapest in general, not only for one item.
- **Store locations** come from "Pin to where I am" when you add a store, "I'm here now" on a
  store page, or a drag-to-place map picker. The town is filled in automatically. Branches of
  the same chain (Kroger · Main St vs. Kroger · Westerville) are kept separate.
- **"You're at Aldi?"** The scanner suggests switching when you're standing in a saved store.

**Act**
- **Shopping list + trip planner.** Add items, linked to your products automatically. The
  planner finds the cheapest single store *and* the cheapest two-store split, groups the list
  by where to buy each item, and shows what you save.
- **Share** a product's prices as text, or **export/import CSV** to pool prices with family or a
  group.

**Private by design.** OCR and barcode models ship inside the APK. No account, no ads, no
trackers. Your prices and location never leave the phone unless you export them. Network use is
limited to map images for the area you're viewing and, only when you tap Download in Settings →
Community prices, the Open Prices tiles for your area (2° squares, about 200 km across) from GitHub.

</details>

## Design

Amni-Price uses the Amniscient identity: cool graphite and machined brass, the **Archivo**
variable typeface (condensed caps for labels), **JetBrains Mono** for every number, hairline
borders instead of shadows, and 2/3/4dp radii. Its app color is *receipt lime*, the color of a
good deal. Light and dark themes are both designed; chart colors are CVD-validated for both.
See `ui/theme/`.

## Build

Requirements: JDK 17+, the Android SDK (platform 36) and, for the `fdroid` flavor, NDK 27.2.12479018.
Clone with `git clone --recursive` so the Tesseract submodule is present.

```bash
./gradlew :app:testPlayDebugUnitTest     # unit + screenshot tests
./gradlew :app:assemblePlayDebug         # ML Kit build
./gradlew :app:assembleFdroidDebug       # fully open-source build (Tesseract + ZXing)
./gradlew :app:installFdroidDebug        # install on a connected device
./gradlew :app:recordRoborazziPlayDebug  # regenerate app/screenshots/ after UI changes
```

### Map tiles (before publishing)

The map uses OpenStreetMap data through [osmdroid](https://github.com/osmdroid/osmdroid), with
no API key needed. By default it loads tiles from OpenStreetMap's public servers, which are for
development and light use only ([tile usage policy](https://operations.osmfoundation.org/policies/tiles/)).
Before a public release, point it at a tile provider you have an account with:

```properties
# gradle.properties or local.properties
amni.mapTileUrl=https://api.maptiler.com/maps/streets-v2/256/{z}/{x}/{y}.png?key=YOUR_KEY
amni.mapAttribution=© MapTiler © OpenStreetMap contributors
```

Tiles are recolored in-app to match the theme (`map/MapTiles.kt`), so any standard style works.

Debug builds have **Settings → Load sample data** (seven stores in three towns, eight weeks of prices) for
trying every feature without going shopping. Before sending a change, run
`./gradlew :app:testPlayDebugUnitTest :app:lintPlayDebug :app:lintFdroidDebug` locally. Clone with
`git clone --recursive` (or run `git submodule update --init`): the `fdroid` build compiles Tesseract
from the submodule and needs NDK 27.2.12479018.

<details>
<summary>Repository layout and extension points</summary>

## Project layout

```
app/src/main/java/com/amniscient/price/
├── domain/      Pure Kotlin, no Android, fully unit-tested
│   ├── PriceParser      shelf tag → price, name, size, sale flag
│   ├── ReceiptParser    receipt rows → items, coupons, quantities, total, store, date
│   ├── RowGrouper       re-joins OCR column blocks into receipt rows
│   ├── ProductMatcher   fuzzy receipt-abbreviation → product matching
│   ├── Categorizer      keyword auto-categories
│   ├── UnitParser       sizes → normalized quantity, unit-price labels
│   ├── StoreRanker      cheapest-store price index
│   ├── PriceInsights    price changes, personal inflation, potential savings
│   ├── RegionalPrices   price by area, cheapest nearby, price bands
│   ├── Geo              distances, geohash cells
│   └── TripPlanner      cheapest single store / multi-store split for a list
├── data/        Room (stores, products, prices, shopping list), repository, settings, location, demo data
├── map/         Map tile source + brand color filter
├── scan/        Scan → review hand-off; VisionEngine lives per flavor (src/play: ML Kit, src/fdroid: Tesseract + ZXing)
└── ui/          Compose screens: home, scan, review, compare, map, stores, list, settings, onboarding
    ├── theme/       Amniscient colors, type, shapes
    └── components/  Panel, AmniTopBar, PriceText, TrendBadge, pickers…
```

## Extending it

| Want to… | Change |
| --- | --- |
| Improve price detection | `domain/PriceParser.kt` + a case in `PriceParserTest` |
| Handle a store's receipt quirks | `domain/ReceiptParser.kt` + a sample receipt in `ReceiptParserTest` |
| Better abbreviation matching | `domain/ProductMatcher.kt` + `ProductMatcherTest` |
| Add a category keyword | the lists in `domain/Category.kt` |
| Add a unit ("dozen") | `UnitParser` regex + `factor()` |
| Improve the open-source OCR | `app/src/fdroid/.../scan/VisionEngine.kt` (Tesseract page modes, preprocessing); everything downstream uses `OcrLine` |
| Add a screen | composable + ViewModel in `ui/`, route in `ui/AmniPriceRoot.kt`, dependencies via `appViewModel { … }`, a shot in `ScreenshotTest` |
| Add a database field | `data/Entities.kt`, bump `AppDatabase.version`, add a `Migration`, extend `MigrationTest` |
| Change how areas are grouped | `domain/RegionalPrices.regionKey` (town name, else ~5 km geohash cell) |
| Change the map provider/look | `amni.mapTileUrl` + `map/MapTiles.filter` |
| Community price sharing | build on `PriceRepository.exportCsv()` / `importCsv()`, or add a sync source beside it |

### Roadmap

- Opt-in community price sharing so prices crowd-source across shoppers
- Crowd-sourced prices on the map, so areas you haven't shopped show up too
- Price-drop alerts for items on your list
- Online listings via the share sheet

</details>

## Contributing

Contributions are welcome: better price and receipt parsing, store receipt quirks, translations,
an open-source OCR backend, and the roadmap items above. Open an issue to discuss bigger changes,
then send a pull request with tests for anything in `domain/`. The "Extending it" table shows where
each kind of change goes.

## License

GPL-3.0-or-later. See `LICENSE`. Fonts and libraries: see `THIRD_PARTY_NOTICES.md`.
