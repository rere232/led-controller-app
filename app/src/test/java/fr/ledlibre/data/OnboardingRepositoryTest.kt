package fr.ledlibre.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OnboardingRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store by lazy { PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("o.preferences_pb") } }
    private var known = false
    private val repo by lazy { OnboardingRepository(store) { known } }

    @After fun tearDown() = scope.cancel()

    @Test fun shown_on_a_fresh_install() = runBlocking {
        assertTrue(repo.needed.first())
    }

    @Test fun not_shown_after_finishing_or_skipping() = runBlocking {
        repo.finish()
        assertFalse(repo.needed.first())
    }

    @Test fun not_shown_to_existing_users_with_a_known_strip() = runBlocking {
        known = true
        assertFalse(repo.needed.first())
    }

    @Test fun replay_shows_it_again_even_with_a_known_strip() = runBlocking {
        known = true
        repo.finish()
        repo.replay()
        assertTrue(repo.needed.first())
        repo.finish()
        assertFalse(repo.needed.first())
    }
}
