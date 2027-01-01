package com.kaan.watchlist.screens

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.AuthRepository
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.navigation.BottomNavScreen
import com.kaan.watchlist.navigation.Screen
import com.kaan.watchlist.screens.tabs.DiscoverTab
import com.kaan.watchlist.screens.tabs.FavoritesTab
import com.kaan.watchlist.screens.tabs.MyListTab
import com.kaan.watchlist.screens.tabs.SearchTab
import com.kaan.watchlist.screens.tabs.SettingsTab
import com.kaan.watchlist.ui.components.BottomMenu
import com.kaan.watchlist.ui.components.BottomMenuHeight
import com.kaan.watchlist.ui.components.DialogButtons
import com.kaan.watchlist.ui.components.DialogText
import com.kaan.watchlist.ui.components.LocalUpdateRequired
import com.kaan.watchlist.ui.components.MenuItem
import com.kaan.watchlist.ui.components.MessageBar
import com.kaan.watchlist.ui.components.PrimaryButton
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.SideMenu
import com.kaan.watchlist.ui.components.SideMenuWidth
import com.kaan.watchlist.ui.components.WlDialog
import com.kaan.watchlist.ui.components.leaveWithDpad
import com.kaan.watchlist.ui.components.rememberIsTv
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel
import kotlinx.coroutines.delay

private val menuItems = listOf(
    MenuItem(BottomNavScreen.Discover.route, BottomNavScreen.Discover.titleResId, R.drawable.ic_wl_home, R.drawable.ic_wl_home_fill),
    MenuItem(BottomNavScreen.Search.route, BottomNavScreen.Search.titleResId, R.drawable.ic_wl_search, R.drawable.ic_wl_search_fill),
    MenuItem(BottomNavScreen.MyList.route, BottomNavScreen.MyList.titleResId, R.drawable.ic_wl_bookmark, R.drawable.ic_wl_bookmark_fill),
    MenuItem(BottomNavScreen.Favorites.route, BottomNavScreen.Favorites.titleResId, R.drawable.ic_wl_heart, R.drawable.ic_wl_heart_fill),
    MenuItem(BottomNavScreen.Settings.route, BottomNavScreen.Settings.titleResId, R.drawable.ic_wl_sliders, R.drawable.ic_wl_sliders_fill)
)

