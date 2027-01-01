package com.anuj.notifguard.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OneTimeCodeTest {
    @Test
    fun `codes in either order are found`() {
        listOf(
            "Your OTP is 482913", "482913 is your OTP for login", "Use 4821 as your verification code",
            "<#> 123456 is your one-time password. Never share it", "Your WhatsApp code: 123-456",
            "G-482913 is your Google verification code", "Share OTP 1234 with the driver",
            "Your delivery PIN is 4821", "आपका ओटीपी 4821 है", "OTP for transaction of Rs 500 at Amazon is 483920",
            "One time passcode 99881122", "483920 10 minutes OTP", "Code 4821 to open your locker",
        ).forEach { assertTrue(it, OneTimeCode.isIn(it)) }
    }

    @Test
    fun `other numbers are not codes`() {
        listOf(
            "Flat 50% off up to Rs 2000, use code SAVE2000", "Use code 5000 for discount", "PIN code 110001", "Deliver to New Delhi, pincode 110001",
            "Your order 482913 has shipped", "Order #482913 code of conduct", "Rs. 4999 debited", "Pay ₹1299.00 now", "Call 98765 43210 for your code",
            "OTP sent to +91 9876543210", "Never share your OTP with anyone", "Your code is 12", "A/c XX1234 credited with INR 5000",
            "Meeting on 2026-04-20, bring the code", "I fixed the code yesterday, 1234567890 lines", "room 4821", "We wrote this in 2026",
        ).forEach { assertFalse(it, OneTimeCode.isIn(it)) }
    }
}
