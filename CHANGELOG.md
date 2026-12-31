# Changelog

All notable changes to InstaPrep. Versions follow `MAJOR.MINOR.PATCH`; `versionCode` goes up by one with every release.

## 0.2.12 (versionCode 14) — 2026-12-31

### Added
- **Look up foods while adding a recipe.** The recipe editor now lists each ingredient with the calories it adds and what InstaPrep guessed it is. Add more by looking up a food, scanning a barcode, typing the numbers from a label, or just typing the ingredient.
- **Match an ingredient to the exact food.** Tap any ingredient to pick or scan what you really use. The amount is read from the recipe ("1½ lb", "2 cups", "12 buns") and can be changed. You can also reword an ingredient, leave it out of the count or remove it.
- With no nutrition typed in, a recipe uses what its foods add up to as soon as you've picked one. The recipe page says how many ingredients you matched and how many are guesses.
- Products matched in one recipe show up first the next time, so they only need scanning once.

### Changed
- In the recipe editor, ingredients come before nutrition. "Edit as text" brings back the plain list for pasting.
- The database is now version 8. Matched foods are included in backups.

### Fixed
- An ingredient line with only a size, like "7-inch", could crash the calorie check.

## 0.2.11 (versionCode 13) — 2026-12-31

### Changed
- Builds are now signed with InstaPrep's own permanent key. Coming from 0.2.10 or earlier still needs one last backup, uninstall, install and restore. After this version, updates install over the top and keep everything.

## 0.2.10 (versionCode 12) — 2026-12-31

### Added
- **Checking off a meal asks how many servings you ate**, on Home and on the plan. Each amount from ¼ to 6 shows its calories, your usual portion is highlighted, and one tap logs it. Tapping a checked circle still takes the check off, and "change" opens the same question.
- **Calorie check.** InstaPrep adds up a recipe's ingredients and compares a serving with what the recipe lists. The result shows on the recipe page, while you review an import, and for every recipe under More > Calorie check. "How it adds up" lists what each ingredient was counted as.
- It spots a bun, tortilla, rice or pasta that the listed number leaves out.
- Recipes that list no calories can use the estimate, one at a time or all at once. Nothing changes without a tap. Estimates are labeled, and the recipe's own numbers are kept so you can go back.
- If an ingredient isn't known, the check says so and doesn't offer a half-counted estimate.

### Fixed
- **Grocery amounts written like "1-1/2 lbs"** were read as "1 to 1/2", so the shopping list asked for ½ lb instead of 1½. Found while checking the 40-recipe pack.
- Importing a page that talks about its ingredients before the recipe card no longer pulls the whole article into the ingredient list. A recipe already saved that way (Slow Cooker Chicken Carnitas is one) needs to be deleted and imported again.

### Changed
- Editing the ingredients or servings of a recipe that uses an estimate works the estimate out again. Typing in your own numbers replaces it.
- The database is now version 7. Backups include which recipes use an estimate and their original numbers.

### Known limits
- A listed number is only flagged when it's more than 25% (or 75 calories) away from the ingredients.
- "Ate it" on a meal reminder still logs your usual portion without asking. Use "change" on Home to correct it.

### Development
- Ingredient calories live in `tools/ingredients.txt`; `tools/build_ingredients.py` takes the numbers from the app's USDA list. The build fails if the app's copy is out of date.
- Tests run the check against the built-in recipes whose sites publish calories. It was tuned on those and on 29 recipes from the 40-recipe pack.

## 0.2.9 (versionCode 11) — 2026-12-30

