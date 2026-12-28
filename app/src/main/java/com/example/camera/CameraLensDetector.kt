package com.example.camera

import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.util.Range
import android.util.Rational
import android.util.Size
import android.util.SizeF
import androidx.camera.core.CameraSelector
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Dynamically detects physical Camera2 lenses, focal lengths, OIS, face detection, FPS rates,
 * HEIF support, and CameraX Vendor Extensions (HDR, Night, Auto, Bokeh/Portrait) at runtime.
 */
object CameraLensDetector {

    private const val FULL_FRAME_DIAGONAL_MM = 43.266615f
    private const val MIN_REQUIRED_WIDTH = 640
    private const val MIN_REQUIRED_HEIGHT = 480

    private data class RawLensCandidate(
        val cameraId: String,
        val physicalCameraId: String?,
        val facing: Int,
        val focalLengthMm: Float,
        val equiv35mm: Float,
        val hasFlash: Boolean,
        val sensorOrientation: Int,
        val activeArraySize: Rect,
        val isDirectOpen: Boolean,
        val supportsPhysicalIdPinning: Boolean,
        val aeCompensationRange: Range<Int>,
        val aeCompensationStep: Rational,
        val supportsAf: Boolean,
        val supportsAeLock: Boolean,
        val supportsAwLock: Boolean,
        val supportsOis: Boolean,
        val supportsVideoStab: Boolean,
        val supportsFaceDetect: Boolean,
        val maxPhotoSize: Size,
        val availableFpsRates: List<Int>,
        val supportsPortraitDepth: Boolean,
        val maxJpegArea: Long,
        val minZoomRatio: Float,
        val maxZoomRatio: Float
    )

    suspend fun detectAsync(context: Context): CameraHardwareReport = withContext(Dispatchers.Default) {
        val base = detectCamera2(context)
        val ext = withTimeoutOrNull(1800L) {
            probeCameraXExtensions(context)
        } ?: ExtensionSupport()

        base.copy(
            supportsHdrExtension = ext.hdr,
            supportsNightExtension = ext.night,
            supportsAutoExtension = ext.auto,
            supportsPortraitExtension = ext.bokeh,
            supportsHeifEncoding = detectHeifSupport()
        )
    }

    private data class ExtensionSupport(
        val hdr: Boolean = false,
        val night: Boolean = false,
        val auto: Boolean = false,
        val bokeh: Boolean = false
    )

    private suspend fun probeCameraXExtensions(context: Context): ExtensionSupport =
        runCatching {
            val provider = awaitListenableFuture(ProcessCameraProvider.getInstance(context))
                ?: return ExtensionSupport()
            val extManager = awaitListenableFuture(
                ExtensionsManager.getInstanceAsync(context, provider)
            ) ?: return ExtensionSupport()

            val back = CameraSelector.DEFAULT_BACK_CAMERA
            ExtensionSupport(
                hdr = runCatching { extManager.isExtensionAvailable(back, ExtensionMode.HDR) }.getOrDefault(false),
                night = runCatching { extManager.isExtensionAvailable(back, ExtensionMode.NIGHT) }.getOrDefault(false),
                auto = runCatching { extManager.isExtensionAvailable(back, ExtensionMode.AUTO) }.getOrDefault(false),
                bokeh = runCatching { extManager.isExtensionAvailable(back, ExtensionMode.BOKEH) }.getOrDefault(false)
            )
        }.getOrDefault(ExtensionSupport())

    private suspend fun <T> awaitListenableFuture(
        future: com.google.common.util.concurrent.ListenableFuture<T>
    ): T? = suspendCoroutine { cont ->
        future.addListener(
            {
                val value = runCatching { future.get() }.getOrNull()
                cont.resume(value)
            },
            { runnable -> runnable.run() }
        )
    }

