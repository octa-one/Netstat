package aam.netstat.internal.ui

import aam.netstat.TestNetstat
import aam.netstat.api.Netstat
import aam.netstat.api.NetstatConnection
import aam.netstat.api.NetstatRequest
import aam.netstat.api.NetstatResponse
import aam.netstat.internal.NetstatDelegateImpl
import aam.netstat.internal.mock.MockRule
import aam.netstat.internal.mock.condition
import aam.netstat.internal.ui.list.ListStatHeader
import aam.netstat.internal.ui.list.requestStat
import aam.netstat.internal.ui.theme.NetstatTheme
import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The inspector as a user sees it: the real [NetstatActivity] over rows captured through the
 * public API. Every row is seeded and confirmed in the database before the next one and before the
 * activity starts, so what is asserted is what the list shows, not how fast it refreshes. Messages
 * carry payloads found nowhere else on screen — labels and badges repeat in chips and snackbars.
 */
@RunWith(AndroidJUnit4::class)
class TimelineUiTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<NetstatActivity>? = null

    @Before
    fun setUp() {
        TestNetstat.ensureInitialized()
        TestNetstat.clear()
    }

    @After
    fun tearDown() {
        scenario?.close()
        val mocks = NetstatDelegateImpl.component.mocks()
        mocks.state.value.rules.forEach { mocks.delete(it.id) }
        mocks.setActive(true)
    }

    @Test
    fun aCapturedCallBecomesAMock() {
        request("/mock-me")
        launch()

        waitFor(text("mock-me", substring = true))
        waitFor(text("1 mock is on"), present = false)
        compose.onNode(text("mock-me", substring = true)).performClick()
        waitFor(text("Request URL", substring = true) or text("REQUEST URL"))
        compose.onNode(hasContentDescription("More")).performClick()
        waitFor(text("Mock this response"))
        compose.onNode(text("Mock this response")).performClick()

        waitFor(text("New mock"))
        waitFor(text("api.example.com"))
        // Twice, as an impatient finger does: one rule, and one page back.
        compose.onNode(text("Save")).performTouchInput {
            click()
            advanceEventTime(80)
            click()
        }
        waitFor(text("New mock"), present = false)
        waitFor(text("Request URL", substring = true) or text("REQUEST URL"))

        val rule = NetstatDelegateImpl.component.mocks().state.value.rules.single()
        assertEquals("GET api.example.com/mock-me", rule.condition())
        assertEquals(200, rule.code)
        assertEquals("""{"ok":true}""", rule.body.filterNot { it.isWhitespace() })

        waitFor(hasContentDescription("Back"))
        compose.onNode(hasContentDescription("Back")).performClick()
        waitFor(text("1 mock is on"))
        compose.onNode(text("1 mock is on")).performClick()
        waitFor(text("Use mocks"))
        waitFor(text("/mock-me"))

        compose.onNode(hasContentDescription("Back")).performClick()
        waitFor(text("Turn off"))
        compose.onNode(text("Turn off")).performClick()
        waitFor(text("1 mock is on"), present = false)
        assertEquals("the rule itself stays", 1, NetstatDelegateImpl.component.mocks().state.value.rules.size)
    }

    @Test
    fun aBodyOfOneJsonValuePerLineIsShownWhole() {
        request("/lines", body = "{\"n\":\"first-line\"}\n{\"n\":\"second-line\"}\n")
        launch()

        waitFor(text("/lines"))
        compose.onNode(text("/lines")).performClick()
        waitFor(text("Response"))
        compose.onNode(text("Response")).performClick()
        waitFor(text("Raw"))
        waitFor(text("Response", substring = false) and hasClickAction(), present = false)
        // The space after the colon is the tree's; the body as text has none.
        waitFor(text("\"n\": \"first-line\""))
        waitFor(text("\"n\": \"second-line\""))
    }

    @Test
    fun aBodyThatIsNotJsonToItsEndOpensAsRaw() {
        request("/cut", body = "{\"n\":\"cut-short")
        launch()

        waitFor(text("/cut"))
        compose.onNode(text("/cut")).performClick()
        waitFor(text("Response"))
        compose.onNode(text("Response")).performClick()
        waitFor(text("cut-short", substring = true))
        compose.onNode(text("JSON")).assertDoesNotExist()

        compose.onNode(text("More")).performClick()
        waitFor(text("View as JSON"))
        compose.onNode(text("View as JSON")).performClick()
        waitFor(text("Can't show as JSON"))
    }

    @Test
    fun aLongPressDeletesAMock() {
        request("/anything")
        NetstatDelegateImpl.component.mocks().save(MockRule("1", "api.example.com", path = "/gone", code = 503))
        launch()

        waitFor(text("1 mock is on"))
        compose.onNode(text("1 mock is on")).performClick()
        waitFor(text("/gone"))
        compose.onNode(text("/gone")).performTouchInput { longClick() }
        waitFor(text("Delete"))
        compose.onNode(text("Delete")).performClick()
        waitFor(text("Delete this mock?"))
        compose.onNode(text("Delete")).performClick()
        waitFor(text("No mocks yet"))
        assertEquals(emptyList<MockRule>(), NetstatDelegateImpl.component.mocks().state.value.rules)
    }

    @Test
    fun aMockedCallSaysSoOnItsCard() {
        request("/real")
        request("/made-up")
        runBlocking { TestNetstat.repo.markMocked(awaitParent("https://api.example.com/made-up")) }
        launch()

        waitFor(text("/real"))
        waitFor(text("MOCKED") and text("/made-up"))
        compose.onAllNodes(text("MOCKED")).assertCountEquals(1)
    }

    @Test
    fun requestsAndFramesInterleaveNewestFirst() {
        val socket = connection("wss://ws.example.com/feed", "websocket")
        socket.received("frame-one")
        awaitMessages("wss://ws.example.com/feed", 1)
        request("/orders-between")
        socket.received("frame-two")
        awaitMessages("wss://ws.example.com/feed", 2)
        launch()

        val tops = listOf(text("frame-two"), text("orders-between", substring = true), text("frame-one"))
            .map { matcher -> waitFor(matcher); compose.onNode(matcher).fetchSemanticsNode().boundsInRoot.top }
        assertTrue("rows out of order: $tops", tops == tops.sorted())
    }

    @Test
    fun mutingAKindHidesOnlyThoseMessages() {
        val url = "mqtt://broker.example.com/mute"
        val mqtt = connection(url, "mqtt")
        mqtt.sent("ping-1", label = "ping")
        mqtt.received("pong-1", label = "pong")
        mqtt.received("data-1", label = "data")
        awaitMessages(url, 3)
        request("/kept-request")
        launch()

        waitFor(text("pong-1"))
        compose.onNode(text("pong-1")).performTouchInput { longClick() }
        waitFor(text("Hide “pong” messages"))
        compose.onNode(text("Hide “pong” messages")).performClick()

        waitFor(text("pong-1"), present = false)
        listOf(text("ping-1"), text("data-1"), text("kept-request", substring = true)).forEach { waitFor(it) }
        // Checked again once the rest is back: a list blanked by its refresh would pass the wait above.
        compose.onNode(text("pong-1")).assertDoesNotExist()
    }

    @Test
    fun aProtocolChipNarrowsTheListToThatProtocol() {
        val mqttUrl = "mqtt://broker.example.com/chip"
        connection(mqttUrl, "mqtt").received("mqtt-msg")
        awaitMessages(mqttUrl, 1)
        val wsUrl = "wss://ws.example.com/chip"
        connection(wsUrl, "websocket").received("ws-msg")
        awaitMessages(wsUrl, 1)
        request("/plain-request")
        launch()

        listOf(text("mqtt-msg"), text("ws-msg"), text("plain-request", substring = true)).forEach { waitFor(it) }
        // The chips come from their own query, not the list's: wait for this one too.
        val chip = hasText("MQTT") and isSelectable()
        waitFor(chip)
        compose.onNode(chip).performScrollTo().performClick()

        waitFor(text("ws-msg"), present = false)
        waitFor(text("plain-request", substring = true), present = false)
        waitFor(text("mqtt-msg"))
        compose.onNode(chip).assertIsSelected()
        // Checked again once the MQTT row is back: a list blanked by its refresh would pass the waits above.
        compose.onNode(text("ws-msg")).assertDoesNotExist()
        compose.onNode(text("plain-request", substring = true)).assertDoesNotExist()
    }

    @Test
    fun scrolledAwayTheListSaysWhatArrivedAndGoesBackToIt() {
        val url = "wss://ws.example.com/long"
        val socket = connection(url, "websocket")
        repeat(120) { socket.received("row-$it-end") }
        awaitMessages(url, 120)
        launch()

        waitFor(text("row-119-end"))
        compose.onNode(text("Top")).assertDoesNotExist()
        // Offered while the finger is still down, not once the list has stopped.
        val list = compose.onNode(hasScrollToIndexAction())
        list.performTouchInput {
            down(bottomCenter)
            repeat(40) { moveBy(Offset(0f, -200f)) }
        }
        waitFor(text("Top"))
        list.performTouchInput { up() }
        socket.received("late-one")
        socket.received("late-two")
        waitFor(text("2 new"))
        // Nothing moved under the reader.
        compose.onNode(text("late-two")).assertDoesNotExist()

        compose.onNode(text("2 new")).performClick()
        waitFor(text("late-two"))
        waitFor(text("2 new"), present = false)
        // At the top again, so the next one comes into view by itself.
        socket.received("late-three")
        waitFor(text("late-three"))
        compose.onNode(text("late-three")).assertIsDisplayed()
    }

    @Test
    fun tappingAFrameOpensItsScreen() {
        val url = "wss://ws.example.com/open"
        connection(url, "websocket").received("open-me-frame")
        awaitMessages(url, 1)
        launch()

        waitFor(text("open-me-frame"))
        // Only the frame screen has a payload card.
        waitFor(text("Payload"), present = false)
        compose.onNode(text("open-me-frame")).performClick()
        waitFor(text("Payload"))
        waitFor(text("Frame"))
    }

    @Test
    fun aConnectionScreenOpensTheListOnItsOwnMessages() {
        val url = "mqtt://broker.example.com/scoped"
        connection(url, "mqtt").received("scoped-msg")
        awaitMessages(url, 1)
        request("/outside-the-scope")
        launch()

        waitFor(text("outside-the-scope", substring = true))
        openConnectionOf("scoped-msg")
        compose.onNode(text("View all", substring = true)).performClick()

        // Two screens down, straight back to the one list.
        waitFor(hasScrollToIndexAction())
        waitFor(text("scoped-msg"))
        waitFor(text("outside-the-scope", substring = true), present = false)
        // The scope is left first; the request is done with and does not scope the list again.
        pressBack()
        waitFor(text("outside-the-scope", substring = true))
        waitFor(text("scoped-msg"))
    }

    @Test
    fun aConnectionScreenHidesItsMessagesFromTheList() {
        val url = "mqtt://broker.example.com/muted-here"
        connection(url, "mqtt").received("muted-msg")
        awaitMessages(url, 1)
        request("/still-listed")
        launch()

        waitFor(text("muted-msg"))
        openConnectionOf("muted-msg")
        compose.onNode(hasContentDescription("More")).performClick()
        waitFor(text("Hide this connection's messages"))
        compose.onNode(text("Hide this connection's messages")).performClick()

        waitFor(text("still-listed", substring = true))
        waitFor(text("muted-msg"), present = false)
    }

    @Test
    fun aRecreatedActivityStaysOnItsScreenAndBackLeadsToTheList() {
        val url = "wss://ws.example.com/recreated"
        connection(url, "websocket").received("kept-open-frame")
        awaitMessages(url, 1)
        launch()

        waitFor(text("kept-open-frame"))
        openConnectionOf("kept-open-frame")
        scenario!!.recreate()
        waitFor(text("View all", substring = true))
        pressBack()
        waitFor(text("Payload"))
        pressBack()
        waitFor(hasScrollToIndexAction())
        waitFor(text("kept-open-frame"))
    }

    @Test
    fun aLaunchPresetFiltersTheListOnce() {
        val url = "mqtt://broker.example.com/preset"
        connection(url, "mqtt").received("preset-msg")
        awaitMessages(url, 1)
        request("/filtered-out")
        launch { putExtra(Netstat.EXTRA_PRESET, "netstat:1;protocol=mqtt") }

        waitFor(text("Preset applied"))
        waitFor(text("preset-msg"))
        waitFor(text("filtered-out", substring = true), present = false)
        // Taken back, it stays back: a rotation does not apply the launch again.
        compose.onNode(text("Undo")).performClick()
        waitFor(text("filtered-out", substring = true))
        scenario!!.recreate()
        waitFor(text("preset-msg"))
        waitFor(text("filtered-out", substring = true))
    }

    @Test
    fun aRequestIsNarrowedToItsHostFromItsMenu() {
        request("/on-this-host")
        val url = "wss://elsewhere.example.org/feed"
        connection(url, "websocket").received("other-host-frame")
        awaitMessages(url, 1)
        launch()

        waitFor(text("other-host-frame"))
        compose.onNode(text("on-this-host", substring = true)).performTouchInput { longClick() }
        listOf("Copy URL", "Copy as cURL", "Show only this host").forEach { waitFor(text(it)) }
        compose.onNode(text("Show only this host")).performClick()
        waitFor(text("other-host-frame"), present = false)
        waitFor(text("on-this-host", substring = true))
    }

    @Test
    fun theMenuButtonStaysOnTheNarrowestScreenAtTheLargestFont() {
        launch()
        scenario!!.onActivity { activity ->
            activity.setContent {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f)) {
                    NetstatTheme {
                        Box(Modifier.width(320.dp)) {
                            ListStatHeader(requestStat(12_345, 1_234, 28_490), onExport = {}, onClearAll = {})
                        }
                    }
                }
            }
        }
        val counts = hasContentDescription("12345 requests, 1234 errors", substring = true)
        waitFor(counts)
        val density = ApplicationProvider.getApplicationContext<android.content.Context>().resources.displayMetrics.density
        val menu = compose.onNode(hasContentDescription("More")).fetchSemanticsNode().boundsInRoot
        val stats = compose.onNode(counts).fetchSemanticsNode().boundsInRoot
        assertTrue("menu at $menu", menu.width >= 20 * density && menu.right <= 320 * density)
        assertTrue("counts $stats run into the menu $menu", stats.right <= menu.left)
    }

    // --- seeding -----------------------------------------------------------------------------

    private fun connection(url: String, protocol: String): NetstatConnection =
        Netstat.openConnection(url, protocol).also { it.opened(if (protocol == "websocket") 101 else 0) }

    private fun request(path: String, body: String = """{"ok":true}""") {
        val url = "https://api.example.com$path"
        Netstat.logTransaction(
            NetstatRequest.fromBody("GET", url),
            NetstatResponse.fromBody(200, body = body.toByteArray(), contentType = "application/json", durationMs = 12),
        )
        awaitParent(url)
    }

    /** Waits for [count] messages under the connection opened with [url]. */
    private fun awaitMessages(url: String, count: Int) = runBlocking {
        val id = awaitParent(url)
        poll("$count messages for $url") { TestNetstat.repo.dao.getMessagesByParentIds(listOf(id)).size >= count }
    }

    /** The top-level row whose request URL is [url], once it is stored. */
    private fun awaitParent(url: String): Long = runBlocking {
        var found: Long? = null
        poll("a row for $url") {
            val dao = TestNetstat.repo.dao
            val ids = dao.getAllTransactionIds()
            found = dao.getHttpRequestsByTransactionIds(ids).firstOrNull { it.url == url }?.transactionId
            found != null
        }
        found!!
    }

    private suspend fun poll(what: String, done: suspend () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!done()) {
            if (System.currentTimeMillis() > deadline) fail("timed out waiting for $what")
            kotlinx.coroutines.delay(25)
        }
    }

    // --- the screen --------------------------------------------------------------------------

    private fun launch(extras: Intent.() -> Unit = {}) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        scenario = ActivityScenario.launch(Intent(context, NetstatActivity::class.java).apply(extras))
    }

    /** From the list to the screen of the connection that carried [payload], through the message's own. */
    private fun openConnectionOf(payload: String) {
        compose.onNode(text(payload)).performClick()
        val row = text("Connection")
        waitFor(row)
        compose.onNode(row).performClick()
        waitFor(text("View all", substring = true))
    }

    private fun pressBack() {
        compose.waitForIdle()
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
    }

    private fun text(value: String, substring: Boolean = false) = hasText(value, substring = substring)

    /** Room and Paging run on threads Compose does not track, so idleness proves nothing: wait for content. */
    @OptIn(ExperimentalTestApi::class)
    private fun waitFor(matcher: SemanticsMatcher, present: Boolean = true) {
        compose.waitUntil(10_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() == present }
    }
}
