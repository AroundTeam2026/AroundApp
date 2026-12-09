// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.model.party

import java.security.SecureRandom
import kotlin.random.Random
import kotlin.random.asKotlinRandom

/**
 * The characters of a party code: the digits 2 to 9 and the capital letters but I, L and O, which
 * are easy to mistake for 1, 0 and one another. The same set as `isPartyCode` in firestore.rules.
 */
const val PARTY_CODE_ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"

/** How many characters a party code has. */
const val PARTY_CODE_LENGTH = 6

/**
 * How many codes creating a reservation draws, each after the last was taken, before giving up.
 * With about 887 million codes, a second draw is already rare.
 */
const val MAX_PARTY_CODE_ATTEMPTS = 5

/**
 * The message of the [IllegalStateException] creating a reservation fails with when every one of
 * its [MAX_PARTY_CODE_ATTEMPTS] codes was taken.
 */
const val EVERY_PARTY_CODE_TAKEN = "Every party code drawn was taken"

/**
 * Where party codes are drawn from by default. Anyone who guesses a code can join its party, so the
 * codes must not be predictable, which [Random.Default] doesn't promise.
 */
private val secureRandom = SecureRandom().asKotlinRandom()

/**
 * A new party code of [PARTY_CODE_LENGTH] characters drawn from [PARTY_CODE_ALPHABET] with
 * [random], a cryptographically secure source unless a test passes a seeded one.
 */
fun newPartyCode(random: Random = secureRandom): String = buildString {
  repeat(PARTY_CODE_LENGTH) {
    append(PARTY_CODE_ALPHABET[random.nextInt(PARTY_CODE_ALPHABET.length)])
  }
}

/** Whether [code] is a party code as stored: [PARTY_CODE_LENGTH] characters of the alphabet. */
fun isPartyCode(code: String): Boolean =
    code.length == PARTY_CODE_LENGTH && code.all { it in PARTY_CODE_ALPHABET }

/**
 * The party code an explorer typed, as stored: in capitals and without whitespace, so `7kq m42`
 * becomes `7KQM42`. Null if what remains is not a party code.
 */
fun normalizePartyCode(typed: String): String? =
    typed.filterNot { it.isWhitespace() }.uppercase().takeIf(::isPartyCode)

/**
 * A party code written in a text, as [partyCodesIn] finds it.
 *
 * @property range Where it is in the text, the space between its halves included if it has one.
 * @property code The code as stored, without the space.
 */
data class PartyCodeInText(val range: IntRange, val code: String)

/**
 * The party codes written in [text], e.g. a chat message, from first to last: [PARTY_CODE_LENGTH]
 * characters of [PARTY_CODE_ALPHABET], as the copy button gives a code ("7KQM42") or as the app
 * shows it, in two halves ("7KQ M42"). Only capitals are read, so that words such as "thanks" are
 * never taken for a code; nor is part of a longer word or number.
 *
 * Ordinary capitals and numbers can look like a code too ("THE BAR", "345 678"), so a code needs a
 * letter, and written in two halves, a digit as well. A code without a digit, about 1 in 6, is
 * then only found as the copy button gives it, without the space.
 */
fun partyCodesIn(text: String): List<PartyCodeInText> =
    PARTY_CODE_IN_TEXT.findAll(text)
        .filter { looksLikeACode(it.value) }
        .map { PartyCodeInText(it.range, it.value.filterNot(Char::isWhitespace)) }
        .toList()

/** Whether [written], a match of [PARTY_CODE_IN_TEXT], is likely a code rather than words. */
private fun looksLikeACode(written: String): Boolean =
    written.any(Char::isLetter) && (' ' !in written || written.any(Char::isDigit))

/** The length of each half of a code as the app shows it, e.g. "7KQ M42". */
internal const val PARTY_CODE_HALF = PARTY_CODE_LENGTH / 2

/** Two halves of a code, maybe a space apart, with no letter or digit right before or after. */
private val PARTY_CODE_IN_TEXT =
    Regex(
        "(?<![\\p{L}\\p{N}])" +
            "[$PARTY_CODE_ALPHABET]{$PARTY_CODE_HALF} ?[$PARTY_CODE_ALPHABET]{$PARTY_CODE_HALF}" +
            "(?![\\p{L}\\p{N}])"
    )

/**
 * No reservation has the party code [code]: the code as stored, or the typed text if it isn't one.
 * Catch it before [NoSuchElementException], which elsewhere means a missing reservation.
 */
class PartyCodeNotFoundException(val code: String) :
    NoSuchElementException("No party has the code $code")

/**
 * How many party codes an explorer may look up per window, so nobody finds parties by guessing. A
 * window ends once it is full and an hour has passed since its first lookup: about this many an
 * hour, up to twice as many around a new window. Same as `maxPartyCodeLookups` in firestore.rules.
 */
const val MAX_PARTY_CODE_LOOKUPS = 10

/**
 * The explorer looked up [MAX_PARTY_CODE_LOOKUPS] codes in a window that began less than an hour
 * ago, so the backend refuses another one until that hour is over.
 */
class TooManyPartyCodeLookupsException :
    IllegalStateException("$MAX_PARTY_CODE_LOOKUPS party codes looked up within the hour")
