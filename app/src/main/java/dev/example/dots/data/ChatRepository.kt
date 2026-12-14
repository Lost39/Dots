package dev.example.dots.data

import kotlinx.coroutines.flow.Flow
import java.util.UUID

class ChatRepository(
    private val dao: ChatDao,
) {
    fun observeConversations(): Flow<List<ConversationEntity>> = dao.observeConversations()

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        dao.observeMessages(conversationId)

    suspend fun getMessages(conversationId: String): List<MessageEntity> =
        dao.getMessages(conversationId)

    suspend fun createConversation(firstUserMessage: String, now: Long = System.currentTimeMillis()): ConversationEntity {
        val conversation = ConversationEntity(
            id = UUID.randomUUID().toString(),
            title = autoTitle(firstUserMessage),
            createdAt = now,
            updatedAt = now,
        )
        dao.insertConversation(conversation)
        return conversation
    }

    suspend fun appendMessage(
        id: String = UUID.randomUUID().toString(),
        conversationId: String,
        role: String,
        content: String,
        now: Long = System.currentTimeMillis(),
    ): MessageEntity {
        val message = MessageEntity(
            id = id,
            conversationId = conversationId,
            role = role,
            content = content,
            createdAt = now,
        )
        dao.insertMessage(message)
        dao.updateConversationTimestamp(conversationId, now)
        return message
    }

    suspend fun deleteConversation(conversationId: String) {
        dao.deleteConversation(conversationId)
    }

    companion object {
        private const val MAX_TITLE_LENGTH = 40

        fun autoTitle(firstMessage: String): String {
            val normalized = firstMessage.replace(Regex("\\s+"), " ").trim()
            if (normalized.isEmpty()) return "New chat"
            return if (normalized.length <= MAX_TITLE_LENGTH) {
                normalized
            } else {
                normalized.take(MAX_TITLE_LENGTH - 3).trimEnd() + "..."
            }
        }
    }
}
