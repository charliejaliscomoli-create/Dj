package com.example.music

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore

class MusicAppManager(private val context: Context) {

    companion object {
        const val PKG_YOUTUBE_MUSIC = "com.google.android.apps.youtube.music"
        const val PKG_SPOTIFY = "com.spotify.music"
        val KNOWN_BEATCHORD_PACKAGES = listOf(
            "com.beatchord.app",
            "com.beatchord.music",
            "io.beatchord.app"
        )
    }

    fun detectCompatibleApps(): List<InstalledMusicApp> {
        val pm = context.packageManager

        val mediaSearchPackages = queryPackagesForIntent(
            Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
        )
        val musicCategoryPackages = queryPackagesForIntent(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC)
        )

        val discovered = mutableListOf<InstalledMusicApp>()
        val seenPackages = mutableSetOf<String>()

        // 1. YouTube Music
        val ytInstalled = isPackageInstalled(pm, PKG_YOUTUBE_MUSIC)
        discovered += InstalledMusicApp(
            packageName = PKG_YOUTUBE_MUSIC,
            displayName = "YouTube Music",
            platform = MusicPlatform.YOUTUBE_MUSIC,
            isInstalled = ytInstalled,
            supportsMediaSearch = ytInstalled && (PKG_YOUTUBE_MUSIC in mediaSearchPackages || canResolveDeepLink("https://music.youtube.com/search?q=test", PKG_YOUTUBE_MUSIC)),
            supportsDeepLink = ytInstalled,
            notes = if (ytInstalled) {
                "Instalada • Compatible con búsqueda profunda y enlaces oficiales"
            } else {
                "No instalada en este dispositivo (búsqueda web oficial disponible como respaldo)"
            }
        )
        seenPackages += PKG_YOUTUBE_MUSIC

        // 2. BeatChord (verificar disponibilidad e integración)
        val installedBeatChordPkg = KNOWN_BEATCHORD_PACKAGES.firstOrNull { isPackageInstalled(pm, it) }
            ?: (mediaSearchPackages + musicCategoryPackages).firstOrNull { pkg ->
                getAppLabel(pm, pkg).contains("beatchord", ignoreCase = true)
            }
        val beatChordPkg = installedBeatChordPkg ?: KNOWN_BEATCHORD_PACKAGES.first()
        discovered += InstalledMusicApp(
            packageName = beatChordPkg,
            displayName = "BeatChord",
            platform = MusicPlatform.BEATCHORD,
            isInstalled = installedBeatChordPkg != null,
            supportsMediaSearch = installedBeatChordPkg != null && installedBeatChordPkg in mediaSearchPackages,
            supportsDeepLink = false,
            notes = if (installedBeatChordPkg != null) {
                val supportsSearch = installedBeatChordPkg in mediaSearchPackages
                if (supportsSearch) {
                    "Instalada ($installedBeatChordPkg) • Compatible con Media Search de Android"
                } else {
                    "Instalada ($installedBeatChordPkg) • Apertura directa disponible"
                }
            } else {
                "No detectada en este dispositivo. Si la instalas, aparecerá aquí automáticamente."
            }
        )
        seenPackages += beatChordPkg
        seenPackages.addAll(KNOWN_BEATCHORD_PACKAGES)

        // 3. Spotify
        val spotifyInstalled = isPackageInstalled(pm, PKG_SPOTIFY)
        discovered += InstalledMusicApp(
            packageName = PKG_SPOTIFY,
            displayName = "Spotify",
            platform = MusicPlatform.SPOTIFY,
            isInstalled = spotifyInstalled,
            supportsMediaSearch = spotifyInstalled && (PKG_SPOTIFY in mediaSearchPackages || canResolveDeepLink("spotify:search:test", PKG_SPOTIFY)),
            supportsDeepLink = spotifyInstalled,
            notes = if (spotifyInstalled) {
                "Instalada • Compatible con URI oficial spotify:search y Media Search"
            } else {
                "No instalada en este dispositivo"
            }
        )
        seenPackages += PKG_SPOTIFY

