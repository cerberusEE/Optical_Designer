package com.example.optical_designer.model

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Wavelength helper class for optical spectrum rendering.
 * Supports wavelengths from vacuum UV to far LWIR (1 nm - 100 µm).
 * Uses CIE 1931 Color Matching Functions for visible spectrum (400 - 700 nm)
 * and light gray / neutral contrast gray for non-visible UV and IR wavelengths.
 */
data class Wavelength(
    val nm: Double
) {
    /**
     * Converts wavelength in nm to a perceived RGB Compose Color representation.
     * Evaluates CIE 1931 color matching functions for 400 - 700 nm, and light gray for UV/IR.
     */
    fun toColor(isDarkTheme: Boolean = true): Color {
        val wl = nm

        // Outside visible spectrum (vacuum UV < 400 nm or NIR/MWIR/LWIR > 700 nm):
        // Return light gray for dark theme, or neutral medium-dark gray for light theme
        if (wl !in 400.0..700.0) {
            return if (isDarkTheme) Color(0xFFB0BEC5) else Color(0xFF546E7A)
        }

        // Visible spectrum (400nm - 700nm): CIE 1931 Color Matching Functions (CMFs)
        val x = cieX(wl)
        val y = cieY(wl)
        val z = cieZ(wl)

        // Convert XYZ to linear sRGB via CIE D65 matrix
        var rLin =  3.2404542 * x - 1.5371385 * y - 0.4985314 * z
        var gLin = -0.9692660 * x + 1.8760108 * y + 0.0415560 * z
        var bLin =  0.0556434 * x - 0.2040259 * y + 1.0572252 * z

        // Normalize color so peak chromaticity component is 1.0
        val maxComp = maxOf(rLin, gLin, bLin, 0.0001)
        rLin = (rLin / maxComp).coerceIn(0.0, 1.0)
        gLin = (gLin / maxComp).coerceIn(0.0, 1.0)
        bLin = (bLin / maxComp).coerceIn(0.0, 1.0)

        // sRGB gamma correction (gamma ≈ 2.2)
        val gamma = 1.0 / 2.2
        var r = rLin.pow(gamma)
        var g = gLin.pow(gamma)
        var b = bLin.pow(gamma)

        // Adjust contrast slightly for light theme
        if (!isDarkTheme) {
            r *= 0.85
            g *= 0.85
            b *= 0.85
        }

        val red = (r.coerceIn(0.0, 1.0) * 255).roundToInt()
        val green = (g.coerceIn(0.0, 1.0) * 255).roundToInt()
        val blue = (b.coerceIn(0.0, 1.0) * 255).roundToInt()

        return Color(red, green, blue)
    }

    private fun gaussian(x: Double, alpha: Double, mu: Double, sigma1: Double, sigma2: Double): Double {
        val d = x - mu
        val sig = if (d < 0.0) sigma1 else sigma2
        return alpha * kotlin.math.exp(-0.5 * (d / sig) * (d / sig))
    }

    private fun cieX(wl: Double): Double {
        return gaussian(wl, 1.056, 599.8, 37.9, 31.0) +
               gaussian(wl, 0.362, 442.0, 16.0, 26.7) -
               gaussian(wl, 0.065, 501.1, 20.4, 26.2)
    }

    private fun cieY(wl: Double): Double {
        return gaussian(wl, 0.821, 568.8, 46.9, 40.5) +
               gaussian(wl, 0.286, 530.9, 16.3, 31.1)
    }

    private fun cieZ(wl: Double): Double {
        return gaussian(wl, 1.217, 437.0, 11.8, 36.0) +
               gaussian(wl, 0.681, 459.0, 26.0, 13.8)
    }
}

/**
 * Optical Glass material parameters with Thorlabs / Edmund Optics properties.
 */
