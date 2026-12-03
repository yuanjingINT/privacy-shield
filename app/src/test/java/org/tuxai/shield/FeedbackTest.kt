package org.tuxai.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tuxai.shield.data.Feedback

class FeedbackTest {
    private val body = Feedback.body(
        appVersion = "0.1.3",
        model = "Xiaomi 23013RK75C",
        androidVersion = "Android 16（API 36）",
        tier = "中级防护",
        listVersion = "2026.12.04-4",
    )

    @Test
    fun subjectCarriesVersionAndModel() {
        val subject = Feedback.subject("0.1.3", "Xiaomi 23013RK75C")
        assertTrue(subject.contains("0.1.3"))
        assertTrue(subject.contains("Xiaomi 23013RK75C"))
    }

    @Test
    fun bodyListsOnlyTechnicalFieldsAndAllowsEditing() {
        assertTrue(body.contains("你可以删改"))
        assertTrue(body.contains("0.1.3"))
        assertTrue(body.contains("Android 16"))
        assertTrue(body.contains("中级防护"))
        assertTrue(body.contains("2026.12.04-4"))
        assertTrue(body.contains("问题描述"))
        // 模板里不能出现查询域名/IP 这类内容
        assertFalse(body.contains("dns-query"))
        assertFalse(body.contains("tuxai.org"))
    }

    @Test
    fun mailtoTargetsConfiguredAddressWithEncodedParams() {
        val link = Feedback.mailto("式遏反馈 v0.1.3", "机型：Xiaomi")
        assertTrue(link.startsWith("mailto:${Feedback.EMAIL}?subject="))
        assertTrue(link.contains("&body="))
        // 中文和空格必须百分号编码，不能出现裸空格
        assertFalse(link.contains(" "))
        assertTrue(link.contains("%E5%BC%8F%E9%81%8F")) // 「式遏」的 UTF-8 百分号编码
    }

    @Test
    fun encodeKeepsUnreservedCharactersOnly() {
        assertEquals("a-b_c.d~e", Feedback.encode("a-b_c.d~e"))
        assertEquals("%0A", Feedback.encode("\n"))
        assertEquals("%40", Feedback.encode("@"))
    }
}
