package com.fantui.app

import androidx.annotation.DrawableRes

internal enum class ModelTemplateCategory(val title: String) {
    TRENDING("趋势爆款"),
    PLATFORM("平台专属"),
    CLASSICS("经典沉淀"),
    CUSTOM("私人定制");

    val templates: List<ModelTemplate>
        get() = modelTemplates.getValue(this)
}

internal data class ModelTemplate(
    @DrawableRes val cover: Int,
    val title: String,
    val format: String,
    val description: String,
    val badge: String,
    val id: String = "",
    val coverUrl: String = "",
    val cornerColor: String = "#BD4D0B",
    val badgeColor: String = "#FFEFC7",
    val groupName: String = "",
    val version: String = "1.0",
    val models: List<TemplateModelInfo> = emptyList(),
    val videoReverseId: String = "",
) : java.io.Serializable {
    val artwork: Any get() = if (coverUrl.isEmpty()) cover else coverUrl
    val remote: Boolean get() = id.isNotEmpty() || videoReverseId.isNotEmpty()
    val key: String get() = if (videoReverseId.isNotBlank()) "video:$videoReverseId" else id.ifBlank { "local:$cover" }
}

internal data class TemplateModelInfo(
    val id: String, val name: String = id, val iconUrl: String = "", val source: String = "",
) : java.io.Serializable

