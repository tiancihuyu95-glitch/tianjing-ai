package com.fantui.app

import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.Outline
import android.os.Build
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.Toast
import android.window.BackEvent
import android.window.OnBackAnimationCallback
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.OnBackPressedCallback
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.core.animation.doOnEnd
import androidx.core.graphics.Insets
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.min

internal enum class ProfileDestination {
    SETTINGS, RECORDS, MEMBERSHIP, MEMBERSHIP_COMPARISON, COUPON, ALGORITHM, WATERMARK, INVITE, PERMISSIONS, TEMPLATE_SEARCH, COURSE_LIBRARY, AGENCY, FAQ, ABOUT, MESSAGES, MESSAGE_DETAIL,
}

/** Owns full-screen subpages and keeps the originating tab visible underneath during back. */
internal class ProfileSubpageNavigation(
    private val activity: AppCompatActivity,
    private val content: FrameLayout,
    private val scene: View,
    private val dock: LiquidGlassNavigation,
    private val onRouteChanged: () -> Unit,
    private val buildPage: (ProfileDestination, String?, MembershipCatalog?, onBack: () -> Unit) -> ProfileSubpageView,
) {
    private val originalSceneAccessibility = scene.importantForAccessibility
    private val originalDockAccessibility = dock.importantForAccessibility
    private val touchShield = View(activity).apply {
        setBackgroundColor(Color.BLACK)
        isClickable = true
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private var membershipLoading: AccountProgressLayer? = null
    private val routes = mutableListOf<Route>()
    private val page get() = routes.lastOrNull()?.view
    private var insets = Insets.NONE
    private var keyboardBottom = 0
    private var transition: ValueAnimator? = null
    private var spring: SpringAnimation? = null
    private var clearBackCallbacks: (() -> Unit)? = null
    private var presentation = Presentation()
    private var gestureStart: Pair<Presentation, PredictiveBackSwipe>? = null
    private var committing = false
    val openDestination get() = routes.getOrNull(routes.lastIndex - if (committing) 1 else 0)?.destination
    val hasOpenPage get() = routes.isNotEmpty()
    val handlesKeyboardInsets get() = page is ProfileFormPage
    val selectedRecordCategory get() = (page as? RecordsPage)?.selectedCategory
    val membershipPage get() = page as? MembershipPage
    private val membershipInStack get() = routes.firstOrNull()?.view as? MembershipPage
    val selectedMembershipPlan get() = membershipInStack?.selectionKey
    val selectedMembershipFeature get() = membershipInStack?.selectedFeature
    val templateSearchQuery get() = (page as? ModelTemplateSearchPage)?.query
    val selectedMessageId get() = (page as? ProfileMessageDetailPage)?.messageId

    fun applyInsets(bars: Insets, keyboardBottom: Int) {
        insets = bars
        this.keyboardBottom = keyboardBottom
        routes.forEach { applyPageInsets(it.view) }
    }

    private fun applyPageInsets(page: ProfileSubpageView) {
        val pageInsets = if (page is ProfileFormPage && keyboardBottom > insets.bottom) {
            Insets.of(insets.left, insets.top, insets.right, keyboardBottom)
        } else insets
        page.applyInsets(pageInsets)
    }

    fun open(destination: ProfileDestination, animated: Boolean = true, message: String? = null): Boolean {
        if (destination == ProfileDestination.MEMBERSHIP) return openMembership(animated = animated)
        if (destination in setOf(ProfileDestination.MEMBERSHIP_COMPARISON, ProfileDestination.COUPON, ProfileDestination.INVITE, ProfileDestination.RECORDS, ProfileDestination.AGENCY, ProfileDestination.MESSAGES, ProfileDestination.MESSAGE_DETAIL)
            && AccountApi.token(activity).isEmpty()) {
            if (animated) LoginActivity.open(activity, showRequiredNotice = true)
            return false
        }
        return present(destination, animated, message)
    }

    private fun present(destination: ProfileDestination, animated: Boolean, message: String? = null,
                        catalog: MembershipCatalog? = null): Boolean {
        val previous = routes.lastOrNull()
        val openingSettingsPage = previous?.destination == ProfileDestination.SETTINGS &&
            destination in setOf(ProfileDestination.ALGORITHM, ProfileDestination.WATERMARK)
        val openingMessage = previous?.destination == ProfileDestination.MESSAGES &&
            destination == ProfileDestination.MESSAGE_DETAIL && message != null
        val openingComparison = previous?.destination == ProfileDestination.MEMBERSHIP &&
            destination == ProfileDestination.MEMBERSHIP_COMPARISON
        if (committing || (previous != null && !openingSettingsPage && !openingMessage && !openingComparison)) return false
        if (destination == ProfileDestination.MESSAGE_DETAIL && !openingMessage) return false
        if (destination == ProfileDestination.MEMBERSHIP_COMPARISON && !openingComparison) return false
        val subpage = buildPage(destination, message, if (openingComparison) membershipPage?.catalog else catalog) { close() }
        cancelTransition()
        spring?.cancel()
        gestureStart = null
        if (previous == null) {
            scene.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            dock.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            content.addView(touchShield, fullSize())
            installBackCallbacks()
        } else {
            render(Presentation())
            previous.view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        routes += Route(destination, subpage)
        if (openingComparison) membershipInStack?.setVideoActive(false)
        subpage.clipToOutline = true
        subpage.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, if (view === page) presentation.corner else 0f)
            }
        }
        applyPageInsets(subpage)
        content.addView(subpage, fullSize())
        subpage.requestFocus()
        onRouteChanged()

        val animate = animated && motionEnabled() && content.width > 0 && content.height > 0
        val start = when {
            !animate -> Presentation()
            destination == ProfileDestination.MEMBERSHIP -> Presentation(y = content.height.toFloat(), dockReveal = 1f)
            else -> Presentation(x = content.width.toFloat(), dockReveal = if (previous == null) 1f else 0f)
        }
        render(start)
        if (animate) animateTo(Presentation(), 285)
        return true
    }

    fun restoreRecordCategory(category: RecordCategory) {
        (page as? RecordsPage)?.restoreCategory(category)
    }

    fun openMembership(
        plan: String = MembershipSection.PLANS.name,
        feature: MembershipFeature? = null,
        comparison: Boolean = false,
        animated: Boolean = true,
    ): Boolean {
        if (membershipLoading != null || routes.isNotEmpty()) return false
        val app = activity.applicationContext
        val session = AccountApi.token(app)
        if (session.isEmpty()) {
            if (animated) LoginActivity.open(activity, showRequiredNotice = true)
            return false
        }
        val layer = AccountProgressLayer(activity, R.string.membership_loading)
        membershipLoading = layer
        layer.attachForNavigation(::cancelMembershipLoad)
        AccountApi.async({
            val profile = AccountApi.request(app, session, AppApi.me, null)
            MembershipCatalog.load().copy(membershipActive = profile.optBoolean("membershipPermanent") || profile.optInt("remainingDays") > 0)
        }) { result ->
            if (membershipLoading !== layer) return@async
            layer.whenRequestEnds {
                if (membershipLoading !== layer) return@whenRequestEnds
                cancelMembershipLoad()
                if (activity.isFinishing || activity.isDestroyed || routes.isNotEmpty()) return@whenRequestEnds
                val current = AccountApi.token(app)
                if (current != session) {
                    if (current.isEmpty() && animated) LoginActivity.open(activity, showRequiredNotice = true)
                    return@whenRequestEnds
                }
                result.onSuccess { catalog ->
                    if (present(ProfileDestination.MEMBERSHIP, animated, catalog = catalog)) {
                        if (plan != MembershipSection.PLANS.name) membershipPage?.restorePlan(plan)
                        feature?.let { membershipPage?.selectFeature(it) }
                        if (comparison) open(ProfileDestination.MEMBERSHIP_COMPARISON, animated = false)
                    }
                }.onFailure { Toast.makeText(activity, it.accountMessage(), Toast.LENGTH_SHORT).show() }
            }
        }
        return true
    }

    fun cancelMembershipLoad() {
        membershipLoading?.dismiss()
        membershipLoading = null
    }

    fun restoreTemplateSearchQuery(query: String) {
        (page as? ModelTemplateSearchPage)?.restoreQuery(query)
    }

    fun refreshPermissions() {
        (page as? SystemPermissionsPage)?.refreshStatuses()
    }

    private fun close(usePredictivePreview: Boolean = false) {
        if (page == null || committing) return
        committing = true
        val revealingTab = routes.size == 1
        val reveal = if (revealingTab) 0.66f else 0f
        if (!motionEnabled()) {
            removePage()
            if (revealingTab) dock.setRouteReveal(1f)
            return
        }
        val wasPreviewing = usePredictivePreview && gestureStart != null && presentation.scale < 1f
        val target = if (wasPreviewing) {
            // Let the rounded preview fade into the page it has already revealed.
            presentation.copy(scale = min(presentation.scale, 0.90f), opacity = 0f, dockReveal = reveal)
        } else {
            // A normal back keeps the page full-size and slides toward the right edge.
            gestureStart = null
            render(Presentation(x = presentation.x.coerceAtLeast(0f), y = presentation.y, dockReveal = presentation.dockReveal))
            Presentation(x = content.width.toFloat(), dockReveal = reveal)
        }
        animateTo(target, if (wasPreviewing) 175 else 275) {
            removePage()
            if (!revealingTab) return@animateTo
            spring = SpringAnimation(FloatValueHolder(target.dockReveal)).apply {
                spring = SpringForce(1f).apply {
                    dampingRatio = 0.49f
                    stiffness = 395f
                }
                setMinimumVisibleChange(0.005f)
                addUpdateListener { _, value, _ -> dock.setRouteReveal(value) }
                addEndListener { _, cancelled, _, _ ->
                    if (!cancelled) dock.setRouteReveal(1f)
                }
                start()
            }
        }
    }

    fun dispose() {
        cancelMembershipLoad()
        cancelTransition()
        spring?.cancel()
        while (routes.isNotEmpty()) removePage()
    }

    private fun installBackCallbacks() {
        val legacy = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = close()
        }
        activity.onBackPressedDispatcher.addCallback(activity, legacy)
        val unregisterPlatform = when {
            Build.VERSION.SDK_INT >= 34 -> registerAnimatedBack(activity)
            Build.VERSION.SDK_INT >= 33 -> registerInvokedBack(activity) { close() }
            else -> null
        }
        clearBackCallbacks = {
            unregisterPlatform?.invoke()
            legacy.remove()
        }
    }

    @RequiresApi(34)
    private fun registerAnimatedBack(activity: AppCompatActivity): () -> Unit {
        val callback = object : OnBackAnimationCallback {
            override fun onBackStarted(backEvent: BackEvent) {
                if (committing || !motionEnabled()) return
                cancelTransition()
                gestureStart = presentation to PredictiveBackSwipe(backEvent, activity.resources.displayMetrics.density)
                onBackProgressed(backEvent)
            }

            override fun onBackProgressed(backEvent: BackEvent) {
                val (start, swipe) = gestureStart ?: return
                if (committing) return
                val frame = swipe.frame(backEvent, content.width, content.height)
                val preview = Presentation(
                    x = frame.x,
                    y = frame.y,
                    scale = frame.scale,
                    corner = frame.corner,
                    dockReveal = if (routes.size == 1) 0.56f else 0f,
                )
                render(start.interpolate(preview, frame.proportion))
            }

            override fun onBackCancelled() {
                if (committing) return
                gestureStart = null
                animateTo(Presentation(), 190)
            }

            override fun onBackInvoked() = close(usePredictivePreview = true)
        }
        val dispatcher = activity.onBackInvokedDispatcher
        dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
        return { dispatcher.unregisterOnBackInvokedCallback(callback) }
    }

    @RequiresApi(33)
    private fun registerInvokedBack(activity: AppCompatActivity, onBack: () -> Unit): () -> Unit {
        val callback = OnBackInvokedCallback { onBack() }
        val dispatcher = activity.onBackInvokedDispatcher
        dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
        return { dispatcher.unregisterOnBackInvokedCallback(callback) }
    }

    private fun animateTo(end: Presentation, duration: Long, finished: () -> Unit = {}) {
        cancelTransition()
        if (!motionEnabled()) {
            render(end)
            finished()
            return
        }
        val start = presentation
        transition = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = duration
            interpolator = PathInterpolator(0.20f, 0.68f, 0.30f, 1f)
            addUpdateListener { render(start.interpolate(end, it.animatedValue as Float)) }
            doOnEnd {
                transition = null
                finished()
            }
            start()
        }
    }

    private fun cancelTransition() {
        transition?.removeAllListeners()
        transition?.cancel()
        transition = null
    }

    private fun render(next: Presentation) {
        val cornerChanged = next.corner != presentation.corner
        presentation = next
        if (membershipInStack != null) {
            // Stop drawing the profile and its live glass while the opaque membership page covers it.
            val covered = routes.size > 1 || (next.x == 0f && next.y == 0f && next.scale == 1f &&
                next.corner == 0f && next.opacity == 1f)
            scene.visibility = if (covered) View.INVISIBLE else View.VISIBLE
        }
        page?.apply {
            translationX = next.x
            translationY = next.y
            scaleX = next.scale
            scaleY = next.scale
            alpha = next.opacity
            if (cornerChanged) invalidateOutline()
        }
        touchShield.alpha = 0.08f * (1f - next.dockReveal) * next.opacity
        dock.setRouteReveal(next.dockReveal)
    }

    private data class Presentation(
        val x: Float = 0f,
        val y: Float = 0f,
        val scale: Float = 1f,
        val corner: Float = 0f,
        val opacity: Float = 1f,
        val dockReveal: Float = 0f,
    ) {
        fun interpolate(target: Presentation, amount: Float): Presentation {
            fun mix(from: Float, to: Float) = from + (to - from) * amount
            return Presentation(
                x = mix(x, target.x),
                y = mix(y, target.y),
                scale = mix(scale, target.scale),
                corner = mix(corner, target.corner),
                opacity = mix(opacity, target.opacity),
                dockReveal = mix(dockReveal, target.dockReveal),
            )
        }
    }

    private fun removePage() {
        val removed = routes.removeLastOrNull() ?: return
        content.removeView(removed.view)
        gestureStart = null
        committing = false
        val previous = routes.lastOrNull()
        if (previous != null) {
            previous.view.importantForAccessibility = previous.accessibility
            render(Presentation())
            previous.view.requestFocus()
            onRouteChanged()
            return
        }
        clearBackCallbacks?.invoke()
        clearBackCallbacks = null
        content.removeView(touchShield)
        scene.visibility = View.VISIBLE
        scene.importantForAccessibility = originalSceneAccessibility
        dock.importantForAccessibility = originalDockAccessibility
        onRouteChanged()
    }

    private data class Route(
        val destination: ProfileDestination,
        val view: ProfileSubpageView,
        val accessibility: Int = view.importantForAccessibility,
    )

    private fun fullSize() = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)

    private fun motionEnabled() =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()
}