### Added
- **Restaurant menus built in, offline:** Tim Hortons, Taco Bell, McDonald's, Burger King, Applebee's and Olive Garden. About 450 items with calories, protein, carbs, fat, fiber, sugar and sodium, copied from each restaurant's own U.S. nutrition pages, with the date they were read.
- **Lighter picks** at the top of each menu, for the person you're checking off for. They fit about a third of that person's daily calories (or what's left of the day, when logging), and rank by protein, with fat and high sodium counting against an item. Foods on that person's allergy and dislike lists are left out. Breakfast items show in the morning.
- **Eating out** in "Log what you ate", "Add a food", and the plan's Add and Swap sheets. Typing works too: "big mac", "taco bell quesadilla", "tims".
- Restaurant food stays off the grocery list and isn't suggested as a snack.

### Changed
- USDA's 2018 entries for these six restaurants no longer show in search, since their current menus replace them.
- Other brands in the USDA list rank higher when you search for them by name ("wendys").

### Known gaps
- Tim Hortons' breakfast sandwiches, single donuts and Timbits aren't included yet. Its U.S. menu hides them later in the day.
- Allergens aren't included for any restaurant.

### Development
- Menus live in `tools/restaurants/*.txt` and are built by `tools/build_restaurants.py`, which rejects rows whose calories don't match their protein, carbs and fat. The build fails if the app's copy is out of date.

## 0.2.8 (versionCode 10) — 2026-12-28

### Fixed
- **Crash when typing in food search** ("Add a food" and "Log something"). Android's build tools renamed the built-in food list inside the app, so opening it failed. A problem reading the list now shows a message instead of closing the app.
- Backing out of the barcode scanner no longer says the scanner isn't available.
- The Add food, Add recipe and Add person buttons are labeled for screen readers.
- USDA's "NLEA serving" portions now say "label serving".
- "Checking off for" wraps onto a second line for bigger households instead of squashing the last person.
- "Get recipe photos" skips simple foods, which have no recipe page.

### Added
- **Add snacks and simple foods to any meal.** The plan's Add and Swap sheets now have All, Recipes, and Snacks & foods. Search finds your foods, everyday foods, the USDA list and packaged foods alongside recipes, and there's a barcode button. Choose the portion and how many before adding.
- **Everyday foods with plain names** (Apple, String cheese, Egg, hard-boiled…) come first, with a normal portion already picked. Shown before you type, too.
- Better matching: "eggs" finds eggs instead of eggplant, and plurals and singulars both work.
- Allergy and dislike warnings when adding a food.

### Development
- Each build now runs the app on an emulator (main screens, food search, planning, logging, a five-person household, backup and restore, and upgrading a 0.1 database). A failure stops the release. Screenshots go to the `ui-screenshots` branch.

## 0.2.7 (versionCode 9) — 2026-12-28

### Added
- **Simple foods** (an apple, string cheese, a yogurt cup, a protein bar) with their own **Foods** list on the Recipes tab. Foods can be planned as snacks or alongside a meal, checked off, tallied and suggested like recipes, and they go on the grocery list.
- **Food lookup**:
  - About 7,400 common foods built in from USDA FoodData Central (SR Legacy, public domain), searched offline as you type, with USDA's portions (1 medium, 1 cup, 1 oz, 100 g…).
  - Packaged foods from USDA's branded database (with your key) and Open Food Facts, searched online.
  - Enter a food by hand from its label.
- **Barcode scanning** through Google Play services' code scanner (no camera permission). It looks in USDA branded foods first (with a key), then Open Food Facts.
- **USDA food search key** (More → USDA food search): paste your free api.data.gov key to add USDA's brand-name foods. Stored only on the phone, and not included in backups.
- **Log something you ate** (Home): adds an unplanned item to today, checked off for the person being tracked, and keeps it off the grocery list. Recipes can be logged too, e.g. leftovers.
- **Share a recipe photo or screenshot into InstaPrep** from the gallery or browser. It opens the photo import and reads the text, like sharing a link already did.

### Data
- Database version 6: food details on recipes (kind, foodInfo) and an "unplanned" flag on plan entries. Upgrades keep your data.

## 0.2.6 (versionCode 8) — 2026-12-28

### Added
- **Snack suggestions** on Home and in Plan. The app works out the calories the tracked person has left after today's planned meals and what they've eaten, then suggests snack and dessert recipes that fit, most protein first. "Add" puts one on that day's Snack & dessert slot. Needs a calorie target (More → Household).
- **Meal reminders** (More → Meal reminders), off until you turn them on. Each meal has its own time and switch (default breakfast 7:30, lunch 12:00, dinner 5:30; snack off), and you choose which days. The notification shows what's planned and not yet checked off, and it skips meals already checked off. **Ate it** on the notification checks the meal off. Reminders are set again after the phone restarts. Android may deliver them a few minutes late.

## 0.2.5 (versionCode 7) — 2026-12-28

### Added
- **Check off meals as eaten**, on Home (today) and in Plan (any day). Each person checks off their own meals: pick whose list it is when the household has more than one person. Checking a meal adds that person's usual portion; tap "change" to say you ate ½ to 3 servings.
- **Daily tally**: calories, protein and carbs eaten so far against each person's targets. It notes meals with no nutrition listed and how many calories are still planned for the day.
- **Swap** any meal not eaten yet for another recipe (e.g. a dessert instead of the planned snack). The snack slot puts snacks and desserts first.
- **Snacks on Home**: today's card now shows the Snack & dessert slot. Plan already allows several snacks a day.
- **Serving size on every recipe** ("One serving: 4 meatballs with sauce"). It's read from recipe pages that publish it and is editable. When a source doesn't give one, the recipe says what share of the recipe a serving is.
- Backups include the eaten check-offs, and the CSV export adds meals_eaten.csv.

### Data
- Database version 5: serving size per recipe and the eaten log. Upgrades keep your data.

## 0.2.4 (versionCode 6) — 2026-12-28

### Added
- **Rate recipes 1–10** for yourselves on each recipe page; tap the same number to clear. Cards show "★ 8/10". The recipe list can sort by **Top rated**, **Most protein**, **Newest** or **A to Z**. Ratings aren't copied when you add someone else's file.
- **Your own food photos** from the gallery or the camera, on any recipe page and when typing in a new recipe. Camera photos are turned upright automatically.
- **40 high-protein recipes, including 6 desserts** (brownies, mousse, cheesecake, cottage cheese ice cream, banana bread, protein cookies). The phone imports them in the background from each recipe's page, the same as pasting the link, with ingredients, published nutrition and photo. Pages it can't reach right now are retried later (see More).
- **Add several links at once**: paste a list of recipe links into the Link box.
- **Dessert** category. The plan's Snack slot is now "Snack & dessert".

### Changed
- Recipe photos are stored at up to 1,200 px instead of 1,600 px. Photos already saved are re-saved smaller once, in the background, and unused photo files are cleaned up.
- A photo you remove isn't fetched again automatically.

### Data
- Database version 4: adds the rating. Upgrades keep your data. Backups and CSV include ratings.

## 0.2.3 (versionCode 5) — 2026-12-28

### Added
- **Starter pack 2: 11 more recipes** built into the app, for the week of Jan 4: Slow Cooker Honey Garlic Chicken, Cheesy Rotisserie Chicken Enchilada Skillet, One Pot Cheeseburger Pasta, Turkey Meatballs in Tomato Sauce, Fluffy Greek Yogurt Pancakes, Greek Yogurt Chicken Salad, Korean Beef Bowl, Sheet Pan Shrimp Fajitas, Turkey Sloppy Joes, Freezer Breakfast Burritos and Chicken Burrito Bowl Meal Prep. New installs get them with the original 11. Existing installs get them once on the next launch. Recipes already in your library (same link or name) are skipped, and deleting one keeps it deleted. Their photos come from each recipe page automatically.

## 0.2.2 (versionCode 4) — 2026-12-27

### Added
- **Allergies and foods someone doesn't like**, per person (More → Household). Recipes that mention them are flagged on the review screen when you import, on the recipe page, and with a badge in the recipe grid. "Add from a file" reports how many new recipes were flagged. Allergy groups such as dairy, gluten/wheat, egg, peanuts, tree nuts, shellfish, fish, soy and sesame also catch related ingredients (cheese and butter for dairy, flour tortillas and soy sauce for gluten). This only reads the recipe's words, so always check labels.
- **Recipe photos for recipes that have a link but no photo** (starter recipes, recipes added from a file). They're fetched in the background, using the same rules as link import. Sites that ask not to have their images indexed are skipped. Also: More → Get recipe photos, and a "Get photo from recipe page" button on each recipe.

### Fixed
- Screen headers no longer draw under the phone's status bar (clock and icons).

### Data
- Database version 3: adds allergies and dislikes to household members. Upgrades keep your data. Backups and CSV exports include the new fields.

## 0.2.1 (versionCode 3) — 2026-12-27

### Added
- **Add from a file** (More → Backup, restore and export): adds the recipes, planned meals and household members from an InstaPrep backup (.zip) or JSON export to what you already have. Nothing existing is changed or removed. Recipes you already have (same link, or same name) aren't added twice, meals already planned for the same day and slot are skipped, and the file's app settings are ignored. Good for loading a shared meal plan.
- Restore also accepts a JSON export, not just a backup .zip.

## 0.2.0 (versionCode 2) — 2026-12-27

First full working release: a standalone Android app that stores everything on the phone.

### Added
- **New design**: forest green, sage and warm ivory, with **light and dark modes** (System, Light or Dark in More).
- **Bottom navigation**: Home, Plan, Recipes, Shop, More.
- **Dashboard**: today's meals, meals planned this week, days covered, average calories and protein per day, a "cook ahead" list for the next 7 days, and grocery progress.
- **Meal calendar**: week view with day strip, Breakfast/Lunch/Dinner/Snack slots, add from a searchable recipe picker, per-meal servings, lock and remove.
- **Recipe library**: photo grid, search by name, ingredient or tag, category filters, favorites.
- **Recipe page**: large photo, serving-size scaling of ingredients, add to meal plan for any of the next 14 days.
- **Recipe photos**: link import saves the recipe's designated image (JSON-LD or `og:image`) as optimized WebP, unless the page sets `noimageindex`. Add or change a photo from the gallery when editing.
- **Categories and tags** on recipes.
- **Grocery list**: built from the week's plan, scaled to each meal's servings, merged across recipes (volumes and weights are added together), sorted by store section, with check-off, your own extra items, and sharing as text.
- **Household**: people with portion sizes (adult, teen, child) that set default servings, plus optional calorie, protein and carb targets.
- **Backup and restore**: one versioned .zip with all data (JSON), a copy of the database, recipe photos and settings. Share to Google Drive or save on the phone; restore from a file.
- **Export**: CSV (recipes, meal plan, household, grocery list) and JSON, shared through Android's share sheet.
- **Duplicate detection**: importing a page already in your library offers to open the existing recipe.
- Unit tests for ingredient parsing, scaling, grocery consolidation, SSRF address checks, text import and the backup format, run on every build.

### Changed
- Link import now uses a safe fetcher: https only (http is upgraded), ports 80/443, every address and redirect checked so links can't reach your phone or home network, 5 MB page and 10 MB image limits, no access-control workarounds.
- Microdata recipe markup is read when a page has no JSON-LD.
- Builds are now **release builds** (faster). With the signing secrets configured (see README), every build is signed with the same private key, so updates install over the previous version and keep your data.
- Database schema version 2, with a migration that keeps version 0.1 recipes.

### Upgrade note
- Version 0.1 was signed with a temporary key, so Android won't install 0.2.0 over it. Uninstall 0.1 first (its only data was the starter recipes, which 0.2.0 includes). Once the signing key is set up, updates install over the top.

## 0.1.0 (versionCode 1) — 2026-12-27
- Recipe library with 11 starter recipes, import by link, pasted text and photo (ML Kit), edit, delete, share, and share-sheet import from Chrome.
