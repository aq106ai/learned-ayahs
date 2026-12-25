package com.quran.learnedplayer.ui

import com.quran.learnedplayer.ui.i18n.tx
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.quran.learnedplayer.video.PlayerBackgrounds
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation.NavHostController
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.player.PlayerViewModel
import com.quran.learnedplayer.ui.home.GuideEnd
import com.quran.learnedplayer.ui.home.IntroDialog
import com.quran.learnedplayer.ui.home.MarkManyScreen
import com.quran.learnedplayer.ui.home.SurahListScreen
import com.quran.learnedplayer.ui.home.guideEnd
import com.quran.learnedplayer.ui.settings.AddByDescriptionScreen
import com.quran.learnedplayer.ui.settings.SettingsScreen
import com.quran.learnedplayer.ui.surah.SurahDetailScreen
import com.quran.learnedplayer.ui.video.VideoMakerScreen


object Routes {
    const val HOME = "home"
    const val PLAYER = "player"
    const val SETTINGS = "settings"
    const val MARK_MANY = "mark_many"
    const val ADD_BY_DESCRIPTION = "add_by_description"
    const val SURAH = "surah/{surah}"
    const val VIDEO = "video?surah={surah}&ayah={ayah}&fromPlayer={fromPlayer}"

    fun surah(surah: Int) = "surah/$surah"

    /** "Make a video", starting on [ayah] of [surah], or on the surah's opening ayahs when 0. */
    fun video(surah: Int, ayah: Int = 0, fromPlayer: Boolean = false) = "video?surah=$surah&ayah=$ayah&fromPlayer=$fromPlayer"
}

/**
 * Top-level navigation. The merged player (Phase 2's immersive reader + panels) is the app's
 * default screen once onboarding is done — [Routes.HOME], the surah/juz browse-and-mark screen,
 * is then reached deliberately (the player's empty state, or the surah panel's "Manage ayahs"
 * button) rather than being the front door. A fresh install still opens on Home, under the
 * first-run guide: whoever marks something in it goes straight to the player ([guideEnd]).
 */
