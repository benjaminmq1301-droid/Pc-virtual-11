package dev.virtualpc11

import android.content.Context
import org.json.JSONArray
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID

/** Private-app storage for VM metadata and sparse raw disks. */
class VmStore(context: Context) {
    private val root = File(context.filesDir, "virtual-machines").apply { mkdirs() }
    private val metadata = File(root, "machines.json")

    @Synchronized fun list(): List<VmConfig> = try {
        val array = JSONArray(metadata.takeIf { it.exists() }?.readText() ?: "[]")
        (0 until array.length()).map { VmConfig.fromJson(array.getJSONObject(it)) }
    } catch (_: Exception) { emptyList() }

    @Synchronized fun create(name: String, memoryMiB: Int, diskGiB: Int): VmConfig {
        require(name.isNotBlank()) { "Informe um nome para a máquina." }
        require(memoryMiB in 1024..32768) { "A RAM deve estar entre 1024 e 32768 MiB." }
        require(diskGiB in 8..512) { "O disco deve estar entre 8 e 512 GiB." }
        val id = UUID.randomUUID().toString()
        val dir = File(root, id).apply { check(mkdirs()) { "Não foi possível criar a pasta privada da VM." } }
        val disk = File(dir, "disk.raw")
        val required = diskGiB.toLong() * 1024L * 1024L * 1024L
        try { RandomAccessFile(disk, "rw").use { it.setLength(required) } }
        catch (e: Exception) { dir.deleteRecursively(); throw IllegalStateException("Falha ao criar disco virtual: ${e.message}", e) }
        val vm = VmConfig(id, name.trim(), memoryMiB, diskGiB, disk.absolutePath)
        save(list() + vm)
        return vm
    }

    @Synchronized fun setIso(vm: VmConfig) { save(list().map { if (it.id == vm.id) vm else it }) }

    @Synchronized fun delete(vm: VmConfig) {
        File(root, vm.id).deleteRecursively()
        save(list().filterNot { it.id == vm.id })
    }

    @Synchronized private fun save(items: List<VmConfig>) {
        val array = JSONArray()
        items.forEach { array.put(it.toJson()) }
        val temp = File(root, "machines.json.tmp")
        temp.writeText(array.toString())
        if (metadata.exists()) metadata.delete()
        check(temp.renameTo(metadata)) { "Não foi possível salvar a configuração das máquinas." }
    }

    fun vmDirectory(vm: VmConfig) = File(root, vm.id)
}
