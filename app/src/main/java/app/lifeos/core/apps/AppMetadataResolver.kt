package app.lifeos.core.apps

import android.content.Context
import android.content.pm.PackageManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppMetadataResolver @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val labelCache = ConcurrentHashMap<String, String>()
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO

    suspend fun resolveLabels(packageNames: Collection<String>): Map<String, String> =
        withContext(ioDispatcher) {
            if (packageNames.isEmpty()) return@withContext emptyMap()

            val pm = context.packageManager
            val resolved = LinkedHashMap<String, String>(packageNames.size)

            for (pkg in packageNames) {
                if (pkg.isBlank()) continue
                val cached = labelCache[pkg]
                if (cached != null) {
                    resolved[pkg] = cached
                } else {
                    val label = runCatching {
                        val appInfo = pm.getApplicationInfo(
                            pkg,
                            PackageManager.ApplicationInfoFlags.of(0L)
                        )
                        pm.getApplicationLabel(appInfo)?.toString()?.takeIf { it.isNotBlank() }
                    }.getOrNull() ?: pkg
                    labelCache[pkg] = label
                    resolved[pkg] = label
                }
            }
            resolved
        }
}
