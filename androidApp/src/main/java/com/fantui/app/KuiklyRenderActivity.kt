package com.fantui.app

import android.animation.ValueAnimator
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Outline
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.animation.doOnEnd
import androidx.core.app.ActivityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import com.tencent.kuikly.core.render.android.IKuiklyRenderExport
import com.tencent.kuikly.core.render.android.adapter.KuiklyRenderAdapterManager
import com.tencent.kuikly.core.render.android.css.ktx.toMap
import com.tencent.kuikly.core.render.android.expand.KuiklyRenderViewBaseDelegatorDelegate
import com.tencent.kuikly.core.render.android.expand.KuiklyRenderViewBaseDelegator
import com.fantui.app.adapter.KRColorParserAdapter
import com.fantui.app.adapter.KRFontAdapter
import com.fantui.app.adapter.KRImageAdapter
import com.fantui.app.adapter.KRLogAdapter
import com.fantui.app.adapter.KRRouterAdapter
import com.fantui.app.adapter.KRThreadAdapter
import com.fantui.app.adapter.KRUncaughtExceptionHandlerAdapter
import com.fantui.app.module.KRBridgeModule
import com.fantui.app.module.KRShareModule
import org.json.JSONObject
import java.io.File

class KuiklyRenderActivity : AppCompatActivity(), KuiklyRenderViewBaseDelegatorDelegate {

    private lateinit var hrContainerView: ViewGroup
    private lateinit var loadingView: View
    private lateinit var errorView: View