private val modelTemplates = mapOf(
    ModelTemplateCategory.TRENDING to listOf(
        ModelTemplate(R.drawable.model_cover_03, "AI 剧情短片", "短剧", "从一个故事梗概出发，拆成有节奏的剧情、分镜和画面提示词。", "剧情分镜设计"),
        ModelTemplate(R.drawable.model_cover_04, "动物寓言短剧", "动画", "用拟人的动物讲一个带反转的短故事，让寓意藏在角色行动里。", "拟人寓言"),
        ModelTemplate(R.drawable.model_cover_05, "萌宠短视频", "宠物", "围绕幼宠的动作、表情和道具设计近景镜头，配上简短口播。", "萌宠近景"),
        ModelTemplate(R.drawable.model_cover_01, "古代黑白纪实故事", "纪实", "把成语或历史典故改写成固定机位观察的黑白短片。", "成语故事改编"),
        ModelTemplate(R.drawable.model_cover_06, "历史人物第一视角", "历史", "以人物所见所闻推进历史故事，区分史实和想象桥段，并写出分镜。", "历史第一视角"),
        ModelTemplate(R.drawable.model_cover_10, "宠物监控视角", "宠物", "用家中固定镜头讲述宠物的日常误会和结尾反转。", "固定机位叙事"),
        ModelTemplate(R.drawable.model_cover_12, "人生副本短剧", "短剧", "以一次选择开场，设计分支人生和每条分支的关键镜头。", "分支人生"),
        ModelTemplate(R.drawable.model_cover_14, "童年幻想短片", "短片", "把小时候想象过的场景改写成现实与幻想交替的镜头。", "童年奇想"),
        ModelTemplate(R.drawable.model_cover_16, "反差共情短片", "短片", "用第一人称呈现同一件事的两面，设计情绪转折和有说服力的细节。", "反差叙事"),
        ModelTemplate(R.drawable.model_cover_18, "风暴前夕", "风景", "写出暴风雨将至时的环境声、光线变化和纪实画面提示词。", "纪实风景"),
        ModelTemplate(R.drawable.model_cover_33, "拟人橘猫日记", "动画", "给爱折腾的橘猫设定职业和习惯，写一集有明确目标的小故事。", "拟人橘猫"),
        ModelTemplate(R.drawable.model_cover_34, "逆袭动漫短剧", "动画", "设计角色起点、关键选择和情节反转，输出适合竖屏的分镜。", "动漫逆袭"),
        ModelTemplate(R.drawable.model_cover_42, "水果蔬菜时装秀", "动画", "从果蔬的形状和配色提取服装元素，设计角色走秀和运镜。", "拟人食材"),
        ModelTemplate(R.drawable.model_cover_23, "识图提炼提示词", "识图", "根据你描述的图像拆解主体、构图、照明和材质，整理成可编辑的提示词。", "看图拆解"),
        ModelTemplate(R.drawable.model_cover_28, "文生图提示词", "图片", "把一句画面想法扩展成包含主体、镜头、色彩和细节的生图提示词。", "生图提示词"),
        ModelTemplate(R.drawable.model_cover_25, "短视频文案", "文案", "按平台、受众和时长写出开场钩子、正文和结尾。", "口播结构"),
        ModelTemplate(R.drawable.model_cover_30, "文案改写", "文案", "保留原意和事实，输出不同语气、长度与节奏的改写稿。", "多风格改写"),
        ModelTemplate(R.drawable.model_cover_35, "动物科普文案", "科普", "把动物习性写成易懂的科普短稿，并标出需要核对的事实。", "趣味动物科普"),
        ModelTemplate(R.drawable.model_cover_40, "图解万物", "图解", "把一个复杂对象拆成有标注的结构层级和科普插画提示。", "百科图解"),
    ),
    ModelTemplateCategory.PLATFORM to listOf(
        ModelTemplate(R.drawable.model_cover_02, "电商短视频", "带货", "根据商品信息安排开头、使用场景、卖点和行动提示。", "商品卖点拆解"),
        ModelTemplate(R.drawable.model_cover_07, "探店视频脚本", "探店", "按到店、体验、评价的顺序写口播和镜头，突出真实可验证的细节。", "全流程探店"),
        ModelTemplate(R.drawable.model_cover_11, "剧情带货短片", "带货", "把商品自然放进一段有冲突的情节，补齐展示镜头和口播。", "剧情植入"),
        ModelTemplate(R.drawable.model_cover_17, "女装短视频", "带货", "围绕穿搭场景设计多套搭配、面料近景和适合竖屏的剪辑节奏。", "竖屏穿搭"),
        ModelTemplate(R.drawable.model_cover_20, "英语谐音微短片", "短片", "用一个小情节辅助记忆英文单词，附正确发音和例句。", "谐音记忆"),
        ModelTemplate(R.drawable.model_cover_32, "抖音账号命名", "账号", "根据受众和选题拟定账号名、主页简介与头像方向。", "账号人设"),
        ModelTemplate(R.drawable.model_cover_36, "反差街访脚本", "访谈", "设计访谈提问、反差回答和镜头衔接，让笑点来自情景。", "反差街访"),
    ),
    ModelTemplateCategory.CLASSICS to listOf(
        ModelTemplate(R.drawable.model_cover_08, "聊斋彩绘动画", "国风", "从志怪故事提炼意象，规划工笔彩绘分镜和叙事节奏。", "国风彩绘"),
        ModelTemplate(R.drawable.model_cover_09, "水墨志怪动画", "国风", "用留白、墨色和声音营造悬念，编排一段东方志怪动画。", "水墨悬念"),
        ModelTemplate(R.drawable.model_cover_15, "治愈宠物科普", "宠物", "把日常养宠问题写成温和动画旁白，标注需要向兽医核对的内容。", "温和宠物科普"),
        ModelTemplate(R.drawable.model_cover_24, "萌宠吃播", "动画", "设计拟人萌宠餐桌、食物特写和可重复的镜头节奏。", "萌宠餐桌"),
        ModelTemplate(R.drawable.model_cover_29, "成长励志语录", "文案", "从具体经历里提炼真实感受，写成简短口播和字幕。", "成长口播"),
        ModelTemplate(R.drawable.model_cover_37, "哲学故事分镜", "故事", "把哲学问题放进一个具体困境，用人物选择带出不同观点。", "哲学分镜"),
        ModelTemplate(R.drawable.model_cover_38, "古诗词动画 · 单人", "诗词", "按诗句组织画面，用一位主角串联故事和诗词意象。", "单人古诗词"),
        ModelTemplate(R.drawable.model_cover_39, "古诗词动画 · 双人", "诗词", "围绕指定古诗安排两位角色的对话、动作和镜头。", "双人古诗词"),
        ModelTemplate(R.drawable.model_cover_41, "独居生活 Vlog", "动画", "以家务、做饭或夜归等细节组织一段轻松的日常动画。", "治愈日常"),
        ModelTemplate(R.drawable.model_cover_43, "微缩世界小人国", "动画", "把厨房或工作台变成微缩世界，设计角色动作与微距镜头。", "微缩场景"),
    ),
    ModelTemplateCategory.CUSTOM to listOf(
        ModelTemplate(R.drawable.model_cover_13, "第一视角共情短片", "短片", "用你提供的真实经历构建第一人称叙事，分配情绪和镜头时长。", "故事共情"),
        ModelTemplate(R.drawable.model_cover_19, "梦境回忆录", "故事", "将你记得的梦境片段按感官细节和情绪线索组织成短片。", "梦境叙事"),
        ModelTemplate(R.drawable.model_cover_21, "家庭温情短片", "短剧", "从一家人的真实互动建立情感冲突，写出对白和日常动作。", "家庭温情"),
        ModelTemplate(R.drawable.model_cover_22, "亲人纪念短片", "纪实", "按你提供的记忆安排旁白、照片顺序和环境画面，避免补造经历。", "私藏回忆"),
        ModelTemplate(R.drawable.model_cover_26, "治愈乡村影像", "风景", "根据季节、地点和活动搭建乡村生活画面和环境声。", "乡村生活"),
        ModelTemplate(R.drawable.model_cover_27, "科幻变身镜头", "科幻", "从人物与场景出发，设计变身前后变化和关键过渡镜头。", "变身转场"),
        ModelTemplate(R.drawable.model_cover_31, "人物跃出屏幕", "科幻", "结合人物造型、屏幕空间和现实场景，规划破屏过渡。", "破屏过渡"),
        ModelTemplate(R.drawable.model_cover_44, "商业故事定制", "短剧", "把你提供的商业案例组织成情景短剧，标清分析和虚构内容。", "商业案例定制"),
    ),
)
