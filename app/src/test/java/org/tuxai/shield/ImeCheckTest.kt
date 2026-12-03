package org.tuxai.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.tuxai.shield.data.ImeCheck

class ImeCheckTest {
    @Test
    fun extractsPackageFromImeId() {
        assertEquals("com.baidu.input", ImeCheck.packageOf("com.baidu.input/.ImeService"))
        assertEquals("com.sohu.inputmethod.sogou", ImeCheck.packageOf("com.sohu.inputmethod.sogou/com.sohu.inputmethod.sogou.SogouIME"))
        assertEquals("", ImeCheck.packageOf(""))
    }

    @Test
    fun flagsKnownRiskyImeVendors() {
        assertEquals("搜狗输入法", ImeCheck.riskyVendorOf("com.sohu.inputmethod.sogou"))
        assertEquals("百度输入法", ImeCheck.riskyVendorOf("com.baidu.input"))
        assertEquals("讯飞输入法", ImeCheck.riskyVendorOf("com.iflytek.inputmethod"))
        assertEquals("豆包输入法", ImeCheck.riskyVendorOf("com.bytedance.inputmethod.doubao"))
        assertEquals("豆包输入法", ImeCheck.riskyVendorOf("com.larus.nova"))
        // 包名变了也要能按关键字认出来
        assertEquals("豆包输入法", ImeCheck.riskyVendorOf("com.example.doubao.ime"))
        assertEquals("搜狗输入法", ImeCheck.riskyVendorOf("com.sohu.inputmethod.sogou.newpkg"))
        assertNull(ImeCheck.riskyVendorOf("com.google.android.inputmethod.latin"))
        assertNull(ImeCheck.riskyVendorOf(""))
    }
}
