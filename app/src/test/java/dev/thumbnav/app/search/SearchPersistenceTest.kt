package dev.thumbnav.app.search

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SearchPersistenceTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun reopenRetainsPinsAndAggregatesAndRevocationRetainsOnlyPins() = runBlocking {
        val file = folder.root.resolve("search.preferences_pb")
        val app = "example.test.notes"
        val now = HistoryWindowMs + 1000
        val source = UsageHistory().accumulate(now, setOf(app), sequenceOf(ForegroundChange(now - 300, app)))

        val writer = CoroutineScope(Dispatchers.IO + Job())
        try {
            PreferenceDataStoreFactory.create(scope = writer, produceFile = { file }).edit {
                it.togglePin(app)
                it.writeHistory(source)
            }
        } finally {
            writer.coroutineContext[Job]!!.cancelAndJoin()
        }

        val reader = CoroutineScope(Dispatchers.IO + Job())
        try {
            val persisted = PreferenceDataStoreFactory.create(scope = reader, produceFile = { file })
            val restored = persisted.data.first()
            assertEquals(setOf(app), restored.pins())
            assertEquals(source, restored.readHistory())
            persisted.edit { it.clearRanking() }
            val revoked = persisted.data.first()
            assertEquals(setOf(app), revoked.pins())
            assertEquals(UsageHistory(), revoked.readHistory())
            persisted.edit { it.togglePin(app) }
            assertEquals(emptySet<String>(), persisted.data.first().pins())
        } finally {
            reader.coroutineContext[Job]!!.cancelAndJoin()
        }
    }
}
