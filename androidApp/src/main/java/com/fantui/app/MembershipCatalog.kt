package com.fantui.app

import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale

internal enum class MembershipSection { PLANS, COMPUTE }

internal fun membershipDuration(days: Int) = if (days == 9999) "永久" else "${days}天"

private fun JSONObject.badgeColor(key: String) = optString(key).takeIf { it.length == 7 && it.startsWith('#') }?.let {
    runCatching { Color.parseColor(it) }.getOrNull()
}

internal fun yuan(cents: Long) = BigDecimal.valueOf(cents, 2).stripTrailingZeros().toPlainString()
internal fun JSONArray.objects() = (0 until length()).map(::getJSONObject)

internal data class ProfilePlan(
    val id: String, val title: String, val group: String, val priceCents: Long, val days: Int,
    val features: List<String>, val bonus: Long, val badge: String, val accent: Int,
    val section: MembershipSection, val badgeColor: Int? = null, val badgeEndColor: Int? = null,
) {
    val price get() = yuan(priceCents)
    val credits get() = NumberFormat.getIntegerInstance(Locale.CHINA).format(bonus)
    val key get() = "${section.name}:$id"
}

internal data class MemberBenefitCard(val title: String, val subtitle: String, val iconUrl: String)
internal data class MemberBenefit(val name: String, val detail: String, val free: String, val member: String, val values: JSONObject) {
    fun value(plan: ProfilePlan) = values.optString(plan.id).ifBlank { member }
}

internal data class PurchaseNotice(val title: String, val content: String)

internal data class ComparisonSection(val name: String, val quantity: String, val rows: List<MemberBenefit>)

internal data class MembershipCatalog(
    val plans: List<ProfilePlan>, val products: List<ProfilePlan>, val comparisons: List<ComparisonSection>, val notices: List<PurchaseNotice>,
    val benefitSectionTitle: String, val benefitCards: List<MemberBenefitCard>, val membershipActive: Boolean = false,
) {
    companion object {
        fun load(): MembershipCatalog {
            val plans = AppApi.list(AppApi.plans).objects().mapIndexed { index, item ->
                val rows = item.getJSONArray("benefits")
                ProfilePlan(item.getString("id"), item.getString("name"), item.getString("groupName"),
                    item.getLong("priceCents"), item.getInt("durationDays"), (0 until rows.length()).map(rows::getString),
                    item.getLong("bonusCredits"), item.optString("promoBadge"), color(index), MembershipSection.PLANS,
                    item.badgeColor("promoBadgeColor"), item.badgeColor("promoBadgeEndColor"))
            }
            val products = AppApi.list(AppApi.products).objects().mapIndexed { index, item ->
                ProfilePlan(item.getString("id"), item.getString("name"), "", item.getLong("priceCents"), 0,
                    emptyList(), item.getLong("credits"), "", color(index + 2), MembershipSection.COMPUTE)
            }
            val guide = AppApi.request(AppApi.guide)
            val byGroup = guide.getJSONArray("comparisons").objects().groupBy(
                { it.optString("groupId") },
                { MemberBenefit(it.getString("name"), it.getString("detail"), it.getString("freeValue"),
                    it.getString("memberValue"), it.getJSONObject("planValues")) }
            )
            val sections = buildList {
                guide.optJSONArray("comparisonGroups")?.objects().orEmpty().forEach { group ->
                    val rows = byGroup[group.getString("id")].orEmpty()
                    if (rows.isNotEmpty()) add(ComparisonSection(group.getString("name"),
                        group.optString("quantityLabel").ifBlank { rows.size.toString() }, rows))
                }
                // Older guides returned ungrouped rows only.
                byGroup[""]?.let { add(ComparisonSection("会员专属权益", it.size.toString(), it)) }
            }
            val notices = guide.getJSONArray("purchaseNotices").objects().map {
                PurchaseNotice(it.getString("title"), it.getString("content"))
            }
            val cards = guide.optJSONArray("benefitCards")?.objects().orEmpty().map {
                val url = it.getString("iconUrl")
                val id = it.optString("id").toLongOrNull()
                val icon = if (id == null) AccountApi.imageUrl(url)
                    else AccountApi.versionedImageUrl(url, "/api/app/membership/benefits/$id/icon")
                MemberBenefitCard(it.getString("title"), it.getString("subtitle"), icon)
            }
            return MembershipCatalog(plans, products, sections, notices, guide.optString("benefitSectionTitle").ifBlank { "会员权益" }, cards)
        }

        private fun color(index: Int): Int {
            val colors = intArrayOf(0xff287afa.toInt(), 0xff7650f8.toInt(), 0xff079ac8.toInt(),
                0xffac6729.toInt(), 0xffba5287.toInt(), 0xff248870.toInt())
            return colors.getOrNull(index) ?: Color.HSVToColor(floatArrayOf((index * 137.5f) % 360f, .65f, .78f))
        }
    }
}
