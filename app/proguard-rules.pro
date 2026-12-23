# SnapVault keeps its own rules; shrinkers must not strip the pieces below.
-keep class com.snapvault.app.extract.** { *; }
-keep class com.snapvault.app.data.db.** { *; }
-keep class com.snapvault.app.browser.** { *; }
-dontwarn org.conscrypt.PlatformShim
