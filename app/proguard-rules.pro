# Android components are kept from the merged manifest; no reflective app models.

# Play Review KTX 2.0.2 references this compile-time parameter annotation
# on OnSuccessListener. It isn't packaged in Play services' runtime AARs.
-dontwarn com.google.android.gms.common.annotation.NoNullnessRewrite
