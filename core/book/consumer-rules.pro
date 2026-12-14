# Keep JS bridge interfaces and data types reflected by Rhino book sources.
-keep class * extends io.github.marckuku.listentime.core.book.engine.JsExtensions { *; }
-keep class io.github.marckuku.listentime.core.book.engine.JsExtensions { *; }
-keep class io.github.marckuku.listentime.core.book.engine.BookCookieStore { *; }
-keep class io.github.marckuku.listentime.core.book.engine.BookMemoryCache { *; }
-keep class io.github.marckuku.listentime.core.book.engine.StrResponse { *; }
-keep class io.github.marckuku.listentime.core.book.model.** { *; }

# Hutool crypto classes invoked directly by Legado JS sources via Packages.cn.hutool.*
-keep class cn.hutool.crypto.** { *; }
-keep class cn.hutool.core.codec.** { *; }
-keep class cn.hutool.core.util.** { *; }
-dontwarn cn.hutool.**

# Jsoup, JsoupXpath & JsonPath reflection
-keep class org.jsoup.** { *; }
-dontwarn org.jspecify.annotations.**
-keep,allowobfuscation class * implements org.seimicrawler.xpath.core.AxisSelector { *; }
-keep,allowobfuscation class * implements org.seimicrawler.xpath.core.NodeTest { *; }
-keep,allowobfuscation class * implements org.seimicrawler.xpath.core.Function { *; }
-keep class com.jayway.jsonpath.** { *; }
-dontwarn com.jayway.jsonpath.**
-dontwarn net.minidev.json.**
-dontwarn org.slf4j.**
