# LiteRT-LM native JNI & Kotlin reflection ToolSet rules
-keepattributes RuntimeVisibleAnnotations,Signature,InnerClasses,EnclosingMethod
-keep class com.google.ai.edge.litertlm.* { *; }
-keep class com.google.ai.edge.litertlm.** { *; }
-keep class com.jarves.mh.tools.** { *; }
-keepclassmembers class * implements com.google.ai.edge.litertlm.ToolSet {
    @com.google.ai.edge.litertlm.Tool <methods>;
}
