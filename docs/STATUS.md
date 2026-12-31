# Status

Resume here. Read PLAN.md, then continue from "Next".

## Done
- Plan, contracts (`Model.kt`, `Engine.kt`, `GuardRepository.kt`, `BannerPresenter.kt`), Gradle scaffold.
- `:core` engine: parser, identity matcher, dedupe, decisions, log redaction. JVM tests green.
- App skeleton builds; theme, fonts and JVM screenshot rendering work (`app/build/screenshots`).

## Next
- Workstreams 2 (data + service), 3 (UI screens), 4 (overlay and animations), 5 (icon), in parallel.
- Then integration: `GuardApp` wiring, end-to-end tests, screenshot review, release APK.

## Notes for whoever resumes
- Needs Android SDK 36 (`local.properties` with `sdk.dir`), JDK 17 or 21.
- Every commit is authored and committed by Anuj Pandita only, on this branch, never on main.
