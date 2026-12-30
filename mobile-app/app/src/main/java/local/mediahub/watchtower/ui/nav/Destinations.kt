package local.mediahub.watchtower.ui.nav

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * The single source of truth for navigation: the More grid, the bottom bar and
 * the command palette all read this list. `implemented` flips to true as each
 * screen lands, so an unfinished destination is visibly disabled with a reason
 * rather than silently broken.
 */
data class Destination(
    val route: String,
    val title: String,
    val group: String,
    val icon: ImageVector,
    val implemented: Boolean = false
)

object Routes {
    const val HOME = "home"
    const val TV_REMOTE = "tvRemote"
    const val OPS_INBOX = "opsInbox"
    const val AGENTS = "agents"
    const val AGENT_DETAIL = "agent/{id}"
    const val AUTOMATIONS = "automations"
    const val AUTOMATION_DETAIL = "automation/{id}"
    const val SPEND = "spend"
    const val DOWNLOADS = "downloads"
    const val TORRENT_DETAIL = "torrent/{hash}"
    const val ADD_TORRENT = "addTorrent"
    const val DRIVES = "drives"
    const val WAREHOUSE = "warehouse"
    const val HYDRATOR = "hydrator"
    const val DISCOVERY = "discovery"
    const val CACHED = "cached"
    const val TITLE_DIAG = "title"
    const val QUALITY = "quality"
    const val SYSTEM = "system"
    const val SERVICES = "services"
    const val SERVICE_DETAIL = "service/{kind}/{name}"
    const val LOGS = "logs"
    const val STORAGE = "storage"
    const val NETWORK = "network"
    const val BACKUPS = "backups"
    const val USERS = "users"
    const val USER_DETAIL = "user/{id}"
    const val INVITES = "invites"
    const val AUDIT = "audit"
    const val SETTINGS = "settings"
    const val INTEGRATIONS = "integrations"
    const val ALERTS = "alerts"
    const val ALERT_RULE = "alertRule/{id}"
    const val ALERT_DETAIL = "alert/{id}"
    const val TV = "tv"
    const val BUILDS = "builds"
    const val BUILD_DETAIL = "build/{code}"
    const val ABOUT = "about"
    const val DIAGNOSTICS = "diagnostics"
    const val PAIRING = "pairing"
    const val PROFILES = "profiles"
    const val SECURITY = "security"
    const val DIGEST = "digest"
    const val INCIDENT = "incident"
    const val ONCALL = "oncall"
    const val WATCH = "watch"
    const val PALETTE = "palette"
    const val ASSISTANT = "assistant"
    const val RUNBOOKS = "runbooks"
    const val MORE = "more"

    fun agent(id: String) = "agent/$id"
    fun torrent(hash: String) = "torrent/$hash"
    fun alert(id: String) = "alert/${java.net.URLEncoder.encode(id, "UTF-8")}"
    fun automation(id: String) = "automation/$id"
    fun alertRule(id: String) = "alertRule/$id"
    fun service(kind: String, name: String) = "service/$kind/$name"
}

val AllDestinations = listOf(
    // AI observatory
    Destination(Routes.OPS_INBOX, "Ops Inbox", "AI observatory", Icons.Filled.Inbox, true),
    Destination(Routes.AGENTS, "Agents", "AI observatory", Icons.Filled.SmartToy, true),
    Destination(Routes.AUTOMATIONS, "Automations", "AI observatory", Icons.Filled.Schedule, true),
    Destination(Routes.SPEND, "Spend", "AI observatory", Icons.Filled.Payments, true),
    Destination(Routes.ALERTS, "Alerts", "AI observatory", Icons.Filled.NotificationsActive, true),
    Destination(Routes.DIGEST, "What changed", "AI observatory", Icons.Filled.History, true),
    Destination(Routes.INCIDENT, "Incident mode", "AI observatory", Icons.Filled.Warning, true),
    Destination(Routes.ONCALL, "On-call", "AI observatory", Icons.Filled.NightsStay, true),
    // Downloads & storage
    Destination(Routes.DOWNLOADS, "Downloads", "Downloads & storage", Icons.Filled.Download, true),
    Destination(Routes.DRIVES, "Drives", "Downloads & storage", Icons.Filled.Storage, true),
    Destination(Routes.STORAGE, "Storage & forecast", "Downloads & storage", Icons.Filled.PieChart, true),
    Destination(Routes.WATCH, "Watch activity", "Downloads & storage", Icons.Filled.LiveTv, true),
    // Warehouse
    Destination(Routes.WAREHOUSE, "Warehouse", "Warehouse", Icons.Filled.Warehouse, true),
    Destination(Routes.HYDRATOR, "Hydrator", "Warehouse", Icons.Filled.Water, true),
    Destination(Routes.DISCOVERY, "Discovery", "Warehouse", Icons.Filled.Explore, true),
    Destination(Routes.CACHED, "Cached streams", "Warehouse", Icons.Filled.Dns, true),
    Destination(Routes.TITLE_DIAG, "Title diagnostic", "Warehouse", Icons.Filled.Search, true),
    Destination(Routes.QUALITY, "Catalogue quality", "Warehouse", Icons.Filled.FactCheck, true),
    // System
    Destination(Routes.SYSTEM, "System", "System", Icons.Filled.Memory, true),
    Destination(Routes.SERVICES, "Services", "System", Icons.Filled.SettingsSuggest, true),
    Destination(Routes.LOGS, "Log explorer", "System", Icons.Filled.Terminal, true),
    Destination(Routes.NETWORK, "Network", "System", Icons.Filled.Lan, true),
    Destination(Routes.BACKUPS, "Backups", "System", Icons.Filled.Backup, true),
    // Admin
    Destination(Routes.USERS, "Users", "Admin", Icons.Filled.Group, true),
    Destination(Routes.INVITES, "Invites", "Admin", Icons.Filled.ConfirmationNumber, true),
    Destination(Routes.AUDIT, "Audit log", "Admin", Icons.Filled.ReceiptLong, true),
    Destination(Routes.SETTINGS, "Settings", "Admin", Icons.Filled.Tune, true),
    Destination(Routes.INTEGRATIONS, "Integrations", "Admin", Icons.Filled.Key, true),
    // TV & builds
    Destination(Routes.TV, "TV", "TV & builds", Icons.Filled.Tv, true),
    Destination(Routes.BUILDS, "Builds", "TV & builds", Icons.Filled.NewReleases, true),
    // App
    Destination(Routes.PALETTE, "Command palette", "App", Icons.Filled.Bolt, true),
    Destination(Routes.ASSISTANT, "Ops assistant", "App", Icons.Filled.Chat, true),
    Destination(Routes.RUNBOOKS, "Runbooks", "App", Icons.Filled.MenuBook, true),
    Destination(Routes.PAIRING, "Pairing", "App", Icons.Filled.QrCode, true),
    Destination(Routes.PROFILES, "Server profiles", "App", Icons.Filled.Dns, true),
    Destination(Routes.SECURITY, "Security", "App", Icons.Filled.Lock, true),
    Destination(Routes.DIAGNOSTICS, "Diagnostics", "App", Icons.Filled.BugReport, true),
    Destination(Routes.ABOUT, "About", "App", Icons.Filled.Info, true)
)

fun destinationFor(route: String): Destination? =
    AllDestinations.firstOrNull { it.route == route }
