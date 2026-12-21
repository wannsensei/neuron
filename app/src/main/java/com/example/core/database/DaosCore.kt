package com.example.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ProviderDao {
    @Query("SELECT * FROM providers WHERE deletedAt IS NULL ORDER BY createdAt ASC")
    fun observeProviders(): Flow<List<ProviderEntity>>

    @Query("SELECT * FROM providers WHERE deletedAt IS NULL ORDER BY createdAt ASC")
    suspend fun getAllProviders(): List<ProviderEntity>

    @Query("SELECT * FROM providers WHERE id = :id LIMIT 1")
    suspend fun getProviderById(id: String): ProviderEntity?

    @Upsert
    suspend fun upsertProvider(provider: ProviderEntity)

    @Query("DELETE FROM providers WHERE id = :id")
    suspend fun deleteProvider(id: String)

    @Query("SELECT * FROM credential_references WHERE providerId = :providerId ORDER BY rotatedAt DESC")
    fun observeCredentialRefs(providerId: String): Flow<List<CredentialReferenceEntity>>

    @Upsert
    suspend fun upsertCredentialRef(ref: CredentialReferenceEntity)

    @Query("DELETE FROM credential_references WHERE providerId = :providerId")
    suspend fun deleteCredentialRefsByProvider(providerId: String)

    @Query("SELECT * FROM ai_models ORDER BY isDefaultChat DESC, runtimeKind ASC, displayName ASC")
    fun observeAllModels(): Flow<List<AIModelEntity>>

    @Query("SELECT * FROM ai_models ORDER BY isDefaultChat DESC, displayName ASC")
    suspend fun getAllModels(): List<AIModelEntity>

    @Query("SELECT * FROM ai_models WHERE providerId = :providerId ORDER BY displayName ASC")
    suspend fun getModelsByProvider(providerId: String): List<AIModelEntity>

    @Query("SELECT * FROM ai_models WHERE id = :id LIMIT 1")
    suspend fun getModelById(id: String): AIModelEntity?

    @Query("SELECT * FROM ai_models WHERE providerId = :providerId AND externalId = :externalId LIMIT 1")
    suspend fun getModelByExternalId(providerId: String, externalId: String): AIModelEntity?

    @Upsert
    suspend fun upsertModel(model: AIModelEntity)

    @Upsert
    suspend fun upsertModels(models: List<AIModelEntity>)

    @Query("DELETE FROM ai_models WHERE id = :id")
    suspend fun deleteModel(id: String)

    @Query("SELECT * FROM routing_policies WHERE id = 'default' LIMIT 1")
    fun observeRoutingPolicy(): Flow<RoutingPolicyEntity?>

    @Query("SELECT * FROM routing_policies WHERE id = 'default' LIMIT 1")
    suspend fun getRoutingPolicy(): RoutingPolicyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoutingPolicy(policy: RoutingPolicyEntity)

    @Query("SELECT * FROM runtime_sessions ORDER BY startedAt DESC LIMIT 20")
    fun observeRuntimeSessions(): Flow<List<RuntimeSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRuntimeSession(session: RuntimeSessionEntity)
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM conversations WHERE deletedAt IS NULL ORDER BY isPinned DESC, updatedAt DESC")
    fun observeConversations(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE deletedAt IS NULL ORDER BY updatedAt DESC")
    suspend fun getAllConversations(): List<ConversationEntity>

    @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
    suspend fun getConversationById(id: String): ConversationEntity?

    @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
    fun observeConversation(id: String): Flow<ConversationEntity?>

    @Upsert
    suspend fun upsertConversation(conversation: ConversationEntity)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteConversation(id: String)

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC")
    fun observeMessages(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC")
    suspend fun getMessages(conversationId: String): List<MessageEntity>

    @Query("SELECT * FROM messages ORDER BY createdAt ASC")
    suspend fun getAllMessages(): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE id = :id LIMIT 1")
    suspend fun getMessageById(id: String): MessageEntity?

    @Upsert
    suspend fun upsertMessage(message: MessageEntity)

    @Update
    suspend fun updateMessage(message: MessageEntity)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun deleteMessage(id: String)

    @Query("DELETE FROM messages WHERE conversationId = :conversationId AND createdAt > :afterTimestamp")
    suspend fun deleteMessagesAfter(conversationId: String, afterTimestamp: Long)

    @Query("SELECT * FROM attachments WHERE messageId = :messageId")
    suspend fun getAttachmentsForMessage(messageId: String): List<AttachmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAttachment(attachment: AttachmentEntity)

    @Query("SELECT * FROM attachments WHERE messageId IN (SELECT id FROM messages WHERE conversationId = :conversationId)")
    fun observeAttachmentsForConversation(conversationId: String): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM message_branches WHERE conversationId = :conversationId")
    fun observeMessageBranches(conversationId: String): Flow<List<MessageBranchEntity>>

    @Query("SELECT * FROM message_branches WHERE conversationId = :conversationId")
    suspend fun getMessageBranches(conversationId: String): List<MessageBranchEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessageBranch(branch: MessageBranchEntity)

    @Query("DELETE FROM message_branches WHERE conversationId = :conversationId AND parentMessageId = :parentMessageId")
    suspend fun clearMessageBranch(conversationId: String, parentMessageId: String)

    @Query("SELECT * FROM message_parts WHERE messageId IN (SELECT id FROM messages WHERE conversationId = :conversationId) ORDER BY orderIndex ASC")
    fun observeMessagePartsForConversation(conversationId: String): Flow<List<MessagePartEntity>>

    @Query("SELECT * FROM message_parts WHERE messageId = :messageId ORDER BY orderIndex ASC")
    suspend fun getMessageParts(messageId: String): List<MessagePartEntity>

    @Upsert
    suspend fun upsertMessagePart(part: MessagePartEntity)
}
