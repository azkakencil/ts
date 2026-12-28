package com.example.domain.lut

import com.example.domain.model.InputProfile
import com.example.domain.model.LutCategory
import com.example.domain.model.LutFormat
import com.example.domain.model.LutItem
import com.example.domain.model.LutRecipe
import com.example.domain.model.SampleScene

/**
 * 500 distinct procedural LUTs (#51–#550) combining 20 calibrated color palettes
 * with 25 grading styles so every LUT matches its exact name and downloads as a
 * valid Adobe .cube file completely offline.
 */
object SeriesLutPack500 {

    private data class ColorToneSpec(
        val name: String,
        val descId: String,
        val category: LutCategory,
        val temp: Float,
        val tint: Float,
        val sat: Float,
        val exp: Float = 0f,
        val shadowR: Float = 0f,
        val shadowG: Float = 0f,
        val shadowB: Float = 0f,
        val highR: Float = 0f,
        val highG: Float = 0f,
        val highB: Float = 0f,
        val tealOrange: Float = 0f
    )

    private data class StyleSpec(
        val name: String,
        val descId: String,
        val scene: SampleScene,
        val expDelta: Float = 0f,
        val contrast: Float = 0.12f,
        val satDelta: Float = 0f,
        val shadows: Float = 0f,
        val highlights: Float = 0f,
        val fadedBlack: Float = 0f,
        val recIntensity: Int = 78,
        val overrideCategory: LutCategory? = null
    )

    private val colorPrefixes = listOf(
        ColorToneSpec("Amber", "hangat amber", LutCategory.CINEMATIC, temp = 0.22f, tint = 0.02f, sat = 0.04f, highR = 0.06f, highG = 0.025f),
        ColorToneSpec("Azure", "biru azure jernih", LutCategory.TRAVEL, temp = -0.18f, tint = -0.02f, sat = 0.08f, shadowB = 0.045f, highB = 0.03f),
        ColorToneSpec("Coral", "rona koral hangat", LutCategory.PASTEL, temp = 0.12f, tint = 0.10f, sat = 0.05f, highR = 0.06f, highB = 0.02f),
        ColorToneSpec("Crystal", "jernih kristal", LutCategory.URBAN, temp = -0.10f, tint = -0.02f, sat = 0.02f, exp = 0.06f, highB = 0.025f),
        ColorToneSpec("Velvet", "beludru lembut mendalam", LutCategory.MOODY, temp = -0.02f, tint = 0.08f, sat = -0.08f, shadowR = 0.025f, shadowB = 0.04f),
        ColorToneSpec("Golden", "emas bercahaya", LutCategory.CINEMATIC, temp = 0.26f, tint = 0.01f, sat = 0.06f, highR = 0.07f, highG = 0.04f),
        ColorToneSpec("Silver", "perak sejuk minimalis", LutCategory.URBAN, temp = -0.08f, tint = 0.00f, sat = -0.26f, shadowB = 0.025f),
        ColorToneSpec("Ivory", "krem gading lembut", LutCategory.WEDDING, temp = 0.10f, tint = 0.02f, sat = -0.12f, exp = 0.06f, highR = 0.035f, highG = 0.03f),
        ColorToneSpec("Pearl", "mutiara bersih berkilau", LutCategory.WEDDING, temp = -0.02f, tint = 0.04f, sat = -0.10f, exp = 0.08f, highR = 0.02f, highB = 0.025f),
        ColorToneSpec("Sage", "hijau sage organik", LutCategory.NATURE, temp = -0.04f, tint = -0.14f, sat = -0.06f, shadowG = 0.04f),
        ColorToneSpec("Indigo", "nila biru mendalam", LutCategory.NIGHT_NEON, temp = -0.22f, tint = 0.08f, sat = 0.02f, shadowB = 0.07f, highB = 0.02f),
        ColorToneSpec("Maple", "merah maple musim gugur", LutCategory.FILM_VINTAGE, temp = 0.24f, tint = 0.08f, sat = 0.08f, highR = 0.07f, highG = 0.015f, shadowR = 0.02f),
        ColorToneSpec("Cedar", "cokelat kayu cedar hangat", LutCategory.FILM_VINTAGE, temp = 0.18f, tint = -0.02f, sat = -0.06f, shadowR = 0.025f, shadowG = 0.015f, highR = 0.045f),
        ColorToneSpec("Lunar", "cahaya bulan sejuk", LutCategory.MOODY, temp = -0.20f, tint = 0.02f, sat = -0.16f, exp = -0.04f, shadowB = 0.055f, highB = 0.03f),
        ColorToneSpec("Solar", "sinar surya cerah", LutCategory.TRAVEL, temp = 0.20f, tint = -0.01f, sat = 0.14f, exp = 0.06f, highR = 0.05f, highG = 0.03f),
        ColorToneSpec("Aurora", "nuansa aurora sian-ungu", LutCategory.NIGHT_NEON, temp = -0.12f, tint = 0.12f, sat = 0.12f, shadowG = 0.025f, shadowB = 0.06f, highR = 0.03f, tealOrange = 0.25f),
        ColorToneSpec("Misty", "kabut halus tenang", LutCategory.PASTEL, temp = -0.08f, tint = -0.02f, sat = -0.18f, exp = 0.04f, shadowB = 0.03f),
        ColorToneSpec("Breezy", "segar berangin ringan", LutCategory.TRAVEL, temp = -0.06f, tint = -0.04f, sat = 0.02f, exp = 0.06f, highB = 0.02f),
        ColorToneSpec("Mellow", "hangat kalem santai", LutCategory.FILM_VINTAGE, temp = 0.14f, tint = 0.02f, sat = -0.10f, highR = 0.035f, highG = 0.02f),
        ColorToneSpec("Radiant", "berkilau hidup", LutCategory.CINEMATIC, temp = 0.08f, tint = 0.02f, sat = 0.14f, exp = 0.08f, highR = 0.035f, highG = 0.02f)
    )

