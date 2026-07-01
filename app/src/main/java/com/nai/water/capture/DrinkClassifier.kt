package com.nai.water.capture

import android.content.Context
import android.net.Uri
import com.google.mlkit.common.model.LocalModel
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.custom.CustomImageLabelerOptions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/** Result of analysing a captured photo. */
data class DrinkResult(
    val isDrink: Boolean,
    /** Human-readable top labels, e.g. "water bottle 71%, cup 12%" — shown for feedback. */
    val labelSummary: String,
)

/**
 * Runs a bundled EfficientNet-Lite2 ImageNet classifier (1000 classes) on-device
 * via ML Kit's custom-model image labeling — free, offline, no network.
 *
 * Unlike ML Kit's default labeler, this model has specific classes such as
 * "water bottle", "beer glass", "coffee mug" and "cocktail shaker", and treats
 * lookalikes like "saltshaker", "pill bottle", "vase" and "hourglass" as their
 * own (non-drink) classes — so they no longer pass as drinks.
 */
object DrinkClassifier {

    // ImageNet class names that count as a drink or a drink container. Kept
    // specific on purpose (e.g. "beer glass"/"wine glass" rather than bare
    // "glass", which would also match "hourglass").
    private val DRINK_LABELS = listOf(
        "water bottle", "beer bottle", "wine bottle", "pop bottle", "soda bottle",
        "beer glass", "wine glass", "red wine", "espresso", "coffee mug", "coffeepot",
        "teapot", "cocktail shaker", "water jug", "whiskey jug", "pitcher",
        "measuring cup", "goblet", "eggnog", "cup", "mug",
    )

    // Lower threshold than the old labeler: with 1000 classes the softmax mass is
    // spread thinner, so a correct top guess is often 0.2–0.6.
    private const val CONFIDENCE = 0.20f

    private val localModel = LocalModel.Builder()
        .setAssetFilePath("drink_classifier.tflite")
        .build()

    suspend fun analyze(context: Context, uri: Uri): DrinkResult {
        val options = CustomImageLabelerOptions.Builder(localModel)
            .setConfidenceThreshold(CONFIDENCE)
            .setMaxResultCount(5)
            .build()
        val labeler = ImageLabeling.getClient(options)
        val image = InputImage.fromFilePath(context, uri)

        val labels = suspendCancellableCoroutine { cont ->
            labeler.process(image)
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resumeWithException(it) }
        }
        labeler.close()

        val isDrink = labels.any { label ->
            val text = label.text.lowercase()
            DRINK_LABELS.any { kw -> text.contains(kw) }
        }
        val summary = labels.take(4).joinToString(", ") {
            "${it.text} ${(it.confidence * 100).toInt()}%"
        }.ifEmpty { "nothing recognizable" }

        return DrinkResult(isDrink, summary)
    }
}
