package com.example.optical_designer.engine

import androidx.compose.ui.graphics.Color
import com.example.optical_designer.model.LightSource
import com.example.optical_designer.model.OpticalElement
import com.example.optical_designer.model.OpticalElementType
import com.example.optical_designer.model.Wavelength
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Segment representing the monochromatic beam envelope between two Z coordinates.
 */
data class BeamSegment(
    val startZ: Double,
    val endZ: Double,
    val startTopY: Double,
    val startBottomY: Double,
    val endTopY: Double,
    val endBottomY: Double,
    val isClipped: Boolean = false,
    val color: Color = Color.Green
)

data class DetectorAnalysisResult(
    val detectorName: String,
    val detectorZMm: Double,
    val detectorApertureMm: Double,
    val spotDiameterMm: Double, // Reported EE90 spot diameter
    val landedPowerW: Double,
    val arrivingPowerW: Double,
    val opticalEfficiencyPct: Double,
    val encircledPowerPct: Double,
    val spilloverLossPct: Double,
    val apertureFillPct: Double,
    val integratedIrradianceWm2: Double,
    val integratedIrradiancemWcm2: Double,
    val peakIrradianceWm2: Double,
    val bestFocusZMm: Double? = null,
    val ee50DiameterMm: Double = 0.0,
    val ee80DiameterMm: Double = 0.0,
    val ee90DiameterMm: Double = 0.0,
    val ee95DiameterMm: Double = 0.0
)

data class AnalyticalOpticsResult(
    val beamSegments: List<BeamSegment>,
    val opticalEfficiencyPct: Double,
    val geometricCollectionPct: Double,
    val croppedLossPct: Double,
    val fresnelTransmissionPct: Double,
    val reflectionLossPct: Double,
    val inputDivergenceDeg: Double,
    val outputDivergenceDeg: Double,
    val spotDiameterAtDetectorMm: Double, // Reported EE90 spot diameter
    val focalDistanceMm: Double,
    val sphericalAberrationMm: Double,
    val sourcePowerW: Double = 1.0,
    val outputPowerW: Double = 0.24,
    val outputSolidAngleSr: Double = 0.0,
    val radiantIntensityWsr: Double = 0.0,
    val detectorResult: DetectorAnalysisResult? = null,
    val ee50DiameterMm: Double = 0.0,
    val ee80DiameterMm: Double = 0.0,
    val ee90DiameterMm: Double = 0.0,
    val ee95DiameterMm: Double = 0.0,
    val exitZMm: Double = 0.0,
    val finalRays: List<OpticalRay> = emptyList()
)

data class IrradianceAtRangeResult(
    val targetZMm: Double,
    val spotDiameterMm: Double,
    val spotAreaM2: Double,
    val irradianceWm2: Double,
    val irradiancemWcm2: Double,
    val ee50DiameterMm: Double = 0.0,
    val ee80DiameterMm: Double = 0.0,
    val ee90DiameterMm: Double = 0.0
)

/**
 * Paraxial Ray representation for matrix optics and ray bundle tracing.
 * @param y Transverse height from optical axis in mm
 * @param u Ray slope dy/dz = tan(theta)
 * @param y0 Initial source origin height in mm
 * @param isBlocked Whether this ray has been clipped/blocked by an aperture stop
 */
data class OpticalRay(
    var y: Double,
    var u: Double,
    val y0: Double,
    val u0: Double = u,
    val weight: Double = 1.0,
    var isBlocked: Boolean = false
)

private data class LensPrescription(
    val r1: Double,             // Radius of surface 1 in mm (Double.POSITIVE_INFINITY for flat)
    val r2: Double,             // Radius of surface 2 in mm (Double.POSITIVE_INFINITY for flat)
    val n1: Double = 1.0,       // Medium index before surface 1
    val nGlass: Double,         // Glass index of lens
    val n3: Double = 1.0,       // Medium index after surface 2
    val isDoublet: Boolean = false,
    val rInt: Double = Double.POSITIVE_INFINITY, // Cemented surface radius
    val nFlint: Double = 1.62,   // Flint glass index
    val crownThickness: Double = 0.0,
    val flintThickness: Double = 0.0
)

private data class EncircledEnergyResult(
    val ee50RadiusMm: Double,
    val ee80RadiusMm: Double,
    val ee90RadiusMm: Double,
    val ee95RadiusMm: Double,
    val ee90DiameterMm: Double,
    val maxRadiusMm: Double
)

private object Sobol2D {
    private fun vanDerCorput(index: Int, base: Int): Double {
        var i = index + 1
        var f = 1.0 / base
        var v = 0.0
        while (i > 0) {
            v += (i % base) * f
            f /= base
            i /= base
        }
        return v
    }

    fun sample(index: Int): Pair<Double, Double> {
        val s1 = vanDerCorput(index, 2)
        val s2 = vanDerCorput(index, 3)
        val tY = -1.0 + 2.0 * s1
        val tTheta = -1.0 + 2.0 * s2
        return Pair(tY, tTheta)
    }
}

object AnalyticalOpticsEngine {

    private fun calculateEncircledEnergy(bundle: List<OpticalRay>): EncircledEnergyResult {
        val unblocked = bundle.filter { !it.isBlocked }
        if (unblocked.isEmpty()) {
            return EncircledEnergyResult(0.0, 0.0, 0.0, 0.0, 0.0, 0.0)
        }

        val sorted = unblocked.sortedBy { abs(it.y) }
        val totalWeight = sorted.sumOf { it.weight }.coerceAtLeast(1e-12)

        fun radiusAtFraction(fraction: Double): Double {
            val targetWeight = totalWeight * fraction
            var accum = 0.0
            for (i in sorted.indices) {
                val r = abs(sorted[i].y)
                accum += sorted[i].weight
                if (accum >= targetWeight) {
                    if (i > 0) {
                        val rPrev = abs(sorted[i - 1].y)
                        val accumPrev = accum - sorted[i].weight
                        val dWeight = sorted[i].weight
                        if (dWeight > 1e-12) {
                            val t = (targetWeight - accumPrev) / dWeight
                            return rPrev + t * (r - rPrev)
                        }
                    } else {
                        if (sorted[0].weight > 1e-12) {
                            return r * (targetWeight / sorted[0].weight)
                        }
                    }
                    return r
                }
            }
            return abs(sorted.last().y)
        }

        val r50 = radiusAtFraction(0.50)
        val r80 = radiusAtFraction(0.80)
        val r90 = radiusAtFraction(0.90)
        val r95 = radiusAtFraction(0.95)
        val rMax = abs(sorted.last().y)

        return EncircledEnergyResult(
            ee50RadiusMm = r50,
            ee80RadiusMm = r80,
            ee90RadiusMm = r90,
            ee95RadiusMm = r95,
            ee90DiameterMm = r90 * 2.0,
            maxRadiusMm = rMax
        )
    }

