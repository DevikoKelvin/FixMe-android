package com.erela.fixme.helpers.api

import com.erela.fixme.objects.CategoryListResponse
import com.erela.fixme.objects.CreationResponse
import com.erela.fixme.objects.DepartmentListResponse
import com.erela.fixme.objects.GenericSimpleResponse
import com.erela.fixme.objects.InboxResponse
import com.erela.fixme.objects.LoginResponse
import com.erela.fixme.objects.MaterialListResponse
import com.erela.fixme.objects.SubDepartmentListResponse
import com.erela.fixme.objects.SubmissionDetailResponse
import com.erela.fixme.objects.SubmissionListResponse
import com.erela.fixme.objects.SubmissionProgressResponse
import com.erela.fixme.objects.SubmissionTrialResponse
import com.erela.fixme.objects.SupervisorTechnicianListResponse
import com.erela.fixme.objects.UpdateCheckResponse
import com.erela.fixme.objects.ac.AcCheckInResponse
import com.erela.fixme.objects.ac.AcScanResponse
import com.erela.fixme.objects.ac.AcSimpleResponse
import com.erela.fixme.objects.ac.AcTaskListResponse
import com.erela.fixme.objects.laundry.LaundryActionResponse
import com.erela.fixme.objects.laundry.LaundryAddItemsRequest
import com.erela.fixme.objects.laundry.LaundryArrivalResponse
import com.erela.fixme.objects.laundry.LaundryArrivalsResponse
import com.erela.fixme.objects.laundry.LaundryBatchDetailResponse
import com.erela.fixme.objects.laundry.LaundryBatchesResponse
import com.erela.fixme.objects.laundry.LaundryCheckInResponse
import com.erela.fixme.objects.laundry.LaundryCollectResponse
import com.erela.fixme.objects.laundry.LaundryCollectorsResponse
import com.erela.fixme.objects.laundry.LaundryConditionOutRequest
import com.erela.fixme.objects.laundry.LaundryHandoverMarkRequest
import com.erela.fixme.objects.laundry.LaundryHandoverMarkResponse
import com.erela.fixme.objects.laundry.LaundryHandoverQueueResponse
import com.erela.fixme.objects.laundry.LaundryHeldItemsResponse
import com.erela.fixme.objects.laundry.LaundryMyCheckInsResponse
import com.erela.fixme.objects.laundry.LaundryPickupRequest
import com.erela.fixme.objects.laundry.LaundryRetrieveRequest
import com.erela.fixme.objects.laundry.LaundryScanResponse
import com.erela.fixme.objects.laundry.LaundrySlipResponse
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.PartMap

interface GetEndpoint {
    @GET("checkUpdate")
    fun checkUpdate(
        @retrofit2.http.Query("channel") channel: String,
        @retrofit2.http.Query("version_name") versionName: String
    ): Call<UpdateCheckResponse>

    @FormUrlEncoded
    @POST("login")
    fun login(
        @Field("username") username: String,
        @Field("password") password: String,
        @Field("device_id") deviceId: String
    ): Call<LoginResponse>

    /**
     * Revokes the bearer token server-side and clears this account's fcm_token so a
     * logged-out device stops receiving push. user_id is still sent so the call also works
     * from a build talking to a server where the token fallback is still in place.
     */
    @FormUrlEncoded
    @POST("logout")
    fun logout(
        @Field("user_id") userId: Int
    ): Call<GenericSimpleResponse>

    @FormUrlEncoded
    @POST("updateFcmToken")
    fun updateFcmToken(
        @Field("user_id") userId: Int,
        @Field("token") token: String,
        // See FCMService.PUSH_LEVEL. Only honoured by the server for a signed-in (token) caller.
        @Field("push_level") pushLevel: Int
    ): Call<GenericSimpleResponse>

    @FormUrlEncoded
    @POST("changePassword")
    fun changePassword(
        @Field("user_id") userId: Int,
        @Field("old_password") oldPassword: String,
        @Field("new_password") newPassword: String,
    ): Call<GenericSimpleResponse>

    @FormUrlEncoded
    @POST("changeEmail")
    fun changeEmail(
        @Field("user_id") userId: Int,
        @Field("password") password: String,
        @Field("new_email") newEmail: String
    ): Call<GenericSimpleResponse>

    @FormUrlEncoded
    @POST("checkInbox")
    fun showInbox(
        @Field("user_id") userId: Int
    ): Call<List<InboxResponse>>

    @GET("getTargetDepartment")
    fun getDepartmentList(): Call<List<DepartmentListResponse>>

