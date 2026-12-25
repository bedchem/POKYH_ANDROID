# Add project specific ProGuard rules here.
# kotlinx.serialization keeps its own consumer rules; nothing extra needed for
# reflection-free (@Serializable) models. OkHttp/Okio ship their own R8 rules too.

# Keep Hilt-generated entry points across ProGuard's stricter default rules.
-keep class dagger.hilt.internal.GeneratedComponentManager { *; }

# Glance remembers across updates which widget on the home screen is which, by the name of its class.
# Renamed anew (or merged) with every build, one widget would be drawn into another's place.
-keep class * extends androidx.glance.appwidget.GlanceAppWidget
