package com.aegis.apa.tool

import com.aegis.apa.model.DiagnosticSourceStatus
import java.io.FilterInputStream
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.PushbackInputStream
import java.util.Locale
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

data class BugReportReadLimits(
    val maxEntries: Int = 4_096,
    val maxEntryBytes: Long = 256L * 1024 * 1024,
    val maxTotalBytes: Long = 256L * 1024 * 1024,
    val maxSkippedBytes: Long = 384L * 1024 * 1024,
    val maxSectionChars: Int = 2 * 1024 * 1024,
    val maxBatteryStatsSectionChars: Int = 12 * 1024 * 1024,
    val maxPackagesSectionChars: Int = 10 * 1024 * 1024
)

sealed interface BugReportReadResult {
    data class Success(
        val sections: List<RawDiagnosticSection>,
        val verificationHeaderFields: Map<String, String> = emptyMap()
    ) : BugReportReadResult
    data class Rejected(val reason: BugReportRejectReason) : BugReportReadResult {
        // Debug context is not part of the rejection's semantic identity.
        var diagnosticDetail: String? = null
            private set

        constructor(reason: BugReportRejectReason, diagnosticDetail: String?) : this(reason) {
            this.diagnosticDetail = diagnosticDetail
        }
    }
    data object Cancelled : BugReportReadResult
}

enum class BugReportRejectReason {
    EMPTY,
    GENERATION_LOG,
    UNSUPPORTED_FORMAT,
    CORRUPT_ARCHIVE,
    UNSAFE_ENTRY_NAME,
    NESTED_ARCHIVE,
    TOO_MANY_ENTRIES,
    ENTRY_TOO_LARGE,
    TOTAL_TOO_LARGE
}

object BugReportSectionExtractor {
    private val zipSignature = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
    private val dumSysMarker = Regex("^------\\s+DUMPSYS\\s+([A-Za-z0-9_.-]+)\\s+.*------\\s*$", RegexOption.IGNORE_CASE)
    private val serviceMarker = Regex(
        "^DUMP OF SERVICE\\s+(?:(?:CRITICAL|HIGH|NORMAL)\\s+)?([A-Za-z0-9_./:-]+):\\s*$",
        RegexOption.IGNORE_CASE
    )
    private val drivePrefix = Regex("^[A-Za-z]:")
    private val allowedSources = setOf(
        "batterystats",
        "alarm",
        "jobscheduler",
        "packages",
        "power",
        "deviceidle",
        "thermalservice"
    )

    fun extract(
        input: InputStream,
        displayName: String?,
        limits: BugReportReadLimits = BugReportReadLimits(),
        isCancelled: () -> Boolean = { false }
    ): BugReportReadResult = extract(input, displayName, {}, limits, isCancelled)

    fun extract(
        input: InputStream,
        displayName: String?,
        onBytesRead: (Long) -> Unit,
        limits: BugReportReadLimits = BugReportReadLimits(),
        isCancelled: () -> Boolean = { false }
    ): BugReportReadResult {
        if (isCancelled()) return BugReportReadResult.Cancelled
        if (!limits.areValid()) return BugReportReadResult.Rejected(
            BugReportRejectReason.UNSUPPORTED_FORMAT, "limits=invalid"
        )

        var bytesRead = 0L
        var lastReportedBytes = 0L
        val measured = object : FilterInputStream(input) {
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                `in`.read(buffer, offset, length).also { count ->
                    if (count > 0) {
                        bytesRead += count
                        if (bytesRead - lastReportedBytes >= 1024 * 1024) {
                            lastReportedBytes = bytesRead
                            onBytesRead(bytesRead)
                        }
                    }
                }
        }
        val buffered = PushbackInputStream(BufferedInputStream(measured, 64 * 1024), zipSignature.size)
        val prefix = ByteArray(zipSignature.size)
        val prefixSize = readPrefix(buffered, prefix, isCancelled)
        if (prefixSize < 0) return BugReportReadResult.Cancelled
        if (prefixSize == 0) return BugReportReadResult.Rejected(BugReportRejectReason.EMPTY)
        buffered.unread(prefix, 0, prefixSize)

        val hasZipSignature = prefixSize == zipSignature.size && prefix.contentEquals(zipSignature)
        val result = if (hasZipSignature) {
            extractZip(buffered, limits, isCancelled)
        } else {
            extractPlainText(buffered, displayName, limits, isCancelled)
        }
        if (bytesRead > lastReportedBytes) onBytesRead(bytesRead)
        return if (result is BugReportReadResult.Rejected) {
            BugReportReadResult.Rejected(result.reason, "signature=${if (hasZipSignature) "zip" else "not_zip"}" +
                (result.diagnosticDetail?.let { ";$it" } ?: ""))
        } else result
    }

