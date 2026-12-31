# InstaPrep roadmap (simplified)

InstaPrep is a standalone Android app: Kotlin, Jetpack Compose and Room (SQLite). It stores everything on the phone,
with no accounts or servers. The long-term architecture doc (web app, sync) stays a reference for later.

Why native Kotlin rather than React and Capacitor: the Android app already had working local storage, link, text and
photo import, share-sheet integration and automated APK builds. Rewriting it in another stack would rebuild working
features for no gain on a phone-only app.

| Version | Focus | Status |
| --- | --- | --- |
| 0.1 | Recipe library; link, text and photo import; share sheet | Done |
| 0.2 | New design with dark mode, dashboard, meal calendar, grocery list, household, recipe photos, safe import, backup/restore, CSV/JSON export, stable signing; since then foods and barcodes, restaurant menus, reminders, eaten tally, and calorie estimates from ingredients (clearly labeled) | Done |
| 0.3 | Automatic weekly plan generation (respects locked meals, categories, favorites, variety, household servings); pantry and freezer inventory; grocery list subtracts what you have | Next |
| 0.4 | Batch cooking and prep mode: ordered prep tasks for the week, step checklists, timers, freezer labels | Planned |
| 0.5 | Drag and drop in the calendar, month view, learned grocery prices and weekly budget | Planned |
| Later | Google Drive automatic backups, Google Sheets export, optional cloud sync between household phones | Later |

## Rules that keep it modular
- `domain/` is pure Kotlin (parsing, scaling, grocery math) with unit tests and no Android dependencies.
- Screens only talk to `AppViewModel`, which only talks to `Repository`. Drive backup or sync can wrap `Repository` later.
- Every schema change bumps the database version and ships a `Migration`; destructive migrations are never used.
- `applicationId` (`com.instaprep.app`) and the signing key never change, so updates keep data.
- Each release bumps `versionCode` and `versionName` and gets a CHANGELOG entry.