    private fun getLensPrescription(elem: OpticalElement): LensPrescription {
        val f = elem.focalLengthMm
        val fAbs = abs(f)
        val nd = elem.material.nd
        val thickness = elem.thicknessMm

        return when (elem.type) {
            OpticalElementType.PLANO_CONVEX -> {
                val r = fAbs * (nd - 1.0)
                if (f >= 0.0) {
                    if (elem.orientation == com.example.optical_designer.model.LensOrientation.CURVED_FACE_LEFT) {
                        // Curved face facing left at zFront (R1 = +r > 0), flat back face facing right at zBack (R2 = inf)
                        LensPrescription(
                            r1 = r,
                            r2 = Double.POSITIVE_INFINITY,
                            nGlass = nd
                        )
                    } else {
                        // Flat face facing left at zFront (R1 = inf), convex back face facing right at zBack (R2 = -r < 0)
                        LensPrescription(
                            r1 = Double.POSITIVE_INFINITY,
                            r2 = -r,
                            nGlass = nd
                        )
                    }
                } else {
                    // Negative focal length (Plano-Concave)
                    if (elem.orientation == com.example.optical_designer.model.LensOrientation.CURVED_FACE_LEFT) {
                        // Concave face facing left at zFront (R1 = -r < 0), flat back face facing right at zBack (R2 = inf)
                        LensPrescription(
                            r1 = -r,
                            r2 = Double.POSITIVE_INFINITY,
                            nGlass = nd
                        )
                    } else {
                        // Flat face facing left at zFront (R1 = inf), concave back face facing right at zBack (R2 = +r > 0)
                        LensPrescription(
                            r1 = Double.POSITIVE_INFINITY,
                            r2 = r,
                            nGlass = nd
                        )
                    }
                }
            }
            OpticalElementType.BICONVEX -> {
                val disc = 1.0 - thickness / (nd * fAbs)
                val r = if (disc > 0.0 && fAbs > 0.0) {
                    fAbs * (nd - 1.0) * (1.0 + sqrt(disc))
                } else {
                    2.0 * fAbs * (nd - 1.0)
                }

                if (f >= 0.0) {
                    LensPrescription(
                        r1 = r,
                        r2 = -r,
                        nGlass = nd
                    )
                } else {
                    // Biconcave
                    LensPrescription(
                        r1 = -r,
                        r2 = r,
                        nGlass = nd
                    )
                }
            }
            OpticalElementType.PARABOLIC_MIRROR,
            OpticalElementType.APERTURE_STOP,
            OpticalElementType.DETECTOR -> {
                LensPrescription(
                    r1 = Double.POSITIVE_INFINITY,
                    r2 = Double.POSITIVE_INFINITY,
                    nGlass = 1.0
                )
            }
        }
    }

    /**
     * Detector-plane radial histogram binning & cumulative power reconstruction.
     * 1. Constructs M uniform concentric radial histogram bins [r_{b-1}, r_b].
     * 2. Accumulates ray weights directly into histogram bins based on ray landing radius r_i = |y_i|.
     * 3. Evaluates detector landed power by summing histogram bins.
     * 100% derived from actual traced ray hits without 1D CDF sorting or assumed beam shapes.
     */
    private fun aperturePowerFraction(
        rays: List<OpticalRay>,
        radiusMm: Double
    ): Double {
        val unblocked = rays.filter { !it.isBlocked }
        if (unblocked.isEmpty() || radiusMm <= 0.0) return 0.0

        val maxRadius = unblocked.maxOf { abs(it.y) }
        val totalWeight = unblocked.sumOf { it.weight }
        if (totalWeight <= 1e-12 || maxRadius <= 1e-12) return totalWeight

        if (radiusMm >= maxRadius) return totalWeight

        // Construct 200 uniform concentric radial histogram bins up to maxRadius
        val binCount = 200
        val dr = maxRadius / binCount
        val histogram = DoubleArray(binCount)

        // Accumulate ray weights directly into radial histogram bins
        for (ray in unblocked) {
            val r = abs(ray.y)
            val bin = (r / dr).toInt().coerceIn(0, binCount - 1)
            histogram[bin] += ray.weight
        }

        // Evaluate detector power by summing histogram bins covering [0, radiusMm]
        val targetBinFloat = radiusMm / dr

        if (targetBinFloat <= 1.0) {
            // Detector is inside central 2D radial bin [0, dr]: 2D circular area scaling P(r) = bin0 * (r / dr)^2
            return (histogram[0] * targetBinFloat * targetBinFloat).coerceAtMost(totalWeight)
        }

        val fullBins = targetBinFloat.toInt().coerceIn(0, binCount - 1)
        val fracInBin = targetBinFloat - fullBins

        var landedWeight = 0.0
        for (b in 0 until fullBins) {
            landedWeight += histogram[b]
        }
        if (fullBins < binCount) {
            landedWeight += histogram[fullBins] * fracInBin.coerceIn(0.0, 1.0)
        }

        return landedWeight.coerceAtMost(totalWeight)
    }

