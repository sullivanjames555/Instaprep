# InstaPrep

A recipe, meal-plan and shopping-list app for Android. Everything stays on your phone: no accounts, no servers.

## What's in this version (0.1, step 1: recipe library)

- **Recipe library** with search by name or ingredient, preloaded with this week's 11 meal-prep recipes.
- **Import from a link**: paste a recipe URL, or share a page from Chrome straight to InstaPrep. Reads the recipe data most recipe sites publish (ingredients, steps, servings, times, and nutrition when listed).
- **Import from text**: paste a whole recipe and it gets sorted into ingredients and steps.
- **Import from a photo**: take or choose a photo of a cookbook page or recipe card. Text is read on the phone with Google ML Kit (free, offline).
- **Recipe page**: nutrition per serving (calories, protein, carbs, fat), ingredient checklist, numbered steps, link to the original.
- **Edit, delete and share** recipes. Shared recipes are plain text; the other person can share them into their InstaPrep.

Coming next: meal planner (step 2), shopping list with Aldi/Walmart sorting and learned prices (step 3), signed releases (step 4).

## Build the APK on GitHub (no computer setup needed)

1. Create a new repository on GitHub (for example `InstaPrep`) and upload everything in this folder, including the hidden `.github` folder.
2. Open the repo's **Actions** tab. The "Build InstaPrep APK" workflow runs on every push (or press **Run workflow**).
3. When it finishes (about 5–8 minutes), open the run and download **instaprep-debug-apk** under Artifacts.
4. Unzip it, copy the `.apk` to your phone, open it, and allow installing from that source when Android asks.

Debug builds are signed with a throwaway key, so to install a newer build you may need to uninstall the old one first (your recipes would be erased). Step 4 adds a permanent signing key so updates install over the top.

## Build in Android Studio

Open this folder in Android Studio (Ladybug or newer). If it asks to set up a Gradle wrapper, accept. Then press Run.

## Tech

Kotlin, Jetpack Compose (Material 3), Room, Jsoup, Google ML Kit text recognition. Min Android 8.0 (API 26).
