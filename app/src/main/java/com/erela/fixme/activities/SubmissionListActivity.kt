package com.erela.fixme.activities

import android.animation.Animator
import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.util.Log
import android.view.Menu
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.erela.fixme.R
import com.erela.fixme.adapters.recycler_view.SubmissionRvAdapter
import com.erela.fixme.bottom_sheets.SubmissionListFilterBottomSheet
import com.erela.fixme.custom_views.CustomToast
import com.erela.fixme.databinding.ActivitySubmissionListBinding
import com.erela.fixme.helpers.UserDataHelper
import com.erela.fixme.helpers.api.InitAPI
import com.erela.fixme.helpers.enableEdgeToEdgeOpaqueNav
import com.erela.fixme.objects.DataItem
import com.erela.fixme.objects.DepartmentListResponse
import com.erela.fixme.objects.SubmissionListResponse
import com.erela.fixme.objects.UserData
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class SubmissionListActivity : AppCompatActivity(), SubmissionRvAdapter.OnSubmissionClickListener {
    companion object {
        private const val PAGE_SIZE = 20
    }

    private val binding: ActivitySubmissionListBinding by lazy {
        ActivitySubmissionListBinding.inflate(layoutInflater)
    }
    private val userData: UserData by lazy {
        UserDataHelper(this@SubmissionListActivity).getUserData()
    }
    private lateinit var adapter: SubmissionRvAdapter
    private var selectedFilter = SubmissionListFilterBottomSheet.ON_PROGRESS
    // What the list is filtered by; the sheet reports it apart from its own selection.
    private var appliedFilter = SubmissionListFilterBottomSheet.ON_PROGRESS
    private var startDate = run {
        val cal = Calendar.getInstance()
        cal.set(Calendar.DAY_OF_MONTH, 1)
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(cal.time)
    }
    private var endDate = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(
        Calendar.getInstance().time
    )
    private var selectedComplexity = "All"
    private var selectedDepartment: String = ""
    private var submissionArrayList: ArrayList<DataItem?>? = ArrayList()
    private var isScrollToTopButtonAnimating = false

    // Infinite scroll: the server filters and pages (reportList with `page`), the phone appends.
    private var currentPage = 0
    private var hasMore = false
    private var pageCall: Call<SubmissionListResponse>? = null
    private var searchQuery = ""
    private val searchHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val runSearch = Runnable { getSubmissionList() }

    @SuppressLint("NotifyDataSetChanged")
    private val activityResultLauncher: ActivityResultLauncher<Intent> = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (it.resultCode == RESULT_OK) {
            submissionArrayList?.clear()
            adapter.notifyDataSetChanged()
            binding.rvSubmission.setItemViewCacheSize(submissionArrayList?.size ?: 0)
            getSubmissionList()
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

        init()
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        val searchItem = menu.findItem(R.id.action_search)
        searchItem?.isVisible = selectedDepartment.isNotEmpty()
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.submission_list_menu, menu)
        val searchItem = menu.findItem(R.id.action_search)
        val searchView = searchItem.actionView as SearchView
        searchView.maxWidth = Int.MAX_VALUE
        searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                return false
            }

            override fun onQueryTextChange(newText: String?): Boolean {
                // Wait for a pause in typing, then ask the server: one request per search.
                searchQuery = newText?.trim().orEmpty()
                searchHandler.removeCallbacks(runSearch)
                searchHandler.postDelayed(runSearch, 400)
                return false
            }
        })
        return true
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun init() {
        binding.apply {
            setSupportActionBar(toolBar)
            supportActionBar?.setDisplayShowTitleEnabled(false)

            toolBar.setNavigationOnClickListener {
                onBackPressedDispatcher.onBackPressed()
            }

            adapter = SubmissionRvAdapter(
                this@SubmissionListActivity,
                submissionArrayList
            ).also {
                it.onSubmissionClickListener(
                    this@SubmissionListActivity
                )
            }
            rvSubmission.layoutManager =
                LinearLayoutManager(applicationContext)
            rvSubmission.adapter = adapter
            rvSubmission.setItemViewCacheSize(submissionArrayList?.size ?: 0)

            rvSubmission.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    super.onScrolled(recyclerView, dx, dy)
                    val lm = recyclerView.layoutManager as LinearLayoutManager
                    if (dy > 0 && hasMore && pageCall == null &&
                        lm.findLastVisibleItemPosition() >= adapter.itemCount - 5
                    ) loadPage(currentPage + 1)
                    // Only update if not currently animating to prevent race conditions
                    if (!isScrollToTopButtonAnimating) {
                        val layoutManager = recyclerView.layoutManager as LinearLayoutManager
                        val firstVisibleItemPosition = layoutManager.findFirstVisibleItemPosition()
                        if (firstVisibleItemPosition > 0) {
                            if (!scrollToTopButton.isVisible)
                                showScrollToTopButton()
                        } else {
                            if (scrollToTopButton.isVisible)
                                hideScrollToTopButton()
                        }
                    }
                }
            })

            scrollToTopButton.setOnClickListener {
                rvSubmission.smoothScrollToPosition(0)
            }

            swipeRefresh.setOnRefreshListener {
                getSubmissionList()
                swipeRefresh.isRefreshing = false
            }

            loadingManager(true)
            try {
                InitAPI.getEndpoint.getDeptList()
                    .enqueue(object : Callback<List<DepartmentListResponse>> {
                        override fun onResponse(
                            call: Call<List<DepartmentListResponse>>,
                            response: Response<List<DepartmentListResponse>>
                        ) {
                            loadingManager(false)
                            if (response.isSuccessful) {
                                if (response.body() != null) {
                                    val data: ArrayList<String> = ArrayList()
                                    data.add(
                                        if (getString(R.string.lang) == "in")
                                            "Pilih Departemen"
                                        else
                                            "Select Department"
                                    )
                                    for (i in response.body()!!.indices) {
                                        data.add(
                                            response.body()!![i].deptName.toString()
                                        )
                                    }
                                    val dropdownAdapter = ArrayAdapter(
                                        this@SubmissionListActivity,
                                        R.layout.general_dropdown_item,
                                        R.id.dropdownItemText,
                                        data.distinct()
                                    )
                                    departmentDropdown.adapter = dropdownAdapter
                                    departmentDropdown.onItemSelectedListener =
                                        object : AdapterView.OnItemSelectedListener {
                                            override fun onItemSelected(
                                                parent: AdapterView<*>?,
                                                view: View?,
                                                position: Int,
                                                id: Long
                                            ) {
                                                selectedDepartment = if (position == 0)
                                                    ""
                                                else
                                                    data.distinct()[position]
                                                invalidateOptionsMenu()
                                                if (selectedDepartment == "") {
                                                    filterListButton.visibility = View.GONE
                                                    rvSubmission.visibility = View.VISIBLE
                                                    emptyListContainer.visibility = View.GONE
                                                }
                                                submissionArrayList?.clear()
                                                adapter.notifyDataSetChanged()
                                                rvSubmission.setItemViewCacheSize(
                                                    submissionArrayList?.size ?: 0
                                                )
                                                getSubmissionList()
                                            }

                                            override fun onNothingSelected(p0: AdapterView<*>?) {}
                                        }
                                }
                            } else {
                                CustomToast.getInstance(applicationContext)
                                    .setMessage(
                                        if (getString(R.string.lang) == "in")
                                            "Terjadi kesalahan, silakan coba lagi."
                                        else
                                            "Something went wrong, please try again."
                                    )
                                    .setFontColor(
                                        ContextCompat.getColor(
                                            this@SubmissionListActivity,
                                            R.color.custom_toast_font_failed
                                        )
                                    )
                                    .setBackgroundColor(
                                        ContextCompat.getColor(
                                            this@SubmissionListActivity,
                                            R.color.custom_toast_background_failed
                                        )
                                    ).show()
                                Log.e("ERROR", response.message())
                                finish()
                            }
                        }

                        override fun onFailure(
                            call: Call<List<DepartmentListResponse>>,
                            throwable: Throwable
                        ) {
                            Log.e("ERROR", throwable.toString())
                            loadingManager(false)
                            CustomToast.getInstance(applicationContext)
                                .setMessage(
                                    if (getString(R.string.lang) == "in")
                                        "Terjadi kesalahan, silakan coba lagi."
                                    else
                                        "Something went wrong, please try again."
                                )
                                .setFontColor(
                                    ContextCompat.getColor(
                                        this@SubmissionListActivity,
                                        R.color.custom_toast_font_failed
                                    )
                                )
                                .setBackgroundColor(
                                    ContextCompat.getColor(
                                        this@SubmissionListActivity,
                                        R.color.custom_toast_background_failed
                                    )
                                ).show()
                            throwable.printStackTrace()
                            finish()
                        }
                    })
            } catch (exception: Exception) {
                loadingManager(false)
                CustomToast.getInstance(applicationContext)
                    .setMessage(
                        if (getString(R.string.lang) == "in")
                            "Terjadi kesalahan, silakan coba lagi."
                        else
                            "Something went wrong, please try again."
                    )
                    .setFontColor(
                        ContextCompat.getColor(
                            this@SubmissionListActivity,
                            R.color.custom_toast_font_failed
                        )
                    )
                    .setBackgroundColor(
                        ContextCompat.getColor(
                            this@SubmissionListActivity,
                            R.color.custom_toast_background_failed
                        )
                    ).show()
                Log.e("ERROR", exception.toString())
                exception.printStackTrace()
            }
        }
    }

    /** Start the list again from page 1 with the current department, filter and search. */
    @SuppressLint("NotifyDataSetChanged")
    private fun getSubmissionList() {
        pageCall?.cancel()
        pageCall = null
        currentPage = 0
        hasMore = false
        submissionArrayList?.clear()
        adapter.notifyDataSetChanged()
        binding.apply {
            emptyListContainer.visibility = View.GONE
            if (selectedDepartment == "") {
                filterListButton.visibility = View.GONE
                rvSubmission.visibility = View.VISIBLE
                loadingManager(false)
                return
            }
            filterListButton.visibility = View.VISIBLE
            filterListButton.setOnClickListener { openFilterSheet() }
            updateFilterLabel(appliedFilter, selectedComplexity)
        }
        loadPage(1)
    }

    private fun openFilterSheet() {
        val bottomSheet = SubmissionListFilterBottomSheet(
            this@SubmissionListActivity,
            selectedFilter,
            startDate,
            endDate,
            selectedComplexity,
            supportFragmentManager
        ).also {
            it.setOnFilterListener(object : SubmissionListFilterBottomSheet.OnFilterListener {
                override fun onFilter(
                    filter: Int,
                    selectedFilter: Int,
                    startDate: String,
                    endDate: String,
                    selectedComplexity: String
                ) {
                    this@SubmissionListActivity.startDate = startDate
                    this@SubmissionListActivity.endDate = endDate
                    this@SubmissionListActivity.appliedFilter = filter
                    this@SubmissionListActivity.selectedFilter = selectedFilter
                    this@SubmissionListActivity.selectedComplexity = selectedComplexity
                    getSubmissionList()
                }
            })
        }
        if (bottomSheet.window != null) bottomSheet.show()
    }

    private fun loadPage(page: Int) {
        if (page == 1) loadingManager(true) else binding.nextPageLoading.visibility = View.VISIBLE
        val call = InitAPI.getEndpoint.getSubmissionListPage(
            userData.id, selectedDepartment, page, PAGE_SIZE, appliedFilter,
            selectedComplexity, startDate, endDate, searchQuery
        )
        pageCall = call
        call.enqueue(object : Callback<SubmissionListResponse> {
            override fun onResponse(
                call: Call<SubmissionListResponse>,
                response: Response<SubmissionListResponse>
            ) {
                if (call.isCanceled || call !== pageCall) return
                pageCall = null
                loadingManager(false)
                binding.nextPageLoading.visibility = View.GONE
                val body = response.body()
                if (!response.isSuccessful || body == null) {
                    Log.e("ERROR", response.message())
                    showLoadError()
                    return
                }
                val start = submissionArrayList?.size ?: 0
                val items = body.data.orEmpty()
                submissionArrayList?.addAll(items)
                adapter.notifyItemRangeInserted(start, items.size)
                currentPage = page
                hasMore = body.hasMore == true
                showEmptyStateIfNeeded()
            }

            override fun onFailure(call: Call<SubmissionListResponse>, throwable: Throwable) {
                if (call.isCanceled || call !== pageCall) return
                pageCall = null
                loadingManager(false)
                binding.nextPageLoading.visibility = View.GONE
                throwable.printStackTrace()
                showLoadError()
            }
        })
    }

    private fun showEmptyStateIfNeeded() {
        binding.apply {
            val empty = (submissionArrayList?.size ?: 0) == 0
            rvSubmission.visibility = if (empty) View.GONE else View.VISIBLE
            emptyListContainer.visibility = if (empty) View.VISIBLE else View.GONE
            if (empty) emptyListAnimation.playAnimation()
        }
    }

    private fun showLoadError() {
        CustomToast.getInstance(applicationContext)
            .setMessage(
                if (getString(R.string.lang) == "in")
                    "Terjadi kesalahan, silakan coba lagi."
                else
                    "Something went wrong, please try again."
            )
            .setFontColor(
                ContextCompat.getColor(
                    this@SubmissionListActivity,
                    R.color.custom_toast_font_failed
                )
            )
            .setBackgroundColor(
                ContextCompat.getColor(
                    this@SubmissionListActivity,
                    R.color.custom_toast_background_failed
                )
            ).show()
    }

    @SuppressLint("SetTextI18n")
    private fun updateFilterLabel(filter: Int, complexity: String) {
        binding.apply {
            val filterText = SpannableStringBuilder()
            with(filterByText) {
                when (filter) {
                    -2 -> {
                        filterText.append(
                            if (getString(R.string.lang) == "in")
                                "Semua (Selesai)"
                            else
                                "All (Finished)"
                        )
                        setTextColor(getColor(R.color.ink))
                    }

                    -1 -> {
                        filterText.append(
                            if (getString(R.string.lang) == "in")
                                "Semua (Belum Selesai)"
                            else
                                "All (Unfinished)"
                        )
                        setTextColor(getColor(R.color.ink))
                    }

                    100 -> {
                        filterText.append(
                            if (getString(R.string.lang) == "in")
                                "Semua Kasus"
                            else
                                "All Case"
                        )
                        setTextColor(getColor(R.color.ink))
                    }

                    0 -> {
                        filterText.append("Rejected")
                        setTextColor(getColor(R.color.status_rejected))
                    }

                    1 -> {
                        filterText.append("Pending")
                        setTextColor(getColor(R.color.status_pending))
                    }

                    11 -> {
                        filterText.append("Waiting")
                        setTextColor(getColor(R.color.status_waiting))
                    }

                    2 -> {
                        filterText.append("Approved")
                        setTextColor(getColor(R.color.status_approved))
                    }

                    22 -> {
                        filterText.append("Hold")
                        setTextColor(getColor(R.color.status_hold))
                    }

                    3 -> {
                        filterText.append("On Progress")
                        setTextColor(getColor(R.color.status_on_progress))
                    }

                    30 -> {
                        filterText.append("Progress Done")
                        setTextColor(getColor(R.color.status_progress_done))
                    }

                    31 -> {
                        filterText.append("On Trial")
                        setTextColor(getColor(R.color.status_on_trial))
                    }

                    4 -> {
                        filterText.append("Done")
                        setTextColor(getColor(R.color.status_done))
                    }

                    5 -> {
                        filterText.append("Canceled")
                        setTextColor(getColor(R.color.custom_toast_font_failed))
                    }
                }
                val complexityText = when (complexity) {
                    "Low" -> if (getString(R.string.lang) == "in") " (Rendah)" else " (Low)"
                    "Middle" -> if (getString(R.string.lang) == "in") " (Menengah)" else " (Middle)"
                    "High" -> if (getString(R.string.lang) == "in") " (Tinggi)" else " (High)"
                    else -> if (getString(R.string.lang) == "in") " (Semua)" else " (All)"
                }
                val startIndexOfComplexity = filterText.length
                filterText.append(complexityText)
                val endIndexOfComplexity = filterText.length
                val complexityColor = when (complexity) {
                    "Low" -> ContextCompat.getColor(
                        context,
                        R.color.custom_toast_font_success
                    )

                    "Middle" -> ContextCompat.getColor(
                        context,
                        R.color.custom_toast_font_warning
                    )

                    "High" -> ContextCompat.getColor(
                        context,
                        R.color.custom_toast_font_failed
                    )

                    else -> ContextCompat.getColor(context, R.color.ink)
                }

                filterText.setSpan(
                    ForegroundColorSpan(complexityColor),
                    startIndexOfComplexity,
                    endIndexOfComplexity,
                    Spannable.SPAN_INCLUSIVE_INCLUSIVE
                )

                text = filterText
            }
        }
    }

    override fun onDestroy() {
        searchHandler.removeCallbacks(runSearch)
        pageCall?.cancel()
        super.onDestroy()
    }

    override fun onSubmissionClick(data: DataItem?) {
        activityResultLauncher.launch(
            SubmissionDetailActivity.initiate(
                this@SubmissionListActivity,
                data?.caseId.toString()
            )
        )
    }

    private fun loadingManager(isLoading: Boolean) {
        binding.apply {
            if (isLoading) {
                shimmerLayout.apply {
                    visibility = View.VISIBLE
                    startShimmer()
                }
            } else {
                shimmerLayout.apply {
                    stopShimmer()
                    visibility = View.GONE
                }
            }
        }
    }

    private fun showScrollToTopButton() {
        binding.apply {
            if (!scrollToTopButton.isVisible) {
                // Cancel any existing animation
                scrollToTopButton.animate().cancel()
                isScrollToTopButtonAnimating = true

                scrollToTopButton.visibility = View.VISIBLE
                scrollToTopButton.alpha = 0f
                scrollToTopButton.animate()
                    .alpha(1f)
                    .setDuration(300)
                    .setListener(object : Animator.AnimatorListener {
                        override fun onAnimationStart(animation: Animator) {}
                        override fun onAnimationEnd(animation: Animator) {
                            isScrollToTopButtonAnimating = false
                        }

                        override fun onAnimationCancel(animation: Animator) {
                            isScrollToTopButtonAnimating = false
                        }

                        override fun onAnimationRepeat(animation: Animator) {}
                    })
                    .start()
            }
        }
    }

    private fun hideScrollToTopButton() {
        binding.apply {
            if (scrollToTopButton.isVisible) {
                // Cancel any existing animation
                scrollToTopButton.animate().cancel()
                isScrollToTopButtonAnimating = true

                scrollToTopButton.animate()
                    .alpha(0f)
                    .setDuration(300)
                    .setListener(object : Animator.AnimatorListener {
                        override fun onAnimationStart(animation: Animator) {}
                        override fun onAnimationEnd(animation: Animator) {
                            scrollToTopButton.visibility = View.GONE
                            isScrollToTopButtonAnimating = false
                        }

                        override fun onAnimationCancel(animation: Animator) {
                            isScrollToTopButtonAnimating = false
                        }

                        override fun onAnimationRepeat(animation: Animator) {}
                    })
                    .start()
            }
        }
    }
}