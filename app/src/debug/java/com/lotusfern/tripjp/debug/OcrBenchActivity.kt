package com.lotusfern.tripjp.debug

import android.app.Activity
import android.os.Bundle
import android.util.Log
import android.widget.TextView
import com.lotusfern.tripjp.ocr.ReceiptOcr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Debug-only bench: runs the app's real OCR (ML Kit) + ReceiptParser over every image in
 * the app's files/bench/ and writes files/bench_results.txt (also to logcat, tag TripJP-BENCH).
 *   adb push *.png /data/local/tmp/bench/ && adb shell run-as com.lotusfern.tripjp sh -c 'mkdir -p files/bench && cp /data/local/tmp/bench/(images) files/bench/'
 *   adb shell am start -n com.lotusfern.tripjp/.debug.OcrBenchActivity
 *   adb exec-out run-as com.lotusfern.tripjp cat files/bench_results.txt
 */
class OcrBenchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val view = TextView(this).apply { text = "OCR bench running…"; setPadding(40, 120, 40, 40) }
        setContentView(view)
        val dir = File(filesDir, "bench").apply { mkdirs() } // filled via run-as (shared storage dirs made by adb are unreadable)
        val ocr = ReceiptOcr.create(applicationContext)
        CoroutineScope(Dispatchers.Main).launch {
            val files = dir.listFiles { f -> f.extension.lowercase() in setOf("png", "jpg", "jpeg") }?.sortedBy { it.name } ?: emptyList()
            val sb = StringBuilder()
            files.forEachIndexed { i, f ->
                view.text = "OCR bench ${i + 1}/${files.size}: ${f.name}"
                val out = withContext(Dispatchers.Default) { runCatching { ocr.read(null, f) }.getOrNull() }
                val p = out?.parsed
                sb.append("=== ").append(f.name).append(" engine=").append(out?.engine).append('\n')
                if (p == null) sb.append("FAILED\n") else {
                    sb.append("store=").append(p.storeName).append(" | date=").append(p.date).append(" | time=")
                        .append(p.minute?.let { "%02d:%02d".format(it / 60, it % 60) }).append('\n')
                    sb.append("total=").append(p.totalYen).append(" | tax8=").append(p.tax8Yen).append(" | tax10=").append(p.tax10Yen)
                        .append(" | taxfree=").append(p.taxFreeMark).append(" | no=").append(p.receiptNo).append(" | reg=").append(p.registrationNo).append('\n')
                    p.items.forEach { sb.append("  item: ").append(it.name).append(" | ").append(it.priceYen).append(" | ").append(it.taxRate).append('\n') }
                    sb.append("unsure=").append(p.unsure).append(" | multi=").append(out.multipleReceipts).append(" | cut=").append(out.cutEdges).append('\n')
                    sb.append("--- rows\n").append(out.rawText).append('\n')
                    // Raw engine lines so BenchReplayTest can re-run RowAssembler on the computer.
                    sb.append("--- size ").append(out.width).append(' ').append(out.height).append('\n')
                    sb.append("--- lines\n")
                    out.lines.forEach { l ->
                        sb.append(l.left).append(',').append(l.top).append(',').append(l.right).append(',').append(l.bottom).append(',')
                            .append("%.2f".format(java.util.Locale.ROOT, l.angle)).append(',').append(l.height).append('|')
                            .append(l.text.replace('\n', ' ')).append('\n')
                    }
                }
            }
            File(filesDir, "bench_results.txt").writeText(sb.toString()) // bench/ is created by adb (not writable by the app)
            sb.lines().forEach { Log.d("TripJP-BENCH", it) }
            view.text = "OCR bench done: ${files.size} images. results.txt written."
        }
    }
}