    private var kuiklyRenderViewDelegator: KuiklyRenderViewBaseDelegator? = null
    private var homeTab = HomeTab.MODELS
    private var recentConversations: RecentConversationsView? = null
    private var videoReverseLoading: AccountProgressLayer? = null
    private var directoryHost: AgentDrawerHost? = null
    private var agentPage: AgentHomePageView? = null
    private var modelsPage: ModelsPageView? = null
    private var glassNavigation: LiquidGlassNavigation? = null
    private var resumed = false
    private var launchArtworkVisible = false
    private val themeSweepState by lazy { ViewModelProvider(this)[ThemeSweepState::class.java] }
    private var switchingTheme = false
    private var modalBackdropPressed = false
    private var creationChooserVisible = false
    private var modalBackdropProgress = 0f
    private var modalBackdropMotion: ValueAnimator? = null
    private var profileNavigation: ProfileSubpageNavigation? = null
    private var pendingPermissionRequest: PendingPermissionRequest? = null
    private val permissionPrompt = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        val pending = pendingPermissionRequest
        pendingPermissionRequest = null
        val editor = getSharedPreferences(PERMISSION_BLOCK_HISTORY, MODE_PRIVATE).edit()
        var blockedWithoutPrompt = false
        for ((permission, allowed) in results) {
            val canExplain = ActivityCompat.shouldShowRequestPermissionRationale(this, permission)
            if (allowed || canExplain) {
                editor.remove(permission)
            } else if (pending != null && (!pending.windowLostFocus || permission in pending.rationaleBefore)) {
                editor.putBoolean(permission, true)
                blockedWithoutPrompt = blockedWithoutPrompt || !pending.windowLostFocus
            }
        }
        editor.apply()
        recentConversations?.takeIf { it.visibility == View.VISIBLE }?.refresh()
        profileNavigation?.refreshPermissions()
        if (blockedWithoutPrompt && results.values.none { it }) pending?.openSettings?.invoke()
    }

    private var pendingInvitePoster: File? = null
    private val invitePosterPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val file = pendingInvitePoster
        pendingInvitePoster = null
        val destination = result.data?.data
        if (result.resultCode == RESULT_OK && file != null && destination != null) {
            val app = applicationContext
            Thread({
                val saved = runCatching { writePosterToUri(app, file, destination) }.isSuccess
                runOnUiThread {
                    Toast.makeText(app, if (saved) "海报已保存" else "海报保存失败，请重试", Toast.LENGTH_SHORT).show()
                }
            }, "invite-poster-document").start()
        }
    }

    private val pageName: String
        get() {
            val pn = intent.getStringExtra(KEY_PAGE_NAME) ?: ""
            return if (pn.isNotEmpty()) {
                return pn
            } else {
                "home"
            }
        }

    private var profileCenter: ProfileCenterView? = null
    private val messageInbox get() = (application as KRApplication).messageInbox
    private val updateMessageBadges: () -> Unit = {
        val count = messageInbox.unreadCount
        profileCenter?.setMessageUnread(count > 0)
        glassNavigation?.setProfileUnreadCount(count)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!PrivacyConsent.hasAccepted(this)) {
            startActivity(Intent(this, LaunchActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            })
            finish()
            return
        }
        messageInbox.observe(updateMessageBadges)
        AccountApi.onSignedOut(this) {
            messageInbox.clear()
            recentConversations?.takeIf { it.visibility == View.VISIBLE }?.refresh()
            val navigation = profileNavigation
            if (navigation?.hasOpenPage == true && (homeTab == HomeTab.PROFILE || navigation.selectedMembershipPlan != null)) {
                navigation.dispose()
                glassNavigation?.setRouteReveal(1f)
            }
            profileCenter?.showSignedOut()
            directoryHost?.closeImmediately()
            agentPage?.syncIdentity()
        }
        val notificationMessage = notificationMessageId().takeIf { savedInstanceState == null }
        homeTab = HomeTab.entries.firstOrNull { it != HomeTab.VIDEO && it.name == savedInstanceState?.getString(HOME_TAB_KEY) }
            ?: if (notificationMessage != null) HomeTab.PROFILE else HomeTab.MODELS
        pendingInvitePoster = savedInstanceState?.getString(INVITE_POSTER_FILE)?.let {
            File(File(cacheDir, "invite-posters"), it)
        }

        setupEdgeToEdge()
        val content = FrameLayout(this)
        val host = FrameLayout(this)
        if (pageName == "home") {
            var unregisterBack: (() -> Unit)? = null
            val drawer = AgentDrawerHost(this, content,
                canOpen = { homeTab == HomeTab.COURSES && profileNavigation?.hasOpenPage != true &&
                    !launchArtworkVisible && !creationChooserVisible && !switchingTheme },
                newConversation = { id -> agentPage?.newConversation(id) },
                agentTitle = { agentPage?.currentAgentTitle ?: "超级智能体" },
                showMore = { if (resumed && !isFinishing) agentPage?.showConversationOptions() },
                canStartSwipe = { x, y -> agentPage?.canStartDirectorySwipe(x, y) == true },
                onModalChanged = { open ->
                    glassNavigation?.setLiveGlassEnabled(!open)
                    if (open) unregisterBack = registerModalBack { directoryHost?.close() }
                    else { unregisterBack?.invoke(); unregisterBack = null }
                },
            )
            directoryHost = drawer
            host.addView(drawer)
        } else host.addView(content)
        setContentView(host)
        val artworkStartedAt = intent.getLongExtra(LAUNCH_ARTWORK_STARTED_AT, 0L)
        val artworkAge = SystemClock.uptimeMillis() - artworkStartedAt
        if (savedInstanceState == null && pageName == "home" &&
            artworkStartedAt > 0L && artworkAge in 0 until LAUNCH_DURATION_MS
        ) {
            showLaunchArtwork(content, artworkStartedAt) { initializePage(host, content, savedInstanceState) }
        } else {
            initializePage(host, content, savedInstanceState)
        }
    }

    private fun initializePage(host: FrameLayout, content: FrameLayout, savedInstanceState: Bundle?) {
        val sceneBackdrop = layoutInflater.inflate(R.layout.activity_hr, content, false) as FrameLayout
        content.addView(sceneBackdrop, 0)
        val pageBackdrop = sceneBackdrop.findViewById<FrameLayout>(R.id.hr_page_backdrop)
        hrContainerView = sceneBackdrop.findViewById(R.id.hr_container)
        fun openTemplateSearch() {
            profileNavigation?.open(ProfileDestination.TEMPLATE_SEARCH)
        }

        val recentConversations = if (pageName == "home") {
            RecentConversationsView(
                this,
                ViewModelProvider(this)[RecentHistoryState::class.java],
                onToggleTheme = {
                    switchTheme(content, if (isDarkTheme) AppearanceMode.LIGHT else AppearanceMode.DARK)
                },
                onChooseTemplate = ::openTemplateSearch,
                onCreationSheetChanged = {
                    updateModelsPreview()
                    if (!creationChooserVisible) {
                        updateModalBackdrop(content, this.recentConversations?.isCreationSheetOpen == true)
                        ViewCompat.requestApplyInsets(content)
                    }
                },
                showCreationChooser = { sheet, onDismissed ->
                    showCreationChooser(host, content, sheet, onDismissed)
                },
            ).also {
                it.visibility = View.GONE
                it.restoreState(savedInstanceState?.getBundle(RECENT_STATE))
                pageBackdrop.addView(it, 1, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                ))
            }
        } else null
        this.recentConversations = recentConversations
        profileCenter = null

        fun prepareModelsPage() {
            if (modelsPage == null) {
                ModelsPageView(
                    this,
                    onStartCreation = { recentConversations?.openCreationOptions() },
                    onCreateConversation = { template, onChatVisible ->
                        ModelTemplateChatActivity.open(this, template, onChatVisible)
                    },
                    onOpenTemplateSearch = ::openTemplateSearch,
                    onHeaderVisibilityChanged = ::updateModelsPreview,
                    onViewportScrolling = { scrolling -> glassNavigation?.setModelsScrolling(scrolling) },
                ).also {
                    modelsPage = it
                    it.visibility = View.GONE
                    pageBackdrop.addView(it, 2, FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                    ))
                    it.doOnPreDraw { it.post { if (it.isAttachedToWindow) CreationSheet.preloadChoiceArtwork(this) } }
                }
            }
        }

        fun showHomeTab(tab: HomeTab) {
            val showRecent = tab == HomeTab.RECENT
            val showProfile = tab == HomeTab.PROFILE
            val showModels = tab == HomeTab.MODELS
            val showCourses = tab == HomeTab.COURSES
            if (showCourses && agentPage == null) {
                agentPage = AgentHomePageView(this,
                    onRecent = { glassNavigation?.select(HomeTab.RECENT) },
                    onProfile = { glassNavigation?.select(HomeTab.PROFILE) },
                    onRecharge = { profileNavigation?.openMembership(MembershipSection.COMPUTE.name) },
                    onTutorial = { profileNavigation?.open(ProfileDestination.COURSE_LIBRARY) },
                    onOpenDirectory = { models -> directoryHost?.open(models) },
                ).also { page ->
                    page.restoreState(savedInstanceState?.getBundle("agentWorkspace"))
                    pageBackdrop.addView(page, 2, FrameLayout.LayoutParams(-1, -1))
                }
            }
            agentPage?.visibility = if (showCourses) View.VISIBLE else View.GONE
            if (showModels) {
                prepareModelsPage()
                if (resumed) modelsPage?.checkTemplateUpdates()
            }
            if (showProfile && profileCenter == null) {
                profileCenter = ProfileCenterView(
                    this,
                    onOpenSettings = { profileNavigation?.open(ProfileDestination.SETTINGS) },
                    onOpenRecords = { profileNavigation?.open(ProfileDestination.RECORDS) },
                    onOpenMembership = { section -> profileNavigation?.openMembership(section.name) },
                    onOpenCoupon = { profileNavigation?.open(ProfileDestination.COUPON) },
                    onOpenLogin = { LoginActivity.open(this) },
                    onLoginRequired = { LoginActivity.open(this, showRequiredNotice = true) },
                    onOpenInvite = { profileNavigation?.open(ProfileDestination.INVITE) },
                    onOpenAgency = { profileNavigation?.open(ProfileDestination.AGENCY) },
                    onOpenPermissions = { profileNavigation?.open(ProfileDestination.PERMISSIONS) },
                    onOpenFaq = { profileNavigation?.open(ProfileDestination.FAQ) },
                    onOpenAbout = { profileNavigation?.open(ProfileDestination.ABOUT) },
                    onOpenMessages = { profileNavigation?.open(ProfileDestination.MESSAGES) },
                    onModalChanged = {
                        if (homeTab == HomeTab.PROFILE && content.isAttachedToWindow) {
                            updateModalBackdrop(content, profileCenter?.isRedemptionOpen == true)
                        }
                        ViewCompat.requestApplyInsets(content)
                    },
                ).also {
                    it.setMessageUnread(messageInbox.unreadCount > 0)
                    pageBackdrop.addView(it, 2, FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                    ))
                }
            }
            if (resumed && showRecent && recentConversations?.visibility != View.VISIBLE) recentConversations?.refresh()
            recentConversations?.visibility = if (showRecent) View.VISIBLE else View.GONE
            if (!BuildConfig.IS_DEMO && showProfile && AccountApi.token(this).isEmpty()) {
                MobileVerification.prepare(this)
            }
            profileCenter?.visibility = if (showProfile) View.VISIBLE else View.GONE
            modelsPage?.visibility = if (showModels) View.VISIBLE else View.GONE
            hrContainerView.visibility = if (showRecent || showProfile || showModels || showCourses) View.INVISIBLE else View.VISIBLE
            updateModelsPreview()
            ViewCompat.requestApplyInsets(content)
        }

        val glassNavigation = if (recentConversations != null) {
            showHomeTab(homeTab)
            LiquidGlassNavigation(
                this,
                sceneBackdrop,
                pageBackdrop,
                homeTab,
                onOpenVideoReverse = ::openVideoReverseChat,
            ) { tab ->
                val returningToProfile = homeTab != HomeTab.PROFILE && tab == HomeTab.PROFILE
                if (tab != HomeTab.COURSES) directoryHost?.closeImmediately()
                homeTab = tab
                showHomeTab(tab)
                if (returningToProfile) profileCenter?.refreshFromTop()
                if (hrContainerView.visibility == View.VISIBLE && !attachKuiklyIfNeeded()) {
                    kuiklyRenderViewDelegator?.sendEvent(HOME_TAB_SELECTED_EVENT, mapOf(HOME_TAB_KEY to tab.name))
                }
            }.also {
                it.setProfileUnreadCount(messageInbox.unreadCount)
                content.addView(it, 1, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            }
        } else {
            null
        }
        this.glassNavigation = glassNavigation
        if (glassNavigation != null) {
            profileNavigation = ProfileSubpageNavigation(
                this, content, sceneBackdrop, glassNavigation,
                onRouteChanged = {
                    if (profileNavigation?.openDestination == ProfileDestination.MEMBERSHIP_COMPARISON) {
                        window.styleNavigationBar(isDarkTheme)
                    }
                    updateModelsPreview()
                    ViewCompat.requestApplyInsets(content)
                },
            ) { destination, message, catalog, onBack ->
                when (destination) {
                    ProfileDestination.SETTINGS -> {
                        val profile = checkNotNull(profileCenter)
                        SettingsPage(
                            this,
                            onBack = onBack,
                            onAccount = profile::manageAccount,
                            onOpenWatermark = { profileNavigation?.open(ProfileDestination.WATERMARK) },
                            onOpenAlgorithm = { profileNavigation?.open(ProfileDestination.ALGORITHM) },
                            onAppearanceChange = { mode -> switchTheme(content, mode) },
                        )
                    }
                    ProfileDestination.RECORDS -> RecordsPage(this, onBack)
                    ProfileDestination.MEMBERSHIP -> MembershipPage(this, checkNotNull(catalog), onBack, ::updateModelsPreview) {
                        profileNavigation?.open(ProfileDestination.MEMBERSHIP_COMPARISON)
                    }
                    ProfileDestination.MEMBERSHIP_COMPARISON -> MembershipComparisonPage(this, onBack, checkNotNull(catalog), profileNavigation?.selectedMembershipPlan)
                    ProfileDestination.COUPON -> CouponPage(this, onBack)
                    ProfileDestination.WATERMARK -> WatermarkPage(this, onBack)
                    ProfileDestination.ALGORITHM -> AlgorithmDisclosurePage(this, onBack)
                    ProfileDestination.INVITE -> InviteFriendsPage(this, onBack, ::pickInvitePosterLocation)
                    ProfileDestination.AGENCY -> AgencyApplicationPage(this, onBack)
                    ProfileDestination.PERMISSIONS -> SystemPermissionsPage(this, onBack, ::requestSystemPermissions)
                    ProfileDestination.COURSE_LIBRARY -> CourseLibraryPage(this, onBack)
                    ProfileDestination.FAQ -> ProfileFaqPage(this, onBack)
                    ProfileDestination.ABOUT -> AboutPage(this, onBack)
                    ProfileDestination.MESSAGES -> ProfileMessagesPage(this, messageInbox, onBack) { id ->
                        profileNavigation?.open(ProfileDestination.MESSAGE_DETAIL, message = id)
                    }
                    ProfileDestination.MESSAGE_DETAIL -> ProfileMessageDetailPage(this, checkNotNull(message), messageInbox, onBack)
                    ProfileDestination.TEMPLATE_SEARCH -> ModelTemplateSearchPage(this, onBack) { template, source ->
                        prepareModelsPage()
                        modelsPage?.showTemplateDetails(template, source)
                    }
                }
            }
            val deliveredId = notificationMessageId().takeIf { savedInstanceState == null }
            if (deliveredId != null) {
                profileNavigation?.open(ProfileDestination.MESSAGES, animated = false)
                profileNavigation?.open(ProfileDestination.MESSAGE_DETAIL, animated = false, message = deliveredId)
            }
            val restoredDestination = ProfileDestination.entries.firstOrNull {
                it.name == savedInstanceState?.getString(PROFILE_DESTINATION)
            }
            val restoreFromModels = homeTab in setOf(HomeTab.MODELS, HomeTab.COURSES) && restoredDestination in listOf(
                ProfileDestination.MEMBERSHIP, ProfileDestination.MEMBERSHIP_COMPARISON, ProfileDestination.TEMPLATE_SEARCH, ProfileDestination.COURSE_LIBRARY,
            )
            val restoreFromRecent = homeTab == HomeTab.RECENT && restoredDestination == ProfileDestination.TEMPLATE_SEARCH
            if (restoredDestination != null && (homeTab == HomeTab.PROFILE || restoreFromModels || restoreFromRecent)) {
                when (restoredDestination) {
                    ProfileDestination.ALGORITHM, ProfileDestination.WATERMARK -> {
                        profileNavigation?.open(ProfileDestination.SETTINGS, animated = false)
                        profileNavigation?.open(restoredDestination, animated = false)
                    }
                    ProfileDestination.MEMBERSHIP, ProfileDestination.MEMBERSHIP_COMPARISON -> {
                        profileNavigation?.openMembership(
                            plan = savedInstanceState?.getString(MEMBERSHIP_PLAN) ?: MembershipSection.PLANS.name,
                            feature = MembershipFeature.entries.firstOrNull { it.name == savedInstanceState?.getString(MEMBERSHIP_FEATURE) },
                            comparison = restoredDestination == ProfileDestination.MEMBERSHIP_COMPARISON,
                            animated = false,
                        )
                    }
                    ProfileDestination.MESSAGE_DETAIL -> {
                        profileNavigation?.open(ProfileDestination.MESSAGES, animated = false)
                        val id = savedInstanceState?.getString(PROFILE_MESSAGE_ID)
                        id?.let { message ->
                            profileNavigation?.open(restoredDestination, animated = false, message = message)
                        }
                    }
                    else -> profileNavigation?.open(restoredDestination, animated = false)
                }
                RecordCategory.entries.firstOrNull {
                    it.name == savedInstanceState?.getString(RECORD_CATEGORY)
                }?.let { profileNavigation?.restoreRecordCategory(it) }
                savedInstanceState?.getString(TEMPLATE_SEARCH_QUERY)?.let { profileNavigation?.restoreTemplateSearchQuery(it) }
            }
        }
        ViewCompat.setOnApplyWindowInsetsListener(content) { view, insets ->
            val modalOpen = recentConversations?.isCreationSheetOpen == true || profileCenter?.isModalOpen == true
            val recentSearchFocused = homeTab == HomeTab.RECENT && recentConversations?.isSearchFocused == true
            val keyboardBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val formHandlesKeyboard = profileNavigation?.handlesKeyboardInsets == true
            val containerBottom = if (modalOpen || recentSearchFocused || formHandlesKeyboard ||
                directoryHost?.isOpenOrDragging == true) 0 else keyboardBottom
            view.setPadding(0, 0, 0, containerBottom)
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            recentConversations?.applyInsets(bars.top, bars.bottom)
            profileCenter?.applyInsets(bars.top, bars.bottom)
            agentPage?.applyInsets(bars)
            modelsPage?.applyInsets(bars)
            profileNavigation?.applyInsets(bars, keyboardBottom)
            glassNavigation?.applyWindowInsets(insets, hideForKeyboard = !modalOpen)
            insets
        }
        ViewCompat.requestApplyInsets(content)
        loadingView = sceneBackdrop.findViewById(R.id.hr_loading)
        errorView = sceneBackdrop.findViewById(R.id.hr_error)
        if (hrContainerView.visibility == View.VISIBLE) attachKuiklyIfNeeded()
        themeSweepState.takeSnapshot()?.let { content.revealTheme(it, window, isDarkTheme) }
        if (homeTab == HomeTab.RECENT && recentConversations != null) {
            content.doOnPreDraw {
                content.post {
                    if (content.isAttachedToWindow && !isFinishing) prepareModelsPage()
                }
            }
        }
    }

    private fun attachKuiklyIfNeeded(): Boolean {
        if (kuiklyRenderViewDelegator != null) return false
        initKuiklyAdapter()
        val delegator = KuiklyRenderViewBaseDelegator(this)
        kuiklyRenderViewDelegator = delegator
        delegator.onAttach(hrContainerView, "", pageName, createPageData())
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) delegator.onResume()
        return true
    }

    private fun showLaunchArtwork(content: FrameLayout, startedAt: Long, loadPage: () -> Unit) {
        launchArtworkVisible = true
        val artwork = LaunchArtworkView(this)
        styleSystemBars(darkTheme = false)
        content.addView(artwork, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        artwork.doOnPreDraw {
            // Match the first activity's artwork before initializing Kuikly.
            artwork.post {
                if (artwork.isAttachedToWindow && !isFinishing) {
                    loadPage()
                    val delayUntilDissolve = (startedAt + LAUNCH_DURATION_MS - LAUNCH_DISSOLVE_MS
                        - SystemClock.uptimeMillis()).coerceAtLeast(0)
                    artwork.postDelayed({
                        if (artwork.isAttachedToWindow && !isFinishing) {
                            artwork.revealContent(LAUNCH_DISSOLVE_MS) {
                                content.removeView(artwork)
                                launchArtworkVisible = false
                                styleSystemBars(darkTheme = isDarkTheme)
                                updateModelsPreview()
                            }
                        }
                    }, delayUntilDissolve)
                }
            }
        }
    }

    private fun switchTheme(content: FrameLayout, mode: AppearanceMode): Boolean {
        if (switchingTheme || AppAppearance.selection(this) == mode) return false
        if (mode.usesDarkTheme(this) == isDarkTheme) {
            AppAppearance.select(this, mode)
            return true
        }
        switchingTheme = true
        captureThemeSnapshot(window, content) { snapshot ->
            if (!isFinishing && !isDestroyed) {
                themeSweepState.snapshot = snapshot
                AppAppearance.select(this, mode)
            }
        }
        return true
    }

    private fun requestSystemPermissions(permissions: Array<String>, openSettings: () -> Unit) {
        if (pendingPermissionRequest != null) return
        pendingPermissionRequest = PendingPermissionRequest(
            permissions.filter { ActivityCompat.shouldShowRequestPermissionRationale(this, it) }.toSet(),
            openSettings,
        )
        permissionPrompt.launch(permissions)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) pendingPermissionRequest?.windowLostFocus = true
    }

    private data class PendingPermissionRequest(
        val rationaleBefore: Set<String>,
        val openSettings: () -> Unit,
        var windowLostFocus: Boolean = false,
    )

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(HOME_TAB_KEY, homeTab.name)
        outState.putString(PROFILE_DESTINATION, profileNavigation?.openDestination?.name)
        outState.putString(PROFILE_MESSAGE_ID, profileNavigation?.selectedMessageId)
        outState.putString(RECORD_CATEGORY, profileNavigation?.selectedRecordCategory?.name)
        outState.putString(MEMBERSHIP_PLAN, profileNavigation?.selectedMembershipPlan)
        outState.putString(MEMBERSHIP_FEATURE, profileNavigation?.selectedMembershipFeature?.name)
        outState.putString(TEMPLATE_SEARCH_QUERY, profileNavigation?.templateSearchQuery)
        outState.putString(INVITE_POSTER_FILE, pendingInvitePoster?.name)
        recentConversations?.let { outState.putBundle(RECENT_STATE, it.saveState()) }
        agentPage?.let { outState.putBundle("agentWorkspace", it.saveState()) }
    }

    private fun pickInvitePosterLocation(file: File) {
        if (pendingInvitePoster != null) return
        pendingInvitePoster = file
        try {
            invitePosterPicker.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/png"
                putExtra(Intent.EXTRA_TITLE, invitePosterFileName())
            })
        } catch (_: ActivityNotFoundException) {
            pendingInvitePoster = null
            Toast.makeText(this, "当前设备没有可用的文件保存应用", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onStop() {
        profileNavigation?.cancelMembershipLoad()
        super.onStop()
    }

    override fun onDestroy() {
        messageInbox.remove(updateMessageBadges)
        cancelModalBackdropMotion()
        profileNavigation?.dispose()
        super.onDestroy()
        kuiklyRenderViewDelegator?.onDetach()
    }

    private fun openVideoReverseChat() {
        if (!resumed || videoReverseLoading != null || !LoginActivity.requireSession(this)) return
        val layer = AccountProgressLayer(this, R.string.membership_loading)
        videoReverseLoading = layer
        layer.attachForRequest(::cancelVideoReverseLoad)
        AccountApi.async(VideoReverseDirectory::defaultEntry) { result ->
            if (videoReverseLoading !== layer) return@async
            layer.whenRequestEnds {
                if (videoReverseLoading !== layer) return@whenRequestEnds
                val template = result.getOrNull()
                if (template == null) {
                    cancelVideoReverseLoad()
                    val message = result.exceptionOrNull()?.accountMessage() ?: "暂无可用的视频反推智能体"
                    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                } else {
                    ModelTemplateChatActivity.open(this, template) {
                        if (videoReverseLoading === layer) cancelVideoReverseLoad()
                    }
                }
            }
        }
    }

    private fun cancelVideoReverseLoad() {
        videoReverseLoading?.dismiss()
        videoReverseLoading = null
    }

    override fun onPause() {
        cancelVideoReverseLoad()
        resumed = false
        updateModelsPreview()
        super.onPause()
        kuiklyRenderViewDelegator?.onPause()
    }

    internal val isProfileLoginVisible get() = homeTab == HomeTab.PROFILE &&
        profileNavigation?.openDestination == null && profileCenter?.isModalOpen == false

    internal val loginOrigin: String? get() = when {
        profileNavigation?.openDestination == ProfileDestination.MEMBERSHIP -> "membership"
        isProfileLoginVisible -> "profile"
        profileNavigation?.hasOpenPage != true && homeTab == HomeTab.COURSES -> "courses"
        profileNavigation?.openDestination == ProfileDestination.TEMPLATE_SEARCH -> "template-search"
        profileNavigation?.hasOpenPage != true && homeTab == HomeTab.MODELS -> "models"
        profileNavigation?.hasOpenPage != true && homeTab == HomeTab.RECENT -> "recent"
        else -> null
    }

    private fun notificationMessageId() = intent.getStringExtra(InboxNotifications.MESSAGE)?.takeIf {
        AccountApi.token(this).isNotEmpty() &&
            intent.getStringExtra(InboxNotifications.ACCOUNT) == AccountApi.profile(this).optString("userId")
    }

    internal fun refreshAccount() {
        profileCenter?.syncIdentity()
        agentPage?.syncIdentity()
        if (resumed) messageInbox.start()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        AccountApi.checkExpiry(this)
        if (homeTab == HomeTab.MODELS) modelsPage?.checkTemplateUpdates()
        recentConversations?.takeIf { it.visibility == View.VISIBLE }?.refresh()
        profileNavigation?.refreshPermissions()
        profileCenter?.syncIdentity()
        updateModelsPreview()
        kuiklyRenderViewDelegator?.onResume()
    }

    private fun updateModelsPreview() {
        agentPage?.setActive(resumed && homeTab == HomeTab.COURSES && profileNavigation?.hasOpenPage != true)
        val visible = modelsPreviewVisible()
        modelsPage?.setPreviewActive(visible && resumed && recentConversations?.isCreationSheetOpen != true)
        val membership = profileNavigation?.membershipPage
        membership?.setVideoActive(resumed)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (!creationChooserVisible) controller.isAppearanceLightNavigationBars = !isDarkTheme
        controller.isAppearanceLightStatusBars =
            !creationChooserVisible && membership?.showsVideoBehindStatusBar != true &&
                (launchArtworkVisible || !isDarkTheme || (visible && modelsPage?.showsVideoBehindStatusBar == true))
    }

    private fun showCreationChooser(
        host: FrameLayout,
        content: View,
        sheet: CreationSheet,
        onDismissed: () -> Unit,
    ) {
        creationChooserVisible = true
        cancelModalBackdropMotion()
        glassNavigation?.setLiveGlassEnabled(false)
        setModalBackdropOutline(content, rounded = true)
        val accessibility = content.importantForAccessibility
        content.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        val controller = WindowCompat.getInsetsController(window, host)
        val lightNavigationBar = controller.isAppearanceLightNavigationBars
        controller.isAppearanceLightNavigationBars = false
        val unregisterBack = registerModalBack(sheet::dismiss)
        sheet.showIn(host, onProgress = { applyModalBackdropPress(content, it) }) {
            unregisterBack()
            setModalBackdropOutline(content, rounded = false)
            content.importantForAccessibility = accessibility
            controller.isAppearanceLightNavigationBars = lightNavigationBar
            glassNavigation?.setLiveGlassEnabled(true)
            creationChooserVisible = false
            onDismissed()
        }
    }

    private fun registerModalBack(dismiss: () -> Unit): () -> Unit {
        val callback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = dismiss()
        }
        onBackPressedDispatcher.addCallback(this, callback)
        val unregisterPlatform = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val platform = OnBackInvokedCallback { dismiss() }
            val dispatcher = onBackInvokedDispatcher
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, platform)
            val unregister: () -> Unit = { dispatcher.unregisterOnBackInvokedCallback(platform) }
            unregister
        } else null
        return {
            unregisterPlatform?.invoke()
            callback.remove()
        }
    }

    private fun setModalBackdropOutline(content: View, rounded: Boolean) {
        if (rounded) {
            val radius = 22f * resources.displayMetrics.density
            content.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, radius)
                }
            }
        } else {
            content.outlineProvider = ViewOutlineProvider.BACKGROUND
        }
        content.clipToOutline = rounded
    }

    private fun updateModalBackdrop(content: View, pressed: Boolean) {
        if (modalBackdropPressed == pressed) return
        modalBackdropPressed = pressed
        cancelModalBackdropMotion()
        if (pressed) setModalBackdropOutline(content, rounded = true)
        val target = if (pressed) 1f else 0f
        fun finish() {
            modalBackdropMotion = null
            if (!modalBackdropPressed) setModalBackdropOutline(content, rounded = false)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) {
            applyModalBackdropPress(content, target)
            finish()
            return
        }
        modalBackdropMotion = ValueAnimator.ofFloat(modalBackdropProgress, target).apply {
            duration = if (pressed) 240 else 220
            interpolator = PathInterpolator(0.22f, 0.72f, 0.25f, 1f)
            addUpdateListener { applyModalBackdropPress(content, it.animatedValue as Float) }
            doOnEnd { finish() }
        }
        modalBackdropMotion?.start()
    }

    private fun cancelModalBackdropMotion() {
        modalBackdropMotion?.apply {
            removeAllListeners()
            cancel()
        }
        modalBackdropMotion = null
    }

    private fun applyModalBackdropPress(content: View, progress: Float) {
        modalBackdropProgress = progress
        content.applySheetBackdropPress(progress)
    }

    private fun modelsPreviewVisible() = homeTab == HomeTab.MODELS && modelsPage != null &&
        !launchArtworkVisible && profileNavigation?.hasOpenPage != true

    override fun registerExternalModule(kuiklyRenderExport: IKuiklyRenderExport) {
        super.registerExternalModule(kuiklyRenderExport)
        with(kuiklyRenderExport) {
            moduleExport(KRBridgeModule.MODULE_NAME) {
                KRBridgeModule()
            }
            moduleExport(KRShareModule.MODULE_NAME) {
                KRShareModule()
            }
        }
    }

    override fun registerExternalRenderView(kuiklyRenderExport: IKuiklyRenderExport) {
        super.registerExternalRenderView(kuiklyRenderExport)
        with(kuiklyRenderExport) {

        }
    }

    private fun createPageData(): Map<String, Any> {
        val param = argsToMap()
        param["appId"] = 1
        param["isNightMode"] = isDarkTheme
        if (pageName == "home") param[HOME_TAB_KEY] = homeTab.name
        return param
    }

    private fun argsToMap(): MutableMap<String, Any> {
        val jsonStr = intent.getStringExtra(KEY_PAGE_DATA) ?: return mutableMapOf()
        return JSONObject(jsonStr).toMap()
    }

    private fun setupEdgeToEdge() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        window.statusBarColor = Color.TRANSPARENT
        styleSystemBars(darkTheme = isDarkTheme)
    }

    private fun styleSystemBars(darkTheme: Boolean) {
        window.styleNavigationBar(darkTheme)
        WindowCompat.getInsetsController(window, window.decorView)?.isAppearanceLightStatusBars =
            !darkTheme || (modelsPreviewVisible() && modelsPage?.showsVideoBehindStatusBar == true)
    }

    companion object {

        private const val PROFILE_DESTINATION = "profileDestination"
        private const val PROFILE_MESSAGE_ID = "profileMessageId"
        private const val RECORD_CATEGORY = "recordCategory"
        private const val MEMBERSHIP_PLAN = "membershipPlan"
        private const val MEMBERSHIP_FEATURE = "membershipFeature"
        private const val TEMPLATE_SEARCH_QUERY = "templateSearchQuery"
        private const val INVITE_POSTER_FILE = "invitePosterFile"
        private const val RECENT_STATE = "recentState"
        private const val KEY_PAGE_NAME = "pageName"
        private const val KEY_PAGE_DATA = "pageData"
        private var kuiklyAdaptersInstalled = false

        fun start(context: Context, pageName: String, pageData: JSONObject) {
            val starter = Intent(context, KuiklyRenderActivity::class.java)
            starter.putExtra(KEY_PAGE_NAME, pageName)
            starter.putExtra(KEY_PAGE_DATA, pageData.toString())
            context.startActivity(starter)
        }

        private fun initKuiklyAdapter() {
            if (kuiklyAdaptersInstalled) return
            with(KuiklyRenderAdapterManager) {
                krImageAdapter = KRImageAdapter(KRApplication.application)
                krLogAdapter = KRLogAdapter
                krUncaughtExceptionHandlerAdapter = KRUncaughtExceptionHandlerAdapter
                krFontAdapter = KRFontAdapter
                krColorParseAdapter = KRColorParserAdapter(KRApplication.application)
                krRouterAdapter = KRRouterAdapter
                krThreadAdapter = KRThreadAdapter()
            }
            kuiklyAdaptersInstalled = true
        }
    }
}
