package com.hualala.linyu.data

import com.hualala.linyu.model.BaseResponse
import com.hualala.linyu.model.OrderStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InterruptOthersTest {

    private fun resp(
        success: Boolean = true,
        errorCode: Int = 0,
        data: OrderStatus?
    ) = BaseResponse(success, data, errorCode)

    @Test
    fun `idle device is Idle`() {
        assertEquals(Occupancy.Idle, resp(data = OrderStatus(orderNo = null, isOwner = true)).occupancy("A"))
    }

    @Test
    fun `own order is Own never Others`() {
        val occ = resp(data = OrderStatus(orderNo = "mine", snCode = "A", isOwner = true)).occupancy("A")
        assertEquals(Occupancy.Own("mine"), occ)
    }

    @Test
    fun `others order carries orderNo and expire`() {
        val occ = resp(
            success = false, errorCode = 307,
            data = OrderStatus(orderNo = "theirs", snCode = "A", isOwner = false, expireTimes = "600")
        ).occupancy("A", nowMs = 0)
        assertEquals(Occupancy.Others("theirs", 600), occ)
    }

    @Test
    fun `others without orderNo cannot be closed`() {
        val occ = resp(data = OrderStatus(orderNo = " ", snCode = "A", isOwner = false)).occupancy("A")
        assertEquals(Occupancy.Others(null, null), occ)
    }

    @Test
    fun `unknown ownership is Unknown not Others`() {
        val occ = resp(data = OrderStatus(orderNo = "x", snCode = "A", isOwner = null)).occupancy("A")
        assertEquals(Occupancy.Unknown, occ)
    }

    @Test
    fun `mismatched sn or failed query is Unknown`() {
        assertEquals(
            Occupancy.Unknown,
            resp(data = OrderStatus(orderNo = "x", snCode = "B", isOwner = false)).occupancy("A")
        )
        assertEquals(Occupancy.Unknown, resp(success = false, errorCode = 500, data = null).occupancy("A"))
    }

    @Test
    fun `expireTimes remaining seconds`() {
        assertEquals(600L, expireRemainSeconds("600", nowMs = 0))
        assertNull(expireRemainSeconds("0", nowMs = 0))
        assertNull(expireRemainSeconds(null, nowMs = 0))
        assertNull(expireRemainSeconds("soon", nowMs = 0))
    }

    @Test
    fun `expireTimes epoch deadline`() {
        val nowMs = 1_700_000_000_000L
        assertEquals(600L, expireRemainSeconds("1700000600", nowMs))
        assertEquals(600L, expireRemainSeconds("1700000600000", nowMs))
        assertNull(expireRemainSeconds("1699999000", nowMs))
    }

    @Test
    fun `format remain`() {
        assertEquals("约 40 秒", formatExpireRemain(40))
        assertEquals("约 10 分钟", formatExpireRemain(600))
        assertNull(formatExpireRemain(null))
        assertNull(formatExpireRemain(0))
    }
}
