package com.autoledger.app.data.db

import com.autoledger.app.data.model.AccountType
import com.autoledger.app.data.model.CaptureSource
import com.autoledger.app.data.model.Institution
import com.autoledger.app.data.model.TransactionType

object DefaultSeedData {
    const val BUILT_IN_RULES_VERSION = 2

    const val ACCT_WECHAT = "acct_wechat"
    const val ACCT_ALIPAY = "acct_alipay"
    const val ACCT_ICBC_DEBIT = "acct_icbc_debit"
    const val ACCT_ICBC_VISA = "acct_icbc_visa"
    const val ACCT_CMB_MC_DEBIT = "acct_cmb_mc_debit"

    const val CAT_EXP_SURVIVAL = "cat_exp_survival"
    const val CAT_EXP_INTEREST = "cat_exp_interest"
    const val CAT_EXP_PRODUCTIVITY = "cat_exp_productivity"
    const val CAT_EXP_SOCIAL = "cat_exp_social"
    const val CAT_EXP_QUALITY = "cat_exp_quality"
    const val CAT_EXP_UNCATEGORIZED = "cat_exp_uncategorized"

    const val CAT_INC_SALARY = "cat_inc_salary"
    const val CAT_INC_REFUND = "cat_inc_refund"
    const val CAT_INC_INVEST = "cat_inc_invest"
    const val CAT_INC_OTHER = "cat_inc_other"

    const val CAT_TRF_CREDIT_REPAY = "cat_trf_credit_repay"
    const val CAT_TRF_INTERNAL = "cat_trf_internal"

    val PROTECTED_FALLBACK_CATEGORY_IDS: Set<String> = setOf(
        CAT_EXP_UNCATEGORIZED,
        CAT_INC_OTHER,
        CAT_INC_REFUND,
        CAT_TRF_INTERNAL
    )

    fun isProtectedFallbackCategory(categoryId: String): Boolean =
        categoryId in PROTECTED_FALLBACK_CATEGORY_IDS

    fun fallbackCategoryIdFor(type: TransactionType): String = when (type) {
        TransactionType.EXPENSE -> CAT_EXP_UNCATEGORIZED
        TransactionType.INCOME -> CAT_INC_OTHER
        TransactionType.REFUND -> CAT_INC_REFUND
        TransactionType.TRANSFER -> CAT_TRF_INTERNAL
    }

    val accounts: List<AccountEntity> = listOf(
        AccountEntity(
            id = ACCT_WECHAT,
            name = "微信零钱",
            accountType = AccountType.WALLET,
            institution = Institution.WECHAT,
            defaultCurrency = "CNY",
            sortOrder = 10
        ),
        AccountEntity(
            id = ACCT_ALIPAY,
            name = "支付宝余额",
            accountType = AccountType.WALLET,
            institution = Institution.ALIPAY,
            defaultCurrency = "CNY",
            sortOrder = 20
        ),
        AccountEntity(
            id = ACCT_ICBC_DEBIT,
            name = "工商银行储蓄卡",
            accountType = AccountType.DEBIT_CARD,
            institution = Institution.ICBC,
            defaultCurrency = "CNY",
            sortOrder = 30
        ),
        AccountEntity(
            id = ACCT_ICBC_VISA,
            name = "工商银行 Visa 信用卡",
            accountType = AccountType.CREDIT_CARD,
            institution = Institution.ICBC,
            defaultCurrency = "CNY",
            sortOrder = 40
        ),
        AccountEntity(
            id = ACCT_CMB_MC_DEBIT,
            name = "招商银行万事达储蓄卡",
            accountType = AccountType.DEBIT_CARD,
            institution = Institution.CMB,
            defaultCurrency = "CNY",
            sortOrder = 50
        )
    )

    val categories: List<CategoryEntity> = listOf(
        // Expense categories oriented by consumption purpose
        CategoryEntity(CAT_EXP_SURVIVAL, "生存刚需", TransactionType.EXPENSE, isQuickAction = true, sortOrder = 10),
        CategoryEntity(CAT_EXP_INTEREST, "兴趣悦己", TransactionType.EXPENSE, isQuickAction = true, sortOrder = 20),
        CategoryEntity(CAT_EXP_PRODUCTIVITY, "生产力与工具", TransactionType.EXPENSE, isQuickAction = true, sortOrder = 30),
        CategoryEntity(CAT_EXP_SOCIAL, "社交人情", TransactionType.EXPENSE, isQuickAction = false, sortOrder = 40),
        CategoryEntity(CAT_EXP_QUALITY, "品质提升", TransactionType.EXPENSE, isQuickAction = false, sortOrder = 50),
        CategoryEntity(CAT_EXP_UNCATEGORIZED, "未分类", TransactionType.EXPENSE, isQuickAction = false, sortOrder = 99),
        // Income & refund
        CategoryEntity(CAT_INC_SALARY, "工资薪酬", TransactionType.INCOME, sortOrder = 10),
        CategoryEntity(CAT_INC_REFUND, "退款返现", TransactionType.REFUND, sortOrder = 20),
        CategoryEntity(CAT_INC_INVEST, "投资收益", TransactionType.INCOME, sortOrder = 30),
        CategoryEntity(CAT_INC_OTHER, "其他收入", TransactionType.INCOME, sortOrder = 40),
        // Transfer & repayment (excluded from consumption expense statistics)
        CategoryEntity(CAT_TRF_CREDIT_REPAY, "信用卡还款", TransactionType.TRANSFER, sortOrder = 10),
        CategoryEntity(CAT_TRF_INTERNAL, "账户互转", TransactionType.TRANSFER, sortOrder = 20)
    )

