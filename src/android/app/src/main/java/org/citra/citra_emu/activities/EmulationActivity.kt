// Copyright 2023-2026 Citra Emulator Project / Azahar Emulator Project
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

package org.citra.citra_emu.activities

import android.Manifest.permission
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Window
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.navigation.NavOptions
import androidx.navigation.fragment.NavHostFragment
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.citra.citra_emu.NativeLibrary
import org.citra.citra_emu.R
import org.citra.citra_emu.camera.StillImageCameraHelper.onFilePickerResult
import org.citra.citra_emu.contracts.OpenFileResultContract
import org.citra.citra_emu.databinding.ActivityEmulationBinding
import org.citra.citra_emu.dialogs.LobbyBrowser
import org.citra.citra_emu.dialogs.NetPlayDialog
import org.citra.citra_emu.display.ScreenAdjustmentUtil
import org.citra.citra_emu.display.SecondaryDisplay
import org.citra.citra_emu.features.input.GamepadEventHandler
import org.citra.citra_emu.features.input.GamepadHelper
import org.citra.citra_emu.features.input.InputMappingManager
import org.citra.citra_emu.features.settings.model.BooleanSetting
import org.citra.citra_emu.features.settings.model.CitraSettings
import org.citra.citra_emu.features.settings.model.IntSetting
import org.citra.citra_emu.features.settings.model.view.InputBindingSetting
import org.citra.citra_emu.features.settings.utils.SettingsFile
import org.citra.citra_emu.fragments.EmulationFragment
import org.citra.citra_emu.fragments.MessageDialogFragment
import org.citra.citra_emu.model.Game
import org.citra.citra_emu.ui.main.MainActivity
import org.citra.citra_emu.utils.BuildUtil
import org.citra.citra_emu.utils.CitraDirectoryUtils
import org.citra.citra_emu.utils.DirectoryInitialization
import org.citra.citra_emu.utils.EmulationLifecycleUtil
import org.citra.citra_emu.utils.EmulationMenuSettings
import org.citra.citra_emu.utils.FileBrowserHelper
import org.citra.citra_emu.utils.GameHelper
import org.citra.citra_emu.utils.Log
import org.citra.citra_emu.utils.NetPlayManager
import org.citra.citra_emu.utils.PermissionsHandler
import org.citra.citra_emu.utils.RefreshRateUtil
import org.citra.citra_emu.utils.ThemeUtil
import org.citra.citra_emu.viewmodel.EmulationViewModel

class EmulationActivity : AppCompatActivity() {
    var isActivityRecreated = false
    val emulationViewModel: EmulationViewModel by viewModels()
    private lateinit var binding: ActivityEmulationBinding
    private lateinit var screenAdjustmentUtil: ScreenAdjustmentUtil
    private lateinit var gamepadEventHandler: GamepadEventHandler
    lateinit var secondaryDisplayManager: SecondaryDisplay

    private val onShutdown = Runnable {
        if (intent.getBooleanExtra("launchedFromShortcut", false)) {
            finishAffinity()
        } else {
            this.finish()
        }
    }

    private val emulationFragment: EmulationFragment
        get() {
            val navHostFragment =
                supportFragmentManager.findFragmentById(R.id.fragment_container) as NavHostFragment
            return navHostFragment.getChildFragmentManager().fragments.last() as EmulationFragment
        }

    private var isRotationBlocked: Boolean = true
    private var isEmulationRunning: Boolean = false
    private var isEmulationReady: Boolean = false
    private val exitComboHeld = mutableMapOf<Int, Int>()
    private var exitingToFrontend = false

