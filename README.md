# My Khata – Personal Expense Manager

This is the first Android app project for personal expense tracking.

## Build APK without Android Studio (cloud build)
You do not need to install Android Studio. Use GitHub's free Actions build:

1. Sign in to https://github.com (create a free account if needed).
2. Create a new repository named `my-khata`.
3. Upload the contents of this ZIP into the repository (not the ZIP file itself). Keep the `.github` folder.
4. Open the repository's **Actions** tab.
5. Select **Build My Khata APK** and press **Run workflow** (or wait for the automatic build after uploading to `main`).
6. When the run finishes, open it and download the **My-Khata-APK** artifact.
7. Extract the downloaded artifact ZIP; install `app-debug.apk` on your Android phone. Allow “Install unknown apps” if Android asks.

## Included in this first version
- Light-theme personal expense dashboard
- Local SQLite transaction storage (no cloud account required)
- Income and expense entries
- Money given to people and money received back
- Payment mode, category, person, date and notes
- Dashboard totals and recent transaction list
- PIN lock and Android biometric prompt where supported

## Current limitations
This is an initial project, not a tested production release. Monthly charts/reports, edit/delete, search/filter, person-wise running balances, CSV/PDF export and backup/restore are not implemented yet. Data is stored locally on the device. Uninstalling the app may remove it, so do not rely on it for important records until backup/export is added.
