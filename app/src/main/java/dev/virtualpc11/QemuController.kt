package dev.virtualpc11

import android.content.Context
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** Starts a real QEMU system-emulation process when a compatible executable is packaged. */
class QemuController(context: Context, private val onLog: (String) -> Unit) {
    private val app = context.applicationContext
    @Volatile private var process: Process? = null
    private val stopping = AtomicBoolean(false)
    val isRunning: Boolean get() = process?.isAlive == true

    @Synchronized fun start(vm: VmConfig) {
        check(!isRunning) { "Uma máquina virtual já está em execução." }
        val binary = File(app.applicationInfo.nativeLibraryDir, "libqemu-system-x86_64.so")
        check(binary.isFile && binary.canExecute()) {
            "Motor QEMU ausente. Inclua um qemu-system-x86_64 compilado para Android ARM64 em app/src/main/jniLibs/arm64-v8a/libqemu-system-x86_64.so. Este projeto não inclui um binário pré-compilado."
        }
        val disk = File(vm.diskPath)
        check(disk.isFile) { "O disco virtual persistente não foi encontrado: ${disk.name}" }
        stopping.set(false)
        // TCG is software CPU emulation; deliberately no claim of KVM/hardware acceleration.
        val args = mutableListOf(
            binary.absolutePath,
            "-name", vm.name,
            "-machine", "q35",
            "-accel", "tcg",
            "-cpu", "max",
            "-smp", "2",
            "-m", vm.memoryMiB.toString(),
            "-drive", "file=${disk.absolutePath},format=raw,if=ide",
            "-display", "vnc=127.0.0.1:0",
            "-monitor", "none",
            "-serial", "stdio",
            "-no-reboot"
        )
        vm.isoPath?.let { iso ->
            check(File(iso).isFile) { "A imagem ISO selecionada não foi encontrada." }
            args.addAll(listOf("-cdrom", iso, "-boot", "order=d"))
        }
        val p = try { ProcessBuilder(args).directory(File(vm.diskPath).parentFile).start() }
        catch (e: Exception) { throw IllegalStateException("Não foi possível iniciar QEMU: ${e.message}", e) }
        process = p
        Thread({ p.inputStream.bufferedReader().useLines { lines -> lines.forEach { onLog(it) } } }, "qemu-stdout").apply { isDaemon = true; start() }
        Thread({ p.errorStream.bufferedReader().useLines { lines -> lines.forEach { onLog(it) } } }, "qemu-stderr").apply { isDaemon = true; start() }
        Thread({
            val code = try { p.waitFor() } catch (_: InterruptedException) { -1 }
            process = null
            if (!stopping.get()) onLog("QEMU terminou (código $code). Consulte os diagnósticos; nenhum SO é simulado pela interface.")
        }, "qemu-wait").apply { isDaemon = true; start() }
    }

    @Synchronized fun stop() {
        val p = process ?: return
        stopping.set(true)
        p.destroy()
        Thread({
            try { if (!p.waitFor(4, java.util.concurrent.TimeUnit.SECONDS)) p.destroyForcibly() }
            catch (_: InterruptedException) { p.destroyForcibly() }
        }, "qemu-stop").apply { isDaemon = true; start() }
    }
}
