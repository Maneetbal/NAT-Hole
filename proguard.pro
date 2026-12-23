# Preserve the complete public API and its package/class/member names.
-keep,allowoptimization public class io.github.that1tg.nmpflib.** {
    public *;
    protected *;
}

# Retain every internal implementation class and member, but allow shorter names.
-keep,allowoptimization,allowobfuscation class io.github.that1tg.nmpflib.internal.** {
    *;
}

-keepattributes Exceptions,Signature,InnerClasses,EnclosingMethod,*Annotation*
-optimizationpasses 5
-allowaccessmodification
