// Copyright 2026 Citra Emulator Project / Azahar Emulator Project
// Licensed under GPLv2 or any later version
// Refer to the misc/licenses/gplv2.txt file included.

// Copyright 2024 Mandarine Project
// Licensed under GPLv2 or any later version
// Refer to the misc/licenses/gplv2.txt file included.

package org.citra.citra_emu.utils

import android.app.Activity
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.preference.PreferenceManager
import java.net.Inet4Address
import org.citra.citra_emu.CitraApplication
import org.citra.citra_emu.NativeLibrary
import org.citra.citra_emu.R
import org.citra.citra_emu.dialogs.ChatMessage

object NetPlayManager {
    external fun netPlayCreateRoom(
        ipAddress: String,
        port: Int,
        username: String,
        preferedGameName: String,
        preferredGameId: Long,
        password: String,
        roomName: String,
        maxPlayers: Int
    ): Int

    external fun netPlayJoinRoom(
        ipAddress: String,
        port: Int,
        username: String,
        password: String
    ): Int

    external fun netPlayRoomInfo(): Array<String>
    external fun netPlayIsJoined(): Boolean
    external fun netPlayIsHostedRoom(): Boolean
    external fun netPlaySendMessage(msg: String)
    external fun netPlayKickUser(username: String)
    external fun netPlayLeaveRoom()
    external fun netPlayIsModerator(): Boolean
    external fun netPlayGetBanList(): Array<String>
    external fun netPlayBanUser(username: String)
    external fun netPlayUnbanUser(username: String)
    external fun netPlayGetPublicRooms(): Array<String>

    data class RoomInfo(
        val name: String,
        val hasPassword: Boolean,
        val maxPlayers: Int,
        val ip: String,
        val port: Int,
        val description: String,
        val owner: String,
        val preferredGameId: Long,
        val preferredGameName: String,
        val members: MutableList<RoomMember> = mutableListOf()
    )

    data class RoomMember(
        val username: String,
        val nickname: String,
        val gameId: Long,
        val gameName: String
    )

    private var messageListener: ((Int, String) -> Unit)? = null
    private var adapterRefreshListener: ((Int, String) -> Unit)? = null

    const val FIELD_SEPARATOR = '\u001F'

    private val usernameRegex = Regex("^[a-zA-Z0-9._\\- ]{4,20}$")

    fun setOnMessageReceivedListener(listener: (Int, String) -> Unit) {
        messageListener = listener
    }

    fun getPublicRooms(): List<RoomInfo> {
        val roomData = netPlayGetPublicRooms()
        val rooms = mutableListOf<RoomInfo>()

        // Each room is followed by its members
        for (data in roomData) {
            val parts = data.split(FIELD_SEPARATOR)

            if (parts[0] == "MEMBER" && parts.size >= 5) {
                val member = RoomMember(
                    username = parts[1],
                    nickname = parts[2],
                    gameId = parts[3].toLongOrNull() ?: 0L,
                    gameName = parts[4]
                )
                rooms.lastOrNull()?.members?.add(member)
            } else if (parts[0] == "ROOM" && parts.size >= 10) {
                val roomInfo = RoomInfo(
                    name = parts[1],
                    hasPassword = parts[2] == "1",
                    maxPlayers = parts[3].toIntOrNull() ?: 0,
                    ip = parts[4],
                    port = parts[5].toIntOrNull() ?: 0,
                    description = parts[6],
                    owner = parts[7],
                    preferredGameId = parts[8].toLongOrNull() ?: 0L,
                    preferredGameName = parts[9]
                )
                rooms.add(roomInfo)
            }
        }

        // The rooms where the running game is played first, then the ones made for it, then the
        // ones to join with the most players.
        val titleId = NativeLibrary.getRunningTitleId()
        return rooms.sortedWith(
            compareByDescending<RoomInfo> { canPlayIn(it, titleId) }
                .thenByDescending { titleId != 0L && it.preferredGameId == titleId }
                .thenBy { it.hasPassword }
                .thenBy { it.members.size >= it.maxPlayers }
                .thenByDescending { it.members.size }
        )
    }

    private fun canPlayIn(room: RoomInfo, titleId: Long): Boolean =
        titleId != 0L && !room.hasPassword && room.members.size < room.maxPlayers &&
            room.members.any { it.gameId == titleId }

    private fun autoJoinKey() = "NetPlayAutoJoin_%016X".format(NativeLibrary.getRunningTitleId())

    /**
     * Whether a search of the running game may join a public room by itself. A room shows the name
     * and the address of the player to the others, so it takes a first room chosen by hand.
     */
    var autoJoin: Boolean
        get() = PreferenceManager.getDefaultSharedPreferences(CitraApplication.appContext)
            .getBoolean(autoJoinKey(), false)
        set(value) = PreferenceManager.getDefaultSharedPreferences(CitraApplication.appContext)
            .edit().putBoolean(autoJoinKey(), value).apply()