    private fun detectHeifSupport(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        return runCatching {
            val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            codecs.any { info ->
                info.isEncoder && (
                    info.supportedTypes.any {
                        it.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, ignoreCase = true) ||
                            it.equals("image/vnd.android.heic", ignoreCase = true)
                    }
                    )
            } && codecs.any { info ->
                val caps = runCatching { info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_HEVC) }.getOrNull()
                caps?.colorFormats?.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface) == true
            }
        }.getOrDefault(false)
    }

    private fun detectCamera2(context: Context): CameraHardwareReport {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return CameraHardwareReport(
                backLenses = emptyList(),
                frontLenses = emptyList(),
                primaryBackLens = null,
                primaryFrontLens = null,
                noteId = "Layanan kamera tidak tersedia.",
                noteEn = "Camera service unavailable."
            )

        val rawBack = mutableListOf<RawLensCandidate>()
        val rawFront = mutableListOf<RawLensCandidate>()
        var restrictedAuxCount = 0

        val idList = runCatching { manager.cameraIdList }.getOrDefault(emptyArray())

        for (id in idList) {
            val chars = runCatching { manager.getCameraCharacteristics(id) }.getOrNull() ?: continue
            val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: continue
            val capabilities = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
            val isBackwardCompatible = capabilities.contains(
                CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE
            )
            val isLogicalMulti = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                capabilities.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA)

            if (isLogicalMulti && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val physicalIds = runCatching { chars.physicalCameraIds }.getOrDefault(emptySet())
                for (physId in physicalIds) {
                    val physChars = runCatching { manager.getCameraCharacteristics(physId) }.getOrNull()
                    if (physChars == null) {
                        restrictedAuxCount++
                        continue
                    }
                    val physIsDirect = idList.contains(physId)
                    val candidate = buildCandidate(
                        cameraId = if (physIsDirect) physId else id,
                        physicalCameraId = if (physIsDirect) null else physId,
                        chars = physChars,
                        parentLogicalChars = chars,
                        isDirectOpen = physIsDirect,
                        supportsPhysicalPinning = true
                    )
                    if (candidate != null) {
                        if (candidate.facing == CameraMetadata.LENS_FACING_BACK) rawBack.add(candidate)
                        else if (candidate.facing == CameraMetadata.LENS_FACING_FRONT) rawFront.add(candidate)
                    } else {
                        restrictedAuxCount++
                    }
                }
            }

            if (!isBackwardCompatible) continue
            val directCandidate = buildCandidate(
                cameraId = id,
                physicalCameraId = null,
                chars = chars,
                parentLogicalChars = chars,
                isDirectOpen = true,
                supportsPhysicalPinning = false
            )
            if (directCandidate != null) {
                if (facing == CameraMetadata.LENS_FACING_BACK) {
                    if (!isLogicalMulti || rawBack.none { it.cameraId == id && it.physicalCameraId != null }) {
                        rawBack.add(directCandidate)
                    }
                } else if (facing == CameraMetadata.LENS_FACING_FRONT) {
                    rawFront.add(directCandidate)
                }
            }
        }

        val dedupedBack = deduplicateByFocalLength(rawBack).sortedBy { it.equiv35mm }
        val dedupedFront = deduplicateByFocalLength(rawFront).sortedBy { it.equiv35mm }

        val primaryBackRaw = dedupedBack.minByOrNull { abs(it.equiv35mm - 26f) }
        val primaryBackEquiv = primaryBackRaw?.equiv35mm ?: 26f

        val backLenses = dedupedBack.map { raw ->
            val ratio = if (raw == primaryBackRaw) 1f else (raw.equiv35mm / primaryBackEquiv)
            raw.toPhysicalLensInfo(
                relativeZoom = ratio,
                label = formatOpticalZoomLabel(ratio, raw == primaryBackRaw)
            )
        }

        val primaryFrontRaw = dedupedFront.minByOrNull { abs(it.equiv35mm - 24f) }
        val primaryFrontEquiv = primaryFrontRaw?.equiv35mm ?: 24f

        val frontLenses = dedupedFront.map { raw ->
            val ratio = if (raw == primaryFrontRaw) 1f else (raw.equiv35mm / primaryFrontEquiv)
            raw.toPhysicalLensInfo(
                relativeZoom = ratio,
                label = formatOpticalZoomLabel(ratio, raw == primaryFrontRaw)
            )
        }

        return CameraHardwareReport(
            backLenses = backLenses,
            frontLenses = frontLenses,
            primaryBackLens = backLenses.firstOrNull { it.relativeZoom == 1f } ?: backLenses.firstOrNull(),
            primaryFrontLens = frontLenses.firstOrNull { it.relativeZoom == 1f } ?: frontLenses.firstOrNull(),
            restrictedAuxIdsCount = restrictedAuxCount
        )
    }

    private fun buildCandidate(
        cameraId: String,
        physicalCameraId: String?,
        chars: CameraCharacteristics,
        parentLogicalChars: CameraCharacteristics,
        isDirectOpen: Boolean,
        supportsPhysicalPinning: Boolean
    ): RawLensCandidate? {
        val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: return null
        if (facing != CameraMetadata.LENS_FACING_BACK && facing != CameraMetadata.LENS_FACING_FRONT) {
            return null
        }

        val focalLengths = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
        val focalMm = focalLengths?.firstOrNull()?.takeIf { it > 0.1f } ?: return null
        val sensorSize: SizeF? = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        val equiv35 = if (sensorSize != null && sensorSize.width > 0.5f && sensorSize.height > 0.5f) {
            val diag = hypot(sensorSize.width.toDouble(), sensorSize.height.toDouble()).toFloat()
            if (diag > 0.5f) focalMm * (FULL_FRAME_DIAGONAL_MM / diag) else focalMm * 7f
        } else {
            focalMm * 7f
        }

        val streamMap = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?: parentLogicalChars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val jpegSizes = runCatching { streamMap?.getOutputSizes(ImageFormat.JPEG) }.getOrNull().orEmpty()
        val largestJpeg = jpegSizes.maxByOrNull { it.width.toLong() * it.height.toLong() }
            ?: Size(1920, 1440)
        if (largestJpeg.width < MIN_REQUIRED_WIDTH || largestJpeg.height < MIN_REQUIRED_HEIGHT) {
            return null
        }

        val activeArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            ?: parentLogicalChars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            ?: Rect(0, 0, largestJpeg.width, largestJpeg.height)

        val hasFlash = (chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true) ||
            (parentLogicalChars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true)
        val orientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90

        val aeRange = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
            ?: parentLogicalChars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
            ?: Range(0, 0)
        val aeStep = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)
            ?: parentLogicalChars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)
            ?: Rational(1, 3)

        val afModes = chars.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) ?: IntArray(0)
        val supportsAf = afModes.any {
            it == CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE ||
                it == CameraMetadata.CONTROL_AF_MODE_AUTO
        }
        val supportsAeLock = chars.get(CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE) == true
        val supportsAwLock = chars.get(CameraCharacteristics.CONTROL_AWB_LOCK_AVAILABLE) == true

        val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
            ?: parentLogicalChars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
            ?: IntArray(0)
        val supportsOis = oisModes.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)

        val vStabModes = chars.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
            ?: parentLogicalChars.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
            ?: IntArray(0)
        val supportsVideoStab = vStabModes.any { it != CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF }

        val faceModes = chars.get(CameraCharacteristics.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES)
            ?: parentLogicalChars.get(CameraCharacteristics.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES)
            ?: IntArray(0)
        val supportsFaceDetect = faceModes.any { it != CameraMetadata.STATISTICS_FACE_DETECT_MODE_OFF }

        val fpsRanges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?: parentLogicalChars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?: emptyArray()
        val fpsRates = buildList {
            if (fpsRanges.any { it.upper >= 24 }) add(30)
            if (fpsRanges.any { it.upper >= 60 }) add(60)
        }.ifEmpty { listOf(30) }

        val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
            ?: parentLogicalChars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
            ?: IntArray(0)
        val supportsDepth = caps.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT)

        val zoomRange: Pair<Float, Float> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val r = chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
                ?: parentLogicalChars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
            if (r != null) {
                r.lower.coerceIn(0.4f, 1.0f) to r.upper.coerceAtLeast(1.0f)
            } else {
                val maxDig = (chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM)
                    ?: parentLogicalChars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM)
                    ?: 1.0f).coerceAtLeast(1.0f)
                1.0f to maxDig
            }
        } else {
            val maxDig = (chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM)
                ?: parentLogicalChars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM)
                ?: 1.0f).coerceAtLeast(1.0f)
            1.0f to maxDig
        }

        return RawLensCandidate(
            cameraId = cameraId,
            physicalCameraId = physicalCameraId,
            facing = facing,
            focalLengthMm = focalMm,
            equiv35mm = equiv35,
            hasFlash = hasFlash,
            sensorOrientation = orientation,
            activeArraySize = activeArray,
            isDirectOpen = isDirectOpen,
            supportsPhysicalIdPinning = supportsPhysicalPinning,
            aeCompensationRange = aeRange,
            aeCompensationStep = aeStep,
            supportsAf = supportsAf,
            supportsAeLock = supportsAeLock,
            supportsAwLock = supportsAwLock,
            supportsOis = supportsOis,
            supportsVideoStab = supportsVideoStab,
            supportsFaceDetect = supportsFaceDetect,
            maxPhotoSize = largestJpeg,
            availableFpsRates = fpsRates,
            supportsPortraitDepth = supportsDepth,
            maxJpegArea = largestJpeg.width.toLong() * largestJpeg.height.toLong(),
            minZoomRatio = zoomRange.first,
            maxZoomRatio = zoomRange.second
        )
    }

    private fun deduplicateByFocalLength(candidates: List<RawLensCandidate>): List<RawLensCandidate> {
        val result = mutableListOf<RawLensCandidate>()
        for (c in candidates) {
            val existingIdx = result.indexOfFirst { existing ->
                val ref = maxOf(existing.equiv35mm, c.equiv35mm).coerceAtLeast(1f)
                abs(existing.equiv35mm - c.equiv35mm) / ref < 0.08f
            }
            if (existingIdx == -1) {
                result.add(c)
            } else {
                val existing = result[existingIdx]
                if (priorityScore(c) > priorityScore(existing)) {
                    result[existingIdx] = c
                }
            }
        }
        return result
    }

    private fun priorityScore(c: RawLensCandidate): Long {
        val openBonus = when {
            c.isDirectOpen && c.physicalCameraId == null -> 3L * 1_000_000_000_000L
            c.supportsPhysicalIdPinning && c.physicalCameraId != null -> 2L * 1_000_000_000_000L
            else -> 1L * 1_000_000_000_000L
        }
        return openBonus + c.maxJpegArea
    }

    private fun formatOpticalZoomLabel(ratio: Float, isPrimary: Boolean): String {
        if (isPrimary) return "1x"
        val roundedTenth = (ratio * 10f).roundToInt() / 10f
        return if (abs(roundedTenth - roundedTenth.roundToInt()) < 0.06f && roundedTenth >= 1f) {
            "${roundedTenth.roundToInt()}x"
        } else {
            String.format(Locale.US, "%.1fx", roundedTenth)
        }
    }

    private fun RawLensCandidate.toPhysicalLensInfo(
        relativeZoom: Float,
        label: String
    ) = PhysicalLensInfo(
        key = if (physicalCameraId != null) "${cameraId}_$physicalCameraId" else cameraId,
        cameraId = cameraId,
        physicalCameraId = physicalCameraId,
        facing = facing,
        focalLengthMm = focalLengthMm,
        equiv35mm = equiv35mm,
        relativeZoom = relativeZoom,
        label = label,
        hasFlash = hasFlash,
        sensorOrientation = sensorOrientation,
        activeArraySize = activeArraySize,
        isDirectOpen = isDirectOpen,
        supportsPhysicalIdPinning = supportsPhysicalIdPinning,
        aeCompensationRange = aeCompensationRange,
        aeCompensationStep = aeCompensationStep,
        supportsAf = supportsAf,
        supportsAeLock = supportsAeLock,
        supportsAwLock = supportsAwLock,
        supportsOis = supportsOis,
        supportsVideoStabilization = supportsVideoStab,
        supportsFaceDetect = supportsFaceDetect,
        maxPhotoSize = maxPhotoSize,
        availableFpsRates = availableFpsRates,
        supportsPortraitDepth = supportsPortraitDepth,
        minZoomRatio = minZoomRatio,
        maxZoomRatio = maxZoomRatio
    )

    /**
     * Builds smart device-adaptive zoom presets (0.5x, 1x, 2x, 5x):
     * - Uses real ultra-wide / telephoto physical lenses when exposed.
     * - Falls back to hardware digital zoom within [minZoomRatio..maxZoomRatio] when dedicated lenses are absent.
     * - Marks `isOptical` truthfully — never claims optical zoom when digital zoom is used.
     */
    fun buildZoomPresets(
        report: CameraHardwareReport?,
        isFront: Boolean
    ): Triple<List<ZoomPresetOption>, Float, Float> {
        if (report == null) return Triple(emptyList(), 1.0f, 1.0f)
        val lenses = if (isFront) report.frontLenses else report.backLenses
        val primary = (if (isFront) report.primaryFrontLens else report.primaryBackLens)
            ?: lenses.firstOrNull()
            ?: return Triple(emptyList(), 1.0f, 1.0f)

        val uwLens = lenses.firstOrNull { it.isUltraWide }
        val teleLenses = lenses.filter { it.isTelephoto }.sortedBy { it.relativeZoom }
        val minEff = minOf(
            primary.minZoomRatio,
            uwLens?.relativeZoom ?: 1.0f
        ).coerceIn(0.4f, 1.0f)
        val maxEff = maxOf(
            primary.maxZoomRatio,
            teleLenses.maxOfOrNull { it.relativeZoom * it.maxZoomRatio } ?: 1.0f
        ).coerceAtLeast(1.0f)

        if (isFront) {
            val frontList = buildList {
                if (uwLens != null) {
                    add(ZoomPresetOption("0.5x", 0.5f, uwLens, 1.0f, isOptical = true))
                } else if (primary.minZoomRatio <= 0.85f) {
                    val v = primary.minZoomRatio.coerceAtLeast(0.5f)
                    add(ZoomPresetOption(formatZoomValue(v), v, primary, v, isOptical = false))
                }
                add(ZoomPresetOption("1x", 1.0f, primary, 1.0f, isOptical = true))
                if (primary.maxZoomRatio >= 2.0f) {
                    add(ZoomPresetOption("2x", 2.0f, primary, 2.0f, isOptical = false))
                }
            }
            return Triple(frontList, minEff, maxEff)
        }

        val presets = mutableListOf<ZoomPresetOption>()

        // 0.5x Ultra Wide (only offered if optical UW lens or HAL < 0.85x zoom is actually supported)
        if (uwLens != null) {
            presets.add(ZoomPresetOption("0.5x", 0.5f, uwLens, 1.0f, isOptical = true))
        } else if (primary.minZoomRatio <= 0.75f) {
            presets.add(
                ZoomPresetOption(
                    label = "0.5x",
                    displayZoom = 0.5f,
                    targetLens = primary,
                    lensZoomRatio = primary.minZoomRatio.coerceAtLeast(0.5f),
                    isOptical = true
                )
            )
        }

        // 1x Main Wide
        presets.add(ZoomPresetOption("1x", 1.0f, primary, 1.0f, isOptical = true))

        // 2x Medium Zoom (telephoto ~2x if present, otherwise primary hardware zoom 2.0x)
        val tele2x = teleLenses.firstOrNull { it.relativeZoom in 1.7f..2.35f }
        if (tele2x != null) {
            presets.add(ZoomPresetOption("2x", 2.0f, tele2x, 1.0f, isOptical = true))
        } else if (primary.maxZoomRatio >= 2.0f) {
            presets.add(ZoomPresetOption("2x", 2.0f, primary, 2.0f, isOptical = false))
        } else if (primary.maxZoomRatio >= 1.5f) {
            val z = ((primary.maxZoomRatio * 10f).roundToInt() / 10f).coerceAtMost(2.0f)
            presets.add(ZoomPresetOption(formatZoomValue(z), z, primary, z, isOptical = false))
        }

        // 5x Long Zoom (telephoto ~5x if present, else telephoto hybrid, else primary hardware zoom 5.0x)
        val tele5x = teleLenses.firstOrNull { it.relativeZoom >= 4.2f }
        val teleMid = teleLenses.lastOrNull { it.relativeZoom in 2.4f..4.19f }
        if (tele5x != null) {
            val relRatio = (5.0f / tele5x.relativeZoom).coerceIn(tele5x.minZoomRatio, tele5x.maxZoomRatio)
            presets.add(ZoomPresetOption("5x", 5.0f, tele5x, relRatio, isOptical = abs(relRatio - 1.0f) < 0.15f))
        } else if (teleMid != null && teleMid.relativeZoom * teleMid.maxZoomRatio >= 5.0f) {
            val relRatio = (5.0f / teleMid.relativeZoom).coerceIn(teleMid.minZoomRatio, teleMid.maxZoomRatio)
            presets.add(ZoomPresetOption("5x", 5.0f, teleMid, relRatio, isOptical = false))
        } else if (primary.maxZoomRatio >= 5.0f) {
            presets.add(ZoomPresetOption("5x", 5.0f, primary, 5.0f, isOptical = false))
        } else if (maxEff >= 3.0f) {
            val capped = (maxEff.toInt()).toFloat().coerceAtLeast(3.0f)
            if (presets.none { abs(it.displayZoom - capped) < 0.3f }) {
                presets.add(
                    ZoomPresetOption(
                        label = "${capped.toInt()}x",
                        displayZoom = capped,
                        targetLens = primary,
                        lensZoomRatio = capped.coerceIn(primary.minZoomRatio, primary.maxZoomRatio),
                        isOptical = false
                    )
                )
            }
        }

        return Triple(presets, minEff, maxEff)
    }

    fun formatZoomValue(zoom: Float): String {
        val rounded = (zoom * 10f).roundToInt() / 10f
        return if (abs(rounded - rounded.roundToInt()) < 0.05f) {
            "${rounded.roundToInt()}x"
        } else {
            String.format(Locale.US, "%.1fx", rounded)
        }
    }
}
