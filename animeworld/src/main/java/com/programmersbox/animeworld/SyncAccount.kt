package com.programmersbox.animeworld

import com.programmersbox.anime.shared.link.LinkSync
import com.programmersbox.supabaseintegration.auth.AuthManager
import com.programmersbox.supabaseintegration.auth.AuthState
import com.programmersbox.supabaseintegration.credentials.CredentialManager
import com.programmersbox.supabaseintegration.sync.SyncConfigRepository
import kotlinx.coroutines.flow.first

/** What a TV needs to sign in to the same account, except the password, which isn't saved. Null if nobody is signed in. */
internal suspend fun syncAccount(auth: AuthManager, credentials: CredentialManager, config: SyncConfigRepository): LinkSync? {
    val email = (auth.authState.value as? AuthState.Authenticated)?.user?.email?.takeIf { it.isNotBlank() } ?: return null
    val project = credentials.getCredentials() ?: return null
    val sync = config.listenForChanges().first()
    return LinkSync(
        projectUrl = project.projectUrl,
        anonKey = project.anonKey,
        pollIntervalMs = sync.pollIntervalMs,
        maxRetries = sync.maxRetries,
        initialBackoffMs = sync.initialBackoffMs,
        maxBackoffMs = sync.maxBackoffMs,
        email = email,
        password = "",
    )
}