    private fun extractPlainText(
        input: InputStream,
        displayName: String?,
        limits: BugReportReadLimits,
        isCancelled: () -> Boolean
    ): BugReportReadResult {
        if (!isTextName(displayName)) {
            return BugReportReadResult.Rejected(
                BugReportRejectReason.UNSUPPORTED_FORMAT, "text=name_unsupported"
            )
        }
        return when (
            val read = readSectionsStreaming(
                input = input,
                entryLimit = limits.maxEntryBytes,
                totalRemaining = limits.maxTotalBytes,
                limits = limits,
                isCancelled = isCancelled
            )
        ) {
            CandidateRead.Cancelled -> BugReportReadResult.Cancelled
            CandidateRead.EntryTooLarge -> BugReportReadResult.Rejected(BugReportRejectReason.ENTRY_TOO_LARGE)
            CandidateRead.TotalTooLarge -> BugReportReadResult.Rejected(BugReportRejectReason.TOTAL_TOO_LARGE)
            CandidateRead.Unsupported -> BugReportReadResult.Rejected(
                BugReportRejectReason.UNSUPPORTED_FORMAT, "text=nul_limit"
            )
            is CandidateRead.Empty -> BugReportReadResult.Rejected(
                if (read.generationLog) BugReportRejectReason.GENERATION_LOG else BugReportRejectReason.EMPTY)
            is CandidateRead.Sections -> BugReportReadResult.Success(read.value, read.verificationHeaderFields)
        }
    }

