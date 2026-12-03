# 保持 Activity / Service 清单里声明的类名
-keep class org.tuxai.shield.MainActivity
-keep class org.tuxai.shield.vpn.ShieldVpnService
-keep class org.tuxai.shield.ShieldApp

# org.json 由系统提供
-dontwarn org.json.**

# eddsa 引用了 Android 不存在的 JDK 内部类，只在服务端编码路径用到
-dontwarn sun.security.x509.**
