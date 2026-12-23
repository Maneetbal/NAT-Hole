# Keep the published API stable while optimizing internal implementation classes.
-keep public class io.github.that1tg.nmpflib.* {
    public *;
    protected *;
}

-keepattributes Exceptions,Signature,InnerClasses
-optimizationpasses 7
-overloadaggressively
-allowaccessmodification
-repackageclasses
