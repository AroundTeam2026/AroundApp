// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.presence

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.firebase.FirebaseApp
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PresenceRepositoryProviderTest {
  @Test
  fun servesOneFirestoreRepository() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    // Another test in this process may have initialized the default app already
    if (FirebaseApp.getApps(context).isEmpty()) FirebaseApp.initializeApp(context)
    assertTrue(PresenceRepositoryProvider.repository is PresenceRepositoryFirestore)
    assertSame(PresenceRepositoryProvider.repository, PresenceRepositoryProvider.repository)
  }
}
