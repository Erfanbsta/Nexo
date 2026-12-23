package com.nexo.nativeapp.nativeengine

import android.net.LocalServerSocket
import android.os.ParcelFileDescriptor
import android.system.Os
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeTun2SocksFdHandoffTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun transfersExactlyOneTunDescriptorUsingPinnedCommandByte() {
        val privateDir = temporaryFolder.newFolder("tun-handoff")
        val socketPath = File(privateDir, "nexo-tun-fd-${UUID.randomUUID()}")
        val server = LocalServerSocket(socketPath.name)
        val failure = AtomicReference<Throwable?>()
        val worker = Thread {
            try {
                server.accept().use { peer ->
                    peer.soTimeout = 3_000
                    assertEquals(
                        NativeTun2SocksFdHandoff.COMMAND_SEND_TUN_FD,
                        peer.inputStream.read(),
                    )
                    val received = peer.ancillaryFileDescriptors.orEmpty()
                    assertEquals(1, received.size)
                    received.forEach { Os.close(it) }
                    assertEquals(-1, peer.inputStream.read())
                }
            } catch (error: Throwable) {
                failure.set(error)
            }
        }
        val pipe = ParcelFileDescriptor.createPipe()
        try {
            worker.start()
            val handoff = NativeTun2SocksFdHandoff(\n                privateDir,\n                socketPath,\n                socketNamespace = android.net.LocalSocketAddress.Namespace.ABSTRACT,\n            )
            assertTrue(handoff.send(pipe[0].fileDescriptor, { true }, { true }))
            worker.join(4_000)
            assertFalse("FD receiver did not finish", worker.isAlive)
            failure.get()?.let { throw AssertionError("FD receiver failed", it) }
            assertTrue("service must retain the original TUN descriptor", pipe[0].fileDescriptor.valid())
        } finally {
            pipe.forEach { runCatching { it.close() } }
            runCatching { server.close() }
            runCatching { socketPath.delete() }
            worker.interrupt()
        }
    }

    @Test
    fun refusesTransferWhenSessionIsNoLongerOwned() {
        val privateDir = temporaryFolder.newFolder("revoked-handoff")
        val socketPath = File(privateDir, "nexo-tun-fd-${UUID.randomUUID()}")
        val pipe = ParcelFileDescriptor.createPipe()
        try {
            val handoff = NativeTun2SocksFdHandoff(
                privateDir,
                socketPath,
                socketNamespace = android.net.LocalSocketAddress.Namespace.ABSTRACT,\n                pause = { error("A revoked session must not retry.") },
            )
            assertFalse(handoff.send(pipe[0].fileDescriptor, { false }, { true }))
            assertTrue(pipe[0].fileDescriptor.valid())
        } finally {
            pipe.forEach { runCatching { it.close() } }
        }
    }

    @Test
    fun rejectsSocketPathOutsidePrivateRuntimeDirectory() {
        val privateDir = temporaryFolder.newFolder("private")
        val outsideDir = temporaryFolder.newFolder("outside")
        val socketPath = File(outsideDir, "nexo-tun-fd-${UUID.randomUUID()}")
        assertTrue(runCatching {
            NativeTun2SocksFdHandoff(privateDir, socketPath)
        }.isFailure)
    }
}
