// Co-authored-by: Claude Sonnet 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.chat

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.aroundteam2026.aroundapp.model.auth.FakeAuthRepository
import com.github.aroundteam2026.aroundapp.model.chat.FakeReservationChatRepository
import com.github.aroundteam2026.aroundapp.model.party.FakePartyRepository
import com.github.aroundteam2026.aroundapp.model.quest.FakeQuestRepository
import com.github.aroundteam2026.aroundapp.model.reservation.FakeReservationRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserPictureRepository
import com.github.aroundteam2026.aroundapp.model.user.FakeUserRepository
import kotlinx.coroutines.flow.flowOf

/**
 * Builds the real Messages of the signed-in venue [venueId] on in-memory repositories, for
 * navigation tests: the app's own would read Firestore. It has no chat yet.
 */
fun venueMessagesFactoryOnFakes(venueId: String = "venue"): ViewModelProvider.Factory =
    viewModelFactory {
      initializer {
        VenueMessagesViewModel(
            FakeAuthRepository(venueId),
            FakeReservationChatRepository(venueId) { 0L },
            FakeReservationRepository(),
            FakeQuestRepository(),
            FakePartyRepository(),
            FakeUserRepository(),
            FakeUserPictureRepository(),
            flowOf(0L),
        )
      }
    }
