package com.nexo.filemanager.app.runtime

import android.content.Context
import com.nexo.filemanager.app.WebServerService
import com.nexo.filemanager.app.WifiTransferService
import com.nexo.filemanager.core.plugin.BuiltInPluginIds
import com.nexo.filemanager.core.plugin.PluginRegistry
import com.nexo.filemanager.core.webserver.WebsiteProfile
import com.nexo.filemanager.orchestrator.ManagedRuntimeRecord
import com.nexo.filemanager.orchestrator.RuntimeKind
import com.nexo.filemanager.orchestrator.RuntimeRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Coordinates Nexo background services and enforces plugin lifecycle isolation,
 * preventing port conflicts and keeping independent runtimes alive across UI transitions.
 */
class NexoRuntimeManager(
    private val context: Context,
    private val pluginRegistry: PluginRegistry,
    val runtimeRegistry: RuntimeRegistry,
    scope: CoroutineScope,
) {
    val runtimes: StateFlow<Map<String, ManagedRuntimeRecord>> = runtimeRegistry.runtimes

    init {
        scope.launch {
            WebServerService.engine(context).status.collect { st ->
                when {
                    st.isRunning -> {
                        runtimeRegistry.markRunning(
                            pluginId = BuiltInPluginIds.WEB_SERVER,
                            kind = RuntimeKind.WEB_SERVER,
                            boundPorts = setOf(st.port),
                            summary = "${st.activeProfileName} · ${st.accessUrl}",
                        )
                    }
                    !st.lastError.isNullOrBlank() -> {
                        runtimeRegistry.markError(
                            pluginId = BuiltInPluginIds.WEB_SERVER,
                            kind = RuntimeKind.WEB_SERVER,
                            message = st.lastError.orEmpty(),
                        )
                    }
                    else -> {
                        runtimeRegistry.markStopped(BuiltInPluginIds.WEB_SERVER)
                    }
                }
            }
        }

        scope.launch {
            WifiTransferService.server.status.collect { st ->
                when {
                    st.isRunning -> {
                        runtimeRegistry.markRunning(
                            pluginId = BuiltInPluginIds.WIFI_TRANSFER,
                            kind = RuntimeKind.NETWORK_TRANSFER,
                            boundPorts = setOf(st.portHttp, st.portFtp),
                            summary = st.httpUrl,
                        )
                    }
                    !st.errorMessage.isNullOrBlank() -> {
                        runtimeRegistry.markError(
                            pluginId = BuiltInPluginIds.WIFI_TRANSFER,
                            kind = RuntimeKind.NETWORK_TRANSFER,
                            message = st.errorMessage.orEmpty(),
                        )
                    }
                    else -> {
                        runtimeRegistry.markStopped(BuiltInPluginIds.WIFI_TRANSFER)
                    }
                }
            }
        }
    }

    suspend fun startWebServer(profile: WebsiteProfile): Result<Unit> {
        val gate = runtimeRegistry.requestStart(
            pluginId = BuiltInPluginIds.WEB_SERVER,
            kind = RuntimeKind.WEB_SERVER,
            requestedPorts = setOf(profile.port),
            summary = "${profile.name} (:${profile.port})",
        )
        if (gate.isFailure) {
            return Result.failure(gate.exceptionOrNull() ?: IllegalStateException("Cannot start web server"))
        }
        return runCatching {
            WebServerService.startService(context, profile)
        }.onFailure { err ->
            runtimeRegistry.markError(
                pluginId = BuiltInPluginIds.WEB_SERVER,
                kind = RuntimeKind.WEB_SERVER,
                message = err.message ?: "Service launch failed",
            )
        }
    }

    suspend fun stopWebServer() {
        runtimeRegistry.markStopping(BuiltInPluginIds.WEB_SERVER)
        WebServerService.stopService(context)
        WebServerService.engine(context).stop()
        runtimeRegistry.markStopped(BuiltInPluginIds.WEB_SERVER)
    }

    suspend fun startWifiTransfer(
        rootDir: String,
        httpPort: Int = 8088,
        ftpPort: Int = 2121,
        pinCode: String = "",
    ): Result<Unit> {
        val gate = runtimeRegistry.requestStart(
            pluginId = BuiltInPluginIds.WIFI_TRANSFER,
            kind = RuntimeKind.NETWORK_TRANSFER,
            requestedPorts = setOf(httpPort, ftpPort),
            summary = rootDir,
        )
        if (gate.isFailure) {
            return Result.failure(gate.exceptionOrNull() ?: IllegalStateException("Cannot start Wi-Fi transfer"))
        }
        return runCatching {
            WifiTransferService.startService(
                context = context,
                rootDir = rootDir,
                httpPort = httpPort,
                ftpPort = ftpPort,
                pinCode = pinCode,
            )
        }.onFailure { err ->
            runtimeRegistry.markError(
                pluginId = BuiltInPluginIds.WIFI_TRANSFER,
                kind = RuntimeKind.NETWORK_TRANSFER,
                message = err.message ?: "Service launch failed",
            )
        }
    }

    suspend fun stopWifiTransfer() {
        runtimeRegistry.markStopping(BuiltInPluginIds.WIFI_TRANSFER)
        WifiTransferService.stopService(context)
        runtimeRegistry.markStopped(BuiltInPluginIds.WIFI_TRANSFER)
    }

    suspend fun stopPluginRuntime(pluginId: String) {
        when (pluginId) {
            BuiltInPluginIds.WEB_SERVER -> stopWebServer()
            BuiltInPluginIds.WIFI_TRANSFER -> stopWifiTransfer()
        }
    }
}