    /**
     * Joins the room with the most players of the running game. The callback gets the room, or null
     * when nobody plays it or when the room did not let us in.
     */
    fun joinPlayedRoomAsync(callback: (RoomInfo?) -> Unit) {
        Thread {
            val titleId = NativeLibrary.getRunningTitleId()
            val room = getPublicRooms().firstOrNull()?.takeIf {
                canPlayIn(it, titleId) &&
                    netPlayJoinRoom(it.ip, it.port, getUsername(), "") == 0
            }
            Handler(Looper.getMainLooper()).post { callback(room) }
        }.start()
    }

    fun refreshRoomListAsync(callback: (List<RoomInfo>) -> Unit) {
        Thread {
            val rooms = getPublicRooms()

            Handler(Looper.getMainLooper()).post {
                callback(rooms)
            }
        }.start()
    }

    fun setOnAdapterRefreshListener(listener: (Int, String) -> Unit) {
        adapterRefreshListener = listener
    }

    fun getUsername(): String {
        SystemSaveGame.load()
        return SystemSaveGame.getUsername()
    }

    fun isUsernameValid(): Boolean = getUsername().matches(usernameRegex)

    fun getRoomAddress(activity: Activity): String {
        val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
        val address = getIpAddressByWifi(activity)
        return prefs.getString("NetPlayRoomAddress", address) ?: address
    }

