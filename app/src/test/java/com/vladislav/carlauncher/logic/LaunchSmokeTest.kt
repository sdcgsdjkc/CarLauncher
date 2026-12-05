package com.vladislav.carlauncher.logic

import androidx.test.core.app.ActivityScenario
import com.vladislav.carlauncher.MainActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import android.os.Looper
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Запуск всего лаунчера: ViewModel, сервисы, экраны. Падение в инициализации — тест упадёт. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w1280dp-h720dp-land-mdpi")
class LaunchSmokeTest {
    @Test fun launchResumePauseRecreate() {
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(8))
            sc.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
            sc.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            sc.recreate()
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(8))
        }
    }
}
