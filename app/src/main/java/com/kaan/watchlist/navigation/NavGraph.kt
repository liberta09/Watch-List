package com.kaan.watchlist.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import com.kaan.watchlist.data.repository.AuthRepository

import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.screens.friends.AddFriendScreen
import com.kaan.watchlist.screens.friends.FriendProfileScreen
import com.kaan.watchlist.screens.friends.FriendsScreen
import com.kaan.watchlist.screens.AlarmHost
import com.kaan.watchlist.screens.CalendarScreen
import com.kaan.watchlist.screens.DetailScreen
import com.kaan.watchlist.screens.GoalScreen
import com.kaan.watchlist.screens.HomeScreen
import com.kaan.watchlist.screens.InfoScreen
import com.kaan.watchlist.screens.LoginScreen
import com.kaan.watchlist.screens.OwnListScreen
import com.kaan.watchlist.screens.OwnListsScreen
import com.kaan.watchlist.screens.PersonScreen
import com.kaan.watchlist.screens.PickResultScreen
import com.kaan.watchlist.screens.PickScreen
import com.kaan.watchlist.screens.RegisterScreen
import com.kaan.watchlist.screens.StatsScreen
import com.kaan.watchlist.screens.TelegramWebScreen
import com.kaan.watchlist.screens.TrailerScreen
import com.kaan.watchlist.screens.YearSummaryScreen
import com.kaan.watchlist.screens.UpdatePrompt
import com.kaan.watchlist.viewmodel.MediaViewModel
import com.kaan.watchlist.viewmodel.MediaViewModelFactory

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.flow.first
import com.kaan.watchlist.screens.TogetherScreen

