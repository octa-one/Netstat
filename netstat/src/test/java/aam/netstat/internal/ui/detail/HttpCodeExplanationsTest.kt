package aam.netstat.internal.ui.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpCodeExplanationsTest {

    @Test
    fun aPlainSuccessHasNoCauses() {
        assertEquals(emptyList<String>(), HttpCodeExplanations.explanation(200).causes)
        assertEquals(emptyList<String>(), HttpCodeExplanations.explanation(202).causes)
    }

    @Test
    fun onlyAnInterimResponseIsStillInProgress() {
        val waiting = (100..599).filter { code ->
            HttpCodeExplanations.explanation(code).causes.any { "has not arrived yet" in it }
        }
        assertEquals((100..199).toList(), waiting)
    }

    @Test
    fun everyFailureHasACause() {
        assertTrue((400..599).all { HttpCodeExplanations.explanation(it).causes.isNotEmpty() })
    }
}
