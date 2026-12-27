package com.kaan.watchlist.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.kaan.watchlist.data.repository.MediaRepository
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.screens.DetailScreen
import com.kaan.watchlist.screens.HomeScreen
import com.kaan.watchlist.screens.LoginScreen
import com.kaan.watchlist.screens.RegisterScreen
import com.kaan.watchlist.screens.StatsScreen
import com.kaan.watchlist.screens.TelegramWebScreen
import com.kaan.watchlist.screens.TrailerScreen
import com.kaan.watchlist.viewmodel.MediaViewModel
import com.kaan.watchlist.viewmodel.MediaViewModelFactory

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@Composable
fun SetupNavGraph(
    navController: NavHostController,
    initialMediaId: Int? = null,
    initialMediaType: MediaType? = null,
    onInitialMediaIdHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val repository = remember { MediaRepository(context) }
    val traktRepository = remember { com.kaan.watchlist.data.repository.TraktRepository(context, repository) }
    val factory = remember { MediaViewModelFactory(repository, traktRepository) }
    val sharedViewModel: MediaViewModel = viewModel(factory = factory)

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                sharedViewModel.syncPlayWatched()
                sharedViewModel.refreshPlayProgress()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(initialMediaId, initialMediaType) {
        if (initialMediaId != null) {
            // Eski bildirimlerde tür yok; kayıt listeden bulunur.
            val type = initialMediaType ?: sharedViewModel.findMediaType(initialMediaId)
            if (type != null) {
                navController.navigate(Screen.Detail.createRoute(type, initialMediaId))
            }
            onInitialMediaIdHandled()
        }
    }

    NavHost(
        navController = navController,
        startDestination = if (sharedViewModel.isLoggedIn()) Screen.Home.route else Screen.Login.route
    ) {
        composable(route = Screen.Login.route) {
            LoginScreen(navController = navController, viewModel = sharedViewModel)
        }
        composable(route = Screen.Register.route) {
            RegisterScreen(navController = navController)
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
        ) { backStackEntry ->
            val mediaId = backStackEntry.arguments?.getInt("mediaId") ?: 0
            val mediaType = if (backStackEntry.arguments?.getString("type") == MediaType.TV.name) MediaType.TV else MediaType.MOVIE
            DetailScreen(navController = navController, viewModel = sharedViewModel, mediaId = mediaId, mediaType = mediaType)
        }
        composable(route = Screen.Stats.route) {
            StatsScreen(navController = navController, viewModel = sharedViewModel)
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
}