@Composable
fun SetupNavGraph(
    navController: NavHostController,
    initialMediaId: Int? = null,
    initialMediaType: MediaType? = null,
    onInitialMediaIdHandled: () -> Unit = {},
    initialPersonId: Int? = null,
    onInitialPersonIdHandled: () -> Unit = {},
    invitedName: String? = null,
    onInviteHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val factory = remember { MediaViewModelFactory(context) }
    val sharedViewModel: MediaViewModel = viewModel(factory = factory)

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                sharedViewModel.syncPlayWatched()
                sharedViewModel.refreshPlayProgress()
                sharedViewModel.refreshAccount()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Ana sayfaya yalnızca gerçek hesapla girilir. Oturum internetsiz de cihazda durur, kullanıcı içeride kalır.
    val startDestination = remember {
        sharedViewModel.alignLoginState()
        if (AuthRepository.isSignedIn) Screen.Home.route else Screen.Login.route
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val onAuthScreen = currentRoute == null || currentRoute == Screen.Login.route || currentRoute == Screen.Register.route ||
        (currentRoute == Screen.Info.route && !AuthRepository.isSignedIn)

    // Oturum başka yoldan kapandıysa (hesap silindi, eski ekran geri yüklendi) giriş ekranına dönülür.
    LaunchedEffect(Unit) {
        AuthRepository.signedInFlow.collect { signedIn ->
            val route = snapshotFlow { navController.currentDestination?.route }.first { it != null }
            // Gizlilik politikası kayıt ekranından da açılır; altında Ayarlar varsa oturum yeni kapanmıştır.
            val openedFromRegister = route == Screen.Info.route && navController.previousBackStackEntry?.destination?.route == Screen.Register.route
            if (!signedIn && route != Screen.Login.route && route != Screen.Register.route && !openedFromRegister) {
                sharedViewModel.setLoggedIn(false)
                navController.navigate(Screen.Login.route) {
                    popUpTo(navController.graph.id) { inclusive = true }
                    launchSingleTop = true
                }
            }
        }
    }

    // Bildirim veya widget'tan gelen yapım, giriş yapılmamışsa bekler ve girişten sonra açılır.
    LaunchedEffect(initialMediaId, initialMediaType, onAuthScreen) {
        if (initialMediaId != null && !onAuthScreen) {
            // Eski bildirimlerde tür yok; kayıt listeden bulunur.
            val type = initialMediaType ?: sharedViewModel.awaitMediaType(initialMediaId)
            if (type != null) {
                navController.navigate(Screen.Detail.createRoute(type, initialMediaId))
            }
            onInitialMediaIdHandled()
        }
    }

    LaunchedEffect(initialPersonId, onAuthScreen) {
        if (initialPersonId != null && !onAuthScreen) {
            navController.navigate(Screen.Person.createRoute(initialPersonId))
            onInitialPersonIdHandled()
        }
    }

    // Davet bağlantısı da girişten sonrasını bekler; yalnızca arama sonucunu açar, istek göndermez.
    LaunchedEffect(invitedName, onAuthScreen) {
        if (invitedName != null && !onAuthScreen) {
            navController.navigate(Screen.AddFriend.createRoute(invitedName))
            onInviteHandled()
        }
    }

    if (!onAuthScreen) AlarmHost(sharedViewModel)

    NavHost(
        navController = navController,
        startDestination = startDestination,
        enterTransition = { fadeIn(tween(200)) },
        exitTransition = { fadeOut(tween(200)) }
    ) {
        composable(route = Screen.Login.route) {
            LoginScreen(navController = navController, viewModel = sharedViewModel)
        }
        composable(route = Screen.Register.route) {
            RegisterScreen(navController = navController, viewModel = sharedViewModel)
        }
        composable(route = Screen.Home.route) {
            HomeScreen(rootNavController = navController, viewModel = sharedViewModel)
        }
        composable(route = Screen.TelegramWeb.route) {
            TelegramWebScreen(navController = navController)
        }
        composable(
            route = Screen.Detail.route,
            arguments = listOf(
                navArgument("type") { type = NavType.StringType },
                navArgument("mediaId") { type = NavType.IntType }
            )
        ) { entry ->
            val mediaId = entry.arguments?.getInt("mediaId") ?: 0
            val mediaType = if (entry.arguments?.getString("type") == MediaType.TV.name) MediaType.TV else MediaType.MOVIE
            DetailScreen(navController = navController, viewModel = sharedViewModel, mediaId = mediaId, mediaType = mediaType)
        }
        composable(route = Screen.Person.route, arguments = listOf(navArgument("personId") { type = NavType.IntType })) { entry ->
            PersonScreen(navController = navController, viewModel = sharedViewModel, personId = entry.arguments?.getInt("personId") ?: 0)
        }
        composable(route = Screen.OwnLists.route) {
            OwnListsScreen(navController = navController, viewModel = sharedViewModel)
        }
        composable(route = Screen.OwnList.route, arguments = listOf(navArgument("listId") { type = NavType.StringType })) { entry ->
            OwnListScreen(navController = navController, viewModel = sharedViewModel, listId = entry.arguments?.getString("listId").orEmpty())
        }
        composable(route = Screen.Friends.route) {
            FriendsScreen(navController = navController, viewModel = sharedViewModel)
        }
        composable(
            route = Screen.AddFriend.route,
            arguments = listOf(navArgument("name") { type = NavType.StringType; nullable = true })
        ) { entry ->
            AddFriendScreen(navController = navController, viewModel = sharedViewModel, invited = entry.arguments?.getString("name"))
        }
        composable(
            route = Screen.FriendProfile.route,
            arguments = listOf(navArgument("uid") { type = NavType.StringType })
        ) { entry ->
            FriendProfileScreen(navController = navController, viewModel = sharedViewModel, uid = entry.arguments?.getString("uid").orEmpty())
        }
        composable(route = Screen.Stats.route) {
            StatsScreen(navController = navController, viewModel = sharedViewModel)
        }
        composable(route = Screen.Goal.route) {
            GoalScreen(navController = navController, viewModel = sharedViewModel)
        }
        composable(route = Screen.Calendar.route) {
            CalendarScreen(navController = navController, viewModel = sharedViewModel)
        }
        composable(route = Screen.Pick.route) {
            PickScreen(navController = navController, viewModel = sharedViewModel)
        }
        composable(route = Screen.PickResult.route) {
            PickResultScreen(navController = navController, viewModel = sharedViewModel)
        }
        composable(route = Screen.Together.route, arguments = listOf(navArgument("uid") { type = NavType.StringType })) { entry ->
            TogetherScreen(navController = navController, viewModel = sharedViewModel, uid = entry.arguments?.getString("uid").orEmpty())
        }
        composable(
            route = Screen.YearSummary.route,
            arguments = listOf(navArgument("year") { type = NavType.IntType; defaultValue = 0 })
        ) { entry ->
            YearSummaryScreen(navController = navController, viewModel = sharedViewModel, initialYear = entry.arguments?.getInt("year")?.takeIf { it > 0 })
        }
        composable(
            route = Screen.Info.route,
            arguments = listOf(navArgument("page") { type = NavType.StringType })
        ) { entry ->
            val page = InfoPage.entries.find { it.name == entry.arguments?.getString("page") } ?: InfoPage.PRIVACY
            InfoScreen(navController = navController, page = page)
        }
        composable(
            route = Screen.Trailer.route,
            arguments = listOf(navArgument("videoId") { type = NavType.StringType })
        ) { backStackEntry ->
            val videoId = backStackEntry.arguments?.getString("videoId") ?: ""
            TrailerScreen(navController = navController, trailerKey = videoId)
        }
        composable(
            route = Screen.SharedList.route,
            arguments = listOf(navArgument("code") { type = NavType.StringType })
        ) { backStackEntry ->
            val code = backStackEntry.arguments?.getString("code") ?: ""
            com.kaan.watchlist.screens.SharedListScreen(navController = navController, viewModel = sharedViewModel, code = code)
        }
    }
    UpdatePrompt(sharedViewModel, visible = currentRoute == Screen.Home.route || onAuthScreen)
}