data class GlassMaterial(
    val name: String,
    val nd: Double,
    val vd: Double,
    val surfaceReflectance: Double = 0.04, // Uncoated surface Fresnel reflection fraction
    val internalTransmissionPct: Double = 99.0 // Internal transmittance percentage
) {
    companion object {
        val N_BK7 = GlassMaterial("N-BK7 (Crown)", nd = 1.5168, vd = 64.17, surfaceReflectance = 0.04, internalTransmissionPct = 99.2)
        val FUSED_SILICA = GlassMaterial("Fused Silica (Quartz)", nd = 1.4585, vd = 67.8, surfaceReflectance = 0.035, internalTransmissionPct = 99.5)
        val GERMANIUM = GlassMaterial("Germanium (Ge)", nd = 4.0028, vd = 100.0, surfaceReflectance = 0.36, internalTransmissionPct = 95.0)
        val SILICON = GlassMaterial("Silicon (Si)", nd = 3.4223, vd = 90.0, surfaceReflectance = 0.30, internalTransmissionPct = 96.0)
        val ZNSE = GlassMaterial("Zinc Selenide (ZnSe)", nd = 2.4028, vd = 70.0, surfaceReflectance = 0.17, internalTransmissionPct = 98.0)
        val CAF2 = GlassMaterial("Calcium Fluoride (CaF2)", nd = 1.4338, vd = 95.2, surfaceReflectance = 0.032, internalTransmissionPct = 99.5)
        val SAPPHIRE = GlassMaterial("Sapphire (Al2O3)", nd = 1.7682, vd = 72.2, surfaceReflectance = 0.077, internalTransmissionPct = 98.5)
        val F2 = GlassMaterial("F2 (Flint)", nd = 1.6200, vd = 36.37, surfaceReflectance = 0.05, internalTransmissionPct = 98.5)
        val N_SF11 = GlassMaterial("N-SF11 (Dense Flint)", nd = 1.7847, vd = 25.76, surfaceReflectance = 0.079, internalTransmissionPct = 97.0)
        val ACRYLIC = GlassMaterial("Acrylic (PMMA)", nd = 1.4910, vd = 57.4, surfaceReflectance = 0.039, internalTransmissionPct = 98.0)

        val PRESETS = listOf(
            N_BK7,
            FUSED_SILICA,
            GERMANIUM,
            SILICON,
            ZNSE,
            CAF2,
            SAPPHIRE,
            F2,
            N_SF11,
            ACRYLIC
        )
    }

    /**
     * Calculates wavelength-dependent internal transmission percentage for this material type.
     * Models physical UV & IR absorption cutoffs and passband limits.
     */
    fun internalTransmissionAtWavelength(cwlNm: Double): Double {
        if (cwlNm <= 0.0) return internalTransmissionPct
        val (minWl, maxWl, transitionWidth) = when (this.name) {
            FUSED_SILICA.name -> Triple(180.0, 2500.0, 20.0)
            GERMANIUM.name -> Triple(1800.0, 14000.0, 100.0)
            SILICON.name -> Triple(1100.0, 6000.0, 50.0)
            ZNSE.name -> Triple(600.0, 20000.0, 40.0)
            CAF2.name -> Triple(180.0, 8000.0, 30.0)
            SAPPHIRE.name -> Triple(200.0, 5000.0, 30.0)
            F2.name -> Triple(370.0, 2200.0, 25.0)
            N_SF11.name -> Triple(380.0, 2500.0, 25.0)
            ACRYLIC.name -> Triple(380.0, 1100.0, 20.0)
            else -> Triple(350.0, 2000.0, 30.0) // Default N-BK7
        }

        return when {
            cwlNm < minWl -> {
                val delta = minWl - cwlNm
                (internalTransmissionPct * kotlin.math.exp(- (delta * delta) / (2.0 * transitionWidth * transitionWidth))).coerceAtLeast(0.0)
            }
            cwlNm > maxWl -> {
                val delta = cwlNm - maxWl
                (internalTransmissionPct * kotlin.math.exp(- (delta * delta) / (2.0 * transitionWidth * transitionWidth))).coerceAtLeast(0.0)
            }
            else -> internalTransmissionPct
        }
    }
}

enum class LightSpreadDistribution(val displayName: String) {
    LAMBERTIAN("Lambertian (Cos θ)"),
    GAUSSIAN("Gaussian (TEM00)"),
    UNIFORM("Uniform (Flat-top)"),
    ISOTROPIC("Isotropic (Point)");

    companion object {
        fun defaultForSourceType(type: SourceType): LightSpreadDistribution = when (type) {
            SourceType.LASER_DIODE, SourceType.COLLIMATED -> GAUSSIAN
            SourceType.POINT_SOURCE -> ISOTROPIC
            SourceType.LED, SourceType.CUSTOM -> LAMBERTIAN
        }
    }
}

enum class SourceType(val displayName: String) {
    LED("Luminus SST-20-WS White LED"),
    COLLIMATED("Thorlabs CPS635 Collimated Laser"),
    CUSTOM("Custom"),
    LASER_DIODE("Laser Diode"),
    POINT_SOURCE("Point Source")
}

data class LightSourcePreset(
    val name: String,
    val description: String,
    val source: LightSource
)

