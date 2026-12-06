package com.fantui.app

import android.animation.ValueAnimator
import android.app.ActivityOptions
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.PathInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.animation.doOnEnd
import androidx.core.view.ViewCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import kotlin.math.roundToInt

private enum class Avatar(val key: String, val label: String, val drawable: Int) {
    DEFAULT("default", "默认头像", R.drawable.profile_avatar_thumbnail),
    NARWHAL("narwhal", "独角鲸", R.drawable.profile_preset_narwhal),
    MUSHROOM("mushroom", "蓝蘑菇", R.drawable.profile_preset_mushroom),
    CHAMELEON("chameleon", "变色龙", R.drawable.profile_preset_chameleon),
    YETI("yeti", "小雪怪", R.drawable.profile_preset_yeti),
    CAT("cat", "雪鞋猫", R.drawable.profile_preset_cat),
    FOX("fox", "狐狸", R.drawable.profile_preset_fox),
    CORGI("corgi", "柯基", R.drawable.profile_preset_corgi),
}

private enum class ProfileGender(val key: String, val label: String, val heading: String, val art: Int) {
    MAN("male", "男", "MALE", R.drawable.profile_gender_man),
    WOMAN("female", "女", "FEMALE", R.drawable.profile_gender_woman);

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key }
    }
}

internal class ProfileSetupActivity : AppCompatActivity() {
    private val profile by lazy { AccountApi.profile(this) }
    private var savingProfile = false
    private val genderPicker get() = intent.getBooleanExtra(PICK_GENDER, false)
    private val dark by lazy { isDarkTheme }
    private val canvas by lazy { if (dark) 0xff151515.toInt() else 0xfff5f6f8.toInt() }
    private val surface by lazy { if (dark) 0xff333333.toInt() else Color.WHITE }
    private val ink by lazy { if (dark) 0xfff5f6f8.toInt() else 0xff172235.toInt() }
    private val secondary by lazy { if (dark) 0xffbdc4d1.toInt() else 0xff657084.toInt() }
    private val accent by lazy { if (dark) 0xff98bcff.toInt() else 0xff2764da.toInt() }
    private val blue = 0xff255ed2.toInt()
    private val edge by lazy { if (dark) 0xff494c51.toInt() else 0xffe1e5eb.toInt() }

    private lateinit var nav: PageBackNavigation
    private lateinit var page: LinearLayout
    private lateinit var portrait: ImageView
    private lateinit var portraitHeader: FrameLayout
    private lateinit var profileScroll: ScrollView
    private var scrollBeforeTyping = 0
    private var portraitMotion: ValueAnimator? = null
    private var keyboardVisible = false
    private val updateAvatarChoices = mutableListOf<(String) -> Unit>()
    private var photoReady = false
    private lateinit var nickname: EditText
    private lateinit var genderValue: TextView
    private var avatar = Avatar.DEFAULT.key
    private var gender: ProfileGender? = null

