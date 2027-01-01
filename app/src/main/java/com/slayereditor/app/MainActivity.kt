package com.slayereditor.app

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.LaunchedEffect
import android.os.Bundle
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.activity.compose.setContent
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.repeatOnLifecycle
import androidx.core.os.LocaleListCompat
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.play.core.review.ReviewManagerFactory
import com.slayereditor.app.ui.EditorViewModel
import com.slayereditor.app.ui.SlayerEditorApp

private const val ACTION_SAFE_START = "com.slayereditor.app.SAFE_START"

class MainActivity : AppCompatActivity() {
    private var viewModelRef: EditorViewModel? = null

    // Android 13+: the "Installing packages" notification needs the user's OK. The
    // answer changes nothing else: installs run in the background either way.
    private val notificationPermission =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
            // Allowed mid-install: the notification posted while it was off stays hidden,
            // so post it again now.
            if (granted) InstallService.repost(this)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        restoreAppLocale()
        enableEdgeToEdge()
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        if (intent?.action == ACTION_SAFE_START) CrashGuard.requestSafeStart()

        // Android 8-11 finish the activity on Back at the root, which ended the terminals and
        // any install with it; 12+ only move the task back. Do the same everywhere. Dialogs,
        // sheets and the open drawer register later, so they still close first.
        if (android.os.Build.VERSION.SDK_INT < 31) {
            onBackPressedDispatcher.addCallback(this) { moveTaskToBack(true) }
        }

        setContent {
            val viewModel: EditorViewModel = viewModel()
            viewModelRef = viewModel
            // A view model that outlived the activity has already restored its state.
            LaunchedEffect(Unit) { viewModel.applyPendingRecovery() }
            LaunchedEffect(viewModel) { viewModel.reviewRequests.collect { showReviewSheet() } }
            // Asked only while the activity is resumed: a request made in the background is lost.
            LaunchedEffect(viewModel) {
                lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
                    viewModel.notificationPermissionWanted.collect { wanted ->
                        if (wanted && android.os.Build.VERSION.SDK_INT >= 33 && !isFinishing) {
                            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            viewModel.notificationPermissionAsked()
                        }
                    }
                }
            }
            // The theme is applied by SlayerEditorApp itself.
            SlayerEditorApp(modifier = Modifier.fillMaxSize(), viewModel = viewModel)
        }
    }

    override fun onStart() {
        super.onStart()
        viewModelRef?.setAppVisible(true)
    }

    /** Google Play's in-app review sheet; Play decides whether it actually appears. */
    private fun showReviewSheet() {
        val manager = ReviewManagerFactory.create(this)
        manager.requestReviewFlow().addOnCompleteListener { task ->
            if (task.isSuccessful && !isFinishing && !isDestroyed) manager.launchReviewFlow(this, task.result)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_SAFE_START) {
            CrashGuard.requestSafeStart()
            viewModelRef?.applyPendingRecovery()
        }
    }

    override fun onPause() {
        super.onPause()
        viewModelRef?.persistState(sync = true)
        // Still visible here: the last moment Android lets an app start a foreground service.
        viewModelRef?.checkInstallsNow()
    }

    override fun onStop() {
        super.onStop()
        viewModelRef?.setAppVisible(false)
        // onPause already saved; this one only writes what changed since (usually nothing).
        viewModelRef?.persistState(sync = true)
    }

    /**
     * Android 13+ keeps the app's language itself; before that AppCompat forgets it when the
     * process ends, so it is applied again from where the view model saves it.
     */
    private fun restoreAppLocale() {
        val prefs = getSharedPreferences("slayer_editor", Context.MODE_PRIVATE)
        val lang = prefs.getString("app_language", "system") ?: "system"
        val wanted = if (lang == "system") LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(lang.replace("-r", "-"))
        if (AppCompatDelegate.getApplicationLocales() != wanted) AppCompatDelegate.setApplicationLocales(wanted)
    }
}
