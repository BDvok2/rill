# Source from the project root. Keep SDK discovery identical for builds and tests.
sdk="${ANDROID_HOME:-${SDK:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}}"
tools="$sdk/build-tools/35.0.0"
android="$sdk/platforms/android-35/android.jar"
if [[ ! -f "$android" || ! -x "$tools/aapt2" ]]; then
    echo 'Set ANDROID_HOME to an SDK with platforms;android-35 and build-tools;35.0.0.' >&2
    exit 1
fi
export PATH="${JAVA_HOME:+$JAVA_HOME/bin:}$tools:$sdk/platform-tools:$sdk/cmdline-tools/latest/bin:$PATH"

# Disposable development identity. Never fall back to a development signature
# on release builds. Test fixtures always use this key, never a release key.
local_key() {
    keydir="$PWD/build/local-signing"
    (
        umask 077
        mkdir -p "$keydir"
        if [[ ! -e "$keydir/rill.p12" ]]; then
            openssl rand -hex 32 > "$keydir/password"
            keytool -genkeypair -keystore "$keydir/rill.p12" -storetype PKCS12 \
                -storepass:file "$keydir/password" -alias rill -keyalg RSA \
                -keysize 3072 -validity 10000 -dname 'CN=Rill local build'
        fi
    )
}
