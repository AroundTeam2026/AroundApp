// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.e2e

import com.github.aroundteam2026.aroundapp.model.connectivity.FakeConnectivityRepository
import com.github.aroundteam2026.aroundapp.testing.SETUP_TIMEOUT_MS
import com.google.android.gms.tasks.Task
import com.google.firebase.Firebase
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/**
 * The device's connection in an end-to-end test that takes the app offline (#884): pass it to
 * [E2eRule], which hands [connectivity] to the app in place of Android's, and puts the device back
 * online after the test.
 *
 * The app reaches the emulators through `adb reverse`, which turning off Wi-Fi or mobile data
 * leaves up, so going offline is two switches: what the app's screens are told ([connectivity]),
 * and whether the app's Firestore reaches the server. Both stay off for a phone that is offline;
 * [dropTheServer] turns off only the second, as when the connection drops right after an action,
 * before the phone notices.
 */
class DeviceConnection {
  /** What the app's screens are told about the connection; online at first. */
  val connectivity = FakeConnectivityRepository(online = true)

  /** Takes the phone offline: the screens are told, and Firestore reads only its cache. */
  fun goOffline() {
    dropTheServer()
    connectivity.online.value = false
  }

  /**
   * Cuts Firestore off the server while the screens still think the phone is online, as in the
   * moment after the connection dropped: a write stays on the phone, waiting to send.
   */
  fun dropTheServer() = firestore { disableNetwork() }

  /** Puts the phone back online: Firestore sends what waited, and the screens are told. */
  fun goOnline() {
    firestore { enableNetwork() }
    connectivity.online.value = true
  }

  /** Runs [switch] on the app's Firestore and waits until it took effect. */
  private fun firestore(switch: FirebaseFirestore.() -> Task<Void>) = runBlocking {
    withTimeout(SETUP_TIMEOUT_MS) { Firebase.firestore.switch().await() }
  }
}