    private fun ensureUserDirectoryReady(): Boolean {
        if (DirectoryInitialization.areCitraDirectoriesReady()) return true
        CitraDirectoryUtils.attemptAutomaticUpdateDirectory() // Lime3DS -> Azahar
        if (CitraDirectoryUtils.needToUpdateManually()) return false
        if (!PermissionsHandler.hasWriteAccess(applicationContext)) return false
        return DirectoryInitialization.start() ==
            DirectoryInitialization.DirectoryInitializationState.CITRA_DIRECTORIES_INITIALIZED
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        requestWindowFeature(Window.FEATURE_NO_TITLE)

        RefreshRateUtil.enforceRefreshRate(this, sixtyHz = true)

        ThemeUtil.setTheme(this)

        if (!ensureUserDirectoryReady()) {
            super.onCreate(null) // null: don't restore fragments into an activity we're killing
            secondaryDisplayManager = SecondaryDisplay(this)
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            finish()
            return
        }

        screenAdjustmentUtil = ScreenAdjustmentUtil(this, windowManager)

        // Block orientation until emulation is ready to prevent unneccesary
        // surface recreation until the renderer is ready.
        isRotationBlocked = true
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED

        super.onCreate(savedInstanceState)

        isActivityRecreated = savedInstanceState != null
        if (!isActivityRecreated) processGame = null

        processGame = processGame ?: GameHelper.getGameFromIntent(this, intent)
        val game = processGame

        loadGameSettings(game)
        InputBindingSetting.applyOdin3DefaultsIfUnmapped()

        secondaryDisplayManager = SecondaryDisplay(this)
        secondaryDisplayManager.updateDisplay()

        NativeLibrary.initMultiplayer()

        binding = ActivityEmulationBinding.inflate(layoutInflater)
        gamepadEventHandler = GamepadEventHandler(screenAdjustmentUtil, this)
        setContentView(binding.root)

        val navHostFragment =
            supportFragmentManager.findFragmentById(R.id.fragment_container) as NavHostFragment
        val navController = navHostFragment.navController
        navController.setGraph(R.navigation.emulation_navigation, intent.extras)

        // Set these options now so that the SurfaceView the game renders into is the right size.
        enableFullscreenImmersive()

        // Override Citra core INI with the one set by our in game menu
        val displayRotation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display.rotation
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.rotation
        }
        NativeLibrary.swapScreens(
            EmulationMenuSettings.swapScreens,
            displayRotation
        )

        EmulationLifecycleUtil.addShutdownHook(onShutdown)

        isEmulationRunning = true
        instance = this

        applyOrientationSettings() // Check for orientation settings at startup

        // TODO: all 3dsx homebrew will have titleId = 0, so make this use something different
        if (game != null && game.titleId != 0L) NativeLibrary.playTimeManagerStart(game.titleId)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val launchUri = GameHelper.getLaunchUri(intent)
        if (launchUri != null && launchUri != Uri.EMPTY &&
            launchUri == GameHelper.getLaunchUri(this.intent)
        ) {
            Log.info("[EmulationActivity] Ignoring relaunch of the running game")
            return
        }
        setIntent(intent)

        NativeLibrary.stopEmulation()
        NativeLibrary.playTimeManagerStop()

        isEmulationReady = false
        isRotationBlocked = true
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
        emulationViewModel.setEmulationStarted(false)

        processGame = GameHelper.getGameFromIntent(this, intent)
        val game = processGame
        loadGameSettings(game)

        if (game != null && game.titleId != 0L) {
            NativeLibrary.playTimeManagerStart(game.titleId)
        }

        enableFullscreenImmersive()

