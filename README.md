# InstaPrep

Meal planning and prep for Android: recipes, a weekly meal calendar, grocery lists and backups.
Everything stays on your phone. No account, subscription or server.

**Download the newest version:** https://github.com/sullivanjames555/Instaprep/releases/latest/download/instaprep.apk

## Install or update on your phone
1. Open the download link above on your Android phone (Android 8.0 or newer).
2. Open `instaprep.apk` from your notifications or Downloads.
3. If Android asks, allow installs from your browser, then tap **Install**. Play Protect may warn about an app from outside the Play Store: tap **More details → Install anyway**.
4. Updates: download and install the same way. Your recipes and plans are kept.

Before big changes, make a backup: **More → Backup, restore and export → Create backup**, then share it to Google Drive.

## What it does
- Dashboard, meal calendar, recipe library with photos, favorites, categories and tags
- Import from recipe links (also by sharing a page from Chrome), pasted text or a photo
- Daily calorie, protein and carb tally from the meals you check off, by servings eaten
- Calorie check: compares each recipe with what its ingredients add up to
- Match ingredients to exact foods by search, barcode or label for a recipe's real calories
- Serving-size scaling, consolidated grocery list by store section, household servings
- Light and dark mode
- Backup and restore (.zip), "Add from a file" to merge a shared plan, CSV and JSON export

See [CHANGELOG.md](CHANGELOG.md) and [ROADMAP.md](ROADMAP.md).

## How builds work
Every push to `main` runs the unit tests, builds a release APK and publishes it to the `latest` release.
The APK is also attached to each workflow run under **Actions → Artifacts**.

### Signing (one-time setup)
Android only installs an update over an existing app when both are signed with the same key. The key is kept out of
this public repository and supplied as GitHub Actions secrets (Settings → Secrets and variables → Actions):
`INSTAPREP_KEYSTORE_B64` (the keystore file, base64-encoded), `INSTAPREP_STORE_PASSWORD`, `INSTAPREP_KEY_ALIAS`,
`INSTAPREP_KEY_PASSWORD`. Keep a copy of the keystore somewhere safe: losing it means future builds can't update
the installed app (you'd back up, uninstall, install and restore).

Without the secrets, builds are signed with a temporary debug key that changes between builds, so each update needs
an uninstall first.

## Build locally
Open the folder in Android Studio and run the `app` configuration, or run `gradle assembleRelease`.

## Tech
Kotlin, Jetpack Compose (Material 3), Room (SQLite), Jsoup, Google ML Kit text recognition. Min Android 8.0 (API 26).

## Optional: USDA food search key

Packaged-food search and barcode lookup also use USDA FoodData Central's branded foods when you enter a free
api.data.gov key in the app (More → USDA food search). The key stays on the phone: it isn't in this repo, the APK
or InstaPrep backup files. Without it, the app uses the built-in food list and Open Food Facts.

## Food data credits

- Built-in common foods: USDA, Agricultural Research Service. FoodData Central, SR Legacy (2018). Public domain (CC0).
  Rebuilt by `tools/build_foods.py` through the "Build food database" workflow.
- Calorie check: ingredient calories from the same USDA list, plus typical label values for a few things it lacks
  (see `tools/ingredients.txt`).
- Restaurant menus: nutrition numbers published by each restaurant for its U.S. menu, with the date they were read
  (see `tools/restaurants/`). InstaPrep isn't affiliated with or endorsed by any of them.
- Packaged foods: Open Food Facts (openfoodfacts.org), data under the Open Database License. Shown with its source.