    @FormUrlEncoded
    @POST("getTargetSubDept")
    fun getSubDepartmentList(
        @Field("dept_name") deptName: String
    ): Call<List<SubDepartmentListResponse>>

    @GET("getDepartmentList")
    fun getDeptList(): Call<List<DepartmentListResponse>>

    @GET("getCategoryList")
    fun getCategoryList(): Call<CategoryListResponse>

    @FormUrlEncoded
    @POST("getMaterialList")
    fun getMaterialList(
        @Field("category_id") categoryId: Int
    ): Call<List<MaterialListResponse>>

    /** One page, filtered and searched on the server (infinite scroll). */
    @FormUrlEncoded
    @POST("reportList")
    fun getSubmissionListPage(
        @Field("user_id") userId: Int,
        @Field("department") department: String,
        @Field("page") page: Int,
        @Field("per_page") perPage: Int,
        @Field("status") status: Int,
        @Field("complexity") complexity: String,
        @Field("start_date") startDate: String,
        @Field("end_date") endDate: String,
        @Field("search") search: String
    ): Call<SubmissionListResponse>

    @FormUrlEncoded
    @POST("reportDetail")
    fun getSubmissionDetail(
        @Field("case_id") caseId: String,
        @Field("user_id") userId: Int
    ): Call<List<SubmissionDetailResponse>>

    @FormUrlEncoded
    @POST("getProgress")
    fun getSubmissionProgress(
        @Field("case_id") caseId: Int
    ): Call<SubmissionProgressResponse>

    @Multipart
    @POST("submitReport")
    fun submitSubmission(
        @PartMap submissionData: MutableMap<String, RequestBody>,
        @Part photo: List<MultipartBody.Part>
    ): Call<CreationResponse>

    @Multipart
    @POST("submitReport")
    fun submitSubmissionNoAttachment(
        @PartMap submissionData: MutableMap<String, RequestBody>
    ): Call<CreationResponse>

    @Multipart
    @POST("reportUpdate")
    fun updateSubmission(
        @PartMap submissionData: MutableMap<String, RequestBody>,
        @Part photo: List<MultipartBody.Part>
    ): Call<GenericSimpleResponse>

    @Multipart
    @POST("reportUpdate")
    fun updateSubmissionNoAttachment(
        @PartMap submissionData: MutableMap<String, RequestBody>
    ): Call<GenericSimpleResponse>

    @FormUrlEncoded
    @POST("cancelReport")
    fun cancelSubmission(
        @Field("user_id") userId: Int,
        @Field("case_id") caseId: Int,
        @Field("description") description: String
    ): Call<GenericSimpleResponse>

    @FormUrlEncoded
    @POST("getSpv")
    fun getSupervisorList(
        @Field("case_id") caseId: Int,
        @Field("dept_id") deptId: Int
    ): Call<SupervisorTechnicianListResponse>

    @FormUrlEncoded
    @POST("getTechnician")
    fun getTechnicianList(
        @Field("case_id") caseId: Int
    ): Call<SupervisorTechnicianListResponse>

    @Multipart
    @POST("statusApproveReportManager")
    fun approveReportManagerSubmission(
        @PartMap data: MutableMap<String, RequestBody>
    ): Call<GenericSimpleResponse>

    @Multipart
    @POST("statusApproveTargetManager")
    fun approveTargetManagerSubmission(
        @PartMap data: MutableMap<String, RequestBody>
    ): Call<GenericSimpleResponse>

    @FormUrlEncoded
    @POST("statusReject")
    fun rejectSubmission(
        @Field("user_id") userId: Int,
        @Field("case_id") caseId: Int,
        @Field("description") description: String
    ): Call<GenericSimpleResponse>

    @Multipart
    @POST("updateAssignedSpv")
    fun editApprovals(
        @PartMap data: MutableMap<String, RequestBody>
    ): Call<GenericSimpleResponse>

    @Multipart
    @POST("setupTechnician")
    fun deployTechnicians(
        @PartMap data: MutableMap<String, RequestBody>
    ): Call<GenericSimpleResponse>

    @Multipart
    @POST("updateAssignedTech")
    fun editTechnicians(
        @PartMap data: MutableMap<String, RequestBody>
    ): Call<GenericSimpleResponse>

    @Multipart
    @POST("submitProgress")
    fun createProgress(
        @PartMap data: MutableMap<String, RequestBody>
    ): Call<CreationResponse>

    @Multipart
    @POST("requestMaterialAdd")
    fun requestMaterialAdd(
        @PartMap data: MutableMap<String, RequestBody>
    ): Call<GenericSimpleResponse>

