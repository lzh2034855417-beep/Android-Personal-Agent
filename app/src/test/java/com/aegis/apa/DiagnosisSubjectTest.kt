package com.aegis.apa

import com.aegis.apa.agent.diagnosis.*
import com.aegis.apa.localization.AppLanguage
import com.aegis.apa.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class DiagnosisSubjectTest {
    private val apps=listOf(
        AppPowerEvidence(10001,listOf("com.fixture.video"),listOf("Video"),60.0,backgroundPowerMah=2.0),
        AppPowerEvidence(10285,listOf("com.tencent.mm"),listOf("微信"),32.5,backgroundPowerMah=31.7),
        AppPowerEvidence(10292,listOf("com.tencent.mobileqq"),listOf("QQ"),44.0,backgroundPowerMah=24.7))
    private fun snapshot(rows:List<AppPowerEvidence> =apps)=PowerDiagnosticSnapshot(Instant.EPOCH,10,emptyMap(),rows,
        SystemPowerEvidence(batteryDrainWindow=BatteryDrainWindowEvidence(7200000,5000.0,100.0,true,120.0)),emptyList())

    @Test fun namedAppRateCannotBeReplacedByWholePhoneRate() {
        for((q,lang) in listOf("微信为什么耗电快？" to AppLanguage.ZH_CN,"Why is WeChat draining fast?" to AppLanguage.EN)) {
            val r=DiagnosisEngine.prepare(snapshot(),q,lang)
            val a=r.renderLocal()
            assertTrue(a.contains("32.5 mAh"));assertTrue(a.contains("10285"))
            assertFalse(a.contains("50.0–60.0"));assertFalse(a.contains("UID 10292"))
            assertTrue(a.contains(if(lang==AppLanguage.EN) "app-specific" else "应用自身"))
            assertTrue(r.claims.flatMap { it.factIds }.mapNotNull { id->r.evidence.facts.find { it.id==id } }
                .filter { it.subject.uid!=null }.all { it.subject.uid==10285 })
        }
    }
    @Test fun twoNamedAppsAreSeparateQuestionsEvenForSameTopic() {
        val r=DiagnosisEngine.prepare(snapshot(),"微信耗电快吗，QQ耗电快吗？",AppLanguage.ZH_CN)
        assertEquals(2,r.claims.size)
        assertTrue(r.claims[0].text.contains("32.5 mAh"))
        assertTrue(r.claims[1].text.contains("44.0 mAh"))
    }
    @Test fun deviceRankAndNamedActionKeepDifferentScopes() {
        val r=DiagnosisEngine.prepare(snapshot(),"哪个应用最费电，要不要关微信？",AppLanguage.ZH_CN)
        assertTrue(r.claims.first().text.contains("60.0 mAh"))
        assertTrue(r.claims.last().text.contains("微信"))
        assertFalse(r.claims.last().text.contains("QQ"))
    }
    @Test fun cloneIsAmbiguousUntilUidIsSpecified() {
        val s=snapshot(apps+apps[1].copy(uid=99910285,estimatedPowerMah=10.0,backgroundPowerMah=9.0))
        val ambiguous=DiagnosisEngine.prepare(s,"微信耗电快吗",AppLanguage.ZH_CN).renderLocal()
        assertTrue(ambiguous.contains("10285"));assertTrue(ambiguous.contains("99910285"))
        assertTrue(ambiguous.contains("请选择"));assertFalse(ambiguous.contains("42.5"))
        val selected=DiagnosisEngine.prepare(s,"UID 99910285 的微信耗电快吗",AppLanguage.ZH_CN).renderLocal()
        assertTrue(selected.contains("10.0 mAh"));assertFalse(selected.contains("32.5 mAh"))
    }
    @Test fun missingExplicitAppOrUidDoesNotBecomeDeviceDiagnosis() {
        for(q in listOf("com.absent.app 耗电快吗","UID 123456 耗电快吗","WeChat draining fast?")) {
            val r=DiagnosisEngine.prepare(snapshot(emptyList()),q,AppLanguage.EN)
            assertTrue(r.renderLocal().contains("not found"))
            assertFalse(r.renderLocal().contains("50.0–60.0"))
        }
    }
    @Test fun iqooDoesNotMatchQqAndPackageMatchUsesBoundaries() {
        val a=DiagnosisEngine.prepare(snapshot(),"iQOO 今天掉电快吗",AppLanguage.ZH_CN).renderLocal()
        assertTrue(a.contains("50.0–60.0"));assertFalse(a.contains("44.0 mAh"))
        val b=DiagnosisEngine.prepare(snapshot(),"com.tencent.mm.fake 耗电快吗",AppLanguage.ZH_CN).renderLocal()
        assertTrue(b.contains("未找到"));assertFalse(b.contains("32.5 mAh"))
    }
    @Test fun selectedGroupCannotBeSplitAndConflictingEstimateNotPromoted() {
        val group=snapshot(listOf(apps[1].copy(packageNames=listOf("com.tencent.mm","com.fixture.other"),sharedUid=true)))
        assertTrue(DiagnosisEngine.prepare(group,"微信耗电快吗",AppLanguage.ZH_CN).renderLocal().contains("共享"))
        val conflict=DiagnosisEngine.prepare(snapshot(listOf(apps[1].copy(backgroundPowerMah=99.0))),"微信后台耗电多吗",AppLanguage.ZH_CN)
        assertTrue(conflict.renderLocal().contains("口径"))
        assertEquals(DiagnosisSupport.CONFLICTING,conflict.claims.single().support)
    }
    @Test fun longestObservedLabelWinsAndOemCameraDoesNotUseFixedPackage() {
        val s=snapshot(apps+listOf(AppPowerEvidence(10500,listOf("com.tencent.qqmusic"),listOf("QQ音乐"),8.0),
            AppPowerEvidence(10600,listOf("com.oplus.camera"),listOf("相机"),6.0)))
        val music=DiagnosisEngine.prepare(s,"QQ音乐耗电快吗",AppLanguage.ZH_CN).renderLocal()
        assertTrue(music.contains("8.0 mAh"));assertFalse(music.contains("44.0 mAh"))
        assertTrue(DiagnosisEngine.prepare(s,"相机耗电快吗",AppLanguage.ZH_CN).renderLocal().contains("6.0 mAh"))
    }
    @Test fun mixedLabelsCannotSilentlyLoseAnObjectAndFollowupCannotDisappear() {
        val mixed=DiagnosisEngine.prepare(snapshot(),"微信和Video耗电快吗",AppLanguage.ZH_CN).renderLocal()
        assertTrue(mixed.contains("请选择"));assertTrue(mixed.contains("Video"))
        val followup=DiagnosisEngine.prepare(snapshot(),"微信耗电快吗，QQ呢？",AppLanguage.ZH_CN)
        assertEquals(2,followup.claims.size)
        assertTrue(followup.claims[1].text.contains("44.0 mAh"))
    }
    @Test fun negatedObjectDoesNotStealTheCorrectedQuestion() {
        val r=DiagnosisEngine.prepare(snapshot(),"不是微信耗电快，是QQ耗电快",AppLanguage.ZH_CN)
        assertEquals(1,r.claims.size);assertTrue(r.renderLocal().contains("44.0 mAh"))
        assertFalse(r.renderLocal().contains("32.5 mAh"))
    }
    @Test fun conflictingRepeatedRowsForSameUidAreNotArbitrarilySelected() {
        val s=snapshot(apps+apps[1].copy(estimatedPowerMah=80.0,backgroundPowerMah=79.0))
        val r=DiagnosisEngine.prepare(s,"微信耗电快吗",AppLanguage.ZH_CN)
        assertTrue(r.renderLocal().contains("多条"))
        assertEquals(DiagnosisSupport.CONFLICTING,r.claims.single().support)
    }
    @Test fun mentioningShortAndLongNamesKeepsBothAndGlobalQuestionRemainsGlobal() {
        val s=snapshot(apps+AppPowerEvidence(10500,listOf("com.tencent.qqmusic"),listOf("QQ音乐"),8.0))
        val ambiguous=DiagnosisEngine.prepare(s,"QQ和QQ音乐耗电快吗",AppLanguage.ZH_CN).renderLocal()
        assertTrue(ambiguous.contains("请选择"));assertTrue(ambiguous.contains("10292"));assertTrue(ambiguous.contains("10500"))
        val global=DiagnosisEngine.prepare(s,"哪个应用最费电，是不是微信？",AppLanguage.ZH_CN).renderLocal()
        assertTrue(global.contains("60.0 mAh"))
    }
    @Test fun actionObjectDoesNotCaptureAnUnpunctuatedDeviceRateQuestion() {
        val r=DiagnosisEngine.prepare(snapshot(),"今天耗电快不快要不要关微信",AppLanguage.ZH_CN)
        assertEquals(2,r.claims.size)
        assertTrue(r.claims.first().text.contains("50.0–60.0"))
        assertTrue(r.claims.last().text.contains("微信"))
        val english=DiagnosisEngine.prepare(snapshot(),"Is my battery draining fast should I close WeChat",AppLanguage.EN)
        assertTrue(english.claims.first().text.contains("50.0–60.0"))
    }
    @Test fun unknownNamedAppCannotTurnIntoDeviceRate() {
        for(q in listOf("B站耗电快吗","微信耗电快吗，B站呢？","Is Bilibili draining fast?")) {
            val a=DiagnosisEngine.prepare(snapshot(),q,AppLanguage.ZH_CN).renderLocal()
            assertTrue(a.contains("未找到"));assertFalse(a.contains("50.0–60.0"))
        }
    }
    @Test fun uidConsistencyIncludesOtherPackagesNotJustMatchedPackage() {
        val s=snapshot(listOf(AppPowerEvidence(10001,listOf("com.fixture.a"),listOf("A"),10.0,backgroundPowerMah=2.0),
            AppPowerEvidence(10001,listOf("com.fixture.b"),listOf("B"),30.0,backgroundPowerMah=20.0)))
        val r=DiagnosisEngine.prepare(s,"com.fixture.a 耗电快吗",AppLanguage.ZH_CN)
        assertTrue(r.renderLocal().contains("多条"));assertEquals(DiagnosisSupport.CONFLICTING,r.claims.single().support)
    }
    @Test fun unpunctuatedPackageCorrectionUsesOnlyCorrectedSubject() {
        val r=DiagnosisEngine.prepare(snapshot(),"不是 com.tencent.mm 而是 com.tencent.mobileqq 耗电快吗",AppLanguage.ZH_CN)
        assertTrue(r.renderLocal().contains("44.0 mAh"));assertFalse(r.renderLocal().contains("请选择"))
        assertFalse(r.plan.questions.single().text.contains("com.tencent.mm "))
    }
}
