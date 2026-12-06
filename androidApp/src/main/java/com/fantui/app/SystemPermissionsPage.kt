package com.fantui.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

internal const val PERMISSION_BLOCK_HISTORY = "system_permission_blocks"

internal class SystemPermissionsPage(
    private val activity: Activity,
    onBack: () -> Unit,
    private val onRequest: (Array<String>, openSettings: () -> Unit) -> Unit,
) : ProfileSubpageView(activity) {
    private val actions = ProfileActions(this) {}
    private val history = activity.getSharedPreferences(PERMISSION_BLOCK_HISTORY, Context.MODE_PRIVATE)
    private val declaredPermissions by lazy { loadDeclaredPermissions() }
    private val secondary = if (dark) 0xffacbdd7.toInt() else 0xff536782.toInt()
    private val accent = if (dark) 0xff9dc0ff.toInt() else 0xff336abb.toInt()
    private val values = mutableMapOf<PermissionItem, TextView>()

    init {
        setBackgroundColor(if (dark) pageSurface else 0xfff2f3f5.toInt())
        addToolbar("系统权限管理", onBack)
        val body = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(10), dp(9), dp(10), dp(20))
            addView(label("点按权限项，可授权或打开系统设置。", 12f, secondary).apply {
                setPadding(dp(6), 0, dp(6), 0)
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            val card = LinearLayout(context).apply {
                orientation = VERTICAL
                background = rounded(10, if (dark) pageSurface else Color.WHITE).apply {
                    if (dark) setStroke(1, surfaceOutline)
                }
                clipToOutline = true
                PermissionItem.entries.forEachIndexed { index, item ->
                    if (index > 0) {
                        val line = View(context).apply {
                            setBackgroundColor(surfaceOutline)
                            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                        }
                        addView(line, LayoutParams(LayoutParams.MATCH_PARENT, 1).apply {
                            marginStart = dp(48)
                            marginEnd = dp(13)
                        })
                    }
                    addView(permissionRow(item), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
                }
            }
            addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            })
        }
        val scroll = ScrollView(context).apply {
            overScrollMode = OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            addView(body, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        refreshStatuses()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) refreshStatuses()
    }

    private fun permissionRow(item: PermissionItem) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(66)
        setPadding(dp(13), dp(10), dp(13), dp(10))
        addView(icon(item.icon, 21, accent), LayoutParams(dp(22), dp(22)))
        val description = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(label(item.title, 14f, ink, 600))
            addView(label(item.detail, 11f, secondary), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(5)
            })
        }
        addView(description, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(11) })
        val value = label("", 12f, secondary)
        values[item] = value
        addView(value, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(8)
            marginEnd = dp(6)
        })
        addView(icon(ProfileIcon.CHEVRON, 14, secondary), LayoutParams(dp(14), dp(14)))
        background = RippleDrawable(
            ColorStateList.valueOf(if (dark) 0x345a9fff else 0x1f4285f4),
            null,
            rounded(0, Color.WHITE),
        )
        isFocusable = true
        setOnClickListener { manage(item) }
    }

    @Suppress("DEPRECATION")
    private fun loadDeclaredPermissions() = context.packageManager
        .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        .requestedPermissions.orEmpty().toSet()

    internal fun refreshStatuses() {
        for ((item, label) in values) {
            val state = stateFor(item)
            label.text = state.label
            label.setTextColor(if (state == Status.ALLOWED || state == Status.ENABLED) accent else secondary)
        }
    }

    private fun permissionsFor(item: PermissionItem): List<String> = when (item) {
            PermissionItem.MICROPHONE -> listOf(Manifest.permission.RECORD_AUDIO)
            PermissionItem.CAMERA -> listOf(Manifest.permission.CAMERA)
            PermissionItem.MEDIA -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                context.applicationInfo.targetSdkVersion >= Build.VERSION_CODES.TIRAMISU
            ) {
                listOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
            } else listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            PermissionItem.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                listOf(Manifest.permission.POST_NOTIFICATIONS)
            } else emptyList()
    }

    private val supportsSelectedMedia get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED in declaredPermissions

    private fun manage(item: PermissionItem) {
        val permissions = permissionsFor(item).filter { it in declaredPermissions }
        val denied = permissions.filterNot(::isGranted)
        val canPrompt = denied.any { permission ->
            !history.getBoolean(permission, false) ||
                ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
        }
        val reselectMedia = item == PermissionItem.MEDIA && supportsSelectedMedia && denied.isNotEmpty() &&
            isGranted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        if (canPrompt || reselectMedia) {
            val request = if (item == PermissionItem.MEDIA && supportsSelectedMedia) {
                permissions + Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            } else denied
            onRequest(request.toTypedArray()) {
                if (isAttachedToWindow) openSettings(item)
            }
        } else {
            openSettings(item)
        }
    }

    private fun openSettings(item: PermissionItem) {
        if (item == PermissionItem.NOTIFICATIONS) {
            actions.openNotificationSettings()
        } else {
            actions.openAppPermissions()
        }
    }

    private fun stateFor(item: PermissionItem): Status {
        if (item == PermissionItem.NOTIFICATIONS) {
            return if (NotificationManagerCompat.from(context).areNotificationsEnabled()) Status.ENABLED else Status.DISABLED
        }
        val permissions = permissionsFor(item)
        val requested = permissions.filter { it in declaredPermissions }
        val granted = requested.count(::isGranted)
        val limitedMedia = item == PermissionItem.MEDIA && supportsSelectedMedia
        return when {
            granted == permissions.size -> Status.ALLOWED
            granted > 0 || (limitedMedia && isGranted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)) -> Status.PARTIAL
            requested.isEmpty() && !limitedMedia -> Status.NOT_REQUESTED
            else -> Status.DENIED
        }
    }

    private fun isGranted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun icon(symbol: ProfileIcon, size: Int, color: Int) = ImageView(context).apply {
        setImageDrawable(symbol.drawable(color, dp(size)))
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun label(value: String, size: Float, color: Int, weight: Int = 400) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = AppTypography.face(context, weight)
        includeFontPadding = false
    }

    private fun rounded(radius: Int, color: Int) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(color)
    }

    private enum class PermissionItem(val title: String, val detail: String, val icon: ProfileIcon) {
        MICROPHONE("麦克风", "录音与语音输入", ProfileIcon.MIC),
        CAMERA("相机", "拍摄照片或视频", ProfileIcon.CAMERA),
        MEDIA("照片与视频", "访问本机照片与视频", ProfileIcon.PHOTO),
        NOTIFICATIONS("通知", "接收应用通知", ProfileIcon.BELL),
    }

    private enum class Status(val label: String) {
        NOT_REQUESTED("未申请"), DENIED("未授权"), PARTIAL("部分授权"), ALLOWED("已授权"),
        ENABLED("已开启"), DISABLED("已关闭"),
    }
}
