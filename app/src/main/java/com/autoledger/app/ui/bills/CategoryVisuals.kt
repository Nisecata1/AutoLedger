package com.autoledger.app.ui.bills

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.DirectionsTransit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.autoledger.app.data.model.TransactionType

data class CategoryVisual(
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color
)

@Composable
fun categoryVisualFor(
    categoryName: String,
    type: TransactionType,
    isOrphan: Boolean
): CategoryVisual {
    if (isOrphan) {
        return CategoryVisual(
            icon = Icons.Default.WarningAmber,
            containerColor = Color(0xFFFEE2E2),
            contentColor = Color(0xFFB91C1C)
        )
    }

    val name = categoryName.lowercase()
    return when {
        type == TransactionType.TRANSFER -> CategoryVisual(
            icon = Icons.Default.SwapHoriz,
            containerColor = Color(0xFFE0F2FE),
            contentColor = Color(0xFF0369A1)
        )
        type == TransactionType.REFUND -> CategoryVisual(
            icon = Icons.Default.Replay,
            containerColor = Color(0xFFDCFCE7),
            contentColor = Color(0xFF15803D)
        )
        name.containsAny("餐", "吃", "饭", "食", "外卖", "咖啡", "茶", "零食", "饮料", "买菜") -> CategoryVisual(
            icon = Icons.Default.Restaurant,
            containerColor = Color(0xFFFFEDD5),
            contentColor = Color(0xFFC2410C)
        )
        name.containsAny("交通", "打车", "地铁", "公交", "高铁", "火车", "机票", "加油", "停车", "出行", "骑行") -> CategoryVisual(
            icon = Icons.Default.DirectionsTransit,
            containerColor = Color(0xFFDBEAFE),
            contentColor = Color(0xFF1D4ED8)
        )
        name.containsAny("通讯", "话费", "流量", "宽带", "数码", "手机", "电脑", "电子") -> CategoryVisual(
            icon = Icons.Default.PhoneAndroid,
            containerColor = Color(0xFFE0E7FF),
            contentColor = Color(0xFF4338CA)
        )
        name.containsAny("生产力", "工具", "软件", "ai", "服务", "云", "服务器", "学习", "书", "课程", "办公", "工作", "打印") -> CategoryVisual(
            icon = Icons.Default.Build,
            containerColor = Color(0xFFE2E8F0),
            contentColor = Color(0xFF334155)
        )
        name.containsAny("衣物", "衣服", "服饰", "服装", "鞋", "帽", "穿搭", "美妆", "护肤") -> CategoryVisual(
            icon = Icons.Default.Checkroom,
            containerColor = Color(0xFFFCE7F3),
            contentColor = Color(0xFFBE185D)
        )
        name.containsAny("购", "基础", "日用", "生活", "超市", "百货", "物资", "生存", "刚需") -> CategoryVisual(
            icon = Icons.Default.ShoppingBag,
            containerColor = Color(0xFFCCFBF1),
            contentColor = Color(0xFF0F766E)
        )
        name.containsAny("娱乐", "游戏", "兴趣", "悦己", "电影", "订阅", "会员", "影音", "爱好") -> CategoryVisual(
            icon = Icons.Default.SportsEsports,
            containerColor = Color(0xFFEDE9FE),
            contentColor = Color(0xFF6D28D9)
        )
        name.containsAny("医", "药", "健康", "体检", "牙", "保健") -> CategoryVisual(
            icon = Icons.Default.MedicalServices,
            containerColor = Color(0xFFFEE2E2),
            contentColor = Color(0xFFDC2626)
        )
        name.containsAny("房", "租", "水电", "物业", "居家", "家居", "家装") -> CategoryVisual(
            icon = Icons.Default.Home,
            containerColor = Color(0xFFFEF3C7),
            contentColor = Color(0xFFB45309)
        )
        name.containsAny("社交", "人情", "礼", "红包", "请客", "份子", "聚会") -> CategoryVisual(
            icon = Icons.Default.CardGiftcard,
            containerColor = Color(0xFFFFE4E6),
            contentColor = Color(0xFFBE123C)
        )
        type == TransactionType.INCOME && name.containsAny("投资", "理财", "收益", "分红", "利息") -> CategoryVisual(
            icon = Icons.AutoMirrored.Filled.TrendingUp,
            containerColor = Color(0xFFDCFCE7),
            contentColor = Color(0xFF15803D)
        )
        type == TransactionType.INCOME -> CategoryVisual(
            icon = Icons.Default.AccountBalanceWallet,
            containerColor = Color(0xFFDCFCE7),
            contentColor = Color(0xFF15803D)
        )
        else -> CategoryVisual(
            icon = Icons.Default.Category,
            containerColor = Color(0xFFF1F5F9),
            contentColor = Color(0xFF475569)
        )
    }
}

private fun String.containsAny(vararg keywords: String): Boolean =
    keywords.any { this.contains(it) }
