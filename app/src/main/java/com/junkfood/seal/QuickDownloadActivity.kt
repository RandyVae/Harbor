package com.junkfood.seal

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.junkfood.seal.ui.common.LocalDarkTheme
import com.junkfood.seal.ui.common.SettingsProvider
import com.junkfood.seal.ui.page.downloadv2.configure.Config
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialog
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.Action
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.SelectionState
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.SheetState
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.SheetValue
import com.junkfood.seal.ui.page.downloadv2.configure.FormatPage
import com.junkfood.seal.ui.page.downloadv2.configure.PlaylistSelectionPage
import com.junkfood.seal.ui.theme.SealTheme
import com.junkfood.seal.util.DownloadUtil
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.sharedUrlFromText
import com.junkfood.seal.util.setLanguage
import kotlinx.coroutines.runBlocking
import org.koin.androidx.viewmodel.ext.android.getViewModel

private const val SAVED_SHARED_URL = "quick_download_shared_url"
private const val SAVED_SHARE_GENERATION = "quick_download_share_generation"

class QuickDownloadActivity : ComponentActivity() {
    internal var currentSharedUrl: String = ""
        private set

    private var shareGeneration by mutableLongStateOf(0L)

    internal lateinit var shareViewModel: DownloadDialogViewModel
        private set

    private fun Intent.getSharedURL(): String? {
        return when (this.action) {
            Intent.ACTION_VIEW -> this.dataString?.let(::sharedUrlFromText)
            Intent.ACTION_SEND -> sharedUrlFromText(sharedText())
            else -> null
        }
    }

    private fun Intent.sharedText(): String =
        buildList {
                getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.let { add(it) }
                clipData?.let { clip ->
                    for (index in 0 until clip.itemCount) {
                        clip.getItemAt(index).text?.toString()?.let { add(it) }
                        clip.getItemAt(index).uri?.toString()?.let { add(it) }
                    }
                }
                dataString?.let { add(it) }
            }
            .joinToString("\n")

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class, ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        shareGeneration = savedInstanceState?.getLong(SAVED_SHARE_GENERATION) ?: 0L
        currentSharedUrl =
            savedInstanceState?.getString(SAVED_SHARED_URL)
                ?: intent.getSharedURL().orEmpty()

        if (currentSharedUrl.isEmpty()) {
            finish()
            return
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        window.run {
            setBackgroundDrawable(ColorDrawable(0))
            setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
            )
        }

        if (Build.VERSION.SDK_INT < 33) {
            val locale = PreferenceUtil.getLocaleFromPreference()
            if (locale != null) {
                runBlocking { setLanguage(locale) }
            }
        }

        shareViewModel = getViewModel()
        // A retained ViewModel may already be resolving media or waiting for a selection.
        if (shareViewModel.sheetStateFlow.value == SheetState.InputUrl) {
            shareViewModel.postAction(Action.ShowSheet(listOf(currentSharedUrl)))
        }

        setContent {
            val viewModel = shareViewModel
            val ownerGeneration = shareGeneration
            val windowSizeClass = calculateWindowSizeClass(this)
            SettingsProvider(
                windowWidthSizeClass = windowSizeClass.widthSizeClass,
                windowHeightSizeClass = windowSizeClass.heightSizeClass,
            ) {
                SealTheme(
                    darkTheme = LocalDarkTheme.current.isDarkTheme(),
                    isHighContrastModeEnabled = LocalDarkTheme.current.isHighContrastModeEnabled,
                ) {
                    var preferences by remember {
                        mutableStateOf(DownloadUtil.DownloadPreferences.createFromPreferences())
                    }

                    val sheetValue = viewModel.sheetValueFlow.collectAsStateWithLifecycle().value

                    val state = viewModel.sheetStateFlow.collectAsStateWithLifecycle().value

                    val sheetState =
                        key(ownerGeneration) {
                            rememberModalBottomSheetState(skipPartiallyExpanded = true)
                        }

                    val selectionState =
                        viewModel.selectionStateFlow.collectAsStateWithLifecycle().value
                    val draftUrl by viewModel.draftUrlFlow.collectAsStateWithLifecycle()
                    val draftXMediaKind by
                        viewModel.draftXMediaKindFlow.collectAsStateWithLifecycle()

                    var showDialog by remember {
                        mutableStateOf(sheetValue == SheetValue.Expanded)
                    }

                    LaunchedEffect(sheetValue, selectionState, ownerGeneration) {
                        if (sheetValue == SheetValue.Expanded) {
                            showDialog = true
                        } else if (sheetValue == SheetValue.Hidden) {
                            sheetState.hide()
                            // A replacement share can arrive before the old hide animation ends.
                            if (
                                !isCurrentShare(ownerGeneration) ||
                                    viewModel.sheetValueFlow.value != SheetValue.Hidden
                            ) return@LaunchedEffect
                            showDialog = false
                            if (viewModel.selectionStateFlow.value == SelectionState.Idle) finish()
                        }
                    }

                    if (showDialog) {
                        key(ownerGeneration) {
                            DownloadDialog(
                                state = state,
                                sheetState = sheetState,
                                config = Config(),
                                preferences = preferences,
                                draftUrl = draftUrl,
                                selectedXMediaKind = draftXMediaKind,
                                onDraftUrlChange = viewModel::updateDraftUrl,
                                onXMediaKindChange = viewModel::updateDraftXMediaKind,
                                onPreferencesUpdate = { preferences = it },
                                onActionPost = {
                                    if (isCurrentShare(ownerGeneration)) viewModel.postAction(it)
                                },
                            )
                        }
                    }

                    val dismissSelection = {
                        if (
                            isCurrentShare(ownerGeneration) &&
                                viewModel.selectionStateFlow.value === selectionState
                        ) {
                            viewModel.postAction(Action.Reset)
                            finish()
                        }
                    }
                    when (selectionState) {
                        is SelectionState.FormatSelection ->
                            FormatPage(
                                state = selectionState,
                                onDismissRequest = dismissSelection,
                            )

                        SelectionState.Idle -> {}
                        is SelectionState.PlaylistSelection -> {
                            PlaylistSelectionPage(
                                state = selectionState,
                                onDismissRequest = dismissSelection,
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(SAVED_SHARED_URL, currentSharedUrl)
        outState.putLong(SAVED_SHARE_GENERATION, shareGeneration)
        super.onSaveInstanceState(outState)
    }

    private fun isCurrentShare(ownerGeneration: Long): Boolean =
        ownerGeneration == shareGeneration && !isChangingConfigurations && !isDestroyed

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingShare(intent)
    }

    internal fun handleIncomingShare(intent: Intent) {
        val url = intent.getSharedURL() ?: return
        setIntent(intent)
        currentSharedUrl = url
        shareGeneration += 1
        if (!::shareViewModel.isInitialized) {
            shareViewModel = getViewModel()
        }
        shareViewModel.postAction(Action.ShowSheet(listOf(url)))
    }
}
