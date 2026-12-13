package com.hualala.linyu.data

import com.hualala.linyu.model.BaseResponse
import com.hualala.linyu.model.OrderStatus
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * 「中断别人占用」的纯判据（无网络、无 Android 依赖，可单测）。
 *
 * 背景：前一位用完没结束会话，设备一直被占。云端没有已知的强制结束 /
 * 抢占接口（见 API-qzxy.md 接口列表），唯一能试的是拿 `queryUsing` 回的
 * 对方 `orderNo` 调普通 `closeOrder`——服务端是否接受结束他人订单未经
 * 实测，拒绝时必须如实提示并走「等空闲自动开始」兜底，绝不假报成功。
 */
internal sealed interface Occupancy {
    /** 设备空闲，可以直接开始自己的用水 */
    data object Idle : Occupancy

    /** 占用的是当前账户自己的订单——绝不能走中断路径，用正常结束/恢复 */
    data class Own(val orderNo: String?) : Occupancy

    /**
     * 被他人占用。
     *
     * @param orderNo 对方订单号；服务端不给时为 null，此时连 closeOrder 都无从下发
     * @param expireRemainSec 由 `expireTimes` 推出的预计剩余秒数；拿不到为 null
     */
    data class Others(val orderNo: String?, val expireRemainSec: Long?) : Occupancy

    /** 查询失败或归属不明，不能据此做任何中断动作 */
    data object Unknown : Occupancy
}

internal fun BaseResponse<OrderStatus>.occupancy(snCode: String, nowMs: Long = System.currentTimeMillis()): Occupancy {
    val responseSn = data?.snCode
    if (!responseSn.isNullOrBlank() && !responseSn.equals(snCode, ignoreCase = true)) {
        return Occupancy.Unknown
    }
    return when (deviceInUse) {
        false -> Occupancy.Idle
        null -> Occupancy.Unknown
        true -> when (data?.isOwner) {
            true -> Occupancy.Own(data?.orderNo?.takeIf { it.isNotBlank() })
            false -> Occupancy.Others(
                orderNo = data?.orderNo?.takeIf { it.isNotBlank() },
                expireRemainSec = expireRemainSeconds(data?.expireTimes, nowMs)
            )
            // 占用已确认但归属不明：可能是自己的单，绝不能当他人中断
            null -> Occupancy.Unknown
        }
    }
}

/**
 * 把 `expireTimes` 解释成「还剩多少秒」。
 *
 * 这个字段只在本人订单上实测见过、值为 null，他人订单是否填充、什么格式
 * 都未经实测，所以只接受能明确解释的形态，其余一律返回 null（不猜）：
 * - 纯数字且 ≤ 2 天秒数 → 剩余秒数
 * - 纯数字且像 Unix 秒/毫秒时间戳 → 到期时刻，换算剩余
 * - `yyyy-MM-dd HH:mm:ss` → 到期时刻，换算剩余
 */
internal fun expireRemainSeconds(raw: String?, nowMs: Long): Long? {
    val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val numeric = text.toLongOrNull()
    if (numeric != null) {
        return when {
            numeric <= 0 -> null
            numeric <= 2 * 24 * 3600 -> numeric
            numeric in 1_000_000_000L..9_999_999_999L -> (numeric * 1000 - nowMs) / 1000
            numeric in 1_000_000_000_000L..9_999_999_999_999L -> (numeric - nowMs) / 1000
            else -> null
        }?.takeIf { it > 0 }
    }
    val parsed = try {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).parse(text)?.time
    } catch (_: Exception) {
        null
    } ?: return null
    return ((parsed - nowMs) / 1000).takeIf { it > 0 }
}

/** 「约 12 分钟」/「约 40 秒」；null 或非正数返回 null，调用方不显示预计时间 */
internal fun formatExpireRemain(seconds: Long?): String? {
    if (seconds == null || seconds <= 0) return null
    return if (seconds < 90) "约 $seconds 秒" else "约 ${(seconds + 59) / 60} 分钟"
}
