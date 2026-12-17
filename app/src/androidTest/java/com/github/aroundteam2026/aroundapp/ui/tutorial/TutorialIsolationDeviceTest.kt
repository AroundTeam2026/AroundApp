// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.tutorial

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import com.github.aroundteam2026.aroundapp.model.FirebaseAppContainer
import com.github.aroundteam2026.aroundapp.testing.FirebaseEmulator
import com.github.aroundteam2026.aroundapp.testing.SETUP_TIMEOUT_MS
import com.github.aroundteam2026.aroundapp.testing.TIMEOUT_MS
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.app
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * Plays every flow in [TutorialCatalog] over the app's real container, on the Auth and Firestore
 * emulators, signed in as the app would be, and checks the flow wrote no Firestore document and
 * queued no WorkManager work, which is how proofs reach Storage. A screen that reached past the
 * tutorial's sandbox to a real repository would do one or the other.
 */
@RunWith(Parameterized::class)
class TutorialIsolationDeviceTest(id: String) {
  @get:Rule(order = 0)
  val permissions: GrantPermissionRule = GrantPermissionRule.grant(*TUTORIAL_PERMISSIONS)
  @get:Rule(order = 1) val compose = createAndroidComposeRule<ComponentActivity>()

  private val flow = TutorialCatalog.App.all.single { it.id == id }
  private val context = InstrumentationRegistry.getInstrumentation().targetContext
  private lateinit var uid: String

  /**
   * Signs a fresh user of the flow's role in, with their profile, as the app is when it starts a
   * tutorial: the rules would refuse a stray write from anyone else, and the test would miss it.
   */
  @Before
  fun setUp(): Unit = runBlocking {
    // Before anything reaches Firebase, so a stray write lands on the emulator, never the project
    FirebaseEmulator.connect()
    withTimeout(SETUP_TIMEOUT_MS) {
      val email = "tutorial-${UUID.randomUUID()}@around.test"
      uid = Firebase.auth.createUserWithEmailAndPassword(email, "password123").await().user!!.uid
      Firebase.firestore
          .collection("users")
          .document(uid)
          .set(
              mapOf(
                  "displayName" to "Ada",
                  "role" to flow.role.name,
                  "createdAt" to Timestamp.now(),
              )
          )
          .await()
    }
  }

  @After fun tearDown() = Firebase.auth.signOut()

  @Test
  fun writesNothingReal() {
    val documents = documents()
    val work = work()

    compose.playTutorial(flow, FirebaseAppContainer(context), uid)

    // Firestore sends writes in the background, so give a stray one time to arrive
    runBlocking { Firebase.firestore.waitForPendingWrites().await() }
    assertEquals("Firestore documents written by ${flow.id}", documents, documents())
    assertEquals("WorkManager work queued by ${flow.id}", work, work())
  }

  /** Every work WorkManager knows of, whatever its state. */
  private fun work(): Set<UUID> = runBlocking {
    WorkManager.getInstance(context)
        .getWorkInfosFlow(WorkQuery.fromStates(*WorkInfo.State.entries.toTypedArray()))
        .first()
        .map { it.id }
        .toSet()
  }

  companion object {
    @JvmStatic
    @Parameterized.Parameters(name = "{0}")
    fun flows() = TutorialCatalog.App.all.map { it.id }
  }
}

/**
 * Every document of the app's project on the Firestore emulator, by path, with when it last
 * changed, read past the rules with one query over all collections.
 */
private fun documents(): Map<String, String> {
  val database = "projects/${Firebase.app.options.projectId}/databases/(default)"
  val url =
      "http://${FirebaseEmulator.HOST}:${FirebaseEmulator.FIRESTORE_PORT}/v1/$database/documents:runQuery"
  val query = JSONObject().put("from", JSONArray().put(JSONObject().put("allDescendants", true)))
  val connection = URL(url).openConnection() as HttpURLConnection
  try {
    connection.requestMethod = "POST"
    connection.setRequestProperty("Authorization", "Bearer owner")
    connection.setRequestProperty("Content-Type", "application/json")
    connection.connectTimeout = TIMEOUT_MS.toInt()
    connection.readTimeout = TIMEOUT_MS.toInt()
    connection.doOutput = true
    connection.outputStream.use {
      it.write(JSONObject().put("structuredQuery", query).toString().toByteArray())
    }
    check(connection.responseCode == HttpURLConnection.HTTP_OK) {
      "The emulator refused the query: ${connection.errorStream?.bufferedReader()?.readText()}"
    }
    val results = JSONArray(connection.inputStream.bufferedReader().readText())
    return (0 until results.length())
        .mapNotNull { results.getJSONObject(it).optJSONObject("document") }
        .associate { it.getString("name") to it.getString("updateTime") }
  } finally {
    connection.disconnect()
  }
}
