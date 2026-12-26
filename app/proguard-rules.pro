# Keep default Android/Compose behavior and Lottie/JSON rules for minified release builds.
-dontwarn okhttp3.**
-dontwarn okio.**

# Lottie Compose (Apache-2.0)
-keep class com.airbnb.lottie.** { *; }
-dontwarn com.airbnb.lottie.**

# org.json (used by BackendClient)
-keep class org.json.** { *; }

# Keep model classes referenced via Compose rememberSaveable or diagnostics reflection
-keep class com.railtrace.app.sync.BackendClient$** { *; }
-keep class com.railtrace.app.engine.RideSnapshot { *; }

# Text extraction does not use PDFBox's optional JPEG 2000 image decoder.
-dontwarn com.gemalto.jp2.JP2Decoder