    /**
     * Calculates output beam divergence as the 90% encircled angular spread (EE90 power divergence).
     * Works for arbitrary non-Gaussian sources (LEDs, Laser Diodes, Flat-Tops, etc.).
     */
    private fun calculateEE90DivergenceDeg(rays: List<OpticalRay>): Double {
        val unblocked = rays.filter { !it.isBlocked }
        if (unblocked.isEmpty()) return 0.0

        val sorted = unblocked.sortedBy { abs(atan(it.u)) }
        val totalWeight = sorted.sumOf { it.weight }.coerceAtLeast(1e-12)

        var accum = 0.0
        val target = totalWeight * 0.90

        for (i in sorted.indices) {
            val ray = sorted[i]
            accum += ray.weight
            if (accum >= target) {
                val uCurr = abs(atan(ray.u))
                if (i > 0) {
                    val uPrev = abs(atan(sorted[i - 1].u))
                    val accumPrev = accum - ray.weight
                    val dW = ray.weight
                    if (dW > 1e-12) {
                        val t = (target - accumPrev) / dW
                        val halfAngleRad = uPrev + t * (uCurr - uPrev)
                        return (2.0 * halfAngleRad * 180.0 / kotlin.math.PI).coerceAtLeast(0.0)
                    }
                }
                return (2.0 * uCurr * 180.0 / kotlin.math.PI).coerceAtLeast(0.0)
            }
        }
        return (2.0 * abs(atan(sorted.last().u)) * 180.0 / kotlin.math.PI).coerceAtLeast(0.0)
    }

    private fun refractSurface(ray: OpticalRay, nBefore: Double, nAfter: Double, radius: Double) {
        if (ray.isBlocked) return
        val ratio = nBefore / nAfter
        if (radius.isInfinite() || radius == 0.0) {
            // Paraxial Snell's law refraction at flat surface: u_after = (nBefore / nAfter) * u_before
            ray.u *= ratio
        } else {
            // Paraxial Snell's law refraction matrix at curved surface:
            // u_after = (nBefore / nAfter) * u_before - ((nAfter - nBefore) / (nAfter * radius)) * y
            val powerCoeff = (nAfter - nBefore) / (nAfter * radius)
            ray.u = ratio * ray.u - powerCoeff * ray.y
        }
    }

    /**
     * Physics-based Analytical Engine for multi-lens optical systems.
     * Uses ABCD Matrix Ray Tracing (surface refractions and internal glass propagation)
     * and aperture-filtered ray bundle tracing to support any arbitrary combination of optical elements,
     * thickness, curvatures, orientations, and relative distances.
     */
    /**
     * Physics-based Analytical Engine for multi-lens optical systems.
     * Performs a 3-pass mechanical tolerance ensemble average (-0.1mm, 0.0mm, +0.1mm)
     * on the first lens to smooth out high-order grid jitter across all system metrics.
     */
    fun calculateSystem(
        source: LightSource,
        elements: List<OpticalElement>,
        maxViewportZ: Double = 300.0
    ): AnalyticalOpticsResult {
        val firstLens = elements.filter { it.enabled && it.type != OpticalElementType.DETECTOR && it.type != OpticalElementType.APERTURE_STOP }
            .minByOrNull { it.positionZMm }

        if (firstLens == null) {
            return calculateSystemSinglePass(source, elements, maxViewportZ)
        }

        val offsets = doubleArrayOf(-0.1, 0.0, +0.1)
        val results = offsets.map { offset ->
            val minZAllowed = source.positionZMm + 0.001
            val shiftedElements = elements.map { elem ->
                if (elem.id == firstLens.id) {
                    elem.copy(positionZMm = max(minZAllowed, elem.positionZMm + offset))
                } else {
                    elem
                }
            }
            calculateSystemSinglePass(source, shiftedElements, maxViewportZ)
        }

        val r0 = results[0]
        val r1 = results[1] // nominal (0.0 offset)
        val r2 = results[2]

        val avgOptEff = (r0.opticalEfficiencyPct + r1.opticalEfficiencyPct + r2.opticalEfficiencyPct) / 3.0
        val avgGeomColl = (r0.geometricCollectionPct + r1.geometricCollectionPct + r2.geometricCollectionPct) / 3.0
        val avgCroppedLoss = (r0.croppedLossPct + r1.croppedLossPct + r2.croppedLossPct) / 3.0
        val avgFresnelTrans = (r0.fresnelTransmissionPct + r1.fresnelTransmissionPct + r2.fresnelTransmissionPct) / 3.0
        val avgReflectLoss = (r0.reflectionLossPct + r1.reflectionLossPct + r2.reflectionLossPct) / 3.0
        val avgOutDiv = (r0.outputDivergenceDeg + r1.outputDivergenceDeg + r2.outputDivergenceDeg) / 3.0
        val avgSpotDiamDet = (r0.spotDiameterAtDetectorMm + r1.spotDiameterAtDetectorMm + r2.spotDiameterAtDetectorMm) / 3.0
        val avgFocalDist = (r0.focalDistanceMm + r1.focalDistanceMm + r2.focalDistanceMm) / 3.0
        val avgOutPower = (r0.outputPowerW + r1.outputPowerW + r2.outputPowerW) / 3.0
        val avgOutSolidAngle = (r0.outputSolidAngleSr + r1.outputSolidAngleSr + r2.outputSolidAngleSr) / 3.0
        val avgRadiantIntensity = (r0.radiantIntensityWsr + r1.radiantIntensityWsr + r2.radiantIntensityWsr) / 3.0
        val avgEE50 = (r0.ee50DiameterMm + r1.ee50DiameterMm + r2.ee50DiameterMm) / 3.0
        val avgEE80 = (r0.ee80DiameterMm + r1.ee80DiameterMm + r2.ee80DiameterMm) / 3.0
        val avgEE90 = (r0.ee90DiameterMm + r1.ee90DiameterMm + r2.ee90DiameterMm) / 3.0
        val avgEE95 = (r0.ee95DiameterMm + r1.ee95DiameterMm + r2.ee95DiameterMm) / 3.0

        val avgDetectorResult = if (r1.detectorResult != null && results.all { it.detectorResult != null }) {
            val d0 = results[0].detectorResult!!
            val d1 = results[1].detectorResult!!
            val d2 = results[2].detectorResult!!
            DetectorAnalysisResult(
                detectorName = d1.detectorName,
                detectorZMm = d1.detectorZMm,
                detectorApertureMm = d1.detectorApertureMm,
                spotDiameterMm = (d0.spotDiameterMm + d1.spotDiameterMm + d2.spotDiameterMm) / 3.0,
                landedPowerW = (d0.landedPowerW + d1.landedPowerW + d2.landedPowerW) / 3.0,
                arrivingPowerW = (d0.arrivingPowerW + d1.arrivingPowerW + d2.arrivingPowerW) / 3.0,
                opticalEfficiencyPct = (d0.opticalEfficiencyPct + d1.opticalEfficiencyPct + d2.opticalEfficiencyPct) / 3.0,
                encircledPowerPct = (d0.encircledPowerPct + d1.encircledPowerPct + d2.encircledPowerPct) / 3.0,
                spilloverLossPct = (d0.spilloverLossPct + d1.spilloverLossPct + d2.spilloverLossPct) / 3.0,
                apertureFillPct = (d0.apertureFillPct + d1.apertureFillPct + d2.apertureFillPct) / 3.0,
                integratedIrradianceWm2 = (d0.integratedIrradianceWm2 + d1.integratedIrradianceWm2 + d2.integratedIrradianceWm2) / 3.0,
                integratedIrradiancemWcm2 = (d0.integratedIrradiancemWcm2 + d1.integratedIrradiancemWcm2 + d2.integratedIrradiancemWcm2) / 3.0,
                peakIrradianceWm2 = (d0.peakIrradianceWm2 + d1.peakIrradianceWm2 + d2.peakIrradianceWm2) / 3.0,
                bestFocusZMm = d1.bestFocusZMm,
                ee50DiameterMm = (d0.ee50DiameterMm + d1.ee50DiameterMm + d2.ee50DiameterMm) / 3.0,
                ee80DiameterMm = (d0.ee80DiameterMm + d1.ee80DiameterMm + d2.ee80DiameterMm) / 3.0,
                ee90DiameterMm = (d0.ee90DiameterMm + d1.ee90DiameterMm + d2.ee90DiameterMm) / 3.0,
                ee95DiameterMm = (d0.ee95DiameterMm + d1.ee95DiameterMm + d2.ee95DiameterMm) / 3.0
            )
        } else {
            r1.detectorResult
        }

        return r1.copy(
            opticalEfficiencyPct = avgOptEff,
            geometricCollectionPct = avgGeomColl,
            croppedLossPct = avgCroppedLoss,
            fresnelTransmissionPct = avgFresnelTrans,
            reflectionLossPct = avgReflectLoss,
            outputDivergenceDeg = avgOutDiv,
            spotDiameterAtDetectorMm = avgSpotDiamDet,
            focalDistanceMm = avgFocalDist,
            outputPowerW = avgOutPower,
            outputSolidAngleSr = avgOutSolidAngle,
            radiantIntensityWsr = avgRadiantIntensity,
            detectorResult = avgDetectorResult,
            ee50DiameterMm = avgEE50,
            ee80DiameterMm = avgEE80,
            ee90DiameterMm = avgEE90,
            ee95DiameterMm = avgEE95
        )
    }

