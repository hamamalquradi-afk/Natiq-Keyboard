// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** Do not let background initialization race Robolectric's reset of framework shadows. */
class NatiqTestApplication : App() {
    override fun onCreate() {
        super.onCreate()
        awaitInitialization()
    }

    override fun onTerminate() {
        try {
            awaitInitialization()
        } finally {
            super.onTerminate()
        }
    }

    private fun awaitInitialization() = runBlocking {
        withTimeout(15_000) {
            startupScope.coroutineContext.job.children.toList().joinAll()
            RichInputMethodManager.getInstance().scope.coroutineContext.job.children.toList().joinAll()
        }
    }
}
