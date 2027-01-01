package com.slayereditor.app.ui.editor

import android.app.Activity
import android.content.Context
import android.os.Build
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowInsetsAnimation
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

object EmptyTextToolbar : TextToolbar {
    override val status: TextToolbarStatus = TextToolbarStatus.Hidden
    override fun hide() {}
    override fun showMenu(rect: Rect, onCopyRequested: (() -> Unit)?, onPasteRequested: (() -> Unit)?, onCutRequested: (() -> Unit)?, onSelectAllRequested: (() -> Unit)?) {}
}

@Composable
fun KeyboardSuppressionProvider(
    hideKeyboard: Boolean,
    hideAssistantBar: Boolean,
    content: @Composable () -> Unit
) {
    if (hideKeyboard) {
        val context = LocalContext.current
        val view = LocalView.current
        val dialogWindowProvider = view.parent as? DialogWindowProvider

        SideEffect {
            val dialogWindow = dialogWindowProvider?.window
            dialogWindow?.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
            )
        }

        DisposableEffect(view) {
            val activity = context as? Activity
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            val dialogWindow = dialogWindowProvider?.window

            val origActivitySim = activity?.window?.attributes?.softInputMode
            activity?.window?.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
            )

            val origDialogSim = dialogWindow?.attributes?.softInputMode
            dialogWindow?.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
            )

            val animTarget = dialogWindow?.decorView ?: view.rootView
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                installImeAnimationBlocker(animTarget, imm)
            }

            val listener = ViewTreeObserver.OnGlobalLayoutListener {
                val insets = ViewCompat.getRootWindowInsets(view) ?: return@OnGlobalLayoutListener
                if (insets.isVisible(WindowInsetsCompat.Type.ime())) {
                    imm?.hideSoftInputFromWindow(view.windowToken, 0)
                    val targetWindow = dialogWindow ?: activity?.window
                    try {
                        targetWindow?.let { w ->
                            WindowCompat.getInsetsController(w, w.decorView)
                                .hide(WindowInsetsCompat.Type.ime())
                        }
                    } catch (_: Exception) {}
                }
            }
            view.viewTreeObserver.addOnGlobalLayoutListener(listener)

            onDispose {
                view.viewTreeObserver.removeOnGlobalLayoutListener(listener)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    animTarget.setWindowInsetsAnimationCallback(null)
                }
                origActivitySim?.let { activity?.window?.setSoftInputMode(it) }
                origDialogSim?.let { dialogWindow?.setSoftInputMode(it) }
            }
        }
    }
    CompositionLocalProvider(
        // Fields built with LockableOutlinedTextField stay read-only (no keyboard at all).
        LocalScreenKeyboardLocked provides hideKeyboard,
        LocalTextToolbar provides if (hideAssistantBar) EmptyTextToolbar else LocalTextToolbar.current,
    ) {
        content()
    }
}

@RequiresApi(Build.VERSION_CODES.R)
private fun installImeAnimationBlocker(target: View, imm: InputMethodManager?) {
    target.setWindowInsetsAnimationCallback(
        object : WindowInsetsAnimation.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
            override fun onStart(
                animation: WindowInsetsAnimation,
                bounds: WindowInsetsAnimation.Bounds,
            ): WindowInsetsAnimation.Bounds {
                if (animation.typeMask and android.view.WindowInsets.Type.ime() != 0) {
                    imm?.hideSoftInputFromWindow(target.windowToken, 0)
                    target.windowInsetsController?.hide(android.view.WindowInsets.Type.ime())
                }
                return bounds
            }

            override fun onProgress(
                insets: android.view.WindowInsets,
                runningAnimations: MutableList<WindowInsetsAnimation>,
            ): android.view.WindowInsets = insets
        }
    )
}
