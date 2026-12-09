// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.testing

import androidx.test.platform.app.InstrumentationRegistry
import com.github.aroundteam2026.aroundapp.model.user.Role
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.LocalCacheSettings
import com.google.firebase.firestore.MemoryCacheSettings
import com.google.firebase.storage.FirebaseStorage
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

/** Bounds a test body, so a missing emission fails the test instead of hanging it. */
const val TIMEOUT_MS = 10_000L

/**
 * Bounds setup work: setUp, tearDown, and signing up or in through the app. The first connection to
 * the emulators can be slow on CI.
 */
const val SETUP_TIMEOUT_MS = 15_000L

/** The password of every user [signInNewUser] creates; only the Auth emulator ever sees it. */
private const val PASSWORD = "password123"

/** The project id of every emulator app, a `demo-` one so nothing can reach a real project. */
private const val PROJECT_ID = "demo-project"

/**
 * Runs [block] on the calling thread until it completes, failing the test with a
 * `TimeoutCancellationException` after [TIMEOUT_MS] instead of hanging on a missing emission.
 */
fun withTimeoutBlocking(block: suspend CoroutineScope.() -> Unit) = runBlocking {
  withTimeout(TIMEOUT_MS, block)
}

/**
 * Returns a Firestore client of the [FirebaseApp] named [appName], for repository tests on the Auth
 * and Firestore emulators, started with `firebase emulators:start --only auth,firestore --project
 * demo-project`. The app is created on first use.
 *
 * The app is on the `demo-project` id and never the default app, so a test cannot reach the real
 * project. [FirebaseEmulator.connect] only configures the default app, so this reuses its host and
 * ports instead.
 *
 * Every call for the same name returns the same client until someone terminates it, so its
 * connection stays open from one test to the next: opening a new client and terminating it costs
 * about a second, against tens of milliseconds for a write on an open one. A test uses one name per
 * role it needs and signs a fresh user in on it with [signInNewUser], so tests never see each
 * other's data. A test that terminates a client on purpose uses a name of its own; the next call
 * for that name returns a new client.
 *
 * @param cacheSettings the cache of a new client; a client already returned keeps its own. By
 *   default it caches in memory only and drops documents no listener or write needs. A test of the
 *   app reopened offline passes a disk cache, as the app uses, so a new client after terminate()
 *   finds what the previous one cached.
 */
fun emulatorClient(
    appName: String,
    cacheSettings: LocalCacheSettings = MemoryCacheSettings.newBuilder().build(),
): FirebaseFirestore {
  val db = FirebaseFirestore.getInstance(emulatorApp(appName))
  synchronized(configuredClients) {
    // A started client can't be configured again; after terminate(), getInstance returns a new one
    if (configuredClients.add(db)) {
      db.useEmulator(FirebaseEmulator.HOST, FirebaseEmulator.FIRESTORE_PORT)
      db.firestoreSettings =
          FirebaseFirestoreSettings.Builder().setLocalCacheSettings(cacheSettings).build()
    }
  }
  return db
}

/** Every client [emulatorClient] has configured, by identity. */
private val configuredClients = mutableSetOf<FirebaseFirestore>()

/**
 * Returns a Cloud Storage client of the [FirebaseApp] named [appName], on the Storage emulator's
 * bucket for `demo-project`, so storage.rules read their Firestore documents from the same project
 * as [emulatorClient] and [writeBypassingRules]. Start the emulators with `firebase emulators:start
 * --only auth,firestore,storage --project demo-project`.
 *
 * A client can only be pointed at the emulator before its first use, so call this once per app
 * name; tests that need it use fresh names.
 */
fun emulatorStorage(appName: String): FirebaseStorage =
    FirebaseStorage.getInstance(emulatorApp(appName), "gs://$PROJECT_ID.appspot.com").apply {
      useEmulator(FirebaseEmulator.HOST, FirebaseEmulator.STORAGE_PORT)
    }

/**
 * Creates a fresh user on the Auth emulator and signs them in on the app named [appName], in place
 * of whoever was signed in there, so that app's [emulatorClient] acts as them once this returns.
 * With a [role], it also saves their `users/{uid}` profile through the rules, as the app does; the
 * rules only let venue accounts write venues and quests.
 *
 * @return the new user's uid.
 */
suspend fun signInNewUser(appName: String, role: Role? = null): String {
  val email = "$appName-${UUID.randomUUID()}@around.test"
  val auth = FirebaseAuth.getInstance(emulatorApp(appName))
  val uid = auth.createUserWithEmailAndPassword(email, PASSWORD).await().user!!.uid
  // Auth tells the app's Firestore client on the main thread, so a write issued before that is
  // queued for the previous user and never sent
  InstrumentationRegistry.getInstrumentation().waitForIdleSync()
  if (role != null) {
    emulatorClient(appName)
        .collection("users")
        .document(uid)
        .set(mapOf("displayName" to "Test", "role" to role.name, "createdAt" to Timestamp.now()))
        .await()
  }
  return uid
}

/**
 * Writes [fields] into the document at [path], such as `quests/abc`, on the Firestore emulator
 * without checking firestore.rules, for tests that need a document the rules refuse, such as a
 * malformed one. Other fields of an existing document are kept, and a missing one is created.
 * Values may be strings, whole numbers, timestamps, and lists or maps of those.
 *
 * It uses the emulator's REST API, which skips the rules for the `owner` token. No client sees the
 * write until it reads from the server. [projectId] is the project of the clients that read it.
 */
