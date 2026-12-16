// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
package com.github.aroundteam2026.aroundapp.ui.profile

import androidx.lifecycle.ViewModelProvider
import com.github.aroundteam2026.aroundapp.model.TestAppContainer
import com.github.aroundteam2026.aroundapp.model.auth.FakeAuthRepository

/** Builds the [ProfileViewModel] that signs [auth]'s user out, with no queue, on fakes. */
fun profileFactoryOnFakes(auth: FakeAuthRepository): ViewModelProvider.Factory =
    ProfileViewModel.factory(TestAppContainer(auth = auth), cancelsProofUploads = false)
