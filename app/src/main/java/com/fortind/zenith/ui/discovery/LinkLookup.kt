package com.fortind.zenith.ui.discovery

import androidx.compose.material3.SnackbarDuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalResources
import com.fortind.zenith.R
import com.fortind.zenith.net.ApiErrorCodes
import com.fortind.zenith.people.LookupFailedException
import com.fortind.zenith.people.LookupResult
import com.fortind.zenith.ui.social.SocialUi
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun rememberLinkLookup(ui: SocialUi): (String) -> Unit {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    return remember<(String) -> Unit>(ui, scope, resources) {
        { uri ->
            scope.launch {
                val progress = launch {
                    ui.snackbar.showSnackbar(resources.getString(R.string.search_lookup_progress), duration = SnackbarDuration.Indefinite)
                }
                val result = try {
                    ui.people.lookup(uri)
                } catch (e: CancellationException) {
                    progress.cancel()
                    throw e
                } catch (e: IOException) {
                    progress.cancel()
                    ui.snackbar.showSnackbar(resources.getString(e.lookupMessage()))
                    return@launch
                }
                progress.cancel()
                when (result) {
                    is LookupResult.Person -> ui.callbacks.openProfile(result.detail.user)
                    is LookupResult.Post -> ui.callbacks.openThread(result.note)
                }
            }
        }
    }
}

private fun IOException.lookupMessage(): Int = when ((this as? LookupFailedException)?.code) {
    ApiErrorCodes.NO_SUCH_OBJECT -> R.string.search_lookup_not_found
    ApiErrorCodes.FEDERATION_NOT_ALLOWED -> R.string.search_lookup_blocked
    ApiErrorCodes.URI_INVALID -> R.string.search_lookup_invalid
    else -> R.string.search_lookup_failed
}