    private fun calculateSystemSinglePass(
        source: LightSource,
        elements: List<OpticalElement>,
        maxViewportZ: Double = 300.0
    ): AnalyticalOpticsResult {
        val activeElements = elements.filter { it.enabled }.sortedBy { it.positionZMm }
        val sourceColor = Wavelength(source.cwlNm).toColor()

        val divHalfRad = (source.divergenceYDeg * kotlin.math.PI / 360.0)
        val initialSlope = tan(divHalfRad)
        val emitterHalfHeight = max(0.001, source.emitterHeightMm / 2.0)

        // 2D Sobol Quasi-Monte Carlo phase-space ray generation
        // Angular sampling increased by 4x, Spatial sampling reduced by 1.5x
        val totalRayCount = when (source.sourceType) {
            com.example.optical_designer.model.SourceType.COLLIMATED,
            com.example.optical_designer.model.SourceType.LASER_DIODE -> 26404 // 41 spatial * 644 angular
            else -> 13736 // 34 spatial * 404 angular
        }

        val deltaThetaHalf = (divHalfRad / sqrt(totalRayCount.toDouble())).coerceAtLeast(1e-6)
        val rawRays = mutableListOf<OpticalRay>()

        for (k in 0 until totalRayCount) {
            val (tY, tTheta) = Sobol2D.sample(k)

            val y0 = tY * emitterHalfHeight
            val theta = tTheta * divHalfRad
            val u0 = tan(theta)

            val theta1 = theta - deltaThetaHalf
            val theta2 = theta + deltaThetaHalf

            val wSpatial = when (source.sourceType) {
                com.example.optical_designer.model.SourceType.LASER_DIODE,
                com.example.optical_designer.model.SourceType.COLLIMATED -> {
                    kotlin.math.exp(-2.0 * tY * tY)
                }
                com.example.optical_designer.model.SourceType.LED,
                com.example.optical_designer.model.SourceType.POINT_SOURCE -> {
                    1.0
                }
            }

            val wAngular = when (source.sourceType) {
                com.example.optical_designer.model.SourceType.LASER_DIODE,
                com.example.optical_designer.model.SourceType.COLLIMATED -> {
                    val refHalfRad = max(1e-6, divHalfRad)
                    kotlin.math.exp(-2.0 * (theta / refHalfRad).pow(2))
                }
                com.example.optical_designer.model.SourceType.LED -> {
                    if (theta1 < 0.0 && theta2 > 0.0) {
                        0.5 * (kotlin.math.sin(theta1) * kotlin.math.sin(theta1) + kotlin.math.sin(theta2) * kotlin.math.sin(theta2))
                    } else {
                        0.5 * abs(kotlin.math.sin(theta2) * kotlin.math.sin(theta2) - kotlin.math.sin(theta1) * kotlin.math.sin(theta1))
                    }
                }
                com.example.optical_designer.model.SourceType.POINT_SOURCE -> {
                    if (theta1 < 0.0 && theta2 > 0.0) {
                        (1.0 - cos(theta1)) + (1.0 - cos(theta2))
                    } else {
                        abs(cos(theta1) - cos(theta2))
                    }
                }
            }

            val rawWeight = wSpatial * wAngular
            rawRays.add(
                OpticalRay(
                    y = y0,
                    u = u0,
                    y0 = y0,
                    u0 = u0,
                    weight = rawWeight,
                    isBlocked = false
                )
            )
        }

        val totalInitialWeight = rawRays.sumOf { it.weight }.coerceAtLeast(1e-12)
        val rayBundle = rawRays.map { ray ->
            OpticalRay(
                y = ray.y,
                u = ray.u,
                y0 = ray.y0,
                u0 = ray.u0,
                weight = ray.weight / totalInitialWeight,
                isBlocked = ray.isBlocked
            )
        }.toMutableList()

        var currentZ = source.positionZMm
        var geometricCollectionFraction = 1.0
        var fresnelTransmissionFraction = 1.0

        val segments = mutableListOf<BeamSegment>()
        var detectorAnalysisResult: DetectorAnalysisResult? = null
        var lastWaistZMm: Double? = null

        // Trace ray bundle through active optical elements using ABCD surface & glass propagation
        for (elem in activeElements) {
            val thickness = elem.thicknessMm
            val zElem = elem.positionZMm
            val zFront = if (elem.type == OpticalElementType.PLANO_CONVEX) {
                max(currentZ, zElem)
            } else {
                max(currentZ, zElem - thickness / 2.0)
            }
            val zBack = if (elem.type == OpticalElementType.PLANO_CONVEX) {
                max(zFront + 0.01, zElem + thickness)
            } else {
                max(zFront + 0.01, zElem + thickness / 2.0)
            }

            // Target Z boundary for free space propagation to element front boundary / DETECTOR
            val zTarget = if (elem.type == OpticalElementType.DETECTOR) zElem else zFront

            // 1. Free-space propagation to element front boundary
            if (zTarget > currentZ) {
                propagateFreeSpace(
                    rayBundle = rayBundle,
                    startZ = currentZ,
                    endZ = zTarget,
                    sourceColor = sourceColor,
                    fallbackInitialRadius = emitterHalfHeight + currentZ * initialSlope,
                    segments = segments
                )
                currentZ = zTarget
            }

            // 2. DETECTOR Screen handling: Sub-bin ray interpolation & beam footprint area
            if (elem.type == OpticalElementType.DETECTOR) {
                val ee = calculateEncircledEnergy(rayBundle)
                val detRadiusMm = max(0.001, elem.clearApertureMm / 2.0)

                val unblockedDetRays = rayBundle.filter { !it.isBlocked }
                val arrivingWeightFraction = unblockedDetRays.sumOf { it.weight }
                val arrivingPowerW = source.opticalPowerW * arrivingWeightFraction * fresnelTransmissionFraction

                // Radial histogram cumulative power density integration
                val landedWeightFraction = aperturePowerFraction(unblockedDetRays, detRadiusMm)
                val landedPowerW = source.opticalPowerW * landedWeightFraction * fresnelTransmissionFraction

                val detOpticalEfficiencyPct = if (source.opticalPowerW > 0.0) {
                    (landedPowerW / source.opticalPowerW) * 100.0
                } else 0.0

                val encircledPowerFraction = if (arrivingPowerW > 0.0) {
                    (landedPowerW / arrivingPowerW).coerceIn(0.0, 1.0)
                } else 0.0

                val encircledPowerPct = encircledPowerFraction * 100.0
                val spilloverLossPct = 100.0 - encircledPowerPct

                // Reported spot diameter (EE90 arriving spot diameter)
                val reportedSpotDiamMm = if (ee.ee90DiameterMm > 0.0) ee.ee90DiameterMm else detRadiusMm * 2.0

                // Correct Beam Irradiance using beam footprint area (NOT detector area)
                val spotRadiusOnDetM = min(detRadiusMm, ee.ee90RadiusMm.coerceAtLeast(0.001)) / 1000.0
                val beamFootprintAreaM2 = kotlin.math.PI * spotRadiusOnDetM * spotRadiusOnDetM

                val integratedIrradianceWm2 = if (beamFootprintAreaM2 > 0.0) landedPowerW / beamFootprintAreaM2 else 0.0
                val integratedIrradiancemWcm2 = integratedIrradianceWm2 / 10.0

                val detApertureAreaM2 = kotlin.math.PI * (detRadiusMm / 1000.0) * (detRadiusMm / 1000.0)
                val apertureFillPct = if (detApertureAreaM2 > 0.0) {
                    ((beamFootprintAreaM2 / detApertureAreaM2) * 100.0).coerceIn(0.0, 100.0)
                } else 0.0

                val effectiveFocusZ = lastWaistZMm ?: calculateSystemFocalZ(activeElements)

                detectorAnalysisResult = DetectorAnalysisResult(
                    detectorName = elem.name,
                    detectorZMm = elem.positionZMm,
                    detectorApertureMm = elem.clearApertureMm,
                    spotDiameterMm = reportedSpotDiamMm,
                    landedPowerW = landedPowerW,
                    arrivingPowerW = arrivingPowerW,
                    opticalEfficiencyPct = detOpticalEfficiencyPct,
                    encircledPowerPct = encircledPowerPct,
                    spilloverLossPct = spilloverLossPct,
                    apertureFillPct = apertureFillPct,
                    integratedIrradianceWm2 = integratedIrradianceWm2,
                    integratedIrradiancemWcm2 = integratedIrradiancemWcm2,
                    peakIrradianceWm2 = integratedIrradianceWm2,
                    bestFocusZMm = effectiveFocusZ,
                    ee50DiameterMm = ee.ee50RadiusMm * 2.0,
                    ee80DiameterMm = ee.ee80RadiusMm * 2.0,
                    ee90DiameterMm = ee.ee90DiameterMm,
                    ee95DiameterMm = ee.ee95RadiusMm * 2.0
                )

                break
            }

            // 3. Clear Aperture Clipping & Ray Weight Collection Fraction at zFront
            val apertureRadius = elem.clearApertureMm / 2.0
            val beamRadiusAtElem = getTopUnblockedRadius(rayBundle, apertureRadius)

            if (apertureRadius > 0.0) {
                for (ray in rayBundle) {
                    if (!ray.isBlocked && abs(ray.y) >= apertureRadius) {
                        ray.isBlocked = true
                    }
                }
            }

            geometricCollectionFraction = aperturePowerFraction(rayBundle, apertureRadius)

            val transmittedTopY = if (apertureRadius > 0.0) {
                min(apertureRadius, beamRadiusAtElem)
            } else {
                beamRadiusAtElem
            }

            // 4. Matrix ABCD Refraction and Thickness Propagation
            when (elem.type) {
                OpticalElementType.PLANO_CONVEX,
                OpticalElementType.BICONVEX -> {
                    val presc = getLensPrescription(elem)

                    // Refraction at Surface 1 (Air -> Glass)
                    for (ray in rayBundle) {
                        refractSurface(ray, nBefore = 1.0, nAfter = presc.nGlass, radius = presc.r1)
                    }

                    // Single glass element (Plano-Convex or Biconvex)
                    val glassThickness = max(0.001, zBack - zFront)
                    propagateRayBundleInPlace(rayBundle, glassThickness)

                    val exitTopYLens = getTopUnblockedRadius(rayBundle, transmittedTopY)
                    segments.add(
                        BeamSegment(
                            startZ = zFront,
                            endZ = zBack,
                            startTopY = transmittedTopY,
                            startBottomY = -transmittedTopY,
                            endTopY = exitTopYLens,
                            endBottomY = -exitTopYLens,
                            color = sourceColor
                        )
                    )

                    // Refraction at Surface 2 (Glass -> Air)
                    for (ray in rayBundle) {
                        refractSurface(ray, nBefore = presc.nGlass, nAfter = 1.0, radius = presc.r2)
                    }

                    fresnelTransmissionFraction *= elem.effectiveTransmissionFraction

                    // Track minimum RMS spot size focal waist Z across all surviving rays
                    val unblocked = rayBundle.filter { !it.isBlocked }
                    if (unblocked.isNotEmpty()) {
                        val sumYU = unblocked.sumOf { it.weight * it.y * it.u }
                        val sumU2 = unblocked.sumOf { it.weight * it.u * it.u }
                        if (sumU2 > 1e-12 && sumYU < 0.0) {
                            val dzWaist = -sumYU / sumU2
                            if (dzWaist > 0.0) {
                                lastWaistZMm = zBack + dzWaist
                            }
                        }
                    }

                    currentZ = zBack
                }
                OpticalElementType.PARABOLIC_MIRROR -> {
                    val f = elem.focalLengthMm
                    if (f != 0.0) {
                        for (ray in rayBundle) {
                            if (!ray.isBlocked) {
                                ray.u -= (ray.y / f)
                            }
                        }
                    }
                    fresnelTransmissionFraction *= elem.effectiveTransmissionFraction

                    val unblocked = rayBundle.filter { !it.isBlocked }
                    if (unblocked.isNotEmpty()) {
                        val sumYU = unblocked.sumOf { it.weight * it.y * it.u }
                        val sumU2 = unblocked.sumOf { it.weight * it.u * it.u }
                        if (sumU2 > 1e-12 && sumYU < 0.0) {
                            val dzWaist = -sumYU / sumU2
                            if (dzWaist > 0.0) {
                                lastWaistZMm = currentZ + dzWaist
                            }
                        }
                    }
                }
                OpticalElementType.APERTURE_STOP -> {
                    // Pure aperture stop
                }
                OpticalElementType.DETECTOR -> {
                    // Handled above
                }
            }
        }

        // 5. Free-space propagation past final element to viewport boundary
        if (detectorAnalysisResult == null) {
            val maxElementZ = activeElements.maxOfOrNull {
                if (it.type == OpticalElementType.PLANO_CONVEX) {
                    it.positionZMm + it.thicknessMm
                } else {
                    it.positionZMm + it.thicknessMm / 2.0
                }
            } ?: 100.0
            val targetZBound = maxOf(maxViewportZ, source.positionZMm, maxElementZ)
            val endZ = targetZBound + maxOf(60.0, targetZBound * 0.1)

            if (endZ > currentZ) {
                propagateFreeSpace(
                    rayBundle = rayBundle,
                    startZ = currentZ,
                    endZ = endZ,
                    sourceColor = sourceColor,
                    fallbackInitialRadius = 0.1,
                    segments = segments
                )
            }
        }

        // Calculate output beam divergence using EE90 angular width
        val unblockedRays = rayBundle.filter { !it.isBlocked }
        val outputDivergenceDeg = if (unblockedRays.isNotEmpty()) {
            calculateEE90DivergenceDeg(unblockedRays)
        } else source.divergenceYDeg

        val detectorZ = detectorAnalysisResult?.detectorZMm
            ?: (activeElements.firstOrNull { it.type == OpticalElementType.DETECTOR }?.positionZMm
                ?: (activeElements.lastOrNull()?.positionZMm ?: 150.0))
        val spotSize = detectorAnalysisResult?.spotDiameterMm ?: calculateSpotSizeAtZ(segments, detectorZ)

        val netEfficiencyFraction = geometricCollectionFraction * fresnelTransmissionFraction
        val geometricCollectionPct = (geometricCollectionFraction * 100.0).coerceIn(0.0, 100.0)
        val croppedLossPct = 100.0 - geometricCollectionPct
        val fresnelTransmissionPct = (fresnelTransmissionFraction * 100.0).coerceIn(0.0, 100.0)
        val reflectionLossPct = geometricCollectionPct * (1.0 - fresnelTransmissionFraction)

        val finalOpticalEfficiencyPct = (netEfficiencyFraction * 100.0).coerceIn(0.0, 100.0)
        val finalOutputPowerW = (source.opticalPowerW * netEfficiencyFraction)

        val outputHalfRad = outputDivergenceDeg * kotlin.math.PI / 360.0
        val solidAngleSr = if (outputHalfRad > 0.0) {
            2.0 * kotlin.math.PI * (1.0 - cos(outputHalfRad))
        } else {
            0.0
        }
        val radiantIntensityWsr = if (solidAngleSr > 0.0) {
            finalOutputPowerW / solidAngleSr
        } else {
            0.0
        }

        val effectiveFocalZ = lastWaistZMm ?: calculateSystemFocalZ(activeElements)

        val finalEE = calculateEncircledEnergy(rayBundle)
        val lastOpticZ = activeElements.lastOrNull { it.type != OpticalElementType.DETECTOR }?.let {
            if (it.type == OpticalElementType.PLANO_CONVEX) it.positionZMm + it.thicknessMm else it.positionZMm + it.thicknessMm / 2.0
        } ?: 0.0

        return AnalyticalOpticsResult(
            beamSegments = segments,
            opticalEfficiencyPct = finalOpticalEfficiencyPct,
            geometricCollectionPct = geometricCollectionPct,
            croppedLossPct = croppedLossPct,
            fresnelTransmissionPct = fresnelTransmissionPct,
            reflectionLossPct = reflectionLossPct,
            inputDivergenceDeg = source.divergenceYDeg,
            outputDivergenceDeg = outputDivergenceDeg,
            spotDiameterAtDetectorMm = spotSize,
            focalDistanceMm = if (effectiveFocalZ == null || effectiveFocalZ.isNaN()) 0.0 else effectiveFocalZ,
            sphericalAberrationMm = 0.0,
            sourcePowerW = source.opticalPowerW,
            outputPowerW = finalOutputPowerW,
            outputSolidAngleSr = solidAngleSr,
            radiantIntensityWsr = radiantIntensityWsr,
            detectorResult = detectorAnalysisResult,
            ee50DiameterMm = finalEE.ee50RadiusMm * 2.0,
            ee80DiameterMm = finalEE.ee80RadiusMm * 2.0,
            ee90DiameterMm = finalEE.ee90DiameterMm,
            ee95DiameterMm = finalEE.ee95RadiusMm * 2.0,
            exitZMm = lastOpticZ,
            finalRays = unblockedRays.map { ray ->
                OpticalRay(
                    y = ray.y,
                    u = ray.u,
                    y0 = ray.y0,
                    u0 = ray.u0,
                    weight = ray.weight,
                    isBlocked = ray.isBlocked
                )
            }
        )
    }