    @FormUrlEncoded
    @POST("deleteProgress")
    fun deleteProgress(
        @Field("progress_id") progressId: Int,
        @Field("user_id") userId: Int
    ): Call<GenericSimpleResponse>

    @Multipart
    @POST("updateProgress")
    fun editProgress(
        @PartMap data: MutableMap<String, RequestBody>
    ): Call<GenericSimpleResponse>

    @Multipart
    @POST("updateProgressMaterial")
    fun editMaterialProgress(
        @PartMap data: MutableMap<String, RequestBody>
    ): Call<GenericSimpleResponse>

    @Multipart
    @POST("progressDone")
    fun markProgressDone(
        @PartMap submissionData: MutableMap<String, RequestBody>,
        @Part photo: List<MultipartBody.Part>
    ): Call<GenericSimpleResponse>

    @FormUrlEncoded
    @POST("approveMaterialRequest")
    fun approveMaterialRequest(
        @Field("progress_id") progressId: Int,
        @Field("user_id") userId: Int
    ): Call<GenericSimpleResponse>

    @FormUrlEncoded
    @POST("statusHold")
    fun holdIssue(
        @Field("case_id") caseId: Int,
        @Field("user_id") userId: Int,
        @Field("description") description: String
    ): Call<GenericSimpleResponse>

    @FormUrlEncoded
    @POST("statusResume")
    fun resumeIssue(
        @Field("case_id") caseId: Int,
        @Field("user_id") userId: Int,
    ): Call<GenericSimpleResponse>

    @FormUrlEncoded
    @POST("updateCategoryComplexity")
    fun updateCategoryComplexity(
        @Field("user_id") userId: Int,
        @Field("case_id") caseId: Int,
        @Field("category") category: Int,
        @Field("complexity") complexity: String
    ): Call<GenericSimpleResponse>

    @FormUrlEncoded
    @POST("markReadyForTrial")
    fun markAsReadyForTrial(
        @Field("case_id") caseId: Int,
        @Field("user_id") userId: Int
    ): Call<GenericSimpleResponse>

    @FormUrlEncoded
    @POST("getTrial")
    fun getTrial(
        @Field("case_id") caseId: Int
    ): Call<SubmissionTrialResponse>

    @FormUrlEncoded
    @POST("startTrial")
    fun startTrial(
        @Field("case_id") caseId: Int,
        @Field("user_id") userId: Int
    ): Call<GenericSimpleResponse>

    @FormUrlEncoded
    @POST("reportTrial")
    fun reportTrial(
        @Field("case_id") caseId: Int,
        @Field("user_id") userId: Int,
        @Field("status") status: Int,
        @Field("description") description: String
    ): Call<CreationResponse>

    @FormUrlEncoded
    @POST("markIssueAsDone")
    fun markIssueDone(
        @Field("case_id") caseId: Int,
        @Field("user_id") userId: Int
    ): Call<GenericSimpleResponse>
    // ---------------------------------------------------------------------------------------
    // Smart Wash counter check-in.
    //
    // THESE ALL REQUIRE THE BEARER TOKEN, and they are the only apimobile routes that do. The
    // rest of the group has no auth:sanctum so released 1.4.0f keeps working, which means a body
    // `user_id` is the identity there. For check-in that would undo the server's guard - the
    // deliverer is the CALLER, never the body - so the routes ask for the token this app's
    // InitAPI interceptor already sends. `user_id` is therefore NOT a parameter here: the server
    // overwrites it from the token, and passing it would only invite the belief that it matters.
    // ---------------------------------------------------------------------------------------
    /**
     * Is this token still good? 200 yes, 401 no — the status IS the answer.
     *
     * The only endpoint outside Smart Wash behind `auth:sanctum`, which is the point: the rest of
     * `apimobile` answers an unauthenticated caller rather than refusing them, so nothing else can
     * tell the splash screen that a session has died.
     */
    @POST("session")
    suspend fun session(): com.erela.fixme.objects.SessionResponse

    @FormUrlEncoded
    @POST("laundryArrive")
    suspend fun laundryArrive(
        @Field("counter_code") counterCode: String,
        @Field("lang") lang: String
    ): LaundryArrivalResponse

    @FormUrlEncoded
    @POST("laundryArrivals")
    suspend fun laundryArrivals(
        @Field("lang") lang: String
    ): LaundryArrivalsResponse

    /** JSON body: `items` is a list of objects, which form encoding cannot express cleanly. */
    @POST("laundryAddItems")
    suspend fun laundryAddItems(
        @Body request: LaundryAddItemsRequest
    ): LaundryCheckInResponse

