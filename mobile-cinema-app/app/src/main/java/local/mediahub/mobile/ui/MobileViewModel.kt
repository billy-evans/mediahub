package local.mediahub.mobile.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import local.mediahub.mobile.core.ApiClient
import local.mediahub.mobile.core.DemoCatalog
import local.mediahub.mobile.core.MediaItemDto
import local.mediahub.mobile.core.PlatformUpdater
import local.mediahub.mobile.core.ProfileDto
import local.mediahub.mobile.core.RowDto
import local.mediahub.mobile.core.ServerProbeResult
import local.mediahub.mobile.core.ServerRouter
import local.mediahub.mobile.core.SettingsStore
import local.mediahub.mobile.core.UpdateChannelInfo
import local.mediahub.mobile.core.UserDto

data class PlayerLaunch(
    val mediaType: String,
    val tmdbId: Int,
    val title: String,
    val infoHash: String,
    val isLocal: Boolean,
    val season: Int = 0,
    val episode: Int = 0,
    val posterPath: String? = null,
    val directUrl: String = ""
)

sealed class MobileScreen {
    object Boot : MobileScreen()
    object SetupAuth : MobileScreen()
    object MainTabs : MobileScreen()
    data class Detail(val item: MediaItemDto) : MobileScreen()
    data class Player(val launch: PlayerLaunch) : MobileScreen()
}

class MobileViewModel(app: Application) : AndroidViewModel(app) {

    val settings = SettingsStore(app.applicationContext)
    val api = ApiClient(settings, viewModelScope)

    var screen by mutableStateOf<MobileScreen>(MobileScreen.Boot)
        private set
    private val backStack = ArrayDeque<MobileScreen>()

    var primaryUrl by mutableStateOf("")
    var fallbackUrl by mutableStateOf("")
    var activeRouteLabel by mutableStateOf("")
    var demoMode by mutableStateOf(false)
    var currentUser by mutableStateOf<UserDto?>(null)
    var profiles by mutableStateOf<List<ProfileDto>>(emptyList())
    var activeProfileId by mutableStateOf<Int?>(null)

    var homeRows by mutableStateOf<List<RowDto>>(emptyList())
    var homeLoading by mutableStateOf(false)
    var homeError by mutableStateOf<String?>(null)

    var watchlist by mutableStateOf<List<MediaItemDto>>(emptyList())
    var watchlistLoading by mutableStateOf(false)

    var statusMessage by mutableStateOf<String?>(null)
    var authBusy by mutableStateOf(false)
    var authError by mutableStateOf<String?>(null)

    var qualityPref by mutableStateOf("orig")
    var speedPref by mutableStateOf(1.0f)

    var testingServers by mutableStateOf(false)
    var primaryProbe by mutableStateOf<ServerProbeResult?>(null)
    var fallbackProbe by mutableStateOf<ServerProbeResult?>(null)

    var availableUpdate by mutableStateOf<UpdateChannelInfo?>(null)
    var updateStatus by mutableStateOf<String?>(null)
    var updateBusy by mutableStateOf(false)

    init {
        boot()
    }

    fun boot() {
        viewModelScope.launch {
            qualityPref = settings.qualityPrefOnce()
            speedPref = settings.speedPrefOnce()
            val resolved = api.initialise()
            primaryUrl = api.primaryUrl
            fallbackUrl = api.fallbackUrl
            activeRouteLabel = resolved?.let { r ->
                if (r.rttMs != null) "${r.routeName} · ${r.rttMs}ms" else r.routeName
            }.orEmpty()

            if (!api.isConfigured()) {
                screen = MobileScreen.SetupAuth
                return@launch
            }
            val me = runCatching { api.me() }.getOrNull()
            if (me?.authenticated == true && me.user != null) {
                currentUser = me.user
                screen = MobileScreen.MainTabs
                loadProfiles()
                refreshHome()
                refreshWatchlist()
                checkUpdatesQuietly()
            } else {
                screen = MobileScreen.SetupAuth
            }
        }
    }

    fun signIn(primary: String, fallback: String, username: String, password: String) {
        if (authBusy) return
        viewModelScope.launch {
            authBusy = true
            authError = null
            try {
                val resolved = api.configureServers(primary, fallback)
                primaryUrl = api.primaryUrl
                fallbackUrl = api.fallbackUrl
                if (resolved == null || !api.isConfigured()) {
                    authError = "Enter a valid MediaHub server URL."
                    return@launch
                }
                activeRouteLabel = if (resolved.rttMs != null) {
                    "${resolved.routeName} · ${resolved.rttMs}ms"
                } else resolved.routeName

                val me = api.login(username, password)
                if (me.authenticated && me.user != null) {
                    demoMode = false
                    currentUser = me.user
                    backStack.clear()
                    screen = MobileScreen.MainTabs
                    loadProfiles()
                    refreshHome()
                    refreshWatchlist()
                    checkUpdatesQuietly()
                } else {
                    authError = "Invalid credentials."
                }
            } catch (e: Exception) {
                authError = e.message ?: "Sign-in failed."
            } finally {
                authBusy = false
            }
        }
    }