    fun calculateIrradianceAtRange(
        result: AnalyticalOpticsResult,
        targetZMm: Double
    ): IrradianceAtRangeResult {
        val dz = max(0.0, targetZMm - result.exitZMm)

        // Propagate unblocked final rays to exact target Z range
        val propagatedRays = result.finalRays.filter { !it.isBlocked }.map { ray ->
            val yAtZ = ray.y + ray.u * dz
            OpticalRay(
                y = yAtZ,
                u = ray.u,
                y0 = ray.y0,
                u0 = ray.u0,
                weight = ray.weight,
                isBlocked = false
            )
        }

        val ee = calculateEncircledEnergy(propagatedRays)
        val ee90DiamMm = if (ee.ee90DiameterMm > 0.0) ee.ee90DiameterMm else calculateSpotSizeAtZ(result.beamSegments, targetZMm)
        val ee80DiamMm = ee.ee80RadiusMm * 2.0
        val ee50DiamMm = ee.ee50RadiusMm * 2.0

        val spotRadiusM = (ee90DiamMm / 2.0) / 1000.0
        val spotAreaM2 = kotlin.math.PI * spotRadiusM * spotRadiusM

        val irradianceWm2 = if (spotAreaM2 > 0.0) {
            (0.90 * result.outputPowerW) / spotAreaM2
        } else {
            0.0
        }

        return IrradianceAtRangeResult(
            targetZMm = targetZMm,
            spotDiameterMm = ee90DiamMm,
            spotAreaM2 = spotAreaM2,
            irradianceWm2 = irradianceWm2,
            irradiancemWcm2 = irradianceWm2 / 10.0,
            ee50DiameterMm = ee50DiamMm,
            ee80DiameterMm = ee80DiamMm,
            ee90DiameterMm = ee90DiamMm
        )
    }

