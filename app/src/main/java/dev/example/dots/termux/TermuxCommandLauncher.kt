package dev.example.dots.termux

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

enum class ManagedHostAction(
    val label: String,
    val description: String,
    val command: String,
    val background: Boolean,
) {
    Setup(
        label = "Set up FreeLLMAPI",
        description = "Install the selected FreeLLMAPI project and its Termux dependencies.",
        command = """
            set -eu
            pkg update -y
            pkg install -y nodejs-lts git util-linux procps
            if [ ! -f "${'$'}HOME/freellmapi/package.json" ]; then
              if [ -e "${'$'}HOME/freellmapi" ]; then
                echo "The target folder exists but is not a FreeLLMAPI checkout."
                exit 1
              fi
              git clone --depth 1 https://github.com/tashfeenahmed/freellmapi.git "${'$'}HOME/freellmapi"
            fi
            cd "${'$'}HOME/freellmapi"
            npm install --no-audit --no-fund
        """.trimIndent(),
        background = false,
    ),
    Start(
        label = "Start local server",
        description = "Start only the FreeLLMAPI processes from the managed project directory.",
        command = """
            set -eu
            repo="${'$'}HOME/freellmapi"
            pid_file="${'$'}HOME/.dots-freellmapi.pid"
            log_file="${'$'}HOME/.dots-freellmapi.log"
            if [ ! -f "${'$'}repo/package.json" ]; then
              echo "FreeLLMAPI is not installed. Run Set up FreeLLMAPI first."
              exit 1
            fi
            if [ -f "${'$'}pid_file" ]; then
              pid="${'$'}(cat "${'$'}pid_file")"
              case "${'$'}pid" in ''|*[!0-9]*) pid="" ;; esac
              if [ -n "${'$'}pid" ] && [ -r "/proc/${'$'}pid/cwd" ] && [ "${'$'}(readlink -f "/proc/${'$'}pid/cwd")" = "${'$'}repo" ]; then
                exit 0
              fi
              rm -f "${'$'}pid_file"
            fi
            nohup setsid bash -c 'cd "${'$'}HOME/freellmapi" || exit 1; echo "${'$'}${'$'}" > "${'$'}HOME/.dots-freellmapi.pid"; exec npm run dev' >"${'$'}log_file" 2>&1 </dev/null &
        """.trimIndent(),
        background = true,
    ),
    Stop(
        label = "Stop local server",
        description = "Stop the process group recorded for this FreeLLMAPI install only.",
        command = """
            set -eu
            repo="${'$'}HOME/freellmapi"
            pid_file="${'$'}HOME/.dots-freellmapi.pid"
            if [ ! -f "${'$'}pid_file" ]; then
              exit 0
            fi
            pid="${'$'}(cat "${'$'}pid_file")"
            case "${'$'}pid" in ''|*[!0-9]*) rm -f "${'$'}pid_file"; exit 0 ;; esac
            if [ ! -r "/proc/${'$'}pid/cwd" ] || [ "${'$'}(readlink -f "/proc/${'$'}pid/cwd")" != "${'$'}repo" ]; then
              rm -f "${'$'}pid_file"
              exit 0
            fi
            process_group="${'$'}(ps -o pgid= -p "${'$'}pid" | tr -d '[:space:]')"
            if [ "${'$'}process_group" != "${'$'}pid" ]; then
              echo "Refusing to stop: the saved process is not the managed process-group leader."
              exit 1
            fi
            kill -TERM -- "-${'$'}pid"
            rm -f "${'$'}pid_file"
        """.trimIndent(),
        background = false,
    ),
    Logs(
        label = "View FreeLLMAPI logs",
        description = "Show the local FreeLLMAPI startup log in a Termux terminal.",
        command = """tail -n 100 "${'$'}HOME/.dots-freellmapi.log" """.trim(),
        background = false,
    ),
}

sealed interface TermuxLaunchResult {
    data object Started : TermuxLaunchResult
    data object NotInstalled : TermuxLaunchResult
    data object PermissionMissing : TermuxLaunchResult
    data class Failed(val message: String) : TermuxLaunchResult
}

object TermuxCommandLauncher {
    private const val TERMUX_PACKAGE = "com.termux"
    private const val RUN_COMMAND_PERMISSION = "com.termux.permission.RUN_COMMAND"
    private const val RUN_COMMAND_ACTION = "com.termux.RUN_COMMAND"
    private const val RUN_COMMAND_SERVICE = "com.termux.app.RunCommandService"

    fun launch(context: Context, action: ManagedHostAction): TermuxLaunchResult {
        if (!isTermuxInstalled(context)) return TermuxLaunchResult.NotInstalled
        if (ContextCompat.checkSelfPermission(context, RUN_COMMAND_PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            return TermuxLaunchResult.PermissionMissing
        }

        val intent = Intent(RUN_COMMAND_ACTION)
            .setClassName(TERMUX_PACKAGE, RUN_COMMAND_SERVICE)
            .putExtra("com.termux.RUN_COMMAND_PATH", "\$PREFIX/bin/bash")
            .putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", action.command))
            .putExtra("com.termux.RUN_COMMAND_WORKDIR", "~/")
            .putExtra("com.termux.RUN_COMMAND_BACKGROUND", action.background)
            .putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL", action.label)
            .putExtra("com.termux.RUN_COMMAND_COMMAND_DESCRIPTION", action.description)

        return try {
            context.startService(intent)
            TermuxLaunchResult.Started
        } catch (_: SecurityException) {
            TermuxLaunchResult.PermissionMissing
        } catch (error: IllegalArgumentException) {
            TermuxLaunchResult.Failed(error.message ?: "This Termux version does not support RUN_COMMAND.")
        } catch (error: IllegalStateException) {
            TermuxLaunchResult.Failed(error.message ?: "Android could not start the Termux command service.")
        }
    }

    fun openTermux(context: Context): TermuxLaunchResult {
        if (!isTermuxInstalled(context)) return TermuxLaunchResult.NotInstalled
        val intent = context.packageManager.getLaunchIntentForPackage(TERMUX_PACKAGE)
            ?: return TermuxLaunchResult.Failed("Termux does not expose a launchable terminal.")
        return try {
            context.startActivity(intent)
            TermuxLaunchResult.Started
        } catch (error: android.content.ActivityNotFoundException) {
            TermuxLaunchResult.Failed(error.message ?: "Android could not open Termux.")
        } catch (error: SecurityException) {
            TermuxLaunchResult.Failed(error.message ?: "Android blocked opening Termux.")
        }
    }

    private fun isTermuxInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(TERMUX_PACKAGE, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }
}