@Composable
fun AppNav(
    viewModel: PlayerViewModel,
    onPlayRequested: ((() -> Unit) -> Unit),
    onImportLearnedAyahs: () -> Unit,
    onExportLearnedAyahs: () -> Unit,
    navController: NavHostController = rememberNavController(),
) {
    // Computed once for the activity's lifetime: onboarding completing mid-session must not yank
    // the user off Home onto the player. It only takes effect on the next cold start.
    val startDestination = rememberSaveable { if (PlayerSettings.seenIntro) Routes.PLAYER else Routes.HOME }

    // Onboarding is an app-level concern, not the picker's: `seenIntro` is global, but the
    // dialog used to live inside SurahListScreen, so it could only ever appear if the app
    // happened to be on Home. Now that the player is the default destination — and a restored
    // back stack can put the player up even on a launch where the intro hasn't been seen — the
    // dialog is hoisted here, above the NavHost, so it shows over whatever is on screen.
    // The sources and disclaimer are linked from the intro's revising page and always in Settings;
    // nothing has to be agreed to before using the app.
    val seenIntro by PlayerSettings.seenIntroFlow.collectAsState()
    val guideOpen by PlayerSettings.guideOpen.collectAsState()
    val showGuide = !seenIntro || guideOpen
    // The guide's "Type the ayahs you know" is a screen of its own: the guide waits behind it, and is
    // there again, on its marking page, when that is left without adding.
    var typingInGuide by rememberSaveable { mutableStateOf(false) }

    // Distinct from `seenIntro`, which flips the instant the modal is dismissed — before the
    // user has marked anything or ever seen the player. This tracks whether the player has
    // actually been reached *this session*, which is what the Home/SurahDetail "back to main"
    // button needs: while it's false there's nothing to pop back to (Home is the stack root), so
    // the button reads "Proceed" and pushes forward; once true, it reads "Back" and pops.
    var hasReachedPlayer by rememberSaveable { mutableStateOf(startDestination == Routes.PLAYER) }
    val isOnboarding = !hasReachedPlayer
    val backToMain: () -> Unit = {
        // The system's Back can leave the player for the surah list it was first opened from.
        if (!hasReachedPlayer || !navController.popBackStack(Routes.PLAYER, inclusive = false)) {
            hasReachedPlayer = true
            navController.navigate(Routes.PLAYER) { launchSingleTop = true }
        }
    }

    // A page still fading away takes taps, so a double tap on Back would leave the page below it too, down
    // to an empty screen. Only the page that is open goes back, and never the last one.
    val back: (NavBackStackEntry) -> Unit = { from ->
        if (navController.currentBackStackEntry == from && navController.previousBackStackEntry != null) navController.popBackStack()
    }

    val finishGuide: (GuideEnd) -> Unit = { end ->
        typingInGuide = false
        PlayerSettings.seenIntro = true
        PlayerSettings.guideOpen.value = false
        when (end) {
            GuideEnd.PLAYER -> {
                viewModel.startRevising()
                // As a cold start would open it: with nothing behind it, neither the surah list the first
                // run started on nor the box the ayahs were typed in.
                hasReachedPlayer = true
                if (!navController.popBackStack(Routes.PLAYER, inclusive = false)) {
                    navController.navigate(Routes.PLAYER) {
                        popUpTo(Routes.HOME) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
            GuideEnd.SURAHS -> if (navController.currentDestination?.route != Routes.HOME) {
                navController.navigate(Routes.HOME) { launchSingleTop = true }
            }
            GuideEnd.STAY -> Unit
        }
    }
    // A file is read after its picker has closed. Always listened for, so that one imported from
    // elsewhere is never taken for the guide's.
    val onImported by rememberUpdatedState { if (showGuide) finishGuide(GuideEnd.PLAYER) }
    LaunchedEffect(viewModel) { viewModel.imported.collect { onImported() } }

    if (showGuide) {
        val learned by viewModel.learnedIds.collectAsState()
        val had = rememberSaveable { learned.toIntArray() }
        val hadIds = remember(had) { had.toHashSet() }
        var page by rememberSaveable { mutableIntStateOf(0) }
        val end = remember(learned, seenIntro) { guideEnd(firstRun = !seenIntro, had = hadIds, learned = learned) }
        if (!typingInGuide) {
            IntroDialog(
                learned = learned,
                onMark = viewModel::addLearned,
                onUnmark = viewModel::removeLearned,
                onExport = onExportLearnedAyahs,
                onDismiss = { finishGuide(end) },
                page = page,
                onPage = { page = it },
                end = end,
                onMyself = { finishGuide(GuideEnd.SURAHS) },
                onType = {
                    typingInGuide = true
                    navController.navigate(Routes.ADD_BY_DESCRIPTION) { launchSingleTop = true }
                },
                onImport = onImportLearnedAyahs,
                onReciter = viewModel::setReciter,
            )
        }
    }

    // Scenes or photos picked in the intro show behind it straight away, on the opening ayah,
    // so the choice is seen and not only described. It goes when the intro does.
    val introBackground by PlayerSettings.playerBackgroundFlow.collectAsState()
    Box(Modifier.fillMaxSize()) {
        NavHost(navController = navController, startDestination = startDestination) {
            composable(Routes.HOME) {
                SurahListScreen(
                    viewModel = viewModel,
                    onOpenSurah = { navController.navigate(Routes.surah(it)) },
                    onMarkMany = { navController.navigate(Routes.MARK_MANY) { launchSingleTop = true } },
                    isOnboarding = isOnboarding,
                    onBackToMain = backToMain,
                )
            }

            composable(
                route = Routes.SURAH,
                arguments = listOf(navArgument("surah") { type = NavType.IntType }),
            ) { entry ->
                val surah = entry.arguments?.getInt("surah") ?: 1
                SurahDetailScreen(
                    surah = surah,
                    viewModel = viewModel,
                    onBack = { back(entry) },
                    isOnboarding = isOnboarding,
                    onBackToMain = backToMain,
                    onPlayRequested = onPlayRequested,
                )
            }

            composable(Routes.PLAYER) {
                PlayerScreen(
                    viewModel = viewModel,
                    onPlayRequested = onPlayRequested,
                    onBrowseSurahs = { navController.navigate(Routes.HOME) { launchSingleTop = true } },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onMakeVideo = { surah, ayah -> navController.navigate(Routes.video(surah, ayah, fromPlayer = true)) },
                )
            }

            composable(
                route = Routes.VIDEO,
                arguments = listOf(
                    navArgument("surah") { type = NavType.IntType; defaultValue = 1 },
                    navArgument("ayah") { type = NavType.IntType; defaultValue = 0 },
                    navArgument("fromPlayer") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { entry ->
                VideoMakerScreen(
                    surah = entry.arguments?.getInt("surah") ?: 1,
                    ayah = entry.arguments?.getInt("ayah") ?: 0,
                    fromPlayer = entry.arguments?.getBoolean("fromPlayer") ?: false,
                    onBack = { back(entry) },
                )
            }

            composable(Routes.SETTINGS) { entry ->
                SettingsScreen(
                    viewModel = viewModel,
                    onBack = { back(entry) },
                    onExport = onExportLearnedAyahs,
                    onImport = onImportLearnedAyahs,
                )
            }

            composable(Routes.MARK_MANY) { entry ->
                MarkManyScreen(
                    viewModel = viewModel,
                    onBack = { back(entry) },
                    onRevise = backToMain,
                    onType = { navController.navigate(Routes.ADD_BY_DESCRIPTION) { launchSingleTop = true } },
                    onImport = onImportLearnedAyahs,
                    onExport = onExportLearnedAyahs,
                )
            }

            composable(Routes.ADD_BY_DESCRIPTION) { entry ->
                AddByDescriptionScreen(
                    viewModel = viewModel,
                    onBack = {
                        back(entry)
                        typingInGuide = false
                    },
                    onAdded = { if (typingInGuide) finishGuide(GuideEnd.PLAYER) },
                )
            }
        }
        if (showGuide && !typingInGuide && introBackground != PlayerBackgrounds.PLAIN) {
            // Held still: nothing is being recited yet.
            PlayerBackground(choice = introBackground, surah = 1, ayah = 1, animating = false, modifier = Modifier.fillMaxSize())
        }
    }
}
