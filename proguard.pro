# Preserve the public API and its names; internal classes remain shrinkable.
-keep,allowoptimization public class io.github.that1tg.nmpflib.* {
    public *;
    protected *;
}

-keepattributes Exceptions,Signature,InnerClasses,EnclosingMethod,*Annotation*
-optimizationpasses 5
-allowaccessmodification
