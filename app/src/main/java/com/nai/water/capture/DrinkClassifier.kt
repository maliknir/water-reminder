package com.nai.water.capture

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/** Result of analysing a captured photo. */
data class DrinkResult(
    val isDrink: Boolean,
    /** Human-readable top labels, e.g. "Coffee 78%, Cup 64%" — shown for feedback. */
    val labelSummary: String,
)

/**
 * Uses ML Kit's free, on-device image-labeling model to decide whether a photo
 * plausibly shows a drink. No network is used; the bundled model recognises
 * generic labels like "Drink", "Coffee", "Cup", "Bottle", etc.
 */
object DrinkClassifier {

    // Specific drink/drink-container labels only. Generic labels like
    // "tableware" / "liquid" were removed because they false-positive on things
    // like salt shakers and sauce bottles.
    private val DRINK_KEYWORDS = listOf(
        "drink", "water", "coffee", "tea", "juice", "wine", "beer",
        "cocktail", "bottle", "cup", "mug", "glass", "milk",
        "soft drink", "coffee cup", "smoothie",
    )

    // Minimum confidence for a label to count. Raised from 0.55 to cut down on
    // weak, mistaken matches.
    private const val CONFIDENCE = 0.75f

    suspend fun analyze(context: Context, uri: Uri): DrinkResult {
        val labeler = ImageLabeling.getClient(
            ImageLabelerOptions.Builder()
                .setConfidenceThreshold(CONFIDENCE)
                .build()
        )
        val image = InputImage.fromFilePath(context, uri)

        val labels = suspendCancellableCoroutine { cont ->
            labeler.process(image)
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resumeWithException(it) }
        }
        labeler.close()

        val isDrink = labels.any { label ->
            val text = label.text.lowercase()
            DRINK_KEYWORDS.any { kw -> text.contains(kw) }
        }
        val summary = labels.take(4).joinToString(", ") {
            "${it.text} ${(it.confidence * 100).toInt()}%"
        }.ifEmpty { "nothing recognizable" }

        return DrinkResult(isDrink, summary)
    }
}
