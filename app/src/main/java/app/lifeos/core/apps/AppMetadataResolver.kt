package app.lifeos.core.apps

import android.content.Context
import android.content.pm.PackageManager
import app.lifeos.core.db.dao.AppMetadataDao
import app.lifeos.core.db.entity.AppMetadataEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Resolves human-readable app labels from [PackageManager] and persists them in `app_metadata`
 * so uninstalled apps retain their display name in Screen Time & Trends.
 */
@Singleton
class AppMetadataResolver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appMetadataDao: AppMetadataDao
) {
    private val labelCache = ConcurrentHashMap<String, String>()
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO

    suspend fun resolveLabels(packageNames: Collection<String>): Map<String, String> =
        withContext(ioDispatcher) {
            val unique = packageNames.filter { it.isNotBlank() }.distinct()
            if (unique.isEmpty()) return@withContext emptyMap()

            val pm = context.packageManager
            val resolved = LinkedHashMap<String, String>(unique.size)
            val missingFromPm = mutableListOf<String>()
            val toPersist = mutableListOf<AppMetadataEntity>()
            val now = System.currentTimeMillis()

            for (pkg in unique) {
                val cached = labelCache[pkg]
                if (cached != null) {
                    resolved[pkg] = cached
                    continue
                }
                val pmLabel = runCatching {
                    val appInfo = pm.getApplicationInfo(
                        pkg,
                        PackageManager.ApplicationInfoFlags.of(0L)
                    )
                    pm.getApplicationLabel(appInfo)?.toString()?.takeIf { it.isNotBlank() }
                }.getOrNull()

                if (pmLabel != null) {
                    labelCache[pkg] = pmLabel
                    resolved[pkg] = pmLabel
                    toPersist.add(
                        AppMetadataEntity(
                            packageName = pkg,
                            appLabel = pmLabel,
                            updatedTs = now
                        )
                    )
                } else {
                    missingFromPm.add(pkg)
                }
            }

            if (toPersist.isNotEmpty()) {
                runCatching { appMetadataDao.upsertAll(toPersist) }
            }

            if (missingFromPm.isNotEmpty()) {
                val stored = runCatching {
                    appMetadataDao.getByPackages(missingFromPm)
                }.getOrDefault(emptyList())
                val storedByPkg = stored.associateBy { it.packageName }
                for (pkg in missingFromPm) {
                    val label = storedByPkg[pkg]?.appLabel ?: pkg
                    if (label != pkg) {
                        labelCache[pkg] = label
                    }
                    resolved[pkg] = label
                }
            }

            resolved
        }
}
