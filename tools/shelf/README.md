# Amni-Price shelf photos
## Scan on Linux
Open **Amni-Price-Scanner** on an x86-64 Linux desktop with Zenity, Tesseract and ZBar installed. Keep the bundled `tessdata` directory beside the executable.
1. Choose photos from a single store. Frame one full shelf tag per photo, with the product name and the selling price visible.
2. Enter the store name. Review the rows and correct any misread amounts before saving a new CSV. The price is per item. For example, two items for $5 becomes $2.50 per item.
3. Transfer the saved file to your phone. In Amni-Price choose **Settings → Import CSV**. The app records the import time when the file has no observation date. Import the file once.
The examples are synthetic. Use them to try the scanner and discard the results. Do not import sample prices into your shopping history.
## What runs locally
Tesseract reads the text. ZBar looks for a UPC or EAN. A price-specific adaptation of Adam Mini's word features, normalized scoring and pairwise training ranks nearby wording. The ranker chooses among amounts on the tag. The scanner skips missing names, missing prices, ties between different top prices and multiple recognized barcodes. A review is still important, especially for member deals, per-weight foods and tags with several amounts.
The Android app uses the exported filters in its existing shelf parser. Its camera uses the live preview. The full photo ranker runs in the Linux tool. No photos are uploaded. The English OCR model comes from tessdata_fast under Apache 2.0.
## Rebuild and check
From `tools/shelf`, run `gold run shelf.gold -- --export` to regenerate the context scores and compare the filter data in the Android parser. A mismatch leaves the two patterns under the repository's `build` directory. Review them before updating the data in `PriceParser`. Run `gold run shelf.gold -- --check` for the standalone checks.
For batch use, pass a store name followed by one or more image paths to the executable. It writes CSV to standard output and reports skipped images on standard error. Review the CSV before importing.
For Android integration checks, run the Play and F-Droid debug unit tests locally. From `tools/shelf`, run `gold run android_test.gold` to emit `build/ShelfCheck.class` under the repository root. Run `ShelfCheck` on a JVM with the build directory, a debug app classes JAR and Kotlin standard library on its classpath. Its first argument is the cheddar example's OCR text with sparse text segmentation. Its second is the CSV from the cheddar and yogurt examples in that order with store name `Sample Market`.
