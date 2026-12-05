package ch.fidcard.app

import android.content.Context
import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeEncoder
import org.json.JSONArray
import org.json.JSONObject

data class LoyaltyCard(
    val id: String,
    val name: String,
    val code: String,
    val format: String,
    val color: Long,
)

val CardColors: List<Long> = listOf(
    0xFFE53935, 0xFFFB8C00, 0xFFF9A825, 0xFF43A047, 0xFF00897B,
    0xFF1E88E5, 0xFF3949AB, 0xFF8E24AA, 0xFFD81B60, 0xFF6D4C41,
    0xFF546E7A, 0xFF212121,
)

/** Enregistre les cartes en local sur le téléphone. */
class CardStore(context: Context) {
    private val prefs = context.getSharedPreferences("fidcard", Context.MODE_PRIVATE)

    fun load(): List<LoyaltyCard> {
        val raw = prefs.getString("cards", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                LoyaltyCard(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    code = o.getString("code"),
                    format = o.optString("format", "CODE_128"),
                    color = o.optLong("color", 0xFF1E88E5),
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun save(cards: List<LoyaltyCard>) {
        val arr = JSONArray()
        cards.forEach { c ->
            arr.put(
                JSONObject()
                    .put("id", c.id)
                    .put("name", c.name)
                    .put("code", c.code)
                    .put("format", c.format)
                    .put("color", c.color)
            )
        }
        prefs.edit().putString("cards", arr.toString()).apply()
    }
}

/** Devine le type de code-barres pour un numéro tapé à la main. */
fun guessFormat(code: String): String {
    val digits = code.all { it.isDigit() }
    return when {
        digits && code.length == 13 -> "EAN_13"
        digits && code.length == 8 -> "EAN_8"
        digits && code.length == 12 -> "UPC_A"
        else -> "CODE_128"
    }
}

private val squareFormats = setOf(BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC)

fun isSquare(format: String): Boolean =
    runCatching { BarcodeFormat.valueOf(format) in squareFormats }.getOrDefault(false)

/** Dessine le code-barres ; si le format d'origine échoue, se rabat sur Code 128. */
fun renderBarcode(code: String, format: String): Bitmap? {
    val fmt = runCatching { BarcodeFormat.valueOf(format) }.getOrDefault(BarcodeFormat.CODE_128)
    val encoder = BarcodeEncoder()
    val (w, h) = when {
        fmt in squareFormats -> 800 to 800
        fmt == BarcodeFormat.PDF_417 -> 1000 to 400
        else -> 1000 to 360
    }
    return try {
        encoder.encodeBitmap(code, fmt, w, h)
    } catch (e: Exception) {
        try {
            encoder.encodeBitmap(code, BarcodeFormat.CODE_128, 1000, 360)
        } catch (e2: Exception) {
            null
        }
    }
}
