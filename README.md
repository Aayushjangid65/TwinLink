# TwinLink (Samsung Galaxy A30s + Galaxy A34)

Single APK supporting both **Server Mode (A30s)** and **Viewer Mode (A34)**.

## Build APK without installing Android Studio (GitHub Actions)
1. Create a **private** repository on GitHub and upload all files from this ZIP.
2. Make sure `app/google-services.json` is in `app/` (or add its JSON content as a GitHub Secret named `GOOGLE_SERVICES_JSON`).
3. Open the **Actions** tab → **Build TwinLink APK** → **Run workflow**.
4. Download the **TwinLink-APK** artifact (`app-debug.apk`) and install it on both phones.

## Build APK in Android Studio
1. Open this folder in Android Studio.
2. Ensure `app/google-services.json` is placed inside `app/`.
3. Run **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
4. Sideload `app/build/outputs/apk/debug/app-debug.apk` onto both the Galaxy A30s and Galaxy A34.