    /** The courier's own screen: their department's batches, open ones first. */
    @FormUrlEncoded
    @POST("laundryMyBatches")
    suspend fun laundryMyBatches(
        @Field("lang") lang: String
    ): LaundryBatchesResponse

    /** One of those batches, with its garments. */
    @FormUrlEncoded
    @POST("laundryBatch")
    suspend fun laundryBatch(
        @Field("id_trx") idTrx: Int,
        @Field("lang") lang: String
    ): LaundryBatchDetailResponse

    /**
     * Collect, by scanning the counter sticker.
     *
     * NO ITEM LIST: the server derives what this department may take, so nothing the phone sends
     * can name somebody else's garment.
     */
    @FormUrlEncoded
    @POST("laundryCollect")
    suspend fun laundryCollect(
        @Field("counter_code") counterCode: String,
        @Field("id_trx") idTrx: Int,
        @Field("lang") lang: String
    ): LaundryCollectResponse

    /** The operator's side of collection: batches waiting to be handed back. */
    @FormUrlEncoded
    @POST("laundryHandoverQueue")
    suspend fun laundryHandoverQueue(
        @Field("lang") lang: String
    ): LaundryHandoverQueueResponse

    /**
     * The operator checks the bundle back out and marks it ready to hand over.
     *
     * JSON body: `qr_codes` is a list, which form encoding cannot express cleanly.
     */
    @POST("laundryHandoverMark")
    suspend fun laundryHandoverMark(
        @Body request: LaundryHandoverMarkRequest
    ): LaundryHandoverMarkResponse
    // ── The counter's process actions, ported from the Compose app on 17 Sep 2026 ─────────
    //
    // Every one of these lands on the same server service the web screens call, so a rule changed
    // in one place changes for all three clients. The app's job is the screen, not the rules.
    /**
     * Bundles banked but not yet collectable - the middle of the counter's day.
     *
     * Between `laundryArrivals` (nothing scanned yet) and `laundryHandoverQueue` (ready to go
     * back) there was nothing, and a bundle in that gap showed on no mobile list at all.
     */
    @FormUrlEncoded
    @POST("laundryActiveQueue")
    suspend fun laundryActiveQueue(
        @Field("lang") lang: String
    ): LaundryArrivalsResponse

    /** Any batch, for the counter - not `laundryBatch`, whose department test is the courier's. */
    @FormUrlEncoded
    @POST("laundryCounterBatch")
    suspend fun laundryCounterBatch(
        @Field("id_trx") idTrx: Int,
        @Field("lang") lang: String
    ): LaundryBatchDetailResponse

    /** One garment verified on the way in. */
    @FormUrlEncoded
    @POST("laundryVerify")
    suspend fun laundryVerify(
        @Field("id_trx") idTrx: Int,
        @Field("qr_code") qrCode: String,
        @Field("condition_in") conditionIn: String,
        @Field("note") note: String?,
        @Field("lang") lang: String
    ): LaundryActionResponse

    /** Accept the handover. Supervisor only - the server refuses anybody else. */
    @FormUrlEncoded
    @POST("laundryAccept")
    suspend fun laundryAccept(
        @Field("id_trx") idTrx: Int,
        @Field("override") override: Boolean,
        @Field("override_reason") overrideReason: String?,
        @Field("lang") lang: String
    ): LaundryActionResponse

    /** What the counter is holding for other departments [T-02]. */
    @FormUrlEncoded
    @POST("laundryHeldItems")
    suspend fun laundryHeldItems(
        @Field("lang") lang: String
    ): LaundryHeldItemsResponse

    /** Hand held garments back on their own `pengembalian` note. */
    @POST("laundryRetrieve")
    suspend fun laundryRetrieve(
        @Body body: LaundryRetrieveRequest
    ): LaundryActionResponse

    /** Send the hand-over back, with a mandatory reason. Supervisor only. */
    @FormUrlEncoded
    @POST("laundryReject")
    suspend fun laundryReject(
        @Field("id_trx") idTrx: Int,
        @Field("reason") reason: String,
        @Field("lang") lang: String
    ): LaundryActionResponse

    /** Start the wash. The moment the department lead time is measured from. */
    @FormUrlEncoded
    @POST("laundryWashStart")
    suspend fun laundryWashStart(
        @Field("id_trx") idTrx: Int,
        @Field("lang") lang: String
    ): LaundryActionResponse

    /** What came out of the machine, for one garment or a selection. */
    @POST("laundryConditionOut")
    suspend fun laundryConditionOut(
        @Body request: LaundryConditionOutRequest
    ): LaundryActionResponse

