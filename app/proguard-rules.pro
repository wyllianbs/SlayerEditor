# SlayerEditor ProGuard Rules
-keepclassmembers class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite {
    <fields>;
}
-keepattributes *Annotation*, EnclosingMethod, Signature
-keepclasseswithmembernames class * {
    native <methods>;
}
