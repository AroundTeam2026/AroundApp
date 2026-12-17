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
 *
 * The flow plays under rules that allow every write: the real rules refuse most writes about the
 * sandbox's quests and bookings, as they aren't in Firestore, and a refused write leaves nothing to
 * find.
 */
@RunWith(Parameterized::class)
class TutorialIsolationDeviceTest(id: String) {
  @get:Rule(order = 0)
  val permissions: GrantPermissionRule = GrantPermissionRule.grant(*TUTORIAL_PERMISSIONS)
  @get:Rule(order = 1) val compose = createAndroidComposeRule<ComponentActivity>()

  private val flow = TutorialCatalog.App.all.single { it.id == id }
  private val context = InstrumentationRegistry.getInstrumentation().targetContext
  private lateinit var uid: String
  private var rules: String? = null

  /**
   * Signs a fresh user of the flow's role in, with their profile, as the app is when it starts a
   * tutorial, then opens the rules.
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
    rules = emulator("GET", RULES)
    emulator("PUT", RULES, OPEN_RULES)
  }

  /** Puts the real rules back, for the tests that check them. */
  @After
  fun tearDown() {
    rules?.let { emulator("PUT", RULES, it) }
    Firebase.auth.signOut()
  }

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

/** Rules that allow every read and write, as the emulator takes them. */
private val OPEN_RULES =
    JSONObject.quote(
            "rules_version = '2'; service cloud.firestore { match /databases/{database}/documents " +
                "{ match /{document=**} { allow read, write: if true; } } }"
        )
        .let { """{"rules": {"files": [{"content": $it}]}}""" }

/** The emulator's rules for the app's project. */
private val RULES
  get() = "emulator/v1/projects/${Firebase.app.options.projectId}:securityRules"

/**
 * Every document of the app's project on the Firestore emulator, by path, with when it last
 * changed, read past the rules with one query over all collections. Notification tokens are left
 * out: FCM saves the phone's for whoever is signed in whenever it answers, which can be mid-flow,
 * and a tutorial's own tokens go to the sandbox.
 */
private fun documents(): Map<String, String> {
  val query = JSONObject().put("from", JSONArray().put(JSONObject().put("allDescendants", true)))
  val results =
      JSONArray(
          emulator(
              "POST",
              "v1/projects/${Firebase.app.options.projectId}/databases/(default)/documents:runQuery",
              JSONObject().put("structuredQuery", query).toString(),
          )
      )
  return (0 until results.length())
      .mapNotNull { results.getJSONObject(it).optJSONObject("document") }
      .associate { it.getString("name") to it.getString("updateTime") }
      .filterKeys { "/tokens/" !in it }
}

/**
 * Sends [body] to the Firestore emulator's [path] as its owner, past the rules, and returns the
 * answer.
 */
private fun emulator(method: String, path: String, body: String? = null): String {
  val url = "http://${FirebaseEmulator.HOST}:${FirebaseEmulator.FIRESTORE_PORT}/$path"
  val connection = URL(url).openConnection() as HttpURLConnection
  try {
    connection.requestMethod = method
    connection.setRequestProperty("Authorization", "Bearer owner")
    connection.setRequestProperty("Content-Type", "application/json")
    connection.connectTimeout = TIMEOUT_MS.toInt()
    connection.readTimeout = TIMEOUT_MS.toInt()
    if (body != null) {
      connection.doOutput = true
      connection.outputStream.use { it.write(body.toByteArray()) }
    }
    check(connection.responseCode == HttpURLConnection.HTTP_OK) {
      "The emulator refused $method $path: ${connection.errorStream?.bufferedReader()?.readText()}"
    }
    return connection.inputStream.bufferedReader().readText()
  } finally {
    connection.disconnect()
  }
}
