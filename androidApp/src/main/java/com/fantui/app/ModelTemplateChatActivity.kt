package com.fantui.app

import android.Manifest
import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.RotateDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.text.InputType
import android.text.TextUtils
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.PathInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import java.util.UUID
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSmoothScroller
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

internal class ModelTemplateChatActivity : AppCompatActivity() {
    private lateinit var state: ChatState
    internal val visibleConversation get() = if (::state.isInitialized) state.id else ""
    private val renderChanges: () -> Unit = { renderConversation() }
    private val ink get() = if (isDarkTheme) 0xfff3f4f6.toInt() else 0xff202735.toInt()
    private val muted get() = if (isDarkTheme) 0xffa9afb8.toInt() else 0xff606a78.toInt()
    private val pageColor get() = if (isDarkTheme) getColor(R.color.page_background) else 0xfff7f9fc.toInt()
    private val surface get() = getColor(R.color.card_background)
    private val toolbarColor get() = if (isDarkTheme) 0xff252525.toInt() else 0xffd6e5fa.toInt()
    private val userBubble get() = if (isDarkTheme) 0xff203756.toInt() else 0xffe6efff.toInt()
    private lateinit var modelLabel: TextView
    private lateinit var headerAvatar: ImageView
    private lateinit var headerTitle: TextView
    private var hasTemplateDetails = false
    private var configuredModels = ""
    private lateinit var template: ModelTemplate
    private lateinit var feed: RecyclerView
    private lateinit var messageLayout: LinearLayoutManager
    private lateinit var messageAdapter: MessageAdapter
    private lateinit var input: EditText
    private lateinit var addButton: ImageButton
    private lateinit var addGlyph: RotateDrawable
    private lateinit var sendButton: ImageButton
    private lateinit var attachmentRow: FrameLayout
    private lateinit var draftThumb: ChatMediaThumbnail
    private var displayedAttachment: ChatAttachment? = null
    private var ownAvatar: Any = R.drawable.profile_avatar_thumbnail
    private lateinit var progress: TextView
    internal enum class EntryAction { DRAFT, SEND, ATTACH }
    private var entryAction = EntryAction.DRAFT
    private lateinit var attachmentMenu: ChatAttachmentMenu
    private lateinit var backNavigation: PageBackNavigation
    private var unregisterMenuBack: (() -> Unit)? = null
    private lateinit var chatPage: FrameLayout
    private var canUseChat = false
    private val recentPreview by lazy {
        val text = intent.getStringExtra(RECENT_TEXT).orEmpty()
        if (text.isBlank()) emptyList() else listOf(ChatMessage(text, outgoing = intent.getBooleanExtra(RECENT_OUTGOING, false)))
    }
    private val displayedMessages: List<ChatMessage>
        get() = if (state.needsHistory && state.messages.isEmpty()) recentPreview else state.messages

