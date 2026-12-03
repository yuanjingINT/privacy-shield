# 保持 Activity / Service 清单里声明的类名
-keep class org.tuxai.shield.MainActivity
-keep class org.tuxai.shield.vpn.ShieldVpnService
-keep class org.tuxai.shield.ShieldApp

# org.json 由系统提供
-dontwarn org.json.**

# eddsa 引用了 Android 不存在的 JDK 内部类，只在服务端编码路径用到
-dontwarn sun.security.x509.**

# SSE 客户端（launchdarkly okhttp-eventsource）依赖 slf4j-api，只在 Android 上缺绑定实现
-dontwarn org.slf4j.**
-dontwarn org.slf4j.impl.**
-keep class com.launchdarkly.eventsource.** { *; }
-keep class com.launchdarkly.logging.** { *; }
-keepattributes *Annotation*
# OkHttp 平台可选依赖（Conscrypt/BouncyCastle 等在 Android 上不需要）
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
