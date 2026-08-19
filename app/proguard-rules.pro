-keep class com.tom_roush.pdfbox.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-keep class org.apache.** { *; }
-dontwarn org.apache.**

-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**

-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

-keepattributes *Annotation*
-keep class kotlin.Metadata { *; }

-keepclassmembers class * extends java.lang.Exception {
    *;
}

-keep class com.doczis.app.ai.** { *; }

-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends dagger.hilt.android.internal.managers.ViewComponentManager$FragmentContextWrapper { *; }

-keepnames class * implements java.io.Serializable
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    !static !transient <fields>;
}
