package com.example.core.di

import android.content.Context
import com.example.core.database.NeuronDatabase
import com.example.core.security.AndroidKeystoreCredentialVault
import com.example.core.security.CredentialVault
import com.example.engine.rag.FileVectorStore
import com.example.engine.rag.RagRetriever
import com.example.engine.tool.ToolExecutor
import com.example.engine.workflow.BackupEngine
import com.example.engine.workflow.WorkflowExecutor
import com.example.integrations.llama.LocalLlamaRuntime
import java.io.File

/**
 * Clean constructor-injection service locator composing all NEURON layers without heavy DI frameworks.
 */
class AppContainer(val context: Context) {
    val database: NeuronDatabase by lazy { NeuronDatabase.getInstance(context) }
    val credentialVault: CredentialVault by lazy { AndroidKeystoreCredentialVault(context) }
    val vectorStore: FileVectorStore by lazy { FileVectorStore(File(context.filesDir, "vectors")) }
    val documentsDir: File by lazy { File(context.filesDir, "documents").apply { mkdirs() } }
    val localModelsDir: File by lazy { File(context.filesDir, "local_models").apply { mkdirs() } }
    val backupsDir: File by lazy { File(context.filesDir, "backups").apply { mkdirs() } }

    val ragRetriever: RagRetriever by lazy {
        RagRetriever(database.knowledgeDao(), vectorStore)
    }

    val toolExecutor: ToolExecutor by lazy {
        ToolExecutor(database.toolWorkflowDao(), database.agentDao())
    }

    val localLlamaRuntime: LocalLlamaRuntime by lazy {
        LocalLlamaRuntime()
    }

    val workflowExecutor: WorkflowExecutor by lazy {
        WorkflowExecutor(
            toolWorkflowDao = database.toolWorkflowDao(),
            agentDao = database.agentDao(),
            providerDao = database.providerDao(),
            credentialVault = credentialVault,
            ragRetriever = ragRetriever,
            toolExecutor = toolExecutor,
        )
    }

    val backupEngine: BackupEngine by lazy {
        BackupEngine(
            backupsDir = backupsDir,
            chatDao = database.chatDao(),
            knowledgeDao = database.knowledgeDao(),
            memoryDao = database.memoryDao(),
            agentDao = database.agentDao(),
            toolWorkflowDao = database.toolWorkflowDao(),
            systemDao = database.systemDao(),
        )
    }
}
