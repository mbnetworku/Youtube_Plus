package com.google.android.gms.auth;
/** Only for the compiler: a short key in the form that YouTube reads. Not put into the app. */
public class TokenData implements android.os.Parcelable {
    public TokenData(int version, String key, Long until, boolean kept, boolean oauth, java.util.List<String> scopes, String more) {}
    @Override public int describeContents() { return 0; }
    @Override public void writeToParcel(android.os.Parcel out, int flags) {}
}