object LightSourcePresets {
    val LUMINUS_SST20 = LightSourcePreset(
        name = "Luminus SST-20-WS White LED",
        description = "Monolithic 1x1 mm high power white LED, 120° viewing angle, 1.0W radiant flux",
        source = LightSource(
            id = "preset_sst20",
            name = "Luminus SST-20-WS White LED",
            sourceType = SourceType.LED,
            cwlNm = 450.0,
            opticalPowerW = 1.0,
            divergenceXDeg = 120.0,
            divergenceYDeg = 120.0,
            emitterWidthMm = 1.0,
            emitterHeightMm = 1.0
        )
    )

    val THORLABS_CPS635 = LightSourcePreset(
        name = "Thorlabs CPS635 Collimated Laser",
        description = "Red 635nm 4.5mW collimated laser module, 3.8x1.5mm beam size",
        source = LightSource(
            id = "preset_cps635",
            name = "Thorlabs CPS635 Collimated Laser",
            sourceType = SourceType.COLLIMATED,
            cwlNm = 635.0,
            opticalPowerW = 0.0045,
            divergenceXDeg = 0.046,
            divergenceYDeg = 0.034,
            emitterWidthMm = 3.8,
            emitterHeightMm = 1.5
        )
    )

    val CREE_XPEBGR = LightSourcePreset(
        name = "XPEBGR green led",
        description = "Cree XLamp XP-E2 525nm Green LED (XPEBGR-L1-0000-00G03), 130° viewing angle, 0.35W radiant flux",
        source = LightSource(
            id = "preset_xpebgr",
            name = "XPEBGR green led",
            sourceType = SourceType.LED,
            cwlNm = 525.0,
            opticalPowerW = 0.35,
            divergenceXDeg = 130.0,
            divergenceYDeg = 130.0,
            emitterWidthMm = 1.0,
            emitterHeightMm = 1.0
        )
    )

    val CUSTOM = LightSourcePreset(
        name = "Custom",
        description = "User-defined light source with 0 default parameters",
        source = LightSource(
            id = "preset_custom",
            name = "Custom Light Source",
            sourceType = SourceType.CUSTOM,
            cwlNm = 0.0,
            opticalPowerW = 0.0,
            divergenceXDeg = 0.0,
            divergenceYDeg = 0.0,
            emitterWidthMm = 0.0,
            emitterHeightMm = 0.0
        )
    )

    /** Dynamic list of all available default light source presets */
    val ALL_PRESETS: List<LightSourcePreset> = listOf(
        LUMINUS_SST20,
        CREE_XPEBGR,
        THORLABS_CPS635,
        CUSTOM
    )
}

data class LightSource(
    val id: String = "light_source",
    val name: String = "Light Source",
    val sourceType: SourceType = SourceType.LED,
    val distribution: LightSpreadDistribution = LightSpreadDistribution.defaultForSourceType(sourceType),
    val cwlNm: Double = 520.0,         // Center Wavelength in nm
    val opticalPowerW: Double = 1.0,   // Total source radiant flux / power in Watts
    val divergenceXDeg: Double = 30.0,   // Full angle X divergence in deg (optional 2-axis)
    val divergenceYDeg: Double = 30.0,   // Full angle Y divergence in deg (for 2-axis)
    val emitterWidthMm: Double = 1.0,    // Emitter X dimension in mm
    val emitterHeightMm: Double = 1.0,   // Emitter Y dimension in mm
    val positionZMm: Double = 0.0        // Z location on optical axis
) {
    companion object {
        fun defaultForType(
            type: SourceType,
            id: String = "light_source",
            positionZMm: Double = 0.0
        ): LightSource {
            val matchedPreset = LightSourcePresets.ALL_PRESETS.firstOrNull { it.source.sourceType == type }
            val template = matchedPreset?.source ?: when (type) {
                SourceType.LASER_DIODE -> LightSource(
                    id = id,
                    name = "635nm Red Laser Diode",
                    sourceType = SourceType.LASER_DIODE,
                    distribution = LightSpreadDistribution.GAUSSIAN,
                    cwlNm = 635.0,
                    opticalPowerW = 0.005,
                    divergenceXDeg = 30.0,
                    divergenceYDeg = 12.0,
                    emitterWidthMm = 0.1,
                    emitterHeightMm = 0.1
                )
                SourceType.POINT_SOURCE -> LightSource(
                    id = id,
                    name = "Point Source",
                    sourceType = SourceType.POINT_SOURCE,
                    distribution = LightSpreadDistribution.ISOTROPIC,
                    cwlNm = 520.0,
                    opticalPowerW = 0.1,
                    divergenceXDeg = 30.0,
                    divergenceYDeg = 30.0,
                    emitterWidthMm = 0.01,
                    emitterHeightMm = 0.01
                )
                else -> LightSourcePresets.CUSTOM.source
            }
            return template.copy(id = id, positionZMm = positionZMm)
        }
    }
}

