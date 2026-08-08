package aam.netstat.internal.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import aam.netstat.internal.ui.list.TransactionListScreen
import aam.netstat.internal.ui.detail.BodyDetailScreen
import aam.netstat.internal.ui.detail.QueryParamsScreen
import aam.netstat.internal.ui.detail.TransactionDetailScreen
import aam.netstat.internal.ui.detail.WebSocketConnectionScreen
import aam.netstat.internal.ui.detail.WebSocketFrameDetailScreen
import aam.netstat.internal.ui.detail.cookies.CookieViewerScreen
import aam.netstat.internal.ui.detail.tls.TlsDetailScreen

@Composable
internal fun NetstatNavHost() {
    val navController = rememberNavController()
    NavHost(navController, startDestination = "list") {
        composable("list") {
            TransactionListScreen(
                onTransactionClick = { id -> navController.navigate("detail/$id") },
                onWebSocketClick = { id -> navController.navigate("websocket/$id") },
                onFrameClick = { frameId -> navController.navigate("frame/$frameId") },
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
                onNavigateToBody = { type -> navController.navigate("detail/$id/body/$type") },
                onNavigateToTls = { navController.navigate("detail/$id/tls") },
                onNavigateToQueryParams = { navController.navigate("detail/$id/query-params") },
            )
        }
        composable(
            "detail/{id}/body/{type}",
            arguments = listOf(
                navArgument("id") { type = NavType.LongType },
                navArgument("type") { type = NavType.StringType },
            ),
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getLong("id") ?: return@composable
            val type = backStackEntry.arguments?.getString("type") ?: return@composable
            BodyDetailScreen(
                transactionId = id,
                type = type,
                onBack = { navController.popBackStack() },
            )
        }
        composable(
            "detail/{id}/tls",
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getLong("id") ?: return@composable
            TlsDetailScreen(
                transactionId = id,
                onBack = { navController.popBackStack() },
            )
        }
        composable(
            "detail/{id}/query-params",
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getLong("id") ?: return@composable
            QueryParamsScreen(
                transactionId = id,
                onBack = { navController.popBackStack() },
            )
        }
        composable(
            "websocket/{id}",
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getLong("id") ?: return@composable
            WebSocketConnectionScreen(
                transactionId = id,
                onBack = { navController.popBackStack() },
                onFrameClick = { frameId -> navController.navigate("frame/$frameId") },
            )
        }
        composable(
            "frame/{id}",
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getLong("id") ?: return@composable
            WebSocketFrameDetailScreen(
                frameId = id,
                onBack = { navController.popBackStack() },
                onNavigateToConnection = { txId -> navController.navigate("websocket/$txId") },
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
