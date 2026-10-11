package com.aegis.apa

import com.aegis.apa.model.BatteryObservationAnalyzer
import com.aegis.apa.model.BatteryObservationPoint
import com.aegis.apa.model.BatteryObservationReportBuilder
import com.aegis.apa.model.BatteryObservationValidity
import com.aegis.apa.model.BatteryObservationQuality
import com.aegis.apa.model.BatteryInfo
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryObservationAnalyzerTest {
    @Test fun briefObservationRetainsRoundingLimitsWithoutAddingAnotherTask() {
        val result = BatteryObservationAnalyzer.finish(
            BatteryObservationPoint(Instant.EPOCH, 80, charging = false),
            BatteryObservationPoint(Instant.EPOCH.plusSeconds(1800), 79, charging = false))
        val zh = BatteryObservationReportBuilder.buildAnswer(result)
        val en = BatteryObservationReportBuilder.buildAnswer(result, com.aegis.apa.localization.AppLanguage.EN)
        assertTrue(zh.contains("2.00"))
        assertTrue(zh.contains("粗略"))
        assertTrue(en.contains("rough"))
        assertFalse(zh.contains("下一步"))
        assertFalse(zh.contains("重新"))
    }
    @Test fun validObservationSeparatesMeasuredRateFromFastSlowJudgment() {
        val result = BatteryObservationAnalyzer.finish(
            BatteryObservationPoint(Instant.EPOCH, 80, charging = false),
            BatteryObservationPoint(Instant.EPOCH.plusSeconds(7200), 78, charging = false))
        val zh = BatteryObservationReportBuilder.build(result)
        val en = BatteryObservationReportBuilder.build(result, com.aegis.apa.localization.AppLanguage.EN)
        assertTrue(zh.contains("没有相近使用条件的对照，不能仅凭这个速率判断耗电快慢"))
        assertTrue(en.contains("Without a comparison under similar usage conditions"))
        assertTrue(zh.contains("1.00%/小时"))
    }
    private val start = Instant.parse("2026-09-14T00:00:00Z")

    @Test
    fun batteryPointRequiresExplicitPlugState() {
        val unknown = BatteryObservationPoint.from(
            BatteryInfo(level = 80, status = "正在放电", plugged = null),
            start
        )
        val unplugged = BatteryObservationPoint.from(
            BatteryInfo(level = 80, status = "正在放电", plugged = "未外接电源"),
            start
        )

        assertFalse(unknown.powerStateKnown)
        assertTrue(unplugged.powerStateKnown)
        assertFalse(unplugged.charging)
    }

    @Test
    fun computesMeasuredDrainRateFromTwoDischargingSamples() {
        val result = BatteryObservationAnalyzer.finish(
            start = BatteryObservationPoint(start, 80, charging = false),
            end = BatteryObservationPoint(start.plusSeconds(4 * 60 * 60), 68, charging = false)
        )

        assertEquals(BatteryObservationValidity.VALID, result.validity)
        assertEquals(12, result.dropPercent)
        assertEquals(3.0, result.drainPercentPerHour!!, 0.001)
        assertEquals(BatteryObservationQuality.STABLE, result.measurementQuality)
        assertTrue(result.isUsableEvidence)
    }

    @Test
    fun rejectsChargingShortRisingAndFlatMeasurements() {
        val charging = BatteryObservationAnalyzer.finish(
            BatteryObservationPoint(start, 80, charging = true),
            BatteryObservationPoint(start.plusSeconds(3600), 75, charging = false)
        )
        val tooShort = BatteryObservationAnalyzer.finish(
            BatteryObservationPoint(start, 80, charging = false),
            BatteryObservationPoint(start.plusSeconds(10 * 60), 78, charging = false)
        )
        val rising = BatteryObservationAnalyzer.finish(
            BatteryObservationPoint(start, 70, charging = false),
            BatteryObservationPoint(start.plusSeconds(3600), 72, charging = false)
        )
        val flat = BatteryObservationAnalyzer.finish(
            BatteryObservationPoint(start, 70, charging = false),
            BatteryObservationPoint(start.plusSeconds(3600), 70, charging = false)
        )

        assertEquals(BatteryObservationValidity.STARTED_WHILE_CHARGING, charging.validity)
        assertEquals(BatteryObservationValidity.TOO_SHORT, tooShort.validity)
        assertEquals(BatteryObservationValidity.BATTERY_INCREASED, rising.validity)
        assertEquals(BatteryObservationValidity.NO_MEASURABLE_DROP, flat.validity)
        assertNull(charging.drainPercentPerHour)
        assertFalse(tooShort.isUsableEvidence)
    }

    @Test
    fun batteryIncreaseInvalidatesEvenWhenIntervalIsShort() {
        val result = BatteryObservationAnalyzer.finish(
            BatteryObservationPoint(start, 80, charging = false),
            BatteryObservationPoint(start.plusSeconds(10 * 60), 81, charging = false)
        )

        assertEquals(BatteryObservationValidity.BATTERY_INCREASED, result.validity)
    }

    @Test
    fun rejectsChargingSeenBetweenEndpointsAndUnknownPowerState() {
        val startPoint = BatteryObservationPoint(start, 80, charging = false)
        val endPoint = BatteryObservationPoint(start.plusSeconds(3600), 77, charging = false)

        val contaminated = BatteryObservationAnalyzer.finish(
            startPoint,
            endPoint,
            chargingObserved = true
        )
        val unknown = BatteryObservationAnalyzer.finish(
            startPoint.copy(powerStateKnown = false),
            endPoint
        )

        assertEquals(BatteryObservationValidity.CHARGING_DURING_OBSERVATION, contaminated.validity)
        assertEquals(BatteryObservationValidity.UNKNOWN_POWER_STATE, unknown.validity)
        assertNull(contaminated.drainPercentPerHour)
        assertTrue(
            BatteryObservationAnalyzer.startError(startPoint.copy(powerStateKnown = false))
                .orEmpty()
                .contains("是否连接电源")
        )
    }

    @Test
    fun usesMonotonicDurationWhenAvailable() {
        val result = BatteryObservationAnalyzer.finish(
            BatteryObservationPoint(start, 80, charging = false, elapsedRealtimeMillis = 1_000),
            BatteryObservationPoint(
                start.plusSeconds(10 * 60 * 60),
                77,
                charging = false,
                elapsedRealtimeMillis = 3_601_000
            )
        )

        assertEquals(60 * 60 * 1000L, result.durationMillis)
        assertEquals(3.0, result.drainPercentPerHour!!, 0.001)
    }

    @Test
    fun reportStatesMeasurementAndItsAttributionLimit() {
        val result = BatteryObservationAnalyzer.finish(
            BatteryObservationPoint(start, 90, charging = false),
            BatteryObservationPoint(start.plusSeconds(2 * 60 * 60), 84, charging = false)
        )

        val report = BatteryObservationReportBuilder.build(result)

        assertTrue(report.contains("平均掉电速度：3.00%/小时"))
        assertTrue(report.contains("测量可靠性：较稳定"))
        assertTrue(report.contains("下一步："))
        assertTrue(report.contains("不能据此归因到具体应用"))
        assertFalse(report.contains("Scene 报告"))
    }

    @Test
    fun qualityReflectsDurationAndBatteryResolution() {
        val rough = BatteryObservationAnalyzer.finish(
            BatteryObservationPoint(start, 80, charging = false),
            BatteryObservationPoint(start.plusSeconds(30 * 60), 79, charging = false)
        )
        val moderate = BatteryObservationAnalyzer.finish(
            BatteryObservationPoint(start, 80, charging = false),
            BatteryObservationPoint(start.plusSeconds(2 * 60 * 60), 74, charging = false)
        )
        val stable = BatteryObservationAnalyzer.finish(
            BatteryObservationPoint(start, 80, charging = false),
            BatteryObservationPoint(start.plusSeconds(6 * 60 * 60), 65, charging = false)
        )

        assertEquals(BatteryObservationQuality.ROUGH, rough.measurementQuality)
        assertEquals(BatteryObservationQuality.MODERATE, moderate.measurementQuality)
        assertEquals(BatteryObservationQuality.STABLE, stable.measurementQuality)
    }
}