    private fun getTopUnblockedRadius(bundle: List<OpticalRay>, fallback: Double): Double {
        val unblocked = bundle.filter { !it.isBlocked }
        return if (unblocked.isNotEmpty()) {
            max(0.001, unblocked.maxOf { abs(it.y) })
        } else {
            max(0.001, fallback)
        }
    }

    private fun propagateRayBundleInPlace(bundle: List<OpticalRay>, dz: Double) {
        for (ray in bundle) {
            if (!ray.isBlocked) {
                ray.y += ray.u * dz
            }
        }
    }

    private fun propagateFreeSpace(
        rayBundle: List<OpticalRay>,
        startZ: Double,
        endZ: Double,
        sourceColor: Color,
        fallbackInitialRadius: Double,
        segments: MutableList<BeamSegment>
    ) {
        if (endZ <= startZ) return

        val unblocked = rayBundle.filter { !it.isBlocked }
        if (unblocked.isEmpty()) {
            val r1 = getTopUnblockedRadius(rayBundle, fallbackInitialRadius)
            val dz = endZ - startZ
            propagateRayBundleInPlace(rayBundle, dz)
            val r2 = getTopUnblockedRadius(rayBundle, r1)
            segments.add(
                BeamSegment(
                    startZ = startZ,
                    endZ = endZ,
                    startTopY = r1,
                    startBottomY = -r1,
                    endTopY = r2,
                    endBottomY = -r2,
                    color = sourceColor
                )
            )
            return
        }

        val totalDz = endZ - startZ
        val numSteps = maxOf(10, (totalDz / 5.0).toInt().coerceAtMost(100))
        val stepDz = totalDz / numSteps.toDouble()

        val zPoints = DoubleArray(numSteps + 1)
        val rPoints = DoubleArray(numSteps + 1)

        var curZ = startZ
        zPoints[0] = curZ
        rPoints[0] = getTopUnblockedRadius(rayBundle, fallbackInitialRadius)

        for (step in 1..numSteps) {
            propagateRayBundleInPlace(rayBundle, stepDz)
            curZ += stepDz
            zPoints[step] = curZ
            rPoints[step] = getTopUnblockedRadius(rayBundle, rPoints[step - 1])
        }
        zPoints[numSteps] = endZ

        var segStartIdx = 0
        for (i in 1 until numSteps) {
            val prevSlope = (rPoints[i] - rPoints[segStartIdx]) / (zPoints[i] - zPoints[segStartIdx])
            val nextSlope = (rPoints[i + 1] - rPoints[i]) / (zPoints[i + 1] - zPoints[i])

            if (abs(nextSlope - prevSlope) > 1e-4) {
                segments.add(
                    BeamSegment(
                        startZ = zPoints[segStartIdx],
                        endZ = zPoints[i],
                        startTopY = rPoints[segStartIdx],
                        startBottomY = -rPoints[segStartIdx],
                        endTopY = rPoints[i],
                        endBottomY = -rPoints[i],
                        color = sourceColor
                    )
                )
                segStartIdx = i
            }
        }

        segments.add(
            BeamSegment(
                startZ = zPoints[segStartIdx],
                endZ = zPoints[numSteps],
                startTopY = rPoints[segStartIdx],
                startBottomY = -rPoints[segStartIdx],
                endTopY = rPoints[numSteps],
                endBottomY = -rPoints[numSteps],
                color = sourceColor
            )
        )
    }