    private lateinit var accessCover: FrameLayout
    private var accessDialog: android.app.Dialog? = null
    private val membershipChanged: () -> Unit = { showMembership() }
    private val captures get() = File(cacheDir, "chat-captures")
    private var pendingCapture: File? = null
    private var previewAnchor: MessageAnchor? = null
    private var sourceHandoff: ResultReceiver? = null
    private val mediaTasks = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())

    private val mediaPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val media = ChatMediaPicker.attachment(result.data)
            if (media == null) {
                showNotice("无法读取选中的媒体")
            } else {
                prepareMedia(media) { ready ->
                    state.attachment = ready
                    updateComposer()
                }
            }
        }
    }
    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val photo = pendingCapture ?: return@registerForActivityResult
        pendingCapture = null
        if (saved && photo.length() > 0) {
            stageAttachment(captureUri(photo), "拍摄的照片.jpg")
        } else {
            photo.delete()
            if (saved) showNotice("未能读取拍摄的照片")
        }
    }
    private val notifyPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val cameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera() else showNotice("开启相机权限后可以拍摄")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, R.anim.page_hold_frame, R.anim.page_hold_frame)
        }
        sourceHandoff = IntentCompat.getParcelableExtra(intent, ON_CHAT_VISIBLE, ResultReceiver::class.java)
        intent.removeExtra(ON_CHAT_VISIBLE)
        val cover = intent.getIntExtra(TEMPLATE_COVER, 0)
        val selected = IntentCompat.getSerializableExtra(intent, "template", ModelTemplate::class.java) ?: ModelTemplateCategory.entries.firstNotNullOfOrNull { category ->
            category.templates.firstOrNull { it.cover == cover }
        }
        if (selected == null) {
            completeSourceHandoff(RESULT_CANCELED)
            finish()
            return
        }
        entryAction = EntryAction.entries.firstOrNull { it.name ==
            (savedInstanceState?.getString("entryAction") ?: intent.getStringExtra("entryAction")) } ?: EntryAction.DRAFT
        template = selected
        val conversationId = savedInstanceState?.getString("conversation") ?: intent.getStringExtra("conversation") ?: UUID.randomUUID().toString()
        val owner = AccountApi.token(this)
        val notificationOwner = intent.getStringExtra(ChatReplyNotifications.OWNER)
        if (notificationOwner != null && (owner.isEmpty() || notificationOwner != ChatReplyNotifications.ownerKey(owner))) {
            finish()
            return
        }
        state = ViewModelProvider(this)[ChatScreenState::class.java].bind(conversationId, owner) {
            ChatState(conversationId, owner, selected, intent.getStringExtra("conversationTitle").orEmpty()).apply {
                projectId = intent.getStringExtra("chatProject").orEmpty()
                draft = savedInstanceState?.getString("draft") ?: intent.getStringExtra("draft").orEmpty()
                needsHistory = savedInstanceState?.getBoolean("hasHistory") ?: intent.hasExtra("conversation")
            }
        }
        pendingCapture = savedInstanceState?.getString(PENDING_CAPTURE)?.let { File(captures, it) }
        previewAnchor = savedInstanceState?.messageAnchor(PREVIEW_ANCHOR)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.styleNavigationBar(isDarkTheme)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !isDarkTheme

        val session = AccountApi.token(this)
        if (session.isEmpty() || session != state.owner) { finish(); return }
        accessCover = FrameLayout(this).apply {
            isClickable = true
            isFocusableInTouchMode = true
        }
        buildChat(savedInstanceState)
        findViewById<FrameLayout>(android.R.id.content).addView(accessCover, FrameLayout.LayoutParams(MATCH, MATCH))
        setChatAccess(false, readOnly = true)
        AccountApi.onSignedOut(this) { finish() }
    }

    override fun onStart() {
        super.onStart()
        if (::accessCover.isInitialized && !isFinishing) {
            state.changed = renderChanges
            renderConversation()
            ChatMembershipCheck.observe(membershipChanged)
        }
    }

    private fun showMembership() {
        if (isFinishing || isDestroyed) return
        val session = AccountApi.token(this)
        if (session.isEmpty() || session != state.owner) { finish(); return }
        val active = ChatMembershipCheck.active(session)
        setChatAccess(active == true, readOnly = active == null)
        if (active == false) {
            if (accessDialog?.isShowing == true) return
            val dialog = SupportCodeDialog(this, true, null).apply { setOnCancelListener { finish() } }
            accessDialog = dialog
            dialog.show()
            AccountApi.async(SupportContact::load) { support ->
                if (dialog.isShowing && !isDestroyed && !isFinishing && session == AccountApi.token(this))
                    dialog.bindContact(support.getOrNull())
            }
        } else {
            accessDialog?.dismiss()
            accessDialog = null
            if (active == true && state.needsHistory && !state.busy) state.load(applicationContext)
            if (active == true && entryAction != EntryAction.DRAFT && !state.needsHistory) {
                val action = entryAction
                entryAction = EntryAction.DRAFT
                if (action == EntryAction.SEND) send() else attachmentMenu.setExpanded(true)
            }
        }
    }

    private fun setChatAccess(granted: Boolean, readOnly: Boolean = false) {
        canUseChat = granted
        val readable = granted || readOnly
        input.isEnabled = granted
        addButton.isEnabled = granted
        chatPage.importantForAccessibility = if (readable) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        chatPage.descendantFocusability = if (readable) ViewGroup.FOCUS_BEFORE_DESCENDANTS else ViewGroup.FOCUS_BLOCK_DESCENDANTS
        accessCover.isVisible = !readable
        if (!granted) {
            attachmentMenu.setExpanded(false, animate = false)
            if (input.hasFocus()) WindowCompat.getInsetsController(window, input).hide(WindowInsetsCompat.Type.ime())
            if (!readable) accessCover.requestFocus()
        }
        updateComposer()
    }

    override fun onStop() {
        if (::state.isInitialized && state.changed === renderChanges) {
            state.changed = null
        }
        ChatMembershipCheck.remove(membershipChanged)
        super.onStop()
    }

    private fun buildChat(savedInstanceState: Bundle?) {
        val root = column().apply {
            setBackgroundColor(pageColor)
            isFocusableInTouchMode = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val dismissKeyboard = View.OnClickListener {
            if (input.hasFocus()) {
                WindowCompat.getInsetsController(window, root).hide(WindowInsetsCompat.Type.ime())
                root.requestFocus()
            }
        }
        root.setOnClickListener(dismissKeyboard)
        val header = buildHeader()
        messageLayout = LinearLayoutManager(this)
        messageAdapter = MessageAdapter(dismissKeyboard)
        feed = RecyclerView(this).apply {
            layoutManager = messageLayout
            adapter = messageAdapter
            itemAnimator = null
            setHasFixedSize(true)
            setPaddingRelative(dp(15), dp(17), dp(15), dp(9))
            clipToPadding = false
            val blankTaps = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
                override fun onSingleTapUp(event: MotionEvent): Boolean {
                    dismissKeyboard.onClick(this@apply)
                    return true
                }
            })
            setOnTouchListener { _, event ->
                blankTaps.onTouchEvent(event)
                false
            }
            isVerticalScrollBarEnabled = false
            val radius = dp(SCROLL_CORNER)
            background = GradientDrawable().apply {
                setColor(pageColor)
                val corner = radius.toFloat()
                cornerRadii = floatArrayOf(corner, corner, corner, corner, 0f, 0f, 0f, 0f)
            }
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    // Extend the outline past the bottom of the feed to clip only the top corners.
                    outline.setRoundRect(0, 0, view.width, view.height + radius, radius.toFloat())
                }
            }
            clipToOutline = true
        }
        val composer = buildComposer()
        val jumpToLatest = iconButton("回到底部", ProfileIcon.CHEVRON_DOWN, 18, Color.WHITE, ::jumpToLatest).apply {
            background = RippleDrawable(ColorStateList.valueOf(0x33ffffff), rounded(20, 0xaa000000.toInt()), null)
            visibility = View.INVISIBLE
        }
        fun updateJumpToLatest() {
            jumpToLatest.visibility = if (feed.height > 0 && distanceFromEnd() > dp(24)) View.VISIBLE else View.INVISIBLE
        }
        feed.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) = updateJumpToLatest()
        })
        feed.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateJumpToLatest() }
        root.addView(header, lineParams())
        root.addView(FrameLayout(this).apply {
            addView(View(context).apply { setBackgroundColor(toolbarColor) },
                FrameLayout.LayoutParams(MATCH, dp(SCROLL_CORNER), Gravity.TOP))
            addView(feed, FrameLayout.LayoutParams(MATCH, MATCH))
            addView(jumpToLatest, FrameLayout.LayoutParams(dp(36), dp(36), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                bottomMargin = dp(8)
            })
        }, LinearLayout.LayoutParams(MATCH, 0, 1f))
        root.addView(composer, lineParams())
        val host = FrameLayout(this).apply { addView(root, FrameLayout.LayoutParams(MATCH, MATCH)) }
        backNavigation = PageBackNavigation(this, host)
        installAttachmentMenu(host)
        chatPage = host
        setContentView(host)
        loadModelLabel()
        renderConversation()
        if (savedInstanceState == null) backNavigation.enterFromRight { completeSourceHandoffAfterDraw(host) }
        else completeSourceHandoffAfterDraw(host)
        root.requestFocus()
        var previousImeBottom = 0
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            header.setPaddingRelative(dp(3), bars.top + dp(2), dp(14), dp(2))
            view.setPadding(bars.left, 0, bars.right, maxOf(bars.bottom, ime.bottom))
            if (ime.bottom > previousImeBottom && input.hasFocus() && previewAnchor == null) alignLatestMessage()
            previousImeBottom = ime.bottom
            insets
        }
        ViewCompat.requestApplyInsets(root)
        savedInstanceState?.messageAnchor(CHAT_ANCHOR)?.let(::restoreAnchor)
    }

    private fun completeSourceHandoffAfterDraw(host: View) {
        if (sourceHandoff == null) return
        // The template card stays under the moving chat until the chat fully covers it.
        host.doOnPreDraw {
            val notifySource = Runnable { completeSourceHandoff(RESULT_OK) }
            if (Build.VERSION.SDK_INT >= 29 && host.isHardwareAccelerated) {
                host.viewTreeObserver.registerFrameCommitCallback(notifySource)
            } else {
                host.postOnAnimation(notifySource)
            }
        }
    }

    private fun completeSourceHandoff(resultCode: Int) {
        val source = sourceHandoff
        sourceHandoff = null
        source?.send(resultCode, null)
    }

    private fun buildHeader() = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPaddingRelative(dp(3), dp(2), dp(14), dp(2))
        setBackgroundColor(toolbarColor)
        addView(iconButton("返回", ProfileIcon.BACK, 22, ink) { backNavigation.close() }, LinearLayout.LayoutParams(dp(44), dp(44)))
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(44)
            isFocusable = true
            contentDescription = "查看模板详情，${template.title}"
            setOnClickListener {
                val lastModel = state.messages.lastOrNull { !it.outgoing && it.model.isNotBlank() }?.model.orEmpty()
                TemplateDetailsActivity.open(this@ModelTemplateChatActivity, template, hasTemplateDetails, lastModel)
            }
            headerAvatar = avatar(template.artwork, 30)
            addView(headerAvatar, LinearLayout.LayoutParams(dp(30), dp(30)))
            addView(column().apply {
                headerTitle = label(template.title, 14f, ink, 720).apply {
                    isSingleLine = true
                    ellipsize = TextUtils.TruncateAt.END
                    ViewCompat.setAccessibilityHeading(this, true)
                }
                addView(headerTitle, lineParams())
                modelLabel = label("", 10f, muted).apply {
                    isSingleLine = true
                    ellipsize = TextUtils.TruncateAt.END
                }
                addView(modelLabel, lineParams(2))
            }, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(8) })
            addView(ImageView(context).apply {
                setImageDrawable(ProfileIcon.CHEVRON.drawable(muted, dp(13)))
            }, LinearLayout.LayoutParams(dp(13), dp(13)))
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
    }

    private fun buildComposer() = column().apply {
        setPaddingRelative(dp(12), dp(6), dp(10), dp(5))
        progress = label("", 12f, muted).apply {
            setPadding(dp(6), dp(4), dp(6), dp(4))
            setOnClickListener {
                if (canUseChat && !state.busy && state.owner.isNotEmpty()) {
                    if (state.needsHistory) state.load(applicationContext)
                    else state.retry(applicationContext)
                }
            }
        }
        addView(progress, lineParams())
        attachmentRow = FrameLayout(context).apply {
            draftThumb = ChatMediaThumbnail(context)
            addView(draftThumb, FrameLayout.LayoutParams(dp(78), dp(64), Gravity.START or Gravity.BOTTOM))
            addView(iconButton("移除附件", ProfileIcon.CLOSE, 12, Color.WHITE) {
                state.attachment = null
                updateComposer()
            }.apply { background = rounded(12, 0xd62b3037.toInt()) },
                FrameLayout.LayoutParams(dp(23), dp(23), Gravity.TOP or Gravity.END))
        }
        addView(attachmentRow, LinearLayout.LayoutParams(dp(86), dp(72)).apply {
            marginStart = dp(2)
            bottomMargin = dp(3)
        })
        addView(LinearLayout(context).apply {
            gravity = Gravity.BOTTOM
            input = EditText(context).apply {
                hint = "输入消息"
                setTextColor(ink)
                setHintTextColor(muted)
                textSize = 14f
                typeface = AppTypography.face(context, 500)
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                    InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                maxLines = 4
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                minimumHeight = dp(40)
                setPaddingRelative(dp(14), dp(9), dp(14), dp(9))
                background = rounded(18, surface)
                setText(state.draft)
                setSelection(length())
                doAfterTextChanged {
                    state.draft = it.toString()
                    updateComposer()
                }
            }
            addView(input, LinearLayout.LayoutParams(0, WRAP, 1f).apply { bottomMargin = dp(2) })
            addButton = iconButton("添加附件", ProfileIcon.ADD, 19, Color.WHITE) {
                attachmentMenu.setExpanded(!attachmentMenu.expanded)
            }.apply {
                background = circleButton(BLUE)
                val plus = drawable
                addGlyph = RotateDrawable().apply {
                    setDrawable(plus)
                    fromDegrees = 0f
                    toDegrees = 45f
                }
                setImageDrawable(addGlyph)
            }
            addView(addButton, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginStart = dp(2) })
            sendButton = iconButton("发送", ProfileIcon.ARROW_UP, 19, Color.WHITE, ::send).apply {
                background = null
            }
            addView(sendButton, LinearLayout.LayoutParams(dp(44), dp(44)))
        }, lineParams(3))
        addView(label("内容由AI生成，仅供参考", 10f, muted).apply {
            gravity = Gravity.CENTER
        }, lineParams(5))
        updateComposer()
    }

    private fun installAttachmentMenu(host: FrameLayout) {
        val back = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() = attachmentMenu.setExpanded(false)
        }
        onBackPressedDispatcher.addCallback(this, back)
        attachmentMenu = ChatAttachmentMenu(host, addButton, onExpandedChanged = { open ->
            addButton.contentDescription = if (open) "关闭附件菜单" else "添加附件"
            back.isEnabled = open
            if (Build.VERSION.SDK_INT >= 33) {
                if (open && unregisterMenuBack == null) {
                    val dispatcher = onBackInvokedDispatcher
                    val callback = OnBackInvokedCallback { attachmentMenu.setExpanded(false) }
                    dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback)
                    unregisterMenuBack = { dispatcher.unregisterOnBackInvokedCallback(callback) }
                } else if (!open) {
                    unregisterMenuBack?.invoke()
                    unregisterMenuBack = null
                }
            }
        }, onProgress = { addGlyph.level = (it * 10_000).roundToInt() }, onAction = ::openAttachmentAction)
        host.addView(attachmentMenu, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    override fun onPause() {
        if (::attachmentMenu.isInitialized) attachmentMenu.setExpanded(false, animate = false)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        val session = AccountApi.token(this)
        if (!::state.isInitialized || session.isEmpty() || state.owner != session) { finish(); return }
        if (::feed.isInitialized) refreshChatProfile()
    }

    private fun refreshChatProfile() {
        val avatarPath = AccountApi.profile(this).optString("avatar")
        val profileArtwork = avatarPath.takeIf { it.isNotBlank() }?.let(AccountApi::imageUrl) ?: R.drawable.profile_avatar_thumbnail
        if (profileArtwork != ownAvatar) {
            ownAvatar = profileArtwork
            messageAdapter.notifyDataSetChanged()
        }
        val anchor = previewAnchor ?: return
        restoreAnchor(anchor)
        feed.doOnPreDraw {
            if (captureAnchor() != anchor) restoreAnchor(anchor)
            previewAnchor = null
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (!::state.isInitialized) { super.onSaveInstanceState(outState); return }
        outState.putString("entryAction", entryAction.name)
        outState.putString("conversation", state.id)
        outState.putString("draft", state.draft.take(16000))
        outState.putBoolean("hasHistory", state.needsHistory || state.messages.isNotEmpty() || state.busy)
        outState.putString(PENDING_CAPTURE, pendingCapture?.name)
        previewAnchor?.let { outState.putIntArray(PREVIEW_ANCHOR, intArrayOf(it.position, it.offset)) }
        if (::feed.isInitialized) captureAnchor()?.let {
            outState.putIntArray(CHAT_ANCHOR, intArrayOf(it.position, it.offset))
        }
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        completeSourceHandoff(RESULT_CANCELED)
        ChatMembershipCheck.remove(membershipChanged)
        accessDialog?.dismiss()
        mediaTasks.cancel()
        if (::backNavigation.isInitialized) backNavigation.dispose()
        super.onDestroy()
    }

    private fun openAttachmentAction(action: ChatAttachmentMenu.Action) {
        when (action) {
            ChatAttachmentMenu.Action.PHOTO -> ChatMediaPicker.open(this, ChatMediaKind.IMAGE, mediaPicker)
            ChatAttachmentMenu.Action.VIDEO -> ChatMediaPicker.open(this, ChatMediaKind.VIDEO, mediaPicker)
            ChatAttachmentMenu.Action.CAMERA -> {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    launchCamera()
                } else {
                    cameraPermission.launch(Manifest.permission.CAMERA)
                }
            }
        }
    }

    private fun launchCamera() {
        if (pendingCapture != null) return
        val message = try {
            if (!captures.isDirectory && !captures.mkdirs()) throw IOException()
            val photo = File.createTempFile("photo-", ".jpg", captures)
            pendingCapture = photo
            camera.launch(captureUri(photo))
            return
        } catch (_: ActivityNotFoundException) {
            "当前设备没有可用的相机"
        } catch (_: IOException) {
            "无法创建照片文件"
        } catch (_: SecurityException) {
            "无法打开相机，请检查相机权限"
        }
        pendingCapture?.delete()
        pendingCapture = null
        showNotice(message)
    }

    private fun captureUri(file: File) = FileProvider.getUriForFile(this, "$packageName.chat-captures", file)

    private fun stageAttachment(uri: Uri, name: String) {
        prepareMedia(ChatAttachment(uri, name, ChatMediaKind.IMAGE)) {
            state.attachment = it
            updateComposer()
        }
    }

    private fun prepareMedia(attachment: ChatAttachment, onReady: (ChatAttachment) -> Unit) {
        val context = applicationContext
        mediaTasks.launch {
            val ready = try {
                withContext(Dispatchers.IO) {
                    attachment.prepareForUpload(context)
                }
            } catch (e: java.io.IOException) {
                showNotice(chatFailureText(e))
                return@launch
            } catch (_: SecurityException) {
                showNotice("无法读取附件，请重新选择")
                return@launch
            }
            onReady(ready)
        }
    }

    private fun updateComposer() {
        val attachment = state.attachment
        if (displayedAttachment != attachment) {
            displayedAttachment = attachment
            if (attachment == null) draftThumb.clear()
            else draftThumb.bind(attachment, "预览${attachment.kind.label}", null) { previewAttachment(attachment) }
        }
        attachmentRow.isVisible = attachment != null
        progress.text = state.status
        progress.isVisible = state.status.isNotEmpty()
        val ready = canUseChat && !state.busy && !state.needsHistory && (state.draft.isNotBlank() || attachment != null)
        if (sendButton.background != null && sendButton.isEnabled == ready) return
        sendButton.isEnabled = ready
        sendButton.background = circleButton(if (ready) BLUE else if (isDarkTheme) 0xff414348.toInt() else 0xffcbd0d8.toInt())
        sendButton.setColorFilter(if (ready) Color.WHITE else if (isDarkTheme) 0xffc4c9cf.toInt() else 0xff454e59.toInt())
    }

    private fun send() {
        if (!canUseChat) return
        val text = state.draft.trim()
        val attachment = state.attachment
        if (text.isEmpty() && attachment == null) return
        if (AccountApi.token(this).isEmpty()) { LoginActivity.open(this, true); return }
        state.submit(applicationContext, template, text, attachment)
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            val prefs = getSharedPreferences("chat_notifications", MODE_PRIVATE)
            if (!prefs.getBoolean("asked", false)) {
                prefs.edit().putBoolean("asked", true).apply()
                notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private var renderedLast: ChatMessage? = null
    private var renderedCount = 0
    private fun loadModelLabel() {
        if (!template.remote) {
            configuredModels = if (intent.hasExtra("conversation")) "" else "自动选择模型"
            return
        }
        if (template.videoReverseId.isNotBlank() && !intent.hasExtra("conversation") && template.models.isNotEmpty()) {
            configuredModels = "反推模型 · " + template.models.joinToString("、") { it.name }
            updateModelLabel()
        }
        AccountApi.async({ TemplateDirectory.detail(template) }) { result ->
            if (isFinishing || isDestroyed) return@async
            configuredModels = result.fold({ current ->
                val greetingChanged = template.description != current.description
                val artworkChanged = template.artwork != current.artwork
                if (artworkChanged) {
                    Glide.with(this).load(current.artwork).override(dp(30)).into(headerAvatar)
                }
                template = current
                if (artworkChanged || greetingChanged) messageAdapter.notifyDataSetChanged()
                if (greetingChanged && state.messages.isEmpty() && input.hasFocus() &&
                    ViewCompat.getRootWindowInsets(feed)?.isVisible(WindowInsetsCompat.Type.ime()) == true) {
                    alignLatestMessage()
                }
                hasTemplateDetails = true
                headerTitle.text = current.title
                (headerAvatar.parent as View).contentDescription = "查看模板详情，${current.title}"
                val names = current.models.map { it.id }.distinct()
                if (names.isEmpty()) "未配置模型" else (if (current.videoReverseId.isNotEmpty()) "反推模型 · " else "模板模型 · ") + names.joinToString("、")
            }, { if (it is AppApi.ApiError && it.status == 404) "模板已下架" else "暂未获取模型" })
            updateModelLabel()
        }
    }

    private fun updateModelLabel() {
        val actual = state.messages.lastOrNull { !it.outgoing && it.model.isNotBlank() }?.model
        val text = actual?.let { "回复模型 · $it" } ?: configuredModels
        modelLabel.text = text
        modelLabel.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun renderConversation() {
        val rows = displayedMessages
        val next = rows.lastOrNull()
        if (renderedCount == rows.size && next?.streaming == true && !next.thinking &&
            renderedLast?.streaming == true && renderedLast?.thinking == false && next !== renderedLast) {
            val follow = distanceFromEnd() <= dp(36) && feed.scrollState == RecyclerView.SCROLL_STATE_IDLE
            renderedLast = next
            messageAdapter.notifyItemChanged(messageAdapter.itemCount - 1, "stream")
            if (follow) feed.doOnPreDraw {
                val distance = distanceFromEnd()
                if (distance in 1 until Int.MAX_VALUE && feed.scrollState == RecyclerView.SCROLL_STATE_IDLE) feed.scrollBy(0, distance)
            }
            return
        }
        updateModelLabel()
        if (state.owner.isNotEmpty() && AccountApi.token(this) != state.owner) { finish(); return }
        if (input.text.toString() != state.draft) input.setText(state.draft)
        if (renderedCount != rows.size) {
            val animateNew = state.busy && rows.size == renderedCount + 1 && rows.last().outgoing
            renderedCount = rows.size
            messageAdapter.notifyDataSetChanged()
            alignLatestMessage()
            if (animateNew) {
                val position = messageAdapter.itemCount - 1
                feed.doOnPreDraw {
                    messageLayout.findViewByPosition(position)?.let { row ->
                        flyInMessage(row, IntArray(2).also(input::getLocationInWindow)[1])
                    }
                }
            }
        } else if (next != null && next !== renderedLast) {
            val follow = distanceFromEnd() <= dp(36) && feed.scrollState != RecyclerView.SCROLL_STATE_DRAGGING
            messageAdapter.notifyItemChanged(messageAdapter.itemCount - 1)
            if (follow) alignLatestMessage()
        }
        renderedLast = next
        updateComposer()
    }

    private fun alignLatestMessage() {
        feed.stopScroll()
        val last = messageAdapter.itemCount - 1
        if (last < 0) return
        if (messageLayout.findViewByPosition(last) == null) messageLayout.scrollToPositionWithOffset(last, 0)
        feed.doOnPreDraw {
            val remaining = distanceFromEnd()
            if (remaining in 1 until Int.MAX_VALUE) feed.scrollBy(0, remaining)
        }
    }

    private fun distanceFromEnd(): Int {
        val last = messageLayout.findViewByPosition(messageAdapter.itemCount - 1) ?: return Int.MAX_VALUE
        return messageLayout.getDecoratedBottom(last) - (feed.height - feed.paddingBottom)
    }

    private fun jumpToLatest() {
        val last = messageAdapter.itemCount - 1
        feed.stopScroll()
        if (last - messageLayout.findLastVisibleItemPosition() > 24) {
            messageLayout.scrollToPositionWithOffset(last, 0)
            feed.doOnPreDraw {
                val remaining = distanceFromEnd()
                if (remaining in 1 until Int.MAX_VALUE) feed.scrollBy(0, remaining)
            }
        } else {
            messageLayout.startSmoothScroll(object : LinearSmoothScroller(this) {
                override fun getVerticalSnapPreference() = SNAP_TO_END
            }.apply { targetPosition = last })
        }
    }

    private fun captureAnchor(): MessageAnchor? {
        val first = messageLayout.findFirstVisibleItemPosition()
        val row = messageLayout.findViewByPosition(first) ?: return null
        val margin = (row.layoutParams as RecyclerView.LayoutParams).topMargin
        return MessageAnchor(first, messageLayout.getDecoratedTop(row) - margin - feed.paddingTop)
    }

    private fun restoreAnchor(anchor: MessageAnchor) {
        if (anchor.position in 0 until messageAdapter.itemCount) {
            messageLayout.scrollToPositionWithOffset(anchor.position, anchor.offset)
        }
    }

    private fun Bundle.messageAnchor(key: String) = getIntArray(key)?.let { MessageAnchor(it[0], it[1]) }

    private inner class MessageAdapter(
        private val dismissKeyboard: View.OnClickListener,
    ) : RecyclerView.Adapter<MessageHolder>() {
        private val greetingCount get() = if (template.description.isBlank()) 0 else 1
        fun isGreeting(position: Int) = position < greetingCount
        private fun messageAt(position: Int) = if (isGreeting(position)) ChatMessage(template.description, outgoing = false)
            else displayedMessages[position - greetingCount]

        override fun getItemCount() = displayedMessages.size + greetingCount
        override fun getItemViewType(position: Int) = if (messageAt(position).outgoing) 1 else 0
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = MessageHolder(viewType == 1, dismissKeyboard)
        override fun onBindViewHolder(holder: MessageHolder, position: Int) = holder.bind(messageAt(position), position)
        override fun onBindViewHolder(holder: MessageHolder, position: Int, payloads: MutableList<Any>) {
            val row = messageAt(position)
            if (payloads.contains("stream") && holder.appendStream(row)) return
            holder.bind(row, position)
        }
        override fun onViewAttachedToWindow(holder: MessageHolder) = holder.attachMedia()
        override fun onViewDetachedFromWindow(holder: MessageHolder) = holder.detach()
        override fun onViewRecycled(holder: MessageHolder) = holder.recycle()
    }

    private inner class MessageHolder(private val outgoing: Boolean, dismissKeyboard: View.OnClickListener) :
        RecyclerView.ViewHolder(FrameLayout(this@ModelTemplateChatActivity)) {
        private val row = itemView as FrameLayout
        private val bubbleColor = if (outgoing) userBubble else surface
        private val bubbleBackground = rounded(16, bubbleColor)
        private val captionBackground by lazy { rounded(16, bubbleColor) }
        private val bubble = column().apply {
            gravity = if (outgoing) Gravity.END else Gravity.START
            background = bubbleBackground
        }
        private val caption = label("", 14f, ink).apply {
            setLineSpacing(dp(3).toFloat(), 1f)
            setOnClickListener(dismissKeyboard)
            isHapticFeedbackEnabled = false
            setOnLongClickListener { true }
        }
        private fun copyBody(text: String, notice: Int = R.string.chat_reply_copied) {
            getSystemService(android.content.ClipboardManager::class.java)
                .setPrimaryClip(android.content.ClipData.newPlainText("天境AI 回复", text))
            val screen = this@ModelTemplateChatActivity.findViewById<FrameLayout>(android.R.id.content)
            showLoginNotice(screen, notice, centered = true)
        }

        private val sections = column()
        private var sectionReader: ChatPromptSections? = null
        private var activeBody: TextView? = null

        private var sectionTitle = ""

        private fun startSection(title: String) {
            sectionTitle = title
            activeBody = null
            sections.addView(label(title, 16f, ink, 700).apply {
                ViewCompat.setAccessibilityHeading(this, true)
                setLineSpacing(dp(2).toFloat(), 1f)
            }, lineParams().apply {
                topMargin = if (sections.childCount > 0) dp(12) else 0
                bottomMargin = dp(5)
            })
        }

        private fun appendSectionBody(piece: String) {
            if (piece.isEmpty()) return
            val content = activeBody ?: newSectionBody().also { activeBody = it }
            content.append(piece)
        }

        private fun newSectionBody(): TextView {
            val title = sectionTitle
            val panel = column().apply {
                background = rounded(5, 0xff23262d.toInt())
                setPadding(dp(12), dp(1), dp(12), dp(10))
            }
            val content = label("", 13.5f, 0xffe1e5ed.toInt()).apply {
                typeface = android.graphics.Typeface.MONOSPACE
                setLineSpacing(dp(3).toFloat(), 1f)
                setText("", TextView.BufferType.EDITABLE)
                setOnLongClickListener { true }
            }
            panel.addView(LinearLayout(row.context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(label("text", 11f, 0xff9ca5b2.toInt()).apply {
                    typeface = android.graphics.Typeface.MONOSPACE
                }, LinearLayout.LayoutParams(0, WRAP, 1f))
                addView(label("复制", 12f, 0xff9fc7fa.toInt()).apply {
                    contentDescription = if (title.isEmpty()) "复制回复" else "复制$title"
                    gravity = Gravity.END or Gravity.CENTER_VERTICAL
                    minHeight = dp(32)
                    minWidth = dp(44)
                    setOnClickListener {
                        val value = content.text.toString()
                        if (value.isNotBlank()) copyBody(value)
                    }
                }, LinearLayout.LayoutParams(WRAP, WRAP))
            }, lineParams())
            panel.addView(content, lineParams())
            sections.addView(panel, lineParams())
            return content
        }

        private val copyAll = label(getString(R.string.chat_copy_all), 12f, muted).apply {
            gravity = Gravity.CENTER
            minHeight = dp(44)
            setPaddingRelative(dp(8), 0, dp(8), 0)
            compoundDrawablePadding = dp(5)
            setCompoundDrawablesRelativeWithIntrinsicBounds(ProfileIcon.COPY.drawable(muted, dp(16)), null, null, null)
            setOnClickListener {
                val reply = message ?: return@setOnClickListener
                val text = ChatPromptSections.plainText(reply.fullDraft.ifBlank { reply.text })
                if (text.isNotBlank()) copyBody(text, R.string.chat_all_copied)
            }
        }
        private val sending = android.widget.ProgressBar(row.context, null, android.R.attr.progressBarStyleSmall).apply {
            contentDescription = "正在发送"
            indeterminateTintList = ColorStateList.valueOf(muted)
        }
        private val resend = label("重试", 12f, 0xffdf5757.toInt()).apply {
            gravity = Gravity.CENTER
            contentDescription = "重新发送消息"
            minWidth = dp(38)
            minHeight = dp(38)
            setOnClickListener { if (canUseChat) message?.let { state.resend(applicationContext, template, it) } }
        }
        private val line = LinearLayout(row.context).apply {
            orientation = if (outgoing) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = if (outgoing) Gravity.END or Gravity.TOP else Gravity.START or Gravity.TOP
            if (outgoing) {
                addView(resend)
                addView(sending, LinearLayout.LayoutParams(dp(15), dp(15)).apply {
                    topMargin = dp(7); marginEnd = dp(5)
                })
            }
            addView(bubble, LinearLayout.LayoutParams(WRAP, WRAP))
        }
        private val deliveryObserver = Observer<Delivery?> { delivery -> showDelivery(delivery) }
        private val authorAvatar = avatar(if (outgoing) ownAvatar else template.artwork, 30)
        private var currentArtwork: Any = if (outgoing) ownAvatar else template.artwork
        private var thumbnail: ChatMediaThumbnail? = null
        private var message: ChatMessage? = null
        private var mediaAttached = false
        private val importObserver = Observer<ChatVideoImport.Status> { update ->
            thumbnail?.showVideoImport(update)
        }

        init {
            val side = if (outgoing) Gravity.END else Gravity.START
            row.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
            row.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            row.setOnClickListener(dismissKeyboard)
            row.addView(authorAvatar.apply {
                contentDescription = if (outgoing) "我的头像" else "模板头像"
            }, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.TOP or side).apply { topMargin = dp(2) })
            bubble.addView(caption, LinearLayout.LayoutParams(WRAP, WRAP))
            if (!outgoing) {
                sections.background = rounded(12, surface)
                sections.setPadding(dp(8), dp(10), dp(8), dp(8))
                line.addView(sections, lineParams())
                line.addView(copyAll, LinearLayout.LayoutParams(WRAP, WRAP).apply {
                    gravity = Gravity.END
                    topMargin = dp(2)
                })
            }
            row.addView(line, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP or side).apply {
                marginStart = dp(if (outgoing) 30 else 39)
                marginEnd = dp(if (outgoing) 35 else 8)
            })
        }

        fun appendStream(next: ChatMessage): Boolean {
            val old = message ?: return false
            sectionReader?.let { parser ->
                if (!old.streaming || !next.streaming || old.streamRevision != next.streamRevision || next.text.length < old.text.length) return false
                parser.append(next.text.substring(old.text.length))
                message = next
                return true
            }
            return false
        }

        fun bind(next: ChatMessage, position: Int) {
            detach()
            message = next
            val artwork = if (outgoing) ownAvatar else template.artwork
            if (currentArtwork != artwork) {
                currentArtwork = artwork
                Glide.with(authorAvatar).load(currentArtwork).override(dp(30)).into(authorAvatar)
            }
            (row.layoutParams as RecyclerView.LayoutParams).topMargin = if (position == 0) 0 else dp(12)
            val reply = !outgoing && !messageAdapter.isGreeting(position) && !next.thinking
            sections.removeAllViews()
            activeBody = null
            sectionTitle = ""
            sectionReader = null
            sections.isVisible = reply
            if (reply) {
                val parser = ChatPromptSections(::startSection, ::appendSectionBody)
                parser.append(next.text)
                if (next.streaming) sectionReader = parser else parser.finish()
            }
            copyAll.isVisible = reply && !next.streaming && sections.childCount > 0 &&
                (template.videoReverseId.isNotEmpty() || next.hasVideoAnalysis || next.fullDraft.isNotBlank())
            caption.setTextColor(if (next.thinking) muted else ink)
            caption.text = if (reply) "" else next.text
            caption.isVisible = caption.text.isNotEmpty()
            (caption.layoutParams as LinearLayout.LayoutParams).topMargin = if (next.attachment != null) dp(5) else 0
            val attachment = next.attachment
            val hasMedia = attachment != null
            bubble.isVisible = !reply
            bubble.background = if (hasMedia || next.thinking) null else bubbleBackground
            val bubbleHorizontal = if (hasMedia || next.thinking) 0 else dp(12)
            val bubbleVertical = if (hasMedia) 0 else dp(9)
            bubble.setPaddingRelative(bubbleHorizontal, bubbleVertical, bubbleHorizontal, bubbleVertical)
            val hasMediaCaption = hasMedia && caption.isVisible
            caption.background = if (hasMediaCaption) captionBackground else null
            val captionHorizontal = if (hasMediaCaption) dp(12) else 0
            val captionVertical = if (hasMediaCaption) dp(9) else 0
            caption.setPaddingRelative(captionHorizontal, captionVertical, captionHorizontal, captionVertical)
            if (attachment == null) {
                thumbnail?.isVisible = false
            } else {
                val thumb = thumbnail ?: ChatMediaThumbnail(row.context).also {
                    bubble.addView(it, 0, LinearLayout.LayoutParams(dp(158), WRAP))
                    thumbnail = it
                }
                val size = attachment.thumbnailSizeDp()
                val thumbWidth = dp(size.width)
                val thumbHeight = dp(size.height)
                if (thumb.layoutParams.width != thumbWidth || thumb.layoutParams.height != thumbHeight) {
                    thumb.updateLayoutParams<LinearLayout.LayoutParams> {
                        width = thumbWidth
                        height = thumbHeight
                    }
                }
                thumb.isVisible = true
            }
            showDelivery(next.delivery?.value)
            if (itemView.isAttachedToWindow) attachMedia()
        }

        fun attachMedia() {
            val bound = message ?: return
            if (mediaAttached) return
            mediaAttached = true
            bound.delivery?.observe(this@ModelTemplateChatActivity, deliveryObserver)
            val attachment = bound.attachment ?: return
            val thumb = thumbnail ?: return
            val videoImport = bound.videoImport
            val videoStatus = videoImport?.status?.value
            val cached = (videoStatus as? ChatVideoImport.Status.Ready)?.attachment
            thumb.bind(cached ?: attachment, mediaDescription(attachment), videoStatus) {
                when (val update = videoImport?.status?.value) {
                    is ChatVideoImport.Status.Ready -> previewAttachment(update.attachment)
                    ChatVideoImport.Status.Failed -> videoImport.start()
                    is ChatVideoImport.Status.Copying -> Unit
                    null -> previewAttachment(attachment)
                }
            }
            videoImport?.status?.observe(this@ModelTemplateChatActivity, importObserver)
            showDelivery(bound.delivery?.value)
        }

        private fun showDelivery(delivery: Delivery?) {
            sending.isVisible = delivery != null && !delivery.failed && message?.attachment == null
            resend.isVisible = delivery?.failed == true
            val file = message?.attachment ?: return
            val thumb = thumbnail ?: return
            if (delivery != null && !delivery.failed) thumb.showUpload(delivery.percent)
            else thumb.finishUpload(file.kind == ChatMediaKind.VIDEO)
        }

        fun detach() {
            row.animate().cancel()
            row.translationY = 0f
            row.translationX = 0f
            row.alpha = 1f
            if (!mediaAttached) return
            mediaAttached = false
            message?.delivery?.removeObserver(deliveryObserver)
            message?.videoImport?.status?.removeObserver(importObserver)
            thumbnail?.clear()
        }

        fun recycle() {
            detach()
            message = null
            sections.removeAllViews()
            sectionReader = null
            activeBody = null
            caption.text = ""
        }

        private fun mediaDescription(attachment: ChatAttachment) = "打开${attachment.kind.label} ${attachment.name}"
    }

    private fun previewAttachment(attachment: ChatAttachment) {
        feed.stopScroll()
        previewAnchor = captureAnchor()
        if (attachment.kind == ChatMediaKind.VIDEO) {
            ChatVideoPreviewActivity.open(this, attachment)
        } else {
            ChatPhotoPreviewActivity.open(this, attachment)
        }
    }

    private fun showNotice(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private fun avatar(resource: Any, size: Int) = ImageView(this).apply {
        background = rounded(size, userBubble)
        clipToOutline = true
        scaleType = ImageView.ScaleType.CENTER_CROP
        Glide.with(this@ModelTemplateChatActivity).load(resource).override(dp(size)).into(this)
    }

    private fun iconButton(title: String, icon: ProfileIcon, size: Int, tint: Int, action: () -> Unit) = ImageButton(this).apply {
        contentDescription = title
        scaleType = ImageView.ScaleType.CENTER
        setImageDrawable(icon.drawable(tint, dp(size)))
        setPadding(0, 0, 0, 0)
        background = RippleDrawable(ColorStateList.valueOf(0x226b7b98), null, rounded(24, Color.WHITE))
        setOnClickListener { action() }
    }

    private fun circleButton(color: Int) = InsetDrawable(
        RippleDrawable(ColorStateList.valueOf(0x32ffffff), rounded(100, color), null), dp(6),
    )

    private fun flyInMessage(row: View, composerTop: Int) {
        val location = IntArray(2).also(feed::getLocationInWindow)
        // Start just inside the feed so the keyboard and composer keep their own layers.
        val launchY = minOf(composerTop, location[1] + feed.height - dp(18))
        row.getLocationInWindow(location)
        row.translationY = (launchY - location[1]).coerceAtLeast(dp(12)).toFloat()
        row.translationX = dp(if (row.layoutDirection == View.LAYOUT_DIRECTION_RTL) -12 else 12).toFloat()
        row.alpha = 0.35f
        row.animate().alpha(1f).translationX(0f).translationY(0f).setDuration(450)
            .setInterpolator(PathInterpolator(0.24f, 0.68f, 0.30f, 1f)).start()
    }

    private fun label(value: String, size: Float, color: Int, weight: Int = 500) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = AppTypography.face(context, weight)
        includeFontPadding = false
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun lineParams(top: Int = 0) = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(top) }

    private fun rounded(radius: Int, color: Int) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(color)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private data class MessageAnchor(val position: Int, val offset: Int)

    internal data class ChatMessage(
        val text: String,
        val attachment: ChatAttachment? = null,
        val outgoing: Boolean = true,
        val videoImport: ChatVideoImport? = null,
        val model: String = "",
        val hasVideoAnalysis: Boolean = false,
        val fullDraft: String = "",
        val streaming: Boolean = false,
        val streamRevision: Int = 0,
        val thinking: Boolean = false,
        val key: String = "",
        val delivery: MutableLiveData<Delivery?>? = null,
    )

    internal data class Delivery(val percent: Int? = null, val failed: Boolean = false)

    internal class ChatState(val id: String, val owner: String, private var template: ModelTemplate,
                             val conversationTitle: String) {
        var projectId = ""
        var screens = 0
        val hasAcceptedMessage get() = pendingReply.isNotEmpty()
        var draft = ""
        var attachment: ChatAttachment? = null
        val messages = mutableListOf<ChatMessage>()

        var busy = false
        var needsHistory = false
        var status = ""
        var changed: (() -> Unit)? = null
        private var pendingReply = ""
        private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
        private val main = Handler(Looper.getMainLooper())
        private val thinkingRow get() = ChatMessage("天境AI思考中...", outgoing = false, streaming = true, thinking = true)

        fun submit(c: Context, template: ModelTemplate, text: String, file: ChatAttachment?) {
            if (busy || needsHistory || owner.isEmpty()) return
            val row = ChatMessage(text, file, key = UUID.randomUUID().toString(), delivery = MutableLiveData(Delivery()))
            draft = ""
            attachment = null
            sendRow(c, template, row)
        }

        fun resend(c: Context, template: ModelTemplate, row: ChatMessage) {
            if (busy || needsHistory || owner.isEmpty() || row.delivery?.value?.failed != true) return
            messages.remove(row)
            sendRow(c, template, row)
        }

        private fun sendRow(c: Context, template: ModelTemplate, row: ChatMessage) {
            val revealAt = android.os.SystemClock.elapsedRealtime() + 4000
            val delivery = checkNotNull(row.delivery)
            delivery.value = Delivery()
            messages.add(row)
            messages.add(thinkingRow)
            pendingReply = ""
            this.template = template
            ChatReplyTasks.begin(this, template)
            run("") {
                val mid = try {
                    withContext(Dispatchers.IO) {
                        ChatRepository.send(c, owner, id, row.key, template, row.text, row.attachment, projectId) { percent ->
                            main.post { if (delivery.value?.failed == false) delivery.value = Delivery(percent) }
                        }
                    }
                } catch (e: Exception) {
                    if (e is AppApi.ApiError && e.status in setOf(402, 403)) {
                        messages.remove(row)
                        if (draft.isBlank()) draft = row.text
                        if (attachment == null) attachment = row.attachment
                    } else {
                        delivery.value = Delivery(failed = true)
                    }
                    throw e
                }
                delivery.value = null
                pendingReply = mid
                generate(c, revealAt)
            }
        }

        fun load(c: Context) {
            run("正在加载对话…") {
                val saved = withContext(Dispatchers.IO) {
                    try { ChatRepository.messages(c, owner, id) }
                    catch (e: AppApi.ApiError) {
                        if (e.status != 404) throw e
                        emptyList()
                    }
                }
                messages.clear()
                messages.addAll(saved.map { it.row })
                needsHistory = false
                val last = saved.lastOrNull()?.takeIf { it.row.outgoing }
                pendingReply = last?.id.orEmpty()
                if (last?.replyState == "generating") generate(c)
                else status = if (last == null) "" else ((last.error.takeIf { it.isNotBlank() }?.let { chatFailureText(java.io.IOException(it)) } ?: "等待 AI 回复") + " · 点击重试")
            }
        }

        fun retry(c: Context) {
            if (pendingReply.isNotEmpty()) run("") { generate(c, android.os.SystemClock.elapsedRealtime() + 4000) }
        }

        private suspend fun generate(c: Context, revealAt: Long = 0L) = coroutineScope {
            status = ""
            ChatReplyTasks.begin(this@ChatState, template)
            if (messages.lastOrNull()?.thinking != true) messages.add(thinkingRow)
            changed?.invoke()
            val mid = pendingReply
            ChatReplyTasks.awaitingReply(this@ChatState, mid)
            val deltas = Channel<ReplyChunk>(Channel.UNLIMITED)
            var stageText = ""
            // Consume the network stream immediately while the initial thinking state is visible.
            val painter = launch {
                delay((revealAt - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L))
                var shown = 0
                val reply = LiveFilmReply()
                var revision = reply.revision
                while (true) {
                    if (shown == reply.visible.length) {
                        val first = deltas.receiveCatching().getOrNull() ?: break
                        reply.accept(first)
                    }
                    while (true) {
                        val more = deltas.tryReceive().getOrNull() ?: break
                        reply.accept(more)
                    }
                    status = stageText
                    val target = reply.visible
                    val reordered = revision != reply.revision
                    if (reordered || changed == null) shown = target.length
                    revision = reply.revision
                    val backlog = target.length - shown
                    if (backlog <= 0 && !reordered && changed != null) continue
                    // Catch up large bursts without holding a completed answer for seconds.
                    val step = (2 + backlog / 12).coerceAtMost(18)
                    shown = (shown + step).coerceAtMost(target.length)
                    if (shown < target.length && target[shown - 1].isHighSurrogate()) shown++
                    messages[messages.lastIndex] = ChatMessage(target.substring(0, shown), outgoing = false, streaming = true, streamRevision = revision)
                    changed?.invoke()
                    delay(20)
                }
            }
            try {
                val replies = withContext(Dispatchers.IO) {
                    try {
                        AccountApi.authorized(c, owner) {
                            AppApi.streamReply("${AppApi.conversations}/$id/messages/$mid/reply", owner, onProgress = { stage ->
                                main.post {
                                    val last = messages.lastOrNull()
                                    stageText = stage
                                    if (busy && pendingReply == mid && last?.streaming == true) {
                                        if (!last.thinking) status = stage
                                        else if (android.os.SystemClock.elapsedRealtime() >= revealAt && last.text != stage) {
                                            messages[messages.lastIndex] = last.copy(text = stage)
                                        }
                                        changed?.invoke()
                                    }
                                }
                            }) { delta ->
                                deltas.trySend(delta)
                            }
                        }
                        ChatRepository.messages(c, owner, id, mid)
                    } catch (error: IOException) {
                        if (error is AppApi.ApiError && error.status != 409) throw error
                        awaitSavedReply(c, mid, error)
                    }
                }
                check(replies.firstOrNull()?.row?.outgoing == false) { "未能读取回复" }
                deltas.close()
                painter.join()
                messages.removeAt(messages.lastIndex)
                messages.addAll(replies.map { it.row })
                status = ""
                pendingReply = ""
            } finally {
                deltas.cancel()
                painter.cancel()
            }
        }

        // Once claimed, the API continues generating even if this device loses the stream.
        // Read the original turn without submitting another generation or incurring a second charge.
        private suspend fun awaitSavedReply(c: Context, mid: String, cause: IOException): List<SavedMessage> {
            val after = (mid.toLong() - 1).toString()
            val deadline = android.os.SystemClock.elapsedRealtime() + 21 * 60_000L
            while (android.os.SystemClock.elapsedRealtime() < deadline) {
                val turns = try { ChatRepository.messages(c, owner, id, after) }
                catch (e: IOException) {
                    if (e is AppApi.ApiError && e.status in 400..499 && e.status != 429) throw e
                    delay(4000)
                    continue
                }
                val original = turns.firstOrNull { it.id == mid } ?: throw cause
                when (original.replyState) {
                    "complete" -> return turns.dropWhile { it.id == mid }
                    "failed" -> throw IOException(original.error.ifBlank { "回复失败，请重试" })
                    "generating" -> delay(2300)
                    else -> throw cause
                }
            }
            throw IOException("暂时无法确认回复状态，请重新打开对话查看")
        }

        private fun run(label: String, action: suspend () -> Unit) {
            if (busy) return
            busy = true
            status = label
            changed?.invoke()
            scope.launch {
                var succeeded = false
                try { action(); succeeded = true }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) {
                    if (messages.lastOrNull()?.streaming == true) messages.removeAt(messages.lastIndex)
                    val hint = when {
                        needsHistory || pendingReply.isNotEmpty() -> " · 点击重试"
                        e is AppApi.ApiError && e.status in setOf(402, 403) -> ""
                        else -> " · 点消息旁的重试"
                    }
                    status = chatFailureText(e) + hint
                    if (e is AppApi.ApiError && e.status == 403 && e.message.orEmpty().contains("会员")) {
                        ChatMembershipCheck.denied(owner)
                    }
                } finally {
                    busy = false
                    ChatReplyTasks.end(this@ChatState, succeeded)
                    changed?.invoke()
                    releaseIfUnused()
                }
            }
        }

        fun releaseIfUnused() {
            if (screens == 0 && !busy && ChatReplyTasks.find(owner, id) !== this) dispose()
        }

        fun dispose() {
            scope.cancel()
            messages.forEach { it.videoImport?.close() }
        }
    }

    companion object {
        private const val RECENT_TEXT = "recentMessageText"
        private const val RECENT_OUTGOING = "recentMessageOutgoing"
        private const val TEMPLATE_COVER = "templateCover"
        private const val ON_CHAT_VISIBLE = "onChatVisible"
        private const val PENDING_CAPTURE = "pendingCapture"
        private const val CHAT_ANCHOR = "chatAnchor"
        private const val PREVIEW_ANCHOR = "previewAnchor"
        private const val SCROLL_CORNER = 20
        private const val BLUE = 0xff0876ed.toInt()
        private const val MATCH = LinearLayout.LayoutParams.MATCH_PARENT
        private const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT

        fun open(context: Context, template: ModelTemplate, onChatVisible: () -> Unit) {
            launch(context, template, null, null, onChatVisible = onChatVisible)
        }

        fun launch(context: Context, template: ModelTemplate, conversation: RecentChat?, draft: String?, entryAction: EntryAction = EntryAction.DRAFT, projectId: String = "", onChatVisible: () -> Unit = {}) {
            if (!LoginActivity.requireSession(context, onChatVisible)) return
            val receiver = object : ResultReceiver(Handler(Looper.getMainLooper())) {
                private var callback: (() -> Unit)? = onChatVisible

                override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                    val action = callback
                    callback = null
                    action?.invoke()
                }
            }
            val options = ActivityOptions.makeCustomAnimation(context, R.anim.page_hold_frame, R.anim.page_hold_frame)
            context.startActivity(Intent(context, ModelTemplateChatActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .putExtra("chatProject", projectId).putExtra("template", template).putExtra("draft", draft).putExtra("entryAction", entryAction.name)
                .apply {
                    conversation?.let { row ->
                        putExtra("conversation", row.id)
                        putExtra("conversationTitle", row.title)
                        putExtra(RECENT_TEXT, row.lastMessage)
                        putExtra(RECENT_OUTGOING, row.lastOutgoing)
                    }
                }
                .putExtra(TEMPLATE_COVER, template.cover)
                .putExtra(ON_CHAT_VISIBLE, receiver), options.toBundle())
        }
    }
}
