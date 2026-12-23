package app.aaps.pump.ipele.service

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

/**
 * File logger kept from the legacy plugin: writes to `Android/data/<pkg>/files/IPELELOG/ipele_log_<day>.log`.
 * Used by the old app for debugging pump communication; kept for log continuity.
 */
@SingleIn(AppScope::class)
@Inject
class LogUtils {

    private var currentDay: String? = null
    private var logFile: File? = null
    private var fileOutputStream: FileOutputStream? = null
    private var context: Context? = null

    private val dateFormat = SimpleDateFormat(DATE_FORMAT, Locale.getDefault())
    private val timeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    private val transFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private val zone = ZoneId.of("Asia/Shanghai")

    private val externalLogDir: File?
        get() {
            val ctx = context ?: return null
            val dir = File(ctx.getExternalFilesDir(null), "IPELELOG")
            if (!dir.exists()) dir.mkdirs()
            return dir
        }

    @Synchronized
    fun init(ctx: Context) {
        this.context = ctx.applicationContext
        ensureLogFile()
    }

    private fun ensureLogFile() {
        val dir = externalLogDir ?: return
        val today = dateFormat.format(Date())
        if (today != currentDay || logFile == null) {
            closeStream()
            currentDay = today
            val file = File(dir, "$LOG_FILE_PREFIX$today$LOG_FILE_SUFFIX")
            logFile = file
            try {
                if (!file.exists()) file.createNewFile()
                fileOutputStream = FileOutputStream(file, true)
            } catch (e: IOException) {
                e.printStackTrace()
            }
        }
    }

    private fun closeStream() {
        try {
            fileOutputStream?.flush()
            fileOutputStream?.close()
        } catch (e: IOException) {
            e.printStackTrace()
        } finally {
            fileOutputStream = null
        }
    }

    fun d(tag: String, message: String) = log("D/$tag", message)

    fun i(tag: String, message: String) = log("I/$tag", message)

    fun i(message: String) {
        if (context == null) return
        log("I_IPELE", message)
    }

    fun ie(message: String) {
        if (context == null) return
        log("ERROR_IPELE", message)
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        log("E/$tag", message + (throwable?.let { "\n${it.localizedMessage}" } ?: ""))
    }

    @Synchronized
    private fun log(level: String, message: String) {
        if (context == null) return
        val timestamp = timeFormat.format(Date())
        val logMessage = "[$timestamp] $level: $message\n"
        println("IPELE_LOG$logMessage")
        try {
            ensureLogFile()
            fileOutputStream?.write(logMessage.toByteArray())
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }

    @Synchronized
    fun release() {
        closeStream()
    }

    fun transTimeStamp(timestamp: Long): String =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(timestamp), zone).format(transFormat)

    companion object {
        private const val LOG_FILE_PREFIX = "ipele_log_"
        private const val LOG_FILE_SUFFIX = ".log"
        private const val DATE_FORMAT = "yyyy-MM-dd"
    }
}
