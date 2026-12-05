package com.erela.fixme.activities

import android.Manifest
import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.util.Log
import android.view.View
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.erela.fixme.BuildConfig
import com.erela.fixme.R
import com.erela.fixme.bottom_sheets.ChannelPickerBottomSheet
import com.erela.fixme.bottom_sheets.UserInfoBottomSheet
import com.erela.fixme.custom_views.CustomToast
import com.erela.fixme.databinding.ActivityMainBinding
import com.erela.fixme.dialogs.ChangelogDialog
import com.erela.fixme.dialogs.ConfirmationDialog
import com.erela.fixme.dialogs.UpdateAvailableDialog
import androidx.lifecycle.lifecycleScope
import com.erela.fixme.helpers.PermissionHelper
import com.erela.fixme.helpers.SessionRefresh
import com.erela.fixme.helpers.UserDataHelper
import com.erela.fixme.helpers.api.InitAPI
import com.erela.fixme.helpers.enableEdgeToEdgeOpaqueNav
import com.erela.fixme.objects.GenericSimpleResponse
import com.erela.fixme.objects.UpdateCheckResponse
import com.erela.fixme.objects.UserData
import com.erela.fixme.services.SseService
import com.google.firebase.messaging.FirebaseMessaging
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDateTime

class MainActivity : AppCompatActivity() {
    private val binding: ActivityMainBinding by lazy {
        ActivityMainBinding.inflate(layoutInflater)
    }
    private val userData: UserData by lazy {
        UserDataHelper(this@MainActivity).getUserData()
    }
    private var newAppVersion: String? = null
    private var downloadProgress: Int = 0
    private var downloadId: Long = 0
    private var pendingDeleteApkFile: File? = null
    private val onDownloadComplete = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1)
            if (downloadId == id) {
                val downloadManager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
                val query = DownloadManager.Query().setFilterById(downloadId)
                val cursor = downloadManager.query(query)
                if (cursor.moveToFirst()) {
                    val statusColumnIndex = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                    if (statusColumnIndex != -1) {
                        val status = cursor.getInt(statusColumnIndex)
                        if (status == DownloadManager.STATUS_SUCCESSFUL) {
                            showDownloadProgressNotification(downloadId.toInt(), 100)
                            cancelNotification(downloadId.toInt())
                            val uriColumnIndex =
                                cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
                            if (uriColumnIndex != -1) {
                                val fileUriString = cursor.getString(uriColumnIndex)
                                if (fileUriString != null) {
                                    val fileUri = fileUriString.toUri()
                                    installApk(fileUri)
                                } else {
                                    Log.e("DownloadManager", "COLUMN_LOCAL_URI is null")
                                    showDownloadFailedToast()
                                    cancelNotification(downloadId.toInt())
                                }
                            } else {
                                Log.e("DownloadManager", "COLUMN_LOCAL_URI not found")
                                showDownloadFailedToast()
                                cancelNotification(downloadId.toInt())
                            }
                        } else if (status == DownloadManager.STATUS_RUNNING) {
                            val bytesDownloadedIndex =
                                cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                            val bytesTotalIndex =
                                cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                            if (bytesDownloadedIndex != -1 && bytesTotalIndex != -1) {
                                val bytesDownloaded = cursor.getLong(bytesDownloadedIndex)
                                val bytesTotal = cursor.getLong(bytesTotalIndex)
                                if (bytesTotal > 0) {
                                    downloadProgress =
                                        ((bytesDownloaded * 100) / bytesTotal).toInt()
                                    showDownloadProgressNotification(
                                        downloadId.toInt(),
                                        downloadProgress
                                    )
                                }
                            }
                        } else {
                            Log.e("DownloadManager", "Download not successful, status: $status")
                            showDownloadFailedToast()
                            cancelNotification(downloadId.toInt())
                        }
                    } else {
                        Log.e("DownloadManager", "COLUMN_STATUS not found")
                        showDownloadFailedToast()
                        cancelNotification(downloadId.toInt())
                    }
                }
                cursor.close()
            }
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)

        enableEdgeToEdgeOpaqueNav()
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        init()
        // Before checkNewUpdate() so that on the rare launch where both fire — a dev-channel
        // device that updated and is already behind again — the update prompt lands on top
        // and is the one the user acts on first.
        ChangelogDialog.showIfVersionIsNew(this)
        checkNewUpdate()
        handleNotificationIntent(intent)
        val sharedPreferences = getSharedPreferences("app_prefs", MODE_PRIVATE)
        if (sharedPreferences.getBoolean("first_login", false)) {
            sharedPreferences.edit {
                putBoolean("first_login", false)
            }
        }
        if (!BuildConfig.PUSH_ONLY && UserDataHelper(this).isUserDataExist()) {
            ContextCompat.startForegroundService(this, Intent(this, SseService::class.java))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(
                onDownloadComplete,
                IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
                RECEIVER_EXPORTED
            )
        } else {
            registerReceiver(
                onDownloadComplete,
                IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleNotificationIntent(intent)
    }

    // Push-only builds: live SSE only while the screen is up. Closed or backgrounded, FCM delivers.
    override fun onStart() {
        super.onStart()
        if (BuildConfig.PUSH_ONLY && UserDataHelper(this).isUserDataExist()) {
            startService(Intent(this, SseService::class.java))
        }

        // Back in the foreground: re-read the Smart Wash flags (throttled to once per 30 seconds) so
        // a changed courier list shows without signing out. The splash covers a cold start.
        lifecycleScope.launch {
            if (SessionRefresh.run(this@MainActivity)) {
                binding.laundryCheckInMenu.visibility =
                    if (UserDataHelper(this@MainActivity).getUserData().showLaundryMenu) View.VISIBLE else View.GONE
            }
            // GA flips Smart Wash on from the server with no new APK, so tell the person once.
            if (SessionRefresh.takeSmartWashIntro(this@MainActivity) && !isFinishing) showSmartWashIntro()
        }
    }

    private fun showSmartWashIntro() {
        ConfirmationDialog(
            this,
            getString(R.string.laundry_intro_message),
            getString(R.string.laundry_intro_open)
        ).also {
            it.setConfirmationDialogListener(object : ConfirmationDialog.ConfirmationDialogListener {
                override fun onConfirm() {
                    // Same choice as the menu button: the counter operator and the courier get different screens.
                    startActivity(
                        Intent(
                            this@MainActivity,
                            if (UserDataHelper(this@MainActivity).getUserData().isLaundryCounter) LaundryCounterActivity::class.java
                            else LaundryCheckInActivity::class.java
                        )
                    )
                }
            })
            it.show()
        }
    }

    override fun onStop() {
        super.onStop()
        if (BuildConfig.PUSH_ONLY) stopService(Intent(this, SseService::class.java))
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(onDownloadComplete)
    }

    override fun onResume() {
        super.onResume()
        pendingDeleteApkFile?.let { file ->
            if (file.exists()) {
                val deleted = file.delete()
                Log.d(
                    "APKCleanup",
                    "Downloaded APK ${if (deleted) "deleted" else "delete failed"}: ${file.name}"
                )
            }
            pendingDeleteApkFile = null
        }
    }

    override fun onPause() {
        super.onPause()
    }

    @SuppressLint("SetTextI18n", "InlinedApi")
    private fun init() {
        binding.apply {
            if (BuildConfig.BUILD_TYPE == "debug")
                identifierWatermark.visibility = View.VISIBLE
            else
                identifierWatermark.visibility = View.GONE

            onBackPressedDispatcher.addCallback {
                val confirmationDialog =
                    ConfirmationDialog(
                        this@MainActivity,
                        if (getString(R.string.lang) == "in")
                            "Apakah Anda yakin ingin menutup aplikasi ini?"
                        else
                            "Are you sure you want to close the app?",
                        if (getString(R.string.lang) == "in") "Ya" else "Yes"
                    ).also {
                        with(it) {
                            setConfirmationDialogListener(object :
                                ConfirmationDialog.ConfirmationDialogListener {
                                override fun onConfirm() {
                                    finish()
                                }
                            })
                        }
                    }

                if (confirmationDialog.window != null)
                    confirmationDialog.show()
            }

            if (!PermissionHelper.isPermissionGranted(
                    this@MainActivity, PermissionHelper.POST_NOTIFICATIONS
                )
            ) {
                PermissionHelper.requestPermission(
                    this@MainActivity, arrayOf(PermissionHelper.POST_NOTIFICATIONS),
                    PermissionHelper.REQUEST_CODE_NOTIFICATION
                )
            }

            if (!PermissionHelper.isPermissionGranted(
                    this@MainActivity, PermissionHelper.INSTALL_PACKAGES
                )
            ) {
                PermissionHelper.requestPermission(
                    this@MainActivity, arrayOf(PermissionHelper.INSTALL_PACKAGES),
                    PermissionHelper.REQUEST_INSTALL_PACKAGES
                )
            }

            when (userData.privilege) {
                0 -> {
                    privilegeContainer.background = ContextCompat.getDrawable(
                        applicationContext, R
                            .drawable.toolbar_background_owner
                    )
                    privilegeText.text = if (getString(R.string.lang) == "in")
                        "Pemilik"
                    else
                        "Owner"
                    privilegeText.setTextColor(
                        ContextCompat.getColor(
                            applicationContext, R.color.white
                        )
                    )
                }

                1 -> {
                    privilegeContainer.background = ContextCompat.getDrawable(
                        applicationContext, R
                            .drawable.toolbar_background_manager
                    )
                    privilegeText.text = if (getString(R.string.lang) == "in")
                        "Manajer/Asisten/Admin"
                    else
                        "Manager/Assistant/Admin"
                    privilegeText.setTextColor(
                        ContextCompat.getColor(
                            applicationContext, R.color.white
                        )
                    )
                }

                2 -> {
                    privilegeContainer.background = ContextCompat.getDrawable(
                        applicationContext, R
                            .drawable.toolbar_background_supervisor
                    )
                    privilegeText.text = "Supervisor"
                    privilegeText.setTextColor(
                        ContextCompat.getColor(
                            applicationContext, R.color.black
                        )
                    )
                }

                3 -> {
                    privilegeContainer.background = ContextCompat.getDrawable(
                        applicationContext, R
                            .drawable.toolbar_background_technician
                    )
                    privilegeText.text = if (getString(R.string.lang) == "in")
                        "Teknisi"
                    else
                        "Technician"
                    privilegeText.setTextColor(
                        ContextCompat.getColor(
                            applicationContext, R.color.black
                        )
                    )
                }

                4 -> {
                    privilegeContainer.background = ContextCompat.getDrawable(
                        applicationContext, R
                            .drawable.toolbar_background_staff
                    )
                    privilegeText.text = if (getString(R.string.lang) == "in")
                        "Staf/Pelapor"
                    else
                        "Staff/Reporter"
                    privilegeText.setTextColor(
                        ContextCompat.getColor(
                            applicationContext, R.color.ink
                        )
                    )
                }

                5 -> {
                    privilegeContainer.background = ContextCompat.getDrawable(
                        applicationContext, R
                            .drawable.toolbar_background_supervisor
                    )
                    privilegeText.text = "Deviation"
                    privilegeText.setTextColor(
                        ContextCompat.getColor(
                            applicationContext, R.color.black
                        )
                    )
                }
            }
            val currentDateTime = LocalDateTime.now()
            greetingText.text =
                if (getString(R.string.lang) == "in")
                    "Selamat ${
                        when (currentDateTime.hour) {
                            in 0..11 -> "pagi,"
                            in 12..18 -> "siang,"
                            else -> "malam,"
                        }
                    }"
                else
                    "Good ${
                        when (currentDateTime.hour) {
                            in 0..11 -> "morning,"
                            in 12..18 -> "afternoon,"
                            else -> "evening,"
                        }
                    }"
            usernameText.text = "${userData.name.trimEnd()}!"
            userInfoButton.setOnClickListener {
                UserInfoBottomSheet(this@MainActivity).also {
                    with(it) {
                        if (window != null)
                            show()
                    }
                }
            }

            if (userData.dept != "General Affair")
                acMaintenanceMenu.visibility = View.GONE
            else {
                if (userData.subDept == "Electrical General Affair" || userData.subDept == "Air Conditioner General Affair") {
                    if (userData.privilege > 2)
                        acMaintenanceMenu.visibility = View.VISIBLE
                    else
                        acMaintenanceMenu.visibility = View.GONE
                } else
                    acMaintenanceMenu.visibility = View.GONE
            }

            // Master Kurir: only appointed couriers and the counter staff see Smart Wash.
            laundryCheckInMenu.visibility = if (userData.showLaundryMenu) View.VISIBLE else View.GONE

            notificationButton.setOnClickListener {
                startActivity(Intent(this@MainActivity, NotificationActivity::class.java))
            }

            makeSubmissionMenu.setOnClickListener {
                startActivity(Intent(this@MainActivity, SubmissionFormActivity::class.java))
            }

            submissionListMenu.setOnClickListener {
                startActivity(Intent(this@MainActivity, SubmissionListActivity::class.java))
            }

            acMaintenanceMenu.setOnClickListener {
                startActivity(Intent(this@MainActivity, AcTaskListActivity::class.java))
            }

            laundryCheckInMenu.setOnClickListener {
                // ONE MENU, TWO SCREENS. GA split check-in on 12 Sep 2026 [via Rosita Secoadi]:
                // the courier scans the counter, the counter operator scans the garments. Which of
                // the two a person gets is the server's `laundry_counter`, sent at login as the
                // DECISION rather than the inputs - the AC menu above re-derives its own gate from
                // hardcoded department names, and that is the drift this avoids.
                //
                // NOT the web's access level: that hands every super user the management pages,
                // which is right there and wrong here - IT hands uniforms in like anybody else.
                startActivity(
                    Intent(
                        this@MainActivity,
                        if (UserDataHelper(this@MainActivity).getUserData().isLaundryCounter) LaundryCounterActivity::class.java
                        else LaundryCheckInActivity::class.java
                    )
                )
            }

            settingsMenu.setOnClickListener {
                startActivity(Intent(this@MainActivity, SettingsActivity::class.java))
            }

            logOutButton.setOnClickListener {
                val confirmationDialog =
                    ConfirmationDialog(
                        this@MainActivity,
                        if (getString(R.string.lang) == "in")
                            "Apakah Anda yakin ingin keluar?"
                        else
                            "Are you sure you want to log out?",
                        if (getString(R.string.lang) == "in") "Ya" else "Yes"
                    ).also {
                        with(it) {
                            setConfirmationDialogListener(object :
                                ConfirmationDialog.ConfirmationDialogListener {
                                override fun onConfirm() {
                                    // Tell the server first — it needs the token that is
                                    // about to be purged. Fire-and-forget: local logout must
                                    // not depend on the network, and the token expires by
                                    // idle timeout anyway if this call never lands.
                                    InitAPI.getEndpoint
                                        .logout(UserDataHelper(this@MainActivity).getUserData().id)
                                        .enqueue(object : Callback<GenericSimpleResponse> {
                                            override fun onResponse(
                                                call: Call<GenericSimpleResponse>,
                                                response: Response<GenericSimpleResponse>
                                            ) = Unit

                                            override fun onFailure(
                                                call: Call<GenericSimpleResponse>,
                                                t: Throwable
                                            ) = Unit
                                        })

                                    // Invalidate this device's FCM token so pushes meant for the user
                                    // who just signed out cannot reach whoever holds the phone next.
                                    // The server drops it on the next UNREGISTERED answer; a new one
                                    // is issued at the next login.
                                    FirebaseMessaging.getInstance().deleteToken()

                                    UserDataHelper(this@MainActivity).purgeUserData()
                                    CustomToast.getInstance(this@MainActivity)
                                        .setMessage(
                                            if (getString(R.string.lang) == "in")
                                                "Berhasil keluar!"
                                            else
                                                "Successfully logged out!",
                                        )
                                        .setFontColor(
                                            ContextCompat.getColor(
                                                this@MainActivity, R
                                                    .color
                                                    .custom_toast_font_success
                                            )
                                        )
                                        .setBackgroundColor(
                                            ContextCompat.getColor(
                                                this@MainActivity, R
                                                    .color
                                                    .custom_toast_background_success
                                            )
                                        )
                                        .show()
                                    stopService(Intent(this@MainActivity, SseService::class.java))
                                    // Mirror of LoginActivity.goToMain(): clear the task so no
                                    // authenticated screen is left underneath for back to reach
                                    // after logging out.
                                    startActivity(
                                        Intent(
                                            this@MainActivity,
                                            LoginActivity::class.java
                                        ).apply {
                                            addFlags(
                                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                                        Intent.FLAG_ACTIVITY_CLEAR_TASK
                                            )
                                        }
                                    )
                                    finish()
                                }
                            })
                        }
                    }

                if (confirmationDialog.window != null)
                    confirmationDialog.show()
            }
        }
    }

    private fun handleNotificationIntent(intent: Intent) {
        if (intent.action == "OPEN_TICKET_DETAIL") {
            val ticketId = intent.getStringExtra("ticket_id")
            val ticketStatus = intent.getStringExtra("ticket_status")

            if (ticketId != null && ticketStatus != null) {
                val detailIntent =
                    Intent(this, Class.forName("com.erela.fixme.activities.TicketDetailActivity"))
                detailIntent.putExtra("id_ticket", ticketId)
                detailIntent.putExtra("status", ticketStatus)
                startActivity(detailIntent)
            }
        }
    }

    private fun checkNewUpdate() {
        InitAPI.getEndpoint.checkUpdate(
            ChannelPickerBottomSheet.loadEffectiveChannel(this),
            BuildConfig.VERSION_NAME
        )
            .enqueue(object : Callback<UpdateCheckResponse> {
                override fun onResponse(
                    call: Call<UpdateCheckResponse>,
                    response: Response<UpdateCheckResponse>
                ) {
                    val body = response.body() ?: return
                    // Keep the notes for the version being offered, before the early returns
                    // below can skip them. ChangelogDialog shows them only once the running
                    // build matches this version — i.e. after the user actually updates.
                    ChangelogDialog.rememberPending(
                        this@MainActivity, body.versionName, body.changelog, body.changelogEn
                    )
                    if (body.code == 1) {
                        val url = body.downloadUrl?.takeIf { it.isNotBlank() } ?: return
                        newAppVersion = body.versionName
                        val dialog = UpdateAvailableDialog(this@MainActivity, url)
                            .also { d ->
                                d.setOnDownloadListener(object :
                                    UpdateAvailableDialog.OnDownloadListener {
                                    override fun onDownload(url: String) {
                                        startDownload(url)
                                    }
                                })
                            }
                        if (dialog.window != null)
                            dialog.show()
                    }
                }

                override fun onFailure(
                    call: Call<UpdateCheckResponse>,
                    t: Throwable
                ) {
                    Log.e("ERROR Update Check", "checkUpdate failed: ${t.message}")
                }
            })
    }

    private fun showDownloadFailedToast() {
        CustomToast.getInstance(applicationContext)
            .setMessage(
                if (getString(R.string.lang) == "in")
                    "Gagal mengunduh pembaruan."
                else
                    "Download failed."
            )
            .setFontColor(
                ContextCompat.getColor(
                    this@MainActivity,
                    R.color.custom_toast_font_failed
                )
            )
            .setBackgroundColor(
                ContextCompat.getColor(
                    this@MainActivity,
                    R.color.custom_toast_background_failed
                )
            ).show()
    }

    private fun startDownload(url: String) {
        val fileName = url.substringAfterLast('/').let {
            if (it.endsWith(".apk")) it else "FixMe_update_${BuildConfig.VERSION_NAME}.apk"
        }
        val request = DownloadManager.Request(url.toUri())
            .setTitle(
                if (getString(R.string.lang) == "in")
                    "Pembaruan FixMe"
                else
                    "FixMe Updates"
            )
            .setDescription(
                if (getString(R.string.lang) == "in")
                    "Mohon tunggu, pembaruan sedang diunduh..."
                else
                    "Please wait while the update is downloading..."
            )
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(
                Environment.DIRECTORY_DOWNLOADS,
                "FixMe Updates/$fileName"
            )
        val downloadManager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
        downloadId = downloadManager.enqueue(request)
        CustomToast.getInstance(applicationContext)
            .setMessage(
                if (getString(R.string.lang) == "in")
                    "Mengunduh pembaruan..."
                else
                    "Downloading update..."
            )
            .setFontColor(
                ContextCompat.getColor(
                    this@MainActivity,
                    R.color.custom_toast_font_blue
                )
            )
            .setBackgroundColor(
                ContextCompat.getColor(
                    this@MainActivity,
                    R.color.custom_toast_background_soft_blue
                )
            ).show()
        showDownloadProgressNotification(downloadId.toInt(), 0)
    }

    private fun installApk(uri: Uri) {
        try {
            val downloadedFile = File(uri.path!!)
            pendingDeleteApkFile = downloadedFile
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(
                    FileProvider.getUriForFile(
                        this@MainActivity,
                        "${BuildConfig.APPLICATION_ID}.provider",
                        downloadedFile
                    ),
                    "application/vnd.android.package-archive"
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                startActivity(installIntent)
            } catch (ex: ActivityNotFoundException) {
                pendingDeleteApkFile?.delete()
                pendingDeleteApkFile = null
                CustomToast.getInstance(applicationContext)
                    .setMessage(
                        if (getString(R.string.lang) == "in")
                            "Tidak ada aktivitas yang ditemukan untuk menangani instalasi APK."
                        else
                            "No activity found to handle APK installation."
                    )
                    .setFontColor(
                        ContextCompat.getColor(
                            this@MainActivity,
                            R.color.custom_toast_font_failed
                        )
                    )
                    .setBackgroundColor(
                        ContextCompat.getColor(
                            this@MainActivity,
                            R.color.custom_toast_background_failed
                        )
                    ).show()
                ex.printStackTrace()
            }
        } catch (e: Exception) {
            pendingDeleteApkFile = null
            Log.e("InstallApk", "Error installing APK", e)
            CustomToast.getInstance(applicationContext)
                .setMessage(
                    if (getString(R.string.lang) == "in")
                        "Gagal menginstal APK."
                    else
                        "Failed to install APK."
                )
                .setFontColor(
                    ContextCompat.getColor(
                        this@MainActivity,
                        R.color.custom_toast_font_failed
                    )
                )
                .setBackgroundColor(
                    ContextCompat.getColor(
                        this@MainActivity,
                        R.color.custom_toast_background_failed
                    )
                ).show()
        }
    }

    private fun showDownloadProgressNotification(notificationId: Int, progress: Int) {
        val builder = NotificationCompat.Builder(this, "FixMe Download Channel")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Erela_FixMe_prerelease_v${newAppVersion}")
            .setContentText(
                if (getString(R.string.lang) == "in")
                    "Sedang mengunduh..."
                else
                    "Download in progress"
            )
            .setOngoing(true)
            .setProgress(100, progress, false)
            .setOnlyAlertOnce(true)

        with(NotificationManagerCompat.from(this)) {
            if (ActivityCompat.checkSelfPermission(
                    this@MainActivity,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            notify(notificationId, builder.build())
        }
    }

    private fun cancelNotification(notificationId: Int) {
        with(NotificationManagerCompat.from(this)) {
            cancel(notificationId)
        }
    }
}