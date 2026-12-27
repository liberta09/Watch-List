# Gson, Firebase ve Retrofit alan ve sınıf adlarını çalışma anında okur; uygulamanın kendi sınıfları olduğu gibi kalır.
-keep class com.kaan.watchlist.** { *; }
-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*, SourceFile, LineNumberTable

# TypeToken<List<...>> içindeki tür bilgisi silinmesin.
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken

# Retrofit: suspend işlevlerin dönüş türü.
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking interface retrofit2.Call

# WorkManager ve Firebase bu sınıfları adından bulup boş kurucuyla açar; kütüphanelerin kendi kuralları kurucuyu korumuyor.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
-keep class * extends androidx.work.InputMerger { <init>(); }
