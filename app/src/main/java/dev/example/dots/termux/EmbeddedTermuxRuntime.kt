package dev.example.dots.termux

import android.content.Context
import android.os.Build
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipInputStream

class EmbeddedTermuxRuntime(
    context: Context,
    private val callFactory: Call.Factory,
) {
    private val appContext = context.applicationContext
    private val prefix = File("/data/data/${appContext.packageName}/files/usr")
    private val distroData = File(appContext.filesDir, "proot-distro-data")
    private val manifestFile = File(appContext.filesDir, "embedded-runtime-version")

    fun ensureBootstrapInstalled(log: (String) -> Unit) {
        val manifest = downloadManifest()
        require(manifest.applicationId == appContext.packageName) {
            "The embedded runtime was built for a different app package."
        }
        require(manifest.version == RUNTIME_VERSION) { "The runtime manifest version is not supported." }
        val abi = deviceAbi()
        val archive = manifest.architectures[abi]
            ?: throw IOException("No embedded runtime is available for $abi.")
        require(
            archive.file == "bootstrap-$abi.zip" &&
                archive.sha256.matches(Regex("[0-9a-fA-F]{64}")),
        ) { "The runtime manifest contains invalid archive metadata." }
        if (manifestFile.exists() && manifestFile.readText().trim() == manifest.version &&
            File(prefix, "bin/bash").canExecute() && File(prefix, "bin/proot-distro").canExecute()
        ) {
            return
        }

        log("Downloading the Dots terminal runtime…")
        val zipFile = File(appContext.cacheDir, "dots-runtime-bootstrap.zip")
        try {
            downloadArchive("$RELEASE_URL/${archive.file}", zipFile)
            val actualHash = sha256(zipFile)
            require(actualHash.equals(archive.sha256, ignoreCase = true)) {
                "The downloaded runtime failed its SHA-256 integrity check."
            }

            val staging = File(appContext.filesDir, "embedded-termux-staging")
            deleteTree(staging)
            check(staging.mkdirs()) { "Could not create runtime staging directory." }
            try {
                extractBootstrap(zipFile, staging)
                deleteTree(prefix)
                check(staging.renameTo(prefix)) { "Could not activate the embedded runtime." }
                val dataLink = File(prefix, "var/lib/proot-distro")
                check(dataLink.parentFile?.mkdirs() == true || dataLink.parentFile?.isDirectory == true) {
                    "Could not create the distro data directory."
                }
                deleteTree(dataLink)
                if (!distroData.exists()) check(distroData.mkdirs()) { "Could not create the distro storage." }
                Os.symlink(distroData.absolutePath, dataLink.absolutePath)
                check(File(appContext.filesDir, "home").mkdirs() ||
                    File(appContext.filesDir, "home").isDirectory
                ) { "Could not create the runtime home directory." }
                val secondStage = File(
                    prefix,
                    "etc/termux/termux-bootstrap/second-stage/termux-bootstrap-second-stage.sh",
                ).absolutePath
                runTermux(secondStage, log)
                manifestFile.writeText(manifest.version)
            } catch (error: Exception) {
                deleteTree(staging)
                throw error
            }
            log("Embedded terminal runtime installed.")
        } finally {
            zipFile.delete()
        }
    }

    fun setupFreeLlmApi(log: (String) -> Unit) {
        ensureBootstrapInstalled(log)
        if (!File(debianRoot, "etc/os-release").exists()) {
            runTermux("printf 'y\\n' | proot-distro install debian", log)
        }
        runDebian(
            "set -euo pipefail; export DEBIAN_FRONTEND=noninteractive; apt-get update && " +
                "apt-get install -y ca-certificates curl gnupg git python3 make g++ && " +
                "install -d -m 0755 /etc/apt/keyrings && " +
                "curl -fsSL https://deb.nodesource.com/gpgkey/nodesource-repo.gpg.key | " +
                "gpg --dearmor -o /etc/apt/keyrings/nodesource.gpg && " +
                "chmod a+r /etc/apt/keyrings/nodesource.gpg && " +
                "echo \"deb [arch=\$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/nodesource.gpg] " +
                "https://deb.nodesource.com/node_22.x nodistro main\" > /etc/apt/sources.list.d/nodesource.list && " +
                "apt-get update && apt-get install -y nodejs && " +
                "npm install --global npm@10 && " +
                "node -e 'const [major, minor] = process.versions.node.split(\".\").map(Number); " +
                "if (major < 20 || (major === 20 && minor < 18)) { " +
                "console.error(\"FreeLLMAPI requires Node.js 20.18 or newer; found \" + process.version); process.exit(1); }'",
            log,
        )
        val project = File(debianRoot, "root/freellmapi")
        runDebian(
            "if [ ! -f /root/freellmapi/package.json ]; then " +
                "if [ -e /root/freellmapi ]; then echo 'The project directory exists but is not a FreeLLMAPI checkout.'; exit 1; fi; " +
                "git clone --depth 1 https://github.com/tashfeenahmed/freellmapi.git /root/freellmapi; fi; " +
                "cd /root/freellmapi && npm install --no-audit --no-fund",
            log,
        )
        check(project.canonicalFile.toPath().startsWith(File(debianRoot, "root").canonicalFile.toPath())) {
            "The FreeLLMAPI directory is outside the managed distro."
        }
    }

    fun startFreeLlmApi(log: (String) -> Unit): Process {
        require(File(debianRoot, "root/freellmapi/package.json").isFile) {
            "Run Set up FreeLLMAPI before starting the server."
        }
        return startDebianProcess(
            "cd /root/freellmapi && exec npm run dev",
            serverPidFile(),
            "FreeLLMAPI process started.",
            log,
        )
    }

    fun terminalProcess(command: String, log: (String) -> Unit): Process {
        require(File(debianRoot, "etc/os-release").isFile) {
            "Set up FreeLLMAPI first to install the Debian terminal environment."
        }
        val safeCommand = command.takeIf { it.isNotBlank() && it.length <= 2048 && '\u0000' !in it }
            ?: throw IllegalArgumentException("Enter a non-empty command of at most 2048 characters.")
        return startDebianProcess(
            safeCommand,
            terminalPidFile(),
            "Terminal process started.",
            log,
        )
    }

    fun stopProcess(process: Process?, pidFile: File) {
        val pid = if (pidFile.isFile) {
            pidFile.readText().trim().toIntOrNull()?.takeIf { it > 1 }
        } else {
            null
        }
        if (pid != null && process?.isAlive == true) {
            if (signalProcessGroup(pid, OsConstants.SIGTERM)) {
                val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3)
                while (System.nanoTime() < deadline && process.isAlive && processGroupExists(pid)) {
                    Thread.sleep(100)
                }
                if (processGroupExists(pid)) signalProcessGroup(pid, OsConstants.SIGKILL)
            } else {
                process.destroy()
            }
        } else {
            process?.destroy()
        }
        if (process != null && !process.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) {
            process.destroyForcibly()
        }
        pidFile.delete()
    }

    private fun processGroupExists(pid: Int): Boolean = signalProcessGroup(pid, 0)

    private fun signalProcessGroup(pid: Int, signal: Int): Boolean {
        return try {
            Os.kill(-pid, signal)
            true
        } catch (error: ErrnoException) {
            if (error.errno == OsConstants.ESRCH) false else throw error
        }
    }

    fun serverPidFile() = File(appContext.filesDir, "freellmapi-server.pid")
    fun terminalPidFile() = File(appContext.filesDir, "terminal.pid")
    fun clearPidFile(file: File) {
        file.delete()
    }

    private val debianRoot: File
        get() = File(prefix, "var/lib/proot-distro/installed-rootfs/debian")

    private fun startDebianProcess(
        command: String,
        pidFile: File,
        startedMessage: String,
        log: (String) -> Unit,
    ): Process {
        pidFile.delete()
        val invocation = listOf(
            File(prefix, "bin/proot-distro").absolutePath,
            "login",
            "debian",
            "--",
            "/bin/bash",
            "-lc",
            command,
        ).joinToString(" ", transform = ::shellQuote)
        val process = ProcessBuilder(
            File(prefix, "bin/setsid").absolutePath,
            File(prefix, "bin/bash").absolutePath,
            "-lc",
            "echo \$\$ > ${shellQuote(pidFile.absolutePath)}; exec $invocation",
        ).also(::configureTermuxEnvironment)
            .redirectErrorStream(true)
            .start()
        log(startedMessage)
        return process
    }

    private fun shellQuote(value: String): String = "'${value.replace("'", "'\\''")}'"

    private fun runTermux(command: String, log: (String) -> Unit) {
        runProcess(
            ProcessBuilder(File(prefix, "bin/bash").absolutePath, "-lc", command)
                .directory(prefix)
                .also { it.environment().putAll(termuxEnvironment()) },
            log,
        )
    }

    private fun runDebian(command: String, log: (String) -> Unit) {
        runProcess(
            ProcessBuilder(
                File(prefix, "bin/proot-distro").absolutePath,
                "login",
                "debian",
                "--",
                "/bin/bash",
                "-lc",
                command,
            ).also(::configureTermuxEnvironment),
            log,
        )
    }

    private fun runProcess(builder: ProcessBuilder, log: (String) -> Unit) {
        builder.redirectErrorStream(true)
        val process = builder.start()
        process.inputStream.bufferedReader().useLines { lines -> lines.forEach(log) }
        val exitCode = process.waitFor()
        if (exitCode != 0) throw IOException("Command failed with exit code $exitCode.")
    }

    private fun termuxEnvironment(): Map<String, String> = mapOf(
        "HOME" to File(appContext.filesDir, "home").absolutePath,
        "PREFIX" to prefix.absolutePath,
        "PATH" to "${File(prefix, "bin").absolutePath}:/system/bin:/system/xbin",
        "TMPDIR" to File(prefix, "tmp").absolutePath,
        "LANG" to "en_US.UTF-8",
        "TERMUX__USER_ID" to appContext.applicationInfo.uid.toString(),
    )

    private fun configureTermuxEnvironment(builder: ProcessBuilder) {
        builder.environment().putAll(termuxEnvironment())
    }

    private fun downloadManifest(): RuntimeManifest {
        val request = Request.Builder().url("$RELEASE_URL/runtime-manifest.json").get().build()
        callFactory.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Runtime manifest download failed (HTTP ${response.code}).")
            val body = response.body
            return Json.decodeFromString<RuntimeManifest>(body.string())
        }
    }

    private fun downloadArchive(url: String, destination: File) {
        val request = Request.Builder().url(url).get().build()
        callFactory.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Runtime download failed (HTTP ${response.code}).")
            val body = response.body
            body.byteStream().use { input ->
                FileOutputStream(destination).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_ARCHIVE_BYTES) {
                            throw IOException("The embedded runtime archive exceeds the allowed size.")
                        }
                        output.write(buffer, 0, count)
                    }
                }
            }
        }
    }

    private fun extractBootstrap(zipFile: File, staging: File) {
        val symlinks = mutableListOf<Pair<String, String>>()
        var uncompressedBytes = 0L
        ZipInputStream(FileInputStream(zipFile)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name
                val segments = name.trimEnd('/').split('/')
                require(!name.startsWith("/") && segments.none { it == ".." || it.isEmpty() }) {
                    "The runtime archive contains an unsafe path."
                }
                val destination = File(staging, name)
                require(destination.canonicalPath.startsWith(staging.canonicalPath + File.separator)) {
                    "The runtime archive contains a path outside the installation directory."
                }
                if (name == "SYMLINKS.txt") {
                    zip.bufferedReader().readLines().forEach { line ->
                        val separator = line.indexOf('←')
                        require(separator > 0 && separator < line.lastIndex) {
                            "The runtime archive contains invalid symbolic-link metadata."
                        }
                        val target = line.substring(0, separator).trim()
                        val linkPath = line.substring(separator + 1).trim().removePrefix("./")
                        val linkSegments = linkPath.split('/')
                        require(
                            target.isNotBlank() && linkPath.isNotBlank() &&
                                !linkPath.startsWith("/") &&
                                linkSegments.none { it == ".." || it.isEmpty() },
                        ) {
                            "The runtime archive contains invalid symbolic-link metadata."
                        }
                        symlinks += linkPath to target
                    }
                } else if (entry.isDirectory) {
                    check(destination.mkdirs() || destination.isDirectory) {
                        "Could not create runtime directory."
                    }
                } else {
                    check(destination.parentFile?.mkdirs() == true || destination.parentFile?.isDirectory == true) {
                        "Could not create a runtime directory."
                    }
                    FileOutputStream(destination).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = zip.read(buffer)
                            if (count < 0) break
                            uncompressedBytes += count
                            if (uncompressedBytes > MAX_UNCOMPRESSED_BYTES) {
                                throw IOException("The embedded runtime expands beyond the allowed size.")
                            }
                            output.write(buffer, 0, count)
                        }
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        symlinks.forEach { (relativePath, target) ->
            val link = File(staging, relativePath)
            require(link.canonicalPath.startsWith(staging.canonicalPath + File.separator)) {
                "The runtime archive contains a symbolic link outside the installation directory."
            }
            val bootstrapPrefix = "/data/data/${appContext.packageName}/files/usr"
            val resolvedTarget = if (target.startsWith("/")) {
                require(target == bootstrapPrefix || target.startsWith("$bootstrapPrefix/")) {
                    "The runtime archive contains a symbolic link outside its installation directory."
                }
                target
            } else {
                val resolved = link.toPath().parent.resolve(target).normalize()
                require(resolved.startsWith(staging.toPath())) {
                    "The runtime archive contains a symbolic link outside its installation directory."
                }
                target
            }
            check(link.parentFile?.mkdirs() == true || link.parentFile?.isDirectory == true) {
                "Could not create a symbolic link directory."
            }
            Os.symlink(resolvedTarget, link.absolutePath)
        }
        java.nio.file.Files.walkFileTree(
            staging.toPath(),
            object : java.nio.file.SimpleFileVisitor<java.nio.file.Path>() {
                override fun visitFile(
                    file: java.nio.file.Path,
                    attrs: java.nio.file.attribute.BasicFileAttributes,
                ): java.nio.file.FileVisitResult {
                    if (attrs.isRegularFile && !java.nio.file.Files.isSymbolicLink(file)) {
                        Os.chmod(file.toString(), 0b111_000_000)
                    }
                    return java.nio.file.FileVisitResult.CONTINUE
                }
            },
        )
    }

    private fun deviceAbi(): String {
        val supported = Build.SUPPORTED_ABIS.toSet()
        return when {
            "arm64-v8a" in supported -> "aarch64"
            "armeabi-v7a" in supported -> "arm"
            "x86_64" in supported -> "x86_64"
            "x86" in supported -> "i686"
            else -> throw IOException("This device's CPU architecture is not supported.")
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun deleteTree(path: File) {
        if (!path.exists()) return
        java.nio.file.Files.walkFileTree(path.toPath(), object : java.nio.file.SimpleFileVisitor<java.nio.file.Path>() {
            override fun visitFile(
                file: java.nio.file.Path,
                attrs: java.nio.file.attribute.BasicFileAttributes,
            ): java.nio.file.FileVisitResult {
                java.nio.file.Files.delete(file)
                return java.nio.file.FileVisitResult.CONTINUE
            }

            override fun postVisitDirectory(
                dir: java.nio.file.Path,
                error: IOException?,
            ): java.nio.file.FileVisitResult {
                if (error != null) throw error
                java.nio.file.Files.delete(dir)
                return java.nio.file.FileVisitResult.CONTINUE
            }
        })
    }

    @Serializable
    private data class RuntimeManifest(
        val version: String,
        val applicationId: String,
        val architectures: Map<String, RuntimeArchive>,
    )

    @Serializable
    private data class RuntimeArchive(
        val file: String,
        val sha256: String,
    )

    private companion object {
        const val RUNTIME_VERSION = "dots-termux-runtime-v1"
        const val MAX_ARCHIVE_BYTES = 200L * 1024 * 1024
        const val MAX_UNCOMPRESSED_BYTES = 500L * 1024 * 1024
        const val RELEASE_URL =
            "https://github.com/Lost39/Dots/releases/download/dots-termux-runtime-v1"
    }
}
