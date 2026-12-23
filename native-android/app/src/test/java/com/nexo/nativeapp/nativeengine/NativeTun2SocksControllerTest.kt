package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import java.util.concurrent.TimeUnit

class NativeTun2SocksControllerTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun startsForwarderWithPrivateConfigAndTransfersCallerOwnedTunDescriptor() {
        val nativeDir = temporaryFolder.newFolder("native")
        val privateDir = temporaryFolder.newFolder("private")
        executable(nativeDir, "libtun2socks.so")
        val child = FakeProcess()
        var command: List<String>? = null
        var transferredFd: FileDescriptor? = null
        var transferredSocket: String? = null
        val controller = NativeTun2SocksController(
            nativeDir,
            privateDir,
            processLauncher = NativeTun2SocksController.ProcessLauncher { args, _ ->
                command = args
                child
            },
            descriptorSender = NativeTun2SocksController.DescriptorSender { path, fd, owns, alive ->
                transferredSocket = path
                transferredFd = fd
                owns() && alive()
            },
        )
        val sessionConfig = NativeXraySessionConfig("{}", 24_321, "session-user", "session-password", 1500)
        val tunFile = File(privateDir, "tun-fd").apply { writeText("owned by caller") }

        FileInputStream(tunFile).use { tun ->
            assertTrue(controller.start(tun.fd, sessionConfig))
            assertTrue(controller.isAlive)
            assertEquals(tun.fd, transferredFd)
        }

        val args = requireNotNull(command)
        assertEquals(nativeDir.resolve("libtun2socks.so").absolutePath, args[0])
        assertEquals("-sock-path", args[1])
        assertEquals("-config", args[3])
        assertEquals(transferredSocket, args[2])
        assertFalse(args.joinToString(" ").contains("session-password", 1500))
        val configFile = File(args[4])
        assertTrue(configFile.isFile)
        assertTrue(configFile.readText().contains("session-password", 1500))
        val permissions = Files.getPosixFilePermissions(configFile.toPath())
        assertTrue(PosixFilePermission.OWNER_READ in permissions)
        assertTrue(PosixFilePermission.OWNER_WRITE in permissions)
        assertFalse(PosixFilePermission.GROUP_READ in permissions)
        assertFalse(PosixFilePermission.GROUP_WRITE in permissions)
        assertFalse(PosixFilePermission.OTHERS_READ in permissions)
        assertFalse(PosixFilePermission.OTHERS_WRITE in permissions)

        assertTrue(controller.stop())
        assertFalse(controller.isAlive)
        assertFalse(configFile.exists())
        assertFalse(File(requireNotNull(transferredSocket)).exists())
    }

    @Test
    fun failedDescriptorTransferStopsChildAndDeletesPrivateConfig() {
        val nativeDir = temporaryFolder.newFolder("failed-native")
        val privateDir = temporaryFolder.newFolder("failed-private")
        executable(nativeDir, "libtun2socks.so")
        val child = FakeProcess()
        var configFile: File? = null
        val controller = NativeTun2SocksController(
            nativeDir,
            privateDir,
            processLauncher = NativeTun2SocksController.ProcessLauncher { args, _ ->
                configFile = File(args[4])
                child
            },
            descriptorSender = NativeTun2SocksController.DescriptorSender { _, _, _, _ -> false },
        )
        val tunFile = File(privateDir, "tun-fd").apply { writeText("caller-owned") }

        FileInputStream(tunFile).use { tun ->
            assertFalse(controller.start(tun.fd, NativeXraySessionConfig("{}", 24_322, "user", "pass", 1500)))
        }

        assertFalse(child.isAlive)
        assertFalse(controller.isAlive)
        assertFalse(requireNotNull(configFile).exists())
    }

    @Test
    fun rejectsMissingForwarderBeforeStartingAChild() {
        val nativeDir = temporaryFolder.newFolder("missing-native")
        val privateDir = temporaryFolder.newFolder("missing-private")
        var launched = false
        val controller = NativeTun2SocksController(
            nativeDir,
            privateDir,
            processLauncher = NativeTun2SocksController.ProcessLauncher { _, _ ->
                launched = true
                FakeProcess()
            },
            descriptorSender = NativeTun2SocksController.DescriptorSender { _, _, _, _ -> true },
        )
        val tunFile = File(privateDir, "tun-fd").apply { writeText("caller-owned") }

        val failure = FileInputStream(tunFile).use { tun ->
            runCatching { controller.start(tun.fd, NativeXraySessionConfig("{}", 24_323, "user", "pass", 1500)) }
                .exceptionOrNull()
        }
        assertTrue(failure is IllegalStateException)
        assertFalse(launched)
    }

    private fun executable(directory: File, name: String) {
        File(directory, name).apply {
            writeText("#!/bin/sh\nexit 0\n")
            check(setExecutable(true))
        }
    }

    private class FakeProcess : Process() {
        private val monitor = Object()
        @Volatile private var alive = true
        @Volatile private var code = 0

        override fun getOutputStream(): OutputStream = ByteArrayOutputStream()
        override fun getInputStream(): InputStream = ByteArrayInputStream(byteArrayOf())
        override fun getErrorStream(): InputStream = ByteArrayInputStream(byteArrayOf())

        override fun waitFor(): Int = synchronized(monitor) {
            while (alive) monitor.wait()
            code
        }

        override fun waitFor(timeout: Long, unit: TimeUnit): Boolean = synchronized(monitor) {
            val deadline = System.nanoTime() + unit.toNanos(timeout)
            while (alive) {
                val remaining = deadline - System.nanoTime()
                if (remaining <= 0) return@synchronized false
                TimeUnit.NANOSECONDS.timedWait(monitor, remaining)
            }
            true
        }

        override fun exitValue(): Int {
            if (alive) throw IllegalThreadStateException("Process is still running.")
            return code
        }

        override fun destroy() = finish(0)
        override fun destroyForcibly(): Process {
            finish(137)
            return this
        }
        override fun isAlive(): Boolean = alive

        private fun finish(exitCode: Int) {
            synchronized(monitor) {
                code = exitCode
                alive = false
                monitor.notifyAll()
            }
        }
    }
}
