package com.uselesswater.multicallloggeneration

/**
 * 应用常量类，用于集中管理所有硬编码的常量
 */
object Constants {
    
    // 权限相关
    const val PERMISSION_READ_CALL_LOG = android.Manifest.permission.READ_CALL_LOG
    const val PERMISSION_WRITE_CALL_LOG = android.Manifest.permission.WRITE_CALL_LOG
    const val PERMISSION_READ_PHONE_STATE = android.Manifest.permission.READ_PHONE_STATE
    
    // 日志标签
    const val TAG_MAIN_ACTIVITY = "MainActivity"

    const val SIM_UNSPECIFIED = 0
    const val SIM_OPTION_SIM1 = "SIM 1"
    const val SIM_OPTION_SIM2 = "SIM 2"

    // 时间范围配置
    const val TIME_RANGE_SHORT_MIN = 15
    const val TIME_RANGE_SHORT_MAX = 60
    const val TIME_RANGE_MEDIUM_MIN = 30
    const val TIME_RANGE_MEDIUM_MAX = 60
    const val TIME_RANGE_LONG_MIN = 60
    const val TIME_RANGE_LONG_MAX = 90
    const val TIME_RANGE_CUSTOM_MIN = 1
    const val TIME_RANGE_CUSTOM_MAX = 18000
    const val TIME_RANGE_SHORT_NAME = "15秒-1分钟"
    const val TIME_RANGE_MEDIUM_NAME = "30秒-1分钟"
    const val TIME_RANGE_LONG_NAME = "1分钟-1分30秒"
    const val TIME_RANGE_CUSTOM_NAME = "自定义时长"
    
    const val MILLISECONDS_PER_SECOND = 1000L
    
    const val MAX_RECORDS = 1000

    // 错误和成功消息
    const val ERROR_NO_PHONE_NUMBERS = "请至少输入一个电话号码"
    const val SUCCESS_GENERATION = "成功生成 %d 条通话记录！"
    
    // 日期时间格式
    const val DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm"
    
    // 通话类型常量
    const val CALL_TYPE_INCOMING = 1
    const val CALL_TYPE_OUTGOING = 2
    const val CALL_TYPE_MISSED = 3
    const val CALL_TYPE_REJECTED = 5
    // 仅用于应用内选择；写入系统时使用呼出类型，通话时长为 0 秒。
    const val CALL_TYPE_OUTGOING_UNANSWERED = 6

    const val FIELD_MISSED_REASON = "missed_reason"
    const val FIELD_IS_REJECTED = "is_rejected"

    // 默认值
    const val DEFAULT_RING_DURATION = 15
}