    fun enterDemoMode() {
        demoMode = true
        authError = null
        activeRouteLabel = "Demo Mode"
        currentUser = UserDto(id = 0, username = "Demo Reviewer", isAdmin = false)
        homeRows = DemoCatalog.demoRows()
        watchlist = listOf(DemoCatalog.entries.first().item)
        homeLoading = false
        homeError = null
        backStack.clear()
        screen = MobileScreen.MainTabs
    }

    fun exitDemoMode() {
        demoMode = false
        currentUser = null
        homeRows = emptyList()
        watchlist = emptyList()
        activeRouteLabel = ""
        backStack.clear()
        screen = MobileScreen.SetupAuth
    }

    fun toggleDemoWatchlist(item: MediaItemDto): Boolean {
        val exists = watchlist.any { it.resolvedId == item.resolvedId }
        watchlist = if (exists) {
            watchlist.filterNot { it.resolvedId == item.resolvedId }
        } else {
            listOf(item) + watchlist
        }
        return !exists
    }

    fun signOut() {
        if (demoMode) {
            exitDemoMode()
            return
        }
        viewModelScope.launch {
            api.logout()
            currentUser = null
            homeRows = emptyList()
            watchlist = emptyList()
            backStack.clear()
            screen = MobileScreen.SetupAuth
        }
    }

    fun saveServers(primary: String, fallback: String) {
        viewModelScope.launch {
            val resolved = api.configureServers(primary, fallback)
            primaryUrl = api.primaryUrl
            fallbackUrl = api.fallbackUrl
            activeRouteLabel = resolved?.let {
                if (it.rttMs != null) "${it.routeName} · ${it.rttMs}ms" else it.routeName
            }.orEmpty()
            statusMessage = "Server routes saved ($activeRouteLabel)"
        }
    }

    fun testServers(primary: String, fallback: String) {
        if (testingServers) return
        testingServers = true
        viewModelScope.launch {
            val p = async { ServerRouter.probeServer(primary) }
            val f = async { ServerRouter.probeServer(fallback) }
            primaryProbe = p.await()
            fallbackProbe = f.await()
            testingServers = false
        }
    }

    fun loadProfiles() {
        viewModelScope.launch {
            runCatching { api.profiles() }.onSuccess { resp ->
                profiles = resp.profiles
                activeProfileId = resp.activeProfileId
            }
        }
    }

    fun switchProfile(profileId: Int) {
        viewModelScope.launch {
            runCatching { api.switchProfile(profileId) }.onSuccess {
                activeProfileId = profileId
                refreshHome()
                refreshWatchlist()
            }
        }
    }

    fun refreshHome() {
        if (demoMode) {
            homeRows = DemoCatalog.demoRows()
            homeLoading = false
            homeError = null
            return
        }
        viewModelScope.launch {
            homeLoading = true
            homeError = null
            runCatching { api.discoveryRows(25) }
                .onSuccess { homeRows = it.filter { r -> r.items.isNotEmpty() } }
                .onFailure { homeError = it.message ?: "Could not load Home" }
            homeLoading = false
        }
    }

    fun refreshWatchlist() {
        if (demoMode) {
            watchlistLoading = false
            return
        }
        viewModelScope.launch {
            watchlistLoading = true
            runCatching { api.watchlist() }
                .onSuccess { list ->
                    watchlist = list.sortedByDescending { it.addedAt }.map { it.toMediaItem() }
                }
            watchlistLoading = false
        }
    }

    fun updateQuality(quality: String) {
        val clean = SettingsStore.normaliseQuality(quality)
        qualityPref = clean
        viewModelScope.launch { settings.setQualityPref(clean) }
    }

    fun updateSpeed(speed: Float) {
        val clean = SettingsStore.normaliseSpeed(speed)
        speedPref = clean
        viewModelScope.launch { settings.setSpeedPref(clean) }
    }

    fun openDetail(item: MediaItemDto) {
        backStack.addLast(screen)
        screen = MobileScreen.Detail(item)
    }

    fun openPlayer(launch: PlayerLaunch) {
        backStack.addLast(screen)
        screen = MobileScreen.Player(launch)
    }

    fun navigateBack(): Boolean {
        if (backStack.isEmpty()) return false
        screen = backStack.removeLast()
        return true
    }

    fun checkUpdatesQuietly() {
        if (demoMode || !PlatformUpdater.isSelfUpdateSupported) return
        viewModelScope.launch {
            availableUpdate = PlatformUpdater.checkForUpdate(api)
        }
    }

    fun checkAndInstallUpdate() {
        if (demoMode || !PlatformUpdater.isSelfUpdateSupported || updateBusy) return
        viewModelScope.launch {
            updateBusy = true
            updateStatus = "Checking for updates…"
            try {
                val found = PlatformUpdater.checkForUpdate(api)
                availableUpdate = found
                if (found == null) {
                    updateStatus = "You are on the latest version."
                } else {
                    updateStatus = "Downloading v${found.versionName}…"
                    PlatformUpdater.downloadAndInstall(getApplication(), api, found)
                    updateStatus = "Launching installer…"
                }
            } catch (e: Exception) {
                updateStatus = "Update failed: ${e.message}"
            } finally {
                updateBusy = false
            }
        }
    }
}
