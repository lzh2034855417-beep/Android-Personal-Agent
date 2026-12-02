package com.aegis.apa

import com.aegis.apa.agent.AttachedReportAnswerBuilder
import com.aegis.apa.agent.GuidedWireJson
import com.aegis.apa.agent.diagnosis.DiagnosisConversationContext
import com.aegis.apa.agent.diagnosis.DiagnosisPayload
import com.aegis.apa.localization.AppLanguage
import com.aegis.apa.model.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.*
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.time.Instant

private const val ADAPTER="synthetic-window-v1"
private data class CaptureTask(val id:String,val group:String,val language:String,val question:String,
    val source:String,val reason:String,val window:BatteryDrainWindowEvidence?)
private data class CaptureBatch(val run:String,val commit:String,val version:String,val date:String,val revision:String,val tasks:List<CaptureTask>)

private object CorpusCapture {
    fun read(bytes:ByteArray):CaptureBatch {
        require(bytes.size<=2*1024*1024)
        return DataInputStream(ByteArrayInputStream(bytes)).use { input->
            fun string():String {
                val size=input.readInt();require(size in 0..65536)
                val value=ByteArray(size);input.readFully(value)
                return Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(value)).toString()
            }
            require(string()=="APA-CORPUS-LOCAL-1")
            val run=string();val commit=string();val version=string();val date=string();val revision=string()
            require(run.isNotBlank() && commit.matches(Regex("[0-9a-f]{40}")) && revision.matches(Regex("[0-9a-f]{64}")))
            val count=input.readInt();require(count in 1..512)
            val tasks=(0 until count).map {
                val id=string();val group=string();val language=string();val question=string();val source=string();val reason=string()
                require(id.isNotBlank() && group.isNotBlank() && language in setOf("zh","en") && question.isNotBlank())
                val flag=input.readUnsignedByte();require(flag in 0..1)
                val window=if(flag==1) {
                    val duration=input.readLong();val capacity=input.readDouble();val lower=input.readDouble();val upper=input.readDouble()
                    require(duration>0 && capacity.isFinite() && capacity>0 && lower.isFinite() && lower>0 && upper.isFinite() && upper>=lower)
                    require(reason.isEmpty())
                    BatteryDrainWindowEvidence(duration,capacity,lower,false,upper)
                } else { require(reason.isNotBlank());null }
                CaptureTask(id,group,language,question,source,reason,window)
            }
            require(tasks.map { it.id }.toSet().size==count && input.available()==0)
            CaptureBatch(run,commit,version,date,revision,tasks)
        }
    }
    fun sha(text:String)=MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
    fun snapshot(task:CaptureTask)=PowerDiagnosticSnapshot(Instant.EPOCH,0,
        mapOf("batterystats" to DiagnosticSourceResult("batterystats",DiagnosticSourceStatus.AVAILABLE)),
        emptyList(),SystemPowerEvidence(batteryDrainWindow=requireNotNull(task.window)),emptyList())

    fun render(task:CaptureTask):Map<String,Any?> {
        val snapshot=task.window?.let { snapshot(task) }
        val request=snapshot?.let { DiagnosisConversationContext().prepare(it,task.question,
            if(task.language=="en") AppLanguage.EN else AppLanguage.ZH_CN).request }
        val window=task.window?.let { listOf(it.durationMillis,it.capacityMah,it.drainMah,it.drainUpperMah) }
        val payload=GuidedWireJson.encode(linkedMapOf("adapter" to ADAPTER,"question" to task.question,
            "language" to task.language,"sourceInput" to task.source,"window" to window,
            "fixtureDefaults" to linkedMapOf("sampledAt" to Instant.EPOCH.toString(),"collectionDurationMillis" to 0,
                "batterystatsStatus" to "AVAILABLE","usesActualDrain" to false,"inputSource" to null),
            "requestPayload" to request?.let(DiagnosisPayload::build)))
        return linkedMapOf("id" to task.id,"groupId" to task.group,"split" to "development","language" to task.language,
            "question" to task.question,"evidenceRevision" to (request?.bundleRevision ?: "unrun:"+sha(task.source)),
            "payloadHash" to sha(payload),"finalPayload" to payload,
            "rawResponse" to request?.let(AttachedReportAnswerBuilder::core),
            "displayedResponse" to request?.let { AttachedReportAnswerBuilder.build(requireNotNull(snapshot),it) },
            "outcome" to if(request==null) "NOT_RUN" else "LOCAL","notRunReason" to task.reason)
    }
}

