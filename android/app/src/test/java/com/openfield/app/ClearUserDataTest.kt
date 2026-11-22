package com.openfield.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ClearUserDataTest {

    @Test
    fun clearAllUserData_clearsStructuredMemories() {
        val repoFile = File("src/main/java/com/openfield/app/data/repository/OpenFieldRepository.kt")
        val content = repoFile.readText()
        val clearMethodBody = content.substringAfter("suspend fun clearAllUserData()").substringBefore("// -------------------------------------------------------------")

        assertTrue(
            "clearAllUserData must call localMemoryManager.clearAll() to wipe structured user memories on reset",
            clearMethodBody.contains("localMemoryManager.clearAll()")
        )
    }
}
