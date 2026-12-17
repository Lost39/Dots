package dev.example.dots.termux

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

enum class ManagedHostAction(val label: String, val description: String) {
    Setup("Set up FreeLLMAPI", "Download the built-in runtime and install FreeLLMAPI."),
    Start("Start local server", "Start FreeLLMAPI inside the managed Debian environment."),
    Stop("Stop local server", "Stop the FreeLLMAPI process started by Dots."),
    Logs("View server logs", "Show the local FreeLLMAPI startup log."),
}

class EmbeddedRuntimeService : Service() {
    private val executor = Executors.newCachedThreadPool()
    private val runtime by lazy {
        EmbeddedTermuxRuntime(this, OkHttpClient.Builder().readTimeout(2, TimeUnit.MINUTES).build())
    }
    private val activeTasks = AtomicInteger()
    private val setupInProgress = AtomicBoolean()

    @Volatile
    private var serverProcess: Process? = null

    @Volatile
    private var terminalProcess: Process? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, notification("Dots terminal is preparing"))
        when (intent?.action) {
            ACTION_SETUP -> runTask(startId) {
                check(setupInProgress.compareAndSet(false, true)) { "Runtime setup is already in progress." }
                try {
                    runtime.setupFreeLlmApi(::appendLog)
                    appendLog("FreeLLMAPI setup completed.")
                } finally {
                    setupInProgress.set(false)
                }
            }
            ACTION_START -> runTask(startId) {
                if (serverProcess?.isAlive == true) {
                    appendLog("FreeLLMAPI is already running.")
                } else {
                    val process = runtime.startFreeLlmApi(::appendLog)
                    serverProcess = process
                    watchProcess(process, File(filesDir, "freellmapi-server.log"), startId) {
                        runtime.clearPidFile(runtime.serverPidFile())
                        if (serverProcess === process) serverProcess = null
                    }
                    appendLog("FreeLLMAPI started. Keep Dots' foreground notification active.")
                }
            }
            ACTION_STOP -> runTask(startId) {
                runtime.stopProcess(serverProcess, runtime.serverPidFile())
                serverProcess = null
                appendLog("FreeLLMAPI stop requested.")
            }
            ACTION_TERMINAL -> runTask(startId, File(filesDir, "terminal.log")) {
                val command = intent?.getStringExtra(EXTRA_COMMAND)
                    ?: throw IllegalArgumentException("Terminal command was missing.")
                val process = runtime.terminalProcess(command, ::appendTerminalLog)
                terminalProcess = process
                watchProcess(process, File(filesDir, "terminal.log"), startId) {
                    runtime.clearPidFile(runtime.terminalPidFile())
                    if (terminalProcess === process) terminalProcess = null
                }
            }
            else -> {
                appendLog("Unknown embedded runtime action.")
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    private fun watchProcess(
        process: Process,
        output: File,
        startId: Int,
        onFinished: () -> Unit,
    ) {
        activeTasks.incrementAndGet()
        executor.execute {
            try {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { appendToFile(output, it) }
                }
                val exitCode = process.waitFor()
                appendToFile(output, "Process finished with exit code $exitCode.")
            } catch (error: Exception) {
                appendToFile(output, "Process output error: ${error.message ?: error.javaClass.simpleName}")
            } finally {
                onFinished()
                activeTasks.decrementAndGet()
                stopWhenIdle(startId)
            }
        }
    }

    private fun runTask(
        startId: Int,
        output: File = runtimeLogFile(),
        task: () -> Unit,
    ) {
        activeTasks.incrementAndGet()
        executor.execute {
            try {
                task()
            } catch (error: Exception) {
                appendToFile(output, "Error: ${error.message ?: error.javaClass.simpleName}")
            } finally {
                activeTasks.decrementAndGet()
                stopWhenIdle(startId)
            }
        }
    }

    private fun stopWhenIdle(startId: Int) {
        if (activeTasks.get() == 0 && serverProcess?.isAlive != true && terminalProcess?.isAlive != true) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }
    }

    private fun appendLog(line: String) = appendToFile(runtimeLogFile(), line)

    private fun appendTerminalLog(line: String) =
        appendToFile(File(filesDir, "terminal.log"), line)

    private fun appendToFile(file: File, line: String) {
        synchronized(FILE_LOCK) {
            file.parentFile?.mkdirs()
            file.appendText("$line\n")
            val lines = file.readLines()
            if (lines.size > MAX_LOG_LINES) {
                file.writeText(lines.takeLast(MAX_LOG_LINES).joinToString("\n") + "\n")
            }
        }
    }

    private fun runtimeLogFile() = File(filesDir, "embedded-runtime.log")

    private fun notification(message: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Dots embedded terminal")
            .setContentText(message)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Embedded terminal",
                NotificationManager.IMPORTANCE_LOW,
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }

    companion object {
        const val ACTION_SETUP = "dev.example.dots.termux.SETUP"
        const val ACTION_START = "dev.example.dots.termux.START"
        const val ACTION_STOP = "dev.example.dots.termux.STOP"
        const val ACTION_TERMINAL = "dev.example.dots.termux.TERMINAL"
        const val EXTRA_COMMAND = "dev.example.dots.termux.COMMAND"

        private const val CHANNEL_ID = "dots_embedded_terminal"
        private const val NOTIFICATION_ID = 4102
        private const val MAX_LOG_LINES = 500
        private val FILE_LOCK = Any()

        fun launch(context: Context, action: ManagedHostAction) {
            val intent = Intent(context, EmbeddedRuntimeService::class.java).setAction(
                when (action) {
                    ManagedHostAction.Setup -> ACTION_SETUP
                    ManagedHostAction.Start -> ACTION_START
                    ManagedHostAction.Stop -> ACTION_STOP
                    ManagedHostAction.Logs -> return
                },
            )
            ContextCompat.startForegroundService(context, intent)
        }

        fun runTerminalCommand(context: Context, command: String) {
            val intent = Intent(context, EmbeddedRuntimeService::class.java)
                .setAction(ACTION_TERMINAL)
                .putExtra(EXTRA_COMMAND, command)
            ContextCompat.startForegroundService(context, intent)
        }

        fun readLogs(file: File): String {
            if (!file.exists()) return "No output yet."
            return try {
                file.readLines().takeLast(120).joinToString("\n").ifBlank { "No output yet." }
            } catch (error: IOException) {
                "Could not read the log: ${error.message ?: "unknown error"}"
            }
        }
    }
}
