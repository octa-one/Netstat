package aam.netstat.internal.ui.detail

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Test

class BodyViewStateTest {

    private val state = BodyViewState(CoroutineScope(Dispatchers.Unconfined))

    @Test
    fun anUntouchedCardFollowsTheBodyThatArrives() {
        // A response in progress has no type yet, so Raw is all there is.
        state.defaultView("Raw")
        state.defaultView("Image")
        assertEquals("Image", state.selectedLabel)
    }

    @Test
    fun aPickedViewStaysWhenTheBodyArrives() {
        state.defaultView("Raw")
        state.selectView("Raw")
        state.defaultView("JSON")
        state.reconcileView(listOf("JSON", "Raw", "Hex"))
        assertEquals("Raw", state.selectedLabel)
    }
}