enum class OpticalElementType(val displayName: String) {
    PLANO_CONVEX("Plano-Convex Lens"),
    PLANO_CONCAVE("Plano-Concave Lens"),
    BICONVEX("Biconvex Lens"),
    APERTURE_STOP("Aperture Stop / Iris"),
    DETECTOR("Detector Screen")
}

enum class LensOrientation(val displayName: String) {
    CURVED_FACE_LEFT("Curved Face Left"),
    FLAT_FACE_LEFT("Flat Face Left");

    companion object {
        fun fromBoolean(isFlipped: Boolean): LensOrientation =
            if (isFlipped) FLAT_FACE_LEFT else CURVED_FACE_LEFT
    }
}

data class OpticalElement(
    val id: String,
    val name: String,
    val type: OpticalElementType,
    val positionZMm: Double,
    val clearApertureMm: Double, // Diameter / clear height in mm
    val focalLengthMm: Double = 50.0, // Nominal focal length in mm
    val explicitThicknessMm: Double? = null, // Optional explicit thickness override
    val material: GlassMaterial = GlassMaterial.N_BK7,
    val isCoated: Boolean = false, // Checkbox for AR coated optics / custom transmission override
    val customTransmissionPct: Double = 99.0, // Manual transmission entry percentage when coated
    val orientation: LensOrientation = LensOrientation.CURVED_FACE_LEFT, // Explicit lens surface orientation
    val enabled: Boolean = true
) {
    /** Helper property for backward compatibility */
    val isFlipped: Boolean
        get() = orientation == LensOrientation.FLAT_FACE_LEFT
    /**
     * Calculates center thickness automatically assuming a spherical lens with given focal length, aperture, and glass refractive index.
     */
    val thicknessMm: Double
        get() = explicitThicknessMm ?: calculateLensThickness(type, focalLengthMm, clearApertureMm, material.nd)

    /**
     * Calculates net optical throughput transmission fraction for this element at a given wavelength.
     */
    fun effectiveTransmissionFraction(cwlNm: Double = 520.0): Double {
        if (!enabled) return 1.0
        if (type == OpticalElementType.DETECTOR || type == OpticalElementType.APERTURE_STOP) return 1.0
        if (isCoated) return (customTransmissionPct / 100.0).coerceIn(0.0, 1.0)

        val spectralInternalPct = material.internalTransmissionAtWavelength(cwlNm)
        val surfaceLoss = (1.0 - material.surfaceReflectance * 2.0).coerceIn(0.0, 1.0)
        val internalTrans = (spectralInternalPct / 100.0).coerceIn(0.0, 1.0)
        return surfaceLoss * internalTrans
    }

    val effectiveTransmissionFraction: Double
        get() = effectiveTransmissionFraction(520.0)
}

/**
 * Calculates center thickness (mm) for spherical optics based on lens maker equation and sagitta.
 */
fun calculateLensThickness(
    type: OpticalElementType,
    focalLengthMm: Double,
    clearApertureMm: Double,
    nd: Double
): Double {
    val minEdgeThicknessMm = 2.0
    val y = clearApertureMm / 2.0

    return when (type) {
        OpticalElementType.PLANO_CONVEX -> {
            if (focalLengthMm <= 0.0 || nd <= 1.0) {
                minEdgeThicknessMm
            } else {
                val r = abs(focalLengthMm) * (nd - 1.0)
                val effectiveR = max(r, y * 1.001)
                val sag = effectiveR - sqrt(effectiveR * effectiveR - y * y)
                (sag + minEdgeThicknessMm).coerceIn(1.0, 100.0)
            }
        }
        OpticalElementType.PLANO_CONCAVE -> {
            if (focalLengthMm == 0.0 || nd <= 1.0) {
                minEdgeThicknessMm
            } else {
                val r = abs(focalLengthMm) * (nd - 1.0)
                val effectiveR = max(r, y * 1.001)
                val sag = effectiveR - sqrt(effectiveR * effectiveR - y * y)
                (sag + minEdgeThicknessMm).coerceIn(1.0, 100.0)
            }
        }
        OpticalElementType.BICONVEX -> {
            if (focalLengthMm <= 0.0 || nd <= 1.0) {
                minEdgeThicknessMm
            } else {
                val r = 2.0 * abs(focalLengthMm) * (nd - 1.0)
                val effectiveR = max(r, y * 1.001)
                val sag = effectiveR - sqrt(effectiveR * effectiveR - y * y)
                (2.0 * sag + minEdgeThicknessMm).coerceIn(1.0, 100.0)
            }
        }
        OpticalElementType.APERTURE_STOP -> 1.0
        OpticalElementType.DETECTOR -> 1.0
    }
}
