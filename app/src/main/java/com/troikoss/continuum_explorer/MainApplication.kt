package com.troikoss.continuum_explorer

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.SvgDecoder
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import com.troikoss.continuum_explorer.managers.SettingsManager
import com.troikoss.continuum_explorer.providers.StorageProviders
import com.troikoss.continuum_explorer.providers.UniversalFileFetcher
import com.troikoss.continuum_explorer.server.ServerManager
import com.troikoss.continuum_explorer.server.SyncPlayManager
import com.troikoss.continuum_explorer.server.omnios.OmniOSAdminConfigStore
import com.troikoss.continuum_explorer.server.omnios.OmniOSAudioRoutingManager
import com.troikoss.continuum_explorer.server.omnios.OmniOSDisplayProjectionManager
import com.troikoss.continuum_explorer.server.omnios.OmniOSHostServer
import com.troikoss.continuum_explorer.server.omnios.OmniOSPairingManager
import com.troikoss.continuum_explorer.server.omnios.OmniOSStateEngine
import com.troikoss.continuum_explorer.ui.theme.preloadAppFonts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class MainApplication : Application(), ImageLoaderFactory {

    private val appWarmupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // Lightweight fast preferences read on startup
        SettingsManager.init(this)
        ServerManager.registerCastingBridge(OmniOSHostServer)
        SyncPlayManager.onRoomStateChangedListener = { roomState ->
            OmniOSStateEngine.syncWithSyncPlayState(roomState)
        }

        // Offload non-critical subsystem warmup off the main thread for instant cold start
        appWarmupScope.launch {
            OmniOSAdminConfigStore.init(this@MainApplication)
            OmniOSPairingManager.init()
            preloadAppFonts(this@MainApplication)
            StorageProviders.init(this@MainApplication)
        }
        appWarmupScope.launch(Dispatchers.Main) {
            OmniOSDisplayProjectionManager.init(this@MainApplication)
            OmniOSAudioRoutingManager.init(this@MainApplication)
        }
    }

    override fun newImageLoader(): ImageLoader {
        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = activityManager?.isLowRamDevice == true
        val configuredMb = SettingsManager.thumbnailRamCacheMb.value.coerceIn(24, 128)
        val maxRamBytes = configuredMb.toLong() * 1024L * 1024L

        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizeBytes(maxRamBytes.toInt())
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "coil_media_thumbs"))
                    .maxSizeBytes(80L * 1024L * 1024L) // 80 MB persistent thumbnail cache
                    .build()
            }
            .components {
                add(UniversalFileFetcher.Factory())
                add(VideoFrameDecoder.Factory())
                add(SvgDecoder.Factory())
                if (Build.VERSION.SDK_INT >= 28) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .bitmapConfig(if (isLowRam) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .allowHardware(true)
            .crossfade(false)
            .respectCacheHeaders(false)
            .build()
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
        ) {
            runCatching {
                Coil.imageLoader(this).memoryCache?.clear()
            }
        }
    }
}
