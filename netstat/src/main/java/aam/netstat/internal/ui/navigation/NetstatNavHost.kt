package aam.netstat.internal.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import aam.netstat.internal.ui.list.TransactionListScreen
import aam.netstat.internal.ui.detail.TransactionDetailScreen
import aam.netstat.internal.ui.detail.cookies.CookieViewerScreen

@Composable
internal fun NetstatNavHost() {
    val navController = rememberNavController()
    NavHost(navController, startDestination = "list") {
        composable("list") {
            TransactionListScreen(
                onTransactionClick = { id -> navController.navigate("detail/$id") },
            )
        }
        composable(
            "detail/{id}",
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getLong("id") ?: return@composable
            TransactionDetailScreen(
                transactionId = id,
                onBack = { navController.popBackStack() },
                onNavigateToCookies = { txId -> navController.navigate("cookies/$txId") },
            )
        }
        composable(
            "cookies/{id}",
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getLong("id") ?: return@composable
            CookieViewerScreen(
                transactionId = id,
                onBack = { navController.popBackStack() },
            )
        }
    }
}
