package dev.virtualpc11

import org.json.JSONObject

/** Persisted configuration for a VM. Disk paths are always under the app-private files directory. */
data class VmConfig(
    val id: String,
    val name: String,
    val memoryMiB: Int,
    val diskGiB: Int,
    val diskPath: String,
    val isoPath: String? = null
) {
    fun toJson() = JSONObject().put("id", id).put("name", name)
        .put("memoryMiB", memoryMiB).put("diskGiB", diskGiB)
        .put("diskPath", diskPath).put("isoPath", isoPath)

    companion object {
        fun fromJson(json: JSONObject) = VmConfig(
            id = json.getString("id"), name = json.getString("name"),
            memoryMiB = json.getInt("memoryMiB"), diskGiB = json.getInt("diskGiB"),
            diskPath = json.getString("diskPath"),
            isoPath = json.optString("isoPath").takeIf { it.isNotBlank() && it != "null" }
        )
    }
}
