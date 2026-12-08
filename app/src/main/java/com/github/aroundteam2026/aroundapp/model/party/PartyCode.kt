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
 * How many codes creating a reservation draws at most before giving up, each new one after the
 * previous was already taken. With about 887 million codes, a second draw is already rare.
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
 * characters of [PARTY_CODE_ALPHABET], with or without one space between their halves, as the app
 * shows a code ("7KQ M42"). Only capitals are read, so that words such as "thanks" are never taken
 * for a code; nor is part of a longer word or number.
 */
fun partyCodesIn(text: String): List<PartyCodeInText> =
    PARTY_CODE_IN_TEXT.findAll(text)
        .map { PartyCodeInText(it.range, it.value.filterNot(Char::isWhitespace)) }
        .toList()

private const val PARTY_CODE_HALF = PARTY_CODE_LENGTH / 2

/** Two halves of a code, maybe a space apart, with no letter or digit right before or after. */
private val PARTY_CODE_IN_TEXT =
    Regex(
        "(?<![\\p{L}\\p{N}])" +
            "[$PARTY_CODE_ALPHABET]{$PARTY_CODE_HALF} ?[$PARTY_CODE_ALPHABET]{$PARTY_CODE_HALF}" +
            "(?![\\p{L}\\p{N}])"
    )

/**
 * No reservation has the party code [code]: the code as stored, or the text as typed if it is not a
 * party code at all. A [NoSuchElementException], which also means a missing reservation elsewhere
 * (e.g. `ReservationRepository.updateStatus`), so catch this type first to tell the two apart.
 */
class PartyCodeNotFoundException(val code: String) :
    NoSuchElementException("No party has the code $code")

/**
 * How many party codes an explorer may look up in one window, so nobody can find parties by trying
 * codes. A window lasts until it is full and an hour has passed since its first lookup, so that is
 * about this many an hour on average, and up to twice as many within an hour around a new window.
 * The same number as `maxPartyCodeLookups` in firestore.rules.
 */
const val MAX_PARTY_CODE_LOOKUPS = 10

/**
 * The explorer looked up [MAX_PARTY_CODE_LOOKUPS] codes in a window that began less than an hour
 * ago, so the backend refuses another one until that hour is over.
 */
class TooManyPartyCodeLookupsException :
    IllegalStateException("$MAX_PARTY_CODE_LOOKUPS party codes looked up within the hour")
