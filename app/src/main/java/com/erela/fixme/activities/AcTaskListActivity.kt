package com.erela.fixme.activities

import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.erela.fixme.R
import com.erela.fixme.adapters.recycler_view.AcTaskAdapter
import com.erela.fixme.bottom_sheets.AcCheckInBottomSheet
import com.erela.fixme.custom_views.CustomToast
import com.erela.fixme.databinding.ActivityAcTaskListBinding
import com.erela.fixme.dialogs.LoadingDialog
import com.erela.fixme.helpers.UserDataHelper
import com.erela.fixme.helpers.enableEdgeToEdgeOpaqueNav
import com.erela.fixme.objects.ac.AcTaskItem
import com.erela.fixme.viewmodel.AcMaintenanceViewModel
import com.google.android.material.datepicker.MaterialDatePicker
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class AcTaskListActivity : AppCompatActivity(), AcCheckInBottomSheet.OnCheckInListener {
    private val binding: ActivityAcTaskListBinding by lazy {
        ActivityAcTaskListBinding.inflate(
            layoutInflater
        )
    }
    private val viewModel: AcMaintenanceViewModel by viewModels()
    private lateinit var taskAdapter: AcTaskAdapter
    private val loadingDialog: LoadingDialog by lazy { LoadingDialog(this) }
    private var allTasks: List<AcTaskItem> = emptyList()
    private var searchQuery = ""

    // UTC midnight millis, which is what MaterialDatePicker hands back; null = no bound.
    private var fromMillis: Long? = null
    private var toMillis: Long? = null
    private val utc = TimeZone.getTimeZone("UTC")
    private val isoDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = utc }
    private val shownDate =
        SimpleDateFormat("dd/MM/yyyy", Locale.forLanguageTag("id-ID")).apply { timeZone = utc }
    private val barcodeLauncher = registerForActivityResult(ScanContract()) { result ->
        if (result.contents != null) {
            val userId = UserDataHelper(this).getUserData().id
            viewModel.onQrScanned(result.contents, userId)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)

        enableEdgeToEdgeOpaqueNav()
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        setupUI()
        setupObservers()
        val userId = UserDataHelper(this).getUserData().id
        viewModel.getTaskList(userId)
    }

    private fun setupUI() {
        binding.apply {
            toolBar.setNavigationOnClickListener { finish() }

            toolBar.inflateMenu(R.menu.submission_list_menu)
            val searchItem = toolBar.menu.findItem(R.id.action_search)
            val searchView = searchItem.actionView as SearchView
            searchView.maxWidth = Int.MAX_VALUE
            searchView.queryHint = getString(R.string.search_title)
            searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
                override fun onQueryTextSubmit(query: String?) = false

                override fun onQueryTextChange(newText: String?): Boolean {
                    searchQuery = newText.orEmpty()
                    showTasks()
                    rvTasks.scrollToPosition(0)
                    return true
                }
            })
            dateFrom.setOnClickListener { pickDate(isStart = true) }
            dateTo.setOnClickListener { pickDate(isStart = false) }
            clearDateFilter.setOnClickListener {
                fromMillis = null
                toMillis = null
                onDateRangeChanged()
            }
            // The centred title would sit under the expanded search field.
            searchItem.setOnActionExpandListener(object : MenuItem.OnActionExpandListener {
                override fun onMenuItemActionExpand(item: MenuItem): Boolean {
                    binding.title.visibility = View.GONE
                    return true
                }

                override fun onMenuItemActionCollapse(item: MenuItem): Boolean {
                    binding.title.visibility = View.VISIBLE
                    return true
                }
            })

            taskAdapter = AcTaskAdapter(this@AcTaskListActivity) { task ->
                if (task.itemStatus == "in_progress" && task.logId != null) {
                    // Assist tech joining an already checked-in session
                    navigateToSession(logId = task.logId, itemId = null)
                } else {
                    showCheckInBottomSheet(
                        task.itemId,
                        task.acCode,
                        task.location,
                        task.detail,
                        task.area,
                        task.floor
                    )
                }
            }

            rvTasks.apply {
                layoutManager = LinearLayoutManager(this@AcTaskListActivity)
                adapter = taskAdapter
                addOnScrollListener(object : RecyclerView.OnScrollListener() {
                    override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                        super.onScrolled(recyclerView, dx, dy)
                        val firstVisible = (recyclerView.layoutManager as LinearLayoutManager)
                            .findFirstVisibleItemPosition()
                        scrollToTopButton.fade(show = firstVisible > 0)
                    }
                })
            }

            scrollToTopButton.setOnClickListener { rvTasks.smoothScrollToPosition(0) }

            swipeRefresh.setOnRefreshListener {
                taskAdapter.submitList(emptyList())
                // Clearing the list won't fire onScrolled, so the button would stay up
                // over a list that is back at the top.
                scrollToTopButton.fade(show = false)
                val userId = UserDataHelper(this@AcTaskListActivity).getUserData().id
                viewModel.getTaskList(userId)
                swipeRefresh.isRefreshing = false
            }

            fabScan.setOnClickListener {
                val options = ScanOptions().apply {
                    setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    setPrompt("Scan AC QR Code")
                    setCameraId(0)
                    setBeepEnabled(true)
                    setBarcodeImageEnabled(false)
                    setOrientationLocked(true)
                }
                barcodeLauncher.launch(options)
            }
        }
    }

    private fun setupObservers() {
        viewModel.apply {
            binding.apply {
                isLoading.observe(this@AcTaskListActivity) { isLoading ->
                    if (isLoading) {
                        shimmerLayout.visibility = View.VISIBLE
                        shimmerLayout.startShimmer()
                        rvTasks.visibility = View.GONE
                        emptyListContainer.visibility = View.GONE
                    } else {
                        shimmerLayout.visibility = View.GONE
                        shimmerLayout.stopShimmer()
                    }
                }

                taskListResult.observe(this@AcTaskListActivity) { response ->
                    allTasks = if (response.isSuccess) response.data.orEmpty() else emptyList()
                    showTasks()
                }

                scanResult.observe(this@AcTaskListActivity) { response ->
                    if (response.isSuccess) {
                        val item = response.item ?: return@observe
                        when (item.itemStatus) {
                            "in_progress" if item.logId != null -> {
                                // Session already active — join it directly
                                navigateToSession(logId = item.logId, itemId = null)
                            }

                            "in_progress" -> {
                                // Fallback: let check-in handle the already-in-progress case
                                navigateToSession(logId = null, itemId = item.itemId)
                            }

                            else -> {
                                showCheckInBottomSheet(
                                    itemId = item.itemId,
                                    acCode = response.unit?.acCode,
                                    location = response.unit?.location,
                                    detail = response.unit?.detail,
                                    area = response.unit?.area,
                                    floor = response.unit?.floor
                                )
                            }
                        }
                    } else {
                        CustomToast.getInstance(this@AcTaskListActivity)
                            .setMessage(response.message)
                            .setBackgroundColor(
                                ResourcesCompat.getColor(
                                    resources, R.color.custom_toast_background_failed, theme
                                )
                            )
                            .setFontColor(
                                ResourcesCompat.getColor(
                                    resources, R.color.custom_toast_font_failed, theme
                                )
                            )
                            .show()
                    }
                }

                checkInResult.observe(this@AcTaskListActivity) { response ->
                    loadingDialog.dismiss()
                    if (response.isSuccess || response.isAlreadyIn) {
                        navigateToSession(logId = response.logId, itemId = null)
                    } else {
                        CustomToast.getInstance(this@AcTaskListActivity)
                            .setMessage(response.message)
                            .setBackgroundColor(
                                ResourcesCompat.getColor(
                                    resources, R.color.custom_toast_background_failed, theme
                                )
                            )
                            .setFontColor(
                                ResourcesCompat.getColor(
                                    resources, R.color.custom_toast_font_failed, theme
                                )
                            )
                            .show()
                    }
                }

                error.observe(this@AcTaskListActivity) { errorMsg ->
                    loadingDialog.dismiss()
                    swipeRefresh.isRefreshing = false
                    CustomToast.getInstance(this@AcTaskListActivity)
                        .setMessage(errorMsg)
                        .setBackgroundColor(
                            ResourcesCompat.getColor(
                                resources, R.color.custom_toast_background_failed, theme
                            )
                        )
                        .setFontColor(
                            ResourcesCompat.getColor(
                                resources, R.color.custom_toast_font_failed, theme
                            )
                        )
                        .show()
                }
            }
        }
    }

    // ── AcCheckInBottomSheet.OnCheckInListener ───────────────────────────────
    override fun onCheckInRequested(itemId: Int) {
        val userId = UserDataHelper(this).getUserData().id
        loadingDialog.show()
        viewModel.checkIn(itemId, userId, null, null)
    }

    // ── Helpers ──────────────────────────────────────────────────────────────
    /** Same picker and wording as the Case List date filter; either bound may stay empty. */
    private fun pickDate(isStart: Boolean) {
        val id = getString(R.string.lang) == "in"
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(
                if (isStart) (if (id) "Pilih Tanggal Dimulai" else "Select Start Date")
                else (if (id) "Pilih Tanggal Akhir" else "Select End Date")
            )
            .setSelection(
                (if (isStart) fromMillis else toMillis) ?: MaterialDatePicker.todayInUtcMilliseconds()
            )
            .build()
        picker.addOnPositiveButtonClickListener { selection ->
            val crossed = if (isStart) toMillis?.let { selection > it }
            else fromMillis?.let { selection < it }
            if (crossed == true) {
                CustomToast.getInstance(this)
                    .setMessage(
                        if (id) "Tanggal akhir tidak boleh kurang dari tanggal awal"
                        else "End date cannot be earlier than start date"
                    )
                    .setFontColor(getColor(R.color.custom_toast_font_failed))
                    .setBackgroundColor(getColor(R.color.custom_toast_background_failed))
                    .show()
                return@addOnPositiveButtonClickListener
            }
            if (isStart) fromMillis = selection else toMillis = selection
            onDateRangeChanged()
        }
        picker.show(supportFragmentManager, "AC_DATE")
    }

    private fun onDateRangeChanged() {
        binding.apply {
            val placeholder = getString(R.string.date_placeholder)
            dateFromText.text = fromMillis?.let(shownDate::format) ?: placeholder
            dateToText.text = toMillis?.let(shownDate::format) ?: placeholder
            clearDateFilter.visibility =
                if (fromMillis == null && toMillis == null) View.GONE else View.VISIBLE
            showTasks()
            rvTasks.scrollToPosition(0)
        }
    }

    /**
     * Shows allTasks narrowed by the search text (every word must hit some field of the unit)
     * and by the date range (the unit's schedule window must overlap it).
     */
    private fun showTasks() {
        // The shimmer owns the screen while loading; the result observer calls this again.
        if (viewModel.isLoading.value == true) return
        val words = searchQuery.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val from = fromMillis?.let(isoDate::format)
        val to = toMillis?.let(isoDate::format)
        val tasks = allTasks.filter { t ->
            // ISO dates compare as text; take(10) drops any time part.
            (from == null || t.dateEnd.take(10) >= from) &&
                    (to == null || t.dateStart.take(10) <= to) &&
                    (words.isEmpty() || listOf(
                        t.acCode, t.location, t.detail, t.area, t.floor, t.brand, t.modelType,
                        t.assignedTechnician, t.scheduleName
                    ).joinToString(" ") { it.orEmpty() }.lowercase().let { h ->
                        words.all { it in h }
                    })
        }
        binding.apply {
            rvTasks.visibility = if (tasks.isEmpty()) View.GONE else View.VISIBLE
            emptyListContainer.visibility = if (tasks.isEmpty()) View.VISIBLE else View.GONE
            if (tasks.isEmpty()) emptyListAnimation.playAnimation() else emptyListAnimation.pauseAnimation()
        }
        taskAdapter.submitList(tasks)
    }

    private fun showCheckInBottomSheet(
        itemId: Int,
        acCode: String?,
        location: String?,
        detail: String?,
        area: String?,
        floor: String?
    ) {
        AcCheckInBottomSheet(this, itemId, acCode, location, detail, area, floor)
            .apply { setOnCheckInListener(this@AcTaskListActivity) }
            .show()
    }

    private fun navigateToSession(logId: Int?, itemId: Int?) {
        val intent = Intent(this, AcSessionActivity::class.java).apply {
            logId?.let { putExtra("LOG_ID", it) }
            itemId?.let { putExtra("ITEM_ID", it) }
        }
        startActivity(intent)
    }

    /**
     * Same 300ms fade as the scroll-to-top button on the submission list. Kept short by
     * letting withEndAction carry the final visibility instead of tracking an
     * "is animating" flag: animate().cancel() drops the pending end action, so a fade
     * reversed mid-flight can't leave the button stuck in the wrong state.
     */
    private fun View.fade(show: Boolean) {
        if (show == isVisible) return
        animate().cancel()
        if (show) {
            alpha = 0f
            isVisible = true
        }
        animate()
            .alpha(if (show) 1f else 0f)
            .setDuration(300)
            .withEndAction { isVisible = show }
            .start()
    }
}
