package com.nexo.nativeapp.nativeengine

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NativeRuntimeConfigFileTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun writesSessionConfigAndDeletesItAfterUse() {
        val privateDir = temporaryFolder.newFolder("private")
        val store = NativeRuntimeConfigFile(privateDir)
        val config = """{"outbounds":[{"protocol":"vless","settings":{"id":"sensitive-id"}}]}"""

        val file = store.write(config)

        assertEquals("xray-session.json", file.name)
        assertEquals(config, file.readText(Charsets.UTF_8))
        assertTrue(file.isFile)
        store.delete(file)
        assertFalse(file.exists())
    }

    @Test
    fun rejectsEmptyAndOversizedConfigsBeforeCreatingFiles() {
        val privateDir = temporaryFolder.newFolder("invalid")
        val store = NativeRuntimeConfigFile(privateDir, maxConfigBytes = 16)

        assertTrue(runCatching { store.write(" ") }.isFailure)
        assertTrue(runCatching { store.write("x".repeat(17)) }.isFailure)
        // UTF-16 length is below 16, but UTF-8 encoding exceeds the byte limit.
        assertTrue(runCatching { store.write("😀".repeat(5)) }.isFailure)
        assertEquals(0, privateDir.listFiles()?.size ?: 0)
    }

    @Test
    fun refusesToOverwriteAnExistingSessionConfigAcrossStoreInstances() {
        val privateDir = temporaryFolder.newFolder("single-owner")
        val firstStore = NativeRuntimeConfigFile(privateDir)
        val secondStore = NativeRuntimeConfigFile(privateDir)
        val original = """{"outbounds":[{"tag":"first","protocol":"vless"}]}"""
        val replacement = """{"outbounds":[{"tag":"second","protocol":"vless"}]}"""

        val ownedFile = firstStore.write(original)

        assertTrue(runCatching { secondStore.write(replacement) }.isFailure)
        assertEquals(original, ownedFile.readText(Charsets.UTF_8))
    }

    @Test
    fun refusesToDeleteFileOutsideRuntimeSessionDirectory() {
        val privateDir = temporaryFolder.newFolder("runtime")
        val outside = temporaryFolder.newFile("unrelated.json")
        val store = NativeRuntimeConfigFile(privateDir)

        assertTrue(runCatching { store.delete(outside) }.isFailure)
        assertTrue(outside.exists())
    }

    @Test
    fun refusesSessionConfigTargetThatResolvesThroughSymlink() {
        val privateDir = temporaryFolder.newFolder("symlink-runtime")
        val unrelated = temporaryFolder.newFile("unrelated-session-data")
        unrelated.writeText("must-not-be-overwritten")
        val target = File(privateDir, "xray-session.json")
        Files.createSymbolicLink(target.toPath(), unrelated.toPath())
        val store = NativeRuntimeConfigFile(privateDir)

        assertTrue(runCatching { store.write("""{"outbounds":[]}""") }.isFailure)
        assertEquals("must-not-be-overwritten", unrelated.readText())
    }

    @Test
    fun refusesMissingOrNonDirectoryRuntimeRoot() {
        val missing = File(temporaryFolder.root, "missing")
        assertTrue(runCatching { NativeRuntimeConfigFile(missing) }.isFailure)
        val regularFile = temporaryFolder.newFile("not-a-dir")
        assertTrue(runCatching { NativeRuntimeConfigFile(regularFile) }.isFailure)
    }
}
