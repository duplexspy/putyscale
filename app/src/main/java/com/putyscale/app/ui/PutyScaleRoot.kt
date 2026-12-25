package com.putyscale.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.putyscale.app.domain.model.AppTab
import com.putyscale.app.domain.model.PutyScaleActions
import com.putyscale.app.domain.model.PutyScaleUiState
import com.putyscale.app.ui.components.FloatingBottomNav
import com.putyscale.app.ui.screens.ClipsScreen
import com.putyscale.app.ui.screens.ComparePlayerScreen
import com.putyscale.app.ui.screens.HowItWorksBottomSheet
import com.putyscale.app.ui.screens.MissingModelDialog
import com.putyscale.app.ui.screens.ModelManagerBottomSheet
import com.putyscale.app.ui.screens.PresetsBottomSheet
import com.putyscale.app.ui.screens.SettingsScreen
import com.putyscale.app.ui.screens.SpeedRampEditorSheet
import com.putyscale.app.ui.screens.StudioScreen
import com.putyscale.app.ui.theme.AccentLavender
import com.putyscale.app.ui.theme.BgDeepPlum
import com.putyscale.app.ui.theme.SurfacePlumElevated
import com.putyscale.app.ui.theme.TextPrimary

@Composable
fun PutyScaleRoot(
    state: PutyScaleUiState,
    actions: PutyScaleActions,
    onLaunchMediaPicker: () -> Unit,
    modifier: Modifier = Modifier
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.toastMessage) {
        val message = state.toastMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
            actions.dismissToast()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BgDeepPlum)
    ) {
        // Active tab content
        Crossfade(
            targetState = state.activeTab,
            label = "tab_crossfade",
            modifier = Modifier.fillMaxSize()
        ) { tab ->
            when (tab) {
                AppTab.STUDIO -> StudioScreen(
                    state = state.studio,
                    actions = actions,
                    onLaunchMediaPicker = onLaunchMediaPicker
                )
                AppTab.CLIPS -> ClipsScreen(
                    state = state.clips,
                    actions = actions
                )
                AppTab.SETTINGS -> SettingsScreen(
                    state = state.settings,
                    actions = actions
                )
            }
        }

        // Floating rounded bottom navigation dock
        FloatingBottomNav(
            activeTab = state.activeTab,
            activeJobCount = if (state.clips.activeProgress.isActive || state.studio.activeProgress.isActive) 1 else 0,
            onSelectTab = actions::selectTab,
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        // Snackbar toast host anchored cleanly above floating nav dock
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 86.dp, start = 20.dp, end = 20.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                shape = RoundedCornerShape(16.dp),
                containerColor = SurfacePlumElevated,
                contentColor = TextPrimary,
                actionColor = AccentLavender
            )
        }

        // Full-screen Before/After comparison player overlay
        val compareClip = state.clips.compareClip
        AnimatedVisibility(
            visible = state.showComparePlayer && compareClip != null,
            enter = fadeIn() + slideInVertically(initialOffsetY = { it / 12 }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 12 }),
            modifier = Modifier.fillMaxSize()
        ) {
            if (compareClip != null) {
                ComparePlayerScreen(
                    clip = compareClip,
                    onClose = actions::closeComparePlayer,
                    onShare = { actions.shareClip(compareClip) },
                    onSaveToGallery = { actions.saveClipToGallery(compareClip) }
                )
            }
        }
    }

    // Bottom sheets & dialogs
    if (state.showPresetsSheet) {
        PresetsBottomSheet(
            activePresetId = state.studio.activePresetId,
            onApplyPreset = { preset ->
                actions.applyPreset(preset)
                actions.setShowPresetsSheet(false)
            },
            onDismiss = { actions.setShowPresetsSheet(false) }
        )
    }

    if (state.showHowItWorksSheet) {
        HowItWorksBottomSheet(
            onDismiss = { actions.setShowHowItWorksSheet(false) }
        )
    }

    if (state.showModelManagerSheet) {
        ModelManagerBottomSheet(
            models = state.settings.models.ifEmpty { state.studio.models },
            activeUpscaleModelId = state.studio.upscaleConfig.modelId,
            activeRifeModelId = state.studio.twixtorConfig.rifeModelId,
            onSelectUpscaler = actions::selectUpscaleModel,
            onSelectRife = actions::selectRifeModel,
            onDownload = actions::downloadModel,
            onCancelDownload = actions::cancelModelDownload,
            onDelete = actions::deleteModel,
            onDismiss = { actions.setShowModelManagerSheet(false) }
        )
    }

    if (state.showSpeedRampSheet) {
        SpeedRampEditorSheet(
            initialCurve = state.studio.twixtorConfig.speedRampCurve,
            onApply = { points ->
                actions.updateSpeedRampCurve(points)
                actions.setShowSpeedRampSheet(false)
            },
            onDismiss = { actions.setShowSpeedRampSheet(false) }
        )
    }

    val missingModel = state.studio.missingModelPrompt
    if (missingModel != null) {
        MissingModelDialog(
            model = missingModel,
            onDownloadNow = {
                actions.downloadModel(missingModel.id)
                actions.dismissMissingModelPrompt()
                actions.setShowModelManagerSheet(true)
            },
            onUseInstant = {
                actions.fallbackToInstantAndStart()
            },
            onDismiss = actions::dismissMissingModelPrompt
        )
    }
}