    private fun extractZip(
        input: InputStream,
        limits: BugReportReadLimits,
        isCancelled: () -> Boolean,
        allowNestedReport: Boolean = true
    ): BugReportReadResult {
        var entryCount = 0
        var reportBytes = 0L
        var hardwareBytes = 0L
        var skippedBytes = 0L
        var sawNestedArchive = false
        var sawGenerationLog = false
        var reportSections: List<RawDiagnosticSection>? = null
        var verificationHeaderFields: Map<String, String> = emptyMap()
        // Multiple bootlogs can contribute different fields within one archive.
        // Retain only whitelisted values, with the first observation winning conflicts.
        val hardwareFields = linkedMapOf<String, String>()
        var hardwareIncomplete = false

        fun retainHardware(output: String, incomplete: Boolean = false) {
            hardwareIncomplete = hardwareIncomplete || incomplete
            output.lineSequence().forEach { collectHardwareLine(it, hardwareFields) }
        }

        fun completedReport(): BugReportReadResult.Success? = reportSections?.let { sections ->
            val hardwareSection = hardwareFields.takeIf { it.isNotEmpty() || hardwareIncomplete }?.let { fields ->
                RawDiagnosticSection(
                    source = "hardware",
                    status = if (hardwareIncomplete) DiagnosticSourceStatus.TRUNCATED else DiagnosticSourceStatus.AVAILABLE,
                    output = fields.entries.joinToString("\n") { (label, value) -> "$label = $value" },
                    truncated = hardwareIncomplete
                )
            }
            BugReportReadResult.Success(
                if (hardwareSection == null) sections else sections + hardwareSection,
                verificationHeaderFields
            )
        }

        fun rejectUnlessComplete(reason: BugReportRejectReason): BugReportReadResult =
            completedReport() ?: BugReportReadResult.Rejected(reason)

        return try {
            ZipInputStream(input).use { zip ->
                while (true) {
                    if (isCancelled()) return BugReportReadResult.Cancelled
                    val entry = zip.nextEntry ?: break
                    entryCount += 1
                    if (entryCount > limits.maxEntries) {
                        return rejectUnlessComplete(BugReportRejectReason.TOO_MANY_ENTRIES)
                    }
                    if (!isSafeEntryName(entry.name)) {
                        return rejectUnlessComplete(BugReportRejectReason.UNSAFE_ENTRY_NAME)
                    }
                    if (!entry.isDirectory && isZipEntry(entry.name)) {
                        sawNestedArchive = true
                        if (reportSections == null && allowNestedReport && isReportZipEntry(entry.name)) {
                            val nestedInput = NonClosingInputStream(
                                CheckedInputStream(
                                    input = zip,
                                    entryLimit = limits.maxEntryBytes,
                                    totalRemaining = limits.maxTotalBytes,
                                    isCancelled = isCancelled
                                )
                            )
                            when (val nested = extractZip(
                                input = nestedInput,
                                limits = limits,
                                isCancelled = isCancelled,
                                allowNestedReport = false
                            )) {
                                BugReportReadResult.Cancelled -> return BugReportReadResult.Cancelled
                                is BugReportReadResult.Rejected -> return nested
                                is BugReportReadResult.Success -> {
                                    reportSections = nested.sections.filterNot { it.source == "hardware" }
                                    verificationHeaderFields = nested.verificationHeaderFields
                                    nested.sections.firstOrNull { it.source == "hardware" }?.let { nestedHardware ->
                                        retainHardware(nestedHardware.output, nestedHardware.truncated || nestedHardware.status == DiagnosticSourceStatus.TRUNCATED)
                                    }
                                }
                            }
                            zip.closeEntry()
                            continue
                        }
                        when (val skipped = skipBounded(zip, limits.maxSkippedBytes - skippedBytes, isCancelled)) {
                            BoundedSkip.Cancelled -> return BugReportReadResult.Cancelled
                            BoundedSkip.TotalTooLarge -> {
                                return rejectUnlessComplete(BugReportRejectReason.TOTAL_TOO_LARGE)
                            }
                            is BoundedSkip.Bytes -> skippedBytes += skipped.value
                        }
                        zip.closeEntry()
                        continue
                    }
                    if (isHardwareLogEntry(entry.name) || RamReportCompatibility.isAttachment(entry.name)) {
                        when (
                            val read = readHardwareLinesStreaming(
                                input = zip,
                                entryLimit = limits.maxEntryBytes,
                                totalRemaining = limits.maxSkippedBytes - hardwareBytes,
                                isCancelled = isCancelled,
                                attachmentName = entry.name
                            )
                        ) {
                            HardwareRead.Cancelled -> return BugReportReadResult.Cancelled
                            HardwareRead.EntryTooLarge -> {
                                return rejectUnlessComplete(BugReportRejectReason.ENTRY_TOO_LARGE)
                            }
                            HardwareRead.TotalTooLarge -> {
                                return rejectUnlessComplete(BugReportRejectReason.TOTAL_TOO_LARGE)
                            }
                            is HardwareRead.Lines -> {
                                hardwareBytes += read.bytesRead
                                if (read.output.isNotBlank() || read.incomplete) {
                                    retainHardware(read.output, read.incomplete)
                                }
                            }
                        }
                        zip.closeEntry()
                        continue
                    }
                    if (!isReportTextEntry(entry.name)) {
                        when (val skipped = skipBounded(zip, limits.maxSkippedBytes - skippedBytes, isCancelled)) {
                            BoundedSkip.Cancelled -> return BugReportReadResult.Cancelled
                            BoundedSkip.TotalTooLarge -> {
                                return rejectUnlessComplete(BugReportRejectReason.TOTAL_TOO_LARGE)
                            }
                            is BoundedSkip.Bytes -> skippedBytes += skipped.value
                        }
                        zip.closeEntry()
                        continue
                    }
                    if (reportSections != null) {
                        when (val skipped = skipBounded(zip, limits.maxSkippedBytes - skippedBytes, isCancelled)) {
                            BoundedSkip.Cancelled -> return BugReportReadResult.Cancelled
                            BoundedSkip.TotalTooLarge -> {
                                return completedReport()!!
                            }
                            is BoundedSkip.Bytes -> skippedBytes += skipped.value
                        }
                        zip.closeEntry()
                        continue
                    }
                    when (
                        val read = readSectionsStreaming(
                            input = zip,
                            entryLimit = limits.maxEntryBytes,
                            totalRemaining = limits.maxTotalBytes - reportBytes,
                            limits = limits,
                            isCancelled = isCancelled
                        )
                    ) {
                        CandidateRead.Cancelled -> return BugReportReadResult.Cancelled
                        CandidateRead.EntryTooLarge -> {
                            return rejectUnlessComplete(BugReportRejectReason.ENTRY_TOO_LARGE)
                        }
                        CandidateRead.TotalTooLarge -> {
                            return rejectUnlessComplete(BugReportRejectReason.TOTAL_TOO_LARGE)
                        }
                        CandidateRead.Unsupported -> {
                            return completedReport() ?: BugReportReadResult.Rejected(
                                BugReportRejectReason.UNSUPPORTED_FORMAT, "text=nul_limit"
                            )
                        }
                        is CandidateRead.Empty -> {
                            sawGenerationLog = sawGenerationLog || read.generationLog
                            reportBytes += read.bytesRead
                            zip.closeEntry()
                        }
                        is CandidateRead.Sections -> {
                            reportBytes += read.bytesRead
                            reportSections = read.value.filterNot { it.source == "hardware" }
                            read.value.firstOrNull { it.source == "hardware" }?.let {
                                retainHardware(it.output, it.truncated || it.status == DiagnosticSourceStatus.TRUNCATED)
                            }
                            verificationHeaderFields = read.verificationHeaderFields
                            zip.closeEntry()
                        }
                    }
                }
            }
            completedReport() ?: BugReportReadResult.Rejected(
                    if (sawGenerationLog) BugReportRejectReason.GENERATION_LOG
                    else if (sawNestedArchive) BugReportRejectReason.NESTED_ARCHIVE else BugReportRejectReason.EMPTY
                )
        } catch (_: CancelledReadException) {
            BugReportReadResult.Cancelled
        } catch (error: LimitReadException) {
            rejectUnlessComplete(error.reason)
        } catch (_: ZipException) {
            rejectUnlessComplete(BugReportRejectReason.CORRUPT_ARCHIVE)
        } catch (_: IOException) {
            rejectUnlessComplete(BugReportRejectReason.CORRUPT_ARCHIVE)
        }
    }