        // 4. Otros reproductores compatibles instalados en Android
        val otherPackages = (mediaSearchPackages + musicCategoryPackages)
            .filter { it !in seenPackages && it != context.packageName }
            .distinct()

        for (pkg in otherPackages) {
            val label = getAppLabel(pm, pkg)
            val supportsSearch = pkg in mediaSearchPackages
            discovered += InstalledMusicApp(
                packageName = pkg,
                displayName = label,
                platform = MusicPlatform.OTHER,
                isInstalled = true,
                supportsMediaSearch = supportsSearch,
                supportsDeepLink = false,
                notes = if (supportsSearch) {
                    "Reproductor Android compatible con búsqueda multimedia"
                } else {
                    "Reproductor Android compatible con apertura y controles del sistema"
                }
            )
        }

        return discovered
    }

    fun openApp(app: InstalledMusicApp): ActionReport {
        if (!app.isInstalled) {
            return ActionReport(
                status = ActionStatus.NOT_SUPPORTED,
                message = "${app.displayName} no está instalada en este dispositivo.",
                targetAppName = app.displayName
            )
        }
        val launchIntent = context.packageManager.getLaunchIntentForPackage(app.packageName)
        return if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(launchIntent) }
                .fold(
                    onSuccess = {
                        ActionReport(
                            status = ActionStatus.SENT_TO_APP,
                            message = "Se abrió ${app.displayName}.",
                            targetAppName = app.displayName
                        )
                    },
                    onFailure = { err ->
                        ActionReport(
                            status = ActionStatus.NOT_SUPPORTED,
                            message = "No se pudo abrir ${app.displayName}: ${err.localizedMessage}",
                            targetAppName = app.displayName
                        )
                    }
                )
        } else {
            ActionReport(
                status = ActionStatus.NOT_SUPPORTED,
                message = "${app.displayName} no expone un acceso directo de lanzamiento.",
                targetAppName = app.displayName
            )
        }
    }

    fun openMusicSearch(
        query: String,
        targetApp: InstalledMusicApp,
        artistHint: String = "",
        titleHint: String = "",
        playlistHint: String = ""
    ): ActionReport {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) {
            return ActionReport(
                status = ActionStatus.NOT_SUPPORTED,
                message = "La consulta de búsqueda está vacía.",
                targetAppName = targetApp.displayName
            )
        }

        // Strategy 1: Official platform deep link / media search when app is installed
        if (targetApp.isInstalled) {
            when (targetApp.platform) {
                MusicPlatform.YOUTUBE_MUSIC -> {
                    val hasSpecificMedia = artistHint.isNotBlank() || titleHint.isNotBlank()
                    if (hasSpecificMedia &&
                        tryStartMediaPlayFromSearch(targetApp.packageName, cleanQuery, artistHint, titleHint, playlistHint)
                    ) {
                        return ActionReport(
                            status = ActionStatus.OPENED_AS_SEARCH,
                            message = "Búsqueda \"$cleanQuery\" enviada a YouTube Music.",
                            targetAppName = targetApp.displayName,
                            queryUsed = cleanQuery
                        )
                    }
                    val ytUri = Uri.parse("https://music.youtube.com/search?q=${Uri.encode(cleanQuery)}")
                    if (tryStartViewIntent(ytUri, targetApp.packageName)) {
                        return ActionReport(
                            status = ActionStatus.OPENED_AS_SEARCH,
                            message = "Abriendo búsqueda \"$cleanQuery\" en YouTube Music.",
                            targetAppName = targetApp.displayName,
                            queryUsed = cleanQuery
                        )
                    }
                    if (!hasSpecificMedia &&
                        tryStartMediaPlayFromSearch(targetApp.packageName, cleanQuery, artistHint, titleHint, playlistHint)
                    ) {
                        return ActionReport(
                            status = ActionStatus.OPENED_AS_SEARCH,
                            message = "Búsqueda \"$cleanQuery\" enviada a YouTube Music.",
                            targetAppName = targetApp.displayName,
                            queryUsed = cleanQuery
                        )
                    }
                }

                MusicPlatform.SPOTIFY -> {
                    val spotifyUri = Uri.parse("spotify:search:${Uri.encode(cleanQuery)}")
                    if (tryStartViewIntent(spotifyUri, targetApp.packageName)) {
                        return ActionReport(
                            status = ActionStatus.OPENED_AS_SEARCH,
                            message = "Abriendo búsqueda \"$cleanQuery\" en Spotify.",
                            targetAppName = targetApp.displayName,
                            queryUsed = cleanQuery
                        )
                    }
                    if (tryStartMediaPlayFromSearch(targetApp.packageName, cleanQuery, artistHint, titleHint, playlistHint)) {
                        return ActionReport(
                            status = ActionStatus.OPENED_AS_SEARCH,
                            message = "Búsqueda \"$cleanQuery\" enviada a Spotify.",
                            targetAppName = targetApp.displayName,
                            queryUsed = cleanQuery
                        )
                    }
                    val spotifyWebUri = Uri.parse("https://open.spotify.com/search/${Uri.encode(cleanQuery)}")
                    if (tryStartViewIntent(spotifyWebUri, targetApp.packageName)) {
                        return ActionReport(
                            status = ActionStatus.OPENED_AS_SEARCH,
                            message = "Abriendo búsqueda \"$cleanQuery\" en Spotify.",
                            targetAppName = targetApp.displayName,
                            queryUsed = cleanQuery
                        )
                    }
                }

                MusicPlatform.BEATCHORD, MusicPlatform.OTHER -> {
                    if (tryStartMediaPlayFromSearch(targetApp.packageName, cleanQuery, artistHint, titleHint, playlistHint)) {
                        return ActionReport(
                            status = ActionStatus.OPENED_AS_SEARCH,
                            message = "Búsqueda \"$cleanQuery\" enviada a ${targetApp.displayName}.",
                            targetAppName = targetApp.displayName,
                            queryUsed = cleanQuery
                        )
                    }
                    // Fallback: open app directly if it doesn't handle search intents
                    val launchReport = openApp(targetApp)
                    if (launchReport.status == ActionStatus.SENT_TO_APP) {
                        return ActionReport(
                            status = ActionStatus.SENT_TO_APP,
                            message = "${targetApp.displayName} no admite búsqueda por intent; se abrió la aplicación.",
                            targetAppName = targetApp.displayName,
                            queryUsed = cleanQuery
                        )
                    }
                }
            }
        }

        // Strategy 2: If YouTube Music is selected but not installed, open official web search
        if (targetApp.platform == MusicPlatform.YOUTUBE_MUSIC) {
            val ytWebUri = Uri.parse("https://music.youtube.com/search?q=${Uri.encode(cleanQuery)}")
            if (tryStartViewIntent(ytWebUri, null)) {
                return ActionReport(
                    status = ActionStatus.OPENED_AS_SEARCH,
                    message = "YouTube Music app no detectada; abriendo búsqueda oficial en navegador.",
                    targetAppName = "YouTube Music Web",
                    queryUsed = cleanQuery
                )
            }
        }

        // Strategy 3: If Spotify is selected but not installed, open web search fallback
        if (targetApp.platform == MusicPlatform.SPOTIFY) {
            val spWebUri = Uri.parse("https://open.spotify.com/search/${Uri.encode(cleanQuery)}")
            if (tryStartViewIntent(spWebUri, null)) {
                return ActionReport(
                    status = ActionStatus.OPENED_AS_SEARCH,
                    message = "Spotify app no detectada; abriendo búsqueda web oficial.",
                    targetAppName = "Spotify Web",
                    queryUsed = cleanQuery
                )
            }
        }

        // Strategy 4: Try system-wide MEDIA_PLAY_FROM_SEARCH chooser if any player supports it
        if (tryStartMediaPlayFromSearch(null, cleanQuery, artistHint, titleHint, playlistHint)) {
            return ActionReport(
                status = ActionStatus.OPENED_AS_SEARCH,
                message = "Búsqueda \"$cleanQuery\" enviada a un reproductor compatible del sistema.",
                targetAppName = "Reproductor Android",
                queryUsed = cleanQuery
            )
        }

        return ActionReport(
            status = ActionStatus.NOT_SUPPORTED,
            message = "${targetApp.displayName} no está disponible o no admite esta búsqueda directa.",
            targetAppName = targetApp.displayName,
            queryUsed = cleanQuery
        )
    }

    fun buildBestSearchIntent(
        query: String,
        targetApp: InstalledMusicApp,
        artistHint: String = "",
        titleHint: String = "",
        playlistHint: String = ""
    ): Intent? {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return null
        val pm = context.packageManager

        if (targetApp.isInstalled) {
            when (targetApp.platform) {
                MusicPlatform.YOUTUBE_MUSIC -> {
                    val ytIntent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://music.youtube.com/search?q=${Uri.encode(cleanQuery)}")
                    ).setPackage(targetApp.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (ytIntent.resolveActivity(pm) != null) return ytIntent
                }
                MusicPlatform.SPOTIFY -> {
                    val spIntent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("spotify:search:${Uri.encode(cleanQuery)}")
                    ).setPackage(targetApp.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (spIntent.resolveActivity(pm) != null) return spIntent
                }
                else -> Unit
            }
            val mediaIntent = createMediaPlaySearchIntent(
                packageName = targetApp.packageName,
                query = cleanQuery,
                artistHint = artistHint,
                titleHint = titleHint,
                playlistHint = playlistHint
            )
            if (mediaIntent.resolveActivity(pm) != null) return mediaIntent
            pm.getLaunchIntentForPackage(targetApp.packageName)?.let {
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return it
            }
        }

        val webFallback = when (targetApp.platform) {
            MusicPlatform.SPOTIFY -> Uri.parse("https://open.spotify.com/search/${Uri.encode(cleanQuery)}")
            else -> Uri.parse("https://music.youtube.com/search?q=${Uri.encode(cleanQuery)}")
        }
        val webIntent = Intent(Intent.ACTION_VIEW, webFallback).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (webIntent.resolveActivity(pm) != null) webIntent else null
    }

    private fun createMediaPlaySearchIntent(
        packageName: String?,
        query: String,
        artistHint: String,
        titleHint: String,
        playlistHint: String = ""
    ): Intent {
        return Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            putExtra(SearchManager.QUERY, query)
            if (artistHint.isNotBlank()) {
                putExtra(MediaStore.EXTRA_MEDIA_ARTIST, artistHint)
            }
            if (titleHint.isNotBlank()) {
                putExtra(MediaStore.EXTRA_MEDIA_TITLE, titleHint)
            }
            if (playlistHint.isNotBlank()) {
                putExtra(MediaStore.EXTRA_MEDIA_PLAYLIST, playlistHint)
            }
            when {
                titleHint.isNotBlank() ->
                    putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE)
                artistHint.isNotBlank() ->
                    putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE)
                playlistHint.isNotBlank() ->
                    putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Playlists.ENTRY_CONTENT_TYPE)
                else ->
                    putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE)
            }
            if (!packageName.isNullOrBlank()) {
                setPackage(packageName)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun tryStartMediaPlayFromSearch(
        packageName: String?,
        query: String,
        artistHint: String,
        titleHint: String,
        playlistHint: String = ""
    ): Boolean {
        val intent = createMediaPlaySearchIntent(packageName, query, artistHint, titleHint, playlistHint)
        intent.resolveActivity(context.packageManager) ?: return false
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun tryStartViewIntent(uri: Uri, packageName: String?): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            if (!packageName.isNullOrBlank()) {
                setPackage(packageName)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        intent.resolveActivity(context.packageManager) ?: return false
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun canResolveDeepLink(uriString: String, packageName: String): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriString)).setPackage(packageName)
        return intent.resolveActivity(context.packageManager) != null
    }

    private fun queryPackagesForIntent(intent: Intent): Set<String> {
        val pm = context.packageManager
        val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        return list.mapNotNull { it.activityInfo?.packageName }.toSet()
    }

    private fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }

    private fun getAppLabel(pm: PackageManager, packageName: String): String {
        return runCatching {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            pm.getApplicationLabel(appInfo).toString()
        }.getOrDefault(packageName)
    }
}
