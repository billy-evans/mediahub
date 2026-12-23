package local.mediahub.watchtower.data

import kotlinx.serialization.Serializable

@Serializable data class LoginRequest(val username: String, val password: String)

@Serializable
data class MeUser(
    val id: Int = 0,
    val username: String = "",
    val isAdmin: Boolean = false,
    val isMasterAdmin: Boolean = false,
    val maxStreams: Int = 0,
    val canDeletePermanent: Boolean = false
)

@Serializable data class AuthResponse(val user: MeUser? = null)