/** Executes production local functions on public synthetic inputs, never Android reports or providers. */
class CorpusLocalCaptureTest {
    private fun sample()=CaptureTask("rate-zh","source-a","zh","平均每小时掉多少？","{}","",
        BatteryDrainWindowEvidence(7200000,5000.0,100.0,false,120.0))

    @Test fun windowMappingRetainsRangeAndUsesTheProductionRenderer() {
        val task=sample();val snapshot=CorpusCapture.snapshot(task)
        assertEquals(100.0,snapshot.system.batteryDrainWindow!!.drainMah,0.0)
        assertEquals(120.0,snapshot.system.batteryDrainWindow!!.drainUpperMah,0.0)
        assertTrue(snapshot.apps.isEmpty());assertNull(snapshot.inputSource)
        val result=CorpusCapture.render(task)
        assertEquals("LOCAL",result["outcome"])
        assertTrue((result["displayedResponse"] as String).isNotBlank())
        assertTrue((result["evidenceRevision"] as String).matches(Regex("[0-9a-f]{64}")))
    }
    @Test fun unsupportedTasksDoNotAcquireAnswers() {
        val result=CorpusCapture.render(sample().copy(window=null,reason="No adapter"))
        assertEquals("NOT_RUN",result["outcome"])
        assertNull(result["rawResponse"]);assertNull(result["displayedResponse"])
    }
    @Test fun wireReaderRejectsOversizedFieldsAndTrailingData() {
        val oversized=ByteArrayOutputStream().apply { DataOutputStream(this).writeInt(Int.MAX_VALUE) }.toByteArray()
        assertThrows(IllegalArgumentException::class.java) { CorpusCapture.read(oversized) }
        val stream=ByteArrayOutputStream()
        DataOutputStream(stream).use { out->
            fun string(value:String) { val raw=value.toByteArray(Charsets.UTF_8);out.writeInt(raw.size);out.write(raw) }
            listOf("APA-CORPUS-LOCAL-1","run-a","a".repeat(40),BuildConfig.VERSION_NAME,"2026-12-02","e".repeat(64)).forEach(::string)
            out.writeInt(1)
            listOf("id-zh","source-a","zh","question","{}","No adapter").forEach(::string)
            out.writeByte(0)
        }
        assertEquals(1,CorpusCapture.read(stream.toByteArray()).tasks.size)
        assertThrows(IllegalArgumentException::class.java) { CorpusCapture.read(stream.toByteArray()+byteArrayOf(0)) }
    }
    @Test fun captureBatchWhenConfigured() {
        val source=System.getenv("APA_CORPUS_CAPTURE_INPUT")
        val output=System.getenv("APA_CORPUS_CAPTURE_OUTPUT")
        assumeTrue("Optional synthetic capture input is not configured",!source.isNullOrBlank() && !output.isNullOrBlank())
        val file=File(requireNotNull(source));require(file.length()<=2*1024*1024)
        val batch=CorpusCapture.read(file.readBytes());require(batch.version==BuildConfig.VERSION_NAME)
        val result=linkedMapOf("schemaVersion" to 1,"kind" to "LOCAL","synthetic" to true,"runId" to batch.run,
            "commit" to batch.commit,"appVersion" to BuildConfig.VERSION_NAME,"versionCode" to BuildConfig.VERSION_CODE,
            "runDate" to batch.date,"promptVersion" to ADAPTER,"corpusRevision" to batch.revision,
            "notice" to "Synthetic execution fixtures; defaults are not measured evidence, no semantic PASS or model score.",
            "cases" to batch.tasks.map(CorpusCapture::render))
        val target=File(requireNotNull(output));check(target.createNewFile())
        target.writeText(GuidedWireJson.encode(result),Charsets.UTF_8)
    }
}
