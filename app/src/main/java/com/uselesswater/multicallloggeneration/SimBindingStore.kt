package com.uselesswater.multicallloggeneration

import android.content.Context
import android.util.AtomicFile
import android.util.Base64
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest

/** 只在本机记住已确认的对应关系。每次都从当前账户中重新匹配，绝不从磁盘还原账户 ID。 */
internal class SimBindingStore(private val context: Context) {
    private companion object {
        val lock = Any()
        val record = Regex("[A-Za-z0-9+/]{43}:[A-Za-z0-9+/]{43}(:[A-Za-z0-9+/]{43})?")
    }

    private fun digest(value: String): String = Base64.encodeToString(
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()),
        Base64.NO_WRAP or Base64.NO_PADDING
    )

    private fun PhoneAccountFields.key() = digest("$component:$id")

    // 前半段用于排除两卡绑定同一账户；后半段同时核对卡槽、订阅与账户。
    private fun SimEntry.binding(key: String) = "$key:${digest("$slotIndex:$subscriptionId:$key")}"

    fun match(entry: SimEntry, allowed: Set<PhoneAccountFields>): PhoneAccountFields? {
        if (!entry.usable || entry.slotIndex !in 0..1) return null
        return access { bindings ->
            val saved = bindings[entry.slotIndex]
            if (saved.isEmpty()) return@access null
            val binding = saved.split(':', limit = 3).take(2).joinToString(":")
            val phone = allowed.singleOrNull {
                it.standardTelephony && it.id.isNotBlank() && entry.binding(it.key()) == binding
            }
            if (phone == null) bindings[entry.slotIndex] = ""
            phone
        }
    }

    /** 已经手动确认的卡标优先于其他历史记录的默认值；磁盘上只保留核对用的摘要。 */
    fun markerMatcher(entry: SimEntry, phone: PhoneAccountFields): ((List<SimMarker>) -> Boolean)? {
        if (entry.slotIndex !in 0..1) return null
        val prefix = entry.binding(phone.key()) + ":"
        val stored = access { it[entry.slotIndex] }?.takeIf { it.startsWith(prefix) } ?: return null
        return { markers -> stored == prefix + markerDigest(prefix, markers) }
    }

    private fun markerDigest(prefix: String, markers: List<SimMarker>) =
        digest(prefix + markers.sortedBy { it.column }.joinToString(";") { "${it.column}=${it.value}" })

    fun save(entry: SimEntry, phone: PhoneAccountFields, markers: List<SimMarker> = emptyList()): Boolean {
        if (!entry.usable || entry.slotIndex !in 0..1 || !phone.standardTelephony || phone.id.isBlank()) return false
        return access { bindings ->
            val key = phone.key()
            val other = 1 - entry.slotIndex
            if (bindings[other].startsWith("$key:")) bindings[other] = ""
            val binding = entry.binding(key)
            bindings[entry.slotIndex] = if (markers.isEmpty()) binding else "$binding:${markerDigest("$binding:", markers)}"
            true
        } ?: false
    }

    fun forget(slotIndex: Int): Boolean {
        if (slotIndex !in 0..1) return false
        return access { bindings ->
            bindings[slotIndex] = ""
            true
        } ?: false
    }

    /** 两个卡槽一次提交。读写异常只影响记忆功能，不影响当次手动核对。 */
    private fun <T> access(block: (MutableList<String>) -> T): T? = synchronized(lock) {
        try {
            val file = AtomicFile(File(context.noBackupFilesDir, "sim-bindings-v1"))
            val original = try {
                file.openRead().bufferedReader().use { it.readText() }
            } catch (e: FileNotFoundException) {
                if (file.baseFile.exists()) throw e
                "\n"
            }
            val bindings = original.split('\n').toMutableList()
            if (bindings.size != 2 || bindings.any { it.isNotEmpty() && !record.matches(it) } ||
                (bindings[0].isNotEmpty() && bindings[1].startsWith(bindings[0].substringBefore(':') + ":"))
            ) {
                file.delete()
                return@synchronized null
            }
            val result = block(bindings)
            val updated = bindings.joinToString("\n")
            if (original != updated) {
                val stream = file.startWrite()
                try {
                    stream.write(updated.toByteArray())
                    file.finishWrite(stream)
                } catch (e: Exception) {
                    file.failWrite(stream)
                    throw e
                }
                // 部分 Android 版本的 finishWrite 只记录错误，复读后才报告保存成功。
                if (file.openRead().bufferedReader().use { it.readText() } != updated) return@synchronized null
            }
            result
        } catch (_: Exception) {
            null
        }
    }
}