    private fun readSectionsStreaming(
        input: InputStream,
        entryLimit: Long,
        totalRemaining: Long,
        limits: BugReportReadLimits,
        isCancelled: () -> Boolean
    ): CandidateRead {
        if (totalRemaining <= 0) return CandidateRead.TotalTooLarge
        val outputs = linkedMapOf<String, StringBuilder>()
        val truncated = mutableSetOf<String>()
        var currentSource: String? = null
        var skippingBatteryHistory = false
        val line = StringBuilder()
        var lineTruncated = false
        var lineHadNul = false
        var nulCharCount = 0L
        var decodedCharCount = 0L
        var lineNulChars = 0L
        var lineDecodedChars = 0L
        var inSystemProperties = false
        val verificationHeaders = VerificationHeaderAccumulator()
        val hardwareFields = linkedMapOf<String, String>()
        var generationLog = false

        fun consumeLine() {
            val value = line.toString().removeSuffix("\r")
            val trimmed = value.trim()
            // AOSP FinishZipFile emits this log line while adding the real report text to a ZIP.
            // Diagnostic sections take precedence; this hint is only returned for an empty candidate.
            if (!lineTruncated && !lineHadNul && value.contains("Adding main entry (", true) &&
                value.contains("to .zip bugreport", true)) generationLog = true
            if ((lineTruncated || lineHadNul) && looksLikeHardwareLine(value)) truncated += "hardware"
            if (!lineTruncated && !lineHadNul &&
                (value.contains("DDR", ignoreCase = true) || value.contains("UFS", ignoreCase = true) ||
                    value.contains("Manufacturer ID", ignoreCase = true))) {
                collectHardwareLine(value, hardwareFields)
            }
            if (trimmed.startsWith("------")) {
                inSystemProperties = !lineTruncated && !lineHadNul &&
                    (trimmed == "------ SYSTEM PROPERTIES ------" ||
                        trimmed == "------ SYSTEM PROPERTIES (getprop) ------")
            } else if (inSystemProperties) {
                verificationHeaders.consume(value, incomplete = lineTruncated || lineHadNul)
            }
            val markerSource = if (lineTruncated || lineHadNul) null else markerSource(value)
            if (markerSource != null) inSystemProperties = false
            if (markerSource != null) {
                skippingBatteryHistory = false
                currentSource = markerSource.takeIf(allowedSources::contains)
                currentSource?.let { outputs.putIfAbsent(it, StringBuilder()) }
            } else {
                currentSource?.let { source ->
                    nulCharCount += lineNulChars
                    decodedCharCount += lineDecodedChars + 1
                    // Never turn a contaminated identifier/value into another valid value
                    // by joining text across NUL bytes. Keep the loss visible in coverage.
                    if (lineHadNul) {
                        truncated += source
                        return@let
                    }
                    // History can precede useful statistics by tens of MB on OEM reports.
                    // The diagnostic parser consumes aggregate statistics, not history events.
                    // Skip only this known block, retaining all byte/line/section bounds.
                    if (source == "batterystats" && !lineTruncated && !lineHadNul) {
                        if (trimmed.startsWith("Battery History") && trimmed.endsWith(":")) {
                            skippingBatteryHistory = true
                        } else if (trimmed == "Per-PID Stats:" ||
                            trimmed.startsWith("Statistics since ") ||
                            trimmed == "Discharge step durations:") {
                            skippingBatteryHistory = false
                        }
                    }
                    if (skippingBatteryHistory) return@let
                    val output = outputs.getValue(source)
                    val separatorLength = if (output.isEmpty()) 0 else 1
                    val sectionLimit = when (source) {
                        "batterystats" -> limits.maxBatteryStatsSectionChars
                        "packages" -> limits.maxPackagesSectionChars
                        else -> limits.maxSectionChars
                    }
                    val available = sectionLimit - output.length - separatorLength
                    if (available <= 0) {
                        truncated += source
                    } else {
                        if (separatorLength == 1) output.append('\n')
                        output.append(value, 0, minOf(value.length, available))
                        if (lineTruncated || value.length > available) truncated += source
                    }
                }
            }
            line.clear()
            lineTruncated = false
            lineHadNul = false
            lineNulChars = 0L
            lineDecodedChars = 0L
        }

        val bounded = CheckedInputStream(input, entryLimit, totalRemaining, isCancelled)
        return try {
            val reader = InputStreamReader(bounded, Charsets.UTF_8)
            val chars = CharArray(16 * 1024)
            fun appendSlice(start: Int, end: Int) {
                val size = end - start
                lineDecodedChars += size
                val retained = minOf(size, MAX_BUFFERED_LINE_CHARS - line.length)
                if (retained > 0) line.append(chars, start, retained)
                if (retained < size) lineTruncated = true
            }
            while (true) {
                val count = reader.read(chars)
                if (count < 0) break
                var sliceStart = 0
                for (index in 0 until count) {
                    when (val char = chars[index]) {
                        '\u0000' -> {
                            appendSlice(sliceStart, index)
                            sliceStart = index + 1
                            lineHadNul = true
                            lineNulChars += 1
                            lineDecodedChars += 1
                        }
                        '\n' -> {
                            appendSlice(sliceStart, index)
                            sliceStart = index + 1
                            consumeLine()
                        }
                    }
                }
                appendSlice(sliceStart, count)
            }
            if (line.isNotEmpty() || lineTruncated || lineHadNul) consumeLine()
            // Unselected vendor services can contain binary dumps. Judge only the
            // selected diagnostic sections; do not let unrelated text dilute their
            // contamination ratio. Byte, entry and section bounds still apply.
            if (nulCharCount > MAX_TOLERATED_NUL_CHARS &&
                nulCharCount * NUL_DENSITY_DENOMINATOR > decodedCharCount
            ) return CandidateRead.Unsupported
            if (bounded.bytesRead == 0L || outputs.isEmpty()) {
                CandidateRead.Empty(bounded.bytesRead, generationLog)
            } else {
                if (hardwareFields.isNotEmpty() || "hardware" in truncated) {
                    outputs["hardware"] = StringBuilder(hardwareFields.entries.joinToString("\n") {
                        (label, field) -> "$label = $field"
                    })
                }
                CandidateRead.Sections(
                    outputs.map { (source, output) ->
                        val wasTruncated = source in truncated
                        RawDiagnosticSection(
                            source = source,
                            status = if (wasTruncated) {
                                DiagnosticSourceStatus.TRUNCATED
                            } else {
                                DiagnosticSourceStatus.AVAILABLE
                            },
                            output = output.toString(),
                            truncated = wasTruncated,
                            detail = if (wasTruncated) "导入段落部分内容超限或含无效字符，已省略" else null
                        )
                    },
                    bounded.bytesRead,
                    verificationHeaders.snapshot()
                )
            }
        } catch (_: CancelledReadException) {
            CandidateRead.Cancelled
        } catch (error: LimitReadException) {
            when (error.reason) {
                BugReportRejectReason.ENTRY_TOO_LARGE -> CandidateRead.EntryTooLarge
                else -> CandidateRead.TotalTooLarge
            }
        }
    }