    private val styleSuffixes = listOf(
        StyleSpec("Tone", "tone seimbang", SampleScene.PORTRAIT, contrast = 0.10f, shadows = 0.04f, highlights = -0.04f, recIntensity = 80),
        StyleSpec("Glow", "sorotan bercahaya lembut", SampleScene.PORTRAIT, expDelta = 0.08f, contrast = 0.04f, shadows = 0.12f, highlights = -0.02f, recIntensity = 76),
        StyleSpec("Mood", "atmosfer moody mendalam", SampleScene.LANDSCAPE, expDelta = -0.08f, contrast = 0.24f, satDelta = -0.10f, shadows = -0.10f, highlights = -0.08f, fadedBlack = 0.02f, recIntensity = 78, overrideCategory = LutCategory.MOODY),
        StyleSpec("Light", "pencahayaan terang bersih", SampleScene.PORTRAIT, expDelta = 0.12f, contrast = 0.06f, shadows = 0.10f, highlights = -0.06f, recIntensity = 76),
        StyleSpec("Film", "gaya film analog", SampleScene.PORTRAIT, contrast = 0.14f, satDelta = -0.08f, fadedBlack = 0.055f, recIntensity = 78, overrideCategory = LutCategory.FILM_VINTAGE),
        StyleSpec("Air", "terang lapang & airy", SampleScene.PORTRAIT, expDelta = 0.16f, contrast = -0.06f, satDelta = -0.08f, shadows = 0.16f, fadedBlack = 0.025f, recIntensity = 74, overrideCategory = LutCategory.PASTEL),
        StyleSpec("Dream", "lembut dreamy", SampleScene.PORTRAIT, expDelta = 0.12f, contrast = -0.08f, satDelta = -0.06f, shadows = 0.18f, highlights = 0.02f, fadedBlack = 0.04f, recIntensity = 72, overrideCategory = LutCategory.PASTEL),
        StyleSpec("Touch", "sentuhan warna tipis", SampleScene.PORTRAIT, contrast = 0.08f, satDelta = -0.02f, shadows = 0.06f, highlights = -0.04f, recIntensity = 70),
        StyleSpec("Wave", "alur warna dinamis", SampleScene.LANDSCAPE, contrast = 0.20f, satDelta = 0.06f, shadows = -0.04f, highlights = -0.06f, recIntensity = 78),
        StyleSpec("Bloom", "mekar cerah merona", SampleScene.FOOD, expDelta = 0.10f, contrast = 0.06f, satDelta = 0.10f, shadows = 0.12f, highlights = 0.02f, recIntensity = 76),
        StyleSpec("Haze", "kabut tipis sinematik", SampleScene.LANDSCAPE, expDelta = 0.04f, contrast = 0.02f, satDelta = -0.10f, shadows = 0.10f, fadedBlack = 0.065f, recIntensity = 74, overrideCategory = LutCategory.FILM_VINTAGE),
        StyleSpec("Spark", "kontras hidup berkilau", SampleScene.NIGHT, expDelta = 0.04f, contrast = 0.26f, satDelta = 0.12f, highlights = -0.04f, recIntensity = 78),
        StyleSpec("Dusk", "nuansa petang dramatis", SampleScene.LANDSCAPE, expDelta = -0.06f, contrast = 0.22f, satDelta = -0.02f, shadows = -0.08f, highlights = -0.12f, recIntensity = 80, overrideCategory = LutCategory.CINEMATIC),
        StyleSpec("Dawn", "cahaya fajar segar", SampleScene.LANDSCAPE, expDelta = 0.06f, contrast = 0.08f, satDelta = 0.02f, shadows = 0.10f, highlights = -0.08f, fadedBlack = 0.02f, recIntensity = 78),
        StyleSpec("Fade", "pudar nostalgia halus", SampleScene.PORTRAIT, contrast = -0.04f, satDelta = -0.14f, shadows = 0.08f, fadedBlack = 0.08f, recIntensity = 76, overrideCategory = LutCategory.FILM_VINTAGE),
        StyleSpec("Skin", "fokus kulit halus natural", SampleScene.PORTRAIT, expDelta = 0.06f, contrast = 0.02f, satDelta = -0.06f, shadows = 0.12f, highlights = -0.06f, recIntensity = 74, overrideCategory = LutCategory.PORTRAIT),
        StyleSpec("Street", "street photography tegas", SampleScene.NIGHT, contrast = 0.28f, satDelta = -0.04f, shadows = -0.10f, highlights = -0.08f, recIntensity = 80, overrideCategory = LutCategory.URBAN),
        StyleSpec("Journey", "perjalanan tajam & bersih", SampleScene.LANDSCAPE, expDelta = 0.04f, contrast = 0.18f, satDelta = 0.08f, shadows = 0.08f, highlights = -0.08f, recIntensity = 80, overrideCategory = LutCategory.TRAVEL),
        StyleSpec("Story", "bercerita hangat kasual", SampleScene.FOOD, expDelta = 0.04f, contrast = 0.14f, satDelta = 0.02f, shadows = 0.06f, fadedBlack = 0.025f, recIntensity = 78),
        StyleSpec("Vivid", "saturasi kaya bertenaga", SampleScene.LANDSCAPE, expDelta = 0.04f, contrast = 0.22f, satDelta = 0.20f, shadows = 0.02f, highlights = -0.04f, recIntensity = 78),
        StyleSpec("Matte", "hasil matte lembut", SampleScene.PORTRAIT, contrast = 0.06f, satDelta = -0.10f, shadows = 0.08f, fadedBlack = 0.065f, recIntensity = 78, overrideCategory = LutCategory.FILM_VINTAGE),
        StyleSpec("Pop", "warna menonjol renyah", SampleScene.FOOD, expDelta = 0.06f, contrast = 0.24f, satDelta = 0.18f, shadows = 0.06f, highlights = -0.04f, recIntensity = 78),
        StyleSpec("Frame", "kontras layar lebar rapi", SampleScene.LANDSCAPE, contrast = 0.24f, satDelta = -0.04f, shadows = -0.06f, highlights = -0.10f, fadedBlack = 0.015f, recIntensity = 80, overrideCategory = LutCategory.CINEMATIC),
        StyleSpec("Breeze", "segar ringan natural", SampleScene.LANDSCAPE, expDelta = 0.08f, contrast = 0.08f, satDelta = 0.04f, shadows = 0.10f, highlights = -0.04f, recIntensity = 76, overrideCategory = LutCategory.TRAVEL),
        StyleSpec("Shade", "bayangan teduh kaya", SampleScene.NIGHT, expDelta = -0.10f, contrast = 0.26f, satDelta = -0.08f, shadows = -0.16f, highlights = -0.08f, recIntensity = 80, overrideCategory = LutCategory.MOODY)
    )

