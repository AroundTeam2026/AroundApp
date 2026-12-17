// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.sandbox

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Photos a tutorial stores, in memory only.
 *
 * @param folder Starts their locations, so photos of another kind never have the same ones.
 */
internal class SandboxPhotos(private val folder: String) {
  private val photos = ConcurrentHashMap<String, ByteArray>()
  private val lastNumber = AtomicInteger()

  /** Stores a copy of [bytes] for [ownerId] as a new photo, and returns its location. */
  fun add(ownerId: String, bytes: ByteArray): String {
    val location = "gs://sandbox/$folder/$ownerId/${lastNumber.incrementAndGet()}"
    photos[location] = bytes.copyOf()
    return location
  }

  /** A new copy of the photo at [location], or a [NoSuchElementException] if there is none. */
  fun read(location: String): Result<ByteArray> =
      photos[location]?.let { Result.success(it.copyOf()) }
          ?: Result.failure(NoSuchElementException("No photo at $location"))
}