    private fun readHardwareLinesStreaming(
        input: InputStream,
        entryLimit: Long,
        totalRemaining: Long,
        isCancelled: () -> Boolean,
        attachmentName: String? = null
    ): HardwareRead {
        if (totalRemaining <= 0) return HardwareRead.TotalTooLarge
        if (attachmentName != null && RamReportCompatibility.isAttachment(attachmentName)) {
            val bounded = CheckedInputStream(input, minOf(entryLimit, 4096L), totalRemaining, isCancelled)
            return try {
                val text = bounded.readBytes().toString(Charsets.UTF_8)
                HardwareRead.Lines(RamReportCompatibility.attachmentFields(attachmentName, text), bounded.bytesRead,
                    incomplete = '\u0000' in text)
            } catch (_: CancelledReadException) {
                HardwareRead.Cancelled
            } catch (error: LimitReadException) {
                if (error.reason == BugReportRejectReason.ENTRY_TOO_LARGE) HardwareRead.EntryTooLarge
                else HardwareRead.TotalTooLarge
            }
        }
        val fields = linkedMapOf<String, String>()
        val line = StringBuilder()
        var lineTruncated = false
        var lineHadNul = false
        var hardwareIncomplete = false

        fun consumeLine() {
            val value = line.toString().removeSuffix("\r").trim()
            if ((lineTruncated || lineHadNul) && looksLikeHardwareLine(value)) hardwareIncomplete = true
            if (!lineTruncated && !lineHadNul) {
                collectHardwareLine(value, fields)
            }
            line.clear()
            lineTruncated = false
            lineHadNul = false
        }

        val bounded = CheckedInputStream(input, entryLimit, totalRemaining, isCancelled)
        return try {
            val reader = InputStreamReader(bounded, Charsets.UTF_8)
            val chars = CharArray(8 * 1024)
            while (true) {
                val count = reader.read(chars)
                if (count < 0) break
                for (index in 0 until count) {
                    when (val char = chars[index]) {
                        '\n' -> consumeLine()
                        '\u0000' -> lineHadNul = true
                        else -> {
                            if (line.length < MAX_HARDWARE_LINE_CHARS) line.append(char)
                            else lineTruncated = true
                        }
                    }
                }
            }
            if (line.isNotEmpty() || lineTruncated) consumeLine()
            HardwareRead.Lines(
                output = fields.entries.joinToString("\n") { (label, value) -> "$label = $value" },
                bytesRead = bounded.bytesRead,
                incomplete = hardwareIncomplete
            )
        } catch (_: CancelledReadException) {
            HardwareRead.Cancelled
        } catch (error: LimitReadException) {
            when (error.reason) {
                BugReportRejectReason.ENTRY_TOO_LARGE -> HardwareRead.EntryTooLarge
                else -> HardwareRead.TotalTooLarge
            }
        }
    }

