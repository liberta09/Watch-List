package com.kaan.watchlist.navigation

import com.kaan.watchlist.domain.model.MediaType

sealed class Screen(val route: String) {
    object Login : Screen("login_screen")
    object Register : Screen("register_screen")
    object Home : Screen("home_screen") // This will be the main host
    object TelegramWeb : Screen("telegram_web")
    object Detail : Screen("detail_screen/{type}/{mediaId}") {
        fun createRoute(type: MediaType, mediaId: Int) = "detail_screen/${type.name}/$mediaId"
    }
    object Person : Screen("person/{personId}") {
        fun createRoute(personId: Int) = "person/$personId"
    }
    object OwnLists : Screen("own_lists")
    object OwnList : Screen("own_list/{listId}") {
        fun createRoute(listId: String) = "own_list/$listId"
    }
    object Stats : Screen("stats_screen")
    object Goal : Screen("goal")
    object Calendar : Screen("calendar")
    object Pick : Screen("what_to_watch")
    object PickResult : Screen("what_to_watch_result")
    object Together : Screen("together/{uid}") {
        fun createRoute(uid: String) = "together/$uid"
    }
    object Friends : Screen("friends")
    object AddFriend : Screen("add_friend?name={name}") {
        fun createRoute(name: String? = null) = if (name == null) "add_friend" else "add_friend?name=$name"
    }
    object FriendProfile : Screen("friend_profile/{uid}") {
        fun createRoute(uid: String) = "friend_profile/$uid"
    }
    object YearSummary : Screen("year_summary?year={year}") {
        fun createRoute(year: Int? = null) = if (year == null) "year_summary" else "year_summary?year=$year"
    }
    object Info : Screen("info_screen/{page}") {
        fun createRoute(page: InfoPage) = "info_screen/${page.name}"
    }
    object Trailer : Screen("trailer_screen/{videoId}") {
        fun createRoute(videoId: String) = "trailer_screen/$videoId"
    }
    object SharedList : Screen("shared_list_screen/{code}") {
        fun createRoute(code: String) = "shared_list_screen/$code"
    }
}

/** Giriş yapmadan ve internetsiz de açılan yazı sayfaları. */
enum class InfoPage { PRIVACY, SOURCES }

sealed class BottomNavScreen(val route: String, val titleResId: Int) {
    object Discover : BottomNavScreen("discover", com.kaan.watchlist.R.string.home_tab_discover)
    object Search : BottomNavScreen("search", com.kaan.watchlist.R.string.home_tab_search)
    object MyList : BottomNavScreen("my_list", com.kaan.watchlist.R.string.home_tab_my_list)
    object Favorites : BottomNavScreen("favorites", com.kaan.watchlist.R.string.home_tab_favorites)
    object Settings : BottomNavScreen("settings", com.kaan.watchlist.R.string.home_tab_settings)
}