    fun items(): List<LutItem> {
        val result = ArrayList<LutItem>(colorPrefixes.size * styleSuffixes.size)
        var rank = 0
        for (style in styleSuffixes) {
            for (color in colorPrefixes) {
                val id = "s500_${color.name.lowercase()}_${style.name.lowercase()}"
                val fullName = "${color.name} ${style.name}"
                val category = style.overrideCategory ?: color.category
                val recipe = LutRecipe(
                    exposure = (color.exp + style.expDelta).coerceIn(-0.45f, 0.45f),
                    contrast = (style.contrast).coerceIn(-0.25f, 0.50f),
                    temperature = color.temp.coerceIn(-0.35f, 0.35f),
                    tint = color.tint.coerceIn(-0.25f, 0.25f),
                    saturation = (color.sat + style.satDelta).coerceIn(-0.45f, 0.35f),
                    shadows = style.shadows.coerceIn(-0.30f, 0.30f),
                    highlights = style.highlights.coerceIn(-0.30f, 0.20f),
                    fadedBlack = style.fadedBlack.coerceIn(0f, 0.12f),
                    shadowTintR = color.shadowR,
                    shadowTintG = color.shadowG,
                    shadowTintB = color.shadowB,
                    highlightTintR = color.highR,
                    highlightTintG = color.highG,
                    highlightTintB = color.highB,
                    tealOrangeShift = color.tealOrange
                )
                val tags = listOf(
                    color.name.lowercase(),
                    style.name.lowercase(),
                    category.name.lowercase().replace('_', ' '),
                    "cube"
                )
                result.add(
                    LutItem(
                        id = id,
                        name = fullName,
                        description = "Perpaduan ${color.descId} dengan ${style.descId}, siap diunduh sebagai file .cube.",
                        category = category,
                        tags = tags,
                        author = "LutStudio Lab",
                        license = "CC0 / Bebas Distribusi",
                        gridSize = 17,
                        fileSizeBytes = 138_420L,
                        format = LutFormat.CUBE,
                        inputProfile = InputProfile.STANDARD,
                        recommendedIntensity = style.recIntensity,
                        addedAtMillis = 0L,
                        version = 1,
                        sha256 = "builtin-$id-v1",
                        previewSample = style.scene,
                        isBuiltIn = true,
                        popularityScore = 72 + (rank % 23),
                        recipe = recipe
                    )
                )
                rank++
            }
        }
        return result
    }
}
