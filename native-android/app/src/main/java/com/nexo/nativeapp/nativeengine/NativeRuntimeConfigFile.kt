package com.nexo.nativeapp.nativeengine

import java.io.File
import java.io.FileOutputStream
import java.nio.charset.Charset
import java.security.SecureRandom

/**
 * Writes per-session Xray JSON into app-private no-backup storage.
 * Caller must pass a Context.noBackupFilesDir child and delete after runtime shutdown.
 * Never log or back up the contents.
 */
internal class NativeRuntimeConfigFile(
    privateDir: File,
    private val maxConfigBytes: Int = NativeVpnSessionCoordinator.MAX_CONFIG_BYTES,
    private val random: SecureRandom = SecureRandom(),
) {
    private val root = privateDir.canonicalFile

    init {
        require(maxConfigBytes in 1..NativeVpnSessionCoordinator.MAX_CONFIG_BYTES)
        require(root.isDirectory) { "Private Native runtime directory is unavailable." }
    }

    fun write(configJson: String): File {
        require(configJson.isNotBlank()) { "Xray config is empty." }
        val bytes = configJson.toByteArray(Charset.forName("UTF-8"))
        require(bytes.size <= maxConfigBytes) { "Xray config exceeds the Native engine limit." }
        val target = File(root, CONFIG_FILE_NAME).canonicalFile
        require(target.parentFile == root) { "Native config path escaped its private directory." }
        val temporary = File(root, ".nexo-xray-" + random.nextLong().toString(16) + ".tmp")
        require(temporary.parentFile == root) { "Native config temporary path escaped its private directory." }
        try {
            FileOutputStream(temporary).use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            check(temporary.setReadable(false, false) && temporary.setReadable(true, true)) {
                "Could not restrict Native runtime config permissions."
            }
            check(temporary.setWritable(false, false) && temporary.setWritable(true, true)) {
                "Could not restrict Native runtime config permissions."
            }
            check(temporary.renameTo(target)) { "Could not atomically publish Native runtime config." }
            check(target.isFile && target.length() == bytes.size.toLong()) {
                "Native runtime config was not written completely."
            }
            return target
        } catch (failure: Throwable) {
            // Do not delete target here: it may be a previously valid session config
            // if the atomic rename failed. Only our unique temporary file is ours.
            temporary.delete()
            throw failure
        } finally {
            bytes.fill(0)
        }
    }

    fun delete(file: File) {
        val canonical = file.canonicalFile
        require(canonical.parentFile == root && canonical.name == CONFIG_FILE_NAME) {
            "Refusing to delete a config outside the Native runtime session path."
        }
        if (canonical.exists()) {
            check(canonical.delete()) { "Could not remove Native runtime config." }
        }
    }

    companion object {
        private const val CONFIG_FILE_NAME = "xray-session.json"
    }
}
