package com.programmersbox.animeworldtv.setup

import com.programmersbox.supabaseintegration.sync.SchemaOutdatedException
import io.github.jan.supabase.auth.exception.AuthRestException
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.serialization.SerializationException
import java.io.IOException

/** What a project answers when it was set up before the app had this table. */
internal val MISSING_TABLE = setOf("PGRST205", "42P01")

/** A column is missing: when reading, and when sending. */
private val MISSING_COLUMN = setOf("42703", "PGRST204")

/** The column that tells the rows of the apps apart. All tables got it at the same time. */
private val APP_COLUMN = Regex("""\bapp\b""")

/**
 * Why signing in or the sync doesn't work. Only these are shown and logged, never what a project answered, which can be anything.
 *
 * @param text what to do about it, for somebody with the remote
 */
enum class SyncProblem(val text: String) {
    WrongPassword("Wrong email or password. Check both and try again."),
    NotConfirmed("This email address isn't confirmed yet. Open the link in the message from your sync project, then sign in."),
    ConfirmFirst(
        "Almost done: open the link in the message that your sync project sent to this email address, then choose “Sign in”. " +
            "If none comes, there may be an account with this address already."
    ),
    AccountExists("There is an account with this email address already. Choose “Sign in”."),
    WeakPassword("Your sync project wants a longer or stronger password."),
    NoNewAccounts("Your sync project doesn't take new accounts. Allow them in Supabase, or sign in with one that exists."),
    BadEmail("Your sync project doesn't take this email address. Check it."),
    Captcha("Your sync project asks for a captcha, which a TV can't show."),
    TooOften("Your sync project had too many tries. Wait a while and try again."),
    NoNetwork("The TV has no network. Connect it and try again."),
    NoAnswer(
        "Your sync project doesn't answer. Supabase pauses projects that nobody uses: open it on supabase.com and restore it. " +
            "Also check its address and the TV's internet."
    ),
    NotUsable("The address or the key can't be right. The address looks like https://name.supabase.co."),
    NotAccepted("Your sync project didn't accept the TV. Check its address and key."),
    NotKept("This TV can't keep a sign in safely, so it can't sync."),
    OtherAccount("This TV is signed in to another sync account. Sign out first."),
    Outdated(
        "Your sync database needs an update. Open jakepurple13.github.io/OtakuWorld/sync on another device and look for " +
            "“Upgrading from an older version”."
    ),
    OldTables(
        "The tables of your sync project are older than the app. Open jakepurple13.github.io/OtakuWorld/sync on another device and " +
            "look for “Upgrading from an older version”."
    ),
    Unreadable("The TV can't use some of what is in your sync project. An update of the app may help."),
    NoTables("Your sync project has no tables for the app yet. Open jakepurple13.github.io/OtakuWorld/sync on another device to set them up."),
    TablesRefused("Your sync project didn't let the TV use its tables. Open jakepurple13.github.io/OtakuWorld/sync on another device and check them."),
    Unknown("Something went wrong. Try again."),
}

internal fun problemOf(e: Exception): SyncProblem = when (e) {
    is SchemaOutdatedException -> SyncProblem.Outdated
    is AuthRestException -> when (e.error) {
        "invalid_credentials", "invalid_grant" -> SyncProblem.WrongPassword
        "email_not_confirmed" -> SyncProblem.NotConfirmed
        "user_already_exists", "email_exists" -> SyncProblem.AccountExists
        "weak_password" -> SyncProblem.WeakPassword
        "signup_disabled", "email_provider_disabled" -> SyncProblem.NoNewAccounts
        "email_address_invalid", "email_address_not_authorized", "validation_failed" -> SyncProblem.BadEmail
        "captcha_failed" -> SyncProblem.Captcha
        else -> e.byStatus() ?: SyncProblem.NotAccepted
    }

    is PostgrestRestException -> when {
        // Only the first one says that the whole project is from before the app knew it
        e.code in MISSING_COLUMN -> if (APP_COLUMN in e.error) SyncProblem.Outdated else SyncProblem.OldTables
        e.code in MISSING_TABLE -> SyncProblem.NoTables
        else -> e.byStatus() ?: if (e.statusCode == 401) SyncProblem.NotAccepted else SyncProblem.TablesRefused
    }

    is RestException -> e.byStatus() ?: SyncProblem.NotAccepted
    is SerializationException -> SyncProblem.Unreadable
    is IOException, is TimeoutCancellationException -> SyncProblem.NoAnswer
    else -> SyncProblem.Unknown
}

private fun RestException.byStatus() = when {
    statusCode == 429 -> SyncProblem.TooOften
    statusCode >= 500 -> SyncProblem.NoAnswer
    else -> null
}
