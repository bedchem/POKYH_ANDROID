package dev.plattnericus.pokyh.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel

/** What the app's pages hold. Kept while the activity is made anew (another language), not beyond the lock. */
internal class OpenPages : ViewModel() {
    val store = ViewModelStore()

    override fun onCleared() = store.clear()
}

/**
 * The pages' view models, for as long as the app is [open]. As the activity's own they would live on behind
 * the lock screen: the pages from before went on asking, listening and counting there, with the
 * session from before, and each unlocking added another set of them.
 */
@Composable
internal fun WhileOpen(open: () -> Boolean, content: @Composable () -> Unit) {
    val parent = checkNotNull(LocalViewModelStoreOwner.current)
    val pages: OpenPages = viewModel()
    val owner = remember(parent, pages) { PagesOwner(parent, pages) }
    // Before the content, so it goes after it: a page never leaves later than what it reads from.
    DisposableEffect(pages) { onDispose { if (!open()) pages.store.clear() } }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner, content = content)
}

/** Makes view models the way [parent] does, and keeps them in [pages]. */
private class PagesOwner(parent: ViewModelStoreOwner, private val pages: OpenPages) : ViewModelStoreOwner, HasDefaultViewModelProviderFactory {
    private val maker = parent as HasDefaultViewModelProviderFactory

    override val viewModelStore get() = pages.store
    override val defaultViewModelProviderFactory get() = maker.defaultViewModelProviderFactory
    override val defaultViewModelCreationExtras get() = maker.defaultViewModelCreationExtras
}