    fun setRoomAddress(activity: Activity, address: String) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
        prefs.edit().putString("NetPlayRoomAddress", address).apply()
    }

    fun getRoomPort(activity: Activity): String {
        val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
        return prefs.getString("NetPlayRoomPort", "24872") ?: "24872"
    }

    fun setRoomPort(activity: Activity, port: String) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
        prefs.edit().putString("NetPlayRoomPort", port).apply()
    }

    private val chatMessages = mutableListOf<ChatMessage>()
    private var isChatOpen = false

    fun addChatMessage(message: ChatMessage) {
        chatMessages.add(message)
    }

    fun getChatMessages(): List<ChatMessage> = chatMessages

    fun clearChat() {
        chatMessages.clear()
    }

    fun setChatOpen(isOpen: Boolean) {
        isChatOpen = isOpen
    }

    fun addNetPlayMessage(type: Int, msg: String) {
        val context = CitraApplication.appContext
        val message = formatNetPlayStatus(context, type, msg)

        when (type) {
            NetPlayStatus.CHAT_MESSAGE -> {
                val parts = msg.split(":", limit = 2)
                if (parts.size == 2) {
                    val nickname = parts[0].trim()
                    val chatMessage = parts[1].trim()
                    addChatMessage(
                        ChatMessage(
                            nickname = nickname,
                            username = "",
                            message = chatMessage
                        )
                    )
                }
            }

            NetPlayStatus.MEMBER_JOIN,
            NetPlayStatus.MEMBER_LEAVE,
            NetPlayStatus.MEMBER_KICKED,
            NetPlayStatus.MEMBER_BANNED -> {
                addChatMessage(
                    ChatMessage(
                        nickname = "System",
                        username = "",
                        message = message
                    )
                )
            }
        }

        Handler(Looper.getMainLooper()).post {
            if (!isChatOpen) {
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }

        messageListener?.invoke(type, msg)
        adapterRefreshListener?.invoke(type, msg)
    }

    // The native side already tells why a room refused to let us in.
    fun showJoinError(status: Int) {
        if (status == NetPlayStatus.NETWORK_ERROR || status == NetPlayStatus.ALREADY_IN_ROOM ||
            status == NetPlayStatus.CREATE_ROOM_ERROR
        ) {
            val context = CitraApplication.appContext
            Toast.makeText(context, formatNetPlayStatus(context, status, ""), Toast.LENGTH_LONG)
                .show()
        }
    }

    private fun formatNetPlayStatus(context: Context, type: Int, msg: String): String =
        when (type) {
            NetPlayStatus.NETWORK_ERROR -> context.getString(R.string.multiplayer_network_error)

            NetPlayStatus.LOST_CONNECTION -> context.getString(R.string.multiplayer_lost_connection)

            NetPlayStatus.NAME_COLLISION -> context.getString(R.string.multiplayer_name_collision)

            NetPlayStatus.MAC_COLLISION -> context.getString(R.string.multiplayer_mac_collision)

            NetPlayStatus.CONSOLE_ID_COLLISION -> context.getString(
                R.string.multiplayer_console_id_collision
            )

            NetPlayStatus.WRONG_VERSION -> context.getString(R.string.multiplayer_wrong_version)

            NetPlayStatus.WRONG_PASSWORD -> context.getString(R.string.multiplayer_wrong_password)

            NetPlayStatus.COULD_NOT_CONNECT -> context.getString(
                R.string.multiplayer_could_not_connect
            )

            NetPlayStatus.ROOM_IS_FULL -> context.getString(R.string.multiplayer_room_is_full)

            NetPlayStatus.HOST_BANNED -> context.getString(R.string.multiplayer_host_banned)

            NetPlayStatus.PERMISSION_DENIED -> context.getString(
                R.string.multiplayer_permission_denied
            )

            NetPlayStatus.NO_SUCH_USER -> context.getString(R.string.multiplayer_no_such_user)

            NetPlayStatus.ALREADY_IN_ROOM -> context.getString(R.string.multiplayer_already_in_room)

            NetPlayStatus.CREATE_ROOM_ERROR -> context.getString(
                R.string.multiplayer_create_room_error
            )

            NetPlayStatus.HOST_KICKED -> context.getString(R.string.multiplayer_host_kicked)

            NetPlayStatus.UNKNOWN_ERROR -> context.getString(R.string.multiplayer_unknown_error)

            NetPlayStatus.ROOM_UNINITIALIZED -> context.getString(
                R.string.multiplayer_room_uninitialized
            )

            NetPlayStatus.ROOM_IDLE -> context.getString(R.string.multiplayer_room_idle)

            NetPlayStatus.ROOM_JOINING -> context.getString(R.string.multiplayer_room_joining)

            NetPlayStatus.ROOM_JOINED -> context.getString(R.string.multiplayer_room_joined)

            NetPlayStatus.ROOM_MODERATOR -> context.getString(R.string.multiplayer_room_moderator)

            NetPlayStatus.MEMBER_JOIN -> context.getString(R.string.multiplayer_member_join, msg)

            NetPlayStatus.MEMBER_LEAVE -> context.getString(R.string.multiplayer_member_leave, msg)

            NetPlayStatus.MEMBER_KICKED -> context.getString(
                R.string.multiplayer_member_kicked,
                msg
            )

            NetPlayStatus.MEMBER_BANNED -> context.getString(
                R.string.multiplayer_member_banned,
                msg
            )

            NetPlayStatus.ADDRESS_UNBANNED -> context.getString(
                R.string.multiplayer_address_unbanned
            )

            NetPlayStatus.CHAT_MESSAGE -> msg

            else -> ""
        }

    fun isConnectedToWifi(activity: Activity): Boolean {
        val connectivityManager = activity.getSystemService(ConnectivityManager::class.java)
        val network = connectivityManager.activeNetwork
        val capabilities = connectivityManager.getNetworkCapabilities(network)
        return capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }

    fun getIpAddressByWifi(activity: Activity): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // For Android 12 (API 31) and above
            val connectivityManager = activity.getSystemService(ConnectivityManager::class.java)
            val network = connectivityManager.activeNetwork
            val capabilities = connectivityManager.getNetworkCapabilities(network)

            if (capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
                val linkProperties = connectivityManager.getLinkProperties(network)
                linkProperties?.linkAddresses?.firstOrNull { it.address is Inet4Address }?.let {
                    return it.address.hostAddress ?: "192.168.0.1"
                }
            }
        } else {
            // For Android 11 (API 30) and below
            try {
                val connectivityManager = activity.getSystemService(ConnectivityManager::class.java)
                val network = connectivityManager.activeNetwork
                if (network != null) {
                    val linkProperties = connectivityManager.getLinkProperties(network)
                    linkProperties?.linkAddresses?.firstOrNull { it.address is Inet4Address }?.let {
                        return it.address.hostAddress ?: "192.168.0.1"
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        return "192.168.0.1"
    }

    fun getBanList(): List<String> {
        Log.info("Netplay Ban ${netPlayGetBanList()}.toList()")
        return netPlayGetBanList().toList()
    }

    object NetPlayStatus {
        const val NO_ERROR = 0
        const val NETWORK_ERROR = 1
        const val LOST_CONNECTION = 2
        const val NAME_COLLISION = 3
        const val MAC_COLLISION = 4
        const val CONSOLE_ID_COLLISION = 5
        const val WRONG_VERSION = 6
        const val WRONG_PASSWORD = 7
        const val COULD_NOT_CONNECT = 8
        const val ROOM_IS_FULL = 9
        const val HOST_BANNED = 10
        const val PERMISSION_DENIED = 11
        const val NO_SUCH_USER = 12
        const val ALREADY_IN_ROOM = 13
        const val CREATE_ROOM_ERROR = 14
        const val HOST_KICKED = 15
        const val UNKNOWN_ERROR = 16
        const val ROOM_UNINITIALIZED = 17
        const val ROOM_IDLE = 18
        const val ROOM_JOINING = 19
        const val ROOM_JOINED = 20
        const val ROOM_MODERATOR = 21
        const val MEMBER_JOIN = 22
        const val MEMBER_LEAVE = 23
        const val MEMBER_KICKED = 24
        const val MEMBER_BANNED = 25
        const val ADDRESS_UNBANNED = 26
        const val CHAT_MESSAGE = 27
    }
}
