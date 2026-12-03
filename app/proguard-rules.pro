# 保持 Activity / Service 清单里声明的类名
-keep class org.tuxai.shield.MainActivity
-keep class org.tuxai.shield.vpn.ShieldVpnService
-keep class org.tuxai.shield.ShieldApp

# org.json 由系统提供
-dontwarn org.json.**
