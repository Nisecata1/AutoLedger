package com.autoledger.app.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class AccountType(val displayName: String) {
    WALLET("电子钱包"),
    DEBIT_CARD("储蓄卡"),
    CREDIT_CARD("信用卡")
}

@Serializable
enum class Institution(val displayName: String) {
    WECHAT("微信支付"),
    ALIPAY("支付宝"),
    ICBC("工商银行"),
    CMB("招商银行"),
    OTHER("其他")
}

@Serializable
enum class TransactionType(val displayName: String) {
    EXPENSE("支出"),
    INCOME("收入"),
    TRANSFER("转账/还款"),
    REFUND("退款")
}

@Serializable
enum class SourceChannel(val displayName: String) {
    WECHAT_PAY("微信支付"),
    ALIPAY("支付宝"),
    ICBC("工商银行"),
    CMB("招商银行"),
    MANUAL("手动录入")
}

@Serializable
enum class BillStatus(val displayName: String) {
    PENDING("待确认"),
    CONFIRMED("已确认"),
    IGNORED("已忽略")
}

@Serializable
enum class CaptureSource(val displayName: String) {
    NOTIFICATION("通知栏"),
    SMS("银行短信"),
    ACCESSIBILITY("无障碍"),
    SIMULATION("模拟测试")
}

@Serializable
enum class RawEventStatus(val displayName: String) {
    PARSED("已解析入账"),
    MERGED("跨渠道已合并"),
    UNMATCHED("未命中规则"),
    IGNORED_NOISE("噪声已过滤"),
    DUPLICATE("重复已忽略")
}
