package dev.lelonio.square.ui.player

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Velocity
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class PlayerCollapseDragTest {
    @get:Rule val compose = createComposeRule()

    private val source = NestedScrollDispatcher()
    private var offset = 0f
    private val releases = mutableListOf<Float>()

    private fun mount(delayed: Boolean = false) {
        val child = object : NestedScrollConnection {}
        compose.setContent {
            PlayerCollapseDrag(
                onDrag = { offset += it },
                onRelease = { releases += it; offset = 0f },
                open = { delayed || offset == 0f },
            ) {
                Box(Modifier.fillMaxSize().nestedScroll(child, source))
            }
        }
    }

    @Test fun flingReachingTheTopAfterReleaseCannotLeaveThePlayerHalfClosed() {
        mount()
        compose.runOnIdle {
            val v = Velocity(0f, 3400f)
            assertEquals(Velocity.Zero, runBlocking { source.dispatchPreFling(v) })
            val tail = Offset(0f, 125f)
            val spent = source.dispatchPostScroll(Offset(0f, 31f), tail, NestedScrollSource.SideEffect)
            runBlocking { source.dispatchPostFling(Velocity(0f, 3000f), Velocity(0f, 400f)) }
            assertEquals(0f, offset)
            assertEquals(Offset.Zero, spent)
            assertEquals(emptyList<Float>(), releases)
        }
    }

    @Test fun lastDownwardDeltaIsReleasedEvenBeforeTheMorphCoroutineRuns() {
        mount(delayed = true)
        compose.runOnIdle {
            val down = Offset(0f, 35f)
            source.dispatchPostScroll(Offset.Zero, down, NestedScrollSource.UserInput)
            val velocity = Velocity(0f, 550f)
            assertEquals(velocity, runBlocking { source.dispatchPreFling(velocity) })
            assertEquals(Velocity.Zero, runBlocking { source.dispatchPreFling(velocity) })
            assertEquals(listOf(550f), releases)
        }
    }

    @Test fun fingerCanContinuePastTheEdgeReverseAndReleaseExactlyOnce() {
        mount()
        compose.runOnIdle {
            val down = Offset(0f, 123f)
            assertEquals(down, source.dispatchPostScroll(Offset(0f, 50f), down, NestedScrollSource.UserInput))
            val up = Offset(0f, -23f)
            assertEquals(Offset.Zero, source.dispatchPreScroll(up, NestedScrollSource.SideEffect))
            assertEquals(up, source.dispatchPreScroll(up, NestedScrollSource.UserInput))
            assertEquals(100f, offset)
            val v = Velocity(0f, -240f)
            assertEquals(v, runBlocking { source.dispatchPreFling(v) })
            assertEquals(listOf(-240f), releases)
            assertEquals(0f, offset)
        }
    }
}
