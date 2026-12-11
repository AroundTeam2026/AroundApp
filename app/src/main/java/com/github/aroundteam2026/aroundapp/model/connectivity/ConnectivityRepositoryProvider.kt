// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.connectivity

import android.content.Context
import androidx.annotation.VisibleForTesting

/** Builds the app's [ConnectivityRepository], so ViewModels never depend on an implementation. */
object ConnectivityRepositoryProvider {
  /**
   * What [repository] serves instead of the device's connection while set, so an end-to-end test
   * can take the whole app offline and back online. Null in the app.
   */
  @VisibleForTesting internal var override: ConnectivityRepository? = null

  /** The repository to use; any context will do, since the repository keeps only the app's. */
  fun repository(context: Context): ConnectivityRepository =
      override ?: ConnectivityManagerRepository(context)
}