fun writeBypassingRules(path: String, fields: Map<String, Any>, projectId: String = PROJECT_ID) {
  val database = "projects/$projectId/databases/(default)"
  val update =
      JSONObject().put("name", "$database/documents/$path").put("fields", restFields(fields))
  val write =
      JSONObject()
          .put("update", update)
          .put("updateMask", JSONObject().put("fieldPaths", JSONArray(fields.keys)))
  val url =
      "http://${FirebaseEmulator.HOST}:${FirebaseEmulator.FIRESTORE_PORT}/v1/$database/documents:commit"
  val connection = URL(url).openConnection() as HttpURLConnection
  try {
    connection.requestMethod = "POST"
    connection.setRequestProperty("Authorization", "Bearer owner")
    connection.setRequestProperty("Content-Type", "application/json")
    connection.connectTimeout = TIMEOUT_MS.toInt()
    connection.readTimeout = TIMEOUT_MS.toInt()
    connection.doOutput = true
    connection.outputStream.use {
      it.write(JSONObject().put("writes", JSONArray().put(write)).toString().toByteArray())
    }
    check(connection.responseCode == HttpURLConnection.HTTP_OK) {
      "The emulator refused the write: ${connection.errorStream?.bufferedReader()?.readText()}"
    }
  } finally {
    connection.disconnect()
  }
}

/**
 * Reads the document at [path], such as `users/abc/tokens/xyz`, on the Firestore emulator without
 * checking firestore.rules, for tests of documents the rules let nobody read from the app.
 *
 * @return the document's fields in the REST API's format, e.g. `{"updatedAt": {"timestampValue":
 *   ...}}`, or null if there is no document at [path].
 */
fun readBypassingRules(path: String, projectId: String = PROJECT_ID): JSONObject? {
  val url =
      "http://${FirebaseEmulator.HOST}:${FirebaseEmulator.FIRESTORE_PORT}" +
          "/v1/projects/$projectId/databases/(default)/documents/$path"
  val connection = URL(url).openConnection() as HttpURLConnection
  try {
    connection.setRequestProperty("Authorization", "Bearer owner")
    connection.connectTimeout = TIMEOUT_MS.toInt()
    connection.readTimeout = TIMEOUT_MS.toInt()
    if (connection.responseCode == HttpURLConnection.HTTP_NOT_FOUND) return null
    check(connection.responseCode == HttpURLConnection.HTTP_OK) {
      "The emulator refused the read: ${connection.errorStream?.bufferedReader()?.readText()}"
    }
    val document = JSONObject(connection.inputStream.bufferedReader().readText())
    return document.optJSONObject("fields") ?: JSONObject()
  } finally {
    connection.disconnect()
  }
}

/**
 * Deletes every document of the project [projectId] on the Firestore emulator, so a test starts
 * from an empty database whatever earlier tests and runs left there. Clients drop what they cached
 * once they next hear from the server.
 */
fun clearFirestore(projectId: String) {
  val url =
      "http://${FirebaseEmulator.HOST}:${FirebaseEmulator.FIRESTORE_PORT}" +
          "/emulator/v1/projects/$projectId/databases/(default)/documents"
  val connection = URL(url).openConnection() as HttpURLConnection
  try {
    connection.requestMethod = "DELETE"
    connection.connectTimeout = TIMEOUT_MS.toInt()
    connection.readTimeout = TIMEOUT_MS.toInt()
    check(connection.responseCode == HttpURLConnection.HTTP_OK) {
      "The emulator refused to clear $projectId: " +
          connection.errorStream?.bufferedReader()?.readText()
    }
  } finally {
    connection.disconnect()
  }
}

/** [fields] in the REST API's format, which wraps each value in an object naming its type. */
private fun restFields(fields: Map<*, *>): JSONObject =
    JSONObject().apply {
      fields.forEach { (name, value) -> put(name as String, restValue(value!!)) }
    }

private fun restValue(value: Any): JSONObject =
    when (value) {
      is String -> JSONObject().put("stringValue", value)
      // The REST API takes 64-bit integers as strings
      is Int,
      is Long -> JSONObject().put("integerValue", value.toString())
      is Timestamp ->
          JSONObject()
              .put(
                  "timestampValue",
                  Instant.ofEpochSecond(value.seconds, value.nanoseconds.toLong()).toString(),
              )
      is List<*> ->
          JSONObject()
              .put(
                  "arrayValue",
                  JSONObject().put("values", JSONArray(value.map { restValue(it!!) })),
              )
      is Map<*, *> -> JSONObject().put("mapValue", JSONObject().put("fields", restFields(value)))
      else -> throw IllegalArgumentException("writeBypassingRules can't write $value")
    }

/**
 * Returns the [FirebaseApp] named [appName] on the `demo-project` id. On first use it creates the
 * app and points its Auth at the emulator; Firestore is pointed per client, since a terminated
 * client is replaced by a new one.
 */
private fun emulatorApp(appName: String): FirebaseApp {
  val context = InstrumentationRegistry.getInstrumentation().targetContext // get app context
  return FirebaseApp.getApps(context).firstOrNull { it.name == appName }
      ?: FirebaseApp.initializeApp(
              context,
              FirebaseOptions.Builder()
                  .setProjectId(PROJECT_ID)
                  .setApplicationId("1:1:android:1")
                  .setApiKey("fake-api-key")
                  .build(),
              appName,
          )
          .also {
            FirebaseAuth.getInstance(it)
                .useEmulator(FirebaseEmulator.HOST, FirebaseEmulator.AUTH_PORT)
          }
}