@Composable
fun HomeScreen(rootNavController: NavController, viewModel: MediaViewModel) {
    val tabNavController = rememberNavController()
    val message by viewModel.message.collectAsState()
    val backStackEntry by tabNavController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: BottomNavScreen.Discover.route

    val isTv = rememberIsTv()
    val menuFocus = remember { FocusRequester() }
    val contentFocus = remember { FocusRequester() }
    val undoFocus = remember { FocusRequester() }
    var undoFocused by remember { mutableStateOf(false) }
    // Listelerim'den ve oyuncu sayfasından dönünce odak menüye değil, sayfayı açan öğeye gider.
    val returnFocus = remember { FocusRequester() }
    var openedLists by rememberSaveable { mutableStateOf(false) }
    var openedPerson by rememberSaveable { mutableStateOf<Int?>(null) }
    RequestTvFocus(if (openedLists || openedPerson != null) returnFocus else menuFocus)
    LaunchedEffect(Unit) {
        delay(1_000)
        openedLists = false
        openedPerson = null
    }

    HomeDialogs(viewModel)

    val openTab: (String) -> Unit = { route ->
        tabNavController.navigate(route) {
            popUpTo(tabNavController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    val loginNeeded = stringResource(R.string.friends_login_needed)
    val openFriends: () -> Unit = {
        if (AuthRepository.isSignedIn) rootNavController.navigate(Screen.Friends.route)
        else {
            viewModel.showMessage(loginNeeded)
            rootNavController.navigate(Screen.Login.route)
        }
    }
    val openMedia: (MediaItem) -> Unit = { rootNavController.navigate(Screen.Detail.createRoute(it.type, it.id)) }

    val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // Listenin son öğesi menünün arkasında kalmasın.
    val bottomSpace = navigationBar + if (isTv) 32.dp else BottomMenuHeight + 44.dp

    Box(Modifier.fillMaxSize().background(AppBackground)) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(start = if (isTv) SideMenuWidth + 16.dp else 0.dp)
                .onPreviewKeyEvent { event ->
                    // TV: "Geri al" görünürken ilk aşağı tuşu ona gider.
                    if (isTv && message?.onUndo != null && !undoFocused && event.key == Key.DirectionDown) {
                        if (event.type == KeyEventType.KeyDown) runCatching { undoFocus.requestFocus() }
                        true
                    } else {
                        false
                    }
                }
                .focusRequester(contentFocus)
                .focusRestorer()
                .focusGroup()
        ) {
            NavHost(
                navController = tabNavController,
                startDestination = BottomNavScreen.Discover.route,
                enterTransition = { fadeIn(tween(180)) },
                exitTransition = { fadeOut(tween(180)) }
            ) {
                composable(BottomNavScreen.Discover.route) {
                    DiscoverTab(
                        viewModel, bottomSpace, onMediaClick = openMedia, onOpenYear = { rootNavController.navigate(Screen.YearSummary.createRoute(it)) }, onOpenFriends = openFriends,
                        onOpenPick = { rootNavController.navigate(Screen.Pick.route) { launchSingleTop = true } },
                        onOpenCalendar = { rootNavController.navigate(Screen.Calendar.route) { launchSingleTop = true } },
                        onOpenGoal = { rootNavController.navigate(Screen.Goal.route) { launchSingleTop = true } }
                    )
                }
                composable(BottomNavScreen.Search.route) {
                    SearchTab(viewModel, bottomSpace, onMediaClick = openMedia)
                }
                composable(BottomNavScreen.MyList.route) {
                    MyListTab(
                        viewModel = viewModel,
                        bottomSpace = bottomSpace,
                        onMediaClick = openMedia,
                        onNavigateToStats = { rootNavController.navigate(Screen.Stats.route) },
                        onOpenLists = {
                            openedLists = true
                            rootNavController.navigate(Screen.OwnLists.route) { launchSingleTop = true }
                        },
                        listsFocus = returnFocus.takeIf { openedLists },
                        onGoToDiscover = { openTab(BottomNavScreen.Discover.route) }
                    )
                }
                composable(BottomNavScreen.Favorites.route) {
                    FavoritesTab(viewModel, bottomSpace, onMediaClick = openMedia, onGoToDiscover = { openTab(BottomNavScreen.Discover.route) })
                }
                composable(BottomNavScreen.Settings.route) {
                    SettingsTab(
                        viewModel = viewModel,
                        bottomSpace = bottomSpace,
                        onLogout = {
                            viewModel.setLoggedIn(false)
                            rootNavController.navigate(Screen.Login.route) {
                                popUpTo(Screen.Home.route) { inclusive = true }
                                launchSingleTop = true
                            }
                            AuthRepository.logout()
                        },
                        onOpenTelegramWeb = { rootNavController.navigate(Screen.TelegramWeb.route) },
                        onNavigateToSharedList = { code -> rootNavController.navigate(Screen.SharedList.createRoute(code)) },
                        onOpenStats = { rootNavController.navigate(Screen.Stats.route) },
                        onOpenInfo = { rootNavController.navigate(Screen.Info.createRoute(it)) },
                        onOpenFriends = openFriends,
                        onOpenAlarm = { rootNavController.navigate(Screen.Detail.createRoute(it.type, it.id)) },
                        onOpenPerson = {
                            openedPerson = it
                            rootNavController.navigate(Screen.Person.createRoute(it))
                        },
                        openedPerson = openedPerson,
                        personFocus = returnFocus
                    )
                }
            }
        }

        if (!isTv) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(bottomSpace + 12.dp)
                    .background(Brush.verticalGradient(0f to Color.Transparent, 0.75f to AppBackground.copy(alpha = 0.92f), 1f to AppBackground))
            )
            BottomMenu(
                items = menuItems,
                selectedRoute = currentRoute,
                onSelect = { openTab(it.route) },
                modifier = Modifier.align(Alignment.BottomCenter).padding(start = 20.dp, end = 20.dp, bottom = navigationBar + 20.dp)
                    // Menü içeriğin üstünde yüzer; yön araması altındaki sayfayı kendiliğinden bulamıyor.
                    .onPreviewKeyEvent { event ->
                        if (event.key != Key.DirectionUp) return@onPreviewKeyEvent false
                        if (event.type == KeyEventType.KeyDown) runCatching { contentFocus.requestFocus() }
                        true
                    }
            )
        } else {
            SideMenu(
                items = menuItems,
                selectedRoute = currentRoute,
                onSelect = { openTab(it.route) },
                selectedFocus = menuFocus,
                onMoveToContent = { runCatching { contentFocus.requestFocus() } },
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 16.dp)
            )
        }

        Box(
            Modifier
                .align(Alignment.BottomCenter)
                // Arama yazılırken "Geri al" klavyenin arkasında kalmasın.
                .windowInsetsPadding(WindowInsets.ime.add(WindowInsets(bottom = 12.dp)).union(WindowInsets(bottom = if (isTv) 24.dp else bottomSpace - 12.dp)))
                .onFocusChanged { undoFocused = it.hasFocus }
                .leaveWithDpad(isTv) { runCatching { contentFocus.requestFocus() } }
        ) {
            MessageBar(
                message = message,
                onUndo = { if (isTv) runCatching { contentFocus.requestFocus() }; viewModel.undoMessage(it) },
                onTimeout = { if (undoFocused) runCatching { contentFocus.requestFocus() }; viewModel.dismissMessage(it) },
                undoFocus = undoFocus
            )
        }
    }
}

