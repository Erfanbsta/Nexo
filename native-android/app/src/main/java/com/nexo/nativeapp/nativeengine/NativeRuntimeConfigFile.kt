package com.nexo.nativeapp.nativeengine

import java.io.File
import java.io.IOException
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
    private val fileName: String = XRAY_CONFIG_FILE_NAME,
) {
    private val root = privateDir.canonicalFile

    init {
        require(maxConfigBytes in 1..NativeVpnSessionCoordinator.MAX_CONFIG_BYTES)
        require(fileName in ALLOWED_CONFIG_FILE_NAMES) { "Native runtime config filename is not allowed." }
        require(root.isDirectory) { "Private Native runtime directory is unavailable." }
    }

    /** Writes the config and returns a closeable owner for session teardown. */
    fun writeOwned(configJson: String): NativeRuntimeConfigFileResource {
        val file = write(configJson)
        return NativeRuntimeConfigFileResource(this, file)
    }

    fun write(configJson: String): File = synchronized(FILE_WRITE_LOCK) {
        require(configJson.isNotBlank()) { "Xray config is empty." }
        // UTF-8 byte length is never smaller than Kotlin's UTF-16 code-unit
        // count, so reject obviously oversized input before allocating a copy.
        require(configJson.length <= maxConfigBytes) { "Xray config exceeds the Native engine limit." }
        val bytes = configJson.toByteArray(Charset.forName("UTF-8"))
        require(bytes.size <= maxConfigBytes) { "Xray config exceeds the Native engine limit." }
        val target = File(root, fileName).canonicalFile
        require(target.parentFile == root && target.name == fileName) {
            "Native config path escaped its private directory or resolves through a symlink."
        }
        // Session config names are single-owner resources. Replacing an existing
        // target could mutate a live child's config and let an older owner delete
        // a newer session's file during teardown. Serialize all store instances
        // in this process and refuse to overwrite an existing session file.
        check(!target.exists()) { "A Native runtime config already exists for this session." }
        val temporary = createPrivateTemporaryFile()
        var published = false
        try {
            FileOutputStream(temporary, false).use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            check(temporary.renameTo(target)) { "Could not atomically publish Native runtime config." }
            published = true
            check(target.isFile && target.length() == bytes.size.toLong()) {
                "Native runtime config was not written completely."
            }
            target
        } catch (failure: Throwable) {
            // If publication succeeded but post-rename verification failed, no
            // resource owner will be returned to delete the credential-bearing
            // target. Remove our just-published target rather than leave plaintext
            // session material behind. Before publication, only the unique temp is ours.
            val ownedFile = if (published) target else temporary
            if (ownedFile.exists() && !ownedFile.delete()) {
                failure.addSuppressed(IOException("Could not remove incomplete Native runtime config."))
            }
            throw failure
        } finally {
            bytes.fill(0)
        }
    }

    /**
     * Reserve a unique temporary path atomically and restrict permissions before
     * writing config bytes. Random names alone are not an exclusive create.
     */
    private fun createPrivateTemporaryFile(): File {
        repeat(MAX_TEMP_FILE_ATTEMPTS) {
            val candidate = File(root, ".nexo-xray-" + random.nextLong().toULong().toString(16) + ".tmp")
            require(candidate.parentFile == root) { "Native config temporary path escaped its private directory." }
            if (!candidate.createNewFile()) return@repeat
            val privatePermissions =
                candidate.setReadable(false, false) && candidate.setReadable(true, true) &&
                    candidate.setWritable(false, false) && candidate.setWritable(true, true)
            if (privatePermissions) return candidate
            candidate.delete()
            error("Could not restrict Native runtime config permissions.")
        }
        error("Could not reserve a unique Native runtime config temporary file.")
    }

    fun delete(file: File) {
        val canonical = file.canonicalFile
        require(canonical.parentFile == root && canonical.name == fileName) {
            "Refusing to delete a config outside the Native runtime session path."
        }
        if (canonical.exists()) {
            check(canonical.delete()) { "Could not remove Native runtime config." }
        }
    }

    companion object {
        const val XRAY_CONFIG_FILE_NAME = "xray-session.json"
        const val TUN2SOCKS_CONFIG_FILE_NAME = "tun2socks-session.yaml"
        private val ALLOWED_CONFIG_FILE_NAMES = setOf(XRAY_CONFIG_FILE_NAME, TUN2SOCKS_CONFIG_FILE_NAME)
        private const val MAX_TEMP_FILE_ATTEMPTS = 16
        private val FILE_WRITE_LOCK = Any()
    }
}