    /** Sign the batch off as collectable. Supervisor only. */
    @FormUrlEncoded
    @POST("laundryReady")
    suspend fun laundryReady(
        @Field("id_trx") idTrx: Int,
        @Field("lang") lang: String
    ): LaundryActionResponse

    /** Who may sign for this batch. */
    @FormUrlEncoded
    @POST("laundryCollectors")
    suspend fun laundryCollectors(
        @Field("id_trx") idTrx: Int,
        @Field("lang") lang: String
    ): LaundryCollectorsResponse

    /** The counter hands the batch over, to somebody it names. */
    @POST("laundryPickup")
    suspend fun laundryPickup(
        @Body request: LaundryPickupRequest
    ): LaundryActionResponse

    /** Finished batches, optionally within a date range. Same row shape as the other lists. */
    @FormUrlEncoded
    @POST("laundryHistory")
    suspend fun laundryHistory(
        @Field("from") from: String?,
        @Field("to") to: String?,
        @Field("lang") lang: String
    ): LaundryArrivalsResponse

    /**
     * The slip, as lines of text for a thermal printer.
     *
     * ASKING FOR IT IS PRINTING IT. The server logs the print on this call and refuses a second
     * one without a reason, exactly as the web does - so this is not called to preview anything.
     */
    @FormUrlEncoded
    @POST("laundrySlip")
    suspend fun laundrySlip(
        @Field("id_trx") idTrx: Int,
        @Field("out") out: String?,
        @Field("reason") reason: String?,
        @Field("cols") cols: Int,
        @Field("lang") lang: String
    ): LaundrySlipResponse

    @FormUrlEncoded
    @POST("laundryScan")
    suspend fun laundryScan(
        @Field("qr_code") qrCode: String,
        @Field("lang") lang: String
    ): LaundryScanResponse

    @FormUrlEncoded
    @POST("laundryMyCheckIns")
    suspend fun laundryMyCheckIns(
        @Field("lang") lang: String
    ): LaundryMyCheckInsResponse

    @FormUrlEncoded
    @POST("acScan")
    suspend fun acScan(
        @Field("ac_code") acCode: String,
        @Field("user_id") userId: Int,
        @Field("lang") lang: String
    ): AcScanResponse

    @FormUrlEncoded
    @POST("acCheckIn")
    suspend fun acCheckIn(
        @Field("item_id") itemId: Int,
        @Field("user_id") userId: Int,
        @Field("lat") lat: Double? = null,
        @Field("lng") lng: Double? = null,
        @Field("lang") lang: String = "id"
    ): AcCheckInResponse

    @FormUrlEncoded
    @POST("acAddTechnician")
    suspend fun acAddTechnician(
        @Field("log_id") logId: Int,
        @Field("user_id") userId: Int,
        @Field("lang") lang: String
    ): AcSimpleResponse

    @FormUrlEncoded
    @POST("acRemoveTechnician")
    suspend fun acRemoveTechnician(
        @Field("log_id") logId: Int,
        @Field("user_id") userId: Int,
        @Field("lang") lang: String
    ): AcSimpleResponse

    @Multipart
    @POST("acCheckOut")
    suspend fun acCheckOut(
        @Part("log_id") logId: RequestBody,
        @Part("user_id") userId: RequestBody,
        @Part("ac_condition") acCondition: RequestBody,
        @Part photo: MultipartBody.Part,
        // Room PIC signing as witness that the maintenance happened. Nullable so a build without
        // the signature pad still checks out - the server validates both as optional for the same
        // reason, until the forced app update has gone out.
        @Part("witness_name") witnessName: RequestBody?,
        @Part witnessSignature: MultipartBody.Part?,
        @Part("findings") findings: RequestBody?,
        @Part("actions_taken") actionsTaken: RequestBody?,
        @Part("lat") lat: RequestBody?,
        @Part("lng") lng: RequestBody?,
        @Part("lang") lang: RequestBody?
    ): AcSimpleResponse

    @FormUrlEncoded
    @POST("acTaskList")
    suspend fun acTaskList(
        @Field("user_id") userId: Int,
        @Field("lang") lang: String
    ): AcTaskListResponse

    @FormUrlEncoded
    @POST("acGetTechnicians")
    fun acGetTechnicians(
        @Field("user_id") userId: Int,
        @Field("lang") lang: String
    ): Call<SupervisorTechnicianListResponse>

    @FormUrlEncoded
    @POST("acSessionParticipants")
    suspend fun acSessionParticipants(
        @Field("log_id") logId: Int,
        @Field("user_id") userId: Int,
        @Field("lang") lang: String
    ): SupervisorTechnicianListResponse
}