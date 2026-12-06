package com.fantui.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import androidx.core.graphics.drawable.toBitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.graphics.Insets
import java.io.File
import kotlin.math.ceil

internal class InviteFriendsPage(
    context: Context,
    onBack: () -> Unit,
    saveWithDocumentPicker: (File) -> Unit,
) : ProfileSubpageView(context) {
    private val actions = ProfileActions(this) {}
    private val poster = InvitePoster(this, saveWithDocumentPicker)
    private val secondary = if (dark) 0xffbac2d1.toInt() else 0xff52627a.toInt()
    private val accent = if (dark) 0xff9cc3ff.toInt() else 0xff215ecb.toInt()
    private val accentSurface = if (dark) 0xff354258.toInt() else 0xffebf2ff.toInt()

    private val rewards = InviteRewardsView(context)
    private val scroll = ScrollView(context)
    private lateinit var codeLabel: TextView
    private lateinit var qrView: ImageView
    private lateinit var avatar: ImageView
    private lateinit var generate: Button
    private lateinit var bind: TextView
    private var qr: Bitmap? = null
    private var bindDialog: ConfirmationDialog? = null

    init {
        background = stage()

        val body = column().apply {
            addView(buildHero(), section())
            addView(rewards, section().apply {
                marginStart = dp(16)
                marginEnd = dp(16)
            })
            addView(buildCard(), section().apply {
                marginStart = dp(16)
                marginEnd = dp(16)
                topMargin = dp(16)
            })
        }
        scroll.apply {
            id = R.id.invite_friends_scroll
            clipToPadding = false
            isVerticalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            addView(body, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        val titleRoom = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 19f, resources.displayMetrics)
        val headerHeight = maxOf(dp(24), ceil(titleRoom).toInt())
        val touchHeight = maxOf(dp(48), headerHeight)
        // Only the compact header takes up space. The back button's touch area extends below it.
        addView(FrameLayout(context).apply {
            addView(scroll, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
                topMargin = headerHeight
            })
            addView(buildToolbar("邀请好友", 0, onBack, titleSizeSp = 15f,
                contentBottomInset = touchHeight - headerHeight),
                FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, touchHeight))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    override fun applyInsets(insets: Insets) {
        setPadding(insets.left, insets.top, insets.right, 0)
        scroll.setPadding(0, 0, 0, insets.bottom + dp(8))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        loadInvitation()
    }

    private fun loadInvitation() {
        generate.isEnabled = false
        bind.isEnabled = false
        rewards.showLoading()
        accountRequest(AppApi.invite, org.json.JSONObject()) { result ->
            result.onSuccess { data ->
                val code = data.getString("code")
                codeLabel.text = code
                val matrix = com.google.zxing.qrcode.QRCodeWriter().encode(code, com.google.zxing.BarcodeFormat.QR_CODE, 280, 280)
                val pixels = IntArray(matrix.width * matrix.height) {
                    if (matrix[it % matrix.width, it / matrix.width]) Color.BLACK else Color.WHITE
                }
                qr = Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
                qrView.setImageBitmap(qr)
                rewards.showRewards(data)
                generate.isEnabled = true
                val bound = data.optString("boundCode")
                bind.text = if (bound.isBlank()) "填写好友邀请码" else "已绑定好友邀请码  $bound"
                bind.isEnabled = bound.isBlank()
            }.onFailure {
                rewards.showError(it.accountMessage(), ::loadInvitation)
            }
        }
    }

    private fun bindInvitation() {
        val field = android.widget.EditText(context).apply {
            hint = "请输入好友的邀请码"
            setTextColor(Color.BLACK)
            setHintTextColor(Color.GRAY)
            setSingleLine()
            filters = arrayOf(android.text.InputFilter.LengthFilter(12), android.text.InputFilter.AllCaps())
        }
        var sending = false
        bindDialog = ConfirmationDialog(context, "绑定好友邀请码", field = field,
            secondary = ConfirmationDialog.Action("取消"),
            primary = ConfirmationDialog.Action("确认绑定") { dialog ->
                val code = field.text.toString().trim()
                if (sending) return@Action
                if (code.length !in listOf(7, 12)) { field.error = "请检查邀请码"; return@Action }
                sending = true
                field.isEnabled = false
                accountRequest(AppApi.bindInvite, org.json.JSONObject().put("code", code)) { result ->
                    sending = false
                    field.isEnabled = true
                    result.onSuccess {
                        dialog.dismiss()
                        loadInvitation()
                        (context as? KuiklyRenderActivity)?.refreshAccount()
                    }.onFailure { if (dialog.isShowing) field.error = it.accountMessage() }
                }
            })
        bindDialog?.show()
    }

    override fun onDetachedFromWindow() {
        bindDialog?.dismiss()
        poster.dismiss()
        super.onDetachedFromWindow()
    }

    private fun buildHero() = column().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(0, 0, 0, dp(11))
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(column().apply {
                addView(label(context.getString(R.string.app_name), 21f, ink, 800), section())
                addView(label(context.getString(R.string.invite_brand_english), 9f, ink, 750).apply {
                    letterSpacing = 0.10f
                }, section(3))
            }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
            addView(View(context).apply {
                setBackgroundColor(if (dark) 0xff566374.toInt() else 0xff9aaabe.toInt())
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LayoutParams(dp(1), dp(32)).apply {
                marginStart = dp(17)
                marginEnd = dp(14)
            })
            addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageResource(R.drawable.invite_campaign_mark)
                imageTintList = ColorStateList.valueOf(ink)
                contentDescription = context.getString(R.string.invite_campaign_name)
            }, LayoutParams(dp(122), dp(45)))
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(ImageView(context).apply {
            setImageResource(R.drawable.invite_retro_airplane)
            adjustViewBounds = true
            maxHeight = dp(174)
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, section(2))
    }

    private fun buildCard() = column().apply {
        background = surface(20, context.getColor(R.color.card_background))
        setPaddingRelative(dp(17), dp(17), dp(17), dp(16))

        addView(inviterRow(), section())
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(column().apply {
                addView(label(context.getString(R.string.invite_heading), 16f, ink, 750), section())
                addView(label(context.getString(R.string.invite_description), 11f, secondary, 500).apply {
                    setLineSpacing(dp(3).toFloat(), 1f)
                }, section(7))
            }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(ImageView(context).apply {
                qrView = this
                scaleType = ImageView.ScaleType.FIT_CENTER
                background = surface(9, Color.WHITE)
                contentDescription = context.getString(R.string.invite_scan_caption)
            }, LayoutParams(dp(70), dp(70)).apply { marginStart = dp(11) })
        }, section(16))
        addView(divider(), LayoutParams(LayoutParams.MATCH_PARENT, dp(1)).apply { topMargin = dp(16) })
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(capability(R.drawable.invite_ai_poster_icon, "邀请海报", "生成后保存"),
                LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(capability(R.drawable.invite_ai_scan_icon, "二维码", "扫码获取邀请码"),
                LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }, section(14))
        addView(Button(context).apply {
            generate = this
            isEnabled = false
            text = "生成邀请海报"
            isAllCaps = false
            textSize = 14f
            typeface = AppTypography.face(context, 700)
            setTextColor(Color.WHITE)
            stateListAnimator = null
            minimumHeight = dp(44)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = RippleDrawable(
                ColorStateList.valueOf(0x33ffffff),
                GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(0xff1b58ce.toInt(), 0xff3279ee.toInt())).apply { cornerRadius = dp(13).toFloat() },
                null,
            )
            setOnClickListener {
                qr?.let { bitmap -> poster.show(actions.nickname, codeLabel.text.toString(), bitmap, avatar.drawable?.toBitmap(128,128)) }
            }
        }, section(17))
        addView(label("填写好友邀请码", 13f, accent, 600).apply {
            bind = this
            isEnabled = false
            gravity = Gravity.CENTER
            minimumHeight = dp(44)
            setOnClickListener { bindInvitation() }
        }, section(4))
    }

    private fun inviterRow() = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(ImageView(context).apply {
            background = surface(21, accentSurface)
            clipToOutline = true
            avatar = this
            val path = AccountApi.profile(context).optString("avatar")
            com.bumptech.glide.Glide.with(this).load(path.takeIf(String::isNotBlank)?.let(AccountApi::imageUrl))
                .circleCrop().placeholder(R.drawable.profile_avatar_thumbnail).error(R.drawable.profile_avatar_thumbnail).into(this)
            scaleType = ImageView.ScaleType.CENTER_CROP
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(dp(42), dp(42)))
        addView(column().apply {
            addView(label(actions.nickname, 14f, ink, 750).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }, section())
            addView(label("邀请人", 11f, secondary, 500), section(4))
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(10) })
        addView(inviteCodePlaque(), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(8)
        })
    }

    private fun inviteCodePlaque() = column().apply {
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        minimumWidth = dp(80)
        minimumHeight = dp(40)
        val plate = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (dark) intArrayOf(0xff414b5c.toInt(), 0xff353e4e.toInt())
            else intArrayOf(0xfff3f7fd.toInt(), 0xffe7effc.toInt()),
        ).apply { cornerRadius = dp(10).toFloat() }
        val accentLine = surface(2, if (dark) 0xff85b6ff.toInt() else 0xff70a6f5.toInt())
        background = LayerDrawable(arrayOf(plate, accentLine)).apply {
            setLayerWidth(1, dp(2))
            setLayerHeight(1, dp(20))
            setLayerGravity(1, Gravity.START or Gravity.CENTER_VERTICAL)
            setLayerInsetStart(1, dp(8))
        }
        setPaddingRelative(dp(16), dp(6), dp(11), dp(6))
        addView(label(context.getString(R.string.invite_code_label), 9.5f, secondary, 600), section())
        addView(label("…", 12f, ink, 750).also { codeLabel = it }, section(3))
        setOnClickListener {
            if (qr != null) {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("邀请码", codeLabel.text))
                if (android.os.Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(context, "邀请码已复制", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun capability(@DrawableRes icon: Int, title: String, subtitle: String) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(ImageView(context).apply {
            setImageResource(icon)
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(dp(40), dp(40)))
        addView(column().apply {
            addView(label(title, 12f, ink, 700), section())
            addView(label(subtitle, 10f, secondary, 500), section(4))
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(7) })
    }

    private fun stage(): LayerDrawable {
        val base = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            if (dark) intArrayOf(pageSurface, pageSurface)
            else intArrayOf(0xffdfe7ef.toInt(), 0xffcdd8e5.toInt(), 0xffeaf0f7.toInt()),
        )
        val wash = GradientDrawable().apply {
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = dp(290).toFloat()
            setGradientCenter(0.63f, 0.28f)
            colors = intArrayOf(if (dark) 0x30306fc4 else 0x4fffffff, Color.TRANSPARENT)
        }
        return LayerDrawable(arrayOf(base, wash))
    }

    private fun divider() = View(context).apply {
        setBackgroundColor(context.getColor(R.color.card_divider))
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun surface(radius: Int, color: Int) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(color)
    }

    private fun column() = LinearLayout(context).apply { orientation = VERTICAL }

    private fun section(gap: Int = 0) = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(gap)
    }

    private fun label(value: String, size: Float, color: Int, weight: Int) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = AppTypography.face(context, weight)
        includeFontPadding = false
    }
}