    private val photoPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri?.scheme == "content") {
            avatar = uri.toString()
            renderAvatar()
        }
    }
    private val chooseGender = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            gender = ProfileGender.from(result.data?.getStringExtra(GENDER))
            genderValue.text = gender?.label ?: "请选择"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (AccountApi.token(this).isEmpty()) { finish(); return }
        AccountApi.onSignedOut(this) { finish() }
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, R.anim.page_hold_frame, R.anim.page_hold_frame)
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.styleNavigationBar(dark)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !dark
        if (Build.VERSION.SDK_INT >= 29) window.isStatusBarContrastEnforced = false
        val root = FrameLayout(this).apply { setBackgroundColor(if (genderPicker) surface else canvas) }
        page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isFocusableInTouchMode = true
        }
        root.addView(page, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            val imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime())
            if (keyboardVisible && !imeVisible && ::nickname.isInitialized && nickname.hasFocus()) page.requestFocus()
            keyboardVisible = imeVisible
            if (imeVisible && ::nickname.isInitialized) nickname.post { revealNicknameIfCovered() }
            insets
        }
        nav = PageBackNavigation(this, root)
        header(if (genderPicker) "设置性别" else "完善资料")
        if (genderPicker) {
            gender = ProfileGender.from(savedInstanceState?.getString(GENDER) ?: intent.getStringExtra(GENDER))
            genderPage()
        } else {
            avatar = savedInstanceState?.getString(AVATAR) ?: profile.optString("avatar").ifEmpty { Avatar.DEFAULT.key }
            gender = ProfileGender.from(savedInstanceState?.getString(GENDER) ?: profile.optString("gender"))
            profilePage(savedInstanceState?.getString(NICKNAME) ?: profile.optString("name"))
        }
        setContentView(root)
        if (savedInstanceState == null) nav.enterFromRight(::onPageShown)
        else onPageShown()
    }

    override fun onResume() {
        super.onResume()
        if (AccountApi.token(this).isEmpty()) finish()
    }

    private fun onPageShown() {
        if (!intent.hasExtra(LOGIN_HANDOFF)) return
        page.doOnPreDraw { releaseLoginPage() }
        page.invalidate()
    }

    private fun releaseLoginPage() {
        if (intent.getLongExtra(LOGIN_HANDOFF, -1L) != handoffId) return
        val release = onProfileShown
        onProfileShown = null
        release?.invoke()
    }

    private fun header(title: String) {
        val bar = FrameLayout(this)
        bar.addView(text(title, 17, ink, 650), FrameLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT, Gravity.CENTER))
        bar.addView(icon(ProfileIcon.BACK, ink, 19).apply {
            contentDescription = "返回"
            background = touch(shape(0, 24))
            setOnClickListener { nav.close() }
        }, FrameLayout.LayoutParams(dp(48), MATCH_PARENT, Gravity.START).apply { marginStart = dp(4) })
        page.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, dp(48)))
    }

    private fun profilePage(initialName: String) {
        profileScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        page.addView(profileScroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        profileScroll.addView(form)
        portraitHeader = FrameLayout(this)
        portrait = ImageView(this).apply {
            background = shape(if (dark) 0xff273953.toInt() else 0xffe3ecff.toInt(), 100)
            clipToOutline = true
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        portraitHeader.addView(portrait, FrameLayout.LayoutParams(dp(132), dp(132), Gravity.CENTER))
        form.addView(portraitHeader, LinearLayout.LayoutParams(MATCH_PARENT, dp(184)))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(surface, 14)
            clipToOutline = true
            setPadding(0, dp(6), 0, 0)
        }
        form.addView(card, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(14), 0, dp(14), dp(16)) })
        card.addView(text("选择头像", 15, ink, 600).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), 0, 0, 0) },
            LinearLayout.LayoutParams(MATCH_PARENT, dp(46)))
        val avatarRow = LinearLayout(this).apply { setPadding(dp(13), 0, dp(9), dp(10)) }
        buildAvatarChoices(avatarRow)
        card.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(avatarRow)
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        renderAvatar()
        divider(card)
        val nicknameRow = fieldRow(card, "昵称")
        nickname = EditText(this).apply {
            id = View.generateViewId()
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            imeOptions = EditorInfo.IME_ACTION_DONE
            background = null
            setPadding(0, 0, 0, 0)
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(secondary)
            hint = "请输入昵称"
            setText(initialName)
            setOnFocusChangeListener { _, focused ->
                if (focused) scrollBeforeTyping = profileScroll.scrollY
                else if (profileScroll.paddingBottom > 0) {
                    profileScroll.setPadding(0, 0, 0, 0)
                    profileScroll.scrollTo(0, scrollBeforeTyping)
                }
                animatePortrait(focused)
            }
            setOnEditorActionListener { _, action, _ ->
                if (action != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false
                page.requestFocus()
                WindowCompat.getInsetsController(window, page).hide(WindowInsetsCompat.Type.ime())
                true
            }
        }
        nicknameRow.getChildAt(0).labelFor = nickname.id
        nicknameRow.addView(nickname, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        divider(card)
        val genderRow = fieldRow(card, "性别")
        genderValue = text(gender?.label ?: "请选择", 15, secondary).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        genderRow.addView(genderValue, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        genderRow.addView(icon(ProfileIcon.CHEVRON, secondary, 14), LinearLayout.LayoutParams(dp(20), MATCH_PARENT))
        genderRow.background = touch(shape(surface, 0))
        genderRow.setOnClickListener {
            page.requestFocus()
            WindowCompat.getInsetsController(window, page).hide(WindowInsetsCompat.Type.ime())
            val route = Intent(this, ProfileSetupActivity::class.java).putExtra(PICK_GENDER, true).putExtra(GENDER, gender?.key)
            chooseGender.launch(route, androidx.core.app.ActivityOptionsCompat.makeCustomAnimation(
                this, R.anim.page_hold_frame, R.anim.page_hold_frame))
        }

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(8), dp(24), dp(16))
        }
        footer.addView(text("资料将保存到当前账号", 12, secondary), LinearLayout.LayoutParams(MATCH_PARENT, dp(30)))
        footer.addView(text("保存资料", 15, Color.WHITE, 650).apply {
            background = touch(shape(blue, 24))
            setOnClickListener { saveProfile() }
        }, LinearLayout.LayoutParams(MATCH_PARENT, dp(46)))
        page.addView(footer)
    }

    private fun animatePortrait(compact: Boolean) {
        portraitMotion?.cancel()
        val startHeight = portraitHeader.layoutParams.height
        val endHeight = dp(if (compact) 92 else 184)
        if (startHeight == endHeight) return
        val startSize = portrait.layoutParams.width
        val endSize = dp(if (compact) 66 else 132)
        portraitMotion = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 230L
            interpolator = PathInterpolator(0.2f, 0f, 0.2f, 1f)
            addUpdateListener {
                val progress = it.animatedFraction
                val size = startSize + ((endSize - startSize) * progress).roundToInt()
                portrait.layoutParams = portrait.layoutParams.apply { width = size; height = size }
                portraitHeader.layoutParams = portraitHeader.layoutParams.apply {
                    height = startHeight + ((endHeight - startHeight) * progress).roundToInt()
                }
            }
            doOnEnd { if (compact) portraitHeader.doOnPreDraw { revealNicknameIfCovered() } }
            start()
        }
    }

    // A short window or tall IME can cover the editor even with the portrait collapsed.
    // Scroll only the form, and only by the distance the nickname is actually obscured.
    private fun revealNicknameIfCovered() {
        if (!keyboardVisible || !nickname.hasFocus() || portraitMotion?.isRunning == true) return
        val ime = ViewCompat.getRootWindowInsets(page)?.getInsets(WindowInsetsCompat.Type.ime()) ?: return
        val keyboardTop = window.decorView.height - ime.bottom
        val pos = IntArray(2)
        nickname.getLocationInWindow(pos)
        val overlap = pos[1] + nickname.height + dp(8) - keyboardTop
        if (overlap <= 0) return
        profileScroll.getLocationInWindow(pos)
        profileScroll.setPadding(0, 0, 0, (pos[1] + profileScroll.height - keyboardTop).coerceAtLeast(0))
        profileScroll.scrollBy(0, overlap)
    }

    private fun fieldRow(parent: LinearLayout, name: String): LinearLayout {
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
            addView(text(name, 15, ink, 550))
        }
        parent.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, dp(56)))
        return row
    }

    private fun divider(parent: LinearLayout) {
        parent.addView(View(this).apply { setBackgroundColor(edge) },
            LinearLayout.LayoutParams(MATCH_PARENT, dp(1)).apply { setMargins(dp(16), 0, dp(16), 0) })
    }

    private fun renderAvatar() {
        val preset = Avatar.entries.firstOrNull { it.key == avatar }
        val custom = preset == null
        val current = preset ?: Avatar.DEFAULT
        photoReady = !custom
        if (custom) {
            val requested = avatar
            Glide.with(this).load(Uri.parse(AccountApi.imageUrl(requested))).centerCrop().error(Avatar.DEFAULT.drawable)
                .listener(object : RequestListener<Drawable> {
                    override fun onResourceReady(resource: Drawable, model: Any, target: Target<Drawable>?,
                        source: DataSource, first: Boolean): Boolean {
                        if (avatar == requested) photoReady = true
                        return false
                    }

                    override fun onLoadFailed(error: GlideException?, model: Any?, target: Target<Drawable>, first: Boolean): Boolean {
                        if (avatar == requested) {
                            Toast.makeText(this@ProfileSetupActivity, "无法读取这张图片，请重新选择头像", Toast.LENGTH_SHORT).show()
                        }
                        return false
                    }
                }).into(portrait)
        } else {
            Glide.with(this).load(current.drawable).centerCrop().into(portrait)
        }
        portrait.contentDescription = "当前头像，" + if (custom) "自选图片" else current.label
        updateAvatarChoices.forEach { it(avatar) }
    }

    private fun buildAvatarChoices(avatarRow: LinearLayout) {
        for (entry in listOf(null) + Avatar.entries) {
            val cell = FrameLayout(this).apply {
                contentDescription = entry?.label ?: "上传头像"
                isFocusable = true
                setOnClickListener {
                    if (entry == null) photoPicker.launch(arrayOf("image/*"))
                    else {
                        avatar = entry.key
                        renderAvatar()
                    }
                }
            }
            val frame = FrameLayout(this)
            cell.addView(frame, FrameLayout.LayoutParams(dp(57), dp(57), Gravity.CENTER))
            if (entry == null) {
                val upload = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    addView(icon(ProfileIcon.CAMERA, secondary, 17), LinearLayout.LayoutParams(dp(20), dp(21)))
                    addView(text("上传头像", 9, secondary))
                }
                frame.addView(upload, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            } else {
                val image = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    background = shape(canvas, 30)
                    clipToOutline = true
                }
                frame.addView(image, FrameLayout.LayoutParams(dp(51), dp(51), Gravity.CENTER))
                Glide.with(this).load(entry.drawable).override(dp(52)).centerCrop().into(image)
            }
            val badge = icon(ProfileIcon.CHECK, Color.WHITE, 10).apply { background = shape(blue, 12, surface, 1) }
            cell.addView(badge, FrameLayout.LayoutParams(dp(17), dp(17), Gravity.BOTTOM or Gravity.END))
            updateAvatarChoices += { value ->
                val selected = if (entry == null) value.startsWith("content://") else value == entry.key
                cell.isSelected = selected
                frame.background = shape(if (entry == null) canvas else surface, 32, if (selected) accent else edge, if (selected) 2 else 1)
                badge.visibility = if (selected) View.VISIBLE else View.INVISIBLE
            }
            avatarRow.addView(cell, LinearLayout.LayoutParams(dp(60), dp(60)).apply { marginEnd = dp(8) })
        }
    }

    private fun genderPage() {
        val confirm = icon(ProfileIcon.CHEVRON, Color.WHITE, 26).apply {
            background = touch(shape(blue, 24))
            contentDescription = "确认性别"
            setOnClickListener {
                gender?.let { setResult(RESULT_OK, Intent().putExtra(GENDER, it.key)); nav.close() }
            }
        }
        val scroller = ScrollView(this).apply { isFillViewport = true; isVerticalScrollBarEnabled = false }
        page.addView(scroller, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(18), dp(16), dp(20))
        }
        scroller.addView(content)
        content.addView(View(this), LinearLayout.LayoutParams(1, 0, 0.48f))
        content.addView(text("请选择你的性别", 24, ink, 700))
        content.addView(text("选择后点箭头确认", 13, secondary), LinearLayout.LayoutParams(MATCH_PARENT, dp(35)))
        val choices = LinearLayout(this).apply { gravity = Gravity.CENTER }
        content.addView(choices, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(30) })
        val cardWidth = minOf(dp(120), (resources.displayMetrics.widthPixels - dp(66)) / 2)
        val refresh = mutableListOf<() -> Unit>()
        for (option in ProfileGender.entries) {
            val group = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                contentDescription = option.label
                isFocusable = true
            }
            val panel = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                clipToOutline = true
                setPadding(dp(3), dp(6), dp(3), dp(3))
            }
            val heading = text(option.heading, 17, ink, 750).apply { setTypeface(typeface, Typeface.BOLD_ITALIC); letterSpacing = 0.045f }
            panel.addView(heading, LinearLayout.LayoutParams(MATCH_PARENT, dp(31)))
            val art = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_END; setImageResource(option.art) }
            panel.addView(art, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            group.addView(panel, LinearLayout.LayoutParams(MATCH_PARENT, cardWidth + dp(32)))
            val tick = icon(ProfileIcon.CHECK, Color.WHITE, 12).apply { background = shape(blue, 10) }
            group.addView(tick, LinearLayout.LayoutParams(dp(19), dp(19)).apply { topMargin = dp(9) })
            choices.addView(group, LinearLayout.LayoutParams(cardWidth, WRAP_CONTENT).apply {
                if (option == ProfileGender.WOMAN) marginStart = dp(24)
            })
            refresh += {
                val active = gender == option
                group.isSelected = active
                val fill = if (active && !dark) 0xffedf3ff.toInt() else canvas
                panel.background = shape(fill, 16, if (active) accent else edge, if (active) 2 else 1)
                art.alpha = if (active) 1f else 0.64f
                heading.setTextColor(if (active) accent else secondary)
                tick.visibility = if (active) View.VISIBLE else View.INVISIBLE
                confirm.isEnabled = gender != null
                confirm.alpha = if (gender == null) 0.44f else 1f
            }
            group.setOnClickListener { gender = option; refresh.forEach { it() } }
        }
        refresh.forEach { it() }
        content.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        page.addView(confirm, LinearLayout.LayoutParams(dp(106), dp(48)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setMargins(0, dp(8), 0, dp(25))
        })
    }

    private fun saveProfile() {
        val name = nickname.text.toString().trim()
        if (name.isEmpty()) {
            nickname.requestFocus()
            nickname.error = "请输入昵称"
            return
        }
        if (savingProfile) return
        val selected = avatar
        if (selected.startsWith("content://") && !photoReady) {
            Toast.makeText(this, "请等头像显示后再保存，或重新选择头像", Toast.LENGTH_SHORT).show()
            return
        }
        val body = org.json.JSONObject().put("name", name).put("gender", gender?.key.orEmpty())
        savingProfile = true
        WindowCompat.getInsetsController(window, page).hide(WindowInsetsCompat.Type.ime())
        runAccountRequest(R.string.account_saving_profile, {
            if (selected != profile.optString("avatar")) {
                val preset = Avatar.entries.firstOrNull { it.key == selected }
                val bytes: ByteArray
                val mime: String
                if (preset != null) {
                    bytes = resources.openRawResource(preset.drawable).use { it.readBytes() }
                    mime = "image/webp"
                } else {
                    bytes = AccountApi.avatarJpeg(this, Uri.parse(selected))
                    mime = "image/jpeg"
                }
                body.put("avatarImage", "data:$mime;base64," + android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP))
            }
            AccountApi.update(this, body)
        }) { result ->
            savingProfile = false
            if (isFinishing || isDestroyed) return@runAccountRequest
            result.fold({
                setResult(RESULT_OK)
                Toast.makeText(this, "资料已保存", Toast.LENGTH_SHORT).show()
                nav.close()
            }, { Toast.makeText(this, it.localizedMessage ?: "保存失败，请重试", Toast.LENGTH_LONG).show() })
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(GENDER, gender?.key)
        if (!genderPicker && ::nickname.isInitialized) {
            outState.putString(AVATAR, avatar)
            outState.putString(NICKNAME, nickname.text.toString())
        }
    }

    override fun onDestroy() {
        portraitMotion?.cancel()
        if (isFinishing) releaseLoginPage()
        if (::nav.isInitialized) nav.dispose()
        super.onDestroy()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private fun text(value: String, size: Int, color: Int, weight: Int = 450) = TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(color)
        typeface = AppTypography.face(context, weight)
        includeFontPadding = false
        gravity = Gravity.CENTER
    }

    private fun icon(symbol: ProfileIcon, color: Int, size: Int) = ImageView(this).apply {
        scaleType = ImageView.ScaleType.CENTER
        setImageDrawable(symbol.drawable(color, dp(size)))
    }

    private fun shape(fill: Int, radius: Int, stroke: Int = 0, width: Int = 0) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        if (width > 0) setStroke(dp(width), stroke)
    }

    private fun touch(fill: GradientDrawable) = RippleDrawable(ColorStateList.valueOf(0x33799be2), fill, null)

    companion object {
        private const val LOGIN_HANDOFF = "loginHandoff"
        private var handoffId = 0L
        private var onProfileShown: (() -> Unit)? = null

        fun afterLogin(host: AppCompatActivity, onDestinationShown: () -> Unit) {
            if (AccountApi.profile(host).optBoolean("profileCompleted")) {
                onDestinationShown()
                return
            }
            handoffId++
            onProfileShown = onDestinationShown
            val page = Intent(host, ProfileSetupActivity::class.java).putExtra(LOGIN_HANDOFF, handoffId)
            val options = ActivityOptions.makeCustomAnimation(host, R.anim.page_hold_frame, R.anim.page_hold_frame)
            host.startActivity(page, options.toBundle())
        }

        private const val PICK_GENDER = "pick_gender"
        private const val AVATAR = "avatar"
        private const val NICKNAME = "nickname"
        private const val GENDER = "gender"
    }
}
