# Add project specific ProGuard rules here.
# Giữ lại các model Firestore để tránh bị obfuscate tên getter/setter khi minifyEnabled = true
-keep class com.dack.screentranslate.common.model.** { *; }
