package aam.netstat.internal.ui.navigation

import aam.netstat.internal.ui.common.NetstatSnackbarScope
import aam.netstat.internal.ui.detail.BodyDetailScreen
import aam.netstat.internal.ui.detail.QueryParamsScreen
import aam.netstat.internal.ui.detail.TransactionDetailScreen
import aam.netstat.internal.ui.detail.WebSocketAnalyticsScreen
import aam.netstat.internal.ui.detail.WebSocketConnectionScreen
import aam.netstat.internal.ui.detail.WebSocketFrameDetailScreen
import aam.netstat.internal.ui.detail.cookies.CookieViewerScreen
import aam.netstat.internal.ui.detail.tls.CertificateDetailScreen
import aam.netstat.internal.ui.detail.tls.TlsDetailScreen
import aam.netstat.internal.ui.list.TransactionListScreen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

@Composable
internal fun NetstatNavHost(
    /** Opens the list on the clear-all confirmation (notification Clear action, 2o → 2q). */
    requestClearAll: Boolean = false,
    onClearAllRequestHandled: () -> Unit = {},
    /** Preset string the app was launched with — the list opens filtered by it. */
    launchPreset: String? = null,
    onLaunchPresetHandled: () -> Unit = {},
) {
    val navController = rememberNavController()
    NetstatSnackbarScope {
    NavHost(navController, startDestination = "list") {
        composable("list") { entry ->
            // A socket screen asks for the feed scoped to it (3i) by handing the request back here
            // and popping — there is one list, not a second one per socket.
            val scopeId by entry.savedStateHandle
                .getStateFlow(SCOPE_ID, 0L)
                .collectAsState()
            val scopeName by entry.savedStateHandle
                .getStateFlow<String?>(SCOPE_NAME, null)
                .collectAsState()
            val scopeIsStream by entry.savedStateHandle
                .getStateFlow(SCOPE_IS_STREAM, false)
                .collectAsState()
            TransactionListScreen(
                onTransactionClick = { id -> navController.navigate("detail/$id") },
                onWebSocketClick = { id -> navController.navigate("websocket/$id") },
                onFrameClick = { frameId -> navController.navigate("frame/$frameId") },
                onStreamBodyClick = { id -> navController.navigate("detail/$id/body/response") },
                requestClearAll = requestClearAll,
                onClearAllRequestHandled = onClearAllRequestHandled,
                launchPreset = launchPreset,
                onLaunchPresetHandled = onLaunchPresetHandled,
                scopedId = scopeId.takeIf { it != 0L },
                scopedName = scopeName,
                scopedIsStream = scopeIsStream,
                onScopeHandled = {
                    entry.savedStateHandle[SCOPE_ID] = 0L
                    entry.savedStateHandle[SCOPE_NAME] = null
                    entry.savedStateHandle[SCOPE_IS_STREAM] = false
                },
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
                onViewStreamEvents = { txId, name -> navController.scopeListToConnection(txId, name, isStream = true) },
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
                onCertificateClick = { index -> navController.navigate("detail/$id/tls/cert/$index") },
            )
        }
        composable(
            "detail/{id}/tls/cert/{index}",
            arguments = listOf(
                navArgument("id") { type = NavType.LongType },
                navArgument("index") { type = NavType.IntType },
            ),
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getLong("id") ?: return@composable
            val index = backStackEntry.arguments?.getInt("index") ?: return@composable
            CertificateDetailScreen(
                transactionId = id,
                chainIndex = index,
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
                onViewFrames = { txId, name -> navController.scopeListToConnection(txId, name) },
                onViewAnalytics = { txId -> navController.navigate("websocket/$txId/analytics") },
            )
        }
        composable(
            "websocket/{id}/analytics",
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getLong("id") ?: return@composable
            WebSocketAnalyticsScreen(
                transactionId = id,
                onBack = { navController.popBackStack() },
                onViewFrames = { txId, name -> navController.scopeListToConnection(txId, name) },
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
}

private const val SCOPE_ID = "scopedId"
private const val SCOPE_NAME = "scopedName"
private const val SCOPE_IS_STREAM = "scopedIsStream"

/**
 * Sends the user back to the one transaction list, scoped to a connection — a socket's frames
 * (3i/3k) or a stream's events (3L) — instead of opening a second list per connection. The request
 * rides on the list entry's saved state so the existing screen, and its paging, is reused rather
 * than recreated.
 */
private fun NavHostController.scopeListToConnection(
    transactionId: Long,
    name: String,
    isStream: Boolean = false,
) {
    val listEntry = getBackStackEntry("list")
    listEntry.savedStateHandle[SCOPE_ID] = transactionId
    listEntry.savedStateHandle[SCOPE_NAME] = name
    listEntry.savedStateHandle[SCOPE_IS_STREAM] = isStream
    popBackStack("list", inclusive = false)
}