    private const val CURRENCY_PATTERN = "(人民币|美元|美金|日元|欧元|港币|港元|英镑|澳元|加元|新元|韩元|CNY|RMB|USD|JPY|EUR|HKD|GBP|AUD|CAD|SGD|KRW)"
    private const val FX_CURRENCY_PATTERN = "(美元|美金|日元|欧元|港币|港元|英镑|澳元|加元|新元|韩元|USD|JPY|EUR|HKD|GBP|AUD|CAD|SGD|KRW)"
    private const val AMOUNT_PATTERN = "([0-9][0-9,]*(?:\\.[0-9]{1,2})?)"

    val parsingRules: List<ParsingRuleEntity> = listOf(
        // ==================== WeChat Pay Notification ====================
        ParsingRuleEntity(
            id = "rule_wx_notif_refund",
            name = "微信支付-退款通知",
            priority = 10,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.tencent.mm",
            titleRegex = "(微信支付|微信收款助手|支付凭证|退款)",
            bodyRegex = "(?:向|在)?([^\\s，,。]{0,24}?)?(?:退款|已退款|退回)[^0-9]{0,12}(?:¥|￥|元|人民币)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 2,
            merchantGroup = 1,
            transactionType = TransactionType.REFUND,
            defaultAccountId = ACCT_WECHAT,
            defaultInstitution = Institution.WECHAT,
            defaultCategoryId = CAT_INC_REFUND,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_wx_notif_income",
            name = "微信支付-收款通知",
            priority = 20,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.tencent.mm",
            titleRegex = "(微信支付|微信收款助手|收款通知|二维码收款)",
            bodyRegex = "(?:收到|已收款|收款|转入|到账)[^0-9]{0,12}(?:¥|￥|元|人民币)?\\s*$AMOUNT_PATTERN\\s*元?(?:[^\\n]{0,10}(?:来自|付款方)[:：\\s]*([^，,。\\s]+))?",
            amountGroup = 1,
            merchantGroup = 2,
            transactionType = TransactionType.INCOME,
            defaultAccountId = ACCT_WECHAT,
            defaultInstitution = Institution.WECHAT,
            defaultCategoryId = CAT_INC_OTHER,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_wx_notif_expense",
            name = "微信支付-支出凭证",
            priority = 30,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.tencent.mm",
            titleRegex = "(微信支付|支付凭证|付款成功|扣费凭证|微信记账本)",
            bodyRegex = "(?:已支付|付款|支付|消费|扣款|扣费|支出)[^0-9]{0,12}(?:¥|￥|元|人民币)?\\s*$AMOUNT_PATTERN\\s*元?(?:.*?(?:收款方|商户|商家|向)[:：\\s]*([^，,。；;\\n]+))?",
            amountGroup = 1,
            merchantGroup = 2,
            transactionType = TransactionType.EXPENSE,
            defaultAccountId = ACCT_WECHAT,
            defaultInstitution = Institution.WECHAT,
            defaultCategoryId = CAT_EXP_UNCATEGORIZED,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_wx_notif_expense_prefix_merchant",
            name = "微信支付-商户前置支出",
            priority = 35,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.tencent.mm",
            titleRegex = "(微信支付|支付凭证|付款成功|扣费凭证)",
            bodyRegex = "(?:向|在)\\s*([^\\s，,。：:]{1,24})\\s*(?:付款|支付|消费|扣款)[^0-9]{0,8}(?:¥|￥|元|人民币)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 2,
            merchantGroup = 1,
            transactionType = TransactionType.EXPENSE,
            defaultAccountId = ACCT_WECHAT,
            defaultInstitution = Institution.WECHAT,
            defaultCategoryId = CAT_EXP_UNCATEGORIZED,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_wx_notif_expense_labeled_amount",
            name = "微信支付-金额字段凭证",
            priority = 37,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.tencent.mm",
            titleRegex = "(微信支付|支付凭证|付款成功|扣费凭证|微信记账本)",
            bodyRegex = "(?:付款金额|交易金额|支付金额|消费金额)[:：\\s]*(?:¥|￥|人民币)?\\s*$AMOUNT_PATTERN\\s*元?(?:.*?(?:收款方|商户|商家)[:：\\s]*([^，,。；;\\n]+))?",
            amountGroup = 1,
            merchantGroup = 2,
            transactionType = TransactionType.EXPENSE,
            defaultAccountId = ACCT_WECHAT,
            defaultInstitution = Institution.WECHAT,
            defaultCategoryId = CAT_EXP_UNCATEGORIZED,
            isBuiltIn = true
        ),

        // ==================== WeChat Official Account Bank Notifications ====================
        ParsingRuleEntity(
            id = "rule_wx_icbc_repay",
            name = "微信服务号-工行信用卡还款",
            priority = 12,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.tencent.mm",
            titleRegex = "(中国工商银行|工银微金融|工商银行)",
            bodyRegex = "(?:尾号(?:为)?\\s*(\\d{4})|[\\(（](\\d{4})[\\)）])?[^。]{0,36}(?:还款|自动还款)[^0-9]{0,12}(?:人民币|RMB|CNY|¥|￥)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 3,
            cardLast4Group = 1,
            transactionType = TransactionType.TRANSFER,
            defaultAccountId = ACCT_ICBC_VISA,
            defaultInstitution = Institution.ICBC,
            defaultCategoryId = CAT_TRF_CREDIT_REPAY,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_wx_icbc_fx_expense",
            name = "微信服务号-工行外币消费",
            priority = 14,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.tencent.mm",
            titleRegex = "(中国工商银行|工银微金融|工商银行)",
            bodyRegex = "(?:尾号(?:为)?\\s*(\\d{4}))?[^。]{0,36}(?:消费|支出|扣款|交易|预授权)[^0-9A-Za-z]{0,12}$FX_CURRENCY_PATTERN\\s*$AMOUNT_PATTERN(?:[^。\\n]{0,16}(?:商户|在|交易场所)[:：\\s]*([^，,。；;\\n]+))?",
            amountGroup = 3,
            currencyGroup = 2,
            merchantGroup = 4,
            cardLast4Group = 1,
            transactionType = TransactionType.EXPENSE,
            defaultAccountId = ACCT_ICBC_VISA,
            defaultInstitution = Institution.ICBC,
            defaultCategoryId = CAT_EXP_UNCATEGORIZED,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_wx_icbc_refund",
            name = "微信服务号-工行退款",
            priority = 18,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.tencent.mm",
            titleRegex = "(中国工商银行|工银微金融|工商银行)",
            bodyRegex = "(?:尾号(?:为)?\\s*(\\d{4}))?[^。]{0,32}(?:退款|退货|冲正)[^0-9A-Za-z]{0,12}(?:$CURRENCY_PATTERN)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 3,
            currencyGroup = 2,
            cardLast4Group = 1,
            transactionType = TransactionType.REFUND,
            defaultAccountId = ACCT_ICBC_DEBIT,
            defaultInstitution = Institution.ICBC,
            defaultCategoryId = CAT_INC_REFUND,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_wx_icbc_income",
            name = "微信服务号-工行收入/入账",
            priority = 22,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.tencent.mm",
            titleRegex = "(中国工商银行|工银微金融|工商银行)",
            bodyRegex = "(?:尾号(?:为)?\\s*(\\d{4}))?[^。]{0,32}(?:收入|转入|汇入|存入|入账)[^0-9A-Za-z]{0,12}(?:$CURRENCY_PATTERN)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 3,
            currencyGroup = 2,
            cardLast4Group = 1,
            transactionType = TransactionType.INCOME,
            defaultAccountId = ACCT_ICBC_DEBIT,
            defaultInstitution = Institution.ICBC,
            defaultCategoryId = CAT_INC_OTHER,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_wx_icbc_expense",
            name = "微信服务号-工行支出/消费",
            priority = 26,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.tencent.mm",
            titleRegex = "(中国工商银行|工银微金融|工商银行)",
            bodyRegex = "(?:尾号(?:为)?\\s*(\\d{4}))?[^。]{0,36}(?:支出|消费|快捷支付|扣款|转出)(?:\\s*支出)?\\s*(?:\\(([^)]{1,20})\\))?[^0-9]{0,10}(?:人民币|RMB|CNY|¥|￥)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 3,
            merchantGroup = 2,
            cardLast4Group = 1,
            transactionType = TransactionType.EXPENSE,
            defaultAccountId = ACCT_ICBC_DEBIT,
            defaultInstitution = Institution.ICBC,
            defaultCategoryId = CAT_EXP_UNCATEGORIZED,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_wx_cmb_fx_expense",
            name = "微信服务号-招行外币消费",
            priority = 14,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.tencent.mm",
            titleRegex = "(招商银行|招行)",
            bodyRegex = "(?:(?:账户|尾号(?:为)?)\\s*(\\d{4}))?[^。]{0,36}(?:消费|支出|扣款|交易|快捷支付)[^0-9A-Za-z]{0,12}$FX_CURRENCY_PATTERN\\s*$AMOUNT_PATTERN(?:[^。\\n]{0,16}(?:商户|在|付给)[:：\\s]*([^，,。；;\\n]+))?",
            amountGroup = 3,
            currencyGroup = 2,
            merchantGroup = 4,
            cardLast4Group = 1,
            transactionType = TransactionType.EXPENSE,
            defaultAccountId = ACCT_CMB_MC_DEBIT,
            defaultInstitution = Institution.CMB,
            defaultCategoryId = CAT_EXP_UNCATEGORIZED,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_wx_cmb_refund",
            name = "微信服务号-招行退款",
            priority = 18,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.tencent.mm",
            titleRegex = "(招商银行|招行)",
            bodyRegex = "(?:(?:账户|尾号(?:为)?)\\s*(\\d{4}))?[^。]{0,32}(?:退款|退回|冲正)[^0-9A-Za-z]{0,12}(?:$CURRENCY_PATTERN)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 3,
            currencyGroup = 2,
            cardLast4Group = 1,
            transactionType = TransactionType.REFUND,
            defaultAccountId = ACCT_CMB_MC_DEBIT,
            defaultInstitution = Institution.CMB,
            defaultCategoryId = CAT_INC_REFUND,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_wx_cmb_income",
            name = "微信服务号-招行收入/入账",
            priority = 22,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.tencent.mm",
            titleRegex = "(招商银行|招行)",
            bodyRegex = "(?:(?:账户|尾号(?:为)?)\\s*(\\d{4}))?[^。]{0,32}(?:入账|收入|转入|汇入|存入)[^0-9A-Za-z]{0,12}(?:$CURRENCY_PATTERN)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 3,
            currencyGroup = 2,
            cardLast4Group = 1,
            transactionType = TransactionType.INCOME,
            defaultAccountId = ACCT_CMB_MC_DEBIT,
            defaultInstitution = Institution.CMB,
            defaultCategoryId = CAT_INC_OTHER,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_wx_cmb_expense",
            name = "微信服务号-招行支出/消费",
            priority = 26,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.tencent.mm",
            titleRegex = "(招商银行|招行)",
            bodyRegex = "(?:(?:账户|尾号(?:为)?)\\s*(\\d{4}))?[^。]{0,36}(?:快捷支付|一网通|消费|扣款|支出|转账支出|网上支付)[^0-9A-Za-z]{0,12}(?:人民币|RMB|CNY|¥|￥)?\\s*$AMOUNT_PATTERN\\s*元?(?:[^。\\n]{0,12}(?:付给|商户|对方)[:：\\s]*([^，,。；;\\n]+))?",
            amountGroup = 2,
            merchantGroup = 3,
            cardLast4Group = 1,
            transactionType = TransactionType.EXPENSE,
            defaultAccountId = ACCT_CMB_MC_DEBIT,
            defaultInstitution = Institution.CMB,
            defaultCategoryId = CAT_EXP_UNCATEGORIZED,
            isBuiltIn = true
        ),

        // ==================== Alipay Notification (com.eg.android.AlipayGphone) ====================
        ParsingRuleEntity(
            id = "rule_ali_notif_repay",
            name = "支付宝-信用卡/花呗还款",
            priority = 10,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.eg.android.AlipayGphone",
            bodyRegex = "(?:信用卡|花呗|借呗|白条)[^。]{0,16}(?:还款|自动还款)[^0-9]{0,12}(?:¥|￥|元|人民币)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 1,
            transactionType = TransactionType.TRANSFER,
            defaultAccountId = ACCT_ALIPAY,
            defaultInstitution = Institution.ALIPAY,
            defaultCategoryId = CAT_TRF_CREDIT_REPAY,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_ali_notif_refund",
            name = "支付宝-退款通知",
            priority = 20,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.eg.android.AlipayGphone",
            bodyRegex = "(?:退款|退回)[^0-9]{0,12}(?:¥|￥|元|人民币)?\\s*$AMOUNT_PATTERN\\s*元?(?:[^\\n]{0,12}(?:商户|来自|店铺)[:：\\s]*([^，,。；;\\n]+))?",
            amountGroup = 1,
            merchantGroup = 2,
            transactionType = TransactionType.REFUND,
            defaultAccountId = ACCT_ALIPAY,
            defaultInstitution = Institution.ALIPAY,
            defaultCategoryId = CAT_INC_REFUND,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_ali_notif_income",
            name = "支付宝-收款/入账通知",
            priority = 30,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.eg.android.AlipayGphone",
            bodyRegex = "(?:收款|转入|到账|收到转账)[^0-9]{0,12}(?:¥|￥|元|人民币)?\\s*$AMOUNT_PATTERN\\s*元?(?:[^\\n]{0,12}(?:来自|付款方)[:：\\s]*([^，,。；;\\n]+))?",
            amountGroup = 1,
            merchantGroup = 2,
            transactionType = TransactionType.INCOME,
            defaultAccountId = ACCT_ALIPAY,
            defaultInstitution = Institution.ALIPAY,
            defaultCategoryId = CAT_INC_OTHER,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_ali_notif_expense_merchant_first",
            name = "支付宝-商户前置消费",
            priority = 38,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.eg.android.AlipayGphone",
            bodyRegex = "(?:你|您)?(?:已)?(?:向|在)\\s*([^\\s，,。：:]{1,24}?)\\s*(?:成功)?(?:付款|支付|消费|支出|扣款)[^0-9]{0,8}(?:¥|￥|元|人民币)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 2,
            merchantGroup = 1,
            transactionType = TransactionType.EXPENSE,
            defaultAccountId = ACCT_ALIPAY,
            defaultInstitution = Institution.ALIPAY,
            defaultCategoryId = CAT_EXP_UNCATEGORIZED,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_ali_notif_expense_labeled_amount",
            name = "支付宝-一笔支出/金额字段",
            priority = 39,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.eg.android.AlipayGphone",
            bodyRegex = "(?:你有一笔|交易金额[:：\\s]*|付款金额[:：\\s]*|支出金额[:：\\s]*)(?:¥|￥|人民币)?\\s*$AMOUNT_PATTERN\\s*元的?(?:支出|付款|消费|交易)?(?:[^\\n]{0,12}(?:商户|收款方|商家)[:：\\s]*([^，,。；;\\n]+))?",
            amountGroup = 1,
            merchantGroup = 2,
            transactionType = TransactionType.EXPENSE,
            defaultAccountId = ACCT_ALIPAY,
            defaultInstitution = Institution.ALIPAY,
            defaultCategoryId = CAT_EXP_UNCATEGORIZED,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_ali_notif_expense",
            name = "支付宝-支付/扣款支出",
            priority = 40,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.eg.android.AlipayGphone",
            bodyRegex = "(?:付款|支付|消费|支出|扣款|扣费|转账给|转出)[^0-9]{0,12}(?:¥|￥|元|人民币)?\\s*$AMOUNT_PATTERN\\s*元?(?:[^\\n]{0,12}(?:商户|收款方|商家|向)[:：\\s]*([^，,。；;\\n]+))?",
            amountGroup = 1,
            merchantGroup = 2,
            transactionType = TransactionType.EXPENSE,
            defaultAccountId = ACCT_ALIPAY,
            defaultInstitution = Institution.ALIPAY,
            defaultCategoryId = CAT_EXP_UNCATEGORIZED,
            isBuiltIn = true
        ),

        // ==================== ICBC SMS (95588) ====================
        ParsingRuleEntity(
            id = "rule_icbc_sms_repay",
            name = "工商银行-信用卡还款短信",
            priority = 10,
            captureSource = CaptureSource.SMS,
            sourceMatcher = "95588",
            bodyRegex = "(?:尾号|卡号)\\s*(\\d{4})[^。]{0,30}(?:还款|自动还款)[^0-9]{0,10}(?:人民币|RMB|CNY)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 2,
            cardLast4Group = 1,
            transactionType = TransactionType.TRANSFER,
            defaultAccountId = ACCT_ICBC_VISA,
            defaultInstitution = Institution.ICBC,
            defaultCategoryId = CAT_TRF_CREDIT_REPAY,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_icbc_sms_fx_expense",
            name = "工商银行-Visa/外币消费短信",
            priority = 15,
            captureSource = CaptureSource.SMS,
            sourceMatcher = "95588",
            bodyRegex = "(?:尾号|卡号)\\s*(\\d{4})[^。]{0,28}(?:消费|支出|预授权|扣款|交易)[^0-9A-Za-z]{0,10}$FX_CURRENCY_PATTERN\\s*$AMOUNT_PATTERN(?:[^。\\n]{0,16}(?:商户|在)[:：\\s]*([^，,。；;\\n]+))?",
            amountGroup = 3,
            currencyGroup = 2,
            merchantGroup = 4,
            cardLast4Group = 1,
            transactionType = TransactionType.EXPENSE,
            defaultAccountId = ACCT_ICBC_VISA,
            defaultInstitution = Institution.ICBC,
            defaultCategoryId = CAT_EXP_UNCATEGORIZED,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_icbc_sms_refund",
            name = "工商银行-退款/冲正短信",
            priority = 20,
            captureSource = CaptureSource.SMS,
            sourceMatcher = "95588",
            bodyRegex = "(?:尾号|卡号)\\s*(\\d{4})[^。]{0,26}(?:退款|退货|冲正)[^0-9A-Za-z]{0,10}(?:$CURRENCY_PATTERN)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 3,
            currencyGroup = 2,
            cardLast4Group = 1,
            transactionType = TransactionType.REFUND,
            defaultAccountId = ACCT_ICBC_DEBIT,
            defaultInstitution = Institution.ICBC,
            defaultCategoryId = CAT_INC_REFUND,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_icbc_sms_income",
            name = "工商银行-收入/入账短信",
            priority = 30,
            captureSource = CaptureSource.SMS,
            sourceMatcher = "95588",
            bodyRegex = "(?:尾号|卡号)\\s*(\\d{4})[^。]{0,26}(?:收入|转入|汇入|存入|入账)[^0-9A-Za-z]{0,10}(?:$CURRENCY_PATTERN)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 3,
            currencyGroup = 2,
            cardLast4Group = 1,
            transactionType = TransactionType.INCOME,
            defaultAccountId = ACCT_ICBC_DEBIT,
            defaultInstitution = Institution.ICBC,
            defaultCategoryId = CAT_INC_OTHER,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_icbc_sms_expense",
            name = "工商银行-支出/消费短信",
            priority = 40,
            captureSource = CaptureSource.SMS,
            sourceMatcher = "95588",
            bodyRegex = "(?:尾号|卡号)\\s*(\\d{4})[^。]{0,28}(?:支出|消费|快捷支付|网上支付|POS|扣款|转出)(?:\\s*支出)?\\s*(?:\\(([^)]{1,20})\\))?[^0-9]{0,8}(?:人民币|RMB|CNY)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 3,
            merchantGroup = 2,
            cardLast4Group = 1,
            transactionType = TransactionType.EXPENSE,
            defaultAccountId = ACCT_ICBC_DEBIT,
            defaultInstitution = Institution.ICBC,
            defaultCategoryId = CAT_EXP_UNCATEGORIZED,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_icbc_sms_expense_compact",
            name = "工商银行-通用动账支出短信",
            priority = 45,
            captureSource = CaptureSource.SMS,
            sourceMatcher = "95588",
            bodyRegex = "(?:尾号|卡号)\\s*(\\d{4})[^0-9]{0,40}(?:支出|消费|扣款)\\s*$AMOUNT_PATTERN\\s*元?(?:[^。\\n]{0,10}\\(([^)]{1,20})\\))?",
            amountGroup = 2,
            merchantGroup = 3,
            cardLast4Group = 1,
            transactionType = TransactionType.EXPENSE,
            defaultAccountId = ACCT_ICBC_DEBIT,
            defaultInstitution = Institution.ICBC,
            defaultCategoryId = CAT_EXP_UNCATEGORIZED,
            isBuiltIn = true
        ),

        // ==================== ICBC App Notification (com.icbc) ====================
        ParsingRuleEntity(
            id = "rule_icbc_notif_repay",
            name = "工商银行App-信用卡还款通知",
            priority = 15,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.icbc",
            bodyRegex = "(?:尾号(?:为)?\\s*(\\d{4}))?[^。]{0,30}(?:还款|自动还款)[^0-9]{0,10}(?:人民币|RMB|CNY|¥|￥)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 2,
            cardLast4Group = 1,
            transactionType = TransactionType.TRANSFER,
            defaultAccountId = ACCT_ICBC_VISA,
            defaultInstitution = Institution.ICBC,
            defaultCategoryId = CAT_TRF_CREDIT_REPAY,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_icbc_notif_fx_expense",
            name = "工商银行App-外币消费通知",
            priority = 25,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.icbc",
            bodyRegex = "(?:(?:尾号|卡号)(?:为)?\\s*(\\d{4}))?[^。]{0,32}(?:消费|支出|扣款|交易)[^0-9A-Za-z]{0,10}$FX_CURRENCY_PATTERN\\s*$AMOUNT_PATTERN(?:[^。\\n]{0,16}(?:商户|在)[:：\\s]*([^，,。；;\\n]+))?",
            amountGroup = 3,
            currencyGroup = 2,
            merchantGroup = 4,
            cardLast4Group = 1,
            transactionType = TransactionType.EXPENSE,
            defaultAccountId = ACCT_ICBC_VISA,
            defaultInstitution = Institution.ICBC,
            defaultCategoryId = CAT_EXP_UNCATEGORIZED,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_icbc_notif_refund",
            name = "工商银行App-退款通知",
            priority = 30,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.icbc",
            bodyRegex = "(?:(?:尾号|卡号)(?:为)?\\s*(\\d{4}))?[^。]{0,30}(?:退款|退货|冲正)[^0-9A-Za-z]{0,10}(?:$CURRENCY_PATTERN)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 3,
            currencyGroup = 2,
            cardLast4Group = 1,
            transactionType = TransactionType.REFUND,
            defaultAccountId = ACCT_ICBC_DEBIT,
            defaultInstitution = Institution.ICBC,
            defaultCategoryId = CAT_INC_REFUND,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_icbc_notif_income",
            name = "工商银行App-收入/入账通知",
            priority = 35,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.icbc",
            bodyRegex = "(?:(?:尾号|卡号)(?:为)?\\s*(\\d{4}))?[^。]{0,30}(?:收入|转入|汇入|存入|入账)[^0-9A-Za-z]{0,10}(?:$CURRENCY_PATTERN)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 3,
            currencyGroup = 2,
            cardLast4Group = 1,
            transactionType = TransactionType.INCOME,
            defaultAccountId = ACCT_ICBC_DEBIT,
            defaultInstitution = Institution.ICBC,
            defaultCategoryId = CAT_INC_OTHER,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_icbc_notif_expense",
            name = "工商银行App-动账支出通知",
            priority = 40,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "com.icbc",
            bodyRegex = "(?:(?:尾号|卡号)(?:为)?\\s*(\\d{4}))?[^。]{0,32}(?:支出|消费|扣款|快捷支付)(?:\\s*支出)?\\s*(?:\\(([^)]{1,20})\\))?[^0-9]{0,10}(?:人民币|RMB|CNY|¥|￥)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 3,
            merchantGroup = 2,
            cardLast4Group = 1,
            transactionType = TransactionType.EXPENSE,
            defaultAccountId = ACCT_ICBC_DEBIT,
            defaultInstitution = Institution.ICBC,
            defaultCategoryId = CAT_EXP_UNCATEGORIZED,
            isBuiltIn = true
        ),

        // ==================== CMB SMS (95555) ====================
        ParsingRuleEntity(
            id = "rule_cmb_sms_fx_expense",
            name = "招商银行-万事达外币消费短信",
            priority = 15,
            captureSource = CaptureSource.SMS,
            sourceMatcher = "95555",
            bodyRegex = "(?:账户|尾号|卡号)\\s*(\\d{4})[^。]{0,28}(?:消费|支出|快捷支付|网上支付|扣款|交易)[^0-9A-Za-z]{0,12}$FX_CURRENCY_PATTERN\\s*$AMOUNT_PATTERN(?:[^。\\n]{0,16}(?:商户|在|付给)[:：\\s]*([^，,。；;\\n]+))?",
            amountGroup = 3,
            currencyGroup = 2,
            merchantGroup = 4,
            cardLast4Group = 1,
            transactionType = TransactionType.EXPENSE,
            defaultAccountId = ACCT_CMB_MC_DEBIT,
            defaultInstitution = Institution.CMB,
            defaultCategoryId = CAT_EXP_UNCATEGORIZED,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_cmb_sms_refund",
            name = "招商银行-退款/退回短信",
            priority = 20,
            captureSource = CaptureSource.SMS,
            sourceMatcher = "95555",
            bodyRegex = "(?:账户|尾号|卡号)\\s*(\\d{4})[^。]{0,26}(?:退款|退回|冲正)[^0-9A-Za-z]{0,10}(?:$CURRENCY_PATTERN)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 3,
            currencyGroup = 2,
            cardLast4Group = 1,
            transactionType = TransactionType.REFUND,
            defaultAccountId = ACCT_CMB_MC_DEBIT,
            defaultInstitution = Institution.CMB,
            defaultCategoryId = CAT_INC_REFUND,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_cmb_sms_income",
            name = "招商银行-入账/收入短信",
            priority = 30,
            captureSource = CaptureSource.SMS,
            sourceMatcher = "95555",
            bodyRegex = "(?:账户|尾号|卡号)\\s*(\\d{4})[^。]{0,26}(?:入账|收入|转入|汇入|存入)[^0-9A-Za-z]{0,10}(?:$CURRENCY_PATTERN)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 3,
            currencyGroup = 2,
            cardLast4Group = 1,
            transactionType = TransactionType.INCOME,
            defaultAccountId = ACCT_CMB_MC_DEBIT,
            defaultInstitution = Institution.CMB,
            defaultCategoryId = CAT_INC_OTHER,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_cmb_sms_expense",
            name = "招商银行-支出/消费短信",
            priority = 40,
            captureSource = CaptureSource.SMS,
            sourceMatcher = "95555",
            bodyRegex = "(?:账户|尾号|卡号)\\s*(\\d{4})[^。]{0,28}(?:快捷支付|一网通|消费|扣款|支出|转账支出|网上支付)[^0-9A-Za-z]{0,10}(?:人民币|RMB|CNY)?\\s*$AMOUNT_PATTERN\\s*元?(?:[^。\\n]{0,12}(?:付给|商户|对方)[:：\\s]*([^，,。；;\\n]+))?",
            amountGroup = 2,
            merchantGroup = 3,
            cardLast4Group = 1,
            transactionType = TransactionType.EXPENSE,
            defaultAccountId = ACCT_CMB_MC_DEBIT,
            defaultInstitution = Institution.CMB,
            defaultCategoryId = CAT_EXP_UNCATEGORIZED,
            isBuiltIn = true
        ),

        // ==================== CMB App Notification (cmb.pb) ====================
        ParsingRuleEntity(
            id = "rule_cmb_notif_fx_expense",
            name = "招商银行App-外币消费通知",
            priority = 25,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "cmb.pb",
            bodyRegex = "(?:(?:账户|尾号|卡号)(?:为)?\\s*(\\d{4}))?[^。]{0,32}(?:消费|支出|扣款|交易)[^0-9A-Za-z]{0,10}$FX_CURRENCY_PATTERN\\s*$AMOUNT_PATTERN(?:[^。\\n]{0,16}(?:商户|在|付给)[:：\\s]*([^，,。；;\\n]+))?",
            amountGroup = 3,
            currencyGroup = 2,
            merchantGroup = 4,
            cardLast4Group = 1,
            transactionType = TransactionType.EXPENSE,
            defaultAccountId = ACCT_CMB_MC_DEBIT,
            defaultInstitution = Institution.CMB,
            defaultCategoryId = CAT_EXP_UNCATEGORIZED,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_cmb_notif_refund",
            name = "招商银行App-退款通知",
            priority = 30,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "cmb.pb",
            bodyRegex = "(?:(?:账户|尾号|卡号)(?:为)?\\s*(\\d{4}))?[^。]{0,30}(?:退款|退回|冲正)[^0-9A-Za-z]{0,10}(?:$CURRENCY_PATTERN)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 3,
            currencyGroup = 2,
            cardLast4Group = 1,
            transactionType = TransactionType.REFUND,
            defaultAccountId = ACCT_CMB_MC_DEBIT,
            defaultInstitution = Institution.CMB,
            defaultCategoryId = CAT_INC_REFUND,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_cmb_notif_income",
            name = "招商银行App-收入/入账通知",
            priority = 35,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "cmb.pb",
            bodyRegex = "(?:(?:账户|尾号|卡号)(?:为)?\\s*(\\d{4}))?[^。]{0,30}(?:入账|收入|转入|汇入|存入)[^0-9A-Za-z]{0,10}(?:$CURRENCY_PATTERN)?\\s*$AMOUNT_PATTERN\\s*元?",
            amountGroup = 3,
            currencyGroup = 2,
            cardLast4Group = 1,
            transactionType = TransactionType.INCOME,
            defaultAccountId = ACCT_CMB_MC_DEBIT,
            defaultInstitution = Institution.CMB,
            defaultCategoryId = CAT_INC_OTHER,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_cmb_notif_expense",
            name = "招商银行App-动账支出通知",
            priority = 40,
            captureSource = CaptureSource.NOTIFICATION,
            sourceMatcher = "cmb.pb",
            bodyRegex = "(?:(?:账户|尾号|卡号)(?:为)?\\s*(\\d{4}))?[^。]{0,32}(?:支出|消费|扣款|快捷支付|转出)[^0-9]{0,10}(?:人民币|RMB|CNY|¥|￥)?\\s*$AMOUNT_PATTERN\\s*元?(?:[^。\\n]{0,12}(?:付给|商户|对方)[:：\\s]*([^，,。；;\\n]+))?",
            amountGroup = 2,
            merchantGroup = 3,
            cardLast4Group = 1,
            transactionType = TransactionType.EXPENSE,
            defaultAccountId = ACCT_CMB_MC_DEBIT,
            defaultInstitution = Institution.CMB,
            defaultCategoryId = CAT_EXP_UNCATEGORIZED,
            isBuiltIn = true
        ),

        // ==================== Accessibility Fallback ====================
        ParsingRuleEntity(
            id = "rule_wx_a11y_expense",
            name = "微信支付-无障碍支付成功页",
            priority = 50,
            captureSource = CaptureSource.ACCESSIBILITY,
            sourceMatcher = "com.tencent.mm",
            bodyRegex = "(?:支付成功|付款成功)[\\s\\S]{0,80}?(?:¥|￥)\\s*\\|?\\s*$AMOUNT_PATTERN",
            amountGroup = 1,
            transactionType = TransactionType.EXPENSE,
            defaultAccountId = ACCT_WECHAT,
            defaultInstitution = Institution.WECHAT,
            defaultCategoryId = CAT_EXP_UNCATEGORIZED,
            isBuiltIn = true
        ),
        ParsingRuleEntity(
            id = "rule_ali_a11y_expense",
            name = "支付宝-无障碍支付成功页",
            priority = 50,
            captureSource = CaptureSource.ACCESSIBILITY,
            sourceMatcher = "com.eg.android.AlipayGphone",
            bodyRegex = "(?:支付成功|付款成功|交易成功)[\\s\\S]{0,80}?(?:¥|￥)\\s*\\|?\\s*$AMOUNT_PATTERN",
            amountGroup = 1,
            transactionType = TransactionType.EXPENSE,
            defaultAccountId = ACCT_ALIPAY,
            defaultInstitution = Institution.ALIPAY,
            defaultCategoryId = CAT_EXP_UNCATEGORIZED,
            isBuiltIn = true
        )
    )
}