    private fun collectHardwareLine(line: String, fields: MutableMap<String, String>) {
        RamReportCompatibility.bootFields(line).forEach { (label, value) -> fields.putIfAbsent(label, value) }
        for ((label, pattern) in hardwareFieldPatterns) {
            if (label !in fields) pattern.find(line)?.groupValues?.get(1)?.let { fields[label] = it }
        }
    }

    private fun looksLikeHardwareLine(line: String): Boolean =
        listOf("DDR", "UFS", "Manufacturer ID").any { line.contains(it, ignoreCase = true) }

    private val hardwareFieldPatterns = listOf(
        // Qualcomm boot records pair the mode-register vendor and device type,
        // without a DDR prefix. Keep this ID separate from extended JEDEC IDs.
        "DDR MR Manufacturer ID" to Regex("\\bDDR MR Manufacturer ID\\s*=\\s*(0x[0-9a-f]+)\\b", RegexOption.IGNORE_CASE),
        "DDR Qualcomm Device Type" to Regex("\\bDDR Qualcomm Device Type\\s*=\\s*(0x[0-9a-f]+)\\b", RegexOption.IGNORE_CASE),
        "DDR Vendor Name" to Regex("\\bDDR Vendor Name\\s*=\\s*(Samsung|Hynix|Micron|Nanya|Winbond|Elpida|Qimonda|ESMT)\\b", RegexOption.IGNORE_CASE),
        "DDR Device Type" to Regex(
            "\\bDDR[\\s_]+Device[\\s_]+Type\\s*[:=]\\s*(0x[0-9A-Fa-f]+|[0-9A-Fa-f]+)\\b",
            RegexOption.IGNORE_CASE
        ),
        "DDR Manufacturer ID" to Regex(
            "\\bDDR[\\s_]+Manufacturer[\\s_]+ID\\s*[:=]\\s*(0x[0-9A-Fa-f]+|[0-9A-Fa-f]+)\\b",
            RegexOption.IGNORE_CASE
        ),
        "UFS INQUIRY ID" to Regex(
            "UFS\\s+INQUIRY\\s+ID\\s*[-:=]\\s*(SAMSUNG|SK\\s*HYNIX|HYNIX|MICRON|KIOXIA|TOSHIBA|XBSTOR|0x[0-9A-Fa-f]+|[0-9A-Fa-f]+)\\b",
            RegexOption.IGNORE_CASE
        ),
        "UFS Spec Version" to Regex(
            "UFS\\s+Spec\\s+Version\\s*[-:=]\\s*([0-9]+(?:\\.[0-9]+)?)",
            RegexOption.IGNORE_CASE
        )
    )

