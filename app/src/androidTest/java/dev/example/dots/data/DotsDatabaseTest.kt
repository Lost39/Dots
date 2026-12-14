package dev.example.dots.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DotsDatabaseTest {

    private lateinit var context: Context
    private val dbName = "dots_instrumented_test.db"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun roomPersistence_survivesDatabaseReopenAndCascadesDeletes() = runBlocking {
        val db1 = Room.databaseBuilder(context, DotsDatabase::class.java, dbName).build()
        val repo1 = ChatRepository(db1.chatDao())
        val conv = repo1.createConversation("How do I write Room tests?")
        repo1.appendMessage(conversationId = conv.id, role = "user", content = "How do I write Room tests?")
        repo1.appendMessage(conversationId = conv.id, role = "assistant", content = "Use AndroidJUnit4!")
        db1.close()

        val db2 = Room.databaseBuilder(context, DotsDatabase::class.java, dbName).build()
        val repo2 = ChatRepository(db2.chatDao())
        val conversations = repo2.observeConversations().first()
        assertEquals(1, conversations.size)
        assertEquals("How do I write Room tests?", conversations.first().title)

        val messages = repo2.getMessages(conv.id)
        assertEquals(2, messages.size)
        assertEquals("Use AndroidJUnit4!", messages[1].content)

        repo2.deleteConversation(conv.id)
        assertTrue(repo2.observeConversations().first().isEmpty())
        assertTrue(repo2.getMessages(conv.id).isEmpty())
        db2.close()
    }
}