@Composable
private fun HomeDialogs(viewModel: MediaViewModel) {
    val currentAnnouncement by viewModel.currentAnnouncement.collectAsState()
    val guestMergePrompt by viewModel.guestMergePrompt.collectAsState()
    val alarmIntro by viewModel.alarmIntro.collectAsState()
    val alarmIntroText = stringResource(R.string.alarm_intro)
    val updateRequired = LocalUpdateRequired.current

    // Pencere açıkken altta kalıp görünmeden kaybolmasın.
    val covered = currentAnnouncement != null || guestMergePrompt || updateRequired
    LaunchedEffect(alarmIntro, covered) {
        if (!alarmIntro || covered) return@LaunchedEffect
        delay(1_500)
        viewModel.showMessage(alarmIntroText, highlight = true)
        viewModel.closeAlarmIntro()
    }

    currentAnnouncement?.takeIf { !updateRequired }?.let { announcement ->
        val isEn = UiText.locale.language.startsWith("en")
        val focus = remember { FocusRequester() }
        RequestTvFocus(focus)
        val dismiss = { viewModel.dismissAnnouncement(announcement.id) }
        WlDialog(
            onDismissRequest = dismiss,
            title = announcement.getLocalizedTitle(isEn),
            buttons = { PrimaryButton(announcement.getLocalizedButtonText(isEn), dismiss, Modifier.fillMaxWidth(), focusRequester = focus) }
        ) {
            DialogText(announcement.getLocalizedMessage(isEn))
        }
    }

    if (guestMergePrompt) {
        val focus = remember { FocusRequester() }
        RequestTvFocus(focus)
        // Cevap verilmeden kapanmaz; yalnızca düğmeler kapatır.
        WlDialog(
            onDismissRequest = { },
            dismissable = false,
            buttons = {
                DialogButtons(
                    confirmText = stringResource(R.string.guest_merge_add),
                    onConfirm = { viewModel.answerGuestMerge(true) },
                    dismissText = stringResource(R.string.guest_merge_skip),
                    onDismiss = { viewModel.answerGuestMerge(false) },
                    confirmFocus = focus
                )
            }
        ) {
            DialogText(stringResource(R.string.guest_merge_question))
        }
    }
}