    private sealed interface HardwareRead {
        data class Lines(val output: String, val bytesRead: Long, val incomplete: Boolean = false) : HardwareRead
        data object Cancelled : HardwareRead
        data object EntryTooLarge : HardwareRead
        data object TotalTooLarge : HardwareRead
    }

    private fun markerSource(line: String): String? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("------") && !trimmed.startsWith("DUMP OF SERVICE", ignoreCase = true)) return null
        val raw = dumSysMarker.matchEntire(trimmed)?.groupValues?.get(1)
            ?: serviceMarker.matchEntire(trimmed)?.groupValues?.get(1)
            ?: return null
        return when (raw.lowercase(Locale.ROOT)) {
            "package", "packages" -> "packages"
            else -> raw.lowercase(Locale.ROOT)
        }
    }

    private fun isSafeEntryName(name: String): Boolean =
        name.isNotBlank() &&
            !name.startsWith('/') &&
            '\\' !in name &&
            !drivePrefix.containsMatchIn(name) &&
            name.split('/').none { it == ".." }

    private fun isReportTextEntry(name: String): Boolean {
        val basename = name.substringAfterLast('/').lowercase(Locale.ROOT)
        return basename == "bugreport.txt" ||
            (basename.startsWith("bugreport-") && basename.endsWith(".txt"))
    }

    private fun isHardwareLogEntry(name: String): Boolean {
        val basename = name.substringAfterLast('/').lowercase(Locale.ROOT)
        return basename == "bootlog.txt" || basename == "bootlog_copy.txt" || basename == "dumpstate_board.txt"
    }

    private fun isZipEntry(name: String): Boolean =
        name.lowercase(Locale.ROOT).endsWith(".zip")

    private fun isReportZipEntry(name: String): Boolean {
        val basename = name.substringAfterLast('/').lowercase(Locale.ROOT)
        return basename == "bugreport.zip" ||
            (basename.startsWith("bugreport-") && basename.endsWith(".zip"))
    }

    private fun isTextName(name: String?): Boolean {
        val value = name?.lowercase(Locale.ROOT) ?: return true
        return value.endsWith(".txt") || value.startsWith("bugreport")
    }

    private fun readPrefix(input: InputStream, target: ByteArray, isCancelled: () -> Boolean): Int {
        var offset = 0
        while (offset < target.size) {
            if (isCancelled()) return -1
            val read = input.read(target, offset, target.size - offset)
            if (read < 0) break
            offset += read
        }
        return offset
    }

    private fun skipBounded(
        input: InputStream,
        totalRemaining: Long,
        isCancelled: () -> Boolean
    ): BoundedSkip {
        if (totalRemaining <= 0) return BoundedSkip.TotalTooLarge
        val buffer = ByteArray(16 * 1024)
        var size = 0L
        while (true) {
            if (isCancelled()) return BoundedSkip.Cancelled
            val read = input.read(buffer)
            if (read < 0) break
            size += read
            if (size > totalRemaining) return BoundedSkip.TotalTooLarge
        }
        return BoundedSkip.Bytes(size)
    }

    private fun BugReportReadLimits.areValid(): Boolean =
        maxEntries > 0 && maxEntryBytes > 0 && maxTotalBytes > 0 && maxSkippedBytes > 0 &&
            maxSectionChars > 0 && maxBatteryStatsSectionChars > 0 && maxPackagesSectionChars > 0

    private sealed interface BoundedSkip {
        data class Bytes(val value: Long) : BoundedSkip
        data object Cancelled : BoundedSkip
        data object TotalTooLarge : BoundedSkip
    }

    private sealed interface CandidateRead {
        data class Sections(
            val value: List<RawDiagnosticSection>,
            val bytesRead: Long,
            val verificationHeaderFields: Map<String, String>
        ) : CandidateRead
        data class Empty(val bytesRead: Long, val generationLog: Boolean = false) : CandidateRead
        data object Cancelled : CandidateRead
        data object Unsupported : CandidateRead
        data object EntryTooLarge : CandidateRead
        data object TotalTooLarge : CandidateRead
    }

    private class CheckedInputStream(
        input: InputStream,
        private val entryLimit: Long,
        private val totalRemaining: Long,
        private val isCancelled: () -> Boolean
    ) : FilterInputStream(input) {
        var bytesRead: Long = 0
            private set

        override fun read(): Int {
            checkCancelled()
            return super.read().also { if (it >= 0) record(1) }
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            checkCancelled()
            return super.read(buffer, offset, length).also { if (it > 0) record(it.toLong()) }
        }

        private fun checkCancelled() {
            if (isCancelled()) throw CancelledReadException()
        }

        private fun record(count: Long) {
            bytesRead += count
            val entryExceeded = bytesRead > entryLimit
            val totalExceeded = bytesRead > totalRemaining
            if (entryExceeded || totalExceeded) {
                val reason = if (entryExceeded && entryLimit <= totalRemaining) {
                    BugReportRejectReason.ENTRY_TOO_LARGE
                } else {
                    BugReportRejectReason.TOTAL_TOO_LARGE
                }
                throw LimitReadException(reason)
            }
        }
    }

    private class NonClosingInputStream(input: InputStream) : FilterInputStream(input) {
        override fun close() = Unit
    }

    private class CancelledReadException : IOException()
    private class LimitReadException(val reason: BugReportRejectReason) : IOException()

    private const val MAX_BUFFERED_LINE_CHARS = 64 * 1024
    private const val MAX_HARDWARE_LINE_CHARS = 512
    private const val MAX_TOLERATED_NUL_CHARS = 1_024
    private const val NUL_DENSITY_DENOMINATOR = 100L // At most 1% beyond the small-report allowance.
}