    private fun calculateSystemFocalZ(elements: List<OpticalElement>): Double? {
        var rayY = 1.0
        var rayU = 0.0
        var currentZ = 0.0

        val lensElements = elements.filter {
            it.type != OpticalElementType.APERTURE_STOP && it.type != OpticalElementType.DETECTOR
        }
        if (lensElements.isEmpty()) return null

        for (elem in lensElements) {
            val thickness = elem.thicknessMm
            val zElem = elem.positionZMm
            val zFront = if (elem.type == OpticalElementType.PLANO_CONVEX) {
                max(currentZ, zElem)
            } else {
                max(currentZ, zElem - thickness / 2.0)
            }
            val zBack = max(zFront + 0.01, zFront + thickness)

            val dz = zFront - currentZ
            rayY += rayU * dz
            currentZ = zFront

            if (elem.type == OpticalElementType.PARABOLIC_MIRROR) {
                val f = elem.focalLengthMm
                if (f != 0.0) {
                    rayU -= rayY / f
                }
            } else {
                val presc = getLensPrescription(elem)

                // Refraction at Surface 1
                if (presc.r1.isInfinite()) {
                    rayU /= presc.nGlass
                } else {
                    val powerCoeff = (presc.nGlass - 1.0) / (presc.nGlass * presc.r1)
                    rayU = (rayU / presc.nGlass) - powerCoeff * rayY
                }

                if (!presc.isDoublet) {
                    // Internal glass propagation
                    val glassThickness = max(0.001, zBack - zFront)
                    rayY += rayU * glassThickness
                    currentZ = zBack

                    // Refraction at Surface 2
                    if (presc.r2.isInfinite()) {
                        rayU *= presc.nGlass
                    } else {
                        val powerCoeff = (1.0 - presc.nGlass) / (1.0 * presc.r2)
                        rayU = (presc.nGlass * rayU) - powerCoeff * rayY
                    }
                } else {
                    val totalT = max(0.001, zBack - zFront)
                    val crownT = (presc.crownThickness).coerceIn(0.001, totalT - 0.001)
                    val flintT = max(0.001, totalT - crownT)

                    // Crown propagation
                    rayY += rayU * crownT

                    // Cemented interface
                    if (!presc.rInt.isInfinite()) {
                        val powerCoeff = (presc.nFlint - presc.nGlass) / (presc.nFlint * presc.rInt)
                        rayU = (presc.nGlass / presc.nFlint) * rayU - powerCoeff * rayY
                    } else {
                        rayU *= (presc.nGlass / presc.nFlint)
                    }

                    // Flint propagation
                    rayY += rayU * flintT
                    currentZ = zBack

                    // Surface 3
                    if (!presc.r2.isInfinite()) {
                        val powerCoeff = (1.0 - presc.nFlint) / (1.0 * presc.r2)
                        rayU = (presc.nFlint * rayU) - powerCoeff * rayY
                    } else {
                        rayU *= presc.nFlint
                    }
                }
            }
        }

        if (rayU < 0.0) {
            val dzToFocus = -rayY / rayU
            return currentZ + dzToFocus
        }

        return null
    }

    private fun calculateSpotSizeAtZ(segments: List<BeamSegment>, targetZ: Double): Double {
        val seg = segments.firstOrNull { targetZ >= (it.startZ - 1e-6) && targetZ <= (it.endZ + 1e-6) }
            ?: segments.lastOrNull() ?: return 0.0
        val dz = seg.endZ - seg.startZ
        val t = if (dz > 0) (targetZ - seg.startZ) / dz else 0.0
        val topY = seg.startTopY + t * (seg.endTopY - seg.startTopY)
        val bottomY = seg.startBottomY + t * (seg.endBottomY - seg.startBottomY)
        return abs(topY - bottomY)
    }
}
