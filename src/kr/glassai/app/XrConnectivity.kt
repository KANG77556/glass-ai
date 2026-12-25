package kr.glassai.app

import android.content.Context
import androidx.xr.projected.experimental.ExperimentalProjectedApi
import androidx.xr.projected.ProjectedContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect

/** One capture, one observer; a disconnect terminates the shot, never restarts it. */
internal object XrConnectivity {
    @OptIn(ExperimentalProjectedApi::class, ExperimentalCoroutinesApi::class)
    @JvmStatic
    fun observe(context: Context, connected: Runnable, disconnected: Runnable): Job =
        CoroutineScope(Dispatchers.Main).launch {
            try {
                ProjectedContext.isProjectedDeviceConnected(context, coroutineContext).collect { active ->
                    if (active) connected.run() else disconnected.run()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: RuntimeException) {
                disconnected.run()
            } catch (_: LinkageError) {
                disconnected.run()
            }
        }
}