        val navHostFragment =
            supportFragmentManager.findFragmentById(R.id.fragment_container) as NavHostFragment
        navHostFragment.navController.navigate(
            R.id.emulationFragment,
            intent.extras,
            NavOptions.Builder().setPopUpTo(R.id.emulationFragment, true).build()
        )
        isEmulationRunning = true
        instance = this
    }

    private fun loadGameSettings(game: Game?) {
        if (!CitraSettings.defaultsSynced) {
            CitraSettings.syncDefaultsToNative()
            NativeLibrary.reloadSettings()
        }

        // load global settings from file if this is a fresh launch from a launcher
        if (CitraSettings.activeSettings.getAllGlobal().isEmpty()) {
            SettingsFile.loadGlobalSettings(CitraSettings.activeSettings)
        }
        val gameId = if (game == null ||
            game.titleId == 0L
        ) {
            null
        } else {
            String.format("%016X", game.titleId)
        }

        // if activeSettings already matches our current game, skip this
        if (CitraSettings.activeSettings.gameId != gameId) {
            CitraSettings.activeSettings.changeToGlobalContext()
            GamepadHelper.migrateGamepadSharedPrefsToActiveSettings()
            if (gameId != null) {
                CitraSettings.activeSettings.gameId = gameId
                SettingsFile.loadCustomSettings(
                    CitraSettings.activeSettings,
                    gameId
                )
            }
        }
    }

    // On some devices, the system bars will not disappear on first boot or after some
    // rotations. Here we set full screen immersive repeatedly in onResume and in
    // onWindowFocusChanged to prevent the unwanted status bar state.
    override fun onResume() {
        enableFullscreenImmersive()
        if (isEmulationReady) {
            // If emulation is ready then unblock rotation
            isRotationBlocked = false
            applyOrientationSettings()
            emulationViewModel.setEmulationStarted(true)
        } else {
            if (!isRotationBlocked) {
                applyOrientationSettings()
            }
        }
        super.onResume()
    }

    override fun onStop() {
        secondaryDisplayManager.releasePresentation()
        super.onStop()
    }

    override fun onPause() {
        gamepadEventHandler.reset()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        enableFullscreenImmersive()
        super.onWindowFocusChanged(hasFocus)
    }

    public override fun onRestart() {
        super.onRestart()
        secondaryDisplayManager.updateDisplay()
        NativeLibrary.reloadCameraDevices()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("isEmulationRunning", isEmulationRunning)
        outState.putBoolean("isEmulationReady", isEmulationReady)
        outState.putBoolean("isRotationBlocked", isRotationBlocked)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        isEmulationRunning = savedInstanceState.getBoolean("isEmulationRunning", false)
        isEmulationReady = savedInstanceState.getBoolean("isEmulationReady", false)
        isRotationBlocked = savedInstanceState.getBoolean("isRotationBlocked", isRotationBlocked)
    }

    override fun onDestroy() {
        EmulationLifecycleUtil.removeHook(onShutdown)
        NativeLibrary.playTimeManagerStop()
        isEmulationRunning = false
        if (instance === this) {
            instance = null
        }
        secondaryDisplayManager.releasePresentation()
        secondaryDisplayManager.releaseVD()

        if (isFinishing) {
            CitraSettings.activeSettings.changeToGlobalContext()
            processGame = null
            NativeLibrary.stopEmulation()
        }

        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        when (requestCode) {
            NativeLibrary.REQUEST_CODE_NATIVE_CAMERA -> {
                if (grantResults[0] != PackageManager.PERMISSION_GRANTED &&
                    shouldShowRequestPermissionRationale(permission.CAMERA)
                ) {
                    MessageDialogFragment.newInstance(
                        R.string.camera,
                        R.string.camera_permission_needed
                    ).show(supportFragmentManager, MessageDialogFragment.TAG)
                }
                NativeLibrary.cameraPermissionResult(
                    grantResults[0] == PackageManager.PERMISSION_GRANTED
                )
            }

            NativeLibrary.REQUEST_CODE_NATIVE_MIC -> {
                if (grantResults[0] != PackageManager.PERMISSION_GRANTED &&
                    shouldShowRequestPermissionRationale(permission.RECORD_AUDIO)
                ) {
                    MessageDialogFragment.newInstance(
                        R.string.microphone,
                        R.string.microphone_permission_needed
                    ).show(supportFragmentManager, MessageDialogFragment.TAG)
                }
                NativeLibrary.micPermissionResult(
                    grantResults[0] == PackageManager.PERMISSION_GRANTED
                )
            }

            else -> super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        }
    }

    fun onEmulationStarted() {
        emulationViewModel.setEmulationStarted(true)
        isEmulationReady = true
        if (isRotationBlocked) {
            isRotationBlocked = false
            applyOrientationSettings()
        }
        Toast.makeText(
            applicationContext,
            getString(R.string.emulation_menu_help),
            Toast.LENGTH_LONG
        ).show()
    }

    fun displayMultiplayerDialog() {
        val dialog = NetPlayDialog(this)
        dialog.show()
    }

    private var lastPlayerSearch = 0L
    private var searchLobby: LobbyBrowser? = null

    /**
     * The game connects to the servers of Nintendo, which are closed: offers the public rooms, or
     * joins one once the player has chosen a first one for this game. Called several times for one
     * search, from the emulation thread.
     */
    fun onPlayerSearch() {
        val now = SystemClock.elapsedRealtime()
        val sameSearch = now - lastPlayerSearch < SAME_SEARCH_MS
        lastPlayerSearch = now
        if (sameSearch) return

        runOnUiThread {
            if (isFinishing || isDestroyed || searchLobby?.isShowing == true) return@runOnUiThread
            if (NetPlayManager.netPlayIsJoined()) {
                Toast.makeText(this, R.string.multiplayer_choose_local, Toast.LENGTH_LONG).show()
                return@runOnUiThread
            }
            if (!NetPlayManager.isUsernameValid()) {
                Toast.makeText(this, R.string.username_invalid, Toast.LENGTH_LONG).show()
                return@runOnUiThread
            }
            if (!NetPlayManager.autoJoin) {
                showSearchLobby()
                return@runOnUiThread
            }
            Toast.makeText(this, R.string.multiplayer_room_joining, Toast.LENGTH_SHORT).show()
            NetPlayManager.joinPlayedRoomAsync { room ->
                when {
                    isFinishing || isDestroyed -> {}

                    room == null -> showSearchLobby()

                    else -> Toast.makeText(
                        this,
                        R.string.multiplayer_choose_local,
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun showSearchLobby() {
        if (searchLobby?.isShowing == true || NetPlayManager.netPlayIsJoined()) return
        searchLobby = LobbyBrowser(this, getString(R.string.multiplayer_servers_closed)).also {
            // The list takes the keys of the game: Select+Start must still leave it
            it.setOnKeyListener { _, _, event ->
                handleExitCombo(event) || isExitKey(event) || handleLobbyKey(it, event)
            }
            it.show()
        }
    }

    // The buttons that are A and B in the game choose and close here too, whatever Android calls them
    private fun handleLobbyKey(lobby: LobbyBrowser, event: KeyEvent): Boolean {
        if (!KeyEvent.isGamepadButton(event.keyCode)) return false
        val buttons = InputMappingManager.getOutButtonsForKey(event.keyCode)
        if (NativeLibrary.ButtonType.BUTTON_A in buttons) {
            return lobby.dispatchKeyEvent(KeyEvent(event.action, KeyEvent.KEYCODE_DPAD_CENTER))
        }
        if (NativeLibrary.ButtonType.BUTTON_B in buttons) {
            if (event.action == KeyEvent.ACTION_UP) lobby.cancel()
            return true
        }
        return false
    }

    fun addNetPlayMessages(type: Int, msg: String) {
        NetPlayManager.addNetPlayMessage(type, msg)
    }

    private fun enableFullscreenImmersive() {
        val attributes = window.attributes

        attributes.layoutInDisplayCutoutMode =
            if (CitraSettings.activeSettings.get(BooleanSetting.EXPAND_TO_CUTOUT_AREA)) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_NEVER
            }

        window.attributes = attributes

        WindowCompat.setDecorFitsSystemWindows(window, false)

        WindowInsetsControllerCompat(window, window.decorView).let { controller ->
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    fun applyOrientationSettings() {
        requestedOrientation = CitraSettings.activeSettings.get(IntSetting.ORIENTATION_OPTION)
    }

    // Gets button presses
    @Suppress("DEPRECATION")
    @SuppressLint("GestureBackNavigation")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // TODO: Move this check into native code - prevents crash if input pressed before starting emulation
        if (!NativeLibrary.isRunning()) {
            return false
        }

        if (handleExitCombo(event)) {
            return true
        }

        if (emulationFragment.isDrawerOpen()) {
            return super.dispatchKeyEvent(event)
        }

        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                // On some devices, the back gesture / button press is not intercepted by androidx
                // and fails to open the emulation menu. So we're stuck running deprecated code to
                // cover for either a fault on androidx's side or in OEM skins (MIUI at least)

                if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                    // If the hotkey is pressed, we don't want to open the drawer
                    if (!gamepadEventHandler.hotkeyIsPressed) {
                        onBackPressed()
                        return true
                    }
                }
                return gamepadEventHandler.handleKeyPress(event)
            }

            KeyEvent.ACTION_UP -> {
                return gamepadEventHandler.handleKeyRelease(event)
            }

            else -> {
                return false
            }
        }
    }

    // Select+Start held together on one pad closes the game and goes back to the frontend that
    // launched it (ES-DE), the same exit in every emulator of the console
    private fun handleExitCombo(event: KeyEvent): Boolean {
        val bit = when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_SELECT -> 1
            KeyEvent.KEYCODE_BUTTON_START -> 2
            else -> return false
        }
        val held = exitComboHeld[event.deviceId] ?: 0
        if (event.action == KeyEvent.ACTION_UP) {
            exitComboHeld[event.deviceId] = held and bit.inv()
            return false
        }
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0) {
            return false
        }
        exitComboHeld[event.deviceId] = held or bit
        if ((held or bit) != 3 || exitingToFrontend) {
            return false
        }
        Log.info("[EmulationActivity] Select+Start: leaving the game")
        exitingToFrontend = true
        searchLobby?.dismiss()
        saveExitStateThenCloseGame()
        return true
    }

    private fun isExitKey(event: KeyEvent) = event.keyCode == KeyEvent.KEYCODE_BUTTON_SELECT ||
        event.keyCode == KeyEvent.KEYCODE_BUTTON_START

    // The native side loads this state at the next boot of the same game. The save runs on the
    // emulation thread: wait for the file before stopping, at most a few seconds.
    private fun saveExitStateThenCloseGame() {
        if (!NativeLibrary.isRunning()) {
            Thread({ closeGameThenEndProcess() }, "ExitStateSave").start()
            return
        }
        val before = exitStateTime()
        NativeLibrary.saveState(NativeLibrary.EXIT_STATE_SLOT)
        Thread({
            val deadline = SystemClock.uptimeMillis() + 10_000
            while (SystemClock.uptimeMillis() < deadline && exitStateTime() == before) {
                Thread.sleep(200)
            }
            Log.info("[EmulationActivity] Exit state saved: ${exitStateTime() != before}")
            // Tell the others in the room, or they keep a player who is gone
            NetPlayManager.netPlayLeaveRoom()
            closeGameThenEndProcess()
        }, "ExitStateSave").start()
    }

    // Android keeps the process, and its memory, once the activity is gone. End it as soon as the
    // core has shut down and the activity is destroyed; the state is on disk by then, so a
    // shutdown that hangs does not hold it back.
    private fun closeGameThenEndProcess() {
        val closing = CountDownLatch(1)
        runOnUiThread {
            finishAffinity()
            EmulationLifecycleUtil.closeGame()
            closing.countDown()
        }
        closing.await(5, TimeUnit.SECONDS)
        emulationThread?.join(10_000)
        val deadline = SystemClock.uptimeMillis() + 3_000
        while (SystemClock.uptimeMillis() < deadline && instance === this) {
            Thread.sleep(50)
        }
        // Another game was launched meanwhile, and it runs in this process
        if (instance != null && instance !== this) {
            return
        }
        Log.info("[EmulationActivity] Game closed, ending the process")
        Process.killProcess(Process.myPid())
    }

    private fun exitStateTime() = NativeLibrary.getSavestateInfo()
        ?.firstOrNull { it.slot == NativeLibrary.EXIT_STATE_SLOT }?.time

    private fun onAmiiboSelected(selectedFile: String) {
        val success = NativeLibrary.loadAmiibo(selectedFile)
        if (!success) {
            Log.error("[EmulationActivity] Failed to load Amiibo file: $selectedFile")
            MessageDialogFragment.newInstance(
                R.string.amiibo_load_error,
                R.string.amiibo_load_error_message
            ).show(supportFragmentManager, MessageDialogFragment.TAG)
        }
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        // TODO: Move this check into native code - prevents crash if input pressed before starting emulation
        if (!NativeLibrary.isRunning() ||
            (event.source and InputDevice.SOURCE_CLASS_JOYSTICK == 0) ||
            emulationFragment.isDrawerOpen()
        ) {
            return super.dispatchGenericMotionEvent(event)
        }

        return gamepadEventHandler.handleMotionEvent(event)
    }

    val openAmiiboFileLauncher =
        registerForActivityResult(OpenFileResultContract()) { result: Intent? ->
            if (result == null) return@registerForActivityResult
            val selectedFiles = FileBrowserHelper.getSelectedFiles(
                result,
                applicationContext,
                listOf<String>("bin")
            ) ?: return@registerForActivityResult
            if (BuildUtil.isGooglePlayBuild) {
                onAmiiboSelected(selectedFiles[0])
            } else {
                val fileUri = selectedFiles[0].toUri()
                val nativePath = "!" + NativeLibrary.getNativePath(fileUri)
                onAmiiboSelected(nativePath)
            }
        }

    val openImageLauncher =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { result: Uri? ->
            if (result == null) {
                return@registerForActivityResult
            }

            onFilePickerResult(result.toString())
        }

    companion object {
        // Two signs of a search closer than this belong to the same search
        private const val SAME_SEARCH_MS = 10000L

        @Volatile
        private var instance: EmulationActivity? = null

        // Runs the core, across the re-creations of the activity
        @Volatile
        var emulationThread: Thread? = null
        var processGame: Game? = null
        fun isRunning(): Boolean = instance?.isEmulationRunning ?: false
    }
}
